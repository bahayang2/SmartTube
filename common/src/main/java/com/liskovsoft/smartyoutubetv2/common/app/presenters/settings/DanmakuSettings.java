package com.liskovsoft.smartyoutubetv2.common.app.presenters.settings;

import android.content.Context;
import android.content.SharedPreferences;

import com.liskovsoft.bilibili.Danmaku;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DanmakuSettings {
    public final SharedPreferences prefs;
    private Map<String, ?> values;
    private String[] blocked;

    public DanmakuSettings(Context context) {
        prefs = context.getSharedPreferences("danmaku", Context.MODE_PRIVATE);
        refresh();
    }

    public void refresh() {
        values = prefs.getAll();
        blocked = words().split("[,，、\\n]");
    }

    private String words() {
        Object value = values.get("words");
        return value instanceof String ? (String) value : "";
    }

    private int choice(String key) {
        Object value = values.get(key);
        int index = value instanceof Integer ? (Integer) value : 1;
        return index >= 0 && index < 3 ? index : 1;
    }

    public boolean enabled() { return Boolean.TRUE.equals(values.get("show")); }
    public boolean chat() { return Boolean.TRUE.equals(values.get("chat")); }
    public float size() { return new float[]{16, 21, 26}[choice("size")]; }
    public int opacity() { return new int[]{128, 191, 255}[choice("opacity")]; }
    public int rows() { return new int[]{3, 6, 10}[choice("rows")]; }

    public boolean accepts(Danmaku item) {
        if (Boolean.TRUE.equals(values.get("mono")) && item.color != 0xffffff) return false;
        if (Boolean.TRUE.equals(values.get("scroll")) && (item.mode == 4 || item.mode == 5)) return false;
        for (String word : blocked) {
            if (!word.trim().isEmpty() && item.text.contains(word.trim())) return false;
        }
        return true;
    }

    public void append(AppDialogPresenter dialog) {
        dialog.appendSingleSwitch(toggle("顯示彈幕", "show"));
        dialog.appendSingleSwitch(toggle("直播聊天室側欄", "chat"));
        choices(dialog, "彈幕字體大小", "size", "小", "中", "大");
        choices(dialog, "彈幕不透明度", "opacity", "50%", "75%", "100%");
        choices(dialog, "彈幕顯示行數", "rows", "3 行", "6 行", "10 行");
        List<OptionItem> filters = new ArrayList<>();
        filters.add(toggle("過濾彩色彈幕", "mono"));
        filters.add(toggle("過濾頂端及底端固定彈幕", "scroll"));
        dialog.appendCheckedCategory("彈幕過濾", filters);
        dialog.appendSingleButton(UiOptionItem.from("封鎖彈幕關鍵字", option -> {
            if (dialog.getView() == null) return;
            refresh();
            SimpleEditDialog.show(dialog.getContext(), "封鎖關鍵字（逗號分隔）",
                    words(), value -> {
                        prefs.edit().putString("words", value.trim()).apply();
                        return true;
                    });
        }));
        dialog.appendSingleButton(UiOptionItem.from("清除封鎖關鍵字", option -> prefs.edit().remove("words").apply()));
    }

    private OptionItem toggle(String title, String key) {
        return UiOptionItem.from(title, option -> prefs.edit().putBoolean(key, option.isSelected()).apply(),
                Boolean.TRUE.equals(values.get(key)));
    }

    private void choices(AppDialogPresenter dialog, String title, String key, String... labels) {
        List<OptionItem> options = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            options.add(UiOptionItem.from(labels[i], option -> prefs.edit().putInt(key, index).apply(),
                    choice(key) == i));
        }
        dialog.appendRadioCategory(title, options);
    }
}
