package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.CommentsService;
import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.sharedutils.rx.RxHelper;

import io.reactivex.Observable;

public final class BiliCommentsService implements CommentsService {
    public BiliCommentsService() {}

    @Override public Observable<CommentGroup> getCommentsObserve(String key) {
        return RxHelper.fromCallable(() -> BiliCommentPage.load(key));
    }

    @Override public Observable<Void> toggleLikeObserve(String key) {
        return RxHelper.fromRunnable(() -> new BiliActions().toggleCommentLike(key));
    }

    @Override public Observable<Void> toggleDislikeObserve(String key) {
        return Observable.error(new UnsupportedOperationException("不支援評論倒讚"));
    }
}
