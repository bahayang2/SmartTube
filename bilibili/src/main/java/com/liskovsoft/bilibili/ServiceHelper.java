package com.liskovsoft.bilibili;

import java.util.Locale;

public final class ServiceHelper {
    public static String videoIdToFullUrl(String id) {
        if (id == null) return null;
        if (BiliSeries.isEpisode(id)) return "https://www.bilibili.com/bangumi/play/ep" + id.substring(3);
        if (id.matches("live:[0-9]+")) return "https://live.bilibili.com/" + id.substring(5);
        if (!id.matches("BV[a-zA-Z0-9]{10}(:[0-9]+)?")) return null;
        return "https://www.bilibili.com/video/" + id.replace(":", "?cid=");
    }

    public static String channelIdToFullUrl(String id) {
        if (id != null && id.startsWith("pgc:") && BiliItem.numeric(id.substring(4)))
            return "https://www.bilibili.com/bangumi/play/ss" + id.substring(4);
        return id != null && id.matches("[0-9]+") ? "https://space.bilibili.com/" + id : null;
    }

    public static String millisToTimeText(long millis) {
        long seconds = Math.max(0, millis / 1000);
        return (seconds >= 3600 ? seconds / 3600 + ":" : "") +
                String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60);
    }

    public static long timeTextToMillis(String time) {
        if (time == null || !time.matches("[0-9]{1,6}(:[0-5]?[0-9]){0,2}")) return 0;
        long seconds = 0;
        for (String part : time.split(":")) seconds = seconds * 60 + Integer.parseInt(part);
        return seconds * 1000;
    }

    public static String createInfo(CharSequence... values) {
        return combineItems(" • ", values);
    }

    public static String combineItems(String separator, CharSequence... values) {
        StringBuilder result = new StringBuilder();
        for (CharSequence value : values) {
            if (value == null || value.length() == 0) continue;
            if (result.length() > 0) result.append(separator);
            result.append(value);
        }
        return result.toString();
    }
}
