package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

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
        if (!BiliItem.isArchive(id)) {
            throw new IllegalArgumentException("影片編號無效");
        }
        return id.substring(0, 12);
    }

    private static final LinkedHashMap<String, JSONObject> archives = new LinkedHashMap<>();
    private static final Map<String, Lookup> pending = new HashMap<>();
    private static Lookup last;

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
        synchronized (archives) {
            archives.clear();
            pending.clear();
            last = null;
        }
    }

    static final class PlayerRequest {
        private final BiliSession session = BiliSignInService.instance().currentSession();
        final BiliVideoDetails video;
        private JSONObject verifiedPlayer;

        PlayerRequest(String id) {
            video = load(id, this);
        }

        JSONObject player() {
            if (session != BiliSignInService.instance().currentSession()) {
                throw new IllegalStateException("登入狀態已變更");
            }
            if (verifiedPlayer != null) return verifiedPlayer;
            return requestPlayer(video.bvid, Long.toString(video.cid), video.episode == null ? null : video.id.substring(3));
        }
    }

    private static String idField(String key) {
        return BiliItem.numeric(key) ? "aid" : "bvid";
    }

    private static JSONObject requestPlayer(String key, String cid, String episode) {
        Map<String, String> params = new HashMap<>();
        params.put(idField(key), key);
        params.put("cid", cid);
        if (episode != null) params.put("ep_id", episode);
        return BiliHttp.wbi(API + "player/wbi/v2", params).optJSONObject("data");
    }

    static BiliVideoDetails load(String id) {
        return load(id, null);
    }

    static String cachedFirstPart(String bvid) {
        synchronized (archives) {
            if (last == null || !bvid.equals(last.key) || pending.containsKey(bvid)
                    || last.session != BiliSignInService.instance().currentSession()) return null;
            JSONArray pages = last.video.pages;
            JSONObject first = pages == null ? null : pages.optJSONObject(0);
            long cid = first == null ? 0 : first.optLong("cid");
            return cid > 0 ? bvid + ":" + cid : null;
        }
    }

    static String resolveAid(String aid) {
        if (aid == null || !aid.matches("[1-9][0-9]{0,17}")) throw new IllegalArgumentException("影片編號無效");
        BiliSession session = BiliSignInService.instance().currentSession();
        JSONObject archive = fetch(aid, aid, null);
        if (archive == null || !aid.equals(archive.optString("aid"))) throw new IllegalStateException("無法確認影片資料");
        String bv = archive.optString("bvid");
        if (bv.length() != 12 || !BiliItem.isArchive(bv)) throw new IllegalStateException("無法確認影片資料");
        Lookup lookup = new Lookup(bv, session);
        lookup.video = new BiliVideoDetails(bv, archive);
        lookup.loadedAt = System.nanoTime();
        synchronized (archives) {
            if (session != BiliSignInService.instance().currentSession()) throw new IllegalStateException("登入狀態已變更");
            last = lookup;
        }
        return bv;
    }

    private static BiliVideoDetails load(String id, PlayerRequest request) {
        String key = BiliSeries.isEpisode(id) ? id : bvid(id);
        BiliSession session = request == null ? BiliSignInService.instance().currentSession() : request.session;
        Lookup lookup;
        synchronized (archives) {
            lookup = pending.get(key);
            if (lookup == null && last != null && key.equals(last.key)) lookup = last;
            if (lookup == null || lookup.session != session) lookup = new Lookup(key, session);
            pending.put(key, lookup);
            lookup.users++;
        }
        try {
            return lookup.load(id, request);
        } finally {
            synchronized (archives) {
                if (--lookup.users == 0 && pending.get(key) == lookup) {
                    pending.remove(key);
                    if (lookup.video != null) last = lookup;
                }
            }
        }
    }

    private static final class Lookup {
        final String key;
        final BiliSession session;
        int users;
        BiliVideoDetails video;
        long loadedAt;

        Lookup(String key, BiliSession session) {
            this.key = key;
            this.session = session;
        }

        synchronized BiliVideoDetails load(String id, PlayerRequest request) {
            if (session != BiliSignInService.instance().currentSession()) {
                throw new IllegalStateException("登入狀態已變更");
            }
            if (video != null && (id.equals(key) || video.multiple() || id.equals(key + ":" + video.cid))
                    && System.nanoTime() - loadedAt < 30_000_000_000L) {
                return id.equals(video.id) ? video : new BiliVideoDetails(id, video.view);
            }
            video = new BiliVideoDetails(id, fetch(id, key, request));
            loadedAt = System.nanoTime();
            return video;
        }
    }

    private static JSONObject fetch(String id, String key, PlayerRequest request) {
        boolean pgc = BiliSeries.isEpisode(id);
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
                archive = BiliHttp.get(API + "web-interface/view?" + idField(key) + "=" + key).optJSONObject("data");
            } catch (IllegalStateException unavailable) {
                if (!"Bilibili HTTP 412".equals(unavailable.getMessage())) throw unavailable;
                if (archive == null) archive = playerArchive(id, key, request);
            }
        }
        return archive;
    }

    // A page list alone has no archive ID. Cross-check the selected part with the player.
    private static JSONObject playerArchive(String id, String key, PlayerRequest request) {
        JSONArray pages = BiliHttp.get(API + "player/pagelist?" + idField(key) + "=" + key).optJSONArray("data");
        String wanted = id.equals(key) ? null : id.substring(key.length() + 1);
        for (int i = 0; pages != null && i < pages.length(); i++) {
            JSONObject page = pages.optJSONObject(i);
            if (page == null || page.optInt("page") != i + 1 || page.optLong("cid") <= 0) continue;
            String cid = page.optString("cid");
            if (wanted == null ? i != 0 : !wanted.equals(cid)) continue;
            JSONObject player = requestPlayer(key, cid, null);
            JSONObject archive = verifiedArchive(key, pages, i, player);
            if (request != null) request.verifiedPlayer = player;
            return archive;
        }
        throw new IllegalStateException("找不到指定的分 P");
    }

    static JSONObject verifiedArchive(String key, JSONArray pages, int index, JSONObject player) {
        JSONObject page = pages.optJSONObject(index);
        String bv = player != null ? player.optString("bvid") : "";
        if (page == null || player == null || !key.equals(player.optString(idField(key)))
                || bv.length() != 12 || !BiliItem.isArchive(bv)
                || player.optLong("aid") <= 0 || player.optLong("cid") <= 0
                || page.optLong("cid") != player.optLong("cid") || player.optInt("page_no") != index + 1
                || BiliContentPages.flag(player, "is_ugc_pay_preview")
                || BiliContentPages.flag(player, "is_upower_exclusive")) {
            throw new IllegalStateException("無法確認影片資料或播放權限");
        }
        Map<String, Object> view = new HashMap<>();
        view.put("bvid", bv);
        view.put("aid", player.optLong("aid"));
        view.put("pages", pages);
        view.put("title", pages.length() == 1 && !BiliItem.text(page, "part").isEmpty() ? page.optString("part") : bv);
        return new JSONObject(view);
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

    long lastPlayTime(JSONObject player) {
        if (player == null || cid <= 0 || player.optLong("last_play_cid") != cid) return 0;
        return player.optLong("last_play_time");
    }

    int progress(JSONObject player) {
        if (seconds <= 0) return 0;
        long ms = lastPlayTime(player);
        if (ms == -1) return 100;
        return (int) Math.min(100, Math.max(0, ms) / (seconds * 10L));
    }
}
