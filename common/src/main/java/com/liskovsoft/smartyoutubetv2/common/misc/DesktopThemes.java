package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.opengl.Matrix;
import android.util.SparseArray;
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

    // Original artwork uses pearl, pink, sky and navy. Map those four inks together
    // so antialiased edges interpolate without losing the transparent pixels.
    private static final SparseArray<ColorMatrixColorFilter> ICON_FILTERS = new SparseArray<>();
    static {
        float[] inverse = new float[16];
        Matrix.invertM(inverse, 0, inks(0xF5F7FF, 0xFF88B0, 0x78DAFF, 0x121B30), 0);
        palette(inverse, R.drawable.mark_pop,    0xFFFAFF, 0xFF9BC7, 0x72E3FF, 0x241643);
        palette(inverse, R.drawable.mark_cinema, 0xFFF5DE, 0xFF8A79, 0xFFD367, 0x24131B);
        palette(inverse, R.drawable.mark_ocean,  0xEAFFFF, 0xFFAC83, 0x53F3DC, 0x03223B);
        palette(inverse, R.drawable.mark_neon,   0xF5EFFF, 0xFF79DF, 0x32FFF5, 0x180933);
        palette(inverse, R.drawable.mark_sakura, 0xFFF7EB, 0xFFA4C3, 0xA2EBD2, 0x490E33);
        palette(inverse, R.drawable.mark_grove,  0xFCFFE6, 0xFFCE62, 0x86F2AE, 0x0C3027);
        palette(inverse, R.drawable.mark_dusk,   0xFFF7DC, 0xFF9979, 0xFFDC77, 0x391525);
        palette(inverse, R.drawable.mark_orbit,  0xFAF5FF, 0xD7AAFF, 0x84DCFF, 0x180D40);
        palette(inverse, R.drawable.mark_paper,  0xFFFFFF, 0xFF8565, 0x6AC9FF, 0x111724);
        palette(inverse, R.drawable.mark_arcade, 0xF3FFE1, 0xFFF04A, 0x48FF93, 0x071E23);
        palette(inverse, R.drawable.mark_gilt,   0xFFF5D7, 0xFFC354, 0x8BDFCB, 0x271808);
        palette(inverse, R.drawable.mark_frost,  0xF5FFFF, 0xC9B5FF, 0x7AEEFF, 0x112D50);
    }

    private static float[] inks(int... colors) {
        float[] columns = new float[16];
        int i = 0;
        for (int color : colors) {
            columns[i++] = Color.red(color);
            columns[i++] = Color.green(color);
            columns[i++] = Color.blue(color);
            columns[i++] = 1;
        }
        return columns;
    }

    private static void palette(float[] inverse, int emblem, int... colors) {
        float[] m = new float[16];
        Matrix.multiplyMM(m, 0, inks(colors), 0, inverse, 0);
        // OpenGL stores columns; Android's color filter takes RGB rows plus unchanged alpha.
        ICON_FILTERS.put(emblem, new ColorMatrixColorFilter(new float[]{
                m[0], m[4], m[8], 0, m[12],
                m[1], m[5], m[9], 0, m[13],
                m[2], m[6], m[10], 0, m[14],
                0, 0, 0, 1, 0
        }));
    }

    public static ColorMatrixColorFilter iconFilter(Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(R.attr.deskEmblem, value, true);
        return ICON_FILTERS.get(value.resourceId);
    }

    public static void decorate(ImageView icon) {
        Context context = icon.getContext();
        Drawable frame = drawable(context, R.attr.deskEmblem);
        icon.setBackground(frame);
        int padding = frame == null ? 0 : icon.getLayoutParams().width / 5;
        icon.setPadding(padding, padding, padding, padding);
        icon.setColorFilter(iconFilter(context));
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
                icon.setColorFilter(iconFilter(sample));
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
