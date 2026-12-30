package com.liskovsoft.bilibili;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLDecoder;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BiliLinks {
    private static final String AV = "[aA][vV]([1-9][0-9]{0,17})";
    private static final Pattern VIDEO_ID = Pattern.compile("BV[0-9a-zA-Z]{10}|" + AV);
    private static final Pattern AV_PATH = Pattern.compile("/video/" + AV + "/?");
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"　]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROSE = Pattern.compile("[，。】]");
    private static final Pattern USER_INFO = Pattern.compile("^[^:]+://[^/?#]*@");
    private static final Pattern HOST = Pattern.compile("(?:(?:www|m|space|live|search|t)\\.)?bilibili\\.com|b23\\.tv");

    public static boolean isLinkInput(String text) {
        return text != null && (text.contains("://") || VIDEO_ID.matcher(text.trim()).matches());
    }

    public static URI find(CharSequence text) {
        if (text == null) return null;
        String input = text.toString().trim();
        if (VIDEO_ID.matcher(input).matches()) return URI.create("https://www.bilibili.com/video/" + input);
        Matcher match = LINK.matcher(input);
        if (!match.find()) return null;
        String url = match.group();
        if (USER_INFO.matcher(url).find()) return null;
        int close = match.start() == 0 ? -1 : closingDelimiter(url, input.charAt(match.start() - 1));
        if (close >= 0) url = url.substring(0, close);

        // Punctuation inside a search keyword is data, including paired brackets.
        URI link = parse(url);
        boolean search = link != null && "search.bilibili.com".equals(link.getHost());
        if (search && (close >= 0 || url.equals(input))) return link;

        Matcher prose = PROSE.matcher(url);
        int end = !search && prose.find(url.lastIndexOf('&') + 1) ? prose.start() : url.length();
        String trailing = search ? "，。！、.,!" : ")）]！、.,!";
        while (end > 0 && trailing.indexOf(url.charAt(end - 1)) >= 0) end--;
        return end == url.length() ? link : parse(url.substring(0, end));
    }

    private static int closingDelimiter(String url, char opener) {
        int pair = "「『“‘《〈【（(['".indexOf(opener);
        if (pair < 0) return -1;
        char closer = "」』”’》〉】）)]'".charAt(pair);
        if (opener == closer) return url.lastIndexOf(closer);
        int depth = 1;
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == closer && --depth == 0) return i;
            if (c == opener) depth++;
        }
        return -1;
    }

    public static URI parse(String url) {
        if (url == null) return null;
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    || host == null || !host.equals(uri.getRawAuthority())) return null;
            String authority = host.toLowerCase(Locale.ROOT);
            if (!HOST.matcher(authority).matches()) return null;
            return URI.create(scheme.toLowerCase(Locale.ROOT) + "://" + authority
                    + url.substring(scheme.length() + 3 + host.length()));
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    public static String channelId(URI link) {
        if (link == null || !("https".equals(link.getScheme()) || "http".equals(link.getScheme()))) return null;
        String host = link.getRawAuthority();
        if (!"space.bilibili.com".equals(host) && !"m.bilibili.com".equals(host)) return null;
        String[] path = link.getRawPath().split("/", 4);
        int index = "space.bilibili.com".equals(host) ? 1 : 2;
        if (path.length <= index || (index == 2 && !"space".equals(path[1]))) return null;
        return BiliItem.numeric(path[index]) ? path[index] : null;
    }

    private static String legacyAid(URI link) {
        String host = link.getRawAuthority();
        if (!"www.bilibili.com".equals(host) && !"m.bilibili.com".equals(host) && !"bilibili.com".equals(host)) return null;
        Matcher match = AV_PATH.matcher(link.getRawPath());
        return match.matches() ? match.group(1) : null;
    }

    public static boolean needsResolution(URI link) {
        return link != null && ("https".equals(link.getScheme()) || "http".equals(link.getScheme()))
                && ("b23.tv".equals(link.getRawAuthority()) || legacyAid(link) != null);
    }

    public static String resolve(URI link) throws IOException {
        if (!needsResolution(link)) throw new IllegalArgumentException("連結格式有誤");
        if ("b23.tv".equals(link.getHost())) link = URI.create(expandShortLink(link));
        String aid = legacyAid(link);
        if (aid == null) return link.toString();
        String query = link.getRawQuery();
        return "https://www.bilibili.com/video/" + BiliVideoDetails.resolveAid(aid) + (query == null ? "" : "?" + query);
    }

    public static String expandShortLink(URI uri) throws IOException {
        if (!"b23.tv".equalsIgnoreCase(uri.getRawAuthority()) || !uri.getRawPath().matches("/[a-zA-Z0-9]{3,32}/?")) {
            throw new IllegalArgumentException("短連結格式有誤");
        }
        // Resolve only the public code, without account cookies or automatic redirects.
        HttpURLConnection connection = (HttpURLConnection) URI.create("https://b23.tv" + uri.getRawPath()).toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", BiliHttp.USER_AGENT);
            int status = connection.getResponseCode();
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                throw new IllegalStateException("無法開啟此短連結");
            }
            String location = connection.getHeaderField("Location");
            URI link = location != null && location.length() <= 4096 ? parse(location) : null;
            if (link == null || !"https".equals(link.getScheme()) || "b23.tv".equals(link.getHost())) {
                throw new IllegalStateException("短連結目的地無效");
            }
            return playbackLink(uri, link);
        } finally {
            connection.disconnect();
        }
    }

    private static String playbackLink(URI source, URI target) throws IOException {
        String url = target.toString();
        if (source.getRawQuery() == null || !target.getHost().matches("(?:(?:www|m)\\.)?bilibili\\.com")) return url;
        boolean video = target.getRawPath().matches("/video/(?:" + VIDEO_ID + ")/?");
        if (!video && !target.getRawPath().matches("/bangumi/play/ep[1-9][0-9]{0,17}/?")) return url;

        Set<String> keys = new HashSet<>();
        if (target.getRawQuery() != null) {
            for (String field : target.getRawQuery().split("&")) keys.add(field.split("=", 2)[0]);
        }
        // A redirect may already identify its part by either page number or CID.
        boolean allowPart = video && !keys.contains("p") && !keys.contains("cid");
        StringBuilder extra = new StringBuilder();
        for (String field : source.getRawQuery().split("&")) {
            String[] pair = field.split("=", 2);
            if (pair.length != 2 || keys.contains(pair[0])) continue;
            String key = pair[0];
            String digits = "t".equals(key) ? "[0-9]{1,9}" : allowPart && "p".equals(key) ? "[1-9][0-9]{0,5}"
                    : allowPart && "cid".equals(key) ? "[1-9][0-9]{0,17}" : null;
            if (digits == null) continue;
            String value = URLDecoder.decode(pair[1], "UTF-8");
            if (!value.matches(digits)) continue;
            keys.add(key);
            extra.append(target.getRawQuery() == null && extra.length() == 0 ? '?' : '&').append(key).append('=').append(value);
        }
        int fragment = url.indexOf('#');
        return fragment < 0 ? url + extra : url.substring(0, fragment) + extra + url.substring(fragment);
    }
}
