package de.lwp2070809.speculonic.util

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object PaletteUtils {
    private const val COLOR_CACHE_SIZE = 100
    private const val LOCK_POOL_SIZE = 256
    private const val SAMPLE_SIZE_PX = 128
    private const val MIN_CONTRAST = 3.0

    private val colorCache = LruCache<String, Color>(COLOR_CACHE_SIZE)
    private val lockPool = Array(LOCK_POOL_SIZE) { Mutex() }

    private fun getCachedColor(key: String): Color? = synchronized(colorCache) { colorCache.get(key) }

    suspend fun getSeedColorAsync(
        context: Context,
        uri: String,
        isDark: Boolean,
        imageLoader: ImageLoader,
        fallbackBackgroundColor: Int
    ): Color? = withContext(Dispatchers.IO) {
        val stableKey = CoverArtKeyUtils.buildStableKey(uri)
        val cacheKey = "${stableKey ?: uri}_${isDark}_$fallbackBackgroundColor"
        getCachedColor(cacheKey)?.let { return@withContext it }

        val lockIndex = (cacheKey.hashCode() and Int.MAX_VALUE) % lockPool.size
        lockPool[lockIndex].withLock {
            getCachedColor(cacheKey)?.let { return@withContext it }
            try {
                val request = ImageRequest.Builder(context)
                    .data(uri)
                    .allowHardware(false)
                    .size(SAMPLE_SIZE_PX, SAMPLE_SIZE_PX)
                    .apply {
                        if (stableKey != null) {
                            diskCacheKey(stableKey)
                            memoryCacheKey("${stableKey}_$SAMPLE_SIZE_PX")
                        }
                    }
                    .build()
                val result = imageLoader.execute(request)
                if (result is SuccessResult) {
                    val palette = Palette.from(result.image.toBitmap()).generate()
                    extractSeedColor(palette, isDark, fallbackBackgroundColor)?.also { color ->
                        synchronized(colorCache) { colorCache.put(cacheKey, color) }
                    }
                } else {
                    LogManager.e(
                        "PaletteUtils: ImageLoader FAILURE for ${LogManager.redactUrl(uri)}, " +
                            "result=${result.javaClass.simpleName}"
                    )
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("PaletteUtils: 封面异步取色失败 - ${LogManager.redactUrl(uri)}", e)
                null
            }
        }
    }

    fun extractSeedColor(palette: Palette, isDark: Boolean, fallbackBackgroundColor: Int): Color? {
        val preferred = if (isDark) {
            listOfNotNull(
                palette.vibrantSwatch,
                palette.lightVibrantSwatch,
                palette.mutedSwatch,
                palette.lightMutedSwatch,
                palette.dominantSwatch
            )
        } else {
            listOfNotNull(
                palette.vibrantSwatch,
                palette.darkVibrantSwatch,
                palette.mutedSwatch,
                palette.darkMutedSwatch,
                palette.dominantSwatch
            )
        }
        return (preferred.asSequence() + palette.swatches.asSequence())
            .firstOrNull { ColorUtils.calculateContrast(it.rgb, fallbackBackgroundColor) >= MIN_CONTRAST }
            ?.let { Color(it.rgb) }
    }
}
