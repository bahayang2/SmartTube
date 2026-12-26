package com.liskovsoft.bilibili;

import org.json.JSONObject;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/** Captures the account, part and playback time before the user starts typing. */
public final class DanmakuSend {
    private final BiliActions account;
    private final String id;
    private final long position;
    private final boolean live;
    private final AtomicBoolean used = new AtomicBoolean();

    public DanmakuSend(String id, long position) {
        if (!Danmaku.supports(id)) throw new IllegalArgumentException("此影片不支援彈幕");
        account = new BiliActions();
        if (account.csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
        this.id = id;
        this.position = position;
        live = id.startsWith("live:");
    }

    public String target() {
        return "帳號 UID " + account.mid + "\n" + (live ? "直播間 " + id.substring(5)
                : id + "（第 " + position / 1000 + " 秒）");
    }

    public static String validate(String message, boolean live) {
        String text = message == null ? "" : message.trim();
        int max = live ? 20 : 99;
        if (text.isEmpty() || text.codePointCount(0, text.length()) > max || text.matches("(?s).*\\p{Cntrl}.*")) {
            throw new IllegalArgumentException("請輸入 1 至 " + max + " 個字的單行彈幕");
        }
        return text;
    }

    static String form(String id, String target, long position, String text, long now, String csrf) {
        boolean live = id != null && id.startsWith("live:");
        if (!Danmaku.supports(id) || !BiliItem.numeric(target) || csrf == null || csrf.isEmpty() || (!live && position < 0)) {
            throw new IllegalArgumentException("彈幕資料無效");
        }
        String encoded = BiliHttp.encode(csrf);
        String common = "msg=" + BiliHttp.encode(validate(text, live)) + "&color=16777215&fontsize=25&mode=1&csrf=" + encoded;
        return live ? common + "&roomid=" + target + "&rnd=" + now / 1000 + "&bubble=0&csrf_token=" + encoded
                : common + "&bvid=" + BiliVideoDetails.bvid(id) + "&type=1&oid=" + target
                        + "&progress=" + position + "&pool=0&plat=1&rnd=" + now * 1000;
    }

    public String sendConfirmed(String message) {
        if (!used.compareAndSet(false, true)) throw new IllegalStateException("請勿重複送出");
        account.checkSession();
        String target = live ? DanmakuLive.room(id) : String.valueOf(BiliVideoDetails.load(id).cid);
        JSONObject nav = BiliHttp.get(BiliPassport.NAV).optJSONObject("data");
        if (nav == null || !nav.optBoolean("isLogin") || !account.mid.equals(nav.optString("mid"))) {
            throw new IllegalStateException("請重新登入 Bilibili");
        }
        long now = System.currentTimeMillis();
        String body = form(id, target, position, message, now, account.csrf);
        String url = DanmakuLive.API + "msg/send";
        if (!live) {
            JSONObject keys = nav.optJSONObject("wbi_img");
            if (keys == null) throw new IllegalStateException("無法取得彈幕驗證資訊");
            WbiSigner signer = WbiSigner.fromImageUrls(keys.optString("img_url"), keys.optString("sub_url"));
            url = BiliVideoDetails.API + "v2/dm/post?" + signer.sign(Collections.singletonMap("csrf", account.csrf), now / 1000);
        }
        account.checkSession();
        JSONObject result = BiliHttp.post(url, body);
        JSONObject data = result.optJSONObject("data");
        if (live) {
            String notice = BiliItem.text(result, "message", "msg");
            if (!notice.isEmpty() && !"ok".equalsIgnoreCase(notice) && !"0".equals(notice)) {
                throw new IllegalStateException("直播間回覆：" + notice);
            }
            if (data == null || data.optJSONObject("mode_info") == null) {
                throw new IllegalStateException("無法確認直播彈幕是否已送出，請先核對，勿重複送出");
            }
        } else if (!BiliItem.numeric(BiliItem.text(data, "dmid_str", "dmid"))) {
            throw new IllegalStateException("無法確認彈幕是否已送出，請先核對，勿重複送出");
        }
        return "彈幕已送出";
    }
}
