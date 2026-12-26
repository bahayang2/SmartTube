package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read only rendered /c/ cards. Never evaluate page scripts or fetch links from the markup. */
final class BiliRegionCards {
    private static final Pattern COVER = Pattern.compile("<a class=\"bili-cover-card\" href=\"https://www\\.bilibili\\.com/video/(BV[\\da-zA-Z]{10})[?/\"]");
    private static final Pattern IMAGE = Pattern.compile("<img src=\"([^\"]+)\" alt=\"([^\"]+)\"");
    private static final Pattern NEXT_CARD = Pattern.compile("class=\"(?:feed-card[ \"]|bili-cover-card\")");
    private static final Pattern TIME = Pattern.compile("<span\\s*>([0-9:]+:[0-9]{2})</span>");
    private static final Pattern AUTHOR = Pattern.compile("href=\"https://space\\.bilibili\\.com/(\\d+)[?/\"]");
    private static final Pattern NAME = Pattern.compile("<span title=\"([^\"]+)\"");
    private static final Pattern FEATURE = Pattern.compile("<a class=\"cover-wrap\"[^>]* href=\"(?:https:)?//www\\.bilibili\\.com/video/(BV[\\da-zA-Z]{10})[?/\"]");
    private static final Pattern BANNER = Pattern.compile("<img src=\"([^\"]+)\"[^>]* alt=\"([^\"]+)\"");

    private BiliRegionCards() {}

    static JSONArray parse(String html) {
        JSONArray rows = new JSONArray();
        Matcher anchor = COVER.matcher(html);
        while (anchor.find() && rows.length() < 15) {
            // The author follows the cover link, but some pages omit the feed-card wrapper.
            int limit = Math.min(html.length(), anchor.end() + 8192);
            Matcher next = NEXT_CARD.matcher(html).region(anchor.end(), limit);
            String card = html.substring(anchor.end(), next.find() ? next.start() : limit);
            int coverEnd = card.indexOf("</a>");
            if (coverEnd < 0) continue;
            Matcher image = IMAGE.matcher(card).region(0, coverEnd);
            if (!image.find()) continue;
            Map<String, String> row = new HashMap<>();
            row.put("bvid", anchor.group(1));
            row.put("cover", image.group(1));
            row.put("title", image.group(2));
            Matcher time = TIME.matcher(card).region(0, coverEnd);
            if (time.find()) row.put("duration", time.group(1));
            Matcher author = AUTHOR.matcher(card);
            if (author.find(coverEnd)) {
                row.put("mid", author.group(1));
                int end = card.indexOf("</a>", author.end());
                if (end >= 0) {
                    Matcher name = NAME.matcher(card).region(author.end(), end);
                    if (name.find()) row.put("author", name.group(1));
                }
            }
            rows.put(new JSONObject(row));
        }
        if (rows.length() > 0) return rows;

        // Some channels server-render only the editorial carousel, not feed cards.
        Matcher feature = FEATURE.matcher(html);
        while (feature.find() && rows.length() < 15) {
            int end = html.indexOf("</a>", feature.end());
            if (end < 0 || end - feature.end() > 2048) continue;
            Matcher image = BANNER.matcher(html).region(feature.end(), end);
            if (!image.find()) continue;
            Map<String, String> row = new HashMap<>();
            row.put("bvid", feature.group(1));
            row.put("cover", image.group(1));
            row.put("title", image.group(2));
            rows.put(new JSONObject(row));
        }
        return rows;
    }
}
