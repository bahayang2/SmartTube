package com.liskovsoft.smartyoutubetv2.common.app.models.playback.service;

import android.annotation.SuppressLint;
import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.bilibili.BiliHistoryKey;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs.ProfileChangeListener;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import java.util.List;

public class VideoStateService implements ProfileChangeListener {
    @SuppressLint("StaticFieldLeak")
    private static VideoStateService sInstance;
    private static final int LOW_RAM_STATE_MAX_SIZE = 50;
    private static final int HIGH_RAM_STATE_MAX_SIZE = 300;
    private static final long PERSIST_DELAY_MS = 10_000;
    // Don't store state inside Video object.
    // As one video might correspond to multiple Video objects.
    //private final Map<String, State> mStates = Helpers.createLRUMap(MAX_PERSISTENT_STATE_SIZE);
    private final List<State> mStates;
    private final AppPrefs mPrefs;
    private static final String DELIM = "&si;";
    private boolean mIsHistoryBroken;
    private boolean mPendingSave;
    private final Runnable mPersistStateInt = () -> {
        try {
            persistStateInt();
        } catch (OutOfMemoryError e) {
            // NOP
        }
    };
    private long mSessionStartTimeMs;

    private VideoStateService(Context context) {
        mPrefs = AppPrefs.instance(context);
        mPrefs.addListener(this);
        mStates = Helpers.createSafeLRUList(
                Utils.isEnoughRam() ? HIGH_RAM_STATE_MAX_SIZE : LOW_RAM_STATE_MAX_SIZE);
        restoreState();
    }

    public static VideoStateService instance(Context context) {
        if (sInstance == null && context != null) {
            sInstance = new VideoStateService(context.getApplicationContext());
        }

        return sInstance;
    }

    public List<State> getStates() {
        return mStates;
    }

    public @Nullable State getLastState() {
        if (isEmpty()) {
            return null;
        }

        return mStates.get(mStates.size() - 1);
    }

    public State getByVideoId(String videoId) {
        for (State state : mStates) {
            if (Helpers.equals(videoId, state.video.videoId)) {
                return state;
            }
        }

        return null;
    }

    public State getByVideo(Video video) {
        if (video == null || video.videoId == null) return null;

        // Older installations can have both keys. The most recent entry is last.
        BiliHistoryKey key = new BiliHistoryKey(video.videoId, video.firstPartAlias);
        State newest = null;
        for (State state : mStates) {
            if (key.matches(state.key)) newest = state;
        }
        return newest;
    }

    public void removeByVideoId(String videoId) {
        removeByVideoId(videoId, null);
    }

    public void removeByVideoId(String videoId, String firstPartAlias) {
        if (videoId == null) return;
        BiliHistoryKey key = new BiliHistoryKey(videoId, firstPartAlias);
        Helpers.removeIf(mStates, state -> key.matches(state.key));
        persistState();
    }

    public boolean removeGuestEntry(String videoId) {
        if (!mPrefs.isGuestProfile() || videoId == null || videoId.isEmpty()) return false;
        BiliHistoryKey key = BiliHistoryKey.forCard(videoId);
        if (Helpers.removeIf(mStates, state -> key.matchesRemoval(state.key)) == null) return false;
        persistRemoval();
        return true;
    }

    public boolean isEmpty() {
        return mStates.isEmpty();
    }

    public void save(State state) {
        for (int i = 0; i < mStates.size(); i++) {
            State old = mStates.get(i);
            BiliHistoryKey updated = old.key.updatedFor(state.key);
            if (updated != old.key) {
                Video part = old.video.copyForPlayback();
                part.videoId = updated.id;
                part.firstPartAlias = null;
                mStates.set(i, new State(part, old.positionMs, old.durationMs, old.speed));
            }
        }
        if (state.key.alias != null) {
            Helpers.removeIf(mStates, old -> state.key.alias.equals(old.video.videoId));
        }
        mStates.add(state);
        persistState();
    }

    public void markWatched(Video video) {
        BiliHistoryKey key = video.firstPartAlias == null ? BiliHistoryKey.forCard(video.videoId)
                : new BiliHistoryKey(video.videoId, video.firstPartAlias);
        State previous = null;
        for (State state : mStates) {
            if (key.matchesCard(state.key)) previous = state;
        }
        long duration = previous != null && previous.durationMs > 0 ? previous.durationMs : video.getDurationMs();
        video.restoreDuration(duration);
        video.markFullyViewed();
        State watched = new State(video, Math.max(0, duration), duration, previous != null ? previous.speed : 1.0f);
        watched.key = key.afterMark(previous == null ? null : previous.key);
        save(watched);
        flushPending();
    }

    public void clear() {
        mStates.clear();
        persistRemoval();
    }

    private void persistRemoval() {
        Utils.removeCallbacks(mPersistStateInt);
        persistStateInt(); // A restart or profile switch must not restore deleted progress.
    }

    public void setHistoryBroken(boolean isBroken) {
        mIsHistoryBroken = isBroken;
    }

    public boolean isHistoryBroken() {
        return mIsHistoryBroken;
    }

    public long getSessionStartTimeMs() {
        return mSessionStartTimeMs;
    }

    private void restoreState() {
        mStates.clear();
        String data = mPrefs.getStateUpdaterData();

        String[] split = Helpers.splitData(data);

        setStateData(Helpers.parseStr(split, 0));
        mIsHistoryBroken = Helpers.parseBoolean(split, 1);
        mSessionStartTimeMs = System.currentTimeMillis();
    }

    private void persistStateInt() {
        mPendingSave = false;
        if (mIsHistoryBroken) {
            mPrefs.setStateUpdaterData(Helpers.mergeData(getStateData(), mIsHistoryBroken));
        } else {
            // Eliminate additional string creation with the merge
            mPrefs.setStateUpdaterData(getStateData());
        }
    }

    public void persistNow() {
        mPendingSave = true;
        Utils.post(mPersistStateInt);
    }

    private void persistState() {
        // Improve memory and disc usage
        mPendingSave = true;
        Utils.postDelayed(mPersistStateInt, PERSIST_DELAY_MS);
    }

    public static class State {
        private static final String DELIM = "&sf;";
        public final Video video;
        public final long positionMs;
        public final long durationMs;
        public final float speed;
        private BiliHistoryKey key;
        public final long timestamp = System.currentTimeMillis();

        public State(Video video, long positionMs) {
            this(video, positionMs, video.getDurationMs());
        }

        public State(Video video, long positionMs, long durationMs) {
            this(video, positionMs, durationMs, 1.0f);
        }

        public State(Video video, long positionMs, long durationMs, float speed) {
            // Direct links have playback metadata but no original browse card.
            if (video.title == null || video.title.isEmpty()) {
                video.title = video.getTitleFull();
                if (video.secondTitle == null) video.secondTitle = video.getSecondTitleFull();
            }
            video.restoreDuration(durationMs);
            this.video = video;
            key = new BiliHistoryKey(video.videoId, video.firstPartAlias);
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.speed = speed;
        }

        public static State from(String spec) {
            if (spec == null) {
                return null;
            }

            String[] split = Helpers.split(spec, DELIM);

            String videoId = Helpers.parseStr(split, 0);
            long positionMs = Helpers.parseLong(split, 1);
            long durationMs = Helpers.parseLong(split, 2);
            float speed = Helpers.parseFloat(split, 3);

            Video video = Video.fromString(videoId);

            // backward compatibility
            if (video == null) {
                video = new Video();
                video.videoId = videoId;
            }

            if (durationMs == -1) {
                durationMs = video.getDurationMs();
            }

            if (durationMs > 0) {
                video.percentWatched = (positionMs * 100f) / durationMs;
            }

            State state = new State(video, positionMs, durationMs, speed);
            state.key = new BiliHistoryKey(video.videoId, Helpers.parseStr(split, 4));
            return state;
        }

        @NonNull
        @Override
        public String toString() {
            return key.alias == null ? Helpers.merge(DELIM, video, positionMs, durationMs, speed)
                    : Helpers.merge(DELIM, video, positionMs, durationMs, speed, key.alias);
        }

        @Override
        public boolean equals(@Nullable Object obj) {
            if (obj instanceof State) {
                return Helpers.equals(video, ((State) obj).video);
            }

            return false;
        }
    }

    @Override
    public void beforeProfileChanged() {
        flushPending();
    }

    public void flushPending() {
        if (mPendingSave) {
            Utils.removeCallbacks(mPersistStateInt);
            mPersistStateInt.run();
        }
    }

    @Override
    public void onProfileChanged() {
        restoreState();
    }

    private void setStateDataSafe(String data) {
        try {
            setStateData(data);
        } catch (ArrayIndexOutOfBoundsException e) { // weird issue (NVidia Shield)
            e.printStackTrace();
        }
    }

    private void setStateData(String data) {
        if (data != null) {
            String[] split = Helpers.split(data, DELIM);

            for (String spec : split) {
                State state = State.from(spec);

                if (state != null) {
                    mStates.add(state);
                }
            }
        }
    }

    private String getStateData() {
        StringBuilder sb = new StringBuilder();

        for (State state : mStates) {
            if (sb.length() != 0) {
                sb.append(DELIM);
            }

            sb.append(state);
        }

        return sb.toString();
    }
}
