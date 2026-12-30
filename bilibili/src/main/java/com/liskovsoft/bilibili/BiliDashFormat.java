package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One independently indexed fragmented MP4, not a progressive movie URL. */
final class BiliDashFormat implements MediaFormat {
    private final boolean video;
    private final int quality, width, height, bitrate, durationMs;
    private final String url, codec, init, index, fps;
    final List<String> sources;

    static List<MediaFormat> tracks(JSONObject dash, int durationMs) {
        List<MediaFormat> tracks = new ArrayList<>();
        add(tracks, dash.optJSONArray("video"), true, durationMs);
        if (tracks.isEmpty()) throw new IllegalStateException("沒有可播放的 DASH 視訊軌");
        int videos = tracks.size();
        JSONArray audio = dash.optJSONArray("audio");
        add(tracks, audio, false, durationMs);
        JSONObject dolby = dash.optJSONObject("dolby");
        JSONArray surround = dolby == null ? null : dolby.optJSONArray("audio");
        add(tracks, surround, false, durationMs);
        JSONObject flac = dash.optJSONObject("flac");
        JSONObject lossless = flac == null ? null : flac.optJSONObject("audio");
        add(tracks, lossless, false, durationMs);
        // Truly silent videos have no audio array. Don't silently drop advertised audio.
        boolean advertised = (audio != null && audio.length() > 0)
                || (surround != null && surround.length() > 0) || lossless != null;
        if (advertised && tracks.size() == videos) {
            throw new IllegalStateException("沒有可播放的 DASH 音訊軌");
        }
        return Collections.unmodifiableList(tracks);
    }

    private static void add(List<MediaFormat> tracks, JSONArray rows, boolean video, int durationMs) {
        for (int i = 0; rows != null && i < rows.length(); i++) {
            add(tracks, rows.optJSONObject(i), video, durationMs);
        }
    }

    private static void add(List<MediaFormat> tracks, JSONObject row, boolean video, int durationMs) {
        if (row == null) return;
        JSONObject segment = row.optJSONObject("SegmentBase");
        if (segment == null) segment = row.optJSONObject("segment_base");
        if (segment == null) return;
        BiliDashFormat track = new BiliDashFormat(row, segment, video, durationMs);
        if (track.url == null || track.quality <= 0 || track.bitrate <= 0
                || !track.codec.matches("[A-Za-z0-9._-]+")
                || !validRange(track.init) || !validRange(track.index)
                || (video && (track.width <= 0 || track.height <= 0))) return;
        tracks.add(track);
    }

    private BiliDashFormat(JSONObject row, JSONObject segment, boolean video, int durationMs) {
        this.video = video;
        this.durationMs = durationMs;
        quality = row.optInt("id");
        codec = row.optString("codecs");
        bitrate = row.optInt("bandwidth");
        width = row.optInt("width", -1);
        height = row.optInt("height", -1);
        init = segment.optString("Initialization", segment.optString("initialization"));
        index = segment.optString("indexRange", segment.optString("index_range"));
        fps = frameRate(row.optString("frameRate", row.optString("frame_rate")));
        List<String> urls = new ArrayList<>();
        String base = BiliPlayback.mediaUrl(row.optString("baseUrl", row.optString("base_url")));
        if (base != null) urls.add(base);
        JSONArray backups = row.optJSONArray("backupUrl");
        if (backups == null) backups = row.optJSONArray("backup_url");
        for (int i = 0; backups != null && i < backups.length() && urls.size() < 5; i++) {
            String backup = BiliPlayback.mediaUrl(backups.optString(i));
            if (backup != null && !urls.contains(backup)) urls.add(backup);
        }
        sources = Collections.unmodifiableList(urls);
        url = urls.isEmpty() ? null : urls.get(0);
    }

    private static boolean validRange(String range) {
        if (!range.matches("[0-9]{1,18}-[0-9]{1,18}")) return false;
        int dash = range.indexOf('-');
        return Long.parseLong(range.substring(0, dash)) < Long.parseLong(range.substring(dash + 1));
    }

    private static String frameRate(String value) {
        if (value.matches("[1-9][0-9]{0,8}(/[1-9][0-9]{0,8})?")) return value;
        if (!value.matches("[0-9]{1,3}\\.[0-9]{1,6}")) return null;
        BigDecimal rate = new BigDecimal(value);
        return rate.signum() == 0 ? null : rate.unscaledValue() + "/" + BigDecimal.TEN.pow(rate.scale());
    }

    static byte[] manifest(List<MediaFormat> tracks, List<MediaSubtitle> subtitles, int durationMs) {
        StringBuilder xml = new StringBuilder("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\"")
                .append(" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\" minBufferTime=\"PT1.5S\"")
                .append(" mediaPresentationDuration=\"PT").append(BigDecimal.valueOf(durationMs, 3))
                .append("S\"><Period start=\"PT0S\">");
        // Only switch adaptively between representations from the same codec family.
        Map<String, List<BiliDashFormat>> groups = new LinkedHashMap<>();
        for (MediaFormat track : tracks) {
            BiliDashFormat f = (BiliDashFormat) track;
            String family = f.getFormat() + ":" + f.codec.split("\\.", 2)[0];
            groups.computeIfAbsent(family, key -> new ArrayList<>()).add(f);
        }
        int id = 0;
        for (List<BiliDashFormat> group : groups.values()) {
            xml.append("<AdaptationSet id=\"").append(id++).append("\" mimeType=\"")
                    .append(group.get(0).getFormat()).append("\">");
            for (BiliDashFormat track : group) track.appendTo(xml);
            xml.append("</AdaptationSet>");
        }
        for (MediaSubtitle sub : subtitles) {
            xml.append("<AdaptationSet id=\"").append(id++).append("\" mimeType=\"text/vtt\" lang=\"")
                    .append(sub.getLanguageCode()).append("\"><Role schemeIdUri=\"urn:mpeg:dash:role:2011\" value=\"subtitle\"/>")
                    .append("<Label>").append(sub.getName().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                    .append("</Label>")
                    .append("<Representation id=\"").append(sub.getVssId()).append("\" bandwidth=\"256\"><BaseURL>")
                    .append(sub.getBaseUrl()).append("</BaseURL></Representation></AdaptationSet>");
        }
        return xml.append("</Period></MPD>").toString().getBytes(StandardCharsets.UTF_8);
    }

    private void appendTo(StringBuilder xml) {
        xml.append("<Representation id=\"").append(getITag()).append("\" codecs=\"").append(codec)
                .append("\" bandwidth=\"").append(bitrate).append('"');
        if (video) {
            xml.append(" width=\"").append(width).append("\" height=\"").append(height).append('"');
            if (fps != null) xml.append(" frameRate=\"").append(fps).append('"');
        }
        xml.append("><BaseURL>").append(url.replace("&", "&amp;")).append("</BaseURL>")
                .append("<SegmentBase indexRange=\"").append(index).append("\"><Initialization range=\"")
                .append(init).append("\"/></SegmentBase></Representation>");
    }

    @Override public String getITag() { return quality + "-" + codec; }
    @Override public int getFormatType() { return FORMAT_TYPE_DASH; }
    @Override public String getUrl() { return url; }
    @Override public String getSourceUrl() { return url; }
    @Override public String getFormat() { return video ? "video/mp4" : "audio/mp4"; }
    @Override public String getMimeType() { return getFormat() + "; codecs=\"" + codec + "\""; }
    @Override public String getBitrate() { return Integer.toString(bitrate); }
    @Override public int getWidth() { return width; }
    @Override public int getHeight() { return height; }
    @Override public String getIndex() { return index; }
    @Override public String getInit() { return init; }
    @Override public String getFps() { return fps; }
    @Override public String getQualityLabel() { return video ? height + "p" : bitrate / 1000 + " kbps"; }
    @Override public String getQuality() { return Integer.toString(quality); }
    @Override public int getApproxDurationMs() { return durationMs; }
    @Override public int compareTo(MediaFormat other) { return getITag().compareTo(other.getITag()); }
    @Override public boolean isDrc() { return false; }
    @Override public boolean isVb() { return false; }
    @Override public String getClen() { return null; }
    @Override public String getProjectionType() { return null; }
    @Override public String getXtags() { return null; }
    @Override public String getAudioTrackId() { return null; }
    @Override public String getLmt() { return null; }
    @Override public boolean isOtf() { return false; }
    @Override public String getOtfInitUrl() { return null; }
    @Override public String getOtfTemplateUrl() { return null; }
    @Override public String getLanguage() { return null; }
    @Override public int getTargetDurationSec() { return -1; }
    @Override public int getMaxDvrDurationSec() { return -1; }
    @Override public String getSignature() { return null; }
    @Override public String getAudioSamplingRate() { return null; }
    @Override public List<String> getSegmentUrlList() { return null; }
    @Override public List<String> getGlobalSegmentList() { return null; }
}
