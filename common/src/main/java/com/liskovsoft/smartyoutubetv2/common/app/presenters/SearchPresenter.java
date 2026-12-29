package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions;
import com.liskovsoft.bilibili.BiliGroup;
import com.liskovsoft.bilibili.BiliLinks;
import com.liskovsoft.bilibili.BiliMediaItemService;
import com.liskovsoft.bilibili.BiliSearch;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.MediaServiceSearchTagProvider;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.VideoActionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.bilibili.VideoFilterPages;
import com.liskovsoft.smartyoutubetv2.common.prefs.AccountsData;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.IntentExtractor;
import io.reactivex.disposables.Disposable;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public class SearchPresenter extends BasePresenter<SearchView> implements VideoGroupPresenter {
    private static final String TAG = SearchPresenter.class.getSimpleName();
    @SuppressLint("StaticFieldLeak")
    private static SearchPresenter sInstance;
    private Disposable mScrollAction;
    private Disposable mLoadAction;
    private VideoFilterPages mFilterPages;
    private VideoGroup mPausedGroup;
    private String mSearchText;
    private boolean mIsVoice;
    private boolean mStartPlay;
    private int mSearchType = SearchOptions.TYPE_VIDEO;
    private int mOrder, mDate, mDuration;
    private Video mCurrentVideo;

    private SearchPresenter(Context context) {
        super(context);
    }

    public static SearchPresenter instance(Context context) {
        if (sInstance == null) {
            sInstance = new SearchPresenter(context);
        }

        sInstance.setContext(context);

        return sInstance;
    }

    @Override
    public void onViewInitialized() {
        super.onViewInitialized();

        if (!AccountsData.instance(getContext()).isPasswordAccepted()) {
            getView().finishReally();
            return;
        }

        getView().setTagsProvider(new MediaServiceSearchTagProvider(getSearchData().isSearchHistoryDisabled()));

        startSearchInt();
    }

    @Override
    public void onViewDestroyed() {
        super.onViewDestroyed();
        disposeActions();
    }

    @Override
    public void onFinish() {
        super.onFinish();

        mSearchText = null;
        mSearchType = SearchOptions.TYPE_VIDEO;
        mOrder = mDate = mDuration = 0;
        mIsVoice = false;
        mStartPlay = false;
    }

    @Override
    public void onVideoItemSelected(Video item) {
        mCurrentVideo = item;
    }

    @Override
    public void onVideoItemClicked(Video item) {
        if (getView() == null) {
            return;
        }

        VideoActionPresenter.instance(getContext()).apply(item);
    }

    @Override
    public void onVideoItemLongClicked(Video item) {
        if (getView() == null) {
            return;
        }

        VideoMenuPresenter.instance(getContext()).showMenu(item);
    }

    public void onTagLongClicked(Tag item) {
        if (getHistoryView() == null) {
            return;
        }

        AppDialogPresenter settingsPresenter = AppDialogPresenter.instance(getContext());

        appendRemoveSearchTagButton(settingsPresenter, item);
        settingsPresenter.appendSingleButton(AppDialogUtil.createClearSearchHistoryOption(getContext(), () -> {
            SearchView view = getHistoryView();
            if (view != null) view.clearSearchTags();
            settingsPresenter.closeDialog();
        }));

        settingsPresenter.showDialog(getContext().getString(R.string.settings_search));
    }

    private SearchView getHistoryView() {
        SearchView view = getView();
        if (view == null || getSearchData().isSearchHistoryDisabled()) return null;
        String query = view.getSearchText();
        return query == null || query.trim().isEmpty() ? view : null;
    }

    private void appendRemoveSearchTagButton(AppDialogPresenter settingsPresenter, Tag item) {
        String owner = BiliSignInService.instance().mid();
        settingsPresenter.appendSingleButton(UiOptionItem.from(getContext().getString(R.string.remove_from_search_history), option -> {
            SearchView view = getHistoryView();
            if (view != null && owner.equals(BiliSignInService.instance().mid())) {
                MediaServiceManager.instance().removeSearchTag(item.tag);
                view.removeSearchTag(item);
            }
            settingsPresenter.closeDialog();
        }));
    }

    @Override
    public boolean hasPendingActions() {
        return RxHelper.isAnyActionRunning(mLoadAction, mScrollAction);
    }

    public void onSearch(String searchText) {
        // An external query can fire both text-change and submit before the response arrives.
        if (!mStartPlay && searchText != null && searchText.equals(mSearchText) && RxHelper.isAnyActionRunning(mLoadAction)) return;
        if (mStartPlay && (searchText == null || !searchText.equals(mSearchText))) mStartPlay = false;
        // Restore the search in case the view unloaded from the memory
        mSearchText = searchText;

        if (getView() == null) {
            Log.e(TAG, "Search view has been unloaded from the memory. Low RAM?");
            startSearch(searchText);
            return;
        }

        if (BiliLinks.isLinkInput(searchText)) {
            mSearchText = null;
            mStartPlay = false;
            disposeActions();
            getView().clearSearch();
            getView().showProgressBar(true);
            mLoadAction = RxHelper.execute(RxHelper.fromCallable(() -> resolveLink(searchText.trim())),
                    open -> {
                        getView().showProgressBar(false);
                        open.run();
                    }, error -> {
                        getView().showProgressBar(false);
                        MessageHelpers.showMessage(getContext(), R.string.bili_search_link_error);
                    });
            return;
        }

        loadSearchResult(searchText);
    }

    private Runnable resolveLink(String text) throws IOException {
        URI link = BiliLinks.find(text);
        if (link == null) throw new IllegalArgumentException();
        String url = BiliLinks.needsResolution(link) ? BiliLinks.resolve(link) : link.toString();
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        String videoId = IntentExtractor.extractVideoId(intent);
        if (videoId != null) {
            int page = videoId.startsWith("BV") ? IntentExtractor.extractVideoPage(intent) : 1;
            long timeMs = IntentExtractor.extractVideoTimeMs(intent);
            if (page < 1 || (timeMs < 0 && intent.getData().getQueryParameter("t") != null)) throw new IllegalArgumentException();
            String id = page > 1 ? BiliMediaItemService.resolvePage(videoId, page) : videoId;
            return () -> PlaybackPresenter.instance(getContext()).openVideo(id, false, timeMs, false);
        }
        String query = IntentExtractor.extractSearchText(intent);
        if (query != null && !BiliLinks.isLinkInput(query)) return () -> startSearch(query);
        if (IntentExtractor.extractChannelId(intent) != null || IntentExtractor.extractPlaylistId(intent) != null
                || IntentExtractor.isATVChannelUrl(intent)) {
            return () -> SplashPresenter.instance(getContext()).applyNewIntent(intent);
        }
        throw new IllegalArgumentException();
    }

    private void loadSearchResult(String searchText) {
        boolean autoPlay = mStartPlay;
        mStartPlay = false;
        disposeActions();
        getView().showProgressBar(true);

        ContentService contentService = getContentService();

        getView().clearSearch();

        mFilterPages = new VideoFilterPages(getContext(), contentService::continueGroupObserve);
        mLoadAction = contentService.getSearchObserve(searchText, searchOptions())
                .concatMap(mFilterPages::rows)
                .subscribe(
                        mediaGroups -> {
                            boolean playNext = autoPlay;
                            for (MediaGroup mediaGroup : mediaGroups) {
                                VideoGroup group = VideoGroup.from(mediaGroup);
                                if (group.isEmpty()) {
                                    if (group.getNextPageKey() != null) mPausedGroup = group;
                                    continue;
                                }
                                if (playNext) {
                                    playNext = false;
                                    startPlayFirstVideo(group);
                                }
                                getView().updateSearch(group);
                            }
                        },
                        error -> {
                            Log.e(TAG, "loadSearchData error: %s", error.getMessage());
                            if (getView() != null) {
                                getView().showLoadError();
                            }
                        },
                        this::finishSearch
                );
    }

    private void finishSearch() {
        if (getView() == null) return;
        if (mPausedGroup == null) {
            getView().onSearchCompleted();
        } else {
            getView().showPageAction(mPausedGroup.isEmpty() ? R.string.bili_search_filtered : 0,
                    R.string.bili_search_continue, resumePage(mPausedGroup));
        }
    }

    private Runnable resumePage(VideoGroup group) {
        MediaGroup page = group.getMediaGroup();
        return () -> {
            if (group == mPausedGroup && page == group.getMediaGroup()) continueGroup(group);
        };
    }

    private void continueGroup(VideoGroup group) {
        if (mFilterPages == null || group.getNextPageKey() == null || RxHelper.isAnyActionRunning(mScrollAction)) {
            return;
        }

        if (getView() == null) {
            return;
        }

        Log.d(TAG, "continueGroup: start continue group: " + group.getTitle());

        getView().showProgressBar(true);

        MediaGroup mediaGroup = group.getMediaGroup();
        int before = group.getSize();
        mPausedGroup = null;

        ContentService contentService = getContentService();

        mScrollAction = contentService.continueGroupObserve(mediaGroup)
                .concatMap(mFilterPages::page)
                .defaultIfEmpty(new BiliGroup(group.getType(), group.getTitle(), null))
                .subscribe(
                        continueMediaGroup -> {
                            VideoGroup.from(group, continueMediaGroup);
                            if (group.getSize() == before && group.getNextPageKey() != null) mPausedGroup = group;
                            if (!group.isEmpty()) getView().updateSearch(group);
                        },
                        error -> {
                            Log.e(TAG, "continueGroup error: %s", error.getMessage());
                            if (getView() != null) {
                                mPausedGroup = group;
                                if (group.isEmpty()) {
                                    getView().showPageAction(R.string.msg_cant_load_content, R.string.phone_retry, resumePage(group));
                                } else {
                                    getView().showPageError(resumePage(group));
                                }
                            }
                        },
                        this::finishSearch
                );
    }

    @Override
    public void onScrollEnd(Video item) {
        if (item == null) {
            Log.e(TAG, "Can't scroll. Video is null.");
            return;
        }

        if (item.getGroup() == null) {
            Log.e(TAG, "Can't scroll. Video group is null.");
            return;
        }

        VideoGroup group = item.getGroup();

        Log.d(TAG, "onScrollEnd: Group title: " + group.getTitle());

        if (mPausedGroup == null) continueGroup(group);
    }

    public void startVoice() {
        startSearch(null, true, false);
    }

    public void startSearch(String searchText) {
        startSearch(searchText, false, false);
    }

    public void startPlay(String searchText) {
        mSearchType = SearchOptions.TYPE_VIDEO;
        mOrder = mDate = mDuration = 0;
        startSearch(searchText, false, true);
    }

    public Video getCurrentVideo() {
        return mCurrentVideo;
    }

    private void startSearch(String searchText, boolean isVoice, boolean startPlay) {
        disposeActions();
        mSearchText = searchText;
        mIsVoice = isVoice;
        mStartPlay = startPlay && searchText != null && !searchText.trim().isEmpty();

        getViewManager().startView(SearchView.class);
        startSearchInt();
    }

    private void startSearchInt() {
        if (getView() == null) {
            return;
        }

        if ((mIsVoice || getSearchData().isInstantVoiceSearchEnabled()) && mSearchText == null) {
            getView().startVoiceRecognition();
        } else {
            getView().startSearch(mSearchText);
        }
    }

    public void onSearchSettingsClicked() {
        if (getView() == null) {
            return;
        }

        showSettingsDialog();
    }

    public void disposeActions() {
        RxHelper.disposeActions(mLoadAction, mScrollAction);
        mFilterPages = null;
        mPausedGroup = null;
        if (getView() != null) {
            getView().showProgressBar(false);
        }
    }

    private int searchOptions() {
        return mSearchType == SearchOptions.TYPE_VIDEO ? mSearchType | mOrder | mDate | mDuration : mSearchType;
    }

    private void videoFilter(AppDialogPresenter dialog, int labels, int selected, java.util.function.IntConsumer set, int... flags) {
        String[] names = getContext().getResources().getStringArray(labels);
        List<OptionItem> items = new ArrayList<>();
        for (int i = 0; i < flags.length; i++) {
            int flag = flags[i];
            items.add(UiOptionItem.from(names[i + 1], option -> set.accept(flag), selected == flag));
        }
        dialog.appendRadioCategory(names[0], items);
    }

    private void showSettingsDialog() {
        AppDialogPresenter settingsPresenter = AppDialogPresenter.instance(getContext());
        int before = searchOptions();

        List<OptionItem> options = new ArrayList<>();

        // Bilibili searches one result type at a time, including live rooms.
        for (int[] pair : new int[][] {
                {R.string.content_type_video, SearchOptions.TYPE_VIDEO},
                {R.string.content_type_channel, SearchOptions.TYPE_CHANNEL},
                {R.string.bili_anime, BiliSearch.TYPE_ANIME},
                {R.string.bili_films, SearchOptions.TYPE_MOVIE},
                {R.string.playlist, SearchOptions.TYPE_PLAYLIST},
                {R.string.video_feature_live, SearchOptions.FEATURE_LIVE}}) {
            options.add(UiOptionItem.from(getContext().getString(pair[0]),
                    optionItem -> mSearchType = pair[1],
                    mSearchType == pair[1]));
        }

        settingsPresenter.appendRadioCategory(getContext().getString(R.string.content_type), options);
        videoFilter(settingsPresenter, R.array.bili_search_order, mOrder, value -> mOrder = value,
                0, SearchOptions.SORT_BY_UPLOAD_DATE, SearchOptions.SORT_BY_VIEW_COUNT, SearchOptions.SORT_BY_RATING);
        videoFilter(settingsPresenter, R.array.bili_search_date, mDate, value -> mDate = value,
                0, SearchOptions.UPLOAD_DATE_LAST_HOUR, SearchOptions.UPLOAD_DATE_TODAY,
                SearchOptions.UPLOAD_DATE_THIS_WEEK, SearchOptions.UPLOAD_DATE_THIS_MONTH, SearchOptions.UPLOAD_DATE_THIS_YEAR);
        videoFilter(settingsPresenter, R.array.bili_search_length, mDuration, value -> mDuration = value,
                0, SearchOptions.DURATION_UNDER_4, SearchOptions.DURATION_BETWEEN_4_20, SearchOptions.DURATION_OVER_20);
        settingsPresenter.appendSingleButton(UiOptionItem.from(getContext().getString(R.string.bili_search_clear), option -> {
            mOrder = mDate = mDuration = 0;
            settingsPresenter.closeDialog();
        }));
        settingsPresenter.showDialog(getContext().getString(R.string.settings_search), () -> {
            if (before != searchOptions()) loadSearchResult();
        });
    }

    public void forceFinish() {
        if (getView() != null) {
            getView().finishReally();
        }
    }

    private void startPlayFirstVideo(VideoGroup group) {
        for (Video video : group.getVideos()) {
            if (video.videoId != null) {
                PlaybackPresenter.instance(getContext()).openVideo(video);
                break;
            }
        }
    }

    private void loadSearchResult() {
        if (getView() == null) {
            return;
        }

        String searchText = getView().getSearchText();

        if (searchText != null && !searchText.isEmpty() && !BiliLinks.isLinkInput(searchText)) {
            loadSearchResult(searchText);
        }
    }
}
