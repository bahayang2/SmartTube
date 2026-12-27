package com.liskovsoft.smartyoutubetv2.tv.presenter;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

/** A 200 × 110 TV card, drawn directly into the image bounds. */
public final class DiscoveryCover extends GradientDrawable {
    private static final int[] OCEAN = {0xff102747, 0xff007f99};
    private static final int[] BERRY = {0xff401937, 0xffc13665};
    private static final int[] IRIS = {0xff211c50, 0xff6354c4};
    private static final int[] SUNSET = {0xff492336, 0xffc45632};
    private static final int[] FOREST = {0xff103039, 0xff008568};
    private static final int[] SKY = {0xff142954, 0xff2672cc};
    private static final int GOLD = 0xffffce68;
    private static final int MINT = 0xff86fff0;
    private static final int HALO = 0x20ffffff;
    private static final int WIDTH = 200, HEIGHT = 110, INSET = 16, TITLE = 26;
    private static final int ORBIT_X = WIDTH - 44, ORBIT_Y = HEIGHT / 2;
    private static final int RADIUS = 32, GAP = 2, TILE = 12;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String label;
    private final boolean ranking;
    private final int angle;

    public static DiscoveryCover forFolder(Video video) {
        String id = video.playlistId;
        if (video.videoId != null || id == null || video.getTitle() == null) return null;
        boolean ranking = id.startsWith("discovery:rank:");
        if (!ranking && !id.startsWith("discovery:region:")) return null;
        return new DiscoveryCover(video.getTitle(), video.getGroupTitle(), ranking, id.hashCode());
    }

    private static int[] palette(String group) {
        if (group == null) return SKY;
        switch (group) {
            case "知識與科技":
            case "知識與生活排行": return OCEAN;
            case "創作與娛樂":
            case "創作與娛樂排行": return BERRY;
            case "番劇與影劇":
            case "全站與影劇排行": return IRIS;
            case "生活與興趣": return SUNSET;
            case "運動與戶外": return FOREST;
            default: return SKY;
        }
    }

    private DiscoveryCover(String title, String group, boolean ranking, int seed) {
        super(Orientation.TL_BR, palette(group));
        this.ranking = ranking;
        label = title.replace("（AI）", "");
        // Keep the satellite above or below the title and away from the cropped edge.
        angle = (seed < 0 ? -1 : 1) * (36 + Math.abs(seed % 108));
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(TITLE);
        float available = ORBIT_X - RADIUS - INSET;
        if (paint.measureText(label) > available) {
            paint.setTextSize(TITLE * available / paint.measureText(label));
        }
    }

    @Override
    public void draw(Canvas canvas) {
        super.draw(canvas);
        Rect bounds = getBounds();
        canvas.save();
        canvas.clipRect(bounds);
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / (float) WIDTH, bounds.height() / (float) HEIGHT);
        canvas.save();
        canvas.translate(ORBIT_X, ORBIT_Y);
        paint.setColor(HALO);
        canvas.drawCircle(0, 0, RADIUS, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        canvas.drawCircle(0, 0, RADIUS + TILE, paint);
        canvas.drawCircle(0, 0, RADIUS + TILE * 2, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        if (ranking) {
            bar(canvas, -TILE, 0);
            bar(canvas, TILE, GAP * 2);
            paint.setColor(GOLD);
            bar(canvas, 0, -TILE);
        } else {
            tile(canvas, -TILE - GAP, -TILE - GAP);
            tile(canvas, -TILE - GAP, GAP);
            tile(canvas, GAP, GAP);
            paint.setColor(MINT);
            canvas.drawCircle(TILE / 2 + GAP, -TILE / 2 - GAP, TILE / 2, paint);
        }
        canvas.rotate(angle);
        canvas.drawCircle(RADIUS + TILE, 0, GAP * 2, paint);
        canvas.restore();
        paint.setColor(Color.WHITE);
        canvas.drawText(label, INSET, ORBIT_Y - (paint.ascent() + paint.descent()) / 2, paint);
        canvas.restore();
    }

    private void tile(Canvas canvas, int x, int y) {
        canvas.drawRoundRect(x, y, x + TILE, y + TILE, GAP, GAP, paint);
    }

    private void bar(Canvas canvas, int x, int top) {
        int halfWidth = TILE / 2 - GAP;
        canvas.drawRoundRect(x - halfWidth, top, x + halfWidth, TILE, GAP, GAP, paint);
    }
}
