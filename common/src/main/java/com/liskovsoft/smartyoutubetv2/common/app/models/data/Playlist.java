package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages a playlist of videos.
 */
public class Playlist {
    private static final int LOW_RAM_PLAYLIST_MAX_SIZE = 50;
    private static final int HIGH_RAM_PLAYLIST_MAX_SIZE = 300;
    private final int mPlaylistMaxSize;
    private final List<Video> mPlaylist;
    private final List<Video> mSyncedItems;
    private int mCurrentIndex;
    // While the playing video is absent, its old index is the insertion point for the next one.
    private String mRemovedCurrentId;
    private Playlist mPrivatePlayback;
    private static Playlist sInstance;

    private Playlist() {
        mPlaylist = new ArrayList<>();
        mSyncedItems = new ArrayList<>();
        mCurrentIndex = -1;
        mPlaylistMaxSize = Utils.isEnoughRam() ? HIGH_RAM_PLAYLIST_MAX_SIZE : LOW_RAM_PLAYLIST_MAX_SIZE;
    }

    public static Playlist instance() {
        if (sInstance == null) {
            sInstance = new Playlist();
        }

        return sInstance;
    }

    public static Playlist forPlayback() {
        Playlist queue = instance();
        return queue.mPrivatePlayback != null ? queue.mPrivatePlayback : queue;
    }

    public void setIncognito(boolean incognito) {
        if (!incognito) {
            mPrivatePlayback = null;
        } else if (mPrivatePlayback == null) {
            // Navigation can change item flags and metadata. Only explicit queue edits go back to the shared list.
            mPrivatePlayback = new Playlist();
            for (Video video : mPlaylist) {
                mPrivatePlayback.mPlaylist.add(video.copyForPlayback());
            }
            mPrivatePlayback.mCurrentIndex = mCurrentIndex;
            mPrivatePlayback.mRemovedCurrentId = mRemovedCurrentId;
        }
    }

    /**
     * Clears the videos from the playlist.
     */
    public void clear() {
        mPlaylist.clear();
        clearPosition();
    }

    public void clearPosition() {
        mCurrentIndex = -1;
        mRemovedCurrentId = null;
    }

    /**
     * Used to sync list with remotely added items
     */
    public void addAll(List<Video> videos) {
        mPlaylist.removeAll(videos);
        mPlaylist.addAll(videos);
    }

    /**
     * Adds a video to the end of the playlist.
     *
     * @param video to be added to the playlist.
     */
    public void add(Video video) {
        if (Video.isEmpty(video)) {
            return;
        }

        if (mPrivatePlayback != null) {
            mPrivatePlayback.add(video.copyForPlayback());
        }

        if (isCurrent(video)) {
            if (mRemovedCurrentId == null) {
                mPlaylist.set(mCurrentIndex, video);
            } else if (video.fromQueue) {
                mPlaylist.add(mCurrentIndex, video);
                mRemovedCurrentId = null;
                trimPlaylist(mCurrentIndex);
            }
            return;
        }

        removeEntry(video);
        mPlaylist.add(video);
        trimPlaylist(mPlaylist.size() - 1);
        stripPrevItem();
    }

    public void next(Video video) {
        if (Video.isEmpty(video)) {
            return;
        }

        if (mPrivatePlayback != null) {
            mPrivatePlayback.next(video.copyForPlayback());
        }
        if (isCurrent(video)) {
            return;
        }

        removeEntry(video);
        int nextIdx = nextIndex();
        mPlaylist.add(nextIdx, video);
        trimPlaylist(nextIdx);
        stripPrevItem();
    }

    public void remove(Video video) {
        if (Video.isEmpty(video)) {
            return;
        }

        if (mPrivatePlayback != null) {
            mPrivatePlayback.remove(video);
        }
        removeEntry(video);
    }

    private void removeEntry(Video video) {
        int index = mPlaylist.indexOf(video);

        if (index >= 0) {
            mPlaylist.remove(index);
            if (index < mCurrentIndex) {
                mCurrentIndex--;
            } else if (index == mCurrentIndex && mRemovedCurrentId == null) {
                mRemovedCurrentId = video.videoId;
            }
        }
    }

    public boolean contains(Video video) {
        if (Video.isEmpty(video)) {
            return false;
        }

        return mPlaylist.contains(video);
    }

    public boolean containsAfterCurrent(Video video) {
        if (Video.isEmpty(video)) {
            return false;
        }

        List<Video> afterCurrent = getAllAfterCurrent();

        return afterCurrent != null && afterCurrent.contains(video);
    }

    /**
     * Moves to the next video in the playlist. If already at the end of the playlist, null will
     * be returned and the position will not change.
     *
     * @return The next video in the playlist.
     */
    public Video getNext() {
        int index = nextIndex();
        return mCurrentIndex >= 0 && index < mPlaylist.size() ? mPlaylist.get(index) : null;
    }

    private int nextIndex() {
        return mRemovedCurrentId == null ? mCurrentIndex + 1 : mCurrentIndex;
    }

    public boolean isCurrent(Video video) {
        return !Video.isEmpty(video) && (mRemovedCurrentId != null
                ? mRemovedCurrentId.equals(video.videoId) : video.equals(getCurrent()));
    }

    /**
     * Moves to the previous video in the playlist. If the playlist is already at the beginning,
     * null will be returned and the position will not change.
     *
     * @return The previous video in the playlist.
     */
    public Video getPrevious() {
        if ((mCurrentIndex - 1) >= 0) {
            return mPlaylist.get(mCurrentIndex - 1);
        }

        return null;
    }

    public void setCurrent(Video video) {
        if (Video.isEmpty(video)) {
            return;
        }

        int currentPosition = mPlaylist.indexOf(video);

        if (currentPosition >= 0) {
            mCurrentIndex = currentPosition;
        } else if (video.videoId.equals(mRemovedCurrentId)) {
            return;
        } else {
            add(video);
            mCurrentIndex = mPlaylist.size() - 1;
        }
        mRemovedCurrentId = null;
    }

    public Video getCurrent() {
        if (mRemovedCurrentId == null && mCurrentIndex < mPlaylist.size() && mCurrentIndex >= 0) {
            return mPlaylist.get(mCurrentIndex);
        }

        return null;
    }

    public List<Video> getAll() {
        return Collections.unmodifiableList(mPlaylist);
    }

    public List<Video> getAllReversed() {
        List<Video> reversed = new ArrayList<>(mPlaylist.size());
        for (int i = mPlaylist.size() - 1; i >= 0; i--) {
            reversed.add(mPlaylist.get(i));
        }

        return reversed;
    }

    public List<Video> getChangedItems() {
        return Collections.unmodifiableList(mSyncedItems);
    }

    public boolean hasNext() {
        return getNext() != null;
    }

    public List<Video> getAllAfterCurrent() {
        int fromIndex = nextIndex();
        // Suggestion rows can outlive an edit to the queue.
        return fromIndex < mPlaylist.size() || mCurrentIndex == -1
                ? new ArrayList<>(mPlaylist.subList(fromIndex, mPlaylist.size())) : null;
    }

    public void removeAllAfterCurrent() {
        if (mCurrentIndex == -1) {
            return;
        }

        int fromIndex = nextIndex();
        int size = mPlaylist.size();
        if (fromIndex < size) {
            mPlaylist.subList(fromIndex, size).clear();
        }
    }

    private void trimPlaylist(int inserted) {
        int excess = mPlaylist.size() - mPlaylistMaxSize;
        if (excess <= 0) return;
        int drop = Math.min(excess, inserted);
        if (mCurrentIndex >= 0) {
            if (mCurrentIndex < drop && mRemovedCurrentId == null) {
                mRemovedCurrentId = mPlaylist.get(mCurrentIndex).videoId;
            }
            mCurrentIndex = Math.max(0, mCurrentIndex - drop);
        }
        if (drop > 0) mPlaylist.subList(0, drop).clear();
        if (drop < excess) mPlaylist.subList(mPlaylistMaxSize, mPlaylist.size()).clear();
    }

    /**
     * Do some cleanup to prevent possible OOM exception
     */
    private void stripPrevItem() {
        if (mCurrentIndex == -1) {
            return;
        }

        int prevPosition = mCurrentIndex - 1;

        if (prevPosition < mPlaylist.size() && prevPosition >= 0) {
            Video prevItem = mPlaylist.get(prevPosition);
            if (prevItem != null) {
                //prevItem.mediaItem = null; // Don't remove: stores feedback tokens
                prevItem.nextMediaItem = null;
                prevItem.shuffleMediaItem = null;
            }
        }
    }

    public void onNewSession() {
        mSyncedItems.clear();
    }

    /**
     * Since all items are clones (saves memory) we need to sync sometimes.
     */
    public void sync(Video origin) {
        if (origin == null) {
            return;
        }

        // Sync to maintain order. Item may be cloned.
        for (Video video : mPlaylist) {
            if (video.equals(origin)) {
                video.sync(origin);
                break;
            }
        }

        // Replace if exists. Item may be cloned.
        mSyncedItems.remove(origin);
        mSyncedItems.add(origin);
    }
}
