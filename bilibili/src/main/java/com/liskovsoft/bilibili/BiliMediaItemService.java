package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.DeArrowData;
import com.liskovsoft.mediaserviceinterfaces.data.DislikeData;
import com.liskovsoft.mediaserviceinterfaces.data.FeedbackEndpoint;
import com.liskovsoft.mediaserviceinterfaces.data.FeedbackReasons;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment;
import com.liskovsoft.sharedutils.rx.RxHelper;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import io.reactivex.Observable;

public final class BiliMediaItemService implements MediaItemService {
    private static final BiliMediaItemService INSTANCE = new BiliMediaItemService();

    public BiliMediaItemService() {}
    public static BiliMediaItemService instance() { return INSTANCE; }

    public Observable<Void> markWatchedObserve(String id) {
        return BiliActions.observe(action -> action.markWatched(id));
    }

    public static String resolvePage(String bv, int number) {
        BiliVideoDetails video = BiliVideoDetails.load(bv);
        if (number <= 0 || video.pages == null || number > video.pages.length())
            throw new IllegalStateException("找不到指定的分 P");
        org.json.JSONObject page = video.pages.optJSONObject(number - 1);
        if (page == null || page.optInt("page", number) != number || page.optLong("cid") <= 0)
            throw new IllegalStateException("找不到指定的分 P");
        return video.bvid + ":" + page.optLong("cid");
    }

    @Override public MediaItemFormatInfo getFormatInfo(MediaItem item) { return getFormatInfo(item.getVideoId()); }
    @Override public MediaItemFormatInfo getFormatInfo(String id) { return BiliPlayback.resolve(id); }
    @Override public MediaItemFormatInfo getFormatInfo(String id, String tracking) { return getFormatInfo(id); }
    @Override public Observable<MediaItemFormatInfo> getFormatInfoObserve(MediaItem item) {
        return RxHelper.fromCallable(() -> getFormatInfo(item));
    }
    @Override public Observable<MediaItemFormatInfo> getFormatInfoObserve(String id) {
        return RxHelper.fromCallable(() -> getFormatInfo(id));
    }
    @Override public Observable<MediaItemFormatInfo> getFormatInfoObserve(String id, String tracking) {
        return getFormatInfoObserve(id);
    }

    @Override public MediaItemMetadata getMetadata(MediaItem item) {
        return getMetadata(item.getVideoId(), item.getPlaylistId(), item.getPlaylistIndex(), item.getParams());
    }
    @Override public MediaItemMetadata getMetadata(String id) { return BiliMetadata.load(id); }
    @Override public MediaItemMetadata getMetadata(String id, String playlist, int index, String params) {
        if (!BiliLibrary.LATER.equals(playlist) && !BiliItem.numeric(playlist)) return getMetadata(id);
        String owner = BiliSignInService.instance().mid();
        if (id != null && owner.isEmpty()) return getMetadata(id);
        BiliGroup group = BiliLibrary.playlist(BiliChannels.account(), playlist, Math.max(0, index) / 20 + 1);
        BiliMetadata metadata = BiliMetadata.load(id == null ? BiliPlaylistContext.videoId(group, index) : id);
        metadata.attachPlaylist(group);
        BiliChannels.check(owner);
        return metadata;
    }
    @Override public Observable<MediaItemMetadata> getMetadataObserve(MediaItem item) {
        return RxHelper.fromCallable(() -> getMetadata(item));
    }
    @Override public Observable<MediaItemMetadata> getMetadataObserve(String id) {
        return RxHelper.fromCallable(() -> getMetadata(id));
    }
    @Override public Observable<MediaItemMetadata> getMetadataObserve(String id, String playlist, int index, String params) {
        return RxHelper.fromCallable(() -> getMetadata(id, playlist, index, params));
    }

    @Override public void updateHistoryPosition(MediaItem item, float seconds) {
        updateHistoryPosition(item.getVideoId(), seconds);
    }
    @Override public void updateHistoryPosition(String id, float seconds) {
        if (id != null && !id.startsWith("live:") && !BiliSignInService.instance().mid().isEmpty()) {
            new BiliActions().history(id, seconds);
        }
    }
    @Override public Observable<Void> updateHistoryPositionObserve(MediaItem item, float seconds) {
        return updateHistoryPositionObserve(item.getVideoId(), seconds);
    }
    @Override public Observable<Void> updateHistoryPositionObserve(String id, float seconds) {
        BiliSession login = BiliSignInService.instance().currentSession();
        if (login == null || id == null || id.startsWith("live:") || id.startsWith("ep:")) return Observable.empty();
        return BiliActions.observe(login, action -> action.history(id, seconds));
    }

    @Override public void setLike(MediaItem item) { new BiliActions().like(item.getVideoId(), true); }
    @Override public void removeLike(MediaItem item) { new BiliActions().like(item.getVideoId(), false); }
    @Override public void subscribe(MediaItem item) { subscribe(item.getChannelId()); }
    @Override public void unsubscribe(MediaItem item) { unsubscribe(item.getChannelId()); }
    @Override public void subscribe(String mid) { new BiliActions().follow(mid, true); }
    @Override public void unsubscribe(String mid) { new BiliActions().follow(mid, false); }
    @Override public Observable<Void> setLikeObserve(MediaItem item) {
        String id = item.getVideoId();
        return BiliActions.observe(action -> action.like(id, true));
    }
    @Override public Observable<Void> removeLikeObserve(MediaItem item) {
        String id = item.getVideoId();
        return BiliActions.observe(action -> action.like(id, false));
    }
    @Override public Observable<Void> subscribeObserve(MediaItem item) {
        return subscribeObserve(item.getChannelId());
    }
    @Override public Observable<Void> unsubscribeObserve(MediaItem item) {
        return unsubscribeObserve(item.getChannelId());
    }
    @Override public Observable<Void> subscribeObserve(String mid) {
        return BiliActions.observe(action -> action.follow(mid, true));
    }
    @Override public Observable<Void> unsubscribeObserve(String mid) {
        return BiliActions.observe(action -> action.follow(mid, false));
    }

    @Override public List<PlaylistInfo> getPlaylistsInfo(String id) { return new BiliFavorites().list(id); }
    @Override public void removeFromPlaylist(String fid, String id) { new BiliFavorites().change(fid, id, false); }
    @Override public void renamePlaylist(String fid, String name) { new BiliFavorites().rename(fid, name); }
    @Override public void removePlaylist(String fid) { new BiliFavorites().delete(fid); }
    @Override public Observable<List<PlaylistInfo>> getPlaylistsInfoObserve(String id) {
        return BiliContentService.page(() -> getPlaylistsInfo(id));
    }
    @Override public Observable<Void> addToPlaylistObserve(String fid, String id) {
        return BiliActions.observe(action -> new BiliFavorites(action).change(fid, id, true));
    }
    @Override public Observable<Void> addToPlaylistObserve(String fid, MediaItem item) {
        return addToPlaylistObserve(fid, item.getVideoId());
    }
    @Override public Observable<Void> removeFromPlaylistObserve(String fid, String id) {
        return BiliActions.observe(action -> new BiliFavorites(action).change(fid, id, false));
    }
    @Override public Observable<Void> createPlaylistObserve(String name, MediaItem item) {
        return createPlaylistObserve(name, item == null ? null : item.getVideoId());
    }
    @Override public Observable<Void> createPlaylistObserve(String name, String id) {
        return BiliActions.observe(action -> new BiliFavorites(action).create(name, id));
    }
    @Override public Observable<Void> renamePlaylistObserve(String fid, String name) {
        return BiliActions.observe(action -> new BiliFavorites(action).rename(fid, name));
    }
    @Override public Observable<Void> removePlaylistObserve(String fid) {
        return BiliActions.observe(action -> new BiliFavorites(action).delete(fid));
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("Bilibili 不支援此操作");
    }

    @Override public void setDislike(MediaItem item) { throw unsupported(); }
    @Override public void removeDislike(MediaItem item) { throw unsupported(); }
    @Override public void markAsNotInterested(String token) { throw unsupported(); }
    @Override public void setPlaylistOrder(String fid, int order) { throw unsupported(); }
    @Override public Observable<Void> setDislikeObserve(MediaItem item) { return Observable.error(unsupported()); }
    @Override public Observable<Void> removeDislikeObserve(MediaItem item) { return Observable.error(unsupported()); }
    @Override public Observable<Void> markAsNotInterestedObserve(String token) { return Observable.error(unsupported()); }
    @Override public Observable<Void> setPlaylistOrderObserve(String fid, int order) { return Observable.error(unsupported()); }
    @Override public Observable<Void> savePlaylistObserve(String fid) { return Observable.error(unsupported()); }
    @Override public Observable<Void> savePlaylistObserve(MediaItem item) { return Observable.error(unsupported()); }

    @Override public MediaItemStoryboard getStoryboard(MediaItem item) { return getStoryboard(item.getVideoId()); }
    @Override public MediaItemStoryboard getStoryboard(String id) { return BiliStoryboard.load(id); }
    @Override public Observable<MediaItemStoryboard> getStoryboardObserve(MediaItem item) {
        return getStoryboardObserve(item.getVideoId());
    }
    @Override public Observable<MediaItemStoryboard> getStoryboardObserve(String id) {
        return RxHelper.create(emitter -> {
            MediaItemStoryboard storyboard = getStoryboard(id);
            if (storyboard != null) emitter.onNext(storyboard);
            emitter.onComplete();
        });
    }
    @Override public FeedbackReasons getFeedbackReasons(String token) { return null; }
    @Override public Observable<FeedbackReasons> getFeedbackReasonsObserve(String token) { return Observable.empty(); }
    @Override public List<String> getFeedbackTokens(FeedbackEndpoint endpoint) { return Collections.emptyList(); }
    @Override public Observable<List<String>> getFeedbackTokensObserve(FeedbackEndpoint endpoint) {
        return Observable.just(getFeedbackTokens(endpoint));
    }
    @Override public List<SponsorSegment> getSponsorSegments(String id) { return Collections.emptyList(); }
    @Override public List<SponsorSegment> getSponsorSegments(String id, Set<String> categories) { return getSponsorSegments(id); }
    @Override public Observable<List<SponsorSegment>> getSponsorSegmentsObserve(String id) {
        return Observable.just(getSponsorSegments(id));
    }
    @Override public Observable<List<SponsorSegment>> getSponsorSegmentsObserve(String id, Set<String> categories) {
        return getSponsorSegmentsObserve(id);
    }
    @Override public Observable<DeArrowData> getDeArrowDataObserve(String id) { return Observable.empty(); }
    @Override public Observable<DeArrowData> getDeArrowDataObserve(List<String> ids) { return Observable.empty(); }
    @Override public Observable<DislikeData> getDislikeDataObserve(String id) { return Observable.empty(); }
    @Override public Observable<String> getUnlocalizedTitleObserve(String id) { return Observable.empty(); }
}
