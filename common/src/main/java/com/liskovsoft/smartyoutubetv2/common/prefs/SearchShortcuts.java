package com.liskovsoft.smartyoutubetv2.common.prefs;

import android.text.TextUtils;

import com.liskovsoft.smartyoutubetv2.common.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A snapshot of the active sidebar profile. Only single-line queries are accepted. */
public final class SearchShortcuts {
    private final AppPrefs prefs;
    private final String key;
    private final String original;
    private final List<String> queries;

    public SearchShortcuts(AppPrefs prefs) {
        this.prefs = prefs;
        key = prefs.getSearchShortcutsKey();
        original = prefs.getString(key, "");
        queries = new ArrayList<>();
        if (!original.isEmpty()) queries.addAll(Arrays.asList(original.split("\n")));
    }

    public List<String> queries() {
        return Collections.unmodifiableList(queries);
    }

    public int edit(int index, String input) {
        int start = 0, end = input.length();
        while (start < end && space(input.charAt(start))) start++;
        while (start < end && space(input.charAt(end - 1))) end--;
        String query = input.substring(start, end);
        if (query.isEmpty()) return R.string.shortcut_blank;
        if (query.length() > 100) return R.string.shortcut_long;
        for (int i = 0; i < query.length(); i++) {
            if (Character.isISOControl(query.charAt(i))) return R.string.shortcut_invalid;
        }
        int existing = queries.indexOf(query);
        if (existing >= 0 && existing != index) return R.string.shortcut_duplicate;
        if (index == -1) queries.add(query);
        else queries.set(index, query);
        return 0;
    }

    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    public void move(int from, int to) {
        Collections.swap(queries, from, to);
    }

    public void remove(int index) {
        queries.remove(index);
    }

    public boolean save() {
        if (!key.equals(prefs.getSearchShortcutsKey()) || !original.equals(prefs.getString(key, ""))) return false;
        prefs.putString(key, TextUtils.join("\n", queries));
        return true;
    }
}
