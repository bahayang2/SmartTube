package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

final class BiliSubtitle implements MediaSubtitle {
    private static final String HEADER = "WEBVTT\n\n";
    private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+");
    private final String language, name, id, url;

    static List<MediaSubtitle> forPart(JSONObject player, BiliVideoDetails video, Function<String, String> download) {
        JSONArray primary = rows(player);
        // Only the default archive part can use archive-level captions.
        JSONArray fallback = video.episode == null && video.index <= 0 ? rows(video.view) : null;
        if (fallback == null || fallback.length() == 0) return convert(primary, download);

        HashSet<String> seen = new HashSet<>();
        List<MediaSubtitle> tracks = convert(primary, download, seen);
        return tracks.isEmpty() ? convert(fallback, download, seen) : tracks;
    }

    private static JSONArray rows(JSONObject data) {
        JSONObject subtitle = data == null ? null : data.optJSONObject("subtitle");
        if (subtitle == null) return null;
        JSONArray rows = subtitle.optJSONArray("subtitles");
        return rows == null || rows.length() == 0 ? subtitle.optJSONArray("list") : rows;
    }

    static List<MediaSubtitle> convert(JSONArray rows, Function<String, String> download) {
        return convert(rows, download, new HashSet<>());
    }

    private static List<MediaSubtitle> convert(JSONArray rows, Function<String, String> download, HashSet<String> seen) {
        List<MediaSubtitle> result = new ArrayList<>();
        HashSet<String> names = new HashSet<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String language = row.optString("lan");
            String url = BiliMetadata.image(row.optString("subtitle_url"));
            if (url == null || !language.matches("[a-zA-Z0-9_-]+")) continue;
            try {
                BiliHttp.validate(url, false);
                if (!seen.add(language + ":" + url)) continue;
                JSONArray body = new JSONObject(download.apply(url)).optJSONArray("body");
                String text = webVtt(body);
                if (text == null) continue;
                String title = row.optString("lan_doc", language).replaceAll("[\\x00-\\x1f\\ufffe\\uffff]", " ").trim();
                if (title.isEmpty()) title = language;
                String name = title;
                for (int n = 2; !names.add(name); n++) name = title + " (" + n + ")";
                result.add(new BiliSubtitle(language, name, i, text));
            } catch (JSONException | IllegalStateException | IllegalArgumentException unavailable) {
                // Expired, unsupported or malformed captions must not block the other tracks.
            }
        }
        return result;
    }

    private BiliSubtitle(String language, String name, int index, String text) {
        this.language = language;
        this.name = name;
        id = "sub-" + language + "-" + index;
        // ExoPlayer's DefaultDataSource decodes data: locally; no temporary files or CDN cookies.
        url = "data:text/vtt;base64," + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String webVtt(JSONArray body) {
        StringBuilder out = new StringBuilder(HEADER);
        for (int i = 0; body != null && i < body.length(); i++) {
            JSONObject cue = body.optJSONObject(i);
            if (cue == null || !(cue.opt("content") instanceof String)) continue;
            double from = cue.optDouble("from"), to = cue.optDouble("to");
            if (!(from >= 0 && to > from && to <= Integer.MAX_VALUE / 1000.0)) continue;
            long start = Math.round(from * 1000), end = Math.round(to * 1000);
            String content = LINE_BREAKS.matcher(cue.optString("content").trim()).replaceAll("\n");
            if (content.isEmpty() || end <= start) continue;
            appendTime(out, start);
            out.append(" --> ");
            appendTime(out, end);
            out.append('\n')
                    .append(content.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                    .append("\n\n");
        }
        return out.length() == HEADER.length() ? null : out.toString();
    }

    private static void appendTime(StringBuilder out, long ms) {
        long hours = ms / 3600000;
        long minutes = ms / 60000 % 60;
        long seconds = ms / 1000 % 60;
        long millis = ms % 1000;
        if (hours < 10) out.append('0');
        out.append(hours).append(':');
        if (minutes < 10) out.append('0');
        out.append(minutes).append(':');
        if (seconds < 10) out.append('0');
        out.append(seconds).append('.');
        if (millis < 100) out.append('0');
        if (millis < 10) out.append('0');
        out.append(millis);
    }

    @Override public String getBaseUrl() { return url; }
    @Override public String getLanguageCode() { return language; }
    @Override public String getName() { return name; }
    @Override public String getVssId() { return id; }
    @Override public String getMimeType() { return "text/vtt"; }
    @Override public String getCodecs() { return null; }
    @Override public String getType() { return "text"; }
    @Override public boolean isTranslatable() { return false; }
}
