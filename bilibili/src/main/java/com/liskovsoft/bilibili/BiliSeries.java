package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import io.reactivex.Observable;

import static com.liskovsoft.bilibili.BiliContentPages.flag;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;

/** Season folders open the TV playlist view; only episodes carry playable IDs. */
public final class BiliSeries {
    static final String API = "https://api.bilibili.com/pgc/";
    private static final String[] TYPES = {"", "番劇", "電影", "紀錄片", "國創", "電視劇"};

    private BiliSeries() {}

    public static Observable<List<MediaGroup>> rows() {
        // BrowsePresenter retains this observable across sign-in changes.
        return Observable.defer(() -> BiliSignInService.instance().isSigned()
                ? BiliContentService.sections(() -> group("pgc:follow:1"), () -> group("pgc:follow:2"),
                        () -> index(1), () -> index(4), () -> index(2), () -> index(5), () -> index(3))
                : BiliContentService.sections(() -> index(1), () -> index(4), () -> index(2),
                        () -> index(5), () -> index(3)));
    }

    private static BiliGroup index(int type) {
        return group("pgc:index:" + type);
    }

    public static BiliGroup group(String key) {
        if (key != null && key.matches("pgc:(index:[1-5]|follow:[12])")) {
            String owner = key.startsWith("pgc:follow:") ? BiliChannels.account() : BiliSignInService.instance().mid();
            return BiliContentService.visible(page(key, owner, 1));
        }
        String seasonId = seasonId(key);
        JSONObject season = season("season_id=" + seasonId);
        if (!seasonId.equals(text(season, "season_id"))) throw new IllegalStateException("作品編號不符");
        return BiliContentPages.snapshot(episodes(season), 0);
    }

    private static BiliGroup page(String key, String owner, int page) {
        BiliChannels.check(owner);
        int type = key.charAt(key.length() - 1) - '0';
        boolean followed = key.startsWith("pgc:follow:");
        JSONObject data = followed
                ? BiliContentPages.get("space/bangumi/follow/list?type=" + type + "&follow_status=0&pn=" + page
                        + "&ps=20&vmid=" + owner)
                : BiliContentPages.data(BiliHttp.get(API + "season/index/result?season_type=" + type
                        + "&type=1&page=" + page + "&pagesize=20&order=2&sort=0"));
        BiliChannels.check(owner);
        JSONArray list = BiliContentPages.rows(data, "list");
        List<MediaItem> items = BiliContentPages.items(list, BiliItem::series);
        String title = followed ? (type == 1 ? "我的追番 · 更新" : "我的追劇 · 更新") : TYPES[type];
        BiliGroup group = new BiliGroup(MediaGroup.TYPE_MOVIES, title, items).reload(key);
        if (list.length() > 0 && (followed ? page * 20L < data.optLong("total") : flag(data, "has_next")))
            group.more(key + ":" + (page + 1), () -> page(key, owner, page + 1));
        return group;
    }

    private static String seasonId(String key) {
        if (key == null || !key.startsWith("pgc:") || !numeric(key.substring(4)))
            throw new IllegalArgumentException("作品編號無效");
        return key.substring(4);
    }

    public static boolean isFollowing(String key) {
        String id = seasonId(key);
        String owner = BiliChannels.account();
        JSONObject status = BiliHttp.get(API + "view/web/season/user/status?season_id=" + id).optJSONObject("result");
        BiliChannels.check(owner);
        return following(status);
    }

    static boolean following(JSONObject status) {
        if (!flag(status, "login")) throw new IllegalStateException("請重新登入 Bilibili");
        if (!text(status, "follow").matches("[01]")) throw new IllegalStateException("無法確認追番狀態");
        return flag(status, "follow");
    }

    static void follow(String key, boolean follow) {
        String id = seasonId(key);
        BiliActions action = new BiliActions();
        boolean before = isFollowing(key);
        action.checkSession();
        if (before == follow) return;
        if (action.csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
        BiliHttp.post(API + "web/follow/" + (follow ? "add" : "del"),
                "season_id=" + id + "&csrf=" + BiliHttp.encode(action.csrf));
        BiliVideoDetails.clear();
        action.checkSession();
        boolean after = isFollowing(key);
        action.checkSession();
        if (after != follow) throw new IllegalStateException("無法確認追番結果，請重新整理");
    }

    static JSONObject season(String query) {
        JSONObject season = BiliHttp.get(API + "view/web/season?" + query).optJSONObject("result");
        if (!numeric(text(season, "season_id")) || text(season, "title").isEmpty())
            throw new IllegalStateException("無法取得作品資料");
        return season;
    }

    static String badge(JSONObject row) {
        String badge = text(row, "badge");
        return badge.isEmpty() ? null : badge.replace("会员", "會員").replace("独家", "獨家")
                .replace("付费", "付費").replace("预告", "預告").replace("抢先", "搶先");
    }

    static String episodeTitle(JSONObject episode) {
        String title = text(episode, "show_title");
        if (title.isEmpty()) title = ServiceHelper.combineItems(" ", text(episode, "title"), text(episode, "long_title"));
        return title.isEmpty() ? "正片" : BiliItem.clean(title).replaceFirst("^第([0-9]+)话", "第$1話");
    }

    static String episodeId(JSONObject episode) {
        String id = text(episode, "id", "ep_id");
        if (!numeric(id) || (!episode.isNull("ep_id") && !id.equals(text(episode, "ep_id")))
                || flag(episode, "is_view_hide") || episode.optLong("aid") <= 0 || episode.optLong("cid") <= 0)
            return null;
        return "ep:" + id;
    }

    static boolean isEpisode(String id) {
        return id != null && id.startsWith("ep:") && numeric(id.substring(3));
    }

    static JSONObject findEpisode(JSONObject season, String id) {
        if (!numeric(text(season, "season_id"))) throw new IllegalStateException("作品編號無效");
        JSONArray list = BiliContentPages.rows(season, "episodes");
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.optJSONObject(i);
            if (id.equals(episodeId(row))) return row;
        }
        throw new IllegalStateException("找不到指定的集數");
    }

    static BiliGroup episodes(JSONObject season) {
        JSONArray list = BiliContentPages.rows(season, "episodes");
        List<MediaItem> items = BiliContentPages.items(list, row -> BiliItem.episode(season, row));
        for (int i = 0; i < items.size(); i++) {
            BiliItem item = (BiliItem) items.get(i);
            item.inPlaylist(item.getChannelId(), i);
        }
        return new BiliGroup(MediaGroup.TYPE_CHANNEL_UPLOADS, text(season, "title"), items)
                .reload("pgc:" + text(season, "season_id"));
    }

    static JSONObject play(BiliVideoDetails video) {
        // Season rights.area_limit is a territory policy ID, not this viewer's decision.
        JSONObject rights = video.view.optJSONObject("rights");
        if (flag(video.view.optJSONObject("user_status"), "area_limit")
                || flag(video.episode.optJSONObject("rights"), "area_limit"))
            throw new IllegalStateException("此集在目前所在地區無法播放");
        if (rights != null && rights.has("can_watch") && !flag(rights, "can_watch"))
            throw new IllegalStateException("目前帳號沒有此作品的播放權限");
        JSONObject response = BiliHttp.get(API + "player/web/playurl?ep_id=" + video.id.substring(3)
                + "&cid=" + video.cid + "&avid=" + video.aid + "&qn=127&fnver=0&fnval=4048&fourk=1");
        return authorized(response.optJSONObject("result"));
    }

    static JSONObject authorized(JSONObject play) {
        if (play == null || play.optInt("code", -1) != 0 || play.optInt("error_code", -1) != 0
                || !text(play, "is_preview").matches("0|false") || flag(play, "area_limit")
                || play.has("can_watch") && !flag(play, "can_watch"))
            throw new IllegalStateException("無法播放完整內容，請確認登入、大會員、購買或地區權限");
        if (!text(play, "is_drm").matches("0|false"))
            throw new IllegalStateException("此集受 DRM 保護，請使用 Bilibili 官方播放器");
        if (play.optJSONObject("dash") == null) throw new IllegalStateException("此集沒有可播放的 DASH 串流");
        return play;
    }
}
