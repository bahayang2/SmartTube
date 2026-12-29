package com.liskovsoft.bilibili

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import org.json.JSONArray
import org.json.JSONObject

internal object GuestHistory {
    private const val LIMIT = 100
    private val storage by lazy { BiliPlatform("guest_history") }

    private fun recent() = JSONArray(storage.getString("recent", "[]"))

    private fun records(): List<JSONObject> {
        val rows = recent()
        return (0 until minOf(LIMIT, rows.length())).mapNotNull { rows.optJSONObject(it) }
    }

    @Synchronized fun clear() = storage.putString("recent", null)

    private fun JSONObject.historyKey() = BiliHistoryKey(optString("key"), optString("firstPartAlias"))

    @Synchronized fun remove(id: String) {
        require(id.isNotBlank())
        val key = BiliHistoryKey.forCard(id)
        val rows = recent()
        val kept = JSONArray()
        for (i in 0 until rows.length()) {
            val item = rows.optJSONObject(i)
            if (item == null || !key.matchesRemoval(item.historyKey())) kept.put(rows.get(i))
        }
        if (kept.length() != rows.length()) storage.putString("recent", kept.toString())
    }

    @Synchronized fun position(id: String, alias: String? = null): Double {
        val key = BiliHistoryKey(id, alias)
        return records().firstOrNull { key.matches(it.historyKey()) }
            ?.optInt("progress")?.toDouble() ?: 0.0
    }

    @Synchronized fun markWatched(item: MediaItem) {
        val id = requireNotNull(item.videoId)
        require(!item.isLive && BiliItem.isArchive(id))
        val key = BiliHistoryKey.forCard(id)
        val row = records().firstOrNull { key.matchesCard(it.historyKey()) } ?: JSONObject()
            .put("key", id).put("bvid", BiliVideoDetails.bvid(id))
            .put("title", item.title.orEmpty().ifBlank { id }.take(300))
            .put("cover", coverUrl(item.cardImageUrl)).put("author", item.author?.take(100))
            .put("mid", item.channelId).put("pubdate", item.publishedDate / 1000)
        if (row.optInt("duration") <= 0 && item.durationMs > 0) row.put("duration", item.durationMs / 1000)
        store(row, row.optInt("duration").takeIf { it > 0 } ?: -1, key.afterMark(row.historyKey()))
    }

    private fun coverUrl(value: String?) = value.orEmpty().substringBefore('?').substringBefore('#').take(1024)

    fun entry(id: String, info: StreamPlan, item: MediaItem?): JSONObject {
        val data = BiliVideoDetails.load(id)
        val cover = item?.cardImageUrl?.takeIf { it.isNotBlank() }
            ?: data.episode?.let { BiliItem.firstImage(it, "cover") }
            ?: data.pages?.optJSONObject(data.index)?.let { BiliItem.firstImage(it, "first_frame") }
            ?: BiliItem.firstImage(data.view, "pic", "cover")
        val photo = coverUrl(cover)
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

    @Synchronized fun save(entry: JSONObject, seconds: Int, alias: String? = null) {
        store(entry, seconds, BiliHistoryKey(entry.getString("key"), alias))
    }

    private fun store(entry: JSONObject, seconds: Int, key: BiliHistoryKey) {
        val latest = JSONObject(entry.toString()).put("progress", seconds)
            .put("key", key.id).put("firstPartAlias", key.alias)
        val rows = JSONArray().put(latest)
        for (item in records()) {
            val previous = item.historyKey()
            val updated = previous.updatedFor(key)
            if (updated.id == key.id || updated.id == key.alias) {
                if (latest.optString("cover").isBlank()) latest.put("cover", item.optString("cover"))
            } else if (rows.length() < LIMIT) {
                if (updated !== previous) item.put("key", updated.id).remove("firstPartAlias")
                rows.put(item)
            }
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
