package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.liskovsoft.bilibili.BiliItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.PublicationTime;
import com.liskovsoft.smartyoutubetv2.common.misc.TickleManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.presenter.DiscoveryCover;
import com.liskovsoft.smartyoutubetv2.tv.presenter.PartCover;

final class PhoneVideoCard extends RecyclerView.ViewHolder implements View.OnAttachStateChangeListener, TickleManager.TickleListener {
    private final ImageView image;
    private final TextView title, meta, published, badge, details;
    private float zoom;
    private final ProgressBar watched;
    private final View menu;
    private boolean dimmed;
    private Video content;

    PhoneVideoCard(View view) {
        super(view);
        view.findViewById(R.id.phone_art).setClipToOutline(true);
        image = view.findViewById(R.id.phone_thumbnail);
        title = view.findViewById(R.id.phone_video_title);
        meta = view.findViewById(R.id.phone_video_meta);
        published = view.findViewById(R.id.phone_video_published);
        details = view.findViewById(R.id.phone_video_details_preview);
        badge = view.findViewById(R.id.phone_duration);
        watched = view.findViewById(R.id.phone_watched);
        menu = view.findViewById(R.id.phone_card_menu);
        menu.setOnClickListener(v -> itemView.performLongClick());
        menu.setOnFocusChangeListener((v, focused) -> updateAlpha());
        view.setOnFocusChangeListener((v, focused) -> updateAlpha());
        view.addOnAttachStateChangeListener(this);
    }

    void bind(Video video, boolean featured, MainUIData ui) {
        Drawable cover = DiscoveryCover.forFolder(video);
        boolean playable = video.hasVideo() && !video.isLive && !video.isUpcoming && !video.isLiveEnd;
        content = playable ? video : null;
        title.setText(video.getTitle());
        String more = itemView.getContext().getString(R.string.phone_more);
        menu.setContentDescription(TextUtils.isEmpty(video.getTitle()) ? more : more + " · " + video.getTitle());
        float scale = PhoneFeedAdapter.textScale(ui);
        title.setTextSize((featured ? 18 : 15) * scale);
        meta.setTextSize(13 * scale);
        published.setTextSize(12 * scale);
        details.setTextSize(12 * scale);
        zoom = video.hasVideo() ? ui.getFocusPercent() / 100f : 1f;
        // Touch screens have no persistent hover, so show the summary directly below the date.
        String summary = video.description;
        if (ui.isFocusInfoEnabled() && video.mediaItem instanceof BiliItem) {
            BiliItem item = (BiliItem) video.mediaItem;
            if (TextUtils.isEmpty(summary)) summary = item.getDescription();
            if (!TextUtils.isEmpty(item.getViewCount())) {
                summary = item.getViewCount() + " 次觀看" + (TextUtils.isEmpty(summary) ? "" : " · " + summary);
            }
        }
        optional(details, ui.isFocusInfoEnabled() && video.hasVideo() ? summary : null);
        badge.setTextSize(12 * scale);
        int lines = video.hasVideo() ? ui.getCardTitleLinesNum() :
                (cover == null && ui.isCardMultilineTitleEnabled() ? 2 : 1);
        title.setMaxLines(lines);
        title.setMinLines(video.hasVideo() ? Math.min(2, lines) : 1);

        // BiliItem's subtitle may already contain the date, even when there is no author.
        CharSequence info = video.getSecondTitle();
        if (video.hasVideo()) {
            String author = video.author == null ? "" : video.author.trim();
            if (!author.isEmpty() || video.publishedDate > 0) info = author;
        }
        optional(meta, info);
        onTickle();
        optional(badge, video.isLive ? itemView.getContext().getString(R.string.badge_live) :
                video.hasNewContent ? itemView.getContext().getString(R.string.badge_new_content) : video.getBadgeText());
        dimmed = playable && ui.isWatchedDimEnabled() && video.percentWatched >= 90f;
        updateAlpha();
        watched.setVisibility(playable && video.percentWatched > 0 ? View.VISIBLE : View.GONE);
        watched.setProgress(Math.max(1, Math.round(video.percentWatched)));
        if (cover == null) cover = PartCover.forVideo(itemView.getContext(), video);
        if (cover != null) {
            Glide.with(image).clear(image);
            image.setImageDrawable(cover);
        } else {
            Glide.with(image).load(video.getCardImageUrl()).centerCrop()
                    .error(R.drawable.card_placeholder).into(image);
        }
    }

    private void updateAlpha() {
        itemView.setAlpha(dimmed && !itemView.hasFocus() ? .55f : 1f);
        float scale = itemView.hasFocus() ? zoom : 1f;
        image.setScaleX(scale);
        image.setScaleY(scale);
    }

    @Override public void onViewAttachedToWindow(View view) {
        TickleManager.instance().addListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        TickleManager.instance().removeListener(this);
    }

    @Override public void onTickle() {
        optional(published, content == null ? null : PublicationTime.format(content.publishedDate));
    }

    private static void optional(TextView field, CharSequence text) {
        if (!TextUtils.equals(field.getText(), text == null ? "" : text)) field.setText(text);
        field.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
    }
}
