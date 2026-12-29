package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.rx.RxHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.reactivex.Observable;

import static com.liskovsoft.bilibili.BiliContentPages.API;
import static com.liskovsoft.bilibili.BiliContentPages.data;
import static com.liskovsoft.bilibili.BiliContentPages.items;
import static com.liskovsoft.bilibili.BiliContentService.visible;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;

public final class BiliSpace {
    public enum UploadOrder {
        LATEST("pubdate", "最新發布"), PLAYS("click", "最多播放"), FAVORITES("stow", "最多收藏");

        final String key;
        public final String title;

        UploadOrder(String key, String title) {
            this.key = key;
            this.title = title;
        }

        public BiliGroup load(String mid, String query) {
            return visible(BiliChannels.uploads(mid, key, query.trim(), 1));
        }

        public Observable<MediaGroup> observe(String mid, String query) {
            return BiliContentService.page(() -> load(mid, query));
        }
    }

    private final String key;
    private final String mid;
    private final String owner = BiliSignInService.instance().mid();
    private final String kind;
    private final String id;
    private String indexTitle = "合集與系列";

    BiliSpace(String key) {
        String[] parts = key == null ? new String[0] : key.split(":", -1);
        if ((parts.length != 2 && parts.length != 4) || !"space".equals(parts[0]) || !numeric(parts[1])
                || parts.length == 4 && (!("season".equals(parts[2]) || "series".equals(parts[2])) || !numeric(parts[3])))
            throw new IllegalArgumentException("無效的 UP 主空間識別碼");
        this.key = key;
        mid = parts[1];
        kind = parts.length == 4 ? parts[2] : null;
        id = parts.length == 4 ? parts[3] : null;
    }

    public static String uploader(String videoId) {
        if (!BiliItem.isArchive(videoId)) throw new IllegalArgumentException("影片編號無效");
        BiliSession session = BiliSignInService.instance().currentSession();
        BiliVideoDetails video = BiliVideoDetails.load(videoId);
        String mid = text(video.view.optJSONObject("owner"), "mid");
        if (!numeric(mid)) mid = BiliCommentPage.uploader(video.aid);
        if (session != BiliSignInService.instance().currentSession()) throw new IllegalStateException("登入狀態已變更");
        if (!numeric(mid)) throw new IllegalStateException("無法確認影片的 UP 主");
        return mid;
    }

    public static Observable<List<MediaGroup>> rows(String mid) {
        return rows(mid, UploadOrder.LATEST, "");
    }

    public static Observable<List<MediaGroup>> rows(String mid, UploadOrder order, String query) {
        return RxHelper.create(emitter -> {
            if (!numeric(mid)) throw new IllegalArgumentException("無效的 UP 主編號");
            BiliSpace space = new BiliSpace("space:" + mid);
            BiliGroup uploads = null;
            IllegalStateException uploadError = null;
            try {
                uploads = order.load(mid, query);
            } catch (IllegalStateException unavailable) {
                // The public collection index can still work when archive search is unavailable.
                BiliChannels.check(space.owner);
                uploadError = unavailable;
                space.indexTitle = "合集與系列（投稿暫時無法載入）";
            }
            if (emitter.isDisposed()) return;
            boolean reportUploads = uploads != null && (!uploads.isEmpty() || !query.isEmpty());
            if (reportUploads) emitter.onNext(Collections.singletonList(uploads));
            try {
                BiliGroup folders = visible(space.load(1));
                if (!folders.isEmpty()) emitter.onNext(Collections.singletonList(folders));
                else if (uploadError != null) throw uploadError;
                else if (!reportUploads) emitter.onNext(Collections.singletonList(uploads));
            } catch (IllegalStateException unavailable) {
                if (uploadError != null) throw uploadError;
                if (!reportUploads) throw unavailable;
                BiliChannels.check(space.owner);
                java.util.logging.Logger.getLogger("BiliSpace").warning("無法載入合集與系列");
            }
            emitter.onComplete();
        });
    }

    public static BiliGroup group(String key) {
        return visible(new BiliSpace(key).load(1));
    }

    private BiliGroup load(int page) {
        BiliChannels.check(owner);
        JSONObject result;
        if ("series".equals(kind)) {
            result = BiliContentPages.get("series/archives?mid=" + mid + "&series_id=" + id
                    + "&only_normal=true&sort=desc&pn=" + page + "&ps=30");
        } else {
            Map<String, String> params = new HashMap<>();
            params.put("mid", mid);
            params.put("page_num", String.valueOf(page));
            params.put("page_size", "20");
            if (id != null) {
                params.put("season_id", id);
                params.put("sort_reverse", "false");
            }
            String path = id == null ? "seasons_series_list" : "seasons_archives_list";
            result = data(BiliHttp.wbi(API + "polymer/web-space/" + path, params));
        }
        BiliChannels.check(owner);
        return parse(result, page);
    }

    BiliGroup parse(JSONObject result, int page) {
        JSONObject list = id == null ? result.optJSONObject("items_lists") : result;
        if (list == null) throw new IllegalStateException("缺少合集與系列清單");
        String title;
        List<MediaItem> cards;
        int count;
        if (id == null) {
            title = indexTitle;
            if (!list.has("seasons_list") && !list.has("series_list")) throw new IllegalStateException("缺少合集與系列清單");
            JSONArray seasons = list.has("seasons_list") ? BiliContentPages.rows(list, "seasons_list") : new JSONArray();
            JSONArray series = list.has("series_list") ? BiliContentPages.rows(list, "series_list") : new JSONArray();
            cards = items(seasons, row -> folder(row, "season"));
            cards.addAll(items(series, row -> folder(row, "series")));
            count = seasons.length() + series.length();
        } else {
            JSONObject meta = list.optJSONObject("meta");
            if (meta != null && ((!meta.isNull("mid") && !mid.equals(text(meta, "mid")))
                    || (!meta.isNull(kind + "_id") && !id.equals(text(meta, kind + "_id")))))
                throw new IllegalStateException("合集或系列不符");
            title = BiliItem.clean(text(meta, "title", "name"));
            JSONArray archives = BiliContentPages.rows(list, "archives");
            cards = items(archives, row -> {
                if (BiliChannels.restricted(row)) return null;
                String author = text(row, "mid", "upMid");
                return BiliItem.video(row, new JSONObject(Collections.singletonMap("mid", numeric(author) ? author : mid)), null);
            });
            count = archives.length();
        }
        BiliGroup group = new BiliGroup(MediaGroup.TYPE_CHANNEL, title, cards).reload(key);
        JSONObject info = list.optJSONObject("page");
        if (info != null && count > 0) {
            int size = info.optInt("page_size", info.optInt("size", "series".equals(kind) ? 30 : 20));
            int number = info.optInt("page_num", info.optInt("num", page));
            if (size > 0 && number == page && (long) page * size < info.optLong("total"))
                group.more(key + ":" + (page + 1), () -> load(page + 1));
        }
        return group;
    }

    private BiliItem folder(JSONObject row, String type) {
        JSONObject meta = row.optJSONObject("meta");
        String folderId = text(meta, type + "_id");
        String name = BiliItem.clean(text(meta, "title", "name"));
        if (!numeric(folderId) || name.isEmpty() || (!meta.isNull("mid") && !mid.equals(text(meta, "mid")))) return null;
        String label = "season".equals(type) ? "合集" : "系列";
        int total = meta.optInt("total");
        return BiliItem.folder(key + ":" + type + ":" + folderId,
                label + " · " + name + (total > 0 ? "（" + total + "）" : ""), text(meta, "cover"));
    }
}
