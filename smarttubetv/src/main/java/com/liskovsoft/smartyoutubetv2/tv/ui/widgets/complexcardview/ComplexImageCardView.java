package com.liskovsoft.smartyoutubetv2.tv.ui.widgets.complexcardview;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.ImageView.ScaleType;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.leanback.widget.ImageCardView;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.PublicationTime;
import com.liskovsoft.smartyoutubetv2.common.misc.TickleManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

public class ComplexImageCardView extends ImageCardView implements TickleManager.TickleListener {
    private ComplexImageView mComplexImageView;
    private TextView mPublication;
    private Video mContent;
    private boolean mMultiline;
    private int mContentLines;
    private Handler mHandler;
    private boolean mIsCardTextAutoScrollEnabled;
    private boolean mIsBadgeEnabled;
    private boolean mWatchedDimmed;

    public ComplexImageCardView(Context context) {
        super(context);

        init();
    }

    public ComplexImageCardView(Context context, AttributeSet attrs) {
        super(context, attrs);

        init();
    }

    public ComplexImageCardView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        init();
    }

    private void init() {
        mComplexImageView = findViewById(R.id.main_image_wrapper);
        mPublication = findViewById(R.id.card_publication);
        mHandler = new Handler(Looper.getMainLooper());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        TickleManager.instance().addListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        TickleManager.instance().removeListener(this);
        super.onDetachedFromWindow();
    }

    public void bindContent(Video video, boolean multiline) {
        mContent = video;
        mMultiline = multiline;
        int inset = video != null && video.hasVideo() ? getResources().getDimensionPixelSize(R.dimen.tv_gap) : 0;
        TextView author = findViewById(R.id.content_text);
        if (author != null) author.setPaddingRelative(inset, author.getPaddingTop(), author.getPaddingEnd(), author.getPaddingBottom());
        mPublication.setPaddingRelative(inset, 0, 0, 0);
        enableContent(video != null);
        updateContent();
    }

    @Override public void onTickle() {
        if (mContent != null) updateContent();
    }

    private void updateContent() {
        Video video = mContent;
        CharSequence subtitle = video == null ? null : video.getSecondTitle();
        String publication = null;
        if (video != null && video.hasVideo()) {
            // The old subtitle can contain a bare date even when there is no author.
            String author = video.author == null ? "" : video.author.trim();
            if (!author.isEmpty() || video.publishedDate > 0) subtitle = author;
            if (!video.isLive && !video.isUpcoming) publication = PublicationTime.format(video.publishedDate);
            if (publication != null && (!mMultiline || author.isEmpty())) {
                subtitle = author.isEmpty() ? publication : author + " · " + publication;
                publication = null;
            }
        }
        // Split the existing two-line budget so a long author cannot push the date off the card.
        setContentLinesNum(mMultiline && publication == null ? 2 : 1);
        if (subtitle == null) subtitle = "";
        if (!TextUtils.equals(getContentText(), subtitle)) setContentText(subtitle);
        String label = publication == null ? "" : publication;
        if (!TextUtils.equals(mPublication.getText(), label)) mPublication.setText(label);
        mPublication.setVisibility(publication == null ? GONE : VISIBLE);
    }

    private void enableTitleAnimation(boolean enable) {
        TextView title = findViewById(R.id.title_text);
        // Horizontal marquee flattens wrapped text to a single line.
        enableTextAnimation(title, enable && title != null && title.getMaxLines() == 1);
    }

    private void enableContentAnimation(boolean enable) {
        enableTextAnimation(findViewById(R.id.content_text), enable);
        if (!enable || mPublication.getVisibility() == VISIBLE) enableTextAnimation(mPublication, enable);
    }

    private void enableTextAnimation(TextView view, boolean enable) {
        if (view == null) {
            return;
        }

        if (enable) {
            Runnable enableMarquee = () -> ViewUtil.enableMarquee(view);

            mHandler.postDelayed(enableMarquee, 1_000);

            view.setTag(enableMarquee);
        } else {
            if (view.getTag() instanceof Runnable) {
                mHandler.removeCallbacks((Runnable) view.getTag());
                view.setTag(null);
            }

            ViewUtil.disableMarquee(view);
        }
    }

    /**
     * Sets the badge text.
     */
    public void setBadgeText(String text) {
        if (mIsBadgeEnabled) {
            mComplexImageView.setBadgeText(text);
        }
    }

    public void setBadgeColor(int color) {
        mComplexImageView.setBadgeColor(color);
    }

    /**
     * Sets the progress.
     */
    public void setProgress(int percent) {
        mComplexImageView.setProgress(percent);
    }

    public void setWatchedDimmed(boolean dimmed) {
        mWatchedDimmed = dimmed;
        updateWatchedAlpha();
    }

    private void updateWatchedAlpha() {
        setAlpha(mWatchedDimmed && !isSelected() ? 0.55f : 1f);
    }

    @Override
    public void setSelected(boolean selected) {
        super.setSelected(selected);
        updateWatchedAlpha();
        // BaseCardView removes focus and selection from its drawable state.
        setForeground(selected ? ContextCompat.getDrawable(getContext(), R.drawable.tv_focus_ring) : null);

        if (mIsCardTextAutoScrollEnabled) {
            enableTitleAnimation(selected);
            enableContentAnimation(selected);
        }

        enableVideoPreview(selected);
    }

    @Override
    public boolean performClick() {
        mComplexImageView.stopPlayback(true);

        return super.performClick();
    }

    @Override
    public boolean performLongClick() {
        mComplexImageView.stopPlayback(true);

        return super.performLongClick();
    }

    private void enableVideoPreview(boolean selected) {
        if (selected) {
            mComplexImageView.startPlayback();
        } else {
            mComplexImageView.stopPlayback();
        }
    }

    public void setPreview(Video video) {
        mComplexImageView.setPreview(video);
    }

    public void setMute(boolean muted) {
        mComplexImageView.setMute(muted);
    }

    public void setTitleLinesNum(int lines) {
        TextView titleView = findViewById(R.id.title_text);

        if (titleView == null || lines <= 0) {
            return;
        }

        titleView.setMaxLines(lines);
        titleView.setLines(lines);
        if (mIsCardTextAutoScrollEnabled && isSelected()) enableTitleAnimation(true);
    }

    public void setContentLinesNum(int lines) {
        if (lines == mContentLines) return;
        TextView contentView = findViewById(R.id.content_text);

        if (contentView == null || lines <= 0) {
            return;
        }

        mContentLines = lines;
        contentView.setLines(lines);
    }

    public void enableBadge(boolean enabled) {
        mIsBadgeEnabled = enabled;
    }

    public void enableTextAutoScroll(boolean enabled) {
        mIsCardTextAutoScrollEnabled = enabled;
    }

    public void setTextScrollSpeed(float speed) {
        ViewUtil.setTextScrollSpeed(findViewById(R.id.title_text), speed);
        ViewUtil.setTextScrollSpeed(findViewById(R.id.content_text), speed);
        ViewUtil.setTextScrollSpeed(mPublication, speed);
    }

    public void enableTitle(boolean enabled) {
        ViewUtil.enableView(findViewById(R.id.title_text), enabled);
    }

    public void enableContent(boolean enabled) {
        ViewUtil.enableView(findViewById(R.id.content_text), enabled);
    }

    /**
     * Enables or disables adjustment of view bounds on the main image.
     */
    @Override
    public void setMainImageAdjustViewBounds(boolean adjustViewBounds) {
        super.setMainImageAdjustViewBounds(adjustViewBounds);
        mComplexImageView.setMainImageAdjustViewBounds(adjustViewBounds);
    }

    /**
     * Sets the ScaleType of the main image.
     */
    @Override
    public void setMainImageScaleType(ScaleType scaleType) {
        super.setMainImageScaleType(scaleType);
        mComplexImageView.setMainImageScaleType(scaleType);
    }

    /**
     * Sets the layout dimensions of the ImageView.
     */
    @Override
    public void setMainImageDimensions(int width, int height) {
        super.setMainImageDimensions(width, height);
        mComplexImageView.setMainImageDimensions(width, height);
    }
}
