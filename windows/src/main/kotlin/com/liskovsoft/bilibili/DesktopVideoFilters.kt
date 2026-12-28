package com.liskovsoft.bilibili

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import org.json.JSONArray
import org.json.JSONException

internal class DesktopVideoFilters private constructor(
    val minMinutes: Int, val maxMinutes: Int, val keywords: List<String>
) {
    private val terms = keywords.map { it.lowercase() }
    val enabled = minMinutes != 0 || maxMinutes != 0 || keywords.isNotEmpty()

    fun add(input: String): DesktopVideoFilters? {
        val word = input.trim()
        if (word.isEmpty() || word.lowercase() in terms) return null
        return DesktopVideoFilters(minMinutes, maxMinutes, keywords + word)
    }

    fun remove(word: String) = DesktopVideoFilters(minMinutes, maxMinutes, keywords - word)

    fun withMinutes(minimum: String, maximum: String): DesktopVideoFilters? {
        val min = minimum.trim().toIntOrNull() ?: return null
        val max = maximum.trim().toIntOrNull() ?: return null
        if (min < 0 || max < 0 || max != 0 && min > max) return null
        return DesktopVideoFilters(min, max, keywords)
    }

    fun hides(item: MediaItem): Boolean {
        if (!enabled || item.type != MediaItem.TYPE_VIDEO || item.videoId == null) return false
        val duration = item.durationMs
        if (!item.isLive && duration > 0 && (duration < minMinutes * 60_000L ||
                maxMinutes > 0 && duration > maxMinutes * 60_000L)) return true
        if (terms.isEmpty()) return false
        val title = item.title?.lowercase() ?: return false
        return terms.any { title.contains(it) }
    }

    fun encode(): String {
        val data = JSONArray().put(minMinutes).put(maxMinutes)
        keywords.forEach { data.put(it) }
        return data.toString()
    }

    companion object {
        val NONE = DesktopVideoFilters(0, 0, emptyList())

        fun decode(raw: String): DesktopVideoFilters {
            val data = try {
                JSONArray(raw)
            } catch (_: JSONException) {
                return NONE
            }
            val words = (2 until data.length()).mapNotNull { (data.opt(it) as? String)?.trim() }
                .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            val filters = DesktopVideoFilters(0, 0, words)
            return filters.withMinutes(data.optString(0, "0"), data.optString(1, "0")) ?: filters
        }
    }
}
