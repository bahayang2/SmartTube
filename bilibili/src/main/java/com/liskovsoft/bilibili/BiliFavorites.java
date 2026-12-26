package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.liskovsoft.bilibili.BiliVideoDetails.API;
import static com.liskovsoft.bilibili.BiliLibrary.LATER;

final class BiliFavorites {
    private static final String FOLDER = "v3/fav/folder/";
    private static final String TO_VIEW = "v2/history/toview";
    private final BiliActions account;

    BiliFavorites() {
        this(new BiliActions());
    }

    BiliFavorites(BiliActions account) {
        this.account = account;
    }

    private static final class Entry implements PlaylistInfo {
        final String id, title;
        final int size;
        final boolean selected;

        Entry(String id, String title, int size, boolean selected) {
            this.id = id;
            this.title = title;
            this.size = size;
            this.selected = selected;
        }

        @Override public String getTitle() { return title; }
        @Override public String getPlaylistId() { return id; }
        @Override public boolean isSelected() { return selected; }
        @Override public int getSize() { return size; }
        @Override public int getCurrentIndex() { return -1; }
    }

    List<PlaylistInfo> list(String id) {
        long aid = id == null ? 0 : BiliVideoDetails.load(id).aid;
        List<PlaylistInfo> result = folders(aid);
        JSONObject later = BiliHttp.get(API + TO_VIEW + "/web").optJSONObject("data");
        account.checkSession();
        // MediaServiceManager uses index zero for its quick watch-later action.
        result.add(0, watchLater(later, aid));
        return result;
    }

    static PlaylistInfo watchLater(JSONObject data, long aid) {
        JSONArray rows = data == null ? null : data.optJSONArray("list");
        if (data == null || (rows == null && data.optInt("count", -1) != 0)) {
            throw new IllegalStateException("無法讀取稍後再看");
        }
        boolean selected = false;
        for (int i = 0; aid > 0 && rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null && row.optLong("aid") == aid) {
                selected = true;
                break;
            }
        }
        int size = data.optInt("count", rows == null ? 0 : rows.length());
        return new Entry(LATER, "稍後再看", size, selected);
    }

    void change(String fid, String id, boolean add) {
        if (!LATER.equals(fid) && !BiliItem.numeric(fid)) throw new IllegalArgumentException("清單編號無效");
        long aid = BiliVideoDetails.load(id).aid;
        if (LATER.equals(fid)) {
            account.post(TO_VIEW + (add ? "/add" : "/del"), "aid=" + aid);
        } else {
            favorite(fid, aid, add);
        }
    }

    private List<PlaylistInfo> folders(long aid) {
        String params = "created/list-all?up_mid=" + account.mid + (aid > 0 ? "&rid=" + aid + "&type=2" : "");
        JSONObject data = BiliHttp.get(API + FOLDER + params).optJSONObject("data");
        account.checkSession();
        return parseFolders(data, account.mid, aid > 0);
    }

    static List<PlaylistInfo> parseFolders(JSONObject data, String owner, boolean membership) {
        JSONArray list = data == null ? null : data.optJSONArray("list");
        if (data == null || data.optInt("count", -1) != (list == null ? 0 : list.length())) {
            throw new IllegalStateException("收藏夾清單不完整");
        }
        List<PlaylistInfo> folders = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject row = list.optJSONObject(i);
            String id = BiliItem.text(row, "id");
            if (!BiliItem.numeric(id) || !seen.add(id) || !owner.equals(row.optString("mid"))) {
                throw new IllegalStateException("無法確認收藏夾所屬帳號");
            }
            int state = membership ? row.optInt("fav_state", -1) : 0;
            if (state != 0 && state != 1) throw new IllegalStateException("無法確認收藏狀態");
            folders.add(new Entry(id, row.optString("title"), row.optInt("media_count"), state == 1));
        }
        return folders;
    }

    private void favorite(String fid, long aid, boolean add) {
        for (PlaylistInfo folder : folders(aid)) {
            if (!fid.equals(folder.getPlaylistId())) continue;
            if (folder.isSelected() != add) {
                String form = "rid=" + aid + "&type=2&add_media_ids=" + (add ? fid : "")
                        + "&del_media_ids=" + (add ? "" : fid) + "&platform=web";
                account.post("v3/fav/resource/deal", form);
            }
            return;
        }
        throw new IllegalStateException("收藏夾不存在或不屬於目前帳號");
    }

    private JSONObject folder(String fid) {
        if (!BiliItem.numeric(fid)) throw new IllegalArgumentException("無法編輯此清單");
        JSONObject data = BiliHttp.get(API + FOLDER + "info?media_id=" + fid).optJSONObject("data");
        account.checkSession();
        if (data == null || !fid.equals(data.optString("id")) || !account.mid.equals(data.optString("mid"))
                || data.optInt("attr", -1) < 0) {
            throw new IllegalStateException("無法確認收藏夾所屬帳號");
        }
        return data;
    }

    static String folderForm(String title, JSONObject original) {
        if (title == null || title.trim().isEmpty() || title.length() > 80 || title.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("收藏夾名稱須為 1 到 80 個字");
        }
        if (original != null && (original.isNull("intro") || original.isNull("cover") || original.optInt("attr", -1) < 0)) {
            throw new IllegalStateException("無法保留原有收藏夾設定");
        }
        // The SmartTube create dialog has no privacy selector. New folders are private.
        int privacy = original == null ? 1 : original.optInt("attr") & 1;
        return "title=" + BiliHttp.encode(title) + "&privacy=" + privacy
                + "&intro=" + (original == null ? "" : BiliHttp.encode(original.optString("intro")))
                + "&cover=" + (original == null ? "" : BiliHttp.encode(original.optString("cover")));
    }

    void create(String name, String id) {
        String form = folderForm(name, null);
        long aid = id == null ? 0 : BiliVideoDetails.load(id).aid;
        JSONObject created = account.post(FOLDER + "add", form).optJSONObject("data");
        String fid = BiliItem.text(created, "id");
        if (!BiliItem.numeric(fid)) throw new IllegalStateException("無法確認新增結果，請重新整理收藏夾");
        if (aid > 0) {
            try {
                favorite(fid, aid, true);
            } catch (IllegalStateException failed) {
                throw new IllegalStateException("收藏夾已建立，無法確認影片是否已加入，請重新整理", failed);
            }
        }
    }

    void rename(String fid, String name) {
        JSONObject original = folder(fid);
        account.post(FOLDER + "edit", "media_id=" + fid + "&" + folderForm(name, original));
    }

    void delete(String fid) {
        if ((folder(fid).optInt("attr") & 2) == 0) throw new IllegalArgumentException("不可刪除預設收藏夾");
        account.post(FOLDER + "del", "media_ids=" + fid);
    }
}
