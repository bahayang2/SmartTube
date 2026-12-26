package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;

import io.reactivex.Observable;

public final class Danmaku implements ChatItem {
    public final long timeMs;
    public final int mode;
    public final int color;
    public final String text;
    private final String author;

    Danmaku(long timeMs, int mode, int color, String text, String author) {
        this.timeMs = timeMs;
        this.mode = mode;
        this.color = color & 0xffffff;
        this.text = text.replace('\n', ' ').replace('\r', ' ').trim();
        this.author = author;
    }

    public static boolean supports(String id) {
        return id != null && id.matches("live:[1-9][0-9]{0,17}|BV[A-Za-z0-9]{10}(:[1-9][0-9]{0,17})?");
    }

    public static Observable<Danmaku> watchLive(String id) {
        return DanmakuLive.watch(id);
    }

    @Override public String getId() { return timeMs + ":" + author + ":" + text; }
    @Override public String getMessage() { return text; }
    @Override public String getAuthorName() { return author; }
    @Override public String getAuthorPhoto() { return null; }
}
