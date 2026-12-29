package com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu;

import android.content.Context;
import com.liskovsoft.bilibili.BiliMediaItemService;
import com.liskovsoft.bilibili.BiliSeries;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.ServiceManager;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.bilibili.BiliItem;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.CommentsController;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.misc.BiliCompanion;
import com.liskovsoft.smartyoutubetv2.common.misc.StreamReminderService;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.BlockedChannelData;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.BiliInteractionDialog;
import com.liskovsoft.bilibili.BiliServiceManager;
import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class VideoMenuPresenter extends BaseMenuPresenter {
    private static final String TAG = VideoMenuPresenter.class.getSimpleName();
    private final MediaItemService mMediaItemService;
    private final AppDialogPresenter mDialogPresenter;
    private final MediaServiceManager mServiceManager;
    private Disposable mSubscribeAction;
    private Disposable mPlaylistsInfoAction;
    private Video mVideo;
    public static WeakReference<Video> sVideoHolder = new WeakReference<>(null);
    private boolean mIsBlockChannelEnabled;
    private boolean mIsRemoveFromHistoryButtonEnabled;
    private boolean mIsOpenChannelButtonEnabled;
    private boolean mIsOpenChannelUploadsButtonEnabled;
    private boolean mIsSubscribeButtonEnabled;
    private boolean mIsShareLinkButtonEnabled;
    private boolean mIsShareQRLinkButtonEnabled;
    private boolean mIsAddToWatchLaterButtonEnabled;
    private boolean mIsAddToPlaylistButtonEnabled;
    private boolean mIsAddToRecentPlaylistButtonEnabled;
    private boolean mIsReturnToBackgroundVideoEnabled;
    private boolean mIsOpenPlaylistButtonEnabled;
    private boolean mIsAddToPlaybackQueueButtonEnabled;
    private boolean mIsPlayNextButtonEnabled;
    private boolean mIsShowPlaybackQueueButtonEnabled;
    private boolean mIsOpenDescriptionButtonEnabled;
    private boolean mIsOpenCommentsButtonEnabled;
    private boolean mIsPlayVideoButtonEnabled;
    private boolean mIsPlayVideoIncognitoButtonEnabled;
    private boolean mIsPlayFromStartButtonEnabled;
    private boolean mIsStreamReminderButtonEnabled;
    private boolean mIsMarkAsWatchedButtonEnabled;
    private VideoMenuCallback mCallback;
    private List<PlaylistInfo> mPlaylistInfos;
    private final Map<Long, MenuAction> mMenuMapping = new HashMap<>();

    public interface VideoMenuCallback {
        int ACTION_UNDEFINED = 0;
        int ACTION_UNSUBSCRIBE = 1;
        int ACTION_REMOVE = 2;
        int ACTION_REMOVE_FROM_PLAYLIST = 3;
        int ACTION_REMOVE_FROM_QUEUE = 4;
        int ACTION_ADD_TO_QUEUE = 5;
        int ACTION_PLAY_NEXT = 6;
        int ACTION_REMOVE_AUTHOR = 7;
        void onItemAction(Video videoItem, int action);
    }

    public static class MenuAction {
        private final Runnable mAction;
        private final boolean mIsAuth;

        public MenuAction(Runnable action, boolean isAuth) {
            this.mAction = action;
            this.mIsAuth = isAuth;
        }

        public void run() {
            mAction.run();
        }

        public boolean isAuth() {
            return mIsAuth;
        }
    }

    private VideoMenuPresenter(Context context) {
        super(context);
        ServiceManager service = BiliServiceManager.instance();
        mMediaItemService = service.getMediaItemService();
        mServiceManager = MediaServiceManager.instance();
        mDialogPresenter = AppDialogPresenter.instance(context);

        initMenuMapping();
    }

    public static VideoMenuPresenter instance(Context context) {
        return new VideoMenuPresenter(context);
    }

    @Override
    protected Video getVideo() {
        return mVideo;
    }

    @Override
    protected AppDialogPresenter getDialogPresenter() {
        return mDialogPresenter;
    }

    @Override
    protected VideoMenuCallback getCallback() {
        return mCallback;
    }

    public void showMenu(Video video, VideoMenuCallback callback) {
        mCallback = callback;
        showMenu(video);
    }

    public void showMenu(Video video) {
        if (video == null) {
            return;
        }

        mVideo = video;
        sVideoHolder = new WeakReference<>(video);

        MediaServiceManager.instance().authCheck(this::bootstrapPrepareAndShowDialogSigned, this::prepareAndShowDialogUnsigned);
    }

    private void bootstrapPrepareAndShowDialogSigned() {
        mPlaylistInfos = null;
        RxHelper.disposeActions(mPlaylistsInfoAction);
        String season = seasonKey();
        if (season != null && mIsSubscribeButtonEnabled) {
            String mid = BiliSignInService.instance().mid();
            mSubscribeAction = RxHelper.execute(RxHelper.fromCallable(() -> BiliSeries.isFollowing(season)),
                    following -> {
                        if (!mid.equals(BiliSignInService.instance().mid())) return;
                        mVideo.isSubscribed = following;
                        prepareAndShowDialogSigned();
                    }, error -> {
                        mIsSubscribeButtonEnabled = false;
                        MessageHelpers.showLongMessage(getContext(), error.getMessage());
                        prepareAndShowDialogSigned();
                    });
            return;
        }
        if (isAddToRecentPlaylistButtonEnabled()) {
            mPlaylistsInfoAction = mMediaItemService.getPlaylistsInfoObserve(mVideo.videoId)
                    .subscribe(
                            videoPlaylistInfos -> {
                                mPlaylistInfos = videoPlaylistInfos;
                                prepareAndShowDialogSigned();
                            },
                            error -> {
                                Log.e(TAG, "Add to recent playlist error: %s", error.getMessage());
                                prepareAndShowDialogSigned();
                            }
                    );
        } else {
            prepareAndShowDialogSigned();
        }
    }

    private void prepareAndShowDialogSigned() {
        if (getContext() == null) {
            return;
        }

        appendReturnToBackgroundVideoButton();
        appendBiliActions(true);

        for (Long menuItem : MainUIData.instance(getContext()).getMenuItemsOrdered()) {
            MenuAction menuAction = mMenuMapping.get(menuItem);
            if (menuAction != null) {
                menuAction.run();
            }
        }

        if (!mDialogPresenter.isEmpty()) {
            String title = mVideo != null ? mVideo.getTitle() : null;
            // No need to add author because: 1) This could be a channel card. 2) This info isn't so important.
            mDialogPresenter.showDialog(title);
        }
    }

    private void prepareAndShowDialogUnsigned() {
        if (getContext() == null) {
            return;
        }

        appendReturnToBackgroundVideoButton();
        appendBiliActions(false);

        for (Long menuItem : MainUIData.instance(getContext()).getMenuItemsOrdered()) {
            MenuAction menuAction = mMenuMapping.get(menuItem);
            if (menuAction != null && !menuAction.isAuth()) {
                menuAction.run();
            }
        }

        if (!mDialogPresenter.isEmpty()) {
            String title = mVideo != null ? mVideo.getTitle() : null;
            mDialogPresenter.showDialog(title);
        }
    }

    private void appendBiliActions(boolean signed) {
        Video video = mVideo;
        String id = video.videoId;
        if (id == null) return;
        boolean archive = AppDialogUtil.isArchive(video);
        if (signed && archive) {
            mDialogPresenter.appendSingleButton(UiOptionItem.from("投幣", option ->
                    BiliInteractionDialog.open(mDialogPresenter.getContext(), video.getTitle(), prompt -> prompt.coin(id))));
            mDialogPresenter.appendSingleButton(UiOptionItem.from("一鍵三連", option ->
                    BiliInteractionDialog.open(mDialogPresenter.getContext(), video.getTitle(), prompt -> prompt.triple(id))));
            String token = video.mediaItem == null ? null : video.mediaItem.getFeedbackToken();
            if (token != null) {
                mDialogPresenter.appendSingleButton(UiOptionItem.from("不感興趣", option ->
                        BiliInteractionDialog.open(mDialogPresenter.getContext(), video.getTitle(),
                                prompt -> prompt.notInterested(id, token, () -> {
                                    closeDialog();
                                    if (mCallback != null) mCallback.onItemAction(video, VideoMenuCallback.ACTION_REMOVE);
                                }))));
            }
        }
        if (id.matches("live:[1-9][0-9]*") || (archive && AppDialogUtil.isBiliNumber(video.channelId))) {
            mDialogPresenter.appendSingleButton(UiOptionItem.from("手機互動", option -> {
                closeDialog();
                BiliCompanion.showVideo(getContext(), mVideo);
            }));
        }
    }

    private String seasonKey() {
        if (mVideo.channelId != null && mVideo.channelId.matches("pgc:[1-9][0-9]*")) return mVideo.channelId;
        return mVideo.playlistId != null && mVideo.playlistId.matches("pgc:[1-9][0-9]*") ? mVideo.playlistId : null;
    }

    private boolean isEpisode() {
        return mVideo.videoId != null && mVideo.videoId.startsWith("ep:");
    }

    private void appendAddToWatchLaterButton() {
        if (!mIsAddToWatchLaterButtonEnabled) {
            return;
        }

        if (!AppDialogUtil.isArchive(mVideo)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.add_video_to_watch_later),
                        optionItem -> {
                            AppDialogUtil.changePlaylist(getContext(), mVideo, mCallback, "watchlater", true,
                                    () -> MessageHelpers.showMessage(getContext(), R.string.saved_to_playlists));
                            mDialogPresenter.closeDialog();
                        }
                ));
    }

    private void appendAddToPlaylistButton() {
        if (!mIsAddToPlaylistButtonEnabled) {
            return;
        }

        if (!AppDialogUtil.isArchive(mVideo)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.dialog_add_to_playlist),
                        optionItem -> AppDialogUtil.showAddToPlaylistDialog(getContext(), mVideo, mCallback, null)
                ));
    }

    private void appendAddToRecentPlaylistButton() {
        if (!isAddToRecentPlaylistButtonEnabled()) {
            return;
        }

        String playlistId = GeneralData.instance(getContext()).getLastPlaylistId();
        if (mPlaylistInfos == null || !AppDialogUtil.isBiliPlaylist(playlistId)) {
            return;
        }
        for (PlaylistInfo info : mPlaylistInfos) {
            if (playlistId.equals(info.getPlaylistId())) {
                boolean add = !info.isSelected();
                String title = info.getTitle();
                mDialogPresenter.appendSingleButton(UiOptionItem.from(getContext().getString(
                        add ? R.string.dialog_add_to : R.string.dialog_remove_from, title), optionItem -> {
                    AppDialogUtil.changePlaylist(getContext(), mVideo, mCallback, playlistId, add, () ->
                            MessageHelpers.showMessage(getContext(), getContext().getString(add ? R.string.added_to : R.string.removed_from, title)));
                    mDialogPresenter.closeDialog();
                }));
                break;
            }
        }
    }

    private boolean isAddToRecentPlaylistButtonEnabled() {
        return mIsAddToPlaylistButtonEnabled && mIsAddToRecentPlaylistButtonEnabled && AppDialogUtil.isArchive(mVideo)
                && AppDialogUtil.isBiliPlaylist(GeneralData.instance(getContext()).getLastPlaylistId());
    }

    private void appendOpenChannelButton() {
        if (!mIsOpenChannelButtonEnabled) {
            return;
        }

        if (!ChannelPresenter.canOpenChannel(mVideo)) {
            return;
        }

        // Prepare to special type of channels that work as playlist
        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(
                        mVideo.isPlaylistAsChannel() ? R.string.open_playlist : R.string.open_channel), optionItem -> {
                    MediaServiceManager.chooseChannelPresenter(getContext(), mVideo);
                    mDialogPresenter.closeDialog();
                }));
    }

    private void appendOpenPlaylistButton() {
        if (!mIsOpenPlaylistButtonEnabled) {
            return;
        }

        // Check view to allow open playlist in grid
        if (mVideo == null || !AppDialogUtil.isBiliPlaylist(mVideo.playlistId) || (getViewManager().getTopView() == ChannelUploadsView.class && mVideo.belongsToSamePlaylistGroup())) {
            return;
        }

        // Prepare to special type of channels that work as playlist
        if (mVideo.isPlaylistAsChannel() && ChannelPresenter.canOpenChannel(mVideo)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.open_playlist), optionItem -> ChannelUploadsPresenter.instance(getContext()).openChannel(mVideo)));
    }

    private void appendOpenChannelUploadsButton() {
        if (!mIsOpenChannelUploadsButtonEnabled || mVideo == null) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.open_channel_uploads), optionItem -> ChannelUploadsPresenter.instance(getContext()).openChannel(mVideo)));
    }

    private void appendBlockChannelButton() {
        if (mVideo == null || mVideo.isChapter || !mIsBlockChannelEnabled) {
            return;
        }

        String channelId = mVideo.channelId;
        String channelName = mVideo.getAuthor();

        if (channelName == null) {
            return;
        }

        BlockedChannelData blockedChannelData = BlockedChannelData.instance(getContext());
        boolean isBlocked = blockedChannelData.containsChannel(channelId, channelName);

        String buttonText = isBlocked
                ? getContext().getString(R.string.dialog_unblock_channel)
                : getContext().getString(R.string.dialog_block_channel);

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(buttonText, optionItem -> {
                    if (isBlocked) {
                        blockedChannelData.removeChannel(channelId, channelName);
                        MessageHelpers.showMessage(getContext(), R.string.channel_unblocked);
                    } else {
                        blockedChannelData.addChannel(channelId, channelName);
                        MessageHelpers.showMessage(getContext(), R.string.channel_blocked);
                    }

                    if (mCallback != null) {
                        mCallback.onItemAction(mVideo, VideoMenuCallback.ACTION_REMOVE);
                    }
                    mDialogPresenter.closeDialog();
                    showHideBlockedChannelsSection(blockedChannelData);
                }));
    }

    private void showHideBlockedChannelsSection(BlockedChannelData blockedChannelData) {
        if (blockedChannelData.getChannelCount() == 1) { // show on add first channel
            BrowsePresenter.instance(getContext()).enableSection(MediaGroup.TYPE_BLOCKED_CHANNELS, true);
        } else if (blockedChannelData.isEmpty()) { // hide on remove all
            BrowsePresenter.instance(getContext()).enableSection(MediaGroup.TYPE_BLOCKED_CHANNELS, false);
        }
    }

    private void appendRemoveFromHistoryButton() {
        if (!mIsRemoveFromHistoryButtonEnabled || mVideo == null || !mVideo.hasVideo() ||
                !mVideo.belongsToHistory() || getGeneralData().isChildModeEnabled() || !AppPrefs.instance(getContext()).isGuestProfile()) {
            return;
        }

        String title = mVideo.getTitle() != null ? mVideo.getTitle() : mVideo.videoId;
        mDialogPresenter.appendSingleButton(UiOptionItem.from(getContext().getString(R.string.remove_from_history),
                option -> AppDialogUtil.showConfirmationDialog(getContext(),
                        getContext().getString(R.string.bili_remove_history_confirm, title), this::removeFromHistory)));
    }

    private void removeFromHistory() {
        mDialogPresenter.closeDialog();
        if (getGeneralData().isChildModeEnabled() || !VideoStateService.instance(getContext()).removeGuestEntry(mVideo.videoId)) return;
        if (mCallback != null) {
            mCallback.onItemAction(mVideo, VideoMenuCallback.ACTION_REMOVE);
        } else {
            MessageHelpers.showMessage(getContext(), R.string.removed_from_history);
        }
    }

    private void appendMarkAsWatchedButton() {
        if (!AppDialogUtil.isArchive(mVideo) || mVideo.isLive || !mIsMarkAsWatchedButtonEnabled) {
            return;
        }

        Video video = mVideo;
        String owner = BiliSignInService.instance().mid();
        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.mark_as_watched), optionItem -> {
                    if (!owner.equals(BiliSignInService.instance().mid())) {
                        MessageHelpers.showMessage(getContext(), "帳號已變更，請重新開啟選單");
                        return;
                    }
                    if (AppPrefs.instance(getContext()).isGuestHistoryPaused()) {
                        MessageHelpers.showMessage(getContext(), R.string.bili_guest_history_required);
                        return;
                    }
                    if (!owner.isEmpty() && getGeneralData().isHistoryReportingEnabled()) {
                        RxHelper.execute(BiliMediaItemService.instance().markWatchedObserve(video.videoId),
                                error -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()));
                    }
                    VideoStateService.instance(getContext()).markWatched(video);
                    Playlist.instance().sync(video);
                    mDialogPresenter.closeDialog();
                }));
    }

    private void appendShareLinkButton() {
        if (!mIsShareLinkButtonEnabled) {
            return;
        }

        AppDialogUtil.appendShareLinkDialogItem(getContext(), mDialogPresenter, mVideo);
    }

    private void appendShareQRLinkButton() {
        if (!mIsShareQRLinkButtonEnabled) {
            return;
        }

        AppDialogUtil.appendShareQRLinkDialogItem(getContext(), mDialogPresenter, mVideo);
    }

    private void appendOpenDescriptionButton() {
        if (!mIsOpenDescriptionButtonEnabled || mVideo == null) {
            return;
        }

        if (mVideo.videoId == null) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.action_video_info),
                        optionItem -> {
                            MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);
                            mServiceManager.loadMetadata(mVideo, metadata -> {
                                String description = metadata.getDescription();
                                if (description != null) {
                                    showLongTextDialog(description);
                                } else {
                                    mServiceManager.loadFormatInfo(mVideo, formatInfo -> {
                                        String newDescription = formatInfo.getDescription();
                                        if (newDescription != null) {
                                            showLongTextDialog(newDescription);
                                        } else {
                                            MessageHelpers.showMessage(getContext(), R.string.description_not_found);
                                        }
                                    });
                                }
                            });
                        }
                ));
    }

    private void appendOpenCommentsButton() {
        if (!mIsOpenCommentsButtonEnabled || mVideo == null) {
            return;
        }

        if (!AppDialogUtil.isArchive(mVideo) || mVideo.isUpcoming) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.open_comments),
                        optionItem -> {
                            String key = mVideo.mediaItem instanceof BiliItem ? ((BiliItem) mVideo.mediaItem).commentsKey() : null;
                            if (key != null) {
                                new CommentsController(getContext(), key, mVideo.getTitle())
                                        .onButtonClicked(R.id.action_chat, PlayerUI.BUTTON_ON);
                                return;
                            }
                            MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);
                            mServiceManager.loadMetadata(mVideo, metadata -> {
                                CommentsController controller = new CommentsController(getContext(), metadata);
                                controller.onButtonClicked(R.id.action_chat, PlayerUI.BUTTON_ON);
                            }, error -> MessageHelpers.showMessage(getContext(), R.string.msg_cant_load_content), null);
                        }
                ));
    }

    private void appendPlayVideoButton() {
        if (!mIsPlayVideoButtonEnabled || mVideo == null || mVideo.videoId == null) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.play_video),
                        optionItem -> {
                            PlaybackPresenter.instance(getContext()).openVideo(mVideo);
                            mDialogPresenter.closeDialog();
                        }
                ));
    }

    private void appendPlayVideoIncognitoButton() {
        if (!mIsPlayVideoIncognitoButtonEnabled || mVideo == null || mVideo.videoId == null) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.play_video_incognito),
                        optionItem -> {
                            PlaybackPresenter.instance(getContext()).openVideo(mVideo.forIncognitoPlayback());
                            mDialogPresenter.closeDialog();
                        }
                ));
    }

    private void appendPlayFromStartButton() {
        Video video = mVideo;
        if (!mIsPlayFromStartButtonEnabled || video == null || video.isLive || video.isUpcoming || !BiliItem.isOnDemand(video.videoId)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.play_from_start),
                        optionItem -> {
                            Video request = video.copyForPlayback();
                            request.pendingPosMs = 0;
                            PlaybackPresenter.instance(getContext()).openVideo(request);
                            mDialogPresenter.closeDialog();
                        }
                ));
    }

    private void showLongTextDialog(String description) {
        mDialogPresenter.appendLongTextCategory(mVideo.getTitle(), UiOptionItem.from(description));
        mDialogPresenter.showDialog(mVideo.getTitle());
    }

    private void appendSubscribeButton() {
        String season = seasonKey();
        if (mIsSubscribeButtonEnabled && season != null) {
            boolean follow = !mVideo.isSubscribed;
            String mid = BiliSignInService.instance().mid();
            mDialogPresenter.appendSingleButton(UiOptionItem.from(follow ? "追番" : "取消追番", option -> {
                if (!mid.equals(BiliSignInService.instance().mid())) {
                    MessageHelpers.showMessage(getContext(), "帳號已變更，請重新開啟選單");
                    return;
                }
                BiliInteractionDialog.open(mDialogPresenter.getContext(), mVideo.getTitle(),
                        prompt -> prompt.followSeason(season, follow, () -> {
                            mVideo.isSubscribed = follow;
                            closeDialog();
                        }));
            }));
            return;
        }
        if (isEpisode() || season != null) return;
        if (!mIsSubscribeButtonEnabled || mVideo == null ||
                !(mVideo.isChannel() && AppDialogUtil.isBiliNumber(mVideo.channelId) || AppDialogUtil.isShareableVideo(mVideo))) {
            return;
        }

        if (!mVideo.isSynced && (mVideo.belongsToSubscriptions() || mVideo.belongsToChannelUploads())) {
            mVideo.isSubscribed = true;
        }
        boolean known = mVideo.isSynced || mVideo.isSubscribed || mVideo.isChannel();
        int title = !known ? R.string.subscribe_unsubscribe_from_channel : mVideo.isSubscribed ?
                R.string.unsubscribe_from_channel : R.string.subscribe_to_channel;
        mDialogPresenter.appendSingleButton(UiOptionItem.from(getContext().getString(title), optionItem -> {
            if (known && AppDialogUtil.isBiliNumber(mVideo.channelId)) {
                toggleSubscribe(mVideo);
            } else {
                MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);
                mServiceManager.loadMetadata(mVideo, metadata -> {
                    mVideo.sync(metadata);
                    toggleSubscribe(mVideo);
                }, error -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()), null);
            }
        }));
    }

    private void appendReturnToBackgroundVideoButton() {
        if (!mIsReturnToBackgroundVideoEnabled || !PlaybackPresenter.instance(getContext()).isRunningInBackground()) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.return_to_background_video),
                        // Assume that the Playback view already blocked and remembered.
                        optionItem -> getViewManager().startView(PlaybackView.class)
                )
        );
    }

    private void appendAddToPlaybackQueueButton() {
        if (!mIsAddToPlaybackQueueButtonEnabled) {
            return;
        }

        if (mVideo == null || !mVideo.hasVideo()) {
            return;
        }

        Playlist playlist = Playlist.instance();

        // Remain ability to reorder already added video (e.g. move to the top)
        List<Video> all = playlist.getAll();
        if (!all.isEmpty() && (mVideo.equals(all.get(all.size() - 1))
                || (Playlist.forPlayback().isCurrent(mVideo) && playlist.contains(mVideo)))) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.add_to_playback_queue),
                        optionItem -> {
                            mVideo.fromQueue = true;
                            playlist.add(mVideo);
                            if (mCallback != null) {
                                mCallback.onItemAction(mVideo, VideoMenuCallback.ACTION_ADD_TO_QUEUE);
                            }

                            closeDialog();
                            MessageHelpers.showMessage(getContext(), String.format("%s: %s",
                                    mVideo.getAuthor(),
                                    getContext().getString(R.string.added_to_playback_queue))
                            );
                        }));
    }

    private void appendRemoveFromPlaybackQueueButton() {
        if (!mIsAddToPlaybackQueueButtonEnabled) {
            return;
        }

        if (mVideo == null || !mVideo.hasVideo()) {
            return;
        }

        Playlist playlist = Playlist.instance();

        if (!playlist.contains(mVideo)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.remove_from_playback_queue),
                        optionItem -> {
                            mVideo.fromQueue = false;
                            playlist.remove(mVideo);
                            if (mCallback != null) {
                                mCallback.onItemAction(mVideo, VideoMenuCallback.ACTION_REMOVE_FROM_QUEUE);
                            }

                            closeDialog();
                            MessageHelpers.showMessage(getContext(), String.format("%s: %s",
                                    mVideo.getAuthor(),
                                    getContext().getString(R.string.removed_from_playback_queue))
                            );
                        }));
    }

    private void appendPlayNextButton() {
        if (!mIsPlayNextButtonEnabled) {
            return;
        }

        if (mVideo == null || !mVideo.hasVideo()) {
            return;
        }

        Playlist playlist = Playlist.instance();

        Playlist playback = Playlist.forPlayback();
        if (playback.isCurrent(mVideo) || Helpers.equals(playback.getNext(), mVideo)) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.play_next),
                        optionItem -> {
                            mVideo.fromQueue = true;
                            playlist.next(mVideo);
                            if (mCallback != null) {
                                mCallback.onItemAction(mVideo, VideoMenuCallback.ACTION_PLAY_NEXT);
                            }

                            closeDialog();
                            MessageHelpers.showMessage(getContext(), String.format("%s: %s",
                                    mVideo.getAuthor(),
                                    getContext().getString(R.string.play_next))
                            );
                        }));
    }

    private void appendShowPlaybackQueueButton() {
        if (!mIsShowPlaybackQueueButtonEnabled) {
            return;
        }

        if (mVideo == null || !mVideo.hasVideo()) {
            return;
        }

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.action_playback_queue),
                        optionItem -> AppDialogUtil.showPlaybackQueueDialog(getContext(), video -> PlaybackPresenter.instance(getContext()).openVideo(video))
                )
        );
    }

    private void appendStreamReminderButton() {
        if (!mIsStreamReminderButtonEnabled) {
            return;
        }

        if (mVideo == null || !mVideo.isUpcoming) {
            return;
        }

        StreamReminderService reminderService = StreamReminderService.instance(getContext());
        boolean reminderSet = reminderService.isReminderSet(mVideo);

        mDialogPresenter.appendSingleButton(
                UiOptionItem.from(getContext().getString(reminderSet ? R.string.unset_stream_reminder : R.string.set_stream_reminder),
                        optionItem -> {
                            reminderService.toggleReminder(mVideo);
                            closeDialog();
                            MessageHelpers.showMessage(getContext(), reminderSet ? R.string.msg_done : R.string.playback_starts_shortly);
                        }
                ));
    }

    private void toggleSubscribe(Video video) {
        if (!AppDialogUtil.isBiliNumber(video.channelId)) {
            return;
        }

        RxHelper.disposeActions(mSubscribeAction);
        boolean follow = !video.isSubscribed;
        Observable<Void> action = follow ? mMediaItemService.subscribeObserve(video.channelId) : mMediaItemService.unsubscribeObserve(video.channelId);
        mSubscribeAction = RxHelper.execute(action, error -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()), () -> {
            video.isSubscribed = follow;
            mDialogPresenter.closeDialog();
            if (!follow && mCallback != null) {
                mCallback.onItemAction(video, VideoMenuCallback.ACTION_UNSUBSCRIBE);
            }
            MessageHelpers.showMessage(getContext(), follow ? R.string.subscribed_to_channel : R.string.unsubscribed_from_channel);
        });
    }

    @Override
    protected void updateEnabledMenuItems() {
        super.updateEnabledMenuItems();

        MainUIData mainUIData = MainUIData.instance(getContext());

        mIsOpenChannelUploadsButtonEnabled = true;
        mIsOpenPlaylistButtonEnabled = true;
        mIsReturnToBackgroundVideoEnabled = true;
        mIsOpenChannelButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_OPEN_CHANNEL);
        mIsAddToRecentPlaylistButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_RECENT_PLAYLIST);
        mIsAddToPlaybackQueueButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_ADD_TO_QUEUE);
        mIsPlayNextButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_PLAY_NEXT);
        mIsAddToWatchLaterButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_ADD_TO_WATCH_LATER);
        mIsAddToPlaylistButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_ADD_TO_PLAYLIST);
        mIsShareLinkButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SHARE_LINK);
        mIsShareQRLinkButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SHARE_QR_LINK);
        mIsBlockChannelEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_BLOCK_CHANNEL);
        mIsRemoveFromHistoryButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_REMOVE_FROM_HISTORY);
        mIsOpenDescriptionButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_OPEN_DESCRIPTION);
        mIsPlayVideoButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_PLAY_VIDEO);
        mIsPlayVideoIncognitoButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_PLAY_VIDEO_INCOGNITO);
        mIsPlayFromStartButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_PLAY_FROM_START);
        mIsSubscribeButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SUBSCRIBE);
        mIsStreamReminderButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_STREAM_REMINDER);
        mIsShowPlaybackQueueButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SHOW_QUEUE);
        mIsMarkAsWatchedButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_MARK_AS_WATCHED);
        mIsOpenCommentsButtonEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_OPEN_COMMENTS);
    }

    private void initMenuMapping() {
        mMenuMapping.clear();

        mMenuMapping.put(MainUIData.MENU_ITEM_PLAY_VIDEO, new MenuAction(this::appendPlayVideoButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_PLAY_VIDEO_INCOGNITO, new MenuAction(this::appendPlayVideoIncognitoButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_PLAY_FROM_START, new MenuAction(this::appendPlayFromStartButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_REMOVE_FROM_HISTORY, new MenuAction(this::appendRemoveFromHistoryButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_STREAM_REMINDER, new MenuAction(this::appendStreamReminderButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_RECENT_PLAYLIST, new MenuAction(this::appendAddToRecentPlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_ADD_TO_WATCH_LATER, new MenuAction(this::appendAddToWatchLaterButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_ADD_TO_PLAYLIST, new MenuAction(this::appendAddToPlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_CREATE_PLAYLIST, new MenuAction(this::appendCreatePlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_RENAME_PLAYLIST, new MenuAction(this::appendRenamePlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_ADD_TO_NEW_PLAYLIST, new MenuAction(this::appendAddToNewPlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_BLOCK_CHANNEL, new MenuAction(this::appendBlockChannelButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_MARK_AS_WATCHED, new MenuAction(this::appendMarkAsWatchedButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_ADD_TO_QUEUE, new MenuAction(() -> { appendAddToPlaybackQueueButton(); appendRemoveFromPlaybackQueueButton(); }, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_PLAY_NEXT, new MenuAction(this::appendPlayNextButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SHOW_QUEUE, new MenuAction(this::appendShowPlaybackQueueButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_OPEN_CHANNEL, new MenuAction(this::appendOpenChannelButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_OPEN_PLAYLIST, new MenuAction(this::appendOpenPlaylistButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SUBSCRIBE, new MenuAction(this::appendSubscribeButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_PIN_TO_SIDEBAR, new MenuAction(this::appendTogglePinVideoToSidebarButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SAVE_REMOVE_PLAYLIST, new MenuAction(this::appendRemovePlaylistButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_OPEN_DESCRIPTION, new MenuAction(this::appendOpenDescriptionButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SHARE_LINK, new MenuAction(this::appendShareLinkButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SHARE_QR_LINK, new MenuAction(this::appendShareQRLinkButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_SELECT_ACCOUNT, new MenuAction(this::appendAccountSelectionButton, false));
        mMenuMapping.put(MainUIData.MENU_ITEM_TOGGLE_HISTORY, new MenuAction(this::appendToggleHistoryButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_CLEAR_HISTORY, new MenuAction(this::appendClearHistoryButton, true));
        mMenuMapping.put(MainUIData.MENU_ITEM_OPEN_COMMENTS, new MenuAction(this::appendOpenCommentsButton, false));
    }
}
