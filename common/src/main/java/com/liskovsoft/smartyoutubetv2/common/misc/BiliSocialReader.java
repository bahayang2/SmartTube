package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.Html;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.liskovsoft.bilibili.BiliSocialFeed;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

/** One D-pad scroll owner. Keep only visible pictures decoded. */
final class BiliSocialReader {
    private final Activity activity;
    private final AlertDialog.Builder builder;
    private final ScrollView scroll;
    private final LinearLayout column;
    private final List<Picture> pictures = new ArrayList<>();
    private final int gap;
    private Runnable action, forward;
    private boolean closed;

    BiliSocialReader(Activity activity) {
        this.activity = activity;
        gap = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        scroll = new ScrollView(activity);
        scroll.setFocusable(true);
        scroll.setScrollbarFadingEnabled(false);
        column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(3 * gap, gap, 3 * gap, gap);
        scroll.addView(column);
        builder = new AlertDialog.Builder(activity).setView(scroll).setNegativeButton("返回", null);
    }

    void text(String text) {
        paragraph(text, false);
    }

    void html(String text) {
        paragraph(Html.fromHtml(text, Html.FROM_HTML_MODE_COMPACT).toString().trim(), false);
    }

    void heading(String text) {
        paragraph(text, true);
    }

    private void paragraph(String text, boolean heading) {
        if (text.isEmpty()) return;
        TextView view = new TextView(builder.getContext());
        view.setTextSize(heading ? 23 : 18);
        if (heading) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setLineSpacing(0, 1.2f);
        view.setPadding(0, heading ? 2 * gap : gap, 0, gap);
        view.setText(text);
        column.addView(view);
    }

    void image(String url) {
        if (url.isEmpty()) return;
        Picture picture = new Picture(url);
        pictures.add(picture);
        column.addView(picture.frame, -1, activity.getResources().getDisplayMetrics().heightPixels / 2);
    }

    void action(String label, Runnable callback) {
        builder.setPositiveButton(label, null);
        action = callback;
    }

    void forward(Runnable callback) {
        builder.setNeutralButton("轉發", null);
        forward = callback;
    }

    void show(String title, boolean bottom) {
        AlertDialog dialog = BiliSocial.open(builder.setTitle(title));
        if (action != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> action.run());
        if (forward != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> forward.run());
        dialog.setOnDismissListener(d -> {
            closed = true;
            for (Picture picture : pictures) picture.clear();
        });
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> update());
        scroll.requestFocus();
        scroll.post(() -> {
            if (bottom) scroll.scrollTo(0, column.getHeight());
            update();
        });
    }

    private void update() {
        if (closed || activity.isDestroyed() || activity.isFinishing()) return;
        Rect visible = new Rect();
        for (Picture picture : pictures) {
            if (picture.frame.getLocalVisibleRect(visible)) picture.load();
            else picture.clear();
        }
    }

    private final class Picture {
        final FrameLayout frame = new FrameLayout(activity);
        final ImageView image = new ImageView(activity);
        final TextView status = new TextView(builder.getContext());
        final String url;
        Disposable request;

        Picture(String url) {
            this.url = url;
            image.setContentDescription("圖片 " + (pictures.size() + 1));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            status.setGravity(Gravity.CENTER);
            frame.setPadding(0, gap, 0, gap);
            frame.addView(image);
            frame.addView(status);
        }

        void load() {
            if (request != null) return;
            status.setText("正在載入圖片…");
            request = Single.fromCallable(() -> BiliSocialFeed.picture(url))
                    .subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(bitmap -> {
                        status.setText("");
                        image.setImageBitmap(bitmap);
                    }, error -> status.setText("無法顯示圖片"));
        }

        void clear() {
            if (request == null) return;
            request.dispose();
            request = null;
            image.setImageDrawable(null);
        }
    }
}
