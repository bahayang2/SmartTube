package com.liskovsoft.bilibili;

import android.content.Context;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoFilters;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import io.reactivex.Observable;

public final class VideoFilterPages {
    private final VideoFilters filters;
    private final Function<MediaGroup, Observable<MediaGroup>> next;

    public VideoFilterPages(Context context, Function<MediaGroup, Observable<MediaGroup>> next) {
        filters = new VideoFilters(context);
        this.next = next;
    }

    public Observable<List<MediaGroup>> rows(List<MediaGroup> groups) {
        if (!filters.enabled()) return Observable.just(groups);
        return Observable.fromIterable(groups).concatMap(this::page).toList().toObservable();
    }

    public Observable<MediaGroup> page(MediaGroup group) {
        if (!filters.enabled()) return Observable.just(group);
        return collect(group, new ArrayList<>(), new HashSet<>());
    }

    private Observable<MediaGroup> collect(MediaGroup group, List<MediaItem> visible, Set<String> cursors) {
        if (!(group instanceof BiliGroup)) return Observable.just(group);
        int before = visible.size();
        for (MediaItem item : group.getMediaItems()) {
            if (!filters.hides(item)) visible.add(item);
        }
        if (cursors.isEmpty() && visible.size() == group.getMediaItems().size()) return Observable.just(group);

        // Browse already fills short rows. Search needs enough cards to trigger scrolling.
        String key = group.getNextPageKey();
        boolean more = key != null && !cursors.contains(key);
        boolean shortPage = visible.size() == before || group.getType() == MediaGroup.TYPE_SEARCH && visible.size() < 13;
        if (more && shortPage && cursors.size() < 4) {
            cursors.add(key);
            return next.apply(group).concatMap(page -> collect(page, visible, cursors))
                    .defaultIfEmpty(copy((BiliGroup) group, visible, false));
        }
        return Observable.just(copy((BiliGroup) group, visible, more && !visible.isEmpty()));
    }

    private static BiliGroup copy(BiliGroup source, List<MediaItem> visible, boolean keepNext) {
        BiliGroup result = new BiliGroup(source.getType(), source.getTitle(), visible).reload(source.getReloadPageKey());
        return keepNext ? result.more(source.getNextPageKey(), source::nextPage) : result;
    }
}
