package de.lwp2070809.speculonic.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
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

/**
 * 桌面微件封面安全加载器：RGB_565 降采样、本地 ID3 优先、Coil 缓存回退与纯内存查询
 */
object WidgetCoverLoader {
    private const val TAG = "WidgetCoverLoader"
    private const val COVER_CACHE_MAX_SIZE_KB = 4 * 1024
    private const val MIN_TARGET_PX = 120
    private const val MAX_TARGET_PX = 360
    private const val BYTES_PER_KB = 1024

    private val coverBitmapCache = object : LruCache<String, Bitmap>(COVER_CACHE_MAX_SIZE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / BYTES_PER_KB).coerceAtLeast(1)
    }

    fun clearCache() = coverBitmapCache.evictAll()

    fun getCoverFromCache(songId: String, uriString: String): Bitmap? =
        buildCacheKey(songId, uriString).takeIf { it.isNotEmpty() }?.let(coverBitmapCache::get)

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
        val resolved = loadFromLocalId3Sync(context, songId, targetPx)
            ?: uriString.takeIf { it.isNotBlank() }?.let { loadFromCoil(context, it, targetPx) }

        if (resolved != null) {
            if (cacheKey.isNotEmpty()) coverBitmapCache.put(cacheKey, resolved)
            return@withContext resolved
        }

        LogManager.w("$TAG: All cover loading strategies exhausted for songId=$songId, uri=${LogManager.redactUrl(uriString)}")
        null
    }

    private fun buildCacheKey(songId: String, uriString: String): String = when {
        songId.isNotEmpty() && uriString.isNotEmpty() -> "${songId}_${uriString.hashCode()}"
        songId.isNotEmpty() -> songId
        uriString.isNotEmpty() -> uriString.hashCode().toString()
        else -> ""
    }

    private fun loadFromLocalId3Sync(context: Context, songId: String, targetPx: Int): Bitmap? {
        if (songId.isEmpty()) return null
        return try {
            val localUri = widgetEntryPoint(context).appDatabase().musicDao()
                .getSongByIdSync(songId)?.localUri?.toUri() ?: return null
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(context, localUri)
                val picture = retriever.embeddedPicture ?: return null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
                    sample *= 2
                }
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

    private suspend fun loadFromCoil(context: Context, uriString: String, targetPx: Int): Bitmap? = try {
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
            val finalBmp = when {
                rawBitmap == null -> null
                rawBitmap.config == Bitmap.Config.RGB_565 -> rawBitmap
                else -> rawBitmap.copy(Bitmap.Config.RGB_565, false)
            }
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
}
