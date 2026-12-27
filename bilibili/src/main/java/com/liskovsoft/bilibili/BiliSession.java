package com.liskovsoft.bilibili;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import okhttp3.Cookie;
import okhttp3.Headers;
import okhttp3.HttpUrl;

/** Never expose the session as an Account: UI snapshots must not retain credentials. */
final class BiliSession {
    final String mid;
    final String name;
    final String avatar;
    final String cookie;
    final String csrf;
    final long expiresAt;

    static final class Credentials {
        private final Map<String, String> fields = new HashMap<>();
        private long expiresAt = Long.MAX_VALUE;

        static Credentials fromWeb(List<String> cookies) throws IOException {
            Headers.Builder headers = new Headers.Builder();
            for (String value : cookies) {
                if (value.startsWith("SESSDATA=") || value.startsWith("DedeUserID=") || value.startsWith("bili_jct=")) {
                    headers.add("Set-Cookie", value);
                }
            }
            return new Credentials(headers.build());
        }

        Credentials(Headers headers) throws IOException {
            HttpUrl poll = HttpUrl.get(BiliPassport.POLL);
            for (Cookie cookie : Cookie.parseAll(poll, headers)) {
                String key = cookie.name();
                if (!"SESSDATA".equals(key) && !"DedeUserID".equals(key) && !"bili_jct".equals(key)) {
                    continue;
                }
                if (!cookie.matches(HttpUrl.get(BiliPassport.NAV)) || !"bilibili.com".equals(cookie.domain())
                        || fields.put(key, cookie.value()) != null) {
                    throw new IOException();
                }
                expiresAt = Math.min(expiresAt, cookie.expiresAt());
            }
            if (fields.size() != 3 || expiresAt <= System.currentTimeMillis()
                    || !fields.get("DedeUserID").matches("[1-9][0-9]{0,18}")
                    || !fields.get("bili_jct").matches("[a-fA-F0-9]{32}")
                    || !fields.get("SESSDATA").matches("[a-zA-Z0-9%._~+/=-]{1,4096}")) {
                throw new IOException();
            }
        }

        String header() {
            return "SESSDATA=" + fields.get("SESSDATA") + "; bili_jct=" + fields.get("bili_jct")
                    + "; DedeUserID=" + fields.get("DedeUserID");
        }
    }

    BiliSession(Credentials credentials, JSONObject nav) throws IOException {
        mid = credentials.fields.get("DedeUserID");
        if (!Boolean.TRUE.equals(nav.opt("isLogin")) || !mid.equals(nav.optString("mid"))) {
            throw new IOException();
        }
        name = nav.optString("uname", "").trim();
        if (name.isEmpty() || name.length() > 100 || name.matches(".*[\\p{Cntrl}].*")) {
            throw new IOException();
        }
        String face = nav.optString("face", "");
        avatar = face.matches("https?://i[0-9]+\\.hdslb\\.com/bfs/[a-zA-Z0-9_./-]+")
                ? "https:" + face.substring(face.indexOf("//")) : null;
        cookie = credentials.header();
        csrf = credentials.fields.get("bili_jct");
        expiresAt = credentials.expiresAt;
    }

    // This format is read only after authenticated decryption.
    BiliSession(JSONObject stored) throws JSONException {
        mid = stored.getString("mid");
        name = stored.getString("name");
        avatar = stored.optString("avatar", null);
        cookie = stored.getString("cookie");
        csrf = stored.getString("csrf");
        expiresAt = stored.getLong("expires");
    }

    JSONObject serialize() throws JSONException {
        return new JSONObject().put("mid", mid).put("name", name).put("avatar", avatar)
                .put("cookie", cookie).put("csrf", csrf).put("expires", expiresAt);
    }
}
