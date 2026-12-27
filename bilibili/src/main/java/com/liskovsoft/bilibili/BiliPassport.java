package com.liskovsoft.bilibili;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.reactivex.ObservableEmitter;
import okhttp3.Call;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

final class BiliPassport {
    private static final String PASSPORT = "https://passport.bilibili.com";
    private static final String QR = PASSPORT + "/x/passport-login/web/qrcode/";
    static final String POLL = QR + "poll";
    static final String NAV = "https://api.bilibili.com/x/web-interface/nav";
    private static final String SCAN = "https://account.bilibili.com/h5/account-h5/auth/scan-web?";
    // Do not inherit the media client's cookie jar, cache, interceptors or redirect policy.
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS).build();

    private static Request.Builder request(String url) {
        return new Request.Builder().url(url).header("Referer", "https://www.bilibili.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 Chrome/120.0 Safari/537.36")
                .header("Cache-Control", "no-store");
    }

    private static Response execute(Request.Builder request, ObservableEmitter<String> emitter) throws IOException {
        Call call = CLIENT.newCall(request.build());
        emitter.setCancellable(call::cancel);
        try {
            return call.execute();
        } catch (IOException failure) {
            throw new BiliSignInService.NetworkException();
        }
    }

    static JSONObject data(Response response) throws IOException, JSONException {
        if (response.code() >= 500) throw new BiliSignInService.NetworkException();
        if (response.code() != 200 || response.body() == null) {
            throw new IOException();
        }
        boolean oversized;
        String content;
        try {
            oversized = response.body().source().request(262145);
            content = oversized ? null : response.body().string();
        } catch (IOException failure) {
            throw new BiliSignInService.NetworkException();
        }
        if (oversized) throw new IOException();
        JSONObject body = new JSONObject(content);
        if (!Integer.valueOf(0).equals(body.opt("code"))) {
            throw new IOException();
        }
        return body.getJSONObject("data");
    }

    static String scanUrl(JSONObject qr) throws IOException {
        String key = qr.optString("qrcode_key");
        String url = qr.optString("url");
        String web = SCAN + "navhide=1&callback=close&qrcode_key=" + key;
        if (!key.matches("[0-9a-fA-F]{32}") || !(url.equals(web) || url.equals(web + "&from=")
                || url.equals(SCAN + "qrcode_key=" + key))) {
            throw new IOException();
        }
        return url;
    }

    static BiliSession login(ObservableEmitter<String> emitter)
            throws IOException, JSONException, InterruptedException, TimeoutException {
        String key;
        try (Response response = execute(request(QR + "generate"), emitter)) {
            JSONObject qr = data(response);
            emitter.onNext(scanUrl(qr));
            key = qr.getString("qrcode_key");
        }
        boolean scanned = false;
        long start = System.nanoTime();
        while (!emitter.isDisposed()) {
            Thread.sleep(2000);
            if (System.nanoTime() - start >= TimeUnit.MINUTES.toNanos(3)) {
                throw new TimeoutException();
            }
            BiliSession.Credentials credentials;
            try (Response response = execute(request(POLL + "?qrcode_key=" + key), emitter)) {
                Object status = data(response).opt("code");
                if (!(status instanceof Integer)) {
                    throw new IOException();
                }
                switch ((Integer) status) {
                    case 86101:
                        continue;
                    case 86090:
                        if (!scanned) {
                            emitter.onNext("");
                            scanned = true;
                        }
                        continue;
                    case 86038:
                        throw new TimeoutException();
                    case 0:
                        // Never follow data.url: the callback itself can contain credentials.
                        credentials = new BiliSession.Credentials(response.headers());
                        break;
                    default:
                        throw new IOException();
                }
            }
            return verify(credentials, emitter);
        }
        throw new InterruptedException();
    }

    static BiliSession verify(BiliSession.Credentials credentials, ObservableEmitter<String> emitter)
            throws IOException, JSONException {
        try (Response response = execute(request(NAV).header("Cookie", credentials.header()), emitter)) {
            return new BiliSession(credentials, data(response));
        }
    }

    static void logout(BiliSession session) {
        Request request = request(PASSPORT + "/login/exit/v2").header("Cookie", session.cookie)
                .post(new FormBody.Builder().add("biliCSRF", session.csrf).build()).build();
        try {
            // Best effort only. Local removal has already been committed, even when offline.
            CLIENT.newCall(request).execute().close();
        } catch (IOException ignored) {
            // Never retry against a subsequently selected account.
        }
    }
}
