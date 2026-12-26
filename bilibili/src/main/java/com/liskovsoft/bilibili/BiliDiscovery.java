package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import io.reactivex.Observable;

import static com.liskovsoft.bilibili.BiliContentPages.*;
import static com.liskovsoft.bilibili.BiliDiscovery.Zone.*;
import static com.liskovsoft.mediaserviceinterfaces.data.MediaGroup.TYPE_TRENDING;

/** Official channel_list routes. The TV opens one folder via getGroup, not every feed on entry. */
public final class BiliDiscovery {
    private BiliDiscovery() {}

    enum Zone {
        ALL(0, "全站"),
        ANIME(1, "番劇"), GUOCHUANG(4, "國創"), DOCUMENTARY(3, "紀錄片"),
        MOVIE(2, "電影"), TV(5, "電視劇"), VARIETY(7, "綜藝"),
        CINEPHILE(1001, "影視"), ENT(1002, "娛樂"), MUSIC(1003, "音樂"),
        DANCE(1004, "舞蹈"), DOUGA(1005, "動畫"), PAINTING(1006, "繪畫"),
        KICHIKU(1007, "鬼畜"), GAME(1008, "遊戲"), INFORMATION(1009, "資訊"),
        KNOWLEDGE(1010, "知識"), AI(1011, "人工智慧（AI）"), TECH(1012, "科技數位"),
        CAR(1013, "汽車"), FASHION(1014, "時尚美妝"), HOME(1015, "裝潢房產"),
        OUTDOORS(1016, "戶外潮流"), GYM(1017, "健身"), SPORTS(1018, "體育運動"),
        HANDMAKE(1019, "手作"), FOOD(1020, "美食"), SHORTPLAY(1021, "小劇場"),
        TRAVEL(1022, "旅遊出行"), RURAL(1023, "三農"), ANIMAL(1024, "動物"),
        PARENTING(1025, "親子"), HEALTH(1026, "健康"), EMOTION(1027, "情感"),
        MYSTICISM(1028, "神秘學"), VLOG(1029, "Vlog"), LIFE_JOY(1030, "生活興趣"),
        LIFE_EXPERIENCE(1031, "生活經驗"), LOVE(0, "公益"), HD(0, "超高畫質"), VIDEO_PODCAST(0, "影片播客");

        final int id;
        final String title;
        final String route = name().toLowerCase(Locale.ROOT);

        Zone(int id, String title) {
            this.id = id;
            this.title = title;
        }

        boolean series() { return id > 0 && id < 1000; }
        String key(boolean ranking) { return (ranking ? "discovery:rank:" : "discovery:region:") + route; }
    }

    // channel_list.popular_page_sort, not the full set of feed IDs.
    private static final Zone[] RANKS = {ALL, ANIME, GUOCHUANG, DOCUMENTARY, MOVIE, TV, VARIETY,
            DOUGA, GAME, KICHIKU, MUSIC, DANCE, CINEPHILE, ENT, KNOWLEDGE, TECH, FOOD, CAR, FASHION, SPORTS, ANIMAL};

    public static Observable<List<MediaGroup>> regions() {
        return Observable.just(Arrays.asList(
                choices("知識與科技", false, AI, KNOWLEDGE, TECH, INFORMATION, CAR, MYSTICISM),
                choices("創作與娛樂", false, DOUGA, GAME, KICHIKU, MUSIC, DANCE, CINEPHILE, ENT, SHORTPLAY, PAINTING),
                choices("番劇與影劇", false, ANIME, MOVIE, GUOCHUANG, TV, VARIETY, DOCUMENTARY),
                choices("生活與興趣", false, FOOD, FASHION, ANIMAL, VLOG, HOME, HANDMAKE, PARENTING, EMOTION, LIFE_JOY, LIFE_EXPERIENCE),
                choices("運動與戶外", false, SPORTS, GYM, HEALTH, OUTDOORS, TRAVEL, RURAL),
                choices("精選專區", false, LOVE, HD, VIDEO_PODCAST)));
    }

    public static Observable<List<MediaGroup>> rankings() {
        return Observable.just(Arrays.asList(
                choices("全站與影劇排行", true, Arrays.copyOfRange(RANKS, 0, 7)),
                choices("創作與娛樂排行", true, Arrays.copyOfRange(RANKS, 7, 14)),
                choices("知識與生活排行", true, Arrays.copyOfRange(RANKS, 14, RANKS.length))));
    }

    private static MediaGroup choices(String title, boolean ranking, Zone... zones) {
        List<MediaItem> items = new ArrayList<>();
        for (Zone zone : zones) items.add(BiliItem.folder(zone.key(ranking), zone.title, ""));
        return new BiliGroup(TYPE_TRENDING, title, items);
    }

    public static BiliGroup group(String key) {
        for (Zone zone : RANKS) {
            if (zone.key(true).equals(key)) return ranking(zone);
        }
        for (Zone zone : Zone.values()) {
            if (zone == ALL || !zone.key(false).equals(key)) continue;
            return BiliContentService.visible(zone.id >= 1000 ? region(zone.id, key, 1) : catalogue(zone, 1));
        }
        throw new IllegalArgumentException("無效的分區或排行榜");
    }

    private static BiliGroup ranking(Zone zone) {
        JSONObject response;
        if (zone.series()) {
            String path = zone == ANIME ? "web/rank/list" : "season/rank/web/list";
            response = BiliHttp.get(BiliSeries.API + path + "?day=3&season_type=" + zone.id);
        } else {
            response = BiliHttp.get(API + "web-interface/ranking/v2?rid=" + zone.id + "&type=all");
        }
        return rankingPage(zone, response);
    }

    static BiliGroup rankingPage(Zone zone, JSONObject response) {
        JSONObject data = response.optJSONObject(zone == ANIME ? "result" : "data");
        if (data == null) throw new IllegalStateException("缺少排行榜資料");
        List<MediaItem> cards = indexedItems(rows(data, "list"), (row, i) -> {
            String title = BiliItem.text(row, "title");
            if (title.isEmpty()) return null;
            try {
                // The rank is display-only; never store it in the shared playback cache.
                JSONObject card = new JSONObject(row, new String[]{"bvid", "state", "is_ad", "owner", "pic",
                        "duration", "pubdate", "dimension", "season_id", "badge", "new_ep", "cover"});
                card.put("title", row.optInt("rank", i + 1) + ". " + title);
                if (zone.series()) return BiliItem.series(card);
                BiliItem item = BiliItem.video(card);
                if (item != null) BiliVideoDetails.remember(row);
                return item;
            } catch (JSONException e) {
                throw new IllegalStateException("排行榜格式錯誤", e);
            }
        });
        return snapshot(new BiliGroup(TYPE_TRENDING, zone.title + "排行榜", cards).reload(zone.key(true)), 0);
    }

    static BiliGroup region(int rid, String key, int page) {
        Zone zone = null;
        for (Zone candidate : Zone.values()) {
            if (candidate.id == rid) zone = candidate;
        }
        String title = zone == null ? "分區 " + rid : zone.title;
        if (zone == AI && key.startsWith("region:")) title = Region.AI.title;
        JSONArray list;
        try {
            list = rows(get("web-interface/region/feed/rcmd?from_region=" + rid
                    + "&request_cnt=15&device=web&plat=30&display_id=" + page), "archives");
        } catch (IllegalStateException unavailable) {
            // Public channel pages also render the first batch when the feed API is unavailable.
            if (page != 1 || zone == null || !"Bilibili HTTP 412".equals(unavailable.getMessage())) throw unavailable;
            String html = BiliHttp.text("https://www.bilibili.com/c/" + zone.route + "/");
            list = BiliRegionCards.parse(html);
            if (list.length() == 0) throw unavailable;
            return new BiliGroup(TYPE_TRENDING, title, items(list, BiliItem::video)).reload(key);
        }
        BiliGroup group = new BiliGroup(TYPE_TRENDING, title, items(list, BiliItem::video)).reload(key);
        if (list.length() > 0 && page < 100)
            group.more(key + ":" + (page + 1), () -> region(rid, key, page + 1));
        return group;
    }

    private static BiliGroup catalogue(Zone zone, int page) {
        String key = zone.key(false);
        JSONObject data;
        List<MediaItem> cards;
        boolean more;
        switch (zone) {
            case LOVE:
                JSONObject video = get("charity/index/v2").optJSONObject("video");
                if (video == null) throw new IllegalStateException("缺少公益影片");
                cards = items(rows(video, "video_info"), row -> BiliItem.video(row.optJSONObject("arc_info")));
                more = false;
                break;
            case HD:
                data = get("activity_components/eva_operation/list?source_id=29ERA1wloghvjau00&pn=" + page + "&ps=20");
                cards = items(rows(data, "list"), BiliDiscovery::hdVideo);
                JSONObject paging = data.optJSONObject("page");
                more = paging != null && page * 20L < paging.optLong("total");
                break;
            case VIDEO_PODCAST:
                data = get("v3/fav/resource/list?media_id=3628308062&pn=" + page + "&ps=20&order=mtime&type=0&tid=0&platform=web");
                cards = items(rows(data, "medias"), row -> row.optInt("type") == 2 && (row.optInt("attr") & 1) == 0
                        ? BiliItem.video(row) : null);
                more = flag(data, "has_more");
                break;
            default:
                data = data(BiliHttp.get(BiliSeries.API + "season/index/result?season_type=" + zone.id
                        + "&type=1&page=" + page + "&pagesize=20&order=2&sort=0"));
                cards = items(rows(data, "list"), BiliItem::series);
                more = flag(data, "has_next");
        }
        BiliGroup group = new BiliGroup(TYPE_TRENDING, zone.title, cards).reload(key);
        if (more) group.more(key + ":" + (page + 1), () -> catalogue(zone, page + 1));
        return group;
    }

    private static BiliItem hdVideo(JSONObject row) {
        JSONObject video = row.optJSONObject("object");
        if (video == null || row.optInt("object_type") != 1) return null;
        try {
            return BiliItem.video(video.put("bvid", row.optString("object_id")));
        } catch (JSONException e) {
            throw new IllegalStateException("超高畫質影片格式錯誤", e);
        }
    }
}
