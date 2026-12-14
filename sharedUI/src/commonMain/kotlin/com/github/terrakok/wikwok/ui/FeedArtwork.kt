package com.github.terrakok.wikwok.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import coil3.Image
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.ErrorResult
import com.github.terrakok.wikwok.Log
import com.github.terrakok.wikwok.data.WikipediaArticle
import com.github.terrakok.wikwok.data.identity
import com.github.terrakok.wikwok.wikipediaService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.TimeSource

internal const val ARTWORK_GRID = 24
private const val AGENT = "FFTB/0.5.1 (https://github.com/vanimusic6-sudo/FFTB)"

// Read a small grid from the same decoded image that will actually be drawn.
internal expect fun artworkPixels(image: Image): IntArray?
internal expect fun ImageRequest.Builder.softwareArtwork(): ImageRequest.Builder

internal data class FeedArtwork(val image: Image, val pixels: IntArray?, val url: String)
internal data class ArtworkTone(val top: Color, val bottom: Color, val floor: Color)

internal val neutralArtworkTone = ArtworkTone(Color(0xFF25282C), Color(0xFF202326), FeedBlack)

/** Standard Wikimedia thumbnail widths; don't request new arbitrary CDN sizes. */
internal fun standardThumbnail(url: String): String {
    if (!url.startsWith("https://upload.wikimedia.org/") || !url.contains("/thumb/")) return url
    val widths = listOf(20, 40, 60, 120, 250, 330, 500, 960, 1280, 1920, 3840)
    val slash = url.lastIndexOf('/')
    val tail = url.substring(slash + 1)
    val match = Regex("(^|[-])([0-9]+)px-").find(tail) ?: return url
    val old = match.groupValues[2].toIntOrNull() ?: return url
    if (old in widths) return url
    val preferred = widths.firstOrNull { it >= old } ?: widths.last()
    val replacement = match.groupValues[1] + preferred + "px-"
    return url.substring(0, slash + 1) + tail.replaceRange(match.range, replacement)
}

internal fun feedImageRequest(context: PlatformContext, url: String): ImageRequest =
    ImageRequest.Builder(context).data(standardThumbnail(url)).size(960)
        .softwareArtwork()
        .httpHeaders(NetworkHeaders.Builder().set("Api-User-Agent", AGENT).build())
        .build()

internal class FeedArtworkRepository {
    private val guard = Mutex()
    private val locks = Array(12) { Mutex() }
    private val concurrent = Semaphore(2)
    private val cache = linkedMapOf<String, FeedArtwork>()
    private val rateLimitedSince = mutableMapOf<String, TimeSource.Monotonic.ValueTimeMark>()

    suspend fun load(context: PlatformContext, loader: ImageLoader, article: WikipediaArticle): FeedArtwork? {
        val key = article.identity
        return locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            guard.withLock { cache[key] }?.let { return@withLock it }
            concurrent.withPermit {
                // Serve cached covers but stop making new requests during a CDN throttle.
                val host = article.thumbnail?.substringAfter("://")?.substringBefore('/') ?: ""
                if (guard.withLock { rateLimitedSince[host]?.elapsedNow()?.inWholeSeconds?.let { it < 60 } == true }) return@withPermit null
                val attempted = mutableSetOf<String>()
                var limited = false
                suspend fun decode(raw: String?): FeedArtwork? {
                    val url = raw?.let(::standardThumbnail)?.takeIf { it.startsWith("https://") } ?: return null
                    if (!attempted.add(url)) return null
                    val result = withTimeoutOrNull(12000) { loader.execute(feedImageRequest(context, url)) }
                    if (result !is SuccessResult) {
                        if (result is ErrorResult) {
                            val error = result.throwable
                            Log.w { "Artwork decode failed for $key: " + error.message.orEmpty().take(180) }
                            if (error.message.orEmpty().contains("429")) {
                                guard.withLock { rateLimitedSince[host] = TimeSource.Monotonic.markNow() }
                                limited = true
                            }
                        }
                        return null
                    }
                    val pixels = withContext(Dispatchers.Default) {
                        try { artworkPixels(result.image) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    }
                    return FeedArtwork(result.image, pixels, url)
                }
                suspend fun alternative(width: Int): String? =
                    try { withTimeoutOrNull(7000) { wikipediaService.getImageFallback(article, width) } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }

                var result = decode(article.thumbnail)
                if (result == null && !limited && article.source.isWiki) {
                    result = decode(alternative(500))
                }
                if (result == null && !limited && article.source.isWiki) {
                    delay(600)
                    result = decode(alternative(250))
                }
                if (result != null) guard.withLock {
                    cache.remove(key)
                    cache[key] = result
                    while (cache.size > 6) cache.remove(cache.keys.first())
                }
                result
            }
        }
    }
}
internal val feedArtworkRepository = FeedArtworkRepository()

/**
 * Estimate the modal colour along each visible edge, not the dominant colour
 * of the entire picture. Quantized RGB buckets keep small high-contrast
 * foreground details from recolouring the whole surface.
 */
internal fun artworkTone(artwork: FeedArtwork?, visibleAspect: Float): ArtworkTone {
    val pixels = artwork?.pixels ?: return neutralArtworkTone
    val n = ARTWORK_GRID
    if (pixels.size != n * n) return neutralArtworkTone
    val aspect = artwork.image.width.toFloat() / artwork.image.height.coerceAtLeast(1)
    val xSpan = (n * (visibleAspect / aspect).coerceAtMost(1f)).toInt().coerceIn(2, n)
    val ySpan = (n * (aspect / visibleAspect).coerceAtMost(1f)).toInt().coerceIn(2, n)
    val x0 = (n - xSpan) / 2
    val y0 = (n - ySpan) / 2
    fun sample(top: Boolean): Color {
        val bins = mutableMapOf<Int, IntArray>()
        val band = (ySpan * .22f).toInt().coerceAtLeast(1)
        val start = if (top) y0 else y0 + ySpan - band
        for (y in start until start + band) for (x in x0 until x0 + xSpan) {
            val argb = pixels[y * n + x]
            val alpha = argb ushr 24 and 255
            if (alpha < 100) continue
            val r = argb ushr 16 and 255
            val g = argb ushr 8 and 255
            val b = argb and 255
            val key = (r / 32 shl 6) or (g / 32 shl 3) or (b / 32)
            val acc = bins.getOrPut(key) { IntArray(4) }
            acc[0]++; acc[1] += r; acc[2] += g; acc[3] += b
        }
        val dominant = bins.values.maxByOrNull { it[0] } ?: return neutralArtworkTone.bottom
        val count = dominant[0].toFloat()
        return Color(dominant[1] / count / 255f, dominant[2] / count / 255f, dominant[3] / count / 255f)
    }
    val top = sample(true)
    val bottom = sample(false)
    // Keep hue from the image, but make the text floor comfortably dark.
    val floor = lerp(bottom, FeedBlack, .77f)
    return ArtworkTone(top, bottom, floor)
}
