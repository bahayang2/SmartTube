package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.LayoutRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.misc.DesktopThemes;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class PhoneFeedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int VIDEO = 0, HEADING = 1, MORE = 2, OPTION = 3, HEADER = 4;
    private static final int PROGRESS_INDEX_THRESHOLD = 16;
    private final List<VideoGroup> groups = new ArrayList<>();
    private List<?> entries = Collections.emptyList();
    private final Consumer<Video> click, menu, more;
    private final GridLayoutManager layout;
    private final RecyclerView list;
    private final MainUIData ui;
    private final Map<VideoGroup, PageRequest> requests = new IdentityHashMap<>();
    private VideoGroup loading;
    private boolean checkPosted;
    BooleanSupplier canLoad = () -> true;
    Consumer<SettingsItem> optionMenu;
    private boolean featured;
    private View header;
    private Video firstSuggestion;

    public PhoneFeedAdapter(RecyclerView list, Consumer<Video> click, Consumer<Video> menu, Consumer<Video> more) {
        this.list = list;
        ui = MainUIData.instance(list.getContext());
        this.click = click;
        this.menu = menu;
        this.more = more;
        layout = new GridLayoutManager(list.getContext(), 1);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return getItemViewType(position) == VIDEO && !isFeatured(position) ? 1 : layout.getSpanCount();
            }
        });
        layout.getSpanSizeLookup().setSpanIndexCacheEnabled(true);
        layout.getSpanSizeLookup().setSpanGroupIndexCacheEnabled(true);
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        list.setAdapter(this);
        list.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) list.post(() -> resize(list));
            checkViewport();
        });
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (dy >= 0) checkViewport();
            }
        });
    }

    // VideoGroup is mutated in place when a continuation arrives.
    private static final class PageRequest {
        final String key;
        final int size;
        int label = R.string.phone_retry_page;
        Runnable resume;

        PageRequest(VideoGroup group) {
            key = group.getNextPageKey();
            size = group.getSize();
        }

        boolean advanced(VideoGroup group) {
            return group.getSize() > size && !key.equals(group.getNextPageKey());
        }
    }

    void checkViewport() {
        if (checkPosted || loading != null || groups.isEmpty()) return;
        checkPosted = true;
        list.postOnAnimation(() -> {
            checkPosted = false;
            if (list.getAdapter() != this || !list.isShown() || list.hasPendingAdapterUpdates() ||
                    loading != null || !canLoad.getAsBoolean()) return;
            int first = layout.findFirstVisibleItemPosition();
            int last = layout.findLastVisibleItemPosition();
            if (first < 0 || last < first) return;
            int end = Math.min(entries.size() - 1, last + layout.getSpanCount());
            for (int i = first; i <= end; i++) {
                Object entry = entries.get(i);
                if (entry instanceof VideoGroup && !requests.containsKey(entry)) {
                    loadPage((VideoGroup) entry);
                    return;
                }
            }
        });
    }

    private void loadPage(VideoGroup group) {
        if (loading != null || group.isEmpty() || group.getNextPageKey() == null ||
                !groups.contains(group) || !canLoad.getAsBoolean()) return;
        PageRequest previous = requests.put(group, new PageRequest(group));
        loading = group;
        if (previous != null && previous.resume != null) previous.resume.run();
        else more.accept(group.getVideos().get(group.getSize() - 1));
    }

    void setPageAction(int label, Runnable action) {
        PageRequest request = requests.get(loading);
        if (request != null) {
            request.label = label;
            request.resume = action;
        }
    }

    public boolean isLoadingPage() {
        return loading != null;
    }

    public void pageFinished() {
        if (loading != null) {
            int row = entries.indexOf(loading);
            loading = null;
            if (row >= 0) notifyItemChanged(row);
        }
        checkViewport();
    }

    private void resize(RecyclerView list) {
        if (list.getAdapter() != this) return;
        int width = list.getWidth() - list.getPaddingLeft() - list.getPaddingRight();
        Configuration config = list.getResources().getConfiguration();
        int count = config.orientation == Configuration.ORIENTATION_PORTRAIT ? 1 :
                columns(width / list.getResources().getDisplayMetrics().density, config.fontScale, ui);
        if (layout.getSpanCount() == count) return;
        int first = layout.findFirstVisibleItemPosition();
        layout.setSpanCount(count);
        layout.getSpanSizeLookup().invalidateSpanGroupIndexCache();
        if (first > 0) scrollTo(first);
        if (featured && getItemCount() > 0) notifyItemRangeChanged(0, Math.min(2, getItemCount()));
    }

    static int columns(float widthDp, float fontScale) {
        return columns(widthDp, fontScale, null);
    }

    static int columns(float widthDp, float fontScale, MainUIData ui) {
        float text = Math.max(1, fontScale * (ui == null ? 1 : textScale(ui)));
        // A TV column preference is an upper bound on a narrow touch screen.
        int limit = Math.max(1, (int) (widthDp / (128 * text)));
        if (ui != null && ui.getVideoColumns() > 0) return Math.min(limit, ui.getVideoColumns());
        float grid = ui == null ? 1 : ui.getVideoGridScale() * ui.getUIScale();
        float card = Math.max(166 * grid * Math.max(1, fontScale), 128 * text);
        return Math.max(1, (int) (widthDp / card));
    }

    static float textScale(MainUIData ui) {
        return Math.max(.75f, ui.getUIScale() * ui.getTextPercent() / 100f);
    }

    void refreshLayout() {
        resize(list);
        notifyItemRangeChanged(0, getItemCount());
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
        firstSuggestion = null;
        rebuild();
        if (header != null) scrollTo(0);
    }

    void options(List<SettingsItem> items) {
        groups.clear();
        requests.clear();
        loading = null;
        replace(items);
    }

    void scrollTo(int position) {
        if (position >= 0) layout.scrollToPositionWithOffset(position, 0);
    }

    boolean scrollTo(Video item) {
        int position = item == null ? -1 : entries.indexOf(item);
        if (position < 0) return false;
        scrollTo(position);
        return true;
    }

    boolean contains(VideoGroup group) {
        return groups.contains(group);
    }

    private List<?> updateTargets() {
        if (firstSuggestion == null) return entries;
        VideoGroup group = firstSuggestion.getGroup();
        int index = firstSuggestion.getPositionInsideGroup();
        if (index <= 0 || !groups.contains(group)) return entries;
        List<Object> all = new ArrayList<>(entries);
        all.addAll(group.getVideos().subList(0, index));
        return all;
    }

    private void syncProgress(List<Video> changes) {
        if (changes.isEmpty()) return;
        Map<Video, Video> byVideo = null;
        if (changes.size() >= PROGRESS_INDEX_THRESHOLD) {
            byVideo = new HashMap<>();
            for (Video change : changes) byVideo.put(change, change);
        }
        List<?> targets = updateTargets();
        for (int i = 0; i < targets.size(); i++) {
            if (!(targets.get(i) instanceof Video)) continue;
            Video card = (Video) targets.get(i);
            Video update;
            if (byVideo != null) {
                update = byVideo.get(card);
            } else {
                int index = changes.lastIndexOf(card);
                update = index < 0 ? null : changes.get(index);
            }
            if (update != null) {
                card.sync(update);
                if (i < entries.size()) notifyItemChanged(i);
            }
        }
    }

    public void update(VideoGroup group) {
        update(group, null);
    }

    public void update(VideoGroup group, Video playing) {
        int action = group.getAction();
        if (action == VideoGroup.ACTION_SYNC) {
            if (!groups.isEmpty() && group.getVideos() != null) syncProgress(group.getVideos());
            return;
        }
        if (action == VideoGroup.ACTION_REMOVE || action == VideoGroup.ACTION_REMOVE_AUTHOR) {
            if (groups.isEmpty() || group.getVideos() == null) return;
            List<?> targets = updateTargets();
            for (Video changed : group.getVideos()) {
                for (Object target : targets) {
                    if (!(target instanceof Video)) continue;
                    Video video = (Video) target;
                    if (action == VideoGroup.ACTION_REMOVE_AUTHOR ?
                            changed.channelId == null || !changed.channelId.equals(video.channelId) : !video.equals(changed)) continue;
                    if (video.getGroup() != null) video.getGroup().remove(video);
                }
            }
            rebuild();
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
        if (playing != null && group.getType() == MediaGroup.TYPE_SUGGESTIONS && group.getNextPageKey() == null
                && !groups.contains(group)) {
            int current = group.indexOf(playing);
            if (current > 0) firstSuggestion = group.get(current);
        }
        if (index >= 0) groups.set(index, group);
        else if (action == VideoGroup.ACTION_PREPEND) groups.add(0, group);
        else if (group.getPosition() >= 0 && group.getPosition() < groups.size()) groups.add(group.getPosition(), group);
        else groups.add(group);
        rebuild();
    }

    public void rebuild() {
        requests.keySet().retainAll(groups);
        if (loading != null && !groups.contains(loading)) loading = null;
        List<Object> next = new ArrayList<>();
        if (header != null) next.add(header);
        for (VideoGroup group : groups) {
            if (group.isEmpty()) continue;
            boolean sameAsTab = group.getSection() instanceof SidebarService.SearchSection
                    && TextUtils.equals(group.getTitle(), group.getSection().getTitle());
            if (!sameAsTab && !TextUtils.isEmpty(group.getTitle())) next.add(group.getTitle());
            int first = firstSuggestion != null && firstSuggestion.getGroup() == group ? group.indexOf(firstSuggestion) : -1;
            if (first > 0) {
                next.add(first);
                next.addAll(group.getVideos().subList(first, group.getSize()));
            } else next.addAll(group.getVideos());
            PageRequest request = requests.get(group);
            if (request != null && request.advanced(group)) {
                requests.remove(group);
                if (group == loading) loading = null;
            }
            if (group.pageAction != null) next.add(group.pageAction);
            else if (group.getNextPageKey() != null) next.add(group);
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
        checkViewport();
    }

    @Override public int getItemCount() { return entries.size(); }

    @Override public int getItemViewType(int position) {
        Object item = entries.get(position);
        if (item instanceof View) return HEADER;
        if (item instanceof Video) return VIDEO;
        if (item instanceof VideoGroup || item instanceof Integer) return MORE;
        if (item instanceof SettingsItem) return OPTION;
        return HEADING;
    }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        if (type == HEADER) return new RecyclerView.ViewHolder(header) {};
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == VIDEO) return new PhoneVideoCard(inflater.inflate(R.layout.phone_card, parent, false));
        TextView row = (TextView) inflater.inflate(R.layout.phone_row, parent, false);
        if (type == HEADING) {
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
        }
        return new RecyclerView.ViewHolder(row) {};
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = entries.get(position);
        View view = holder.itemView;
        if (view instanceof TextView && item != header) {
            ((TextView) view).setTextSize((item instanceof String ? 19 : 16) * textScale(ui));
        }
        if (item instanceof Video) {
            Video video = (Video) item;
            ((PhoneVideoCard) holder).bind(video, isFeatured(position), ui);
            view.setOnClickListener(v -> click.accept(video));
            view.setOnLongClickListener(v -> { menu.accept(video); return true; });
        } else if (item instanceof Integer) {
            TextView row = (TextView) view;
            int hidden = (Integer) item;
            row.setEnabled(true);
            row.setText(view.getContext().getString(R.string.phone_show_previous, hidden));
            row.setOnClickListener(v -> {
                int button = entries.indexOf(item);
                if (button < 0) return;
                firstSuggestion = null;
                rebuild();
                scrollTo(Math.max(0, button + hidden - layout.getSpanCount()));
            });
        } else if (item instanceof VideoGroup) {
            VideoGroup group = (VideoGroup) item;
            TextView row = (TextView) view;
            PageRequest request = requests.get(group);
            boolean retry = request != null && group != loading;
            row.setText(retry ? request.label : R.string.loading);
            row.setEnabled(retry);
            row.setOnClickListener(v -> {
                loadPage(group);
                if (group == loading) {
                    row.setText(R.string.loading);
                    row.setEnabled(false);
                }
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
}
