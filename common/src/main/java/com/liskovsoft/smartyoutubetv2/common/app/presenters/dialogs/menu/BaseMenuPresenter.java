package com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu;

import android.content.Context;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.BrowseSection;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter.VideoMenuCallback;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;
import com.liskovsoft.bilibili.BiliMediaItemService;
import io.reactivex.Observable;

public abstract class BaseMenuPresenter extends BasePresenter<Void> {
    private final MediaServiceManager mServiceManager;
    private boolean mIsPinToSidebarEnabled;
    private boolean mIsRemovePlaylistEnabled;
    private boolean mIsCreatePlaylistEnabled;
    private boolean mIsAccountSelectionEnabled;
    private boolean mIsAddToNewPlaylistEnabled;
    private boolean mIsToggleHistoryEnabled;
    private boolean mIsClearHistoryEnabled;
    private boolean mIsRenamePlaylistEnabled;

    protected BaseMenuPresenter(Context context) {
        super(context);
        mServiceManager = MediaServiceManager.instance();
        updateEnabledMenuItems();
    }

    protected abstract Video getVideo();
    protected BrowseSection getSection() { return null; }
    protected abstract AppDialogPresenter getDialogPresenter();
    protected abstract VideoMenuCallback getCallback();

    public void closeDialog() {
        if (getDialogPresenter() != null) {
            getDialogPresenter().closeDialog();
        }
        MessageHelpers.cancelToasts();
    }

    protected void appendTogglePinVideoToSidebarButton() {
        if (!mIsPinToSidebarEnabled) {
            return;
        }

        Video original = getVideo();

        if (original == null || (!original.hasPlaylist() && !original.hasVideo() && !original.hasReloadPageKey() && !original.hasChannel())) {
            return;
        }

        boolean isPlaylist = original.hasPlaylist() || original.isPlaylistAsChannel() || (original.hasNestedItems() && original.belongsToUserPlaylists());
        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(isPlaylist ? R.string.pin_playlist : R.string.pin_channel),
                        optionItem -> {
                            if (original.hasPlaylist()) {
                                togglePinToSidebar(createPinnedPlaylist(original));
                            } else if (original.hasVideo()) {
                                MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);

                                mServiceManager.loadMetadata(
                                        original,
                                        metadata -> {
                                            Video video = Video.from(original);
                                            video.sync(metadata);
                                            togglePinToSidebar(createPinnedChannel(video));
                                        }
                                );
                            } else {
                                togglePinToSidebar(createPinnedChannel(original));
                            }
                        }));
    }
    
    private void togglePinToSidebar(Video section) {
        BrowsePresenter presenter = BrowsePresenter.instance(getContext());

        // Toggle between pin/unpin while dialog is opened
        boolean isItemPinned = presenter.isItemPinned(section);

        if (isItemPinned && section.getGroup() == null) { // allow deletion only from the Sidebar
            presenter.unpinItem(section);
            MessageHelpers.showMessage(getContext(), getContext().getString(R.string.unpinned_from_sidebar));
        } else {
            presenter.pinItem(section);
            section.setGroup(null);
            MessageHelpers.showMessage(getContext(), getContext().getString(R.string.pinned_to_sidebar));
        }
    }

    private static Video createPinnedPlaylist(Video video) {
        if (video == null) {
            return null;
        }

        Video section = Video.from(video);
        section.videoId = section.channelId = section.reloadPageKey = null; // reset to proper comparison
        section.title = video.createPlaylistTitle();

        return section;
    }

    private static Video createPinnedChannel(Video video) {
        if (video == null) {
            return null;
        }

        Video section = Video.from(video);
        section.videoId = section.playlistId = section.playlistParams = null; // reset to proper comparison
        section.title = video.createChannelTitle();

        return section;
    }

    protected void appendUnpinVideoFromSidebarButton() {
        if (!mIsPinToSidebarEnabled) {
            return;
        }

        Video video = getVideo();

        if (video == null || (!video.hasPlaylist() && !video.hasReloadPageKey() && !video.hasChannel())) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.unpin_from_sidebar),
                        optionItem -> {
                            togglePinToSidebar(video);
                            closeDialog();
                        }));
    }

    protected void appendUnpinSectionFromSidebarButton() {
        if (!mIsPinToSidebarEnabled) {
            return;
        }

        BrowseSection section = getSection();

        if (section == null || section.getId() == MediaGroup.TYPE_SETTINGS || getVideo() != null) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.unpin_from_sidebar),
                        optionItem -> {
                            BrowsePresenter.instance(getContext()).enableSection(section.getId(), false);
                            closeDialog();
                        }));
    }

    protected void appendAccountSelectionButton() {
        if (!mIsAccountSelectionEnabled) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.dialog_account_list),
                        optionItem -> AccountSelectionPresenter.instance(getContext()).show(true)
                ));
    }

    private boolean isFavoriteFolder(Video video) {
        return video != null && !video.hasVideo() && video.belongsToUserPlaylists() && AppDialogUtil.isBiliNumber(video.playlistId);
    }

    protected void appendRemovePlaylistButton() {
        Video video = getVideo();
        if (!mIsRemovePlaylistEnabled || !isFavoriteFolder(video)) {
            return;
        }

        getDialogPresenter().appendSingleButton(UiOptionItem.from(getContext().getString(R.string.remove_playlist),
                optionItem -> AppDialogUtil.showConfirmationDialog(getContext(),
                        getContext().getString(R.string.remove_playlist_fmt, video.getTitle()), () -> {
                            removePlaylist(video);
                            closeDialog();
                        })));
    }

    private void removePlaylist(Video video) {
        MediaItemService manager = BiliMediaItemService.instance();
        Observable<Void> action = manager.removePlaylistObserve(video.playlistId);
        RxHelper.execute(action,
                (error) -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()),
                () -> {
                    if (getCallback() != null) {
                        getCallback().onItemAction(getVideo(), VideoMenuCallback.ACTION_REMOVE);
                    }
                    MessageHelpers.showMessage(getContext(), getContext().getString(R.string.removed_from_playlists));
                }
        );
    }

    protected void appendCreatePlaylistButton() {
        if (!mIsCreatePlaylistEnabled) {
            return;
        }

        Video original = getVideo() != null ? getVideo() : new Video();

        BrowsePresenter presenter = BrowsePresenter.instance(getContext());

        if (original.hasVideo() || !(presenter.isPlaylistsSection() && presenter.inForeground())) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.create_playlist),
                        optionItem -> showCreatePlaylistDialog(original)
                        ));
    }

    protected void appendAddToNewPlaylistButton() {
        if (!mIsAddToNewPlaylistEnabled) {
            return;
        }

        Video original = getVideo() != null ? getVideo() : new Video();

        if (!AppDialogUtil.isArchive(original)) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.add_video_to_new_playlist),
                        optionItem -> showCreatePlaylistDialog(original)
                ));
    }

    private void showCreatePlaylistDialog(Video video) {
        closeDialog();
        SimpleEditDialog.show(
                getContext(),
                getContext().getString(R.string.create_playlist),
                null,
                newValue -> {
                    MediaItemService manager = BiliMediaItemService.instance();
                    Observable<Void> action = manager.createPlaylistObserve(newValue, video.videoId);
                    RxHelper.execute(
                            action,
                            (error) -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()),
                            () -> {
                                if (!video.hasVideo()) { // Playlists section
                                    BrowsePresenter.instance(getContext()).refresh();
                                } else {
                                    MessageHelpers.showMessage(getContext(), getContext().getString(R.string.saved_to_playlists));
                                }
                            }
                    );
                    return true;
                });
    }

    protected void appendRenamePlaylistButton() {
        if (!mIsRenamePlaylistEnabled) {
            return;
        }

        Video original = getVideo();

        if (!isFavoriteFolder(original)) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(
                        getContext().getString(R.string.rename_playlist),
                        optionItem -> showRenamePlaylistDialog(original)
                ));
    }

    private void showRenamePlaylistDialog(Video video) {
        closeDialog();

        SimpleEditDialog.show(
                getContext(),
                getContext().getString(R.string.rename_playlist),
                video.getTitle(),
                newValue -> {
                    MediaItemService manager = BiliMediaItemService.instance();
                    Observable<Void> action = manager.renamePlaylistObserve(video.playlistId, newValue);
                    RxHelper.execute(
                            action,
                            error -> MessageHelpers.showMessage(getContext(), error.getLocalizedMessage()),
                            () -> {
                                video.title = newValue;
                                BrowsePresenter.instance(getContext()).syncItem(video);
                            }
                    );
                    return true;
                });
    }

    protected void appendToggleHistoryButton() {
        if (!mIsToggleHistoryEnabled) {
            return;
        }

        Video original = getVideo();

        if (original != null && original.isChapter) {
            return;
        }

        if (getSection() != null && getSection().getId() != MediaGroup.TYPE_HISTORY) {
            return;
        }

        GeneralData generalData = GeneralData.instance(getContext());
        boolean enabled = generalData.isHistoryReportingEnabled();
        String owner = BiliSignInService.instance().mid();

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(getContext().getString(enabled ? R.string.pause_history : R.string.resume_history),
                        optionItem -> {
                            if (!owner.equals(BiliSignInService.instance().mid())) {
                                MessageHelpers.showMessage(getContext(), "帳號已變更，請重新開啟選單");
                                return;
                            }
                            int state = enabled ? GeneralData.HISTORY_DISABLED : GeneralData.HISTORY_AUTO;
                            generalData.setHistoryState(state);
                            mServiceManager.applyHistoryState(state);
                            getDialogPresenter().closeDialog();
                        }));
    }

    protected void appendClearHistoryButton() {
        if (!mIsClearHistoryEnabled) {
            return;
        }

        BrowsePresenter presenter = BrowsePresenter.instance(getContext());

        if (!(presenter.isHistorySection() && presenter.inForeground())) {
            return;
        }

        getDialogPresenter().appendSingleButton(
                UiOptionItem.from(getContext().getString(R.string.clear_history),
                        optionItem -> AppDialogUtil.showConfirmationDialog(getContext(),
                                getContext().getString(R.string.clear_history), () -> {
                                    mServiceManager.clearHistory(getContext(), () -> {
                                        getDialogPresenter().closeDialog();
                                        presenter.refresh();
                                    });
                        })));
    }

    protected void updateEnabledMenuItems() {
        MainUIData mainUIData = MainUIData.instance(getContext());
        
        mIsPinToSidebarEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_PIN_TO_SIDEBAR);
        mIsRemovePlaylistEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SAVE_REMOVE_PLAYLIST);
        mIsCreatePlaylistEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_CREATE_PLAYLIST);
        mIsRenamePlaylistEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_RENAME_PLAYLIST);
        mIsAccountSelectionEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_SELECT_ACCOUNT);
        mIsAddToNewPlaylistEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_ADD_TO_NEW_PLAYLIST);
        mIsToggleHistoryEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_TOGGLE_HISTORY);
        mIsClearHistoryEnabled = mainUIData.isMenuItemEnabled(MainUIData.MENU_ITEM_CLEAR_HISTORY);
    }
}
