package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;

import java.util.List;

/** Keep the source row and its continuation, including gaps left by unavailable videos. */
final class BiliPlaylistContext implements PlaylistInfo {
    private final BiliGroup group;
    private final int position;

    static String videoId(BiliGroup group, int index) {
        for (MediaItem item : group.getMediaItems()) {
            if (index < 0 || item.getPlaylistIndex() == index) return item.getVideoId();
        }
        throw new IllegalStateException("清單中找不到指定影片");
    }

    static BiliPlaylistContext find(BiliGroup group, String id) {
        List<MediaItem> items = group.getMediaItems();
        String bvid = BiliVideoDetails.bvid(id);
        for (int i = 0; i < items.size(); i++) {
            if (bvid.equals(items.get(i).getVideoId())) return new BiliPlaylistContext(group, i);
        }
        return null;
    }

    private BiliPlaylistContext(BiliGroup group, int position) {
        this.group = group;
        this.position = position;
    }

    MediaItem next() {
        List<MediaItem> items = group.getMediaItems();
        if (position + 1 < items.size()) return items.get(position + 1);
        if (group.getNextPageKey() == null) return null;
        BiliGroup page = BiliContentService.visible(group.nextPage());
        return page == null || page.isEmpty() ? null : page.getMediaItems().get(0);
    }

    @Override public String getTitle() { return group.getTitle(); }
    @Override public String getPlaylistId() { return group.getReloadPageKey(); }
    @Override public boolean isSelected() { return true; }
    @Override public int getCurrentIndex() { return group.getMediaItems().get(position).getPlaylistIndex(); }
    @Override public int getSize() {
        // A nonnegative size enables random access in VideoLoaderController.
        List<MediaItem> items = group.getMediaItems();
        int last = items.get(items.size() - 1).getPlaylistIndex();
        return group.getNextPageKey() == null && last == items.size() - 1 ? items.size() : -1;
    }
}
