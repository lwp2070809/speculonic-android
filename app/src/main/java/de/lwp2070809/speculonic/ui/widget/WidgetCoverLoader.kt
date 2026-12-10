package de.lwp2070809.speculonic.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.view.WindowManager
import androidx.core.graphics.scale
import androidx.core.net.toUri
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import de.lwp2070809.speculonic.util.CoverArtKeyUtils
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 桌面微件封面安全加载器：RGB_565 降采样、WindowMetrics 内存上限防线、本地 ID3 优先、Coil 缓存回退与纯内存查询
 */
object WidgetCoverLoader {
    private const val TAG = "WidgetCoverLoader"
    private const val COVER_CACHE_MAX_SIZE_KB = 4 * 1024
    private const val MIN_TARGET_PX = 120
    private const val MAX_TARGET_PX = 360
    private const val BYTES_PER_KB = 1024
    private const val WIDGET_MEMORY_CAP_MULTIPLIER = 6L
    private const val RGB_565_BYTES_PER_PIXEL = 2L
    private const val ARGB_8888_BYTES_PER_PIXEL = 4L

    private val coverBitmapCache = object : LruCache<String, Bitmap>(COVER_CACHE_MAX_SIZE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / BYTES_PER_KB).coerceAtLeast(1)
    }

    fun clearCache() = coverBitmapCache.evictAll()

    fun getCoverFromCache(songId: String, uriString: String): Bitmap? =
        buildCacheKey(songId, uriString).takeIf { it.isNotEmpty() }?.let(coverBitmapCache::get)

    fun calculateWidgetMemoryCapBytes(context: Context): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return WIDGET_MEMORY_CAP_MULTIPLIER * bounds.width().toLong() * bounds.height().toLong()
            }
        }
        val dm = context.resources.displayMetrics
        return WIDGET_MEMORY_CAP_MULTIPLIER * dm.widthPixels.toLong() * dm.heightPixels.toLong()
    }

    suspend fun loadCover(
        context: Context,
        uriString: String,
        songId: String,
        targetDp: Int = WidgetStateKeys.COVER_PRELOAD_DP
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = buildCacheKey(songId, uriString)
        if (cacheKey.isNotEmpty()) {
            coverBitmapCache.get(cacheKey)?.let { cached ->
                LogManager.d("$TAG: Cover cache hit for key=$cacheKey")
                return@withContext cached
            }
        }

        val targetPx = (targetDp * context.resources.displayMetrics.density).toInt().coerceIn(MIN_TARGET_PX, MAX_TARGET_PX)
        val perImageCapBytes = calculateWidgetMemoryCapBytes(context)
        val resolved = loadFromLocalId3Sync(context, songId, targetPx, perImageCapBytes)
            ?: uriString.takeIf { it.isNotBlank() }?.let { loadFromCoil(context, it, targetPx, perImageCapBytes) }

        if (resolved != null) {
            if (cacheKey.isNotEmpty()) coverBitmapCache.put(cacheKey, resolved)
            return@withContext resolved
        }

        LogManager.w("$TAG: All cover loading strategies exhausted for songId=$songId, uri=${LogManager.redactUrl(uriString)}")
        null
    }

    internal fun buildCacheKey(songId: String, uriString: String): String = when {
        songId.isNotEmpty() && uriString.isNotEmpty() -> "${songId}_${uriString.hashCode()}"
        songId.isNotEmpty() -> songId
        uriString.isNotEmpty() -> uriString.hashCode().toString()
        else -> ""
    }

    private fun loadFromLocalId3Sync(
        context: Context,
        songId: String,
        targetPx: Int,
        perImageCapBytes: Long
    ): Bitmap? {
        if (songId.isEmpty()) return null
        return try {
            val localUri = widgetEntryPoint(context).appDatabase().musicDao()
                .getSongByIdSync(songId)?.localUri?.toUri() ?: return null
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(context, localUri)
                val picture = retriever.embeddedPicture ?: return null
                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
                val bytesPerPixel = if (bounds.outConfig != null && bounds.outConfig != Bitmap.Config.RGB_565) {
                    ARGB_8888_BYTES_PER_PIXEL
                } else {
                    RGB_565_BYTES_PER_PIXEL
                }
                val sample = calculateSampleSize(
                    outWidth = bounds.outWidth,
                    outHeight = bounds.outHeight,
                    targetPx = targetPx,
                    bytesPerPixel = bytesPerPixel,
                    perImageCapBytes = perImageCapBytes
                )
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(picture, 0, picture.size, decodeOpts)?.also { bmp ->
                    LogManager.i("$TAG: Extracted local ID3 cover for $songId (${bmp.width}x${bmp.height}, ${bmp.byteCount} bytes)")
                }
            }
        } catch (e: Exception) {
            LogManager.w("$TAG: Failed loading local ID3 cover for $songId: ${e.message}")
            null
        }
    }

    private fun calculateSampleSize(
        outWidth: Int,
        outHeight: Int,
        targetPx: Int,
        bytesPerPixel: Long,
        perImageCapBytes: Long
    ): Int {
        var sample = 1
        while (needsFurtherDownsampling(outWidth, outHeight, sample, targetPx)) {
            sample *= 2
        }
        while (estimatedDecodedBytes(outWidth, outHeight, sample, bytesPerPixel) > perImageCapBytes) {
            sample *= 2
        }
        return sample
    }

    private fun needsFurtherDownsampling(
        outWidth: Int,
        outHeight: Int,
        sample: Int,
        targetPx: Int
    ): Boolean {
        val fitsBothHalved = outWidth / (sample * 2) >= targetPx && outHeight / (sample * 2) >= targetPx
        val exceedsDoubleTarget = outWidth / sample > targetPx * 2 || outHeight / sample > targetPx * 2
        return fitsBothHalved || exceedsDoubleTarget
    }

    private fun estimatedDecodedBytes(
        outWidth: Int,
        outHeight: Int,
        sample: Int,
        bytesPerPixel: Long
    ): Long = max(1, outWidth / sample).toLong() * max(1, outHeight / sample).toLong() * bytesPerPixel

    private suspend fun loadFromCoil(
        context: Context,
        uriString: String,
        targetPx: Int,
        perImageCapBytes: Long
    ): Bitmap? = try {
        val uri = uriString.toUri()
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(targetPx, targetPx)
            .allowHardware(false)
            .apply {
                CoverArtKeyUtils.buildStableKey(uri)?.let { stableKey ->
                    diskCacheKey(stableKey)
                    diskCachePolicy(CachePolicy.ENABLED)
                }
            }
            .build()
        val result = SingletonImageLoader.get(context).execute(request)
        if (result is SuccessResult) {
            val rawBitmap = (result.image as? BitmapImage)?.bitmap
            val rgbBitmap = when {
                rawBitmap == null -> null
                rawBitmap.config == Bitmap.Config.RGB_565 -> rawBitmap
                else -> rawBitmap.copy(Bitmap.Config.RGB_565, false)
            }
            val finalBmp = rgbBitmap?.let { enforceCap(it, perImageCapBytes) }
            if (finalBmp != null) {
                LogManager.i(
                    "$TAG: Loaded Coil cover for ${LogManager.redactUrl(uriString)} " +
                        "(${finalBmp.width}x${finalBmp.height}, ${finalBmp.byteCount} bytes)"
                )
            }
            finalBmp
        } else {
            LogManager.w("$TAG: Coil image load returned non-success result: $result")
            null
        }
    } catch (e: Exception) {
        LogManager.w("$TAG: Coil cover load failed: ${e.message}")
        null
    }

    private fun enforceCap(bitmap: Bitmap, perImageCapBytes: Long): Bitmap {
        val bytes = bitmap.allocationByteCount.toLong()
        if (bytes <= perImageCapBytes || perImageCapBytes <= 0L) return bitmap
        val ratio = sqrt(perImageCapBytes.toDouble() / bytes.toDouble())
        val scaledW = max(1, (bitmap.width * ratio).toInt())
        val scaledH = max(1, (bitmap.height * ratio).toInt())
        return bitmap.scale(scaledW, scaledH)
    }
}
