package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.liskovsoft.bilibili.BiliVideoDetails.API;

final class BiliCommentPage implements CommentGroup {
    private final List<CommentItem> comments = new ArrayList<>();
    private final String next;

    // An aid opens the first page. Main cursors are opaque; thread keys also identify the like target.
    static final class Key {
        final String aid;
        final String reply;
        final int page;
        final String offset;

        Key(String value) {
            String[] fields = value == null ? new String[0] : value.split(":", 4);
            if (fields.length == 0 || !BiliItem.numeric(fields[0])) throw new IllegalArgumentException("評論編號無效");
            aid = fields[0];
            if (fields.length == 1) {
                reply = null;
                page = 0;
                offset = "";
            } else if (fields.length == 4 && fields[1].equals("main") && fields[2].matches("[0-9]+")) {
                reply = null;
                page = Integer.parseInt(fields[2]);
                offset = fields[3];
            } else if (fields.length == 3 && BiliItem.numeric(fields[1]) && BiliItem.numeric(fields[2])) {
                reply = fields[1];
                page = Integer.parseInt(fields[2]);
                offset = "";
            } else {
                throw new IllegalArgumentException("評論分頁無效");
            }
        }

        Map<String, String> params() {
            Map<String, String> params = new HashMap<>();
            params.put("type", "1");
            params.put("oid", aid);
            params.put("mode", "3");
            params.put("next", Integer.toString(page));
            params.put("pagination_str", "{\"offset\":" + JSONObject.quote(offset) + "}");
            params.put("plat", "1");
            params.put("ps", "20");
            return params;
        }

        // Split messages have synthetic row IDs. Both original keys survive splitting and likes.
        String replyTarget(String selectedKey) {
            if (reply == null || page != 1) throw new IllegalArgumentException("未指定討論串");
            Key selected = new Key(selectedKey);
            if (!aid.equals(selected.aid) || selected.reply == null || selected.page != 1) {
                throw new IllegalArgumentException("回覆對象無效");
            }
            return "&root=" + reply + "&parent=" + selected.reply;
        }

        String continuation(JSONObject data) {
            if (reply != null) {
                JSONObject info = data.optJSONObject("page");
                if (info == null || info.optInt("num", page) != page || info.optInt("size") <= 0) return null;
                return (long) page * info.optInt("size") < info.optLong("count")
                        ? aid + ":" + reply + ":" + (page + 1) : null;
            }
            JSONObject cursor = data.optJSONObject("cursor");
            if (cursor == null || BiliContentPages.flag(cursor, "is_end")) return null;
            JSONObject pagination = cursor.optJSONObject("pagination_reply");
            String token = pagination == null ? "" : BiliItem.text(pagination, "next_offset");
            int number = cursor.optInt("next");
            if (token.isEmpty() ? number <= page || !offset.isEmpty() : token.equals(offset)) return null;
            return aid + ":main:" + number + ":" + token;
        }
    }

    static String uploader(long aid) {
        Map<String, String> params = new Key(Long.toString(aid)).params();
        params.put("ps", "1");
        JSONObject data = BiliContentPages.data(BiliHttp.wbi(API + "v2/reply/wbi/main", params));
        return BiliItem.text(data.optJSONObject("upper"), "mid");
    }

    static BiliCommentPage load(String value) {
        Key key = new Key(value);
        JSONObject root = key.reply == null ? BiliHttp.wbi(API + "v2/reply/wbi/main", key.params())
                : BiliHttp.get(API + "v2/reply/reply?type=1&oid=" + key.aid + "&root=" + key.reply + "&ps=20&pn=" + key.page);
        return new BiliCommentPage(key, root.optJSONObject("data"));
    }

    BiliCommentPage(Key key, JSONObject data) {
        if (data == null) throw new IllegalStateException("無法讀取評論");
        Set<String> seen = new HashSet<>();
        if (key.reply != null && key.page == 1) {
            JSONObject root = data.optJSONObject("root");
            if (key.reply.equals(BiliItem.text(root, "rpid_str", "rpid"))) add(key.aid, root, seen);
        } else if (key.reply == null && key.page == 0 && key.offset.isEmpty()) {
            JSONObject top = data.optJSONObject("top");
            if (top != null) add(key.aid, top.optJSONObject("upper"), seen);
            JSONArray pinned = data.optJSONArray("top_replies");
            for (int i = 0; pinned != null && i < pinned.length(); i++) add(key.aid, pinned.optJSONObject(i), seen);
        }
        JSONArray rows = data.optJSONArray("replies");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (key.reply != null) {
                String root = BiliItem.text(row, "root_str", "root");
                if (!root.isEmpty() && !key.reply.equals(root)) continue;
            }
            add(key.aid, row, seen);
        }
        next = rows == null || rows.length() == 0 ? null : key.continuation(data);
    }

    private void add(String aid, JSONObject row, Set<String> seen) {
        if (row == null || !aid.equals(row.optString("oid", aid))) return;
        String id = BiliItem.text(row, "rpid_str", "rpid");
        if (!BiliItem.numeric(id) || seen.contains(id)) return;
        Comment item = new Comment(aid, id, row);
        if (!item.isEmpty()) {
            seen.add(id);
            comments.add(item);
        }
    }

    @Override public List<CommentItem> getComments() { return comments; }
    @Override public String getNextCommentsKey() { return next; }

    private static final class Comment implements CommentItem {
        private final String aid, id, text, name, photo, date;
        private final boolean liked;
        private final int likes, replies;

        Comment(String aid, String id, JSONObject row) {
            this.aid = aid;
            this.id = id;
            JSONObject member = row.optJSONObject("member");
            name = BiliItem.text(member, "uname");
            photo = BiliMetadata.image(BiliItem.text(member, "avatar"));
            JSONObject content = row.optJSONObject("content");
            String message = BiliItem.text(content, "message");
            JSONArray pictures = content == null ? null : content.optJSONArray("pictures");
            for (int i = 0; message.isEmpty() && pictures != null && i < pictures.length(); i++) {
                if (!BiliItem.text(pictures.optJSONObject(i), "img_src").isEmpty()) message = "［圖片］";
            }
            text = message;
            date = BiliMetadata.date(row.optLong("ctime"));
            liked = row.optInt("action") == 1;
            likes = row.optInt("like");
            replies = row.optInt("rcount", row.optInt("count"));
        }

        @Override public String getId() { return id; }
        @Override public String getMessage() { return text; }
        @Override public String getAuthorName() { return name; }
        @Override public String getAuthorPhoto() { return photo; }
        @Override public String getPublishedDate() { return date; }
        @Override public String getNestedCommentsKey() { return aid + ":" + id + ":1"; }
        @Override public boolean isLiked() { return liked; }
        @Override public String getLikeCount() { return likes > 0 ? Integer.toString(likes) : null; }
        @Override public String getReplyCount() { return replies > 0 ? Integer.toString(replies) : null; }
        @Override public boolean isEmpty() { return text.isEmpty(); }
    }
}
