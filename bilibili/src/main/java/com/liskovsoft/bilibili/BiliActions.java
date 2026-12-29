package com.liskovsoft.bilibili;

import org.json.JSONObject;
import com.liskovsoft.sharedutils.rx.RxHelper;
import java.util.function.Consumer;
import io.reactivex.Observable;

import static com.liskovsoft.bilibili.BiliVideoDetails.API;

/** Bound to one operation, never retained on the service singleton. */
final class BiliActions {
    private final BiliSession login;
    final String mid;
    final String csrf;

    BiliActions() {
        this(BiliSignInService.instance().currentSession());
    }

    BiliActions(BiliSession login) {
        this.login = login;
        if (login == null || !BiliItem.numeric(login.mid) || login.cookie.isEmpty())
            throw new IllegalStateException("請先登入 Bilibili");
        mid = login.mid;
        csrf = login.csrf;
    }

    static Observable<Void> observe(Consumer<BiliActions> operation) {
        return observe(BiliSignInService.instance().currentSession(), operation);
    }

    static Observable<Void> observe(BiliSession login, Consumer<BiliActions> operation) {
        if (login == null) return Observable.error(new IllegalStateException("請先登入 Bilibili"));
        return RxHelper.fromRunnable(() -> {
            BiliActions action = new BiliActions(login);
            action.checkSession();
            operation.accept(action);
        });
    }

    void checkSession() {
        if (login != BiliSignInService.instance().currentSession() || Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("操作已取消或登入狀態已變更");
        }
    }

    String checkedCookie() {
        checkSession();
        if (csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
        return login.cookie;
    }

    JSONObject post(String path, String form) {
        return BiliHttp.post(API + path, form + "&csrf=" + BiliHttp.encode(csrf), this);
    }

    void like(String id, boolean like) {
        if (id != null && id.startsWith("ep:")) throw new IllegalArgumentException("番劇不支援此操作");
        post("web-interface/archive/like", "bvid=" + BiliVideoDetails.bvid(id) + "&like=" + (like ? 1 : 2));
    }

    void history(String id, float seconds) {
        if (id != null && id.startsWith("ep:")) return;
        post("v2/history/report", historyForm(BiliVideoDetails.load(id), seconds));
    }

    void markWatched(String id) {
        if (!BiliItem.isArchive(id)) throw new IllegalArgumentException("僅限一般影片");
        checkSession();
        post("v2/history/report", progressForm(BiliVideoDetails.load(id), -1));
    }

    void enableHistory(boolean enable) {
        post("v2/history/shadow/set", "switch=" + !enable);
    }

    void clearHistory() {
        post("v2/history/clear", "business=archive");
    }

    static String historyForm(BiliVideoDetails video, float seconds) {
        if (!Float.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("播放進度無效");
        int progress = video.seconds > 0 && seconds >= video.seconds ? -1 : (int) seconds;
        return progressForm(video, progress);
    }

    static String progressForm(BiliVideoDetails video, int progress) {
        return "aid=" + video.aid + "&cid=" + video.cid + "&progress=" + progress + "&platform=android";
    }

    // SmartTube reuses the same nested key after a toggle, so don't encode a stale like state in it.
    void toggleCommentLike(String value) {
        BiliCommentPage.Key key = new BiliCommentPage.Key(value);
        if (key.reply == null) throw new IllegalArgumentException("未指定評論");
        String target = "type=1&oid=" + key.aid + "&rpid=" + key.reply;
        JSONObject data = BiliHttp.get(API + "v2/reply/info?" + target).optJSONObject("data");
        JSONObject reply = data == null ? null : data.optJSONObject("reply");
        if (reply == null) reply = data;
        post("v2/reply/action", target + "&action=" + commentAction(key, reply));
    }

    static int commentAction(BiliCommentPage.Key key, JSONObject reply) {
        if (reply == null || !key.aid.equals(reply.optString("oid")) ||
                !key.reply.equals(BiliItem.text(reply, "rpid_str", "rpid")) || reply.optInt("action", -1) < 0) {
            throw new IllegalStateException("無法確認評論狀態");
        }
        return reply.optInt("action") == 1 ? 0 : 1;
    }

    static int relation(String target, JSONObject data) {
        if (data == null) return -1;
        int attr = data.optInt("attribute", -1);
        String returned = data.optString("mid");
        if (target.equals(returned)) return attr;
        // An author without a relationship can come back as an all-zero record.
        return "0".equals(returned) && attr == 0 && data.optInt("special", -1) == 0
                && data.optLong("mtime", -1) == 0 && data.isNull("tag") ? 0 : -1;
    }

    static boolean following(String target, JSONObject data) {
        int attr = relation(target, data);
        return attr == 2 || attr == 6;
    }

    void follow(String target, boolean follow) {
        if (target != null && target.startsWith("pgc:")) {
            checkSession();
            BiliSeries.follow(target, follow, this);
            return;
        }
        if (!BiliItem.numeric(target) || mid.equals(target)) throw new IllegalArgumentException("無效的關注對象");
        String url = API + "relation?fid=" + target;
        int before = relation(target, BiliHttp.get(url).optJSONObject("data"));
        if (before != 0 && before != 2 && before != 6) throw new IllegalStateException("請至 Bilibili 管理此關係");
        if ((before != 0) == follow) return;
        post("relation/modify", "fid=" + target + "&act=" + (follow ? 1 : 2) + "&re_src=11");
        int after = relation(target, BiliHttp.get(url).optJSONObject("data"));
        checkSession();
        if (follow ? after != 2 && after != 6 : after != 0) throw new IllegalStateException("無法確認關注結果，請重新整理");
    }
}
