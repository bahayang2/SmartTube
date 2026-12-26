package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;
import static com.liskovsoft.bilibili.BiliSocialFeed.child;
import static com.liskovsoft.bilibili.BiliSocialFeed.image;
import static com.liskovsoft.bilibili.BiliSocialFeed.join;
import static com.liskovsoft.bilibili.BiliVideoDetails.API;

public final class BiliSocialInbox {
    public enum Kind {
        REPLY("回覆我的", "reply"), AT("提到我的", "at"), LIKE("收到的讚", "like"), SYSTEM("系統通知", "");

        public final String title;
        private final String path;

        Kind(String title, String path) {
            this.title = title;
            this.path = path;
        }
    }

    public static final class Entry {
        public final String title, body;
        public final String talker, image;

        private Entry(String title, String body, String talker, String image) {
            this.title = title;
            this.body = body;
            this.talker = talker;
            this.image = image;
        }

        public String label() {
            return join(title, body, "　");
        }
    }

    public static List<Entry> sessions(BiliSocialAccount account) {
        return sessions(child(account.sessions(), "data").optJSONArray("session_list"));
    }

    static List<Entry> sessions(JSONArray rows) {
        if (rows == null) throw invalid();
        List<Entry> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String talker = text(row, "talker_id");
            if (!numeric(talker) || row.optInt("session_type", 1) != 1) continue;
            String name = text(row, "talker_name", "name");
            if (name.isEmpty()) name = text(child(row, "account_info"), "name", "uname");
            if (name.isEmpty()) name = "UID " + talker;
            int unread = row.optInt("unread_count");
            if (unread > 0) name += " · " + unread + " 則未讀";
            JSONObject last = row.optJSONObject("last_msg");
            result.add(new Entry(name, last == null ? "" : message(last, "").body, talker, ""));
        }
        return result;
    }

    public static List<Entry> messages(BiliSocialAccount account, String talker) {
        JSONArray rows = child(account.history(talker), "data").optJSONArray("messages");
        return messages(rows, account.mid(), talker);
    }

    static List<Entry> messages(JSONArray rows, String self, String talker) {
        if (rows == null) throw invalid();
        List<JSONObject> ordered = new ArrayList<>();
        Set<String> withdrawn = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String from = text(row, "sender_uid"), to = text(row, "receiver_id");
            if (!(self.equals(from) && talker.equals(to) || talker.equals(from) && self.equals(to)) ||
                    row.optInt("receiver_type", 1) != 1) continue;
            if (row.optInt("msg_type") == 5) withdrawn.add(text(row, "content").replace("\"", ""));
            ordered.add(row);
        }
        ordered.sort(Comparator.comparingLong(row -> row.optLong("msg_seqno", row.optLong("timestamp"))));
        List<Entry> result = new ArrayList<>();
        for (JSONObject row : ordered) {
            String key = text(row, "msg_key");
            if (!key.isEmpty() && withdrawn.contains(key)) continue;
            String sender = self.equals(text(row, "sender_uid")) ? "我" : "對方";
            result.add(message(row, join(sender, time(row.optLong("timestamp")), " · ")));
        }
        if (rows.length() != 0 && result.isEmpty()) throw invalid();
        return result;
    }

    private static Entry message(JSONObject row, String title) {
        int type = row.optInt("msg_type");
        String body = "", picture = "";
        if (type == 5 || row.optInt("msg_status") == 1) {
            body = "訊息已收回";
        } else {
            JSONObject value = row.optJSONObject("content");
            if (value == null) {
                try {
                    value = new JSONObject(row.optString("content"));
                } catch (JSONException malformed) {
                    return new Entry(title, "無法顯示這則訊息", "", "");
                }
            }
            switch (type) {
                case 1:
                    body = text(value, "content");
                    break;
                case 2:
                case 6:
                    picture = image(text(value, "url"));
                    body = picture.isEmpty() ? "圖片無法顯示" : "圖片";
                    break;
                case 7:
                case 11:
                    body = join("分享影片", text(value, "title", "bvid"), " · ");
                    picture = image(text(value, "thumb", "cover"));
                    break;
                case 10:
                    body = join(text(value, "title"), text(value, "text"), "\n");
                    break;
            }
        }
        return new Entry(title, body.isEmpty() ? "尚未支援這類訊息" : body, "", picture);
    }

    public static List<Entry> notifications(BiliSocialAccount account, Kind kind) {
        if (!account.current()) throw invalid();
        JSONObject root = kind == Kind.SYSTEM ? account.notices() : BiliHttp.get(API + "msgfeed/" + kind.path);
        if (!account.current()) throw invalid();
        return notifications(kind, root);
    }

    static List<Entry> notifications(Kind kind, JSONObject root) {
        JSONObject data = child(root, "data");
        JSONArray rows = data.optJSONArray("items");
        if (kind == Kind.LIKE && rows == null) rows = child(data, "total").optJSONArray("items");
        if (kind == Kind.SYSTEM) {
            rows = root.optJSONArray("data");
            if (rows == null) rows = data.optJSONArray("list");
        }
        if (rows == null) throw invalid();
        List<Entry> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            JSONObject item = child(row, "item");
            String name = text(row.optJSONObject("user"), "nickname", "name", "uname");
            JSONArray users = row.optJSONArray("users");
            if (name.isEmpty() && users != null) name = text(users.optJSONObject(0), "nickname", "name", "uname");
            String content = text(item, "source_content", "content", "desc", "title");
            String target = text(item, "target_reply_content", "target_content", "title");
            if (kind == Kind.SYSTEM) {
                name = text(row, "title");
                content = text(row, "content", "text");
            } else if (kind == Kind.LIKE) {
                name = join(name, "按了讚", " ");
            }
            if (name.isEmpty()) name = kind.title;
            String date = kind == Kind.SYSTEM ? text(row, "time_at") : time(row.optLong(kind.path + "_time"));
            String body = join(content, target, "\n");
            result.add(new Entry(join(name, date, " · "), body.isEmpty() ? kind.title : body,
                    "", image(text(item, "image", "cover"))));
        }
        if (rows.length() != 0 && result.isEmpty()) throw invalid();
        return result;
    }

    private static String time(long seconds) {
        if (seconds <= 0 || seconds >= 253402300800L) return "";
        return DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochSecond(seconds));
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("無法讀取訊息");
    }
}
