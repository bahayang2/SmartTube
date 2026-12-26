package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/** Catalog IDs are public. Never pass account tokens or a server-supplied jump URL to another device. */
public enum BiliCatalog {
    COMICS("漫畫", "https://manga.bilibili.com/detail/mc"),
    TICKETS("會員購 · 演出與展覽", "https://show.bilibili.com/platform/detail.html?id="),
    COURSES("課堂", "https://www.bilibili.com/cheese/play/ss");

    static final String MANGA = "https://manga.bilibili.com/";
    static final String EVENTS = "https://show.bilibili.com/api/ticket/project/listV2?version=134&page=1&pagesize=16&area=-1&filter=&platform=web";
    public final String title;
    private final String prefix;

    BiliCatalog(String title, String prefix) {
        this.title = title;
        this.prefix = prefix;
    }

    public Map<String, String> load() throws JSONException {
        if (this == COURSES) return parse(BiliHttp.get("https://api.bilibili.com/pugv/app/web/v2/zone").getJSONObject("data"));
        String response = BiliHttp.text(this == COMICS ? MANGA : EVENTS);
        if (this == COMICS) {
            int start = response.indexOf("id=\"vike_pageContext\"");
            int body = response.indexOf('>', start);
            int end = response.indexOf("</script>", body);
            if (start < 0 || body < 0 || end < 0) throw new JSONException("漫畫目錄格式已變更");
            response = response.substring(body + 1, end);
        }
        return parse(new JSONObject(response).getJSONObject("data"));
    }

    Map<String, String> parse(JSONObject data) {
        Map<String, String> result = new LinkedHashMap<>();
        if (this == COMICS) {
            add(result, data.optJSONObject("recommendation"), "comics");
            add(result, data.optJSONObject("latestWorks"), "list");
        } else if (this == TICKETS) {
            add(result, data, "result");
        } else {
            add(result, data.optJSONObject("new_season"), "cards");
            add(result, data.optJSONObject("boutique_season"), "cards");
        }
        return result;
    }

    private void add(Map<String, String> result, JSONObject section, String field) {
        JSONArray items = section != null ? section.optJSONArray(field) : null;
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString(this == COURSES ? "season_id" : "id");
            String name = BiliItem.text(item, this == TICKETS ? "project_name" : "title").trim();
            if (!id.matches("[1-9][0-9]{0,17}") || name.isEmpty()) continue;
            if (this == TICKETS) {
                String date = BiliItem.text(item, "start_time", "show_time");
                if (!date.isEmpty()) name = date + "  " + name;
            }
            if (this == COURSES) name += "  " + BiliItem.text(item, "ep_count_show");
            result.put(prefix + id, name);
        }
    }
}
