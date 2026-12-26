package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;
import static com.liskovsoft.bilibili.BiliSocialFeed.child;
import static com.liskovsoft.bilibili.BiliSocialFeed.image;
import static com.liskovsoft.bilibili.BiliVideoDetails.API;

public final class BiliSocialArticle {
    private static final Pattern IMG = Pattern.compile("(?i)<img\\b[^>]*>");
    private static final Pattern SRC = Pattern.compile("(?i)\\s(?:data-)?src\\s*=\\s*['\"]([^'\"]+)['\"]");
    public final String title;
    private final String cv, opus;

    public BiliSocialArticle(BiliSocialFeed.Post post) {
        title = post.title.isEmpty() ? "圖文全文" : post.title;
        cv = post.article;
        opus = post.opus ? post.id : "";
    }

    private BiliSocialArticle(JSONObject row) {
        title = text(row, "title");
        cv = text(row, "id");
        opus = "";
    }

    public static List<BiliSocialArticle> rank() {
        JSONArray rows = BiliHttp.get(API + "article/rank/list?cid=3").optJSONArray("data");
        if (rows == null) throw unavailable();
        List<BiliSocialArticle> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (numeric(text(row, "id")) && !text(row, "title").isEmpty()) result.add(new BiliSocialArticle(row));
        }
        if (rows.length() > 0 && result.isEmpty()) throw unavailable();
        return result;
    }

    public List<Part> read() {
        if (numeric(cv)) {
            JSONObject data = BiliHttp.get(API + "article/view?id=" + cv).optJSONObject("data");
            if (!cv.equals(text(data, "id"))) throw unavailable();
            return column(data);
        }
        if (!numeric(opus)) throw unavailable();
        JSONObject data = BiliHttp.get(API + "polymer/web-dynamic/v1/opus/detail?timezone_offset=-480&id=" + opus)
                .optJSONObject("data");
        if (data == null || data.optBoolean("fallback")) throw unavailable();
        return modules(child(data, "item").optJSONArray("modules"));
    }

    public static final class Part {
        public final String text, image;
        public final boolean html;

        private Part(String text, String image, boolean html) {
            this.text = text;
            this.image = image;
            this.html = html;
        }
    }

    static List<Part> modules(JSONArray modules) {
        if (modules == null) throw unavailable();
        for (int i = 0; i < modules.length(); i++) {
            JSONObject module = modules.optJSONObject(i);
            if (module == null) continue;
            JSONArray paragraphs = child(module, "module_content").optJSONArray("paragraphs");
            if (paragraphs != null) return paragraphs(paragraphs);
        }
        throw unavailable();
    }

    static List<Part> column(JSONObject data) {
        JSONArray paragraphs = child(child(data, "opus"), "content").optJSONArray("paragraphs");
        if (paragraphs != null && paragraphs.length() > 0) return paragraphs(paragraphs);
        String body = text(data, "content");
        List<Part> result = new ArrayList<>();
        Matcher tags = IMG.matcher(body);
        int start = 0;
        while (tags.find()) {
            if (tags.start() > start) result.add(new Part(body.substring(start, tags.start()), "", true));
            Matcher sources = SRC.matcher(tags.group());
            while (sources.find()) {
                String url = image(sources.group(1));
                if (!url.isEmpty()) {
                    result.add(new Part("", url, false));
                    break;
                }
            }
            start = tags.end();
        }
        if (start < body.length()) result.add(new Part(body.substring(start), "", true));
        if (result.isEmpty()) throw unavailable();
        return result;
    }

    private static List<Part> paragraphs(JSONArray rows) {
        List<Part> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            StringBuilder line = new StringBuilder();
            JSONArray nodes = child(row, "text").optJSONArray("nodes");
            for (int n = 0; nodes != null && n < nodes.length(); n++) {
                JSONObject node = nodes.optJSONObject(n);
                if (node == null) continue;
                JSONObject word = node.optJSONObject("word");
                if (word != null && !word.isNull("words")) line.append(word.optString("words"));
                else line.append(text(node.optJSONObject("rich"), "text"));
            }
            String code = text(child(row, "code"), "content");
            if (!code.isEmpty()) line.append(code);
            if (line.length() > 0) result.add(new Part(line.toString(), "", false));
            JSONArray pictures = child(row, "pic").optJSONArray("pics");
            for (int p = 0; pictures != null && p < pictures.length(); p++) {
                String url = image(text(pictures.optJSONObject(p), "url"));
                if (!url.isEmpty()) result.add(new Part("", url, false));
            }
        }
        if (result.isEmpty()) throw unavailable();
        return result;
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("無法取得專欄全文");
    }
}
