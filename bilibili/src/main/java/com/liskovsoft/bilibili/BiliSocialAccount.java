package com.liskovsoft.bilibili;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;

/** Only the fixed message and repost endpoints outside BiliHttp's authenticated hosts. */
public final class BiliSocialAccount {
    private static final String VC = "https://api.vc.bilibili.com/";
    private static final String SESSIONS = VC + "session_svr/v1/session_svr/get_sessions";
    private static final String HISTORY = VC + "svr_sync/v1/svr_sync/fetch_session_msgs";
    private static final String REPOST = VC + "dynamic_repost/v1/dynamic_repost/repost";
    private static final String NOTICES = "https://message.bilibili.com/x/sys-msg/query_user_notify?page_size=20";
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor(chain -> {
                // Block automatic HTTP follow-ups even for 503 with Retry-After: 0.
                AtomicBoolean sent = (AtomicBoolean) chain.request().tag();
                if (!sent.compareAndSet(false, true)) throw new IOException();
                return chain.proceed(chain.request());
            }).build();

    private final BiliActions account = new BiliActions();
    private final String cookie;

    public BiliSocialAccount() {
        BiliSignInService session = BiliSignInService.instance();
        synchronized (session) {
            account.checkSession();
            cookie = session.cookie();
        }
    }

    public boolean current() {
        return cookie.equals(BiliSignInService.instance().cookie());
    }

    public String mid() {
        return account.mid;
    }

    JSONObject sessions() {
        return execute(new Request.Builder().url(SESSIONS +
                "?session_type=1&group_fold=1&unfollow_fold=0&sort_rule=2&build=0&mobi_app=web"));
    }

    JSONObject history(String talker) {
        if (!numeric(talker)) throw new IllegalArgumentException("對話無效");
        JSONObject keys = navigation().optJSONObject("wbi_img");
        if (keys == null) throw new IllegalStateException("無法確認對話");
        Map<String, String> query = new HashMap<>();
        query.put("talker_id", talker);
        query.put("session_type", "1");
        query.put("size", "30");
        query.put("begin_seqno", "0");
        WbiSigner signer = WbiSigner.fromImageUrls(keys.optString("img_url"), keys.optString("sub_url"));
        return execute(new Request.Builder().url(HISTORY + "?" + signer.sign(query, System.currentTimeMillis() / 1000)));
    }

    JSONObject notices() {
        return execute(new Request.Builder().url(NOTICES));
    }

    public void forward(PostTarget target) {
        String form = forwardForm(target.id, account.csrf);
        navigation();
        if (!target.used.compareAndSet(false, true)) throw new IllegalStateException("已送出轉發要求");
        execute(new Request.Builder().url(REPOST).header("Origin", "https://t.bilibili.com")
                .header("Referer", "https://t.bilibili.com/")
                .post(RequestBody.create(MediaType.parse("application/x-www-form-urlencoded"), form)));
    }

    public static final class PostTarget {
        private final AtomicBoolean used = new AtomicBoolean();
        private final String id;

        public PostTarget(BiliSocialFeed.Post post) {
            id = post.id;
        }
    }

    static String forwardForm(String id, String csrf) {
        if (!numeric(id) || csrf.isEmpty()) throw new IllegalArgumentException("無法轉發");
        return "dynamic_id=" + id + "&type=4&rid=0&content=" + BiliHttp.encode("轉發動態") +
                "&extension=" + BiliHttp.encode("{\"emoji_type\":1}") + "&at_uids=&ctrl=%5B%5D" +
                "&csrf=" + BiliHttp.encode(csrf) + "&csrf_token=" + BiliHttp.encode(csrf);
    }

    private JSONObject navigation() {
        account.checkSession();
        JSONObject nav = BiliHttp.get(BiliPassport.NAV).optJSONObject("data");
        if (!account.mid.equals(text(nav, "mid")) || !nav.optBoolean("isLogin") || !current()) {
            throw new IllegalStateException("請重新登入 Bilibili");
        }
        return nav;
    }

    private JSONObject execute(Request.Builder builder) {
        account.checkSession();
        if (!current()) throw new IllegalStateException("登入狀態已變更");
        Request request = builder.tag(new AtomicBoolean()).header("Cookie", cookie)
                .header("User-Agent", BiliHttp.USER_AGENT).build();
        if ("GET".equals(request.method())) {
            request = request.newBuilder().header("Referer", "https://message.bilibili.com/").build();
        }
        try (Response response = CLIENT.newCall(request).execute()) {
            if (response.code() != 200 || response.body() == null || response.body().source().request(4194305)) {
                throw new IOException();
            }
            JSONObject root = new JSONObject(response.body().string());
            if (!current()) throw new IllegalStateException("登入狀態已變更");
            return BiliHttp.checked(root);
        } catch (IOException | JSONException failure) {
            throw new IllegalStateException("無法確認 Bilibili 回應");
        }
    }
}
