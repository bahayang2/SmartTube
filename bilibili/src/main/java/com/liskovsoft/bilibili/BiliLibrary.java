package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import static com.liskovsoft.bilibili.BiliChannels.account;
import static com.liskovsoft.bilibili.BiliChannels.check;
import static com.liskovsoft.bilibili.BiliContentPages.*;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;
import static com.liskovsoft.mediaserviceinterfaces.data.MediaGroup.*;

final class BiliLibrary {
    static final String LATER = "watchlater";

    private BiliLibrary() {}

    static BiliGroup folders() {
        String owner = account();
        JSONObject data = get("v3/fav/folder/created/list-all?up_mid=" + owner);
        JSONArray rows = rows(data, "list");
        List<MediaItem> folders = new ArrayList<>();
        folders.add(BiliItem.folder(LATER, "稍後再看", ""));
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String fid = text(row, "id");
            if (numeric(fid) && owner.equals(text(row, "mid")))
                folders.add(BiliItem.folder(fid, text(row, "title"), text(row, "cover")));
        }
        check(owner);
        return new BiliGroup(TYPE_USER_PLAYLISTS, "我的收藏", folders);
    }

    static BiliGroup playlist(String owner, String id, int page) {
        check(owner);
        if (LATER.equals(id)) {
            JSONArray rows = rows(get("v2/history/toview/web"), "list");
            check(owner);
            return new BiliGroup(TYPE_USER_PLAYLISTS, "稍後再看", entries(rows, id, 0)).reload(id);
        }
        if (!numeric(id)) throw new IllegalArgumentException("無效的收藏夾編號");
        JSONObject data = get("v3/fav/resource/list?media_id=" + id + "&pn=" + page
                + "&ps=20&order=mtime&type=0&tid=0&platform=web");
        check(owner);
        JSONObject info = data.optJSONObject("info");
        if (!id.equals(text(info, "id")) || !owner.equals(text(info, "mid")))
            throw new IllegalStateException("找不到此帳號的收藏夾");
        JSONArray rows = rows(data, "medias");
        BiliGroup group = new BiliGroup(TYPE_USER_PLAYLISTS, text(info, "title"),
                entries(rows, id, (page - 1) * 20)).reload(id);
        if (rows.length() > 0 && flag(data, "has_more"))
            group.more(id + ":" + (page + 1), () -> playlist(owner, id, page + 1));
        return group;
    }

    static List<MediaItem> entries(JSONArray rows, String id, int start) {
        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            if (!LATER.equals(id) && (row.optInt("type") != 2 || (row.optInt("attr") & 1) != 0)) continue;
            BiliItem item = BiliItem.video(row);
            if (item != null) items.add(item.inPlaylist(id, start + i));
        }
        return items;
    }

    static BiliGroup history(String owner, String cursor) {
        check(owner);
        JSONObject data = get("web-interface/history/cursor?type=archive&ps=20" + cursor);
        check(owner);
        JSONArray rows = rows(data, "list");
        BiliGroup group = new BiliGroup(TYPE_HISTORY, "觀看歷史", items(rows, BiliItem::video));
        String next = historyCursor(data.optJSONObject("cursor"));
        if (rows.length() > 0 && next != null && !next.equals(cursor))
            group.more(next, () -> history(owner, next));
        return group;
    }

    static String historyCursor(JSONObject cursor) {
        String max = text(cursor, "max");
        String time = text(cursor, "view_at");
        String business = text(cursor, "business");
        if (!numeric(max) || !numeric(time) || !business.matches("[a-z-]{1,24}")) return null;
        return "&max=" + max + "&view_at=" + time + "&business=" + business;
    }

    static void historyAction(String path, String form) {
        String owner = account();
        String csrf = BiliSignInService.instance().csrf();
        if (csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
        check(owner);
        BiliHttp.post(API + "v2/history/" + path, form + "csrf=" + BiliHttp.encode(csrf));
    }
}
