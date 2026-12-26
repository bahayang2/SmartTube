package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.CommentsService;
import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.sharedutils.rx.RxHelper;

import io.reactivex.Observable;

public final class BiliCommentsService implements CommentsService {
    public BiliCommentsService() {}

    public static String message(String input) {
        String text = input == null ? "" : input.trim();
        if (text.matches("[\\s\\p{Z}\\p{Cf}]*") || text.length() > 1000 || text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("請輸入 1 到 1000 字的留言");
        }
        return text;
    }

    static String commentForm(String key, String selectedKey, String input) {
        BiliCommentPage.Key thread = new BiliCommentPage.Key(key);
        if (selectedKey == null && !thread.aid.equals(key)) throw new IllegalArgumentException("請指定回覆對象");
        String target = selectedKey == null ? "" : thread.replyTarget(selectedKey);
        return "type=1&plat=1&oid=" + thread.aid + target + "&gaia_source=main_web&message=" + BiliHttp.encode(message(input));
    }

    @Override public Observable<CommentGroup> getCommentsObserve(String key) {
        return RxHelper.fromCallable(() -> BiliCommentPage.load(key));
    }

    @Override public Observable<Void> toggleLikeObserve(String key) {
        try {
            BiliActions action = new BiliActions();
            return RxHelper.fromRunnable(() -> action.toggleCommentLike(key));
        } catch (IllegalStateException guest) {
            return Observable.error(guest);
        }
    }

    @Override public Observable<Void> toggleDislikeObserve(String key) {
        return Observable.error(new UnsupportedOperationException("不支援評論倒讚"));
    }
}
