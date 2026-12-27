package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;
import android.content.res.TypedArray;
import android.util.SparseIntArray;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.ColorScheme;

public final class DesktopThemes {
    public static int color(Context context, int attr) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attr, value, true);
        return value.data;
    }

    public static Drawable drawable(Context context, int attr) {
        TypedArray a = context.obtainStyledAttributes(new int[]{attr});
        Drawable drawable = a.getDrawable(0);
        a.recycle();
        return drawable;
    }

    private static final SparseIntArray ICON_ATTRIBUTES = new SparseIntArray(43);
    static {
        ICON_ATTRIBUTES.put(R.drawable.icon_home, R.attr.kitHome);
        ICON_ATTRIBUTES.put(R.drawable.icon_trending, R.attr.kitTrending);
        ICON_ATTRIBUTES.put(R.drawable.icon_regions, R.attr.kitRegions);
        ICON_ATTRIBUTES.put(R.drawable.icon_rankings, R.attr.kitRankings);
        ICON_ATTRIBUTES.put(R.drawable.icon_series, R.attr.kitSeries);
        ICON_ATTRIBUTES.put(R.drawable.icon_shorts, R.attr.kitShorts);
        ICON_ATTRIBUTES.put(R.drawable.icon_services, R.attr.kitServices);
        ICON_ATTRIBUTES.put(R.drawable.icon_sports, R.attr.kitSports);
        ICON_ATTRIBUTES.put(R.drawable.icon_live, R.attr.kitLive);
        ICON_ATTRIBUTES.put(R.drawable.icon_my_videos, R.attr.kitMyVideos);
        ICON_ATTRIBUTES.put(R.drawable.icon_gaming, R.attr.kitGaming);
        ICON_ATTRIBUTES.put(R.drawable.icon_news, R.attr.kitNews);
        ICON_ATTRIBUTES.put(R.drawable.icon_music, R.attr.kitMusic);
        ICON_ATTRIBUTES.put(R.drawable.icon_channels, R.attr.kitChannels);
        ICON_ATTRIBUTES.put(R.drawable.icon_subscriptions, R.attr.kitSubscriptions);
        ICON_ATTRIBUTES.put(R.drawable.icon_history, R.attr.kitHistory);
        ICON_ATTRIBUTES.put(R.drawable.icon_blocked_channels, R.attr.kitBlockedChannels);
        ICON_ATTRIBUTES.put(R.drawable.icon_playlist, R.attr.kitPlaylist);
        ICON_ATTRIBUTES.put(R.drawable.icon_queue, R.attr.kitQueue);
        ICON_ATTRIBUTES.put(R.drawable.icon_settings, R.attr.kitSettings);
        ICON_ATTRIBUTES.put(R.drawable.icon_lock, R.attr.kitLock);
        ICON_ATTRIBUTES.put(R.drawable.icon_pin, R.attr.kitPin);
        ICON_ATTRIBUTES.put(R.drawable.icon_add_search, R.attr.kitAddSearch);
        ICON_ATTRIBUTES.put(R.drawable.icon_manage_search, R.attr.kitManageSearch);
        ICON_ATTRIBUTES.put(R.drawable.settings_account, R.attr.kitAccount);
        ICON_ATTRIBUTES.put(R.drawable.settings_language, R.attr.kitLanguage);
        ICON_ATTRIBUTES.put(R.drawable.settings_app, R.attr.kitApp);
        ICON_ATTRIBUTES.put(R.drawable.settings_main_ui, R.attr.kitMainUi);
        ICON_ATTRIBUTES.put(R.drawable.settings_player, R.attr.kitPlayer);
        ICON_ATTRIBUTES.put(R.drawable.settings_afr, R.attr.kitAfr);
        ICON_ATTRIBUTES.put(R.drawable.settings_subtitles, R.attr.kitSubtitles);
        ICON_ATTRIBUTES.put(R.drawable.settings_search, R.attr.kitSearch);
        ICON_ATTRIBUTES.put(R.drawable.settings_backup, R.attr.kitBackup);
        ICON_ATTRIBUTES.put(R.drawable.settings_about, R.attr.kitAbout);
        ICON_ATTRIBUTES.put(R.drawable.settings_messages, R.attr.kitMessages);
        ICON_ATTRIBUTES.put(R.drawable.settings_groups, R.attr.kitGroups);
        ICON_ATTRIBUTES.put(R.drawable.settings_cast, R.attr.kitCast);
        ICON_ATTRIBUTES.put(R.drawable.settings_comics, R.attr.kitComics);
        ICON_ATTRIBUTES.put(R.drawable.settings_courses, R.attr.kitCourses);
        ICON_ATTRIBUTES.put(R.drawable.settings_tickets, R.attr.kitTickets);
        ICON_ATTRIBUTES.put(R.drawable.settings_upload, R.attr.kitUpload);
        ICON_ATTRIBUTES.put(R.drawable.settings_edit, R.attr.kitEdit);
        ICON_ATTRIBUTES.put(R.drawable.desk_palette, R.attr.kitPalette);
    }

    public static int icon(Context context, int original) {
        int attribute = ICON_ATTRIBUTES.get(original);
        if (attribute == 0) return original;
        TypedValue value = new TypedValue();
        return context.getTheme().resolveAttribute(attribute, value, true) && value.resourceId != 0
                ? value.resourceId : original;
    }

    public static void show(Context context) {
        if (!(context instanceof Activity) || ((Activity) context).isFinishing() || ((Activity) context).isDestroyed()) return;
        MainUIData prefs = MainUIData.instance(context);
        ColorScheme active = prefs.getColorScheme();
        ArrayAdapter<ColorScheme> adapter = new ArrayAdapter<ColorScheme>(context, 0, prefs.getColorSchemes()) {
            @Override
            public View getView(int position, View recycled, ViewGroup parent) {
                View row = recycled != null ? recycled : LayoutInflater.from(context).inflate(R.layout.desktop_preview, parent, false);
                ColorScheme scheme = getItem(position);
                Context sample = new ContextThemeWrapper(context, scheme.overlay);
                TextView label = row.findViewById(android.R.id.text1);
                String name = context.getString(scheme.nameResId);
                if (scheme.nameResId == R.string.color_scheme_dark_grey) {
                    name += " · " + context.getString(R.string.desktop_default);
                }
                label.setText(name);
                row.findViewById(android.R.id.icon).setBackground(drawable(sample, R.attr.deskWallpaper));
                row.findViewById(R.id.desk_panel).setBackgroundColor(color(sample, R.attr.deskPanel));
                row.findViewById(R.id.desk_line).setBackgroundColor(color(sample, R.attr.deskFocus));
                ImageView icon = row.findViewById(R.id.desk_symbol);
                icon.setImageResource(DesktopThemes.icon(sample, R.drawable.desk_palette));
                row.findViewById(android.R.id.text2).setVisibility(active == scheme ? View.VISIBLE : View.INVISIBLE);
                return row;
            }
        };
        AlertDialog dialog = new AlertDialog.Builder(context, R.style.SearchShortcutDialog)
                .setTitle(R.string.desktop_themes)
                .setAdapter(adapter, (d, which) -> {
                    ColorScheme selected = adapter.getItem(which);
                    if (active != prefs.getColorScheme() || selected == active) return;
                    prefs.setColorScheme(selected);
                    ((Activity) context).recreate();
                }).show();
        ListView list = dialog.getListView();
        list.setSelector(R.drawable.desktop_selector);
        list.requestFocus();
        list.setSelection(adapter.getPosition(active));
    }
}
