package com.liskovsoft.bilibili;

import android.content.Context;
import android.content.SharedPreferences;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.liskovsoft.bilibili.BiliContentPages.*;
import static com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.*;

public final class BiliSearch {
    public static final int TYPE_ANIME = 1 << 19;
    private static final String HISTORY = "queries";
    private static volatile boolean historyEnabled;
    private static volatile long historyRevision;
    private final String owner = BiliSignInService.instance().mid();
    private final long revision = historyRevision;
    private final String query;
    private final int options;
    private final String kind;
    private final long now = System.currentTimeMillis() / 1000;

    BiliSearch(String query, int options) {
        this.query = query == null ? "" : query.trim();
        this.options = options;
        kind = has(TYPE_CHANNEL) ? "bili_user" : has(FEATURE_LIVE) ? "live_room"
                : has(TYPE_ANIME) ? "media_bangumi" : has(TYPE_MOVIE) ? "media_ft" : "video";
    }

    private boolean has(int option) {
        return (options & option) != 0;
    }

    List<MediaGroup> search(boolean remember) {
        if (query.isEmpty()) return Collections.emptyList();
        BiliChannels.check(owner);
        BiliGroup result;
        if (has(TYPE_PLAYLIST)) {
            List<MediaItem> folders = BiliLibrary.folders().getMediaItems();
            folders.removeIf(item -> !item.getTitle().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)));
            result = new BiliGroup(MediaGroup.TYPE_SEARCH, "我的收藏夾", folders);
        } else {
            result = BiliContentService.visible(page(1));
        }
        BiliChannels.check(owner);
        if (remember) {
            synchronized (BiliSearch.class) {
                if (revision == historyRevision) update(owner, query, true);
            }
        }
        return Collections.singletonList(result);
    }

    Map<String, String> params(int page) {
        Map<String, String> params = new HashMap<>();
        params.put("search_type", kind);
        params.put("keyword", query);
        params.put("page", String.valueOf(page));
        if (!"video".equals(kind)) return params;
        params.put("order", has(SORT_BY_UPLOAD_DATE) ? "pubdate" : has(SORT_BY_VIEW_COUNT) ? "click"
                : has(SORT_BY_RATING) ? "scores" : "totalrank");
        if (has(DURATION_UNDER_4)) params.put("duration", "1");
        LocalDate today = LocalDate.now();
        LocalDate start = has(UPLOAD_DATE_TODAY) ? today : has(UPLOAD_DATE_THIS_WEEK) ? today.with(java.time.DayOfWeek.MONDAY)
                : has(UPLOAD_DATE_THIS_MONTH) ? today.withDayOfMonth(1) : has(UPLOAD_DATE_THIS_YEAR) ? today.withDayOfYear(1) : null;
        if (start != null || has(UPLOAD_DATE_LAST_HOUR)) {
            long since = start == null ? now - 3600 : start.atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
            params.put("pubtime_begin_s", String.valueOf(since));
            params.put("pubtime_end_s", String.valueOf(now));
        }
        return params;
    }

    private BiliGroup page(int page) {
        BiliChannels.check(owner);
        JSONObject data = data(BiliHttp.wbi(API + "web-interface/wbi/search/type", params(page)));
        BiliChannels.check(owner);
        JSONArray rows = results(data);
        BiliGroup group = new BiliGroup(MediaGroup.TYPE_SEARCH,
                "bili_user".equals(kind) ? "UP 主" : "live_room".equals(kind) ? "直播" :
                        "media_bangumi".equals(kind) ? "番劇" : "media_ft".equals(kind) ? "影視" : "影片",
                items(rows, this::parse));
        if (rows.length() > 0 && page < data.optInt("numPages"))
            group.more("search:" + (page + 1), () -> page(page + 1));
        return group;
    }

    static JSONArray results(JSONObject data) {
        // Search omits "result" for a valid zero-match response.
        if (!data.has("result") && data.optInt("numResults", -1) == 0) return new JSONArray();
        return rows(data, "result");
    }

    BiliItem parse(JSONObject row) {
        if ("bili_user".equals(kind)) return BiliItem.channel(row, false);
        if ("live_room".equals(kind)) return BiliItem.live(row);
        if ("media_bangumi".equals(kind) || "media_ft".equals(kind)) return BiliItem.series(row);
        BiliItem item = BiliItem.video(row);
        if (item == null) return null;
        long seconds = item.getDurationMs() / 1000;
        if (has(DURATION_UNDER_4) && (seconds <= 0 || seconds >= 240)
                || has(DURATION_BETWEEN_4_20) && (seconds < 240 || seconds > 1200)
                || has(DURATION_OVER_20) && seconds <= 1200) return null;
        if (has(FEATURE_4K) && item.getWidth() < 3840 && !flag(row, "is_4k")) return null;
        if (has(FEATURE_HDR) && !flag(row, "is_hdr")) return null;
        return item;
    }

    static List<String> tags(String raw) {
        String query = raw == null ? "" : raw.trim();
        if (query.isEmpty()) return historyEnabled ? history(preferences(BiliSignInService.instance().mid())) : Collections.emptyList();
        JSONObject root = BiliHttp.get("https://s.search.bilibili.com/main/suggest?main_ver=v1&highlight=0&term="
                + BiliHttp.encode(query));
        return suggestions(root.optJSONObject("result"));
    }

    static List<String> suggestions(JSONObject result) {
        Set<String> tags = new LinkedHashSet<>();
        JSONArray rows = result == null ? null : result.optJSONArray("tag");
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                String value = BiliItem.clean(BiliItem.text(rows.optJSONObject(i), "value", "term", "name"));
                if (!value.isEmpty()) tags.add(value);
            }
        }
        return new ArrayList<>(tags);
    }

    private static SharedPreferences preferences(String owner) {
        return BiliServiceManager.context().getSharedPreferences("bili_search_" + owner, Context.MODE_PRIVATE);
    }

    private static List<String> history(SharedPreferences prefs) {
        List<String> tags = new ArrayList<>();
        try {
            JSONArray values = new JSONArray(prefs.getString(HISTORY, "[]"));
            for (int i = 0; i < values.length() && tags.size() < 50; i++) {
                Object value = values.opt(i);
                if (value instanceof String && !((String) value).trim().isEmpty()) tags.add((String) value);
            }
        } catch (JSONException | ClassCastException malformed) {
            android.util.Log.w("BiliSearch", "無法讀取本機搜尋紀錄");
        }
        return tags;
    }

    public static synchronized void setHistoryEnabled(boolean enabled) {
        if (historyEnabled != enabled) historyRevision++;
        historyEnabled = enabled;
    }

    static long historyRevision() {
        return historyRevision;
    }

    static synchronized void update(String owner, String tag, boolean add) {
        if (add && !historyEnabled) return;
        if (!add) historyRevision++;
        SharedPreferences prefs = preferences(owner);
        if (tag == null) {
            prefs.edit().remove(HISTORY).apply();
            return;
        }
        List<String> history = history(prefs);
        history.remove(tag);
        if (add) history.add(0, tag);
        if (history.size() > 50) history.subList(50, history.size()).clear();
        prefs.edit().putString(HISTORY, new JSONArray(history).toString()).apply();
    }
}
