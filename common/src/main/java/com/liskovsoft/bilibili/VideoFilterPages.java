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
    private final Set<String> searchCursors = new HashSet<>();

    public VideoFilterPages(Context context, Function<MediaGroup, Observable<MediaGroup>> next) {
        filters = new VideoFilters(context);
        this.next = next;
    }

    public Observable<List<MediaGroup>> rows(List<MediaGroup> groups) {
        return Observable.fromIterable(groups).concatMap(this::page).toList().toObservable();
    }

    public Observable<MediaGroup> page(MediaGroup group) {
        if (!filters.enabled() && group.getType() != MediaGroup.TYPE_SEARCH) return Observable.just(group);
        Set<String> cursors = new HashSet<>();
        Observable<MediaGroup> result = collect(group, new ArrayList<>(), cursors);
        if (group.getType() != MediaGroup.TYPE_SEARCH) return result;
        // Record only completed batches so a failed request can replay its intermediate pages.
        return result.doOnNext(page -> {
            searchCursors.addAll(cursors);
            if (page.getNextPageKey() != null) searchCursors.add(page.getNextPageKey());
        });
    }

    private Observable<MediaGroup> collect(MediaGroup group, List<MediaItem> visible, Set<String> cursors) {
        if (!(group instanceof BiliGroup)) return Observable.just(group);
        int before = visible.size();
        for (MediaItem item : group.getMediaItems()) {
            if (!filters.hides(item)) visible.add(item);
        }
        String key = group.getNextPageKey();
        boolean search = group.getType() == MediaGroup.TYPE_SEARCH;
        boolean more = key != null && !cursors.contains(key)
                && (!search || !key.trim().isEmpty() && !searchCursors.contains(key));
        if ((cursors.isEmpty() || search && before == 0) && visible.size() == group.getMediaItems().size()
                && (key == null || more && (!search || !visible.isEmpty())))
            return Observable.just(group);

        // Browse already fills short rows. Search needs enough cards to trigger scrolling.
        boolean shortPage = visible.size() == before || search && filters.enabled() && visible.size() < 13;
        if (more && shortPage && cursors.size() < 4) {
            cursors.add(key);
            return next.apply(group).concatMap(page -> collect(page, visible, cursors))
                    .defaultIfEmpty(copy((BiliGroup) group, visible, false));
        }
        return Observable.just(copy((BiliGroup) group, visible, more && (search || !visible.isEmpty())));
    }

    private static BiliGroup copy(BiliGroup source, List<MediaItem> visible, boolean keepNext) {
        BiliGroup result = new BiliGroup(source.getType(), source.getTitle(), visible).reload(source.getReloadPageKey());
        return keepNext ? result.more(source.getNextPageKey(), source::nextPage) : result;
    }
}
