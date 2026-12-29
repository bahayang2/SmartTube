package com.liskovsoft.smartyoutubetv2.tv.ui.browse;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.bilibili.BiliItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.PublicationTime;
import com.liskovsoft.smartyoutubetv2.common.misc.TickleManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.regex.Pattern;

/** The strip takes its own space below Leanback, outside its focus and transition hierarchy. */
final class FocusInfoLayout extends LinearLayout implements ViewTreeObserver.OnPreDrawListener, TickleManager.TickleListener {
    private static final Pattern SUBTITLE_DATE = Pattern.compile("(?:^| · )\\d{4}-\\d{2}-\\d{2}$");
    private final View content;
    private final View panel;
    private final TextView title;
    private final TextView details;
    private final TextView summary;
    private Video shown;
    private boolean layoutChanged;

    FocusInfoLayout(View browse) {
        super(browse.getContext());
        setOrientation(VERTICAL);
        addView(browse, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        content = browse.findViewById(R.id.scale_frame);
        panel = LayoutInflater.from(getContext()).inflate(R.layout.browse_focus_info, this, false);
        addView(panel);
        title = panel.findViewById(R.id.focus_info_title);
        details = panel.findViewById(R.id.focus_info_details);
        summary = panel.findViewById(R.id.focus_info_summary);
        if (MainUIData.instance(getContext()).getTextPercent() >= 150) {
            // Keep the same two-line footprint whether the feed has descriptions or not.
            LinearLayout strip = (LinearLayout) panel;
            strip.setOrientation(HORIZONTAL);
            LinearLayout captions = new LinearLayout(getContext());
            captions.setOrientation(VERTICAL);
            strip.removeView(title);
            strip.removeView(details);
            captions.addView(title);
            captions.addView(details);
            strip.addView(captions, 0, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 2));
            LayoutParams summaryParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
            summaryParams.setMarginStart(getResources().getDimensionPixelSize(R.dimen.tv_inset));
            summary.setLayoutParams(summaryParams);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
        TickleManager.instance().addListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        TickleManager.instance().removeListener(this);
        getViewTreeObserver().removeOnPreDrawListener(this);
        bind(null);
        super.onDetachedFromWindow();
    }

    @Override public void onTickle() {
        if (shown != null) bind(focusedVideo());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        layoutChanged = true;
    }

    @Override public boolean onPreDraw() {
        // Selection callbacks also fire behind the sidebar; a focused holder can be rebound in place.
        Video video = focusedVideo();
        if (video == shown && !layoutChanged) return true;
        layoutChanged = false;
        bind(video);
        return !isLayoutRequested();
    }

    private Video focusedVideo() {
        View child = content.findFocus();
        while (child != null && child != content) {
            ViewParent parent = child.getParent();
            if (parent instanceof RecyclerView) {
                RecyclerView.ViewHolder holder = ((RecyclerView) parent).getChildViewHolder(child);
                if (!(holder instanceof ItemBridgeAdapter.ViewHolder)
                        || holder.getAdapterPosition() == RecyclerView.NO_POSITION) return null;
                Object item = ((ItemBridgeAdapter.ViewHolder) holder).getItem();
                return item instanceof Video && ((Video) item).hasVideo() ? (Video) item : null;
            }
            child = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private void bind(Video video) {
        boolean changed = shown != video;
        shown = video;
        if (video == null) {
            if (!changed) return;
            title.setSelected(false);
            details.setSelected(false);
            panel.setVisibility(GONE);
            title.setText(null);
            details.setText(null);
            summary.setText(null);
            return;
        }

        BiliItem item = video.mediaItem instanceof BiliItem ? (BiliItem) video.mediaItem : null;
        String name = first(video.getTitleFull(), video.title);
        String description = first(video.description, item == null ? null : item.getDescription());
        String likes = first(video.likeCount, item == null ? null : item.getLikeCount());
        String views = item == null ? "" : first(item.getViewCount(), null);
        String author = first(video.author, item == null ? null : item.getAuthor());
        String meta = author.isEmpty() ? "" : getContext().getString(R.string.focus_info_author, author);
        if (item == null && video.getSecondTitleFull() != null) {
            // Synced metadata also carries the audience. Replace only its trailing bare date.
            String subtitle = video.getSecondTitleFull().toString().trim();
            if (video.publishedDate > 0 && !subtitle.equals(author)) {
                subtitle = SUBTITLE_DATE.matcher(subtitle).replaceFirst("");
            }
            meta = first(subtitle, meta);
        }
        if (!video.isLive && !video.isUpcoming) {
            String publication = PublicationTime.format(video.publishedDate);
            if (publication != null) meta = append(meta, publication);
        }
        if (!views.isEmpty()) meta = append(meta, getContext().getString(R.string.focus_info_views, views));
        if (!likes.isEmpty()) meta = append(meta, getContext().getString(R.string.focus_info_likes, likes));
        String badge = video.getBadgeText();
        if (!TextUtils.isEmpty(badge)) meta = append(meta, badge);

        if (changed || !TextUtils.equals(title.getText(), name)) {
            title.setSelected(false);
            title.setText(name);
            title.setSelected(true);
        }
        if (changed || !TextUtils.equals(details.getText(), meta)) {
            details.setSelected(false);
            details.setText(meta);
            details.setSelected(!meta.isEmpty());
        }
        if (!TextUtils.equals(summary.getText(), description)) summary.setText(description);
        details.setVisibility(meta.isEmpty() ? GONE : VISIBLE);
        summary.setVisibility(description.isEmpty() ? GONE : VISIBLE);
        panel.setVisibility(name.isEmpty() ? GONE : VISIBLE);
    }

    private static String append(String text, String value) {
        return text.isEmpty() ? value : text + "  ·  " + value;
    }

    private static String first(String value, String fallback) {
        if (value != null && !value.trim().isEmpty()) return value.trim();
        return fallback == null ? "" : fallback.trim();
    }
}
