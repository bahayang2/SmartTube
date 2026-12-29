package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;
import com.liskovsoft.bilibili.BiliSpace;
import com.liskovsoft.bilibili.BiliSpace.UploadOrder;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.VideoActionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadingManager;
import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

import java.util.ArrayList;
import java.util.List;

public class ChannelPresenter extends BasePresenter<ChannelView> implements VideoGroupPresenter {
    private static final String TAG = ChannelPresenter.class.getSimpleName();
    @SuppressLint("StaticFieldLeak")
    private static ChannelPresenter sInstance;
    private String mChannelId;
    private final List<List<MediaGroup>> mPendingGroups = new ArrayList<>();
    private Disposable mUpdateAction;
    private Disposable mScrollAction;
    private Disposable mUploadsAction;
    private boolean mReplacedUploads;
    private VideoGroup mUploads;
    private UploadFilter mFilter = UploadFilter.DEFAULT;
    private UploadFilter mDisplayedFilter = UploadFilter.DEFAULT;
    private Video mChannel;

    private static final class UploadFilter {
        static final UploadFilter DEFAULT = new UploadFilter(UploadOrder.LATEST, "");
        final UploadOrder order;
        final String query;

        UploadFilter(UploadOrder order, String query) {
            this.order = order;
            this.query = query;
        }
    }

    private interface OnChannelId {
        void onChannelId(String channelId);
    }

    public interface OnUploadsRow {
        void onUploadsRow(Observable<MediaGroup> row);
    }

    public ChannelPresenter(Context context) {
        super(context);
    }

    public static ChannelPresenter instance(Context context) {
        if (sInstance == null) {
            sInstance = new ChannelPresenter(context);
        }

        sInstance.setContext(context);

        return sInstance;
    }

    @Override
    public void onViewInitialized() {
        super.onViewInitialized();

        if (mChannelId == null && !mPendingGroups.isEmpty()) {
            getView().clear();
            for (List<MediaGroup> group : mPendingGroups) {
                updateRows(group);
            }
            mPendingGroups.clear();
        } else {
            refresh();
        }
    }

    public void refresh() {
        String channelId = getChannelId();
        if (getView() != null && channelId != null) {
            getView().clear();
            updateRows(!isCreator() || mFilter == UploadFilter.DEFAULT
                    ? obtainChannelObservable(channelId) : BiliSpace.rows(channelId, mFilter.order, mFilter.query));
        }
    }

    @Override
    public void onViewDestroyed() {
        super.onViewDestroyed();
        disposeActions();
    }

    @Override
    public void onFinish() {
        super.onFinish();

        // Destroy the cache only (!) when user pressed back (e.g. wants to explicitly kill the activity)
        // Otherwise keep the cache to easily restore in case activity is killed by the system.
        mChannelId = null;
        mChannel = null;
        resetFilter();
        mPendingGroups.clear();
        disposeActions();
    }

    @Override
    public void onVideoItemSelected(Video item) {
        // NOP
    }

    @Override
    public void onVideoItemClicked(Video item) {
        VideoActionPresenter.instance(getContext()).apply(item);
    }

    @Override
    public void onVideoItemLongClicked(Video item) {
        VideoMenuPresenter.instance(getContext()).showMenu(item);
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

        continueGroup(group);
    }

    @Override
    public boolean hasPendingActions() {
        return RxHelper.isAnyActionRunning(mScrollAction, mUpdateAction, mUploadsAction);
    }

    public static boolean canOpenChannel(Video item) {
        if (item == null) {
            return false;
        }

        return item.videoId != null || item.channelId != null || item.belongsToChannelUploads();
    }

    public void openChannel(Video item) {
        mChannel = item;
        extractChannelId(item, this::openChannel);
    }

    public void openChannel(String channelId) {
        if (channelId == null) {
            return;
        }

        disposeActions();
        resetFilter();

        if (mChannel != null && !channelId.equals(mChannel.channelId)) {
            mChannel = null;
        }
        if ((mChannel == null || mChannel.hasVideo() && mChannel.getAuthor() == null) && isCreatorId(channelId)) {
            mChannel = new Video();
            mChannel.channelId = channelId;
            mChannel.title = "UID " + channelId;
        }
        mChannelId = channelId;

        if (getView() != null) {
            getView().clear();
            updateRows(obtainChannelObservable(channelId));
            // Fix double results. Prevent from doing the same in onViewInitialized()
            //mChannelId = null;
        }

        getViewManager().startView(ChannelView.class);
    }

    public String getChannelId() {
        return mChannel != null && mChannel.channelId != null ? mChannel.channelId : mChannelId;
    }

    public void setChannelId(String channelId) {
        mChannelId = channelId;
    }

    public Video getChannel() {
        return mChannel;
    }

    public void setChannel(Video channel) {
        mChannel = channel;
    }

    private void disposeActions() {
        disposeRows();
        getServiceManager().disposeActions();
    }

    private void disposeRows() {
        RxHelper.disposeActions(mUpdateAction, mScrollAction, mUploadsAction);
        mReplacedUploads = false;
        mUploads = null;
    }

    private void resetFilter() {
        mFilter = UploadFilter.DEFAULT;
        mDisplayedFilter = UploadFilter.DEFAULT;
    }

    private static boolean isCreatorId(String id) {
        return id != null && id.matches("[1-9][0-9]{0,19}");
    }

    public boolean isCreator() {
        return isCreatorId(getChannelId());
    }

    public String getSearchQuery() {
        return mFilter.query;
    }

    public boolean hasEmptySearch() {
        return mUploads != null && mUploads.isEmpty() && !mDisplayedFilter.query.isEmpty();
    }

    private void updateRows(Observable<List<MediaGroup>> group) {
        Log.d(TAG, "updateRows: Start loading...");

        disposeActions();

        mDisplayedFilter = mFilter;
        getView().showProgressBar(true);

        mUpdateAction = group
                .subscribe(
                        this::updateRows,
                        error -> {
                            Log.e(TAG, "updateRows error: %s", error.getMessage());
                            showLoadError();
                        }
                 );
    }

    private void showLoadError() {
        if (getView() == null) return;
        getView().showLoadError();
        if (!getView().isEmpty()) MessageHelpers.showMessage(getContext(), R.string.msg_cant_load_content);
    }

    public Observable<List<MediaGroup>> obtainChannelObservable(String channelId) {
        return getContentService().getChannelObserve(channelId);
    }

    public void updateRows(List<MediaGroup> mediaGroups) {
        if (getView() == null) { // starting from outside (e.g. MediaServiceManager)
            mChannelId = null;
            mPendingGroups.add(mediaGroups);
            getViewManager().startView(ChannelView.class);
            return;
        }

        // The view could be running in the background
        getViewManager().startView(ChannelView.class);

        for (MediaGroup mediaGroup : mediaGroups) {
            if (mediaGroup.isEmpty() && (mediaGroup.getChannelId() == null || mDisplayedFilter.query.isEmpty())) continue;

            VideoGroup group = VideoGroup.from(mediaGroup);
            if (mediaGroup.getChannelId() != null) {
                if (mReplacedUploads) continue;
                group.setId(MediaGroup.TYPE_CHANNEL);
                mUploads = group;
            }
            getView().update(group);
        }

        getView().showProgressBar(false);
    }

    private void continueGroup(VideoGroup group) {
        if (RxHelper.isAnyActionRunning(mScrollAction, mUploadsAction)) {
            return;
        }

        if (getView() == null) {
            Log.e(TAG, "Can't continue group. The view is null.");
            return;
        }

        if (group == null) {
            Log.e(TAG, "Can't continue group. The group is null.");
            return;
        }

        Log.d(TAG, "continueGroup: start continue group: " + group.getTitle());

        MediaGroup mediaGroup = group.getMediaGroup();
        if (group.getId() == MediaGroup.TYPE_CHANNEL && group != mUploads) return;
        if (mediaGroup == null || mediaGroup.getNextPageKey() == null) {
            return;
        }

        getView().showProgressBar(true);
        mScrollAction = getContentService().continueGroupObserve(mediaGroup)
                .subscribe(
                        continueMediaGroup -> {
                            VideoGroup newGroup = VideoGroup.from(group, continueMediaGroup);
                            if (!continueMediaGroup.isEmpty()) {
                                getView().update(newGroup);
                            }
                        },
                        error -> {
                            Log.e(TAG, "continueGroup error: %s", error.getMessage());
                            if (getView() != null) {
                                getView().showProgressBar(false);
                            }
                        },
                        () -> getView().showProgressBar(false)
                );
    }

    public void clear() {
        disposeRows();
        resetFilter();
        if (getView() != null) {
            getView().clear();
        }
        mChannel = null;
        mChannelId = null;
    }

    private void extractChannelId(Video item, OnChannelId callback) {
        if (item != null) {
            if (item.channelId != null) {
                callback.onChannelId(item.channelId);
            } else if (item.videoId != null) {
                LoadingManager.showLoading(getContext(), true);
                getServiceManager().loadChannelId(item, channelId -> {
                    LoadingManager.showLoading(getContext(), false);
                    item.channelId = channelId;
                    if (item.channelId != null) callback.onChannelId(item.channelId);
                    else MessageHelpers.showMessage(getContext(), R.string.msg_cant_load_content);
                },
                e -> {
                    LoadingManager.showLoading(getContext(), false);
                    MessageHelpers.showMessage(getContext(), R.string.msg_cant_load_content);
                },
                () -> LoadingManager.showLoading(getContext(), false));
            } else if (item.belongsToChannelUploads()) {
                LoadingManager.showLoading(getContext(), true);
                // Maybe this is subscribed items view
                ChannelUploadsPresenter.instance(getContext())
                        .obtainGroup(item, group -> {
                            LoadingManager.showLoading(getContext(), false);
                            // Some uploads groups doesn't contain channel button.
                            // Use data from first item instead.
                            if (group.getChannelId() == null) {
                                List<MediaItem> mediaItems = group.getMediaItems();

                                // Filter collaborative items
                                MediaItem first = Helpers.findFirst(mediaItems, mediaItem -> Helpers.startsWith(mediaItem.getAuthor(), item.getAuthor()));

                                if (first == null && mediaItems != null && !mediaItems.isEmpty()) {
                                    first = mediaItems.get(0);
                                }

                                if (first != null) {
                                    extractChannelId(Video.from(first), callback);
                                }

                                return;
                            }

                            item.channelId = group.getChannelId();
                            callback.onChannelId(item.channelId);
                        },
                        e -> LoadingManager.showLoading(getContext(), false),
                        () -> LoadingManager.showLoading(getContext(), false));
            }
        }
    }

    public void onSearchSettingsClicked() {
        String channelId = getChannelId();
        if (!isCreatorId(channelId)) return;
        AppDialogPresenter dialogPresenter = AppDialogPresenter.instance(getContext());
        List<OptionItem> options = new ArrayList<>();
        for (UploadOrder order : UploadOrder.values()) {
            options.add(UiOptionItem.from(order.title, item -> {
                if (channelId.equals(getChannelId())) replaceUploads(order, mFilter.query);
            }, mFilter.order == order));
        }
        dialogPresenter.appendRadioCategory(getContext().getString(R.string.search_sorting), options);
        dialogPresenter.showDialog();
    }

    public boolean onSearchSubmit(String query) {
        if (!isCreator()) return false;
        replaceUploads(mFilter.order, query != null ? query.trim() : "");
        return true;
    }

    private void replaceUploads(UploadOrder order, String query) {
        String channelId = getChannelId();
        if (getView() == null || channelId == null) {
            return;
        }

        RxHelper.disposeActions(mUploadsAction, mScrollAction);
        mFilter = new UploadFilter(order, query);
        getView().showProgressBar(true);
        mUploadsAction = order.observe(channelId, query).subscribe(
                items -> {
                    if (getView() == null) {
                        return;
                    }

                    VideoGroup update = VideoGroup.from(items);

                    // A position of -1 clears all rows, including the creator's collections.
                    update.setId(MediaGroup.TYPE_CHANNEL);
                    update.setPosition(0);
                    if (mUploads != null) update.setAction(VideoGroup.ACTION_REPLACE);
                    mUploads = update;
                    mReplacedUploads = true;
                    mDisplayedFilter = mFilter;
                    getView().update(update);
                    getView().showProgressBar(false);
                },
                error -> {
                    Log.e(TAG, "replaceUploads error: %s", error.getMessage());
                    if (mUploads != null) mFilter = mDisplayedFilter;
                    showLoadError();
                }
        );
    }
}
