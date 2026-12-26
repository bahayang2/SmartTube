package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import static com.liskovsoft.bilibili.BiliContentPages.API;
import static com.liskovsoft.bilibili.BiliItem.numeric;
import static com.liskovsoft.bilibili.BiliItem.text;

/** One session per dialog flow, captured before scheduling any reads or confirmations. */
public final class BiliFollowTags {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor(chain -> {
                Request request = chain.request();
                if (!request.header("Cookie").equals(BiliSignInService.instance().cookie())
                        || !((AtomicBoolean) request.tag()).compareAndSet(false, true)) throw new IOException();
                return chain.proceed(request);
            }).build();
    private final BiliActions action = new BiliActions();
    private final String cookie;
    private final OkHttpClient client;

    public BiliFollowTags() {
        this(CLIENT);
    }

    BiliFollowTags(OkHttpClient client) {
        this.client = client;
        BiliSignInService session = BiliSignInService.instance();
        synchronized (session) {
            action.checkSession();
            cookie = session.cookie();
        }
    }

    public String owner() {
        return action.mid;
    }

    public void check() {
        action.checkSession();
        if (!cookie.equals(BiliSignInService.instance().cookie())) throw new IllegalStateException("登入狀態已變更");
    }

    // BiliHttp reads the currently selected account when sending. Never retarget a confirmed form.
    private JSONObject request(String path, String form) {
        check();
        Request.Builder request = new Request.Builder().url(API + path).tag(new AtomicBoolean())
                .header("Cookie", cookie).header("User-Agent", BiliHttp.USER_AGENT)
                .header("Referer", "https://www.bilibili.com/");
        if (form != null) {
            if (action.csrf.isEmpty()) throw new IllegalStateException("請重新登入 Bilibili");
            request.post(RequestBody.create(MediaType.parse("application/x-www-form-urlencoded"),
                    form + "&csrf=" + BiliHttp.encode(action.csrf)));
        }
        try (Response response = client.newCall(request.build()).execute()) {
            if (response.code() != 200 || response.body() == null || response.body().source().request(1048577))
                throw new IOException();
            JSONObject root = new JSONObject(response.body().string());
            check();
            return BiliHttp.checked(root);
        } catch (IOException | JSONException unavailable) {
            throw new IllegalStateException("無法確認 Bilibili 回應");
        }
    }

    public static final class Groups {
        public final Map<String, String> names;
        public final Map<String, Integer> counts;

        Groups(JSONArray rows) {
            if (rows == null) throw new IllegalStateException("缺少關注分組");
            Map<String, String> names = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                String id = text(row, "tagid");
                String name = text(row, "name");
                if ((!numeric(id) && !"0".equals(id) && !"-10".equals(id)) || name.isEmpty()
                        || !(row.opt("name") instanceof String) || row.optInt("count", -1) < 0
                        || names.put(id, name) != null) throw new IllegalStateException("關注分組格式錯誤");
                counts.put(id, row.optInt("count"));
            }
            this.names = Collections.unmodifiableMap(names);
            this.counts = Collections.unmodifiableMap(counts);
        }

        public boolean editable(String id) {
            return numeric(id) && names.containsKey(id);
        }

        public String validateName(String id, String input) {
            if (id != null && !editable(id)) throw new IllegalArgumentException("只能修改自訂分組");
            String name = input.trim();
            if (name.isEmpty() || name.codePointCount(0, name.length()) > 16
                    || name.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))
                throw new IllegalArgumentException("分組名稱需為 1 至 16 個字");
            if (names.containsValue(name)) throw new IllegalArgumentException("分組名稱已存在");
            return name;
        }
    }

    public Groups list() {
        return new Groups(request("relation/tags", null).optJSONArray("data"));
    }

    public List<MediaItem> following() {
        check();
        List<MediaItem> list = BiliChannels.following(BiliChannels.Order.NAME).getMediaItems();
        check();
        return list;
    }

    private void verify(Groups initial) {
        JSONObject nav = BiliContentPages.data(request("web-interface/nav", null));
        if (!Boolean.TRUE.equals(nav.opt("isLogin")) || !owner().equals(text(nav, "mid")))
            throw new IllegalStateException("無法確認目前帳號，請重新登入");
        if (!initial.names.equals(list().names)) throw new IllegalStateException("分組已變更，請重新整理");
    }

    public Groups save(Groups initial, String id, String input) {
        String name = initial.validateName(id, input);
        verify(initial);
        if (id == null) {
            JSONObject response = request("relation/tag/create", "tag=" + BiliHttp.encode(name));
            id = text(response.optJSONObject("data"), "tagid");
            if (!numeric(id) || initial.names.containsKey(id)) throw uncertain();
        } else {
            request("relation/tag/update", "tagid=" + id + "&name=" + BiliHttp.encode(name));
        }
        Groups result = list();
        if (!name.equals(result.names.get(id))) throw uncertain();
        return result;
    }

    public static final class Member {
        public final String mid;
        public final Set<String> selected;
        public final boolean special;
        private final int attribute;
        private final Groups groups;

        Member(Groups groups, String mid, JSONObject relation) {
            if (!numeric(mid) || !BiliActions.following(mid, relation))
                throw new IllegalStateException("只能設定已關注的 UP 主");
            this.mid = mid;
            this.groups = groups;
            attribute = relation.optInt("attribute");
            String flag = text(relation, "special");
            if (!("0".equals(flag) || "1".equals(flag)) || !relation.has("tag")
                    || (!relation.isNull("tag") && relation.optJSONArray("tag") == null))
                throw new IllegalStateException("無法確認目前分組");
            special = "1".equals(flag);
            Set<String> ids = new LinkedHashSet<>();
            JSONArray tags = relation.optJSONArray("tag");
            for (int i = 0; tags != null && i < tags.length(); i++) {
                String id = tags.optString(i);
                if ("0".equals(id) || special && "-10".equals(id)) continue;
                if (!groups.editable(id) || !ids.add(id)) throw new IllegalStateException("分組已變更，請重新整理");
            }
            selected = Collections.unmodifiableSet(ids);
        }

        String form(Set<String> desired) {
            Set<String> ids = new LinkedHashSet<>(desired);
            for (String id : ids) {
                if (!groups.editable(id)) throw new IllegalArgumentException("只能指派自訂分組");
            }
            if (special) ids.add("-10");
            if (ids.isEmpty()) ids.add("0");
            return "fids=" + mid + "&tagids=" + BiliHttp.encode(String.join(",", ids));
        }

        boolean matches(Member other, Set<String> expected) {
            return mid.equals(other.mid) && attribute == other.attribute && special == other.special
                    && expected.equals(other.selected);
        }
    }

    public Member member(Groups groups, String mid) {
        if (!numeric(mid) || owner().equals(mid)) throw new IllegalArgumentException("無效的 UP 主編號");
        JSONObject relation = BiliContentPages.data(request("relation?fid=" + mid, null));
        return new Member(groups, mid, relation);
    }

    public Groups assign(Member initial, Set<String> selected) {
        Set<String> desired = new LinkedHashSet<>(selected);
        String form = initial.form(desired);
        verify(initial.groups);
        Member fresh = member(initial.groups, initial.mid);
        if (!initial.matches(fresh, initial.selected)) throw new IllegalStateException("關注狀態已變更，請重新整理");
        if (initial.selected.equals(desired)) return initial.groups;
        request("relation/tags/addUsers", form);
        if (!initial.matches(member(initial.groups, initial.mid), desired)) throw uncertain();
        return list();
    }

    private static IllegalStateException uncertain() {
        return new IllegalStateException("無法確認結果，請重新整理分組後再操作");
    }
}
