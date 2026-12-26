package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

public final class BiliGroup implements MediaGroup {
    private final int type;
    private final String title;
    private final List<MediaItem> items;
    private String reloadKey, nextKey;
    private Supplier<BiliGroup> next;

    public BiliGroup(int type, String title, List<MediaItem> items) {
        this.type = type;
        this.title = title;
        this.items = items == null ? Collections.emptyList() : new ArrayList<>(items);
    }

    BiliGroup reload(String key) {
        reloadKey = key;
        return this;
    }

    // Only the presence of the token is used by SmartTube. Keep the actual
    // cursor, search terms and account guard in this page's own continuation.
    BiliGroup more(String token, Supplier<BiliGroup> loader) {
        nextKey = token;
        next = loader;
        return this;
    }

    BiliGroup nextPage() {
        return next == null ? null : next.get();
    }

    @Override public int getType() { return type; }
    @Override public List<MediaItem> getMediaItems() { return items; }
    @Override public String getTitle() { return title; }
    @Override public String getChannelId() {
        return reloadKey != null && reloadKey.startsWith("channel:") ? reloadKey.substring(8) : null;
    }
    @Override public String getChannelUrl() {
        return getChannelId() == null ? null : "https://space.bilibili.com/" + getChannelId();
    }
    @Override public String getParams() { return null; }
    @Override public String getReloadPageKey() { return reloadKey; }
    @Override public String getNextPageKey() { return nextKey; }
    @Override public boolean isEmpty() { return items.isEmpty(); }
}
