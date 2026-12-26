package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;

/** One verified archive part or PGC episode. */
final class BiliVideoDetails {
    static final String API = "https://api.bilibili.com/x/";
    final String id;
    final String bvid;
    final long aid;
    final long cid;
    final JSONObject view;
    final JSONObject episode;
    final JSONArray pages;
    final int index;
    final int seconds;

    static String bvid(String id) {
        if (id == null || !id.matches("BV[a-zA-Z0-9]{10}(:[1-9][0-9]*)?")) {
            throw new IllegalArgumentException("影片編號無效");
        }
        return id.substring(0, 12);
    }

    // The player and suggestions panel open the same archive concurrently.
    private static volatile BiliVideoDetails last;
    private static long loadedAt;
    private static String owner;
    private static final LinkedHashMap<String, JSONObject> archives = new LinkedHashMap<>();

    // Home recommendations identify one part but do not say whether there are others.
    private static long recommendationAid(JSONObject row) {
        if (!"av".equals(row.optString("goto")) || !row.isNull("aid") || !row.isNull("videos")
                || !row.isNull("pages") || !row.optString("redirect_url").isEmpty()
                || BiliContentPages.flag(row.optJSONObject("rights"), "pay")) return 0;
        String id = row.optString("id");
        return id.matches("[1-9][0-9]{0,17}") ? Long.parseLong(id) : 0;
    }

    static void remember(JSONObject row) {
        if (row.optLong("cid") <= 0 || row.optJSONObject("owner") == null || row.optInt("duration") <= 0) return;
        boolean complete = row.optLong("aid") > 0 && row.optInt("videos") == 1;
        if (!complete && recommendationAid(row) <= 0) return;
        String bv = row.optString("bvid");
        synchronized (archives) {
            JSONObject previous = archives.get(bv);
            if (!complete && previous != null && previous.optInt("videos") == 1) return;
            archives.put(bv, row);
            if (archives.size() > 150) archives.remove(archives.keySet().iterator().next());
        }
    }

    static void clear() {
        last = null;
        synchronized (archives) { archives.clear(); }
    }

    static synchronized BiliVideoDetails load(String id) {
        boolean pgc = BiliSeries.isEpisode(id);
        String key = pgc ? id : bvid(id);
        String mid = BiliSignInService.instance().mid();
        BiliVideoDetails cached = last;
        if (cached != null && key.equals(cached.episode == null ? cached.bvid : cached.id) && mid.equals(owner)
                && (id.equals(key) || cached.multiple() || id.equals(key + ":" + cached.cid))
                && System.nanoTime() - loadedAt < 30_000_000_000L) {
            return id.equals(cached.id) ? cached : new BiliVideoDetails(id, cached.view);
        }
        JSONObject archive;
        if (pgc) archive = BiliSeries.season("ep_id=" + id.substring(3));
        else synchronized (archives) {
            archive = archives.get(key);
            if (archive != null && !id.equals(key) && !id.equals(key + ":" + archive.optLong("cid"))) {
                archive = null;
            }
        }
        if (!pgc && (archive == null || archive.optInt("videos") != 1)) {
            try {
                archive = BiliHttp.get(API + "web-interface/view?bvid=" + key).optJSONObject("data");
            } catch (IllegalStateException unavailable) {
                if (archive == null || !"Bilibili HTTP 412".equals(unavailable.getMessage())) throw unavailable;
            }
        }
        BiliVideoDetails result = new BiliVideoDetails(id, archive);
        owner = mid;
        loadedAt = System.nanoTime();
        last = result;
        return result;
    }

    BiliVideoDetails(String id, JSONObject view) {
        this.id = id;
        this.view = view;
        if (BiliSeries.isEpisode(id)) {
            episode = BiliSeries.findEpisode(view, id);
            aid = episode.optLong("aid");
            cid = episode.optLong("cid");
            bvid = BiliItem.text(episode, "bvid");
            seconds = (int) (episode.optLong("duration") / 1000);
            pages = null;
            index = -1;
            return;
        }
        episode = null;
        bvid = bvid(id);
        if (view == null || !bvid.equals(view.optString("bvid"))) {
            throw new IllegalStateException("無法確認影片資料");
        }
        aid = view.isNull("aid") ? recommendationAid(view) : view.optLong("aid");
        if (aid <= 0) throw new IllegalStateException("無法確認影片資料");
        pages = view.optJSONArray("pages");
        boolean implicit = id.equals(bvid);
        long requested = implicit ? view.optLong("cid") : Long.parseLong(id.substring(bvid.length() + 1));
        int selected = -1;
        for (int i = 0; pages != null && i < pages.length(); i++) {
            JSONObject page = pages.optJSONObject(i);
            if (page == null || page.optLong("cid") <= 0) continue;
            if (implicit || page.optLong("cid") == requested) {
                selected = i;
                break;
            }
        }
        cid = selected < 0 ? requested : pages.optJSONObject(selected).optLong("cid");
        if (cid <= 0 || (selected < 0 && ((pages != null && pages.length() > 0) || cid != view.optLong("cid")))) {
            throw new IllegalStateException("找不到指定的分 P");
        }
        index = selected;
        seconds = (index < 0 ? view : pages.optJSONObject(index)).optInt("duration");
    }

    boolean multiple() { return pages != null && pages.length() > 1; }

    String partTitle(int i) {
        return "P" + (i + 1) + " " + pages.optJSONObject(i).optString("part");
    }

    int progress(JSONObject player) {
        if (player == null || seconds <= 0 || player.optLong("last_play_cid") != cid) return 0;
        long ms = player.optLong("last_play_time");
        if (ms == -1) return 100;
        return (int) Math.min(100, Math.max(0, ms) / (seconds * 10L));
    }
}
