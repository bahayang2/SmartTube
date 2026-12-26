package com.liskovsoft.bilibili;

import android.content.Context;
import android.content.SharedPreferences;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.liskovsoft.bilibili.BiliContentPages.*;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;
import static com.liskovsoft.mediaserviceinterfaces.data.MediaGroup.*;

final class BiliChannels {
    enum Order { FOLLOWED, UPDATED, NAME, VIEWED }

    private BiliChannels() {}

    static String account() {
        String mid = BiliSignInService.instance().mid();
        if (!numeric(mid) || BiliSignInService.instance().cookie().isEmpty())
            throw new IllegalStateException("請先登入 Bilibili");
        return mid;
    }

    static void check(String owner) {
        if (!owner.equals(BiliSignInService.instance().mid())) throw new IllegalStateException("登入狀態已變更");
    }

    private static SharedPreferences status(String owner) {
        return BiliServiceManager.context().getSharedPreferences("bili_channels_" + owner, Context.MODE_PRIVATE);
    }

    static List<MediaGroup> sorting(String mid) {
        return Arrays.asList(option(mid, "pubdate", "最新發布"), option(mid, "click", "最多播放"),
                option(mid, "stow", "最多收藏"));
    }

    private static BiliGroup option(String mid, String order, String title) {
        return new BiliGroup(TYPE_CHANNEL, title, Collections.emptyList()).reload("channel:" + mid)
                .more(order, () -> uploads(mid, order, "", 1));
    }

    static BiliGroup uploads(String mid, String order, String query, int page) {
        return uploads(mid, order, query, page, TYPE_CHANNEL);
    }

    static BiliGroup myUploads() {
        return uploads(account(), "pubdate", "", 1, TYPE_MY_VIDEOS);
    }

    // A pinned group may contain public channels the viewer does not follow.
    // Reading their feed must not mark their individual channel pages as viewed.
    static BiliGroup groupFeed(String[] ids) {
        Set<String> channels = new HashSet<>();
        Set<String> seen = new HashSet<>();
        List<MediaItem> videos = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                if (!numeric(id) || !channels.add(id)) continue;
                BiliGroup page = uploads(id, "pubdate", "", 1, TYPE_SUBSCRIPTIONS);
                for (MediaItem video : page.getMediaItems())
                    if (seen.add(video.getVideoId())) videos.add(video);
            }
        }
        videos.sort(Comparator.comparingLong(MediaItem::getPublishedDate).reversed());
        return snapshot(new BiliGroup(TYPE_SUBSCRIPTIONS, "頻道群組", videos), 0);
    }

    private static BiliGroup uploads(String mid, String order, String query, int page, int type) {
        if (!numeric(mid)) throw new IllegalArgumentException("無效的 UP 主編號");
        String owner = BiliSignInService.instance().mid();
        Map<String, String> params = new HashMap<>();
        params.put("mid", mid);
        params.put("pn", String.valueOf(page));
        params.put("ps", "30");
        params.put("order", order);
        if (!query.isEmpty()) params.put("keyword", query);
        JSONObject data = data(BiliHttp.wbi(API + "space/wbi/arc/search", params));
        JSONObject list = data.optJSONObject("list");
        JSONObject meta = data.optJSONObject("page");
        if (list == null || meta == null) throw new IllegalStateException("缺少投稿清單");
        JSONArray rows = rows(list, "vlist");
        List<MediaItem> videos = items(rows, row -> restricted(row) ? null : BiliItem.video(row));
        check(owner);
        if (type == TYPE_CHANNEL && page == 1 && query.isEmpty() && "pubdate".equals(order) && !videos.isEmpty() && numeric(owner))
            status(owner).edit().putLong("view:" + mid, System.currentTimeMillis()).apply();
        String name = videos.isEmpty() ? "" : videos.get(0).getAuthor();
        String title = type == TYPE_MY_VIDEOS ? "我的投稿" : name.isEmpty() ? "投稿" : name + " 的投稿";
        BiliGroup group = new BiliGroup(type, query.isEmpty() ? title : "搜尋：" + query, videos).reload("channel:" + mid);
        if (rows.length() > 0 && 30L * page < meta.optLong("count"))
            group.more(order + ":" + (page + 1), () -> {
                check(owner);
                return uploads(mid, order, query, page + 1, type);
            });
        return group;
    }

    // Neither the following-list red dot nor a general dynamic is proof of a public upload.
    static boolean restricted(JSONObject row) {
        if (row == null || row.optInt("state") != 0 || visibilityDenied(row)) return true;
        JSONObject rights = row.optJSONObject("rights");
        if (rights != null && visibilityDenied(rights)) return true;
        for (String key : RESTRICTED) if (flag(row, key) || flag(rights, key)) return true;
        String badge = text(row.optJSONObject("badge"), "text") + text(row, "badge_text", "badge");
        return badge.matches(".*(充[電电]|[專专][屬属]|付[費费]|[會会][員员]|[僅仅]自己|私密).*");
    }

    private static boolean visibilityDenied(JSONObject row) {
        return !row.optBoolean("visible", true) || row.optInt("visible", 1) == 0
                || !row.optBoolean("is_public", true) || row.optInt("is_public", 1) == 0;
    }

    private static final String[] RESTRICTED = {"is_upower_exclusive", "is_upower_play", "is_charging_arc",
            "is_charging_arc_v2", "is_charging", "is_pay", "pay", "is_private", "private", "is_exclusive",
            "is_lesson_video", "is_locked", "is_vip", "is_deleted", "is_hidden", "is_ad", "is_self_only",
            "is_only_self", "is_pay_video", "is_upower", "is_premiere", "is_charge", "ugc_pay"};

    static BiliItem dynamicVideo(JSONObject post) {
        if (!"DYNAMIC_TYPE_AV".equals(text(post, "type")) || restricted(post)) return null;
        JSONObject modules = post.optJSONObject("modules");
        if (modules == null) return null;
        JSONObject author = modules.optJSONObject("module_author");
        JSONObject dynamic = modules.optJSONObject("module_dynamic");
        if (author == null || restricted(dynamic) || flag(dynamic.optJSONObject("dispute"), "is_locked")) return null;
        JSONObject major = dynamic.optJSONObject("major");
        if (!"MAJOR_TYPE_ARCHIVE".equals(text(major, "type")) || restricted(major)) return null;
        JSONObject archive = major.optJSONObject("archive");
        if (restricted(archive)) return null;
        BiliItem item = BiliItem.video(archive, author, null);
        return item != null && text(author, "mid").equals(item.getChannelId()) ? item : null;
    }

    static String nextOffset(JSONObject data, String offset) {
        String next = text(data, "offset");
        return flag(data, "has_more") && !next.isEmpty() && !next.equals(offset) ? next : null;
    }

    static BiliGroup feed(String owner, String offset) {
        check(owner);
        JSONObject data = get("polymer/web-dynamic/v1/feed/all?platform=web&type=video"
                + (offset.isEmpty() ? "" : "&offset=" + BiliHttp.encode(offset)));
        JSONArray rows = rows(data, "items");
        List<MediaItem> videos = new ArrayList<>();
        Map<String, Long> latest = new HashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject post = rows.optJSONObject(i);
            BiliItem item = dynamicVideo(post);
            if (item == null) continue;
            String mid = item.getChannelId();
            long date = item.getPublishedDate();
            if (date > 0 && date <= System.currentTimeMillis()) latest.merge(mid, date, Math::max);
            videos.add(item);
        }
        check(owner);
        recordUpdates(status(owner), latest);
        BiliGroup group = new BiliGroup(TYPE_SUBSCRIPTIONS, "影片動態", videos);
        String next = nextOffset(data, offset);
        if (next != null) group.more(next, () -> feed(owner, next));
        return group;
    }

    private static synchronized void recordUpdates(SharedPreferences prefs, Map<String, Long> latest) {
        SharedPreferences.Editor edit = prefs.edit();
        for (Map.Entry<String, Long> pair : latest.entrySet()) {
            String key = "upload:" + pair.getKey();
            if (pair.getValue() > prefs.getLong(key, 0)) edit.putLong(key, pair.getValue());
        }
        edit.apply();
    }

    static BiliGroup following(Order order) {
        String owner = account();
        SharedPreferences prefs = status(owner);
        // Refresh from video-only events, retaining earlier public evidence across pages.
        if (order == Order.UPDATED) feed(owner, "");
        Set<String> seen = new HashSet<>();
        List<MediaItem> channels = new ArrayList<>();
        for (int page = 1; ; page++) {
            check(owner);
            JSONObject data = get("relation/followings?vmid=" + owner + "&pn=" + page + "&ps=50&order=desc");
            JSONArray rows = rows(data, "list");
            int before = channels.size();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                String mid = text(row, "mid");
                long latest = prefs.getLong("upload:" + mid, 0);
                BiliItem item = BiliItem.channel(row, latest > prefs.getLong("view:" + mid, 0));
                if (item != null && seen.add(mid)) channels.add(item);
            }
            if (channels.size() == before || page * 50L >= data.optLong("total")) break;
        }
        check(owner);
        switch (order) {
            case NAME:
                channels.sort(Comparator.comparing(MediaItem::getTitle, Collator.getInstance(Locale.TAIWAN)));
                break;
            case UPDATED:
                channels.sort(Comparator.comparing(MediaItem::hasNewContent).reversed()
                        .thenComparingLong(item -> -prefs.getLong("upload:" + item.getChannelId(), 0)));
                break;
            case VIEWED:
                channels.sort(Comparator.comparingLong(item -> -prefs.getLong("view:" + item.getChannelId(), 0)));
                break;
            case FOLLOWED:
                break;
        }
        return new BiliGroup(TYPE_CHANNEL_UPLOADS, "我的關注", channels);
    }
}
