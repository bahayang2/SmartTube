package com.liskovsoft.bilibili

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

internal class PreviewFrames(private val board: BiliStoryboard) {
    private val times = board.seekPositions

    fun frame(ms: Long): Int {
        val result = times.binarySearch(ms)
        return if (result >= 0) result else (-result - 2).coerceAtLeast(0)
    }

    fun sheet(frame: Int) = board.sheet(frame)

    class Sheet(val index: Int, val image: ImageBitmap, val sample: Int)

    fun decode(index: Int): Sheet? {
        val url = board.getGroupUrl(index) ?: return null
        val bytes = BiliSocialFeed.pictureBytes(url)
        MemoryCacheImageInputStream(bytes.inputStream()).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            try {
                reader.input = input
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w !in 1..8192 || h !in 1..8192 || w.toLong() * h > 32_000_000L ||
                    board.width > w || board.height > h) return null
                val sample = (maxOf(w, h) + 1999) / 2000
                val options = reader.defaultReadParam.apply { setSourceSubsampling(sample, sample, 0, 0) }
                return Sheet(index, reader.read(0, options).toComposeImageBitmap(), sample)
            } finally {
                reader.dispose()
            }
        }
    }

    fun preview(sheet: Sheet, frame: Int): BitmapPainter? {
        if (sheet.index != board.sheet(frame)) return null
        val x = board.column(frame).toLong() * board.width / sheet.sample
        val y = board.row(frame).toLong() * board.height / sheet.sample
        val w = board.width / sheet.sample
        val h = board.height / sheet.sample
        if (w <= 0 || h <= 0 || x + w > sheet.image.width || y + h > sheet.image.height) return null
        return BitmapPainter(sheet.image, IntOffset(x.toInt(), y.toInt()), IntSize(w, h))
    }
}

private val previewIO = Dispatchers.IO.limitedParallelism(1)

@Composable
internal fun SeekPreview(id: String, seconds: Float?, duration: Double) {
    val frames by produceState<PreviewFrames?>(null, id) {
        value = withContext(previewIO) {
            try { BiliStoryboard.load(id)?.let(::PreviewFrames) } catch (_: RuntimeException) { null }
        }
    }
    val source = frames ?: return
    var loaded by remember(source) { mutableStateOf<PreviewFrames.Sheet?>(null) }
    if (seconds == null || duration <= 0) return
    val frame = source.frame((seconds * 1000).toLong())
    val index = source.sheet(frame)
    LaunchedEffect(source, index) {
        if (loaded?.index == index) return@LaunchedEffect
        delay(110)
        loaded = withContext(previewIO) {
            try { source.decode(index) } catch (_: java.io.IOException) { null } catch (_: RuntimeException) { null }
        }
    }
    val painter = remember(loaded, frame) { loaded?.let { source.preview(it, frame) } } ?: return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fraction = (seconds / duration).toFloat().coerceIn(0f, 1f)
        Image(painter, "播放位置預覽", Modifier.offset(x = (maxWidth - 156.dp) * fraction).size(156.dp, 88.dp))
    }
}
