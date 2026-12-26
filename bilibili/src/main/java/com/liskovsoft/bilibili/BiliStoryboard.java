package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard;

import org.json.JSONArray;
import org.json.JSONObject;

/** Bilibili videoshot sheets are row-major, with a variable interval between frames. */
public final class BiliStoryboard implements MediaItemStoryboard, MediaItemStoryboard.Size {
    private final int columns;
    private final int rows;
    private final int width;
    private final int height;
    private final String[] urls;
    private final long[] positions;

    static BiliStoryboard load(String id) {
        if (id == null || !id.startsWith("BV")) return null;
        BiliVideoDetails video = BiliVideoDetails.load(id);
        JSONObject data = BiliHttp.get(BiliVideoDetails.API + "player/videoshot?bvid=" + video.bvid
                + "&cid=" + video.cid + "&index=1").optJSONObject("data");
        return parse(data);
    }

    static BiliStoryboard parse(JSONObject data) {
        if (data == null) return null;
        JSONArray images = data.optJSONArray("image");
        JSONArray index = data.optJSONArray("index");
        if (images == null || images.length() == 0 || index == null || index.length() == 0) return null;
        return new BiliStoryboard(data, images, index);
    }

    private BiliStoryboard(JSONObject data, JSONArray images, JSONArray index) {
        columns = data.optInt("img_x_len");
        rows = data.optInt("img_y_len");
        width = data.optInt("img_x_size");
        height = data.optInt("img_y_size");
        if (columns <= 0 || rows <= 0 || width <= 0 || height <= 0
                || (long) columns * rows > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("預覽圖尺寸無效");
        }

        // videoshot prefixes the first 0-second frame with an extra zero.
        int offset = index.optLong(0, -1) == 0 && index.optLong(1, -1) == 0 ? 1 : 0;
        int count = index.length() - offset;
        if (count > (long) columns * rows * images.length()) {
            throw new IllegalArgumentException("預覽圖數量不足");
        }
        positions = new long[count];
        for (int i = 0; i < count; i++) {
            long seconds = index.optLong(i + offset, -1);
            if (seconds < 0 || seconds > Long.MAX_VALUE / 1000 || (i > 0 && seconds * 1000 <= positions[i - 1])) {
                throw new IllegalArgumentException("預覽圖時間索引無效");
            }
            positions[i] = seconds * 1000;
        }
        urls = new String[images.length()];
        for (int i = 0; i < urls.length; i++) {
            String url = images.optString(i);
            url = url.startsWith("//") ? "https:" + url : url.replaceFirst("^http:", "https:");
            urls[i] = BiliHttp.validate(url, false).toString();
        }
    }

    public long[] getSeekPositions() { return positions.clone(); }
    public int sheet(int frame) { return frame / (columns * rows); }
    public int column(int frame) { return frame % columns; }
    public int row(int frame) { return frame / columns % rows; }

    @Override public String getGroupUrl(int sheet) { return sheet >= 0 && sheet < urls.length ? urls[sheet] : null; }
    @Override public Size getGroupSize() { return this; }
    @Override public int getWidth() { return width; }
    @Override public int getHeight() { return height; }
    @Override public int getColCount() { return columns; }
    @Override public int getRowCount() { return rows; }
    @Override public int getStartNum() { return 0; }
    // No fixed period: callers must use the actual seek positions.
    @Override public int getDurationEachMS() { return 0; }
    @Override public int getGroupDurationMS() { return 0; }
}
