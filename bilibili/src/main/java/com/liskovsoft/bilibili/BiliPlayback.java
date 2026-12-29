package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard;
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import io.reactivex.Observable;

/** Resolve on the service's IO thread. Opening or reopening the MPD does no network IO. */
public final class BiliPlayback implements MediaItemFormatInfo {
    private final long created = System.currentTimeMillis();
    private final String id;
    private final int durationMs;
    private final List<MediaFormat> formats;
    private final List<MediaSubtitle> subtitles;
    private final byte[] mpd;
    private final String hls;
    private final String title, author, channel, description, views;
    private final long startMs;
    private final BiliSession resumeSession;
    final long resumeMs;
    final long publishedMs;
    public final String firstPartAlias;

    public static boolean canResumePosition(long durationMs, boolean rememberShortVideos) {
        return durationMs > 0 && (rememberShortVideos || durationMs >= 5 * 60_000);
    }

    // Zero restarts a finished part. Only null permits falling back to older card progress.
    public Long getAccountResumeMs() {
        if (resumeSession == null || resumeSession != BiliSignInService.instance().currentSession()) return null;
        return resumeMs >= 1_000 && durationMs - resumeMs >= 4_000 ? resumeMs : 0L;
    }

    public static MediaItemFormatInfo resolve(String videoId) {
        if (videoId != null && videoId.matches("live:[1-9][0-9]*")) {
            String url = "https://api.live.bilibili.com/xlive/web-room/v2/index/getRoomPlayInfo?room_id="
                    + videoId.substring(5) + "&protocol=0,1&format=0,1,2&codec=0,1&qn=10000&platform=web&ptype=8";
            return new BiliPlayback(videoId, BiliHttp.get(url).optJSONObject("data"), BiliPlayback::hasPlaylist);
        }

        BiliVideoDetails.PlayerRequest request = new BiliVideoDetails.PlayerRequest(videoId);
        BiliVideoDetails video = request.video;
        if (video.episode != null) {
            return onDemand(request, BiliSeries.play(video));
        }
        Map<String, String> params = new HashMap<>();
        params.put("bvid", video.bvid);
        params.put("cid", Long.toString(video.cid));
        params.put("qn", "127");
        params.put("fnver", "0");
        params.put("fnval", "4048");
        params.put("fourk", "1");
        JSONObject play = BiliHttp.wbi(BiliVideoDetails.API + "player/wbi/playurl", params).optJSONObject("data");
        if (play == null || play.optJSONObject("dash") == null) {
            throw new IllegalStateException("此影片沒有可播放的 DASH 串流");
        }
        return onDemand(request, play);
    }

    private static BiliPlayback onDemand(BiliVideoDetails.PlayerRequest request, JSONObject play) {
        BiliSession session = BiliSignInService.instance().currentSession();
        JSONObject player = null;
        try {
            player = request.player();
        } catch (IllegalStateException unavailable) {
            // Some guest responses only list captions in the archive metadata.
        }
        return new BiliPlayback(request.video, play, player, session);
    }

    BiliPlayback(BiliVideoDetails video, JSONObject play, JSONObject player) {
        this(video, play, player, BiliSignInService.instance().currentSession());
    }

    private BiliPlayback(BiliVideoDetails video, JSONObject play, JSONObject player, BiliSession session) {
        this(video, play, BiliSubtitle.convert(BiliSubtitle.forPart(player, video), BiliHttp::text),
                video.lastPlayTime(player), session);
    }

    BiliPlayback(BiliVideoDetails video, JSONObject play, List<MediaSubtitle> subtitles) {
        this(video, play, subtitles, 0, null);
    }

    private BiliPlayback(BiliVideoDetails video, JSONObject play, List<MediaSubtitle> subtitles, long progress, BiliSession session) {
        id = video.id;
        long published = video.episode != null ? video.episode.optLong("pub_time") : video.view.optLong("pubdate");
        publishedMs = published > 0 && published < 10000000000L ? published * 1000 : 0;
        firstPartAlias = video.index == 0
                ? (id.equals(video.bvid) ? video.bvid + ":" + video.cid : video.bvid)
                : null;
        JSONObject dash = play.optJSONObject("dash");
        if (dash == null) throw new IllegalStateException("缺少 DASH 資料");
        long length = play.optLong("timelength");
        if (length <= 0) {
            double seconds = dash.optDouble("duration", video.seconds);
            length = seconds > 0 ? Math.round(seconds * 1000) : video.seconds * 1000L;
        }
        if (length <= 0 || length > Integer.MAX_VALUE) throw new IllegalStateException("影片長度無效");
        durationMs = (int) length;
        resumeMs = progress > 0 && progress < length ? progress : 0;
        resumeSession = resumeMs > 0 || progress == -1 || progress == length ? session : null;
        formats = BiliDashFormat.tracks(dash, durationMs);
        this.subtitles = Collections.unmodifiableList(subtitles);
        mpd = BiliDashFormat.manifest(formats, subtitles, durationMs);
        hls = null;
        startMs = -1;
        if (video.episode != null) {
            author = BiliItem.text(video.view, "title");
            title = author + " · " + BiliSeries.episodeTitle(video.episode);
            channel = "pgc:" + BiliItem.text(video.view, "season_id");
            description = BiliItem.text(video.view, "evaluate");
            views = null;
            return;
        }
        JSONObject owner = video.view.optJSONObject("owner");
        JSONObject stat = video.view.optJSONObject("stat");
        title = video.view.optString("title") + (video.multiple() ? " · " + video.partTitle(video.index) : "");
        author = owner == null ? null : owner.optString("name", null);
        channel = owner == null ? null : owner.optString("mid", null);
        description = video.view.optString("desc", null);
        views = stat == null ? null : stat.optString("view", null);
    }

    BiliPlayback(String id, JSONObject room) {
        this(id, room, url -> true);
    }

    BiliPlayback(String id, JSONObject room, Predicate<String> available) {
        if (room == null || room.optInt("live_status") != 1) {
            throw new IllegalStateException("直播間目前未開播");
        }
        this.id = id;
        firstPartAlias = null;
        hls = liveUrl(room.optJSONObject("playurl_info"), available);
        startMs = room.optLong("live_time") * 1000L;
        channel = room.optString("uid", null);
        title = room.optString("title", null);
        author = description = views = null;
        durationMs = -1;
        resumeMs = 0;
        resumeSession = null;
        publishedMs = 0;
        formats = Collections.emptyList();
        subtitles = Collections.emptyList();
        mpd = null;
    }

    private static boolean hasPlaylist(String url) {
        URI uri = URI.create(url);
        try {
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(2000);
                connection.setReadTimeout(2500);
                connection.setRequestProperty("User-Agent", BiliHttp.USER_AGENT);
                connection.setRequestProperty("Referer", "https://www.bilibili.com/");
                if (connection.getResponseCode() != 200) return false;
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                    return "#EXTM3U".equals(reader.readLine());
                }
            } finally {
                connection.disconnect();
            }
        } catch (IOException unavailable) {
            return false;
        }
    }

    private static String liveUrl(JSONObject info, Predicate<String> available) {
        JSONObject play = info == null ? null : info.optJSONObject("playurl");
        JSONArray streams = play == null ? null : play.optJSONArray("stream");
        List<String> primary = new ArrayList<>();
        List<String> backups = new ArrayList<>();
        for (int i = 0; streams != null && i < streams.length(); i++) {
            JSONObject stream = streams.optJSONObject(i);
            if (stream == null || !"http_hls".equals(stream.optString("protocol_name"))) continue;
            JSONArray formats = stream.optJSONArray("format");
            for (int j = 0; formats != null && j < formats.length(); j++) {
                JSONObject format = formats.optJSONObject(j);
                if (format == null) continue;
                JSONArray codecs = format.optJSONArray("codec");
                for (int k = 0; codecs != null && k < codecs.length(); k++) {
                    JSONObject codec = codecs.optJSONObject(k);
                    if (codec == null) continue;
                    String path = codec.optString("base_url");
                    if (!path.startsWith("/") || !path.contains(".m3u8")) continue;
                    boolean avc = "avc".equals(codec.optString("codec_name"));
                    boolean ts = "ts".equals(format.optString("format_name"));
                    JSONArray urls = codec.optJSONArray("url_info");
                    boolean firstValid = true;
                    for (int n = 0; urls != null && n < urls.length(); n++) {
                        JSONObject url = urls.optJSONObject(n);
                        if (url == null) continue;
                        String candidate = mediaUrl(url.optString("host") + path + url.optString("extra"));
                        if (candidate == null) continue;
                        List<String> choices = avc ? primary : backups;
                        if (ts && firstValid) choices.add(0, candidate);
                        else choices.add(candidate);
                        firstValid = false;
                    }
                }
            }
        }
        primary.addAll(backups);
        for (String candidate : new LinkedHashSet<>(primary)) {
            if (available.test(candidate)) return candidate;
        }
        throw new IllegalStateException("直播間沒有可播放的 HLS 串流");
    }

    static String mediaUrl(String value) {
        if (value.startsWith("//")) value = "https:" + value;
        if (value.startsWith("http://")) value = "https:" + value.substring(5);
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if ("https".equals(uri.getScheme()) && host != null && uri.getRawUserInfo() == null
                    && uri.getRawFragment() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (host.endsWith(".bilivideo.com") || host.endsWith(".bilivideo.cn")
                    || host.equals("upos-hz-mirrorakam.akamaized.net"))) return value;
        } catch (IllegalArgumentException invalid) {
            // Try the next CDN without logging signed URLs.
        }
        return null;
    }

    @Override public InputStream createMpdStream() {
        return mpd == null ? null : new ByteArrayInputStream(mpd);
    }

    @Override public Observable<InputStream> createMpdStreamObservable() {
        return mpd == null ? Observable.empty() : Observable.fromCallable(this::createMpdStream);
    }

    @Override public List<MediaFormat> getAdaptiveFormats() { return formats; }
    @Override public List<MediaSubtitle> getSubtitles() { return subtitles; }
    @Override public String getHlsManifestUrl() { return hls; }
    @Override public boolean containsDashFormats() { return mpd != null; }
    @Override public boolean containsHlsUrl() { return hls != null; }
    @Override public boolean containsMedia() { return containsDashFormats() || containsHlsUrl(); }
    @Override public boolean isLive() { return hls != null; }
    @Override public boolean isLiveContent() { return isLive(); }
    @Override public boolean isStreamSeekable() { return !isLive(); }
    @Override public String getLengthSeconds() { return isLive() ? "0" : Long.toString((durationMs + 999L) / 1000); }
    @Override public long getMediaDurationMs() { return durationMs; }
    @Override public String getVideoId() { return id; }
    @Override public String getTitle() { return title; }
    @Override public String getAuthor() { return author; }
    @Override public String getChannelId() { return channel; }
    @Override public String getDescription() { return description; }
    @Override public String getViewCount() { return views; }
    @Override public float getVolumeLevel() { return 1f; }
    @Override public long getStartTimeMs() { return startMs; }
    @Override public long getCreatedTimeMs() { return created; }
    @Override public long getStreamsExpireTimeMs() { return 0; }
    @Override public boolean isCacheActual() { return false; }
    @Override public boolean isLiveDvrEnabled() { return false; }
    @Override public boolean containsSabrFormats() { return false; }
    @Override public boolean containsDashUrl() { return false; }
    @Override public boolean containsUrlFormats() { return false; }
    @Override public boolean hasExtendedHlsFormats() { return false; }
    @Override public String getDashManifestUrl() { return null; }
    @Override public List<MediaFormat> getUrlFormats() { return Collections.emptyList(); }
    @Override public List<String> createUrlList() { return Collections.emptyList(); }
    @Override public MediaItemStoryboard createStoryboard() { return null; }
    @Override public boolean isUnplayable() { return false; }
    @Override public boolean isUnknownError() { return false; }
    @Override public String getPlayabilityReason() { return null; }
    @Override public String getStartTimestamp() { return null; }
    @Override public String getUploadDate() { return null; }
    @Override public int getStartSegmentNum() { return 0; }
    @Override public long getStartSegmentTimeUs() { return -1; }
    @Override public int getSegmentDurationUs() { return -1; }
    @Override public String getPaidContentText() { return null; }
    @Override public String getVideoPlaybackUstreamerConfig() { return null; }
    @Override public String getServerAbrStreamingUrl() { return null; }
    @Override public String getPoToken() { return null; }
    @Override public String getVisitorCookie() { return null; }
    @Override public ClientInfo getClientInfo() { return null; }
    @Override public boolean isSynced() { return false; }
    @Override public boolean isAuth() { return false; }
    @Override public String getEventId() { return null; }
    @Override public String getVisitorMonitoringData() { return null; }
    @Override public String getOfParam() { return null; }
    @Override public String getClickTrackingParams() { return null; }
    @Override public void setClickTrackingParams(String params) {}
    @Override public void sync(MediaItemFormatInfo info) {}
}
