package com.liskovsoft.bilibili

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkImage

internal val appIcon by lazy {
    val bytes = checkNotNull(Palette::class.java.getResourceAsStream("/app_icon.png")).use { it.readBytes() }
    SkImage.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
}

internal class CoverCache(private val download: (String) -> ByteArray) {
    private val dispatcher = Dispatchers.IO.limitedParallelism(6)
    private val cache = LinkedHashMap<String, ImageBitmap>(64, 0.75f, true)
    private val pending = mutableMapOf<String, CompletableDeferred<ImageBitmap?>>()
    private var pixels = 0L
    private var generation = 0L

    suspend fun fetch(source: String, fullSize: Boolean): ImageBitmap? {
        val url = if (fullSize) source else source + "#thumbnail"
        val started = synchronized(cache) {
            cache[url]?.let { return it }
            generation
        }
        return withContext(dispatcher) {
            val request = CompletableDeferred<ImageBitmap?>()
            val running = synchronized(cache) {
                if (generation != started) return@withContext null
                cache[url]?.let { return@withContext it }
                pending.putIfAbsent(url, request)
            }
            if (running != null) return@withContext running.await()
            val result = runCatching { decode(source, fullSize) }
            synchronized(cache) {
                if (pending.remove(url, request)) result.getOrNull()?.let { store(url, it) }
            }
            result.fold(request::complete, request::completeExceptionally)
            result.getOrThrow()
        }
    }

    private fun decode(source: String, fullSize: Boolean): ImageBitmap? {
        val scaled = if (!fullSize && !source.contains('?') && !source.contains('@') && source.contains(".hdslb.com/"))
            "$source@560w_315h_1c.webp" else source
        val data = try {
            download(scaled)
        } catch (failure: IllegalStateException) {
            if (scaled == source) throw failure
            download(source)
        }
        return SkImage.makeFromEncoded(data).use { image ->
            val size = image.width.toLong() * image.height
            if (size !in 1..8_000_000L || image.width > 8192 || image.height > 8192) null
            else image.toComposeImageBitmap()
        }
    }

    private fun store(url: String, result: ImageBitmap) {
        cache[url] = result
        pixels += result.width.toLong() * result.height
        while (pixels > 12_000_000L || cache.size > 150) {
            val oldest = cache.entries.iterator()
            val removed = oldest.next().value
            pixels -= removed.width.toLong() * removed.height
            oldest.remove()
        }
    }

    fun clear() = synchronized(cache) {
        generation++
        pending.clear()
        cache.clear()
        pixels = 0L
    }
}

private val covers = CoverCache(BiliSocialFeed::pictureBytes)
internal fun clearCovers() = covers.clear()

@Composable
internal fun Artwork(url: String?, modifier: Modifier, fallback: String = "", icon: Int = 0xE8B2, fullSize: Boolean = false) {
    val source = url.orEmpty()
    key(source, fullSize) {
        val bitmap by produceState<ImageBitmap?>(null, source) {
            if (source.isNotBlank()) {
                try {
                    value = covers.fetch(source, fullSize)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    value = null
                }
            }
        }
        Box(modifier.background(palette.highlight), contentAlignment = Alignment.Center) {
            val image = bitmap
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = if (fullSize) ContentScale.Fit else ContentScale.Crop)
            else if (fallback.isNotBlank()) Text(fallback.take(1), fontSize = 16.sp, color = palette.focus)
            else Glyph(icon, 30, palette.focus.copy(alpha = 0.7f))
        }
    }
}
