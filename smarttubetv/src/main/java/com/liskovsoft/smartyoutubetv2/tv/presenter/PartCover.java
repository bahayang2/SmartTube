package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import com.liskovsoft.bilibili.BiliItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.DesktopThemes;
import com.liskovsoft.smartyoutubetv2.tv.R;

public final class PartCover extends GradientDrawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String label;

    public static PartCover forVideo(Context context, Video video) {
        String part = BiliItem.partLabel(video.videoId, video.getTitle(), video.getCardImageUrl());
        return part == null ? null : new PartCover(context, part);
    }

    private PartCover(Context context, String label) {
        super(Orientation.TL_BR, new int[]{DesktopThemes.color(context, R.attr.deskHighlight),
                DesktopThemes.color(context, R.attr.deskPanel)});
        this.label = label;
        paint.setColor(DesktopThemes.color(context, R.attr.deskFocus));
        paint.setTypeface(Typeface.DEFAULT_BOLD);
    }

    @Override public void draw(Canvas canvas) {
        super.draw(canvas);
        Rect bounds = getBounds();
        float size = bounds.height() * .36f;
        paint.setTextSize(size);
        float width = paint.measureText(label);
        float available = bounds.width() * .68f;
        if (width > available) paint.setTextSize(size * available / width);
        canvas.drawText(label, bounds.left + (bounds.width() - paint.measureText(label)) / 2,
                bounds.top + (bounds.height() - paint.ascent() - paint.descent()) / 2, paint);
    }
}
