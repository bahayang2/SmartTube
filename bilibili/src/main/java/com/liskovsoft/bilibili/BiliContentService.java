package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.rx.RxHelper;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;

import static com.liskovsoft.bilibili.BiliChannels.Order;
import static com.liskovsoft.bilibili.BiliChannels.account;
import static com.liskovsoft.bilibili.BiliContentPages.*;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.mediaserviceinterfaces.data.MediaGroup.*;

public final class BiliContentService implements ContentService {
    public BiliContentService() {}

    // BrowsePresenter reuses sources. Bind each subscription, not the cached source, to its login.
    private static <T> Observable<T> rows(ObservableOnSubscribe<T> load) {
        return Observable.defer(() -> {
            BiliSession login = BiliSignInService.instance().currentSession();
            return RxHelper.<T>create(emitter -> {
                checkLogin(login);
                load.subscribe(emitter);
            }).doOnNext(value -> checkLogin(login));
        });
    }

    static <T> Observable<T> page(Callable<T> load) {
        return Observable.defer(() -> {
            BiliSession login = BiliSignInService.instance().currentSession();
            return RxHelper.fromCallable(() -> {
                checkLogin(login);
                return load.call();
            }).doOnNext(value -> checkLogin(login));
        });
    }

    private static void checkLogin(BiliSession login) {
        if (login != BiliSignInService.instance().currentSession()) {
            throw new IllegalStateException("登入狀態已變更");
        }
    }

    // A page of ads, inaccessible items or filtered results leaves no card to scroll.
    static BiliGroup visible(BiliGroup page) {
        for (int i = 0; i < 4 && page != null && page.isEmpty() && page.getNextPageKey() != null; i++)
            page = page.nextPage();
        return page;
    }

    @Override public MediaGroup continueGroup(MediaGroup group) {
        return group instanceof BiliGroup ? visible(((BiliGroup) group).nextPage()) : null;
    }

    MediaGroup nextDisplayPage(MediaGroup group) {
        return group instanceof BiliGroup && group.getType() == TYPE_SEARCH
                ? ((BiliGroup) group).nextPage() : continueGroup(group);
    }

    @Override public Observable<MediaGroup> continueGroupObserve(MediaGroup group) {
        if (!(group instanceof BiliGroup) || group.getNextPageKey() == null) return Observable.empty();
        return page(() -> nextDisplayPage(group));
    }

    @Override public MediaGroup getGroup(MediaItem item) {
        if (item == null) throw new IllegalArgumentException("未指定內容");
        if (item.getPlaylistId() != null) return getGroup(item.getPlaylistId());
        if (item.getReloadPageKey() != null) return getGroup(item.getReloadPageKey());
        return channel(item.getChannelId());
    }

    @Override public MediaGroup getGroup(String key) {
        if (key != null && key.startsWith("pgc:")) return BiliSeries.group(key);
        if (key != null && key.startsWith("discovery:")) return BiliDiscovery.group(key);
        if (key != null && key.startsWith("space:")) return BiliSpace.group(key);
        if (BiliLibrary.LATER.equals(key) || numeric(key))
            return visible(BiliLibrary.playlist(account(), key, 1));
        if (key != null && key.startsWith("channel:")) return channel(key.substring(8));
        if (key != null && key.matches("region:[1-9][0-9]{0,5}")) return region(Integer.parseInt(key.substring(7)), 1);
        if (key != null && key.matches("live-area:[0-9]{1,4}")) return live(Integer.parseInt(key.substring(10)), 1);
        if ("home".equals(key)) return getRecommended();
        if ("popular".equals(key)) return popular(1, false);
        if ("shorts".equals(key)) return visible(popular(1, true));
        throw new IllegalArgumentException("無效的內容識別碼");
    }

    @Override public Observable<MediaGroup> getGroupObserve(MediaItem item) {
        return page(() -> getGroup(item));
    }
    @Override public Observable<MediaGroup> getGroupObserve(String key) {
        return page(() -> getGroup(key));
    }

    @Override public List<MediaGroup> getSearch(String query) { return getSearch(query, 0); }
    @Override public List<MediaGroup> getSearch(String query, int options) { return new BiliSearch(query, options).search(false); }
    @Override public List<String> getSearchTags(String query) { return BiliSearch.tags(query); }
    @Override public Observable<List<MediaGroup>> getSearchObserve(String query) { return getSearchObserve(query, 0); }
    @Override public Observable<List<MediaGroup>> getSearchObserve(String query, int options) {
        BiliSession login = BiliSignInService.instance().currentSession();
        BiliSearch search = new BiliSearch(query, options);
        return RxHelper.fromCallable(() -> {
            checkLogin(login);
            return search.search(true);
        }).doOnNext(groups -> checkLogin(login));
    }
    @Override public Observable<List<String>> getSearchTagsObserve(String query) {
        BiliSession login = BiliSignInService.instance().currentSession();
        boolean history = query == null || query.trim().isEmpty();
        long revision = BiliSearch.historyRevision();
        return RxHelper.fromCallable(() -> {
            checkLogin(login);
            return getSearchTags(query);
        }).map(tags -> {
            checkLogin(login);
            return history && revision != BiliSearch.historyRevision() ? Collections.emptyList() : tags;
        });
    }
    @Override public void clearSearchHistory() { BiliSearch.update(BiliSignInService.instance().mid(), null, false); }
    @Override public void removeSearchTag(String tag) {
        if (tag != null) BiliSearch.update(BiliSignInService.instance().mid(), tag, false);
    }

    @Override public MediaGroup getRecommended() { return visible(recommended(1)); }
    @Override public List<MediaGroup> getHome() { return Arrays.asList(getRecommended(), popular(1, false)); }
    @Override public Observable<MediaGroup> getRecommendedObserve() { return RxHelper.fromCallable(this::getRecommended); }
    @Override public Observable<List<MediaGroup>> getHomeObserve() {
        return sections(this::getRecommended, () -> popular(1, false));
    }
    @Override public Observable<List<MediaGroup>> getTrendingObserve() {
        return sections(() -> popular(1, false), Region.ANIMATION::load, Region.KNOWLEDGE::load, Region.TECH::load,
                Region.LIFE::load, Region.FILM::load, Region.FOOD::load);
    }
    @Override public Observable<MediaGroup> getShortsObserve() { return RxHelper.fromCallable(() -> visible(popular(1, true))); }
    @Override public Observable<List<MediaGroup>> getKidsHomeObserve() { return sections(Region.ANIMATION::load); }
    @Override public Observable<List<MediaGroup>> getSportsObserve() { return sections(Region.SPORTS::load); }
    @Override public Observable<List<MediaGroup>> getMusicObserve() { return sections(Region.MUSIC::load); }
    @Override public Observable<List<MediaGroup>> getNewsObserve() { return sections(Region.NEWS::load); }
    @Override public Observable<List<MediaGroup>> getGamingObserve() { return sections(Region.GAMES::load); }
    @Override public Observable<List<MediaGroup>> getLiveObserve() { return sections(() -> live(0, 1), () -> live(2, 1)); }

    @SafeVarargs
    static Observable<List<MediaGroup>> sections(Supplier<MediaGroup>... rows) {
        return rows(emitter -> {
            IllegalStateException failure = null;
            boolean loaded = false;
            for (Supplier<MediaGroup> row : rows) {
                if (emitter.isDisposed()) return;
                MediaGroup group;
                try {
                    group = row.get();
                } catch (IllegalStateException unavailable) {
                    failure = unavailable;
                    BiliPlatform.warn("BiliSections", unavailable.getMessage());
                    continue;
                }
                emitter.onNext(Collections.singletonList(group));
                loaded = true;
            }
            if (!loaded && failure != null) throw failure;
            emitter.onComplete();
        });
    }

    private BiliGroup channel(String mid) {
        if (mid != null && mid.startsWith("pgc:")) return BiliSeries.group(mid);
        return BiliSpace.UploadOrder.LATEST.load(mid, "");
    }
    @Override public Observable<List<MediaGroup>> getChannelObserve(String mid) {
        if (mid != null && mid.startsWith("pgc:")) return sections(() -> channel(mid));
        return BiliSpace.rows(mid);
    }
    @Override public Observable<List<MediaGroup>> getChannelObserve(MediaItem item) { return getChannelObserve(item.getChannelId()); }
    @Override public Observable<List<MediaGroup>> getChannelSortingOptionsObserve(String mid) {
        return RxHelper.fromCallable(() -> BiliChannels.sorting(mid));
    }
    @Override public Observable<List<MediaGroup>> getChannelSortingOptionsObserve(MediaItem item) {
        return getChannelSortingOptionsObserve(item.getChannelId());
    }
    @Override public MediaGroup getChannelSearch(String mid, String query) {
        return BiliSpace.UploadOrder.LATEST.load(mid, query);
    }
    @Override public Observable<MediaGroup> getChannelSearchObserve(String mid, String query) {
        return RxHelper.fromCallable(() -> getChannelSearch(mid, query));
    }
    @Override public Observable<MediaGroup> getMyVideosObserve() {
        return page(() -> visible(BiliChannels.myUploads()));
    }

    @Override public MediaGroup getSubscribedChannels() { return BiliChannels.following(Order.FOLLOWED); }
    @Override public MediaGroup getSubscribedChannelsByNewContent() { return BiliChannels.following(Order.UPDATED); }
    @Override public MediaGroup getSubscribedChannelsByName() { return BiliChannels.following(Order.NAME); }
    @Override public MediaGroup getSubscribedChannelsByLastViewed() { return BiliChannels.following(Order.VIEWED); }
    @Override public Observable<MediaGroup> getSubscribedChannelsObserve() {
        return page(this::getSubscribedChannels);
    }
    @Override public Observable<MediaGroup> getSubscribedChannelsByNewContentObserve() {
        return page(this::getSubscribedChannelsByNewContent);
    }
    @Override public Observable<MediaGroup> getSubscribedChannelsByNameObserve() {
        return page(this::getSubscribedChannelsByName);
    }
    @Override public Observable<MediaGroup> getSubscribedChannelsByLastViewedObserve() {
        return page(this::getSubscribedChannelsByLastViewed);
    }

    @Override public MediaGroup getSubscriptions() { return visible(BiliChannels.feed(account(), "")); }
    @Override public Observable<MediaGroup> getSubscriptionsObserve() { return page(this::getSubscriptions); }
    @Override public MediaGroup getRssFeed(String... channelIds) {
        return BiliChannels.groupFeed(channelIds);
    }
    @Override public Observable<MediaGroup> getRssFeedObserve(String... channelIds) {
        return page(() -> getRssFeed(channelIds));
    }

    @Override public Observable<MediaGroup> getPlaylistsObserve() { return page(BiliLibrary::folders); }
    @Override public Observable<List<MediaGroup>> getPlaylistRowsObserve() {
        return rows(emitter -> {
            String owner = account();
            for (MediaItem folder : BiliLibrary.folders().getMediaItems()) {
                if (emitter.isDisposed()) return;
                BiliGroup page = visible(BiliLibrary.playlist(owner, folder.getPlaylistId(), 1));
                emitter.onNext(Collections.singletonList(page));
            }
            emitter.onComplete();
        });
    }

    @Override public MediaGroup getHistory() { return visible(BiliLibrary.history(account(), "")); }
    @Override public Observable<MediaGroup> getHistoryObserve() { return page(this::getHistory); }
    @Override public void enableHistory(boolean enable) {
        if (BiliSignInService.instance().isSigned()) new BiliActions().enableHistory(enable);
    }
    @Override public void clearHistory() { new BiliActions().clearHistory(); }

    public static Observable<Void> enableHistoryObserve() {
        BiliSession login = BiliSignInService.instance().currentSession();
        return login == null ? Observable.empty() : BiliActions.observe(login, action -> action.enableHistory(true));
    }

    public static Observable<Void> clearHistoryObserve() {
        BiliSession login = BiliSignInService.instance().currentSession();
        if (login == null) return Observable.empty(); // Guest history is local only.
        return BiliActions.observe(login, BiliActions::clearHistory).doOnComplete(() -> {
            // The active profile may change between the HTTP response and main-thread delivery.
            if (login != BiliSignInService.instance().currentSession())
                throw new IllegalStateException("登入狀態已變更");
        });
    }
}
