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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkImage

internal val appIcon by lazy {
    val bytes = checkNotNull(Palette::class.java.getResourceAsStream("/app_icon.png")).use { it.readBytes() }
    SkImage.makeFromEncoded(bytes).toComposeImageBitmap()
}

private object Covers {
    private val dispatcher = Dispatchers.IO.limitedParallelism(6)
    private val cache = LinkedHashMap<String, ImageBitmap>(64, 0.75f, true)
    private var pixels = 0L

    suspend fun fetch(source: String, fullSize: Boolean): ImageBitmap? = withContext(dispatcher) {
        val url = if (fullSize) source else source + "#thumbnail"
        synchronized(cache) { cache[url] }?.let { return@withContext it }
        val scaled = if (!fullSize && !source.contains('?') && !source.contains('@') && source.contains(".hdslb.com/"))
            "$source@560w_315h_1c.webp" else source
        val data = try {
            BiliSocialFeed.pictureBytes(scaled)
        } catch (failure: IllegalStateException) {
            if (scaled == source) throw failure
            BiliSocialFeed.pictureBytes(source)
        }
        val image = SkImage.makeFromEncoded(data)
        val size = image.width.toLong() * image.height
        if (size !in 1..8_000_000L || image.width > 8192 || image.height > 8192) {
            image.close()
            return@withContext null
        }
        val result = image.toComposeImageBitmap()
        synchronized(cache) {
            cache.put(url, result)?.let { pixels -= it.width.toLong() * it.height }
            pixels += size
            while (pixels > 12_000_000L || cache.size > 150) {
                val oldest = cache.entries.iterator()
                val removed = oldest.next().value
                pixels -= removed.width.toLong() * removed.height
                oldest.remove()
            }
        }
        result
    }

    fun clear() = synchronized(cache) {
        cache.clear()
        pixels = 0L
    }
}

internal fun clearCovers() = Covers.clear()

@Composable
internal fun Artwork(url: String?, modifier: Modifier, fallback: String = "", icon: Int = 0xE8B2, fullSize: Boolean = false) {
    val source = url.orEmpty()
    key(source, fullSize) {
        val bitmap by produceState<ImageBitmap?>(null, source) {
            if (source.isNotBlank()) {
                try {
                    value = Covers.fetch(source, fullSize)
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
