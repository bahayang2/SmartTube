package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.BrowseSection;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.errors.ErrorFragmentData;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.misc.DesktopThemes;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseActivity;

import java.util.ArrayList;
import java.util.List;

import static com.liskovsoft.smartyoutubetv2.tv.ui.phone.PhoneFeedAdapter.dp;

public final class PhoneBrowseFragment extends PhoneFeedFragment implements BrowseView {
    private static final int HOME = 0, SEARCHES = 1, FOLLOWING = 2, LIBRARY = 3, SETTINGS = 4;
    private static final int[] LABELS = {R.string.header_home, R.string.shortcut_group, R.string.phone_following,
            R.string.phone_library, R.string.header_settings};
    private static final int[] ICONS = {R.drawable.phone_home, R.drawable.phone_search, R.drawable.phone_following,
            R.drawable.phone_library, R.drawable.phone_settings};
    private final List<BrowseSection> sections = new ArrayList<>();
    private BrowsePresenter presenter;
    private BrowseSection selected;
    private LinearLayout nav, tabs;
    private HorizontalScrollView tabScroll;
    private View sectionMenu;
    private Video pending;
    private float textScale = 1f;

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        nav = view.findViewById(R.id.phone_navigation);
        tabs = view.findViewById(R.id.phone_tabs);
        tabScroll = view.findViewById(R.id.phone_tab_scroll);
        // Keep room to grow the auto-sized title again when a narrow window expands.
        title.setMinHeight(dp(title, 48));
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        back.setImageResource(R.mipmap.app_icon);
        back.setImageTintList(null);
        back.setPadding(dp(back, 8), dp(back, 8), dp(back, 8), dp(back, 8));
        back.setContentDescription(getString(R.string.header_home));
        back.setOnClickListener(v -> goHome());
        body.refresh = () -> presenter.refresh(false);
        body.turnPage = step -> {
            int index = adjacent(sections, selected, step);
            if (index < 0) return false;
            selectSection(index, true);
            return true;
        };
        action.setOnClickListener(v -> refreshIfIdle());
        sectionMenu = view.findViewById(R.id.phone_section_menu);
        sectionMenu.setOnClickListener(v -> {
            if (selected != null) presenter.onSectionLongPressed(selected.getId());
        });
        presenter = BrowsePresenter.instance(requireContext());
        bind(presenter, this);
    }

    static int destination(BrowseSection section) {
        return section instanceof SidebarService.SearchSection ? SEARCHES : destination(section.getId());
    }

    static int destination(int id) {
        switch (id) {
            case MediaGroup.TYPE_SUBSCRIPTIONS:
            case MediaGroup.TYPE_CHANNEL_UPLOADS:
                return FOLLOWING;
            case MediaGroup.TYPE_USER_PLAYLISTS:
            case MediaGroup.TYPE_HISTORY:
            case MediaGroup.TYPE_PLAYBACK_QUEUE:
            case MediaGroup.TYPE_MY_VIDEOS:
            case MediaGroup.TYPE_BLOCKED_CHANNELS:
                return LIBRARY;
            case MediaGroup.TYPE_SETTINGS:
            case SidebarService.MANAGE_SEARCH:
                return SETTINGS;
            default:
                return HOME;
        }
    }

    static int adjacent(List<BrowseSection> sections, BrowseSection current, int step) {
        // Group in navigation order, keeping the visible tab order within each group.
        List<BrowseSection> pages = new ArrayList<>(sections);
        pages.sort(java.util.Comparator.comparingInt(PhoneBrowseFragment::destination));
        int index = pages.indexOf(current);
        int next = index + step;
        return index < 0 || next < 0 || next >= pages.size() ? -1 : sections.indexOf(pages.get(next));
    }

    private BrowseSection first(int destination) {
        BrowseSection first = null;
        for (BrowseSection section : sections) {
            int id = section.getId();
            if (destination(section) != destination) continue;
            if (first == null) first = section;
            if (id == MediaGroup.TYPE_HOME || id == MediaGroup.TYPE_HISTORY || id == MediaGroup.TYPE_SUBSCRIPTIONS
                    || id == MediaGroup.TYPE_SETTINGS) return section;
        }
        return first;
    }

    public boolean goHome() {
        BrowseSection home = first(HOME);
        if (home == null || selected == home) {
            feed.scrollTo(0);
            return false;
        }
        selectSection(sections.indexOf(home), true);
        return true;
    }

    @Override public void onConfigurationChanged(@NonNull Configuration config) {
        super.onConfigurationChanged(config);
        if (getView() != null) renderNavigation();
    }

    @Override void onTextScaleChanged(float scale) {
        textScale = scale;
        title.setAutoSizeTextTypeUniformWithConfiguration(12, Math.round(20 * Math.min(1.25f, scale)),
                1, TypedValue.COMPLEX_UNIT_SP);
        renderNavigation();
    }

    private void renderNavigation() {
        if (selected == null) return;
        Configuration config = getResources().getConfiguration();
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 640;
        int current = destination(selected);
        boolean hasMenu = selected.getType() != BrowseSection.TYPE_ERROR &&
                selected.getId() != SidebarService.MANAGE_SEARCH && !(selected instanceof SidebarService.SearchSection);
        sectionMenu.setVisibility(hasMenu ? View.VISIBLE : View.GONE);
        title.setText(current == HOME ? BrowseActivity.homeTitle(requireContext()) : getText(LABELS[current]));
        nav.removeAllViews();
        tabs.removeAllViews();
        for (int i = 0; i < LABELS.length; i++) {
            BrowseSection section = first(i);
            if (section == null) continue;
            TextView button = button(section, i == current);
            button.setText(LABELS[i]);
            button.setTextSize(12 * Math.min(1.25f, textScale));
            button.setMinHeight(dp(button, wide ? 48 : 62));
            if (wide) button.setPadding(0, 0, 0, 0);
            button.setCompoundDrawablePadding(dp(button, wide ? 1 : 3));
            Drawable icon = ContextCompat.getDrawable(requireContext(), ICONS[i]).mutate();
            icon.setTint(button.getCurrentTextColor());
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null);
            nav.addView(button, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        LinearLayout parent = wide ? requireView().findViewById(R.id.phone_toolbar) : (LinearLayout) requireView();
        if (nav.getParent() != parent) {
            ((ViewGroup) nav.getParent()).removeView(nav);
            parent.addView(nav, wide ? parent.indexOfChild(title) + 1 : -1,
                    new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT, wide ? 1 : 0));
        }
        nav.setBackgroundColor(DesktopThemes.color(requireContext(), wide ? R.attr.deskCanvas : R.attr.deskPanel));
        ((LinearLayout.LayoutParams) title.getLayoutParams()).weight = wide ? .5f : 1f;
        title.setVisibility(wide && current != HOME && nav.getChildCount() > 1 ? View.GONE : View.VISIBLE);
        nav.setVisibility(nav.getChildCount() > 1 ? View.VISIBLE : View.GONE);
        for (BrowseSection section : sections) {
            if (destination(section) != current) continue;
            boolean active = section == selected;
            TextView tab = button(section, active);
            tab.setText(section.getTitle());
            int space = dp(tab, 10);
            tab.setPaddingRelative(space, active ? dp(tab, 7) : 0, space, 0);
            tab.setCompoundDrawablePadding(dp(tab, 4));
            tab.setTextSize((active ? 17 : 15) * textScale);
            if (active) {
                GradientDrawable line = new GradientDrawable();
                line.setColor(tab.getCurrentTextColor());
                line.setCornerRadius(dp(tab, 2));
                line.setBounds(0, 0, dp(tab, 22), dp(tab, 3));
                tab.setCompoundDrawables(null, null, null, line);
                tab.post(() -> tabScroll.scrollTo(tab.getLeft() - (tabScroll.getWidth() - tab.getWidth()) / 2, 0));
            }
            tabs.addView(tab);
        }
        tabScroll.setVisibility(current == SEARCHES || tabs.getChildCount() > 1 ? View.VISIBLE : View.GONE);
    }

    private TextView button(BrowseSection section, boolean active) {
        TextView button = (TextView) getLayoutInflater().inflate(R.layout.phone_row, nav, false);
        button.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        button.setPadding(0, dp(button, 5), 0, dp(button, 5));
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(button, 48));
        button.setMinHeight(dp(button, 48));
        button.setSelected(active);
        button.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setTextColor(DesktopThemes.color(requireContext(), active ? R.attr.deskFocus : R.attr.deskMuted));
        button.setOnClickListener(v -> {
            if (selected == section) feed.scrollTo(0);
            else selectSection(sections.indexOf(section), true);
        });
        button.setOnLongClickListener(v -> { presenter.onSectionLongPressed(section.getId()); return true; });
        return button;
    }

    @Override public void addSection(int index, BrowseSection section) {
        sections.remove(section);
        sections.add(index < 0 ? sections.size() : Math.min(index, sections.size()), section);
        if (selected != null) renderNavigation();
    }

    @Override public void removeSection(BrowseSection section) {
        if (sections.remove(section) && selected != null) renderNavigation();
    }

    @Override public void removeAllSections() {
        sections.clear();
        selected = null;
        pending = null;
        sectionMenu.setVisibility(View.GONE);
        nav.setVisibility(View.GONE);
        tabScroll.setVisibility(View.GONE);
        clear();
    }

    @Override public void selectSection(int index, boolean focusOnContent) {
        if (index < 0 || index >= sections.size()) return;
        BrowseSection section = sections.get(index);
        if (section == selected) return;
        selected = section;
        pending = null;
        clear();
        feed.setFeatured(section.getId() == MediaGroup.TYPE_HOME);
        renderNavigation();
        presenter.onSectionFocused(section.getId());
        if (section.getData() instanceof ErrorFragmentData) showError((ErrorFragmentData) section.getData());
    }

    @Override public void updateSection(VideoGroup group) {
        if (group.getSection() != null && group.getSection() != selected) return;
        if (group.getAction() == VideoGroup.ACTION_SYNC || group.getAction() == VideoGroup.ACTION_REMOVE
                || group.getAction() == VideoGroup.ACTION_REMOVE_AUTHOR) {
            if (isEmpty()) return;
            feed.update(group);
            if (isEmpty()) showEmptySection();
            return;
        }
        if (group.getAction() == VideoGroup.ACTION_REPLACE && group.getPosition() <= 0) clear();
        hideEmpty();
        feed.update(group);
        // Local grids don't get the presenter's network completion/empty callback.
        if (isEmpty() && selected != null && (selected.getId() == MediaGroup.TYPE_PLAYBACK_QUEUE ||
                selected.getId() == MediaGroup.TYPE_BLOCKED_CHANNELS)) showEmptySection();
        if (pending != null) selectSectionItem(pending);
    }

    private void showEmptySection() {
        showMessage(getString(R.string.section_is_empty), getString(R.string.refresh_section),
                this::refreshIfIdle);
    }

    @Override public void updateSection(SettingsGroup group) {
        if (group.getCategory() != null && group.getCategory() != selected) return;
        hideEmpty();
        feed.options(group.getItems());
        feed.scrollTo(group.selectedPosition);
    }

    @Override public void showError(ErrorFragmentData error) {
        showMessage(error.getMessage(), error.getActionText(), error::onAction);
    }

    @Override public void clearSection(BrowseSection section) { if (section == selected) clear(); }
    @Override public void selectSectionItem(int index) { feed.scrollTo(index); }
    @Override public void selectSectionItem(Video item) {
        pending = feed.scrollTo(item) ? null : item;
    }
    @Override public boolean isEmpty() { return feed.getItemCount() == 0; }
    @Override public void focusOnContent() { list.requestFocus(); }
    @Override public void updateBadge() { renderNavigation(); }
}
