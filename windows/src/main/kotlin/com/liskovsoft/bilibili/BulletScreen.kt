package com.liskovsoft.bilibili

import java.util.concurrent.ArrayBlockingQueue

internal class BulletScreen {
    private data class Line(val text: String, val width: Int, val color: String, val lane: Int, val fixed: Boolean, val start: Long)
    private val active = ArrayList<Line>()
    private val available = LongArray(13)
    private var previous = -1L
    private val live = ArrayBlockingQueue<Danmaku>(80)
    @Volatile var segment: DanmakuSegment? = null
    val animating get() = active.isNotEmpty()

    fun receive(item: Danmaku) {
        if (!live.offer(item)) {
            live.poll()
            live.offer(item)
        }
    }

    fun clear() {
        active.clear()
        available.fill(0)
        previous = -1
        live.clear()
    }

    private fun add(item: Danmaku, time: Long) {
        val fixed = item.mode == 4 || item.mode == 5
        val lanes = when (item.mode) {
            4 -> 10..12
            5 -> 0..2
            else -> 0..9
        }
        val lane = lanes.firstOrNull { available[it] <= time } ?: return
        val text = item.text.take(100).replace('\\', '＼').replace('{', '｛').replace('}', '｝')
            .filterNot { it.isISOControl() }
        if (text.isBlank()) return
        val width = text.codePointCount(0, text.length) * 30
        val rgb = item.color
        val bgr = ((rgb and 255) shl 16) or (rgb and 0xff00) or (rgb ushr 16)
        val color = bgr.toString(16).padStart(6, '0')
        active.add(Line(text, width, color, lane, fixed, time))
        available[lane] = time + if (fixed) 4000L else (width + 65L) * 5L
    }

    fun render(time: Long): String {
        if (previous >= 0 && (time < previous - 300 || time > previous + 1500)) clear()
        previous = time
        segment?.advance(time) { add(it, time) }
        while (true) add(live.poll() ?: break, time)
        val lines = active.iterator()
        return buildString {
            while (lines.hasNext()) {
                val line = lines.next()
                val age = (time - line.start).coerceAtLeast(0)
                val x = if (line.fixed) 640 else 1280 - age / 5
                if ((line.fixed && age > 3950) || x < -line.width) {
                    lines.remove()
                    continue
                }
                val y = if (line.lane >= 10) 584 - (line.lane - 10) * 39 else 18 + line.lane * 39
                if (isNotEmpty()) append('\n')
                append("{\\an").append(if (line.fixed) 8 else 7).append("\\pos(").append(x).append(',').append(y)
                append(")\\q2\\fs29\\bord1.5\\shad0\\c&H").append(line.color).append("&}").append(line.text)
            }
        }
    }
}
