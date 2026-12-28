package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;

import java.util.List;

public final class DisplayLayoutDialog {
    public static void show(Context context) {
        if (!(context instanceof Activity) || ((Activity) context).isFinishing() || ((Activity) context).isDestroyed()) return;
        MainUIData prefs = MainUIData.instance(context);
        int revision = prefs.getLayoutRevision();
        DisplayLayout draft = new DisplayLayout(prefs.getTextPercent(), prefs.getVideoColumns());
        draft.lines = prefs.getCardTitleLinesNum();
        draft.zoom = prefs.getFocusPercent();
        draft.dim = prefs.isWatchedDimEnabled();
        draft.info = prefs.isFocusInfoEnabled();
        View panel = LayoutInflater.from(context).inflate(R.layout.display_layout, null);
        TextView mode = panel.findViewById(R.id.layout_mode);
        TextView text = panel.findViewById(R.id.layout_text);
        TextView columns = panel.findViewById(R.id.layout_columns);
        TextView lines = panel.findViewById(R.id.layout_lines);
        TextView zoom = panel.findViewById(R.id.layout_zoom);
        TextView dim = panel.findViewById(R.id.layout_dim);
        TextView info = panel.findViewById(R.id.layout_info);
        TextView sample = panel.findViewById(R.id.layout_sample);
        TextView author = panel.findViewById(R.id.layout_author);
        ImageView cover = panel.findViewById(R.id.layout_cover);
        List<Video> videos = BrowsePresenter.instance(context).getLayoutSamples();
        if (!videos.isEmpty()) {
            Video first = videos.get(0);
            sample.setText(first.getTitle());
            author.setText(first.getAuthor());
            if (!first.isLive && !first.isLiveEnd) {
                String published = PublicationTime.format(first.publishedDate);
                if (published != null) author.append((author.length() == 0 ? "" : "\n") + published);
            }
            Glide.with(context).load(first.getCardImageUrl()).error(R.drawable.icon_series).into(cover);
        } else {
            cover.setImageResource(R.drawable.icon_series);
        }
        LinearLayout strip = panel.findViewById(R.id.layout_strip);
        String[] modes = context.getResources().getStringArray(R.array.display_modes);
        float density = context.getResources().getDisplayMetrics().density;
        int height = context.getResources().getDisplayMetrics().heightPixels;
        View controls = panel.findViewById(R.id.layout_controls);
        boolean stacked = context.getResources().getConfiguration().screenWidthDp < 600 && height > 530 * density;
        if (stacked) {
            LinearLayout root = (LinearLayout) panel;
            root.setOrientation(LinearLayout.VERTICAL);
            root.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(Math.min(height * 0.29f, 224 * density))));
            controls.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(Math.min(height * 0.38f, 308 * density))));
        } else {
            controls.getLayoutParams().height = Math.min(Math.round(308 * density), Math.round(height * 0.58f));
        }
        float scale = prefs.getUIScale();
        int auto = Math.max(1, (int) ((960 / scale - 96) / (200 * prefs.getVideoGridScale() + 15)));
        Runnable render = () -> {
            mode.setText("‹   " + modes[draft.mode()] + "   ›");
            text.setText("‹   " + context.getString(R.string.layout_text) + "   " + draft.percent + "%   ›");
            String count = draft.columns == 0 ? context.getString(R.string.layout_auto) : String.valueOf(draft.columns);
            columns.setText("‹   " + context.getString(R.string.layout_columns) + "   " + count + "   ›");
            lines.setText("‹   " + context.getString(R.string.layout_lines) + "   " + draft.lines + "   ›");
            zoom.setText("‹   " + context.getString(R.string.layout_zoom) + "   " + draft.zoom + "%   ›");
            dim.setText(toggle(context, R.string.layout_dim, draft.dim));
            info.setText(toggle(context, R.string.layout_info, draft.info));
            sample.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * density * draft.percent / 100);
            author.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12 * density * draft.percent / 100);
            int previewHeight = stacked ? ((View) cover.getParent()).getLayoutParams().height : controls.getLayoutParams().height;
            int available = previewHeight - Math.round(110 * density) - 2 * author.getLineHeight();
            sample.setMaxLines(Math.max(1, Math.min(draft.lines, available / sample.getLineHeight())));
            strip.setVisibility(available < sample.getLineHeight() && stacked ? View.GONE : View.VISIBLE);
            int size = draft.columns == 0 ? auto : draft.columns;
            while (strip.getChildCount() > size) {
                ImageView last = (ImageView) strip.getChildAt(strip.getChildCount() - 1);
                Glide.with(context).clear(last);
                strip.removeView(last);
            }
            while (strip.getChildCount() < size) {
                int i = strip.getChildCount();
                ImageView icon = new ImageView(context);
                icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                if (i < videos.size()) {
                    Glide.with(context).load(videos.get(i).getCardImageUrl()).into(icon);
                }
                icon.setBackgroundColor(i == 0 ? 0xff634465 : 0xff263754);
                int gap = Math.round(2 * density);
                icon.setPadding(gap, gap, gap, gap);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 0, 1);
                params.setMargins(gap, 0, gap, 0);
                strip.addView(icon, params);
            }
            for (int i = 0; i < size; i++) {
                View thumb = strip.getChildAt(i);
                thumb.getLayoutParams().height = Math.round(Math.min(40f, 160f / size) * density);
                thumb.setAlpha(draft.dim && i > 0 && i < videos.size() && videos.get(i).percentWatched >= 90 ? 0.5f : 1f);
            }
            strip.requestLayout();
            View first = strip.getChildAt(0);
            first.setScaleX(draft.zoom / 100f);
            first.setScaleY(draft.zoom / 100f);
            first.setTranslationZ(density);
        };
        bind(mode, draft::stepMode, render);
        bind(text, draft::stepText, render);
        bind(columns, draft::stepColumns, render);
        bind(lines, direction -> draft.lines = Math.max(1, Math.min(4, draft.lines + direction)), render);
        bind(zoom, direction -> draft.zoom = Math.max(100, Math.min(130, draft.zoom + 5 * direction)), render);
        bind(dim, direction -> draft.dim = !draft.dim, render);
        bind(info, direction -> draft.info = !draft.info, render);
        render.run();
        AlertDialog layout = new AlertDialog.Builder(context, R.style.SearchShortcutDialog)
                .setTitle(R.string.display_layout)
                .setView(panel)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.layout_apply, (dialog, which) -> {
                    if (revision != prefs.getLayoutRevision()) return;
                    if (draft.percent == prefs.getTextPercent() && draft.columns == prefs.getVideoColumns()
                            && draft.lines == prefs.getCardTitleLinesNum() && draft.zoom == prefs.getFocusPercent()
                            && draft.dim == prefs.isWatchedDimEnabled() && draft.info == prefs.isFocusInfoEnabled()) return;
                    prefs.setDisplayLayout(draft.percent, draft.columns, draft.lines, draft.zoom, draft.dim, draft.info);
                    ((Activity) context).recreate();
                }).show();
        layout.getWindow().setLayout(Math.round(context.getResources().getDisplayMetrics().widthPixels * 0.87f),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        mode.requestFocus();
    }

    private static String toggle(Context context, int name, boolean enabled) {
        return "‹   " + context.getString(name) + "   " + context.getString(enabled ? R.string.layout_on : R.string.layout_off) + "   ›";
    }

    private interface Step {
        void change(int direction);
    }

    private static void bind(View row, Step step, Runnable render) {
        // Let the button handle scrolling, cancellation and accessibility clicks.
        row.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                v.setTag(event.getX() < v.getWidth() / 2f ? -1 : 1);
            } else {
                v.setTag(null);
            }
            return false;
        });
        row.setOnClickListener(v -> {
            step.change(Integer.valueOf(-1).equals(v.getTag()) ? -1 : 1);
            v.setTag(null);
            render.run();
        });
        row.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                step.change(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                render.run();
            }
            return true;
        });
    }
}
