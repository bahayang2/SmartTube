package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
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

    public static void decorate(ImageView icon) {
        Context context = icon.getContext();
        Drawable frame = drawable(context, R.attr.deskEmblem);
        icon.setBackground(frame);
        int padding = frame == null ? 0 : icon.getLayoutParams().width / 5;
        icon.setPadding(padding, padding, padding, padding);
        icon.setColorFilter(frame == null ? color(context, R.attr.deskInk) : Color.WHITE);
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
                icon.setBackground(drawable(sample, R.attr.deskEmblem));
                icon.setColorFilter(icon.getBackground() == null ? color(sample, R.attr.deskInk) : Color.WHITE);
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
