package com.liskovsoft.bilibili;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Public website WBI query signing; key material comes from the official nav response. */
public final class WbiSigner {
    private static final int[] MIXIN_ORDER = {
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    };
    private final String mixinKey;

    public WbiSigner(String imageKey, String subKey) {
        if (!validKey(imageKey) || !validKey(subKey))
            throw new IllegalArgumentException("Invalid public WBI keys");
        String source = imageKey + subKey;
        StringBuilder mixed = new StringBuilder(32);
        for (int i = 0; i < 32; i++) mixed.append(source.charAt(MIXIN_ORDER[i]));
        mixinKey = mixed.toString();
    }

    public static WbiSigner fromImageUrls(String imageUrl, String subUrl) {
        return new WbiSigner(imageKey(imageUrl), imageKey(subUrl));
    }

    /** Returns the complete signed query without mutating the caller's parameters. */
    public String sign(Map<String, String> parameters, long epochSeconds) {
        if (epochSeconds < 0) throw new IllegalArgumentException("Invalid WBI timestamp");
        TreeMap<String, String> sorted = new TreeMap<>(parameters);
        sorted.remove("w_rid");
        sorted.put("wts", Long.toString(epochSeconds));
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (query.length() > 0) query.append('&');
            query.append(encode(entry.getKey())).append('=')
                    .append(encode(entry.getValue().replaceAll("[!'()*]", "")));
        }
        return query + "&w_rid=" + md5(query.toString() + mixinKey);
    }

    private static boolean validKey(String key) {
        return key != null && key.matches("[0-9a-fA-F]{32}");
    }

    private static String imageKey(String url) {
        if (url == null) throw new IllegalArgumentException("Missing public WBI image URL");
        URI uri = URI.create(url);
        String host = uri.getHost();
        host = host == null ? "" : host.toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)
                || !(host.equals("hdslb.com") || host.endsWith(".hdslb.com")
                || host.equals("biliimg.com") || host.endsWith(".biliimg.com")))
            throw new IllegalArgumentException("Invalid public WBI image origin");
        String path = uri.getPath();
        if (path == null) throw new IllegalArgumentException("Missing public WBI image path");
        String file = path.substring(path.lastIndexOf('/') + 1);
        int extension = file.lastIndexOf('.');
        String key = extension < 0 ? "" : file.substring(0, extension);
        if (!validKey(key)) throw new IllegalArgumentException("Invalid public WBI image key");
        return key;
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name())
                    .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
        } catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }

    private static String md5(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
            char[] hex = "0123456789abcdef".toCharArray();
            StringBuilder result = new StringBuilder(32);
            for (byte b : bytes) result.append(hex[(b & 0xff) >>> 4]).append(hex[b & 15]);
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
