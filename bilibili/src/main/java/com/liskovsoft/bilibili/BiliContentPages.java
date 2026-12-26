package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.liskovsoft.mediaserviceinterfaces.data.MediaGroup.*;

final class BiliContentPages {
    static final String API = "https://api.bilibili.com/x/";
    private static final String WEB = "web-interface/";

    private BiliContentPages() {}

    static JSONObject data(JSONObject root) {
        JSONObject data = root.optJSONObject("data");
        if (data == null) throw new IllegalStateException("Bilibili 未提供內容資料");
        return data;
    }

    static JSONObject get(String path) {
        return data(BiliHttp.get(API + path));
    }

    static JSONArray rows(JSONObject data, String field) {
        JSONArray rows = data.optJSONArray(field);
        if (rows == null && !data.has(field)) throw new IllegalStateException("Bilibili 缺少清單：" + field);
        if (rows == null && !data.isNull(field)) throw new IllegalStateException("Bilibili 清單格式錯誤：" + field);
        return rows != null ? rows : new JSONArray();
    }

    static boolean flag(JSONObject row, String key) {
        return row != null && (row.optBoolean(key) || row.optInt(key) != 0);
    }

    static List<MediaItem> items(JSONArray rows, Function<JSONObject, BiliItem> parse) {
        List<MediaItem> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            BiliItem item = parse.apply(row);
            if (item != null && seen.add(item.getVideoId() != null ? item.getVideoId() : item.getChannelId()))
                result.add(item);
        }
        return result;
    }

    static BiliGroup recommended(int page) {
        Map<String, String> params = new HashMap<>();
        params.put("feed_version", "V8");
        params.put("homepage_ver", "1");
        params.put("web_location", "1430650");
        params.put("ps", "15");
        params.put("fresh_idx", String.valueOf(page - 1));
        params.put("fresh_idx_1h", String.valueOf(page - 1));
        params.put("fresh_type", page > 1 ? "4" : "0");
        params.put("brush", String.valueOf(page));
        params.put("fetch_row", String.valueOf(1 + (page - 1) * 3));
        JSONObject data = data(BiliHttp.wbi(API + WEB + "wbi/index/top/feed/rcmd", params));
        JSONArray rows = rows(data, "item");
        BiliGroup group = new BiliGroup(TYPE_RECOMMENDED, "為你推薦",
                items(rows, row -> "av".equals(row.optString("goto")) ? BiliItem.video(row) : null)).reload("home");
        if (rows.length() > 0 && !flag(data, "no_more") && page < 100)
            group.more("home:" + (page + 1), () -> recommended(page + 1));
        return group;
    }

    static BiliGroup popular(int page, boolean shorts) {
        return popularPage(get(WEB + "popular?ps=20&pn=" + page), page, shorts);
    }

    static BiliGroup popularPage(JSONObject data, int page, boolean shorts) {
        JSONArray rows = rows(data, "list");
        // Paid episodes redirect to the series player, not the archive DASH endpoint.
        List<MediaItem> items = items(rows, row -> {
            if (flag(row.optJSONObject("rights"), "pay")
                    && row.optString("redirect_url").startsWith("https://www.bilibili.com/bangumi/play/")) return null;
            return BiliItem.video(row);
        });
        if (shorts) items.removeIf(item -> item.getDurationMs() <= 0 || item.getDurationMs() > 180000);
        String key = shorts ? "shorts" : "popular";
        BiliGroup group = new BiliGroup(shorts ? TYPE_SHORTS : TYPE_TRENDING,
                shorts ? "熱門短片" : "熱門影片", items).reload(key);
        if (rows.length() > 0 && (data.has("no_more") ? !flag(data, "no_more") : rows.length() == 20))
            group.more(key + ":" + (page + 1), () -> popular(page + 1, shorts));
        return group;
    }

    enum Region {
        MUSIC(3, TYPE_MUSIC, "音樂"), GAMES(4, TYPE_GAMING, "遊戲"), SPORTS(234, TYPE_SPORTS, "運動排行"),
        NEWS(202, TYPE_NEWS, "資訊"), ANIMATION(1, TYPE_KIDS_HOME, "動畫"), KNOWLEDGE(36, TYPE_TRENDING, "知識"),
        TECH(188, TYPE_TRENDING, "科技"), LIFE(160, TYPE_TRENDING, "生活"), FILM(181, TYPE_TRENDING, "影視"),
        FOOD(211, TYPE_TRENDING, "美食"), AI(1011, TYPE_TRENDING, "人工智慧");

        final int rid, type;
        final String title;

        Region(int rid, int type, String title) {
            this.rid = rid;
            this.type = type;
            this.title = title;
        }

        BiliGroup load() {
            return region(rid, 1);
        }
    }

    static BiliGroup region(int rid, int page) {
        String title = "分區 " + rid;
        int type = TYPE_TRENDING;
        for (Region region : Region.values()) {
            if (region.rid == rid) {
                title = region.title;
                type = region.type;
                break;
            }
        }
        String key = "region:" + rid;
        if (rid < 1000) {
            // newlist echoes pn but repeats the same latest archives. Page a single
            // snapshot; sports has a ranking but no parent archives on newlist.
            JSONArray rows = rid == Region.SPORTS.rid
                    ? rows(get(WEB + "ranking/v2?rid=" + rid + "&type=all"), "list")
                    : rows(get(WEB + "newlist?rid=" + rid + "&pn=1&ps=50"), "archives");
            return snapshot(new BiliGroup(type, title, items(rows, BiliItem::video)).reload(key), 0);
        }
        String path = "region/feed/rcmd?from_region=" + rid + "&request_cnt=15&device=web&plat=30&display_id=" + page;
        JSONArray rows = rows(get(WEB + path), "archives");
        BiliGroup group = new BiliGroup(type, title, items(rows, BiliItem::video)).reload(key);
        if (rows.length() > 0 && page < 100)
            group.more(key + ":" + (page + 1), () -> region(rid, page + 1));
        return group;
    }

    static BiliGroup snapshot(BiliGroup source, int start) {
        List<MediaItem> items = source.getMediaItems();
        int end = Math.min(items.size(), start + 20);
        String key = source.getReloadPageKey();
        BiliGroup page = new BiliGroup(source.getType(), source.getTitle(), items.subList(start, end)).reload(key);
        if (end < items.size()) page.more(key + ":" + end, () -> snapshot(source, end));
        return page;
    }

    static BiliGroup live(int area, int page) {
        JSONObject data = data(BiliHttp.get("https://api.live.bilibili.com/room/v3/area/getRoomList?platform=web"
                + "&parent_area_id=" + area + "&area_id=0&sort_type=online&page=" + page + "&page_size=20"));
        JSONArray rows = rows(data, "list");
        BiliGroup group = new BiliGroup(TYPE_LIVE, area == 2 ? "遊戲直播" : "熱門直播",
                items(rows, BiliItem::live)).reload("live-area:" + area);
        if (rows.length() > 0 && data.optLong("count", rows.length() == 20 ? Long.MAX_VALUE : 0) > 20L * page)
            group.more("live-area:" + area + ":" + (page + 1), () -> live(area, page + 1));
        return group;
    }
}
