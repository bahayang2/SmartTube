package com.liskovsoft.bilibili;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;
import static com.liskovsoft.bilibili.BiliVideoDetails.API;

public final class BiliSocialFeed {
    private static final OkHttpClient IMAGES = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).callTimeout(15, TimeUnit.SECONDS).build();

    public static final class Post {
        public final String id, author, title, body, article;
        public final boolean opus;
        public final List<String> images = new ArrayList<>();
        public final Post original;

        private Post(JSONObject item, int depth) {
            JSONObject modules = child(item, "modules");
            JSONObject creator = child(modules, "module_author");
            JSONObject dynamic = child(modules, "module_dynamic");
            JSONObject major = child(dynamic, "major");
            String type = text(item, "type");
            boolean forward = "DYNAMIC_TYPE_FORWARD".equals(type);
            boolean hidden = !Boolean.TRUE.equals(item.opt("visible")) && item.has("visible");
            boolean unavailable = hidden || "DYNAMIC_TYPE_NONE".equals(type) ||
                    "MAJOR_TYPE_NONE".equals(text(major, "type")) || modules.length() == 0;
            String key = text(item, "id_str");
            id = !unavailable && numeric(key) ? key : "";
            author = join(text(creator, "name"), text(creator, "pub_time"), " · ");
            if (unavailable) {
                title = hidden ? "這則動態已被折疊" : "這則動態已失效或無法顯示";
                article = body = "";
                opus = false;
                original = null;
                return;
            }
            JSONObject content = child(major, "opus");
            JSONObject column = child(major, "article");
            JSONObject archive = child(major, "archive");
            JSONObject basic = child(item, "basic");
            String cv = text(column, "id");
            if (!numeric(cv) && basic.optInt("comment_type") == 12) cv = text(basic, "rid_str");
            article = numeric(cv) ? cv : "";
            opus = !id.isEmpty() && (content.length() != 0 || "DYNAMIC_TYPE_ARTICLE".equals(type));
            String headline = text(content, "title");
            if (headline.isEmpty()) headline = text(column, "title");
            if (headline.isEmpty()) headline = text(archive, "title");
            title = forward ? "轉發動態" : headline;
            String summary = text(child(content, "summary"), "text");
            if (summary.isEmpty()) summary = text(column, "desc");
            body = join(text(child(dynamic, "desc"), "text"), summary, "\n");
            images(content.optJSONArray("pics"), "url");
            images(child(major, "draw").optJSONArray("items"), "src");
            images(column.optJSONArray("covers"), null);
            addImage(text(archive, "cover"));
            original = forward && depth < 3 ? new Post(child(item, "orig"), depth + 1) : null;
        }

        private void images(JSONArray items, String field) {
            if (items == null) return;
            for (int i = 0; i < items.length() && images.size() < 9; i++) {
                addImage(field == null ? items.optString(i) : text(items.optJSONObject(i), field));
            }
        }

        private void addImage(String raw) {
            String url = image(raw);
            if (!url.isEmpty() && !images.contains(url)) images.add(url);
        }

        public String label() {
            String preview = join(title, body, " · ");
            if (preview.isEmpty() && !images.isEmpty()) preview = images.size() + " 張圖片";
            if (preview.isEmpty()) preview = "其他動態";
            return join(author, preview.replace('\n', ' '), "　");
        }
    }

    public final List<Post> posts = new ArrayList<>();
    public final String next;

    public static BiliSocialFeed load(String offset) {
        String url = API + "polymer/web-dynamic/v1/feed/all?platform=web&type=all&features=itemOpusStyle";
        if (!offset.isEmpty()) url += "&offset=" + BiliHttp.encode(offset);
        return new BiliSocialFeed(BiliHttp.get(url).optJSONObject("data"), offset);
    }

    BiliSocialFeed(JSONObject data, String offset) {
        JSONArray items = data == null ? null : data.optJSONArray("items");
        if (items == null) throw new IllegalStateException("無法讀取動態清單");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row == null || !numeric(text(row, "id_str")) || !seen.add(text(row, "id_str"))) continue;
            posts.add(new Post(row, 0));
        }
        if (posts.isEmpty() && items.length() != 0) throw new IllegalStateException("動態格式有誤");
        String cursor = text(data, "offset");
        next = data.optBoolean("has_more") && !cursor.equals(offset) && cursor.length() <= 2048 ? cursor : "";
    }

    static JSONObject child(JSONObject object, String key) {
        JSONObject nested = object.optJSONObject(key);
        return nested != null ? nested : new JSONObject();
    }

    static String join(String a, String b, String separator) {
        return a.isEmpty() ? b : b.isEmpty() || a.equals(b) ? a : a + separator + b;
    }

    static String image(String raw) {
        String url = raw.startsWith("//") ? "https:" + raw : raw.replaceFirst("^http:", "https:");
        try {
            URI uri = BiliHttp.validate(url, false);
            if (uri.getHost().endsWith(".hdslb.com") || uri.getHost().endsWith(".biliimg.com")) return url;
        } catch (IllegalArgumentException invalid) {
            // A broken attachment must not hide the rest of the post.
        }
        return "";
    }

    /** No account cookies, disk cache, redirects or URL logging, including for chat attachments. */
    public static Bitmap picture(String url) {
        Request request = new Request.Builder().url(image(url))
                .header("Referer", "https://www.bilibili.com/").header("User-Agent", BiliHttp.USER_AGENT).build();
        try (Response response = IMAGES.newCall(request).execute()) {
            if (response.code() != 200 || response.body() == null || response.body().source().request(8388609)) {
                throw new IOException();
            }
            byte[] data = response.body().bytes();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > 1600 || options.outHeight / options.inSampleSize > 1200) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (bitmap != null) return bitmap;
        } catch (IOException failure) {
            throw new IllegalStateException("無法載入圖片");
        }
        throw new IllegalStateException("圖片格式無效");
    }
}
