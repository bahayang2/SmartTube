package com.liskovsoft.smartyoutubetv2.tv.ui.playback.previewtimebar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.bilibili.BiliServiceManager;
import com.liskovsoft.bilibili.BiliStoryboard;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.prefs.common.DataChangeBase;

import io.reactivex.disposables.Disposable;

public class StoryboardManager implements DataChangeBase.OnDataChange {
    private static final String TAG = StoryboardManager.class.getSimpleName();
    private final MediaItemService mService = BiliServiceManager.instance().getMediaItemService();
    private final RequestManager mImages;
    private final PlayerData mPlayerData;
    private String mVideoId;
    private Disposable mLoad;
    private BiliStoryboard mStoryboard;
    private long[] mSeekPositions;
    private Sheet mSheet;

    public interface Callback {
        void onBitmapLoaded(Bitmap bitmap);
    }

    public StoryboardManager(Context context) {
        mImages = Glide.with(context);
        mPlayerData = PlayerData.instance(context);
        mPlayerData.setOnChange(this);
    }

    public void init(Video video, long lengthMs) {
        mVideoId = null;
        if (video != null && !video.isLive && !video.isUpcoming) {
            mVideoId = video.videoId != null || video.mediaItem == null ? video.videoId : video.mediaItem.getVideoId();
        }
        reload();
    }

    @Override
    public void onDataChange() {
        if (mVideoId != null && mPlayerData.isSeekPreviewEnabled() != (mLoad != null)) {
            reload();
        }
    }

    private void reload() {
        RxHelper.disposeActions(mLoad);
        mLoad = null;
        clearSheet();
        mStoryboard = null;
        mSeekPositions = null;
        if (mVideoId == null || !mPlayerData.isSeekPreviewEnabled()) return;

        mLoad = mService.getStoryboardObserve(mVideoId).subscribe(storyboard -> {
            if (storyboard instanceof BiliStoryboard) {
                mStoryboard = (BiliStoryboard) storyboard;
                mSeekPositions = mStoryboard.getSeekPositions();
            }
        }, error -> Log.e(TAG, "Unable to load previews: %s", error.getMessage()));
    }

    public long[] getSeekPositions() {
        return mPlayerData.isSeekPreviewEnabled() ? mSeekPositions : null;
    }

    public void getBitmap(int index, Callback callback) {
        if (getSeekPositions() == null || index < 0 || index >= mSeekPositions.length) return;
        int sheet = mStoryboard.sheet(index);
        if (mSheet != null && mSheet.number == sheet) {
            mSheet.show(index, callback);
            return;
        }

        clearSheet();
        mSheet = new Sheet(sheet);
        mSheet.show(index, callback);
        // A full HD videoshot sheet can be 4800x2700. Decode once per sheet, not once per key press.
        mImages.asBitmap().load(mStoryboard.getGroupUrl(sheet))
                .override(1920, 1920).centerInside().disallowHardwareConfig().into(mSheet);
    }

    private void clearSheet() {
        if (mSheet != null) {
            mImages.clear(mSheet);
            mSheet = null;
        }
    }

    private final class Sheet extends CustomTarget<Bitmap> {
        final int number;
        private Bitmap bitmap;
        private int frame;
        private Callback callback;

        Sheet(int number) {
            this.number = number;
        }

        void show(int index, Callback result) {
            frame = index;
            callback = result;
            if (bitmap == null) return;
            int cols = mStoryboard.getColCount();
            int rows = mStoryboard.getRowCount();
            int x = mStoryboard.column(frame);
            int y = mStoryboard.row(frame);
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            if (w < cols || h < rows) {
                callback.onBitmapLoaded(null);
                return;
            }
            int left = x * w / cols;
            int top = y * h / rows;
            callback.onBitmapLoaded(Bitmap.createBitmap(bitmap, left, top,
                    (x + 1) * w / cols - left, (y + 1) * h / rows - top));
        }

        @Override
        public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
            if (mSheet != this) return;
            bitmap = resource;
            show(frame, callback);
        }

        @Override
        public void onLoadFailed(@Nullable Drawable errorDrawable) {
            if (mSheet == this) {
                callback.onBitmapLoaded(null);
                mSheet = null;
            }
        }

        @Override
        public void onLoadCleared(@Nullable Drawable placeholder) {
            bitmap = null;
            if (mSheet == this) callback.onBitmapLoaded(null);
        }
    }
}
