package com.liskovsoft.bilibili;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import static com.liskovsoft.bilibili.BiliVideoDetails.API;

/** One confirmation, one account and at most one network transmission. */
public final class BiliInteraction {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
            .callTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor(chain -> {
                // Check at the wire too: even a 503/Retry-After follow-up must not replay a POST.
                BiliInteraction action = (BiliInteraction) chain.request().tag();
                action.account.checkSession();
                if (!action.sent.compareAndSet(false, true)) throw new IOException();
                return chain.proceed(chain.request());
            }).build();

    private final BiliActions account = new BiliActions();
    private final AtomicBoolean sent = new AtomicBoolean();

    public String mid() {
        return account.mid;
    }

    public String followSeason(String key, boolean follow) {
        if (key == null || !key.startsWith("pgc:")) throw new IllegalArgumentException("番劇編號無效");
        account.follow(key, follow);
        return follow ? "已追番" : "已取消追番";
    }

    public String coin(String id, int count) {
        post("web-interface/coin/add", coinForm(archive(id).aid, count));
        return "已投 " + count + " 枚硬幣";
    }

    static String coinForm(long aid, int count) {
        if (aid <= 0 || (count != 1 && count != 2)) throw new IllegalArgumentException("投幣資料無效");
        return "aid=" + aid + "&multiply=" + count + "&select_like=0";
    }

    public String triple(String id) {
        return tripleResult(post("web-interface/archive/like/triple", "aid=" + archive(id).aid)
                .optJSONObject("data"));
    }

    private BiliVideoDetails archive(String id) {
        account.checkSession();
        if (id == null || !id.startsWith("BV")) throw new IllegalArgumentException("僅限一般影片");
        return BiliVideoDetails.load(id);
    }

    static String tripleResult(JSONObject data) {
        if (data == null) throw uncertain();
        String failed = "";
        if (!Boolean.TRUE.equals(data.opt("like"))) failed += " 按讚";
        if (!Boolean.TRUE.equals(data.opt("coin"))) failed += " 投幣";
        if (!Boolean.TRUE.equals(data.opt("fav"))) failed += " 收藏";
        if (!failed.isEmpty()) throw new IllegalStateException("以下項目未確認成功：" + failed + "。請先核對，勿重複投幣");
        return "一鍵三連成功";
    }

    public String notInterested(String id, String trackId) {
        BiliVideoDetails video = archive(id);
        String author = BiliItem.text(video.view.optJSONObject("owner"), "mid");
        post("web-interface/feedback/dislike", feedbackForm(video.aid, author, trackId));
        return "已回報對這類內容不感興趣";
    }

    static String feedbackForm(long aid, String author, String trackId) {
        if (aid <= 0 || !BiliItem.numeric(author) || trackId == null) throw new IllegalArgumentException("缺少推薦資料");
        return "app_id=100&platform=5&from_spmid=&spmid=333.1007.0.0&goto=av&id=" + aid
                + "&mid=" + author + "&track_id=" + BiliHttp.encode(trackId) + "&feedback_page=1&reason_id=1";
    }

    public String comment(String key, String selectedKey, String message) {
        account.checkSession();
        String form = BiliCommentsService.commentForm(key, selectedKey, message);
        JSONObject nav = BiliHttp.get(BiliPassport.NAV).optJSONObject("data");
        if (nav == null || !account.mid.equals(nav.optString("mid")) || !nav.optBoolean("isLogin")) {
            throw new IllegalStateException("請重新登入 Bilibili");
        }
        JSONObject keys = nav.optJSONObject("wbi_img");
        if (keys == null) throw new IllegalStateException("無法取得留言所需的驗證資訊");
        WbiSigner signer = WbiSigner.fromImageUrls(keys.optString("img_url"), keys.optString("sub_url"));
        String query = signer.sign(Collections.emptyMap(), System.currentTimeMillis() / 1000);
        JSONObject data = post("v2/reply/add?" + query, form).optJSONObject("data");
        JSONObject reply = data == null ? null : data.optJSONObject("reply");
        if (!BiliItem.numeric(BiliItem.text(reply, "rpid_str", "rpid"))) throw uncertain();
        return selectedKey == null ? "留言已送出" : "回覆已送出";
    }

    private JSONObject post(String path, String form) {
        BiliSignInService session = BiliSignInService.instance();
        String cookie;
        synchronized (session) {
            account.checkSession();
            cookie = session.cookie();
            if (cookie.isEmpty() || account.csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
        }
        Request request = new Request.Builder().url(API + path).tag(this)
                .header("User-Agent", BiliHttp.USER_AGENT).header("Referer", "https://www.bilibili.com/")
                .header("Origin", "https://www.bilibili.com").header("Cookie", cookie)
                .post(RequestBody.create(MediaType.parse("application/x-www-form-urlencoded"),
                        form + "&csrf=" + BiliHttp.encode(account.csrf))).build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (response.code() != 200 || response.body() == null || response.body().source().request(262145)) {
                throw uncertain();
            }
            JSONObject result = new JSONObject(response.body().string());
            if (!cookie.equals(session.cookie())) throw uncertain();
            return BiliHttp.checked(result);
        } catch (IOException | JSONException failure) {
            throw uncertain();
        }
    }

    private static IllegalStateException uncertain() {
        return new IllegalStateException("無法確認送出結果，請先在 Bilibili 核對，勿重複送出");
    }
}
