package com.liskovsoft.bilibili;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class BiliHttp {
    public static final String USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String NAV = "https://api.bilibili.com/x/web-interface/nav";
    private static volatile WbiSigner signer;

    public static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    static void clear() {
        signer = null;
        BiliVideoDetails.clear();
    }

    public static JSONObject wbi(String url, Map<String, String> parameters) {
        WbiSigner current = signer;
        if (current == null) {
            JSONObject data = json(request(NAV, true)).optJSONObject("data");
            JSONObject keys = data == null ? null : data.optJSONObject("wbi_img");
            if (keys == null) throw new IllegalStateException("無法取得 Bilibili 請求資訊");
            signer = current = WbiSigner.fromImageUrls(keys.optString("img_url"), keys.optString("sub_url"));
        }
        JSONObject response = json(request(url + "?" + current.sign(parameters, System.currentTimeMillis() / 1000), true));
        if (response.optInt("code") == -403) clear();
        return checked(response);
    }

    public static JSONObject get(String url) {
        return checked(json(request(url, true)));
    }

    static JSONObject post(String url, String form, BiliActions action) {
        if (form == null || form.isEmpty() || action == null) throw new IllegalArgumentException("缺少表單或登入資訊");
        return checked(json(new String(transfer(url, form, true, action), StandardCharsets.UTF_8)));
    }

    public static String text(String url) {
        return request(url, false);
    }

    public static byte[] bytes(String url) {
        return transfer(url, null, true, null);
    }

    private static JSONObject json(String body) {
        try {
            return new JSONObject(body);
        } catch (JSONException e) {
            throw new IllegalStateException("Bilibili 回應格式有誤");
        }
    }

    static JSONObject checked(JSONObject root) {
        Object code = root.opt("code");
        if (!(code instanceof Integer || code instanceof Long)) throw new IllegalStateException("缺少 Bilibili 回應代碼");
        long status = ((Number) code).longValue();
        if (status == -101) throw new IllegalStateException("請先登入 Bilibili");
        if (status == -352) throw new IllegalStateException("Bilibili 暫時限制此請求（-352），請稍後再試");
        if (status != 0) throw new IllegalStateException("Bilibili 請求失敗：" + status + " " + root.optString("message"));
        return root;
    }

    static URI validate(String url, boolean api) {
        URI uri = URI.create(url);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getPort() != -1 ||
                host == null || url.contains("\\") || uri.getFragment() != null ||
                !(api ? host.equals("api.bilibili.com") || host.equals("api.live.bilibili.com") ||
                        host.equals("s.search.bilibili.com")
                        : host.endsWith(".bilibili.com") || host.endsWith(".hdslb.com") || host.endsWith(".biliimg.com"))) {
            throw new IllegalArgumentException("不允許的來源");
        }
        return uri;
    }

    private static String request(String url, boolean api) {
        return new String(transfer(url, null, api, null), StandardCharsets.UTF_8);
    }

    static boolean canPost(URI uri) {
        return "api.bilibili.com".equals(uri.getHost()) ||
                "https://api.live.bilibili.com/msg/send".equals(uri.toASCIIString());
    }

    private static byte[] transfer(String url, String form, boolean api, BiliActions action) {
        URI uri = validate(url, api);
        if (form != null && (action == null || !canPost(uri))) {
            throw new IllegalStateException("需要 Bilibili 帳號");
        }
        String cookie = action != null ? action.checkedCookie() : (api ? BiliSignInService.instance().cookie() : "");
        try {
            HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Referer", "https://www.bilibili.com/");
                if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                if (form != null) {
                    byte[] data = form.getBytes(StandardCharsets.UTF_8);
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                    conn.setFixedLengthStreamingMode(data.length);
                    action.checkSession();
                    try (OutputStream out = conn.getOutputStream()) { out.write(data); }
                }
                int status = conn.getResponseCode();
                if (status != 200) throw new IllegalStateException("Bilibili HTTP " + status);
                try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (out.size() + n > 8 * 1024 * 1024) throw new IllegalStateException("回應過大");
                        out.write(buf, 0, n);
                    }
                    if (action != null) action.checkSession();
                    else if (api && !cookie.equals(BiliSignInService.instance().cookie())) {
                        throw new IllegalStateException("登入狀態已變更");
                    }
                    return out.toByteArray();
                }
            } finally {
                conn.disconnect();
            }
        } catch (IOException e) {
            throw new IllegalStateException("無法連線到 " + uri.getHost() + " (" + e.getClass().getSimpleName() + ")");
        }
    }
}
