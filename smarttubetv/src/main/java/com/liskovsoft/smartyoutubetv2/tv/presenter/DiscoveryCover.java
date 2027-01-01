package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.DiscoveryArtwork;

import static com.liskovsoft.smartyoutubetv2.common.misc.DiscoveryArtwork.*;

public final class DiscoveryCover extends GradientDrawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiscoveryArtwork art;

    public static DiscoveryCover forFolder(Video video) {
        if (video.videoId != null) return null;
        DiscoveryArtwork art = DiscoveryArtwork.forFolder(video.playlistId, video.getTitle(), video.getGroupTitle());
        return art == null ? null : new DiscoveryCover(art);
    }

    private DiscoveryCover(DiscoveryArtwork art) {
        super(Orientation.TL_BR, new int[]{art.startColor, art.endColor});
        this.art = art;
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setStrokeWidth(1);
        paint.setTextSize(TITLE);
        float width = paint.measureText(art.label);
        if (width > LABEL_WIDTH) paint.setTextSize(TITLE * LABEL_WIDTH / width);
    }

    @Override
    public void draw(Canvas canvas) {
        super.draw(canvas);
        Rect bounds = getBounds();
        canvas.save();
        canvas.clipRect(bounds);
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / (float) WIDTH, bounds.height() / (float) HEIGHT);
        art.drawIcon(new Shapes() {
            @Override public void circle(int color, float x, float y, float radius, boolean outline) {
                paint.setColor(color);
                paint.setStyle(outline ? Paint.Style.STROKE : Paint.Style.FILL);
                canvas.drawCircle(x, y, radius, paint);
            }

            @Override public void roundRect(int color, float x, float y, float width, float height, float radius) {
                paint.setColor(color);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint);
            }
        });
        paint.setColor(Color.WHITE);
        canvas.drawText(art.label, INSET, HEIGHT / 2f - (paint.ascent() + paint.descent()) / 2, paint);
        canvas.restore();
    }
}
