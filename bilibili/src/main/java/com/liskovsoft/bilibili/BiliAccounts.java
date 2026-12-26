package com.liskovsoft.bilibili;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A transaction is prepared on a copy, then published only after the encrypted write. */
final class BiliAccounts {
    private final Map<String, BiliSession> sessions = new LinkedHashMap<>();
    private String selected = "";

    BiliAccounts() {}

    BiliAccounts(BiliAccounts current) {
        sessions.putAll(current.sessions);
        selected = current.selected;
    }

    BiliAccounts(JSONObject stored) throws JSONException {
        JSONArray list = stored.getJSONArray("accounts");
        for (int i = 0; i < list.length(); i++) {
            BiliSession session = new BiliSession(list.getJSONObject(i));
            if (session.expiresAt > System.currentTimeMillis()) {
                sessions.put(session.mid, session);
            }
        }
        selected = stored.getString("selected");
        if (!sessions.containsKey(selected)) {
            selected = "";
        }
    }

    JSONObject serialize() throws JSONException {
        JSONArray list = new JSONArray();
        for (BiliSession session : sessions.values()) {
            if (session.expiresAt > System.currentTimeMillis()) {
                list.put(session.serialize());
            }
        }
        return new JSONObject().put("accounts", list).put("selected", selected);
    }

    void add(BiliSession session) {
        sessions.put(session.mid, session);
        selected = session.mid;
    }

    BiliSession current() {
        BiliSession session = sessions.get(selected);
        return session != null && session.expiresAt > System.currentTimeMillis() ? session : null;
    }

    Account selectedAccount() {
        BiliSession session = current();
        return session == null ? null : new Profile(session, true);
    }

    List<Account> profiles() {
        List<Account> result = new ArrayList<>();
        for (BiliSession session : sessions.values()) {
            if (session.expiresAt > System.currentTimeMillis()) {
                result.add(new Profile(session, selected.equals(session.mid)));
            }
        }
        return result;
    }

    boolean select(Account account) {
        if (account == null) {
            selected = "";
            return true;
        }
        if (!(account instanceof Profile)) {
            return false;
        }
        BiliSession session = sessions.get(((Profile) account).mid);
        if (session == null || session.expiresAt <= System.currentTimeMillis()) {
            return false;
        }
        selected = session.mid;
        return true;
    }

    BiliSession remove(Account account) {
        if (!(account instanceof Profile)) {
            return null;
        }
        String mid = ((Profile) account).mid;
        if (mid.equals(selected)) {
            selected = "";
        }
        return sessions.remove(mid);
    }

    private static final class Profile implements Account {
        private final String mid;
        private final String name;
        private final String avatar;
        private final boolean selected;

        Profile(BiliSession session, boolean selected) {
            mid = session.mid;
            name = session.name;
            avatar = session.avatar;
            this.selected = selected;
        }

        // Only the upstream ID is 32-bit. Selection and equality use the full UID.
        @Override public int getId() { return mid.hashCode(); }
        @Override public String getName() { return name; }
        @Override public String getEmail() { return "UID " + mid; }
        @Override public String getAvatarImageUrl() { return avatar; }
        @Override public boolean isSelected() { return selected; }
        @Override public boolean isEmpty() { return false; }
        @Override public int hashCode() { return mid.hashCode(); }
        @Override public boolean equals(Object other) {
            return other instanceof Profile && mid.equals(((Profile) other).mid);
        }
    }
}
