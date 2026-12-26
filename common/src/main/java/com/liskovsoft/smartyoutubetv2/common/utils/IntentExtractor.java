package com.liskovsoft.smartyoutubetv2.common.utils;

import android.content.Intent;
import android.net.Uri;

import com.liskovsoft.sharedutils.helpers.GlobalConstants;
import com.liskovsoft.sharedutils.helpers.Helpers;

import java.util.List;

public class IntentExtractor {
    public static final String RESTART_INTENT = "RESTART_INTENT";
    public static final String INCOGNITO_INTENT = "INCOGNITO_INTENT";
    public static final String ADD_TO_QUEUE_INTENT = "add_to_queue";
    private static final String SUBSCRIPTIONS_URL = "https://t.bilibili.com/";
    private static final String HISTORY_URL = "https://www.bilibili.com/account/history";
    private static final String RECOMMENDED_URL = "https://www.bilibili.com/";

    public static String extractVideoId(Intent intent) {
        Uri uri = extractUri(intent);
        if (uri == null) return null;
        List<String> path = uri.getPathSegments();
        if (isSeriesLink(uri, "ep")) return "ep:" + uri.getLastPathSegment().substring(2);
        if ("live.bilibili.com".equals(uri.getHost()) && path.size() == 1 && path.get(0).matches("[0-9]+")) {
            return "live:" + path.get(0);
        }
        if (path.size() != 2 || !"video".equals(path.get(0)) || !path.get(1).matches("BV[0-9a-zA-Z]{10}")) return null;
        String cid = uri.getQueryParameter("cid");
        if (cid != null && !cid.matches("[1-9][0-9]{0,17}")) return null;
        return path.get(1) + (cid != null ? ":" + cid : "");
    }

    public static int extractVideoPage(Intent intent) {
        Uri uri = extractUri(intent);
        if (uri == null || uri.getQueryParameter("cid") != null) return 1;
        String page = uri.getQueryParameter("p");
        if (page == null) return 1;
        return page.matches("[1-9][0-9]{0,5}") ? Integer.parseInt(page) : -1;
    }

    public static String extractSearchText(Intent intent) {
        if (intent == null) return null;
        if (Intent.ACTION_SEARCH.equals(intent.getAction()) || "android.media.action.MEDIA_PLAY_FROM_SEARCH".equals(intent.getAction())) {
            String query = intent.getStringExtra("query");
            if (query != null) return query;
        }
        Uri uri = extractUri(intent);
        return uri != null && "search.bilibili.com".equals(uri.getHost()) ? uri.getQueryParameter("keyword") : null;
    }

    public static String extractChannelId(Intent intent) {
        Uri uri = extractUri(intent);
        if (uri == null || !"space.bilibili.com".equals(uri.getHost()) || uri.getPathSegments().isEmpty()) return null;
        String mid = uri.getPathSegments().get(0);
        return mid.matches("[0-9]+") ? mid : null;
    }

    public static String extractPlaylistId(Intent intent) {
        Uri uri = extractUri(intent);
        if (uri == null || uri.getPath() == null) return null;
        if (isSeriesLink(uri, "ss")) return "pgc:" + uri.getLastPathSegment().substring(2);
        if (uri.getPath().matches("/watchlater/?")) return "watchlater";
        return uri.getPath().matches("/list/ml[0-9]+/?") ? uri.getLastPathSegment().substring(2) : null;
    }

    private static boolean isSeriesLink(Uri uri, String prefix) {
        return ("www.bilibili.com".equals(uri.getHost()) || "m.bilibili.com".equals(uri.getHost()))
                && uri.getPath() != null && uri.getPath().matches("/bangumi/play/" + prefix + "[1-9][0-9]{0,17}/?");
    }

    public static boolean hasData(Intent intent) {
        return intent != null && extractUri(intent) != null;
    }

    /**
     * ATV: Channel icon url
     */
    public static boolean isATVChannelUrl(Intent intent) {
        return isSubscriptionsUrl(intent) || isHistoryUrl(intent) || isRecommendedUrl(intent);
    }

    /**
     * ATV: Subscriptions icon url
     */
    public static boolean isSubscriptionsUrl(Intent intent) {
        return intent != null
                && extractUri(intent) != null
                && SUBSCRIPTIONS_URL.equals(extractUri(intent).toString());
    }

    /**
     * ATV: History icon url
     */
    public static boolean isHistoryUrl(Intent intent) {
        return intent != null
                && extractUri(intent) != null
                && HISTORY_URL.equals(extractUri(intent).toString());
    }

    /**
     * ATV: Recommended icon url
     */
    public static boolean isRecommendedUrl(Intent intent) {
        return intent != null
                && extractUri(intent) != null
                && RECOMMENDED_URL.equals(extractUri(intent).toString());
    }

    public static boolean isRootUrl(Intent intent) {
        return intent != null
                && extractUri(intent) != null
                && Helpers.endsWithAny(extractUri(intent).toString(), ".com/", ".com", ".com/launch=remote");
    }

    public static boolean isStartVoiceCommand(Intent intent) {
        return hasCommand(intent, "launch", "voice");
    }

    /**
     * Detect Amazon Alexa play command
     */
    public static boolean isInstantPlayCommand(Intent intent) {
        return hasCommand(intent, "method", "play");
    }

    private static boolean hasCommand(Intent intent, String key, String value) {
        Uri uri = extractUri(intent);
        if (uri == null) return false;
        List<String> values = uri.getQueryParameters(key);
        return values.size() == 1 && value.equals(values.get(0));
    }

    public static boolean hasFinishOnEndedFlag(Intent intent) {
        return intent != null && (intent.getBooleanExtra("finish_on_ended", false)
                || "true".equals(intent.getStringExtra("finish_on_ended")));
    }

    public static long extractVideoTimeMs(Intent intent) {
        Uri uri = extractUri(intent);
        String time = uri == null ? null : uri.getQueryParameter("t");
        return time != null && time.matches("[0-9]{1,9}") ? Long.parseLong(time) * 1000 : -1;
    }

    public static String extractAccountName(Intent intent) {
        if (intent == null) {
            return null;
        }

        return intent.getStringExtra("account_name");
    }

    private static Uri extractUri(Intent intent) {
        if (intent == null) return null;
        Uri uri = intent.getData();
        if (uri == null && Intent.ACTION_SEND.equals(intent.getAction())) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) uri = Uri.parse(text);
        }
        if (uri == null || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) ||
                uri.getHost() == null || !uri.getHost().endsWith(".bilibili.com") || uri.getUserInfo() != null) return null;
        return uri;
    }

    public static boolean isRestartIntent(Intent intent) {
        return intent != null && intent.getBooleanExtra(RESTART_INTENT, false);
    }

    /**
     * Add the video to the playback queue instead of interrupting what is playing.<br/>
     */
    public static boolean isAddToQueueIntent(Intent intent) {
        return intent != null && (intent.getBooleanExtra(ADD_TO_QUEUE_INTENT, false)
                || "true".equals(intent.getStringExtra(ADD_TO_QUEUE_INTENT)));
    }

    public static boolean isIncognitoIntent(Intent intent) {
        return intent != null && intent.getBooleanExtra(INCOGNITO_INTENT, false);
    }

    public static boolean isATVIntent(Intent intent) {
        return intent != null && intent.getBooleanExtra(GlobalConstants.ATV_INTENT, false);
    }
}
