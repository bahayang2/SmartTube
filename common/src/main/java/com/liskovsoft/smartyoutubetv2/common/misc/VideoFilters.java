package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class VideoFilters {
    private static final String KEY = "video_filters";
    private final AppPrefs prefs;
    private final String profile;
    private final Map<String, String> keywords = new LinkedHashMap<>();
    private int minMinutes, maxMinutes;

    public VideoFilters(Context context) {
        prefs = AppPrefs.instance(context);
        profile = currentProfile();
        String data = prefs.getProfileData(KEY);
        if (data == null) return;
        try {
            JSONArray values = new JSONArray(data);
            int min = values.optInt(0), max = values.optInt(1);
            if (validRange(min, max)) {
                minMinutes = min;
                maxMinutes = max;
            }
            for (int i = 2; i < values.length(); i++) {
                if (values.opt(i) instanceof String) addKeyword(values.optString(i));
            }
        } catch (JSONException invalid) {
            // A damaged preference must not prevent opening the feed or the editor.
            MessageHelpers.showMessage(context, R.string.video_filter_invalid_data);
        }
    }

    private String currentProfile() {
        return prefs.isMultiProfilesEnabled() ? BiliSignInService.instance().mid() : "";
    }

    void save() {
        if (!profile.equals(currentProfile())) return;
        JSONArray values = new JSONArray().put(minMinutes).put(maxMinutes);
        for (String keyword : keywords.values()) values.put(keyword);
        prefs.setProfileData(KEY, values.toString());
    }

    boolean addKeyword(String input) {
        String keyword = input.trim();
        String key = keyword.toLowerCase(Locale.ROOT);
        if (key.isEmpty() || keywords.containsKey(key)) return false;
        keywords.put(key, keyword);
        return true;
    }

    void removeKeyword(String keyword) {
        keywords.remove(keyword.toLowerCase(Locale.ROOT));
    }

    private static boolean validRange(int min, int max) {
        return min >= 0 && max >= 0 && (max == 0 || min <= max);
    }

    boolean setMinutes(boolean minimum, String input) {
        int value;
        try {
            value = Integer.parseInt(input.trim());
        } catch (NumberFormatException invalid) {
            return false;
        }
        int min = minimum ? value : minMinutes;
        int max = minimum ? maxMinutes : value;
        if (!validRange(min, max)) return false;
        minMinutes = min;
        maxMinutes = max;
        return true;
    }

    public boolean enabled() {
        return minMinutes != 0 || maxMinutes != 0 || !keywords.isEmpty();
    }

    public boolean hides(MediaItem item) {
        return item != null && item.getType() == MediaItem.TYPE_VIDEO && item.getVideoId() != null
                && hides(item.getTitle(), item.isLive(), item.getDurationMs());
    }

    public boolean hides(State state) {
        Video video = state.video;
        return video != null && video.hasVideo() && !video.isChapter
                && hides(video.getTitle(), video.isLive || video.videoId.startsWith("live:"),
                state.durationMs > 0 ? state.durationMs : video.getDurationMs());
    }

    private boolean hides(String title, boolean live, long durationMs) {
        if (!live && durationMs > 0 && (durationMs < minMinutes * 60_000L
                || maxMinutes > 0 && durationMs > maxMinutes * 60_000L)) return true;
        if (title != null && !keywords.isEmpty()) {
            String text = title.toLowerCase(Locale.ROOT);
            for (String key : keywords.keySet()) if (text.contains(key)) return true;
        }
        return false;
    }

    public static void show(Context context) {
        if (context instanceof Activity && Utils.checkActivity((Activity) context)) {
            new VideoFilters(context).menu((Activity) context, 0);
        }
    }

    private void menu(Activity activity, int position) {
        if (!Utils.checkActivity(activity) || !profile.equals(currentProfile())) return;
        int theme = DesktopThemes.color(activity, R.attr.deskPanel) == 0
                ? R.style.SearchShortcutDialog : R.style.DesktopSearchDialog;
        List<String> words = new ArrayList<>(keywords.values());
        List<String> labels = new ArrayList<>();
        labels.add(activity.getString(R.string.video_filter_add));
        labels.add(durationLabel(activity, R.string.video_filter_min, minMinutes));
        labels.add(durationLabel(activity, R.string.video_filter_max, maxMinutes));
        for (String word : words) labels.add(activity.getString(R.string.video_filter_remove, word));
        AlertDialog menu = new AlertDialog.Builder(activity, theme)
                .setTitle(R.string.video_filters)
                .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                    if (index < 3) {
                        edit(activity, index);
                    } else {
                        String word = words.get(index - 3);
                        AlertDialog confirm = new AlertDialog.Builder(activity, theme)
                                .setTitle(activity.getString(R.string.video_filter_remove, word))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(android.R.string.ok, (d, which) -> {
                                    removeKeyword(word);
                                    save();
                                }).show();
                        confirm.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
                        confirm.setOnDismissListener(d -> menu(activity, index));
                    }
                }).setNegativeButton(android.R.string.ok, null).show();
        menu.getListView().requestFocus();
        menu.getListView().setSelection(Math.min(position, labels.size() - 1));
    }

    private String durationLabel(Context context, int label, int minutes) {
        return context.getString(label) + ": " + (minutes == 0 ? context.getString(R.string.video_filter_off)
                : context.getString(R.string.video_filter_minutes, minutes));
    }

    private void edit(Activity activity, int index) {
        boolean keyword = index == 0;
        boolean minimum = index == 1;
        int title = keyword ? R.string.video_filter_add : minimum ? R.string.video_filter_min : R.string.video_filter_max;
        String hint = activity.getString(keyword ? R.string.video_filter_keyword_hint : R.string.video_filter_duration_hint);
        SimpleEditDialog.show(activity, activity.getString(title) + (keyword ? "" : " · " + hint), hint,
                keyword ? null : String.valueOf(minimum ? minMinutes : maxMinutes), input -> {
                    if (!(keyword ? addKeyword(input) : setMinutes(minimum, input))) {
                        MessageHelpers.showMessage(activity, keyword ? R.string.video_filter_invalid_keyword
                                : R.string.video_filter_invalid_range);
                        return false;
                    }
                    save();
                    return true;
                }, () -> menu(activity, index));
    }
}
