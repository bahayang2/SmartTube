package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.ChapterItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static com.liskovsoft.bilibili.BiliVideoDetails.API;

public final class BiliMetadata implements MediaItemMetadata {
    private final String id;
    private final List<MediaGroup> suggestions = new ArrayList<>();
    private String title, description, author, photo, mid, views, likes, published, commentsKey, followers;
    private long durationMs, publishedMs;
    private boolean live, subscribed, liked;
    private int percent;
    private MediaItem next;
    private BiliGroup partsGroup;
    private String audienceLabel;
    private String cardImage;
    private BiliPlaylistContext playlist;

    static BiliMetadata load(String id) {
        BiliMetadata metadata;
        boolean signed = !BiliSignInService.instance().mid().isEmpty();
        if (id != null && id.matches("live:[1-9][0-9]*")) {
            String api = "https://api.live.bilibili.com/";
            String number = id.substring(5);
            JSONObject data = optional(() -> BiliHttp.get(api + "xlive/web-room/v1/index/getInfoByRoom?room_id="
                    + number).optJSONObject("data"));
            if (data != null && data.optJSONObject("room_info") != null) {
                metadata = new BiliMetadata(id, data);
            } else {
                JSONObject room = BiliHttp.get(api + "room/v1/Room/get_info?room_id=" + number).optJSONObject("data");
                JSONObject anchor = optional(() -> BiliHttp.get(api + "live_user/v1/UserInfo/get_anchor_in_room?roomid="
                        + number).optJSONObject("data"));
                metadata = new BiliMetadata(id, room, anchor == null ? null : anchor.optJSONObject("info"));
            }
        } else {
            BiliVideoDetails video = BiliVideoDetails.load(id);
            metadata = new BiliMetadata(video);
            if (video.episode != null) return metadata;
            JSONObject related = optional(() -> BiliHttp.get(API + "web-interface/archive/related?bvid=" + video.bvid));
            if (related != null) metadata.addRelated(video.bvid, related.optJSONArray("data"));
            if (signed) {
                JSONObject status = optional(() -> BiliHttp.get(API + "web-interface/archive/has/like?aid=" + video.aid));
                metadata.liked = status != null && status.optInt("data") == 1;
                Map<String, String> params = new HashMap<>();
                params.put("bvid", video.bvid);
                params.put("cid", Long.toString(video.cid));
                JSONObject player = optional(() -> BiliHttp.wbi(API + "player/wbi/v2", params));
                if (player != null) metadata.percent = video.progress(player.optJSONObject("data"));
            }
        }
        if (signed && metadata.mid != null) {
            JSONObject relation = optional(() -> BiliHttp.get(API + "relation?fid=" + metadata.mid));
            if (relation != null) metadata.subscribed = BiliActions.following(metadata.mid, relation.optJSONObject("data"));
        }
        return metadata;
    }

    // A failed secondary endpoint must not disable the description, parts or comments.
    private static JSONObject optional(Supplier<JSONObject> request) {
        try {
            return request.get();
        } catch (IllegalStateException unavailable) {
            BiliPlatform.warn("BiliMetadata", "無法取得附加資料：" + unavailable.getClass().getSimpleName());
            return null;
        }
    }

    BiliMetadata(BiliVideoDetails video) {
        id = video.id;
        JSONObject view = video.view;
        long seconds = video.episode != null ? video.episode.optLong("pub_time") : view.optLong("pubdate");
        publishedMs = seconds > 0 && seconds < 10000000000L ? seconds * 1000L : 0;
        published = date(publishedMs / 1000L);
        commentsKey = Long.toString(video.aid);
        if (video.episode != null) {
            BiliGroup group = BiliSeries.episodes(view);
            author = group.getTitle();
            mid = group.getReloadPageKey();
            photo = image(BiliItem.text(view, "cover"));
            cardImage = BiliItem.firstImage(video.episode, "cover");
            if (cardImage == null) cardImage = photo;
            title = author + " · " + BiliSeries.episodeTitle(video.episode);
            description = BiliItem.text(view, "evaluate");
            durationMs = video.episode.optLong("duration");
            subscribed = BiliContentPages.flag(view.optJSONObject("user_status"), "follow");
            List<MediaItem> episodes = group.getMediaItems();
            suggestions.add(new BiliGroup(MediaGroup.TYPE_SUGGESTIONS, "選集", episodes).reload(mid));
            for (int i = 0; i + 1 < episodes.size(); i++) {
                if (id.equals(episodes.get(i).getVideoId())) {
                    next = episodes.get(i + 1);
                    break;
                }
            }
            return;
        }
        title = view.optString("title");
        if (video.index >= 0) cardImage = BiliItem.firstImage(video.pages.optJSONObject(video.index), "first_frame");
        if (cardImage == null) cardImage = BiliItem.firstImage(view, "pic", "cover");
        description = view.optString("desc");
        durationMs = video.seconds * 1000L;
        JSONObject owner = view.optJSONObject("owner");
        if (owner != null) {
            author = owner.optString("name");
            photo = image(owner.optString("face"));
            if (owner.optLong("mid") > 0) mid = Long.toString(owner.optLong("mid"));
        }
        JSONObject stat = view.optJSONObject("stat");
        if (stat != null) {
            views = stat.optString("view", null);
            likes = stat.optString("like", null);
        }
        if (video.multiple()) {
            title += " · " + video.partTitle(video.index);
            addParts(video);
        }
    }

    BiliMetadata(String id, JSONObject data) {
        this(id, data == null ? null : data.optJSONObject("room_info"),
                data == null || data.optJSONObject("anchor_info") == null ? null :
                        data.optJSONObject("anchor_info").optJSONObject("base_info"));
    }

    BiliMetadata(String id, JSONObject room, JSONObject base) {
        this.id = id;
        if (room == null || room.optLong("uid") <= 0) throw new IllegalStateException("無法取得直播間資料");
        mid = Long.toString(room.optLong("uid"));
        live = room.optInt("live_status") == 1;
        title = room.optString("title");
        cardImage = BiliItem.firstImage(room, "user_cover", "cover", "show_cover", "system_cover", "keyframe");
        description = room.optString("description");
        audienceLabel = BiliItem.text(room.optJSONObject("watched_show"), "text_large");
        long attention = room.optLong("attention", -1);
        followers = attention >= 0 ? attention + " 粉絲" : null;
        if (base != null && base.optLong("uid", room.optLong("uid")) == room.optLong("uid")) {
            author = base.optString("uname");
            photo = image(base.optString("face"));
        }
    }

    private void addParts(BiliVideoDetails video) {
        List<MediaItem> parts = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < video.pages.length(); i++) {
            JSONObject page = video.pages.optJSONObject(i);
            long cid = page == null ? 0 : page.optLong("cid");
            if (cid <= 0 || !seen.add(cid)) continue;
            Map<String, Object> row = new HashMap<>();
            row.put("bvid", video.bvid);
            row.put("title", video.partTitle(i));
            row.put("duration", page.optInt("duration"));
            String frame = image(BiliItem.text(page, "first_frame"));
            row.put("pic", frame != null ? frame : video.view.optString("pic"));
            row.put("pubdate", video.view.optLong("pubdate"));
            MediaItem item = BiliItem.video(new JSONObject(row), video.view.optJSONObject("owner"), Long.toString(cid));
            if (item == null) continue;
            parts.add(item);
            if (next == null && i > video.index) next = item;
        }
        if (!parts.isEmpty()) {
            partsGroup = new BiliGroup(MediaGroup.TYPE_SUGGESTIONS, "影片分 P", parts);
            suggestions.add(partsGroup);
        }
    }

    void addRelated(String bvid, JSONArray rows) {
        if (rows == null) return;
        Set<String> seen = new HashSet<>();
        seen.add(bvid);
        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            MediaItem item = BiliItem.video(rows.optJSONObject(i));
            if (item != null && seen.add(item.getVideoId())) items.add(item);
        }
        if (items.isEmpty()) return;
        suggestions.add(new BiliGroup(MediaGroup.TYPE_SUGGESTIONS, "相關影片", items));
        if (next == null) next = items.get(0);
    }

    void attachPlaylist(BiliGroup group) {
        playlist = BiliPlaylistContext.find(group, id);
        if (playlist == null) return;
        suggestions.add(0, group);
        if (partsGroup != null) {
            for (MediaItem part : partsGroup.getMediaItems()) {
                ((BiliItem) part).inPlaylist(playlist.getPlaylistId(), playlist.getCurrentIndex());
            }
            if (partsGroup.getMediaItems().contains(next)) return;
        }
        try {
            next = playlist.next();
        } catch (IllegalStateException unavailable) {
            // Keep the current page available for retry; never autoplay an unrelated recommendation.
            next = null;
        }
    }

    static String date(long timestamp) {
        return timestamp > 0 && timestamp < 253402300800L
                ? Instant.ofEpochSecond(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toString() : null;
    }

    static String image(String url) {
        String https = url.startsWith("//") ? "https:" + url : url.replaceFirst("^http:", "https:");
        return https.matches("https://[a-zA-Z0-9.-]+\\.(hdslb|biliimg|bilibili)\\.com/[^\\s]+") ? https : null;
    }

    public static long getPublishedDateMs(MediaItemFormatInfo info) {
        return info instanceof BiliPlayback ? ((BiliPlayback) info).publishedMs : 0;
    }

    public long getPublishedDateMs() { return publishedMs; }
    public String getCardImageUrl() { return cardImage; }
    @Override public String getTitle() { return title; }
    @Override public CharSequence getSecondTitle() {
        List<String> parts = new ArrayList<>();
        if (author != null && !author.isEmpty()) parts.add(author);
        if (views != null) parts.add(views + " 次觀看");
        if (audienceLabel != null && !audienceLabel.isEmpty()) parts.add(audienceLabel);
        if (published != null) parts.add(published);
        return String.join(" · ", parts);
    }
    @Override public String getDescription() { return description; }
    @Override public String getAuthor() { return author; }
    @Override public String getAuthorImageUrl() { return photo; }
    @Override public String getViewCount() { return views; }
    @Override public String getLikeCount() { return likes; }
    @Override public String getDislikeCount() { return null; }
    @Override public String getSubscriberCount() { return followers; }
    @Override public String getPublishedDate() { return published; }
    @Override public String getVideoId() { return id; }
    @Override public MediaItem getNextVideo() { return next; }
    @Override public MediaItem getShuffleVideo() { return null; }
    @Override public boolean isSubscribed() { return subscribed; }
    @Override public boolean isLive() { return live; }
    @Override public String getLiveChatKey() { return null; }
    @Override public String getCommentsKey() { return commentsKey; }
    @Override public boolean isUpcoming() { return false; }
    @Override public String getChannelId() { return mid; }
    @Override public String getParams() { return null; }
    @Override public int getPercentWatched() { return percent; }
    @Override public int getLikeStatus() { return liked ? LIKE_STATUS_LIKE : LIKE_STATUS_INDIFFERENT; }
    @Override public List<MediaGroup> getSuggestions() { return suggestions; }
    @Override public PlaylistInfo getPlaylistInfo() { return playlist; }
    @Override public List<ChapterItem> getChapters() { return null; }
    @Override public List<NotificationState> getNotificationStates() { return null; }
    @Override public long getDurationMs() { return durationMs; }
    @Override public String getBadgeText() { return live ? "直播中" : null; }
}
