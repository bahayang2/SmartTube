package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.FeedbackEndpoint;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BiliItem implements MediaItem {
    private static final Pattern BV = Pattern.compile("BV[0-9A-Za-z]{10}");
    private static final Pattern ARCHIVE = Pattern.compile(BV.pattern() + "(:[1-9][0-9]*)?");
    private static final Pattern PART_TITLE = Pattern.compile("(?:^| · )(P[1-9][0-9]{0,5})(?= |$)");
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,19}");
    private final int type;
    private final String title;
    private String video, channel, playlist, author, image, badge, details, date;
    private String feedbackToken;
    private String description, viewCount, likeCount;
    private String commentsKey;
    private boolean live, updated;
    private int index = -1, progress = -1, percent = -1, width, height;
    private long duration, published;

    private BiliItem(int type, String title) {
        this.type = type;
        this.title = title;
    }

    static boolean numeric(String id) {
        return id != null && NUMBER.matcher(id).matches();
    }

    public static boolean isArchive(String id) {
        return id != null && ARCHIVE.matcher(id).matches();
    }

    public static boolean isOnDemand(String id) {
        return isArchive(id) || BiliSeries.isEpisode(id);
    }

    public static String partLabel(String id, String title, String image) {
        if (image != null && !image.trim().isEmpty() || title == null || !isArchive(id)) return null;
        boolean first = id.indexOf(':') < 0;
        if (first && !title.startsWith(id + " · ")) return null;
        Matcher part = PART_TITLE.matcher(title);
        if (!part.find() || first && !"P1".equals(part.group(1))) return null;
        return part.group(1);
    }

    static String text(JSONObject row, String... keys) {
        if (row != null) {
            for (String key : keys) {
                if (row.isNull(key)) continue;
                String value = row.optString(key).trim();
                if (!value.isEmpty()) return value;
            }
        }
        return "";
    }

    static String clean(String raw) {
        return raw.replaceAll("(?i)</?em\\b[^>]*>", "").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    private static String image(String value) {
        String url = value.startsWith("//") ? "https:" + value : value.replaceFirst("^http:", "https:");
        return url.matches("https://[a-zA-Z0-9.-]+\\.(hdslb|biliimg|bilibili)\\.com/[^\\s]+") ? url : null;
    }

    static String firstImage(JSONObject row, String... fields) {
        for (String field : fields) {
            if (row.isNull(field)) continue;
            String url = image(row.optString(field).trim());
            if (url != null) return url;
        }
        return null;
    }

    private static final Pattern CLOCK = Pattern.compile("[0-9]{1,7}(:[0-5]?[0-9]){0,2}");

    private static long duration(JSONObject row) {
        for (String field : new String[]{"duration", "length", "duration_text"}) {
            String raw = row.optString(field, "").trim();
            if (!CLOCK.matcher(raw).matches()) continue;
            long seconds = 0;
            for (String part : raw.split(":")) seconds = seconds * 60 + Integer.parseInt(part);
            if (seconds > 0) return seconds * 1000;
        }
        return 0;
    }

    /** A normal archive carries its first cid too. Only a selected part needs a suffix. */
    public static BiliItem video(JSONObject row) {
        return video(row, null, null);
    }

    static BiliItem video(JSONObject row, JSONObject fallbackOwner, String selectedCid) {
        if (row == null || row.optInt("state") != 0 || row.optBoolean("is_ad") || row.optInt("is_ad") != 0) return null;
        JSONObject history = row.optJSONObject("history");
        String bv = text(history != null ? history : row, "bvid", "bv_id");
        if (!BV.matcher(bv).matches()) return null;
        if (history != null) {
            if (!"archive".equals(text(history, "business"))) return null;
            if (history.optInt("page") > 1 || row.optInt("videos") > 1 || !text(history, "part").isEmpty())
                selectedCid = text(history, "cid");
        }
        if (selectedCid != null) {
            if (!numeric(selectedCid)) selectedCid = null;
            else {
                try {
                    Long.parseLong(selectedCid);
                } catch (NumberFormatException overflow) {
                    return null;
                }
            }
        }
        // Opening a bare BV would apply the saved position to the first part.
        if (history != null && history.optInt("page") > 1 && selectedCid == null) return null;
        String title = clean(text(row, "title"));
        if (title.isEmpty()) return null;
        if (history != null && selectedCid != null) {
            int page = history.optInt("page");
            String part = clean(text(history, "part"));
            if (page > 0 && (page > 1 || row.optInt("videos") > 1 || !part.isEmpty() && !part.equals(title))) {
                title += " · P" + page + (part.isEmpty() || part.equals(title) ? "" : " " + part);
            }
        }
        if (history == null && selectedCid == null) BiliVideoDetails.remember(row);
        BiliItem item = new BiliItem(TYPE_VIDEO, title);
        String aid = text(row, "aid");
        if (history == null && aid.matches("[1-9][0-9]{0,17}")) item.commentsKey = aid;
        if ("av".equals(row.optString("goto")) && BiliContentPages.flag(row, "dislike_switch"))
            item.feedbackToken = text(row, "track_id");
        item.video = selectedCid != null ? bv + ":" + selectedCid : bv;
        JSONObject owner = row.optJSONObject("owner");
        if (owner == null) owner = row.optJSONObject("upper");
        if (owner == null) owner = row.optJSONObject("author");
        if (owner == null) owner = fallbackOwner;
        String mid = text(owner, "mid");
        if (!numeric(mid)) mid = text(row, "mid", "author_mid");
        item.channel = numeric(mid) ? mid : null;
        item.author = text(owner, "name", "uname");
        if (item.author.isEmpty() && row.opt("author") instanceof String) item.author = clean(text(row, "author"));
        if (item.author.isEmpty()) item.author = clean(text(row, "author_name"));
        item.image = firstImage(row, "pic", "cover");
        item.description = clean(text(row, "desc", "description", "intro"));
        JSONObject stat = row.optJSONObject("stat");
        if (stat == null) stat = row.optJSONObject("cnt_info");
        item.viewCount = count(stat, row, "view", "play");
        item.likeCount = count(stat, row, "like", "like");
        JSONObject dim = row.optJSONObject("dimension");
        if (dim != null) {
            item.width = dim.optInt("width");
            item.height = dim.optInt("height");
        }
        long epoch = row.optLong("pubdate", row.optLong("created", row.optLong("pubtime")));
        if (epoch <= 0 && fallbackOwner != null && selectedCid == null) epoch = fallbackOwner.optLong("pub_ts");
        if (epoch > 0 && epoch < 10000000000L) {
            item.published = epoch * 1000;
            item.date = Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault()).toLocalDate().toString();
        }
        item.details = item.author;
        if (item.date != null) item.details += (item.author.isEmpty() ? "" : " · ") + item.date;
        item.duration = duration(row);
        long seconds = item.duration / 1000;
        if (seconds > 0) {
            item.badge = (seconds >= 3600 ? seconds / 3600 + ":" : "")
                    + String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60);
        }
        // SmartTube uses -1 to consult its own saved position when the server omits progress.
        if (row.isNull("progress")) return item;
        String rawProgress = text(row, "progress");
        if (!"-1".equals(rawProgress) && !rawProgress.matches("[0-9]{1,10}")) return item;
        long position = Long.parseLong(rawProgress);
        if (position > Integer.MAX_VALUE) return item;
        item.progress = item.percent = 0;
        if (position == -1 || (seconds > 0 && position >= seconds)) item.percent = 100;
        else if (position > 0) {
            item.progress = (int) position;
            if (seconds > 0) item.percent = (int) (100L * position / seconds);
        }
        return item;
    }

    private static String count(JSONObject stat, JSONObject row, String key, String fallback) {
        String value = text(stat, key, fallback);
        if (value.isEmpty()) value = text(row, fallback);
        return value.matches("[0-9]{1,19}") ? value : null;
    }

    public String getDescription() { return description; }
    public String getViewCount() { return viewCount; }
    public String getLikeCount() { return likeCount; }

    static BiliItem live(JSONObject row) {
        String room = text(row, "roomid", "room_id");
        if (!numeric(room) || row.optInt("live_status", 1) != 1) return null;
        BiliItem item = new BiliItem(TYPE_VIDEO, clean(text(row, "title", "uname")));
        item.live = true;
        item.video = "live:" + room;
        String uid = text(row, "uid", "mid");
        item.channel = numeric(uid) ? uid : null;
        item.author = clean(text(row, "uname"));
        item.details = item.author;
        item.image = firstImage(row, "user_cover", "cover", "show_cover", "system_cover", "face");
        item.badge = "直播中";
        return item;
    }

    static BiliItem channel(JSONObject row, boolean updated) {
        String mid = text(row, "mid");
        if (!numeric(mid) || text(row, "uname").isEmpty()) return null;
        BiliItem item = new BiliItem(TYPE_CHANNEL, clean(text(row, "uname")));
        item.channel = mid;
        item.author = item.title;
        item.details = text(row, "sign", "usign");
        item.image = firstImage(row, "face", "upic");
        item.updated = updated;
        return item;
    }

    static BiliItem folder(String id, String title, String cover) {
        BiliItem item = new BiliItem(TYPE_PLAYLIST, title);
        item.playlist = id;
        item.image = image(cover);
        return item;
    }

    static BiliItem series(JSONObject row) {
        String id = text(row, "season_id");
        String title = clean(text(row, "title"));
        if (!numeric(id) || title.isEmpty()) return null;
        BiliItem item = folder("pgc:" + id, title, text(row, "horizontal_cover_16_9", "cover"));
        item.updated = BiliContentPages.flag(row, "is_new");
        String latest = text(row.optJSONObject("new_ep"), "index_show");
        if (latest.isEmpty()) latest = text(row, "index_show");
        item.details = ServiceHelper.combineItems(" · ", latest.replace('话', '話'), text(row, "progress"));
        item.badge = item.updated ? "有更新" : BiliSeries.badge(row);
        return item;
    }

    static BiliItem episode(JSONObject season, JSONObject episode) {
        String id = BiliSeries.episodeId(episode);
        if (id == null) return null;
        BiliItem item = new BiliItem(TYPE_VIDEO, BiliSeries.episodeTitle(episode));
        item.video = id;
        item.channel = "pgc:" + text(season, "season_id");
        item.author = text(season, "title");
        long published = episode.optLong("pub_time");
        if (published > 0 && published < 10000000000L) item.published = published * 1000;
        item.details = item.author;
        item.image = firstImage(episode, "cover");
        if (item.image == null) item.image = firstImage(season, "cover");
        item.duration = Math.max(0, episode.optLong("duration"));
        item.badge = BiliSeries.badge(episode);
        if (item.badge == null && item.duration > 0) item.badge = ServiceHelper.millisToTimeText(item.duration);
        return item;
    }

    BiliItem inPlaylist(String id, int position) {
        playlist = id;
        index = position;
        return this;
    }

    @Override public int getType() { return type; }
    @Override public int getId() { return (type + ":" + (video != null ? video : channel != null ? channel : playlist)).hashCode() & Integer.MAX_VALUE; }
    @Override public String getTitle() { return title; }
    @Override public String getAuthor() { return author; }
    @Override public CharSequence getSecondTitle() { return details; }
    @Override public String getVideoId() { return video; }
    @Override public String getChannelId() { return channel; }
    @Override public String getPlaylistId() { return playlist; }
    @Override public int getPlaylistIndex() { return index; }
    @Override public String getReloadPageKey() { return type == TYPE_CHANNEL ? "channel:" + channel : type == TYPE_PLAYLIST ? playlist : null; }
    @Override public boolean hasUploads() { return type == TYPE_CHANNEL || type == TYPE_PLAYLIST; }
    @Override public boolean hasNewContent() { return updated; }
    @Override public boolean isLive() { return live; }
    @Override public boolean isUpcoming() { return false; }
    @Override public boolean isShorts() { return width > 0 && height > width && duration > 0 && duration <= 180000; }
    @Override public boolean isMovie() { return false; }
    @Override public int getPercentWatched() { return percent; }
    @Override public int getStartTimeSeconds() { return progress; }
    @Override public String getContentType() { return video == null ? null : "video/mp4"; }
    @Override public long getDurationMs() { return duration; }
    @Override public String getBadgeText() { return badge; }
    @Override public String getProductionDate() { return date; }
    @Override public long getPublishedDate() { return published; }
    @Override public String getCardImageUrl() { return image; }
    @Override public String getBackgroundImageUrl() { return image; }
    @Override public int getWidth() { return width; }
    @Override public int getHeight() { return height; }
    @Override public String getFeedbackToken() { return feedbackToken; }
    public String commentsKey() { return commentsKey; }
    @Override public String getFeedbackToken2() { return null; }
    @Override public FeedbackEndpoint getFeedbackEndpoint() { return null; }
    @Override public String getParams() { return null; }
    @Override public String getVideoPreviewUrl() { return null; }
    @Override public String getAudioChannelConfig() { return null; }
    @Override public String getPurchasePrice() { return null; }
    @Override public String getRentalPrice() { return null; }
    @Override public int getRatingStyle() { return 0; }
    @Override public double getRatingScore() { return 0; }
    @Override public String getClickTrackingParams() { return null; }
    @Override public String getSearchQuery() { return null; }
}
