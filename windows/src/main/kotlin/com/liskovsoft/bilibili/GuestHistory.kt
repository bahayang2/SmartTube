package com.liskovsoft.bilibili

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import org.json.JSONArray
import org.json.JSONObject

internal object GuestHistory {
    private const val LIMIT = 100
    private val storage by lazy { BiliPlatform("guest_history") }

    private fun records(): List<JSONObject> {
        val rows = JSONArray(storage.getString("recent", "[]"))
        return (0 until minOf(LIMIT, rows.length())).mapNotNull { rows.optJSONObject(it) }
    }

    @Synchronized fun clear() = storage.putString("recent", null)

    @Synchronized fun position(id: String): Double =
        records().firstOrNull { it.optString("key") == id }?.optInt("progress")?.toDouble() ?: 0.0

    fun entry(id: String, info: StreamPlan, item: MediaItem?): JSONObject {
        val data = BiliVideoDetails.load(id)
        val cover = item?.cardImageUrl?.takeIf { it.isNotBlank() }
            ?: data.episode?.let { BiliItem.firstImage(it, "cover") }
            ?: data.pages?.optJSONObject(data.index)?.let { BiliItem.firstImage(it, "first_frame") }
            ?: BiliItem.firstImage(data.view, "pic", "cover")
        val photo = cover.orEmpty().substringBefore('?').substringBefore('#').take(1024)
        val row = JSONObject().put("key", id).put("title", (item?.title ?: info.info.title ?: id).take(300))
            .put("cover", photo).put("author", info.info.author?.take(100)).put("mid", info.info.channelId)
        if (data.episode != null) {
            row.put("id", id.substringAfter(':')).put("aid", data.aid).put("cid", data.cid)
                .put("season_id", data.view.optString("season_id")).put("show_title", row.optString("title"))
                .put("title", info.info.author).put("duration", info.info.mediaDurationMs)
        } else {
            row.put("bvid", data.bvid).put("duration", info.info.mediaDurationMs / 1000)
        }
        return row
    }

    @Synchronized fun save(entry: JSONObject, seconds: Int) {
        val key = entry.getString("key")
        val latest = JSONObject(entry.toString()).put("progress", seconds)
        val rows = JSONArray().put(latest)
        for (item in records()) {
            if (item.optString("key") == key) {
                if (latest.optString("cover").isBlank()) latest.put("cover", item.optString("cover"))
            } else if (rows.length() < LIMIT) rows.put(item)
        }
        storage.putString("recent", rows.toString())
    }

    @Synchronized fun group(): MediaGroup {
        val entries = records().mapNotNull { row ->
            val id = row.optString("key")
            val item = if (BiliSeries.isEpisode(id)) {
                val episode = BiliItem.episode(row, row) ?: return@mapNotNull null
                val progress = row.optInt("progress")
                val length = episode.durationMs / 1000
                object : MediaItem by episode {
                    override fun getStartTimeSeconds() = if (progress < length) progress.coerceAtLeast(0) else 0
                    override fun getPercentWatched() = (100L * progress / length.coerceAtLeast(1)).coerceIn(0, 100).toInt()
                }
            } else BiliItem.video(row, null, id.substringAfter(':', "").ifEmpty { null })
            item?.takeIf { it.videoId == id }
        }
        return BiliGroup(MediaGroup.TYPE_HISTORY, "本機觀看紀錄", entries)
    }
}
