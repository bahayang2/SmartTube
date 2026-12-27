package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.LayoutRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.misc.DesktopThemes;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.presenter.DiscoveryCover;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class PhoneFeedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int VIDEO = 0, HEADING = 1, MORE = 2, OPTION = 3, HEADER = 4;
    private final List<VideoGroup> groups = new ArrayList<>();
    private List<?> entries = Collections.emptyList();
    private final Consumer<Video> click, menu, more;
    private final GridLayoutManager layout;
    Consumer<SettingsItem> optionMenu;
    private boolean featured;
    private View header;

    public PhoneFeedAdapter(RecyclerView list, Consumer<Video> click, Consumer<Video> menu, Consumer<Video> more) {
        this.click = click;
        this.menu = menu;
        this.more = more;
        layout = new GridLayoutManager(list.getContext(), 1);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return getItemViewType(position) == VIDEO && !isFeatured(position) ? 1 : layout.getSpanCount();
            }
        });
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        list.setAdapter(this);
        list.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) list.post(() -> resize(list));
        });
    }

    private void resize(RecyclerView list) {
        if (list.getAdapter() != this) return;
        int width = list.getWidth() - list.getPaddingLeft() - list.getPaddingRight();
        int count = columns(width / list.getResources().getDisplayMetrics().density, list.getResources().getConfiguration().fontScale);
        if (layout.getSpanCount() == count) return;
        layout.setSpanCount(count);
        if (featured && getItemCount() > 0) notifyItemRangeChanged(0, Math.min(2, getItemCount()));
    }

    static int columns(float widthDp, float fontScale) {
        return Math.max(1, (int) (widthDp / (166 * Math.max(1, fontScale))));
    }

    void setFeatured(boolean featured) {
        this.featured = featured;
    }

    private boolean isFeatured(int position) {
        return featured && layout.getSpanCount() == 2 && (position == 0 || (position == 1 && entries.get(0) instanceof String));
    }

    public View inflateHeader(RecyclerView parent, @LayoutRes int resource) {
        header = LayoutInflater.from(parent.getContext()).inflate(resource, parent, false);
        rebuild();
        return header;
    }

    public void clear() {
        groups.clear();
        rebuild();
        if (header != null) scrollTo(0);
    }

    void options(List<SettingsItem> items) {
        groups.clear();
        replace(items);
    }

    void scrollTo(int position) {
        if (position >= 0) layout.scrollToPositionWithOffset(position, 0);
    }

    void scrollTo(Video item) {
        if (item != null) scrollTo(entries.indexOf(item));
    }

    public void update(VideoGroup group) {
        int action = group.getAction();
        if (action == VideoGroup.ACTION_SYNC || action == VideoGroup.ACTION_REMOVE || action == VideoGroup.ACTION_REMOVE_AUTHOR) {
            if (groups.isEmpty() || group.getVideos() == null) return;
            for (Video changed : group.getVideos()) {
                for (int i = 0; i < entries.size(); i++) {
                    if (!(entries.get(i) instanceof Video)) continue;
                    Video video = (Video) entries.get(i);
                    if (action == VideoGroup.ACTION_REMOVE_AUTHOR ?
                            changed.channelId == null || !changed.channelId.equals(video.channelId) : !video.equals(changed)) continue;
                    if (action == VideoGroup.ACTION_SYNC) {
                        video.sync(changed);
                        notifyItemChanged(i);
                    } else if (video.getGroup() != null) {
                        video.getGroup().remove(video);
                    }
                }
            }
            if (action != VideoGroup.ACTION_SYNC) rebuild();
            return;
        }
        if (action == VideoGroup.ACTION_REPLACE && group.getPosition() == -1 && group.getSection() != null) {
            groups.clear();
        } else if (action == VideoGroup.ACTION_REPLACE && group.getPosition() >= 0) {
            groups.removeIf(row -> row.getPosition() == group.getPosition());
        }
        int index = -1;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).getId() == group.getId()) index = i;
        }
        if (index >= 0) groups.set(index, group);
        else if (action == VideoGroup.ACTION_PREPEND) groups.add(0, group);
        else if (group.getPosition() >= 0 && group.getPosition() < groups.size()) groups.add(group.getPosition(), group);
        else groups.add(group);
        rebuild();
    }

    public void rebuild() {
        List<Object> next = new ArrayList<>();
        if (header != null) next.add(header);
        for (VideoGroup group : groups) {
            if (group.isEmpty()) continue;
            if (!TextUtils.isEmpty(group.getTitle())) next.add(group.getTitle());
            next.addAll(group.getVideos());
            if (group.getNextPageKey() != null) next.add(group);
        }
        replace(next);
    }

    private void replace(List<?> next) {
        List<?> old = entries;
        DiffUtil.DiffResult changes = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return old.size(); }
            @Override public int getNewListSize() { return next.size(); }
            @Override public boolean areItemsTheSame(int i, int j) { return old.get(i) == next.get(j); }
            @Override public boolean areContentsTheSame(int i, int j) { return true; }
        }, false);
        entries = next;
        changes.dispatchUpdatesTo(this);
    }

    @Override public int getItemCount() { return entries.size(); }

    @Override public int getItemViewType(int position) {
        Object item = entries.get(position);
        if (item instanceof View) return HEADER;
        if (item instanceof Video) return VIDEO;
        if (item instanceof VideoGroup) return MORE;
        if (item instanceof SettingsItem) return OPTION;
        return HEADING;
    }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        if (type == HEADER) return new RecyclerView.ViewHolder(header) {};
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == VIDEO) return new Card(inflater.inflate(R.layout.phone_card, parent, false));
        TextView row = (TextView) inflater.inflate(R.layout.phone_row, parent, false);
        if (type == HEADING) {
            row.setTextSize(19);
            row.setTypeface(Typeface.DEFAULT_BOLD);
            row.setMinimumHeight(dp(row, 44));
            row.setMinHeight(dp(row, 44));
            row.setPaddingRelative(dp(row, 6), dp(row, 10), dp(row, 6), dp(row, 4));
            row.setBackground(null);
            row.setFocusable(false);
            if (android.os.Build.VERSION.SDK_INT >= 28) row.setAccessibilityHeading(true);
        } else if (type == MORE) {
            row.setTextColor(DesktopThemes.color(row.getContext(), R.attr.deskFocus));
            row.setGravity(Gravity.CENTER);
            row.setText(R.string.phone_load_more);
        }
        return new RecyclerView.ViewHolder(row) {};
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = entries.get(position);
        View view = holder.itemView;
        if (item instanceof Video) {
            Video video = (Video) item;
            ((Card) holder).bind(video, isFeatured(position));
            view.setOnClickListener(v -> click.accept(video));
            view.setOnLongClickListener(v -> { menu.accept(video); return true; });
        } else if (item instanceof VideoGroup) {
            VideoGroup group = (VideoGroup) item;
            view.setOnClickListener(v -> {
                if (!group.isEmpty()) more.accept(group.getVideos().get(group.getVideos().size() - 1));
            });
        } else if (item instanceof SettingsItem) {
            SettingsItem option = (SettingsItem) item;
            TextView row = (TextView) view;
            row.setText(option.title);
            Context context = view.getContext();
            Drawable icon = null;
            if (option.imageResId > 0) {
                icon = ContextCompat.getDrawable(context, DesktopThemes.icon(context, option.imageResId));
                if (icon != null) icon.setBounds(0, 0, dp(view, 30), dp(view, 30));
            }
            Drawable arrow = ContextCompat.getDrawable(context, R.drawable.phone_next).mutate();
            arrow.setTint(DesktopThemes.color(context, R.attr.deskMuted));
            arrow.setBounds(0, 0, dp(view, 18), dp(view, 18));
            row.setCompoundDrawablesRelative(icon, null, arrow, null);
            view.setOnClickListener(v -> option.onClick.run());
            Consumer<SettingsItem> onLongPress = optionMenu;
            view.setOnLongClickListener(onLongPress == null ? null : v -> { onLongPress.accept(option); return true; });
            view.setLongClickable(onLongPress != null);
        } else if (item instanceof String) {
            ((TextView) view).setText((String) item);
        }
    }

    static int dp(View view, int value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static final class Card extends RecyclerView.ViewHolder {
        private final ImageView image;
        private final TextView title, meta, badge;
        private final ProgressBar watched;

        Card(View view) {
            super(view);
            view.findViewById(R.id.phone_art).setClipToOutline(true);
            image = view.findViewById(R.id.phone_thumbnail);
            title = view.findViewById(R.id.phone_video_title);
            meta = view.findViewById(R.id.phone_video_meta);
            badge = view.findViewById(R.id.phone_duration);
            watched = view.findViewById(R.id.phone_watched);
        }

        void bind(Video video, boolean featured) {
            title.setText(video.getTitle());
            title.setTextSize(featured ? 18 : 15);
            meta.setText(video.getSecondTitle());
            meta.setVisibility(TextUtils.isEmpty(meta.getText()) ? View.GONE : View.VISIBLE);
            badge.setText(video.isLive ? itemView.getContext().getString(R.string.badge_live) : video.badge);
            badge.setVisibility(TextUtils.isEmpty(badge.getText()) ? View.GONE : View.VISIBLE);
            watched.setVisibility(video.percentWatched > 0 ? View.VISIBLE : View.GONE);
            watched.setProgress(Math.max(1, Math.round(video.percentWatched)));
            DiscoveryCover cover = DiscoveryCover.forFolder(video);
            if (cover != null) {
                Glide.with(image).clear(image);
                image.setImageDrawable(cover);
            } else {
                Glide.with(image).load(video.getCardImageUrl()).centerCrop()
                        .error(R.drawable.card_placeholder).into(image);
            }
        }
    }
}
