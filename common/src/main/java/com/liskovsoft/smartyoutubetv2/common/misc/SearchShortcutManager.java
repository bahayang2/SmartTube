package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.SearchShortcuts;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

public final class SearchShortcutManager {
    private final Context context;
    private final SearchShortcuts shortcuts;
    private final IntConsumer refresh;

    public SearchShortcutManager(Context context, IntConsumer refresh) {
        this.context = context;
        this.refresh = refresh;
        shortcuts = new SearchShortcuts(AppPrefs.instance(context));
    }

    public List<SettingsItem> items() {
        List<SettingsItem> items = new ArrayList<>();
        items.add(new SettingsItem(context.getString(R.string.shortcut_add), () -> edit(-1), R.drawable.icon_add_search));
        for (int i = 0; i < shortcuts.queries().size(); i++) {
            int index = i;
            items.add(new SettingsItem(shortcuts.queries().get(i), () -> actions(index), R.drawable.settings_search));
        }
        return items;
    }

    private void edit(int index) {
        boolean add = index == -1;
        SimpleEditDialog.show(context, context.getString(add ? R.string.shortcut_add : R.string.shortcut_edit),
                context.getString(R.string.shortcut_hint), add ? null : shortcuts.queries().get(index), input -> {
                    int error = shortcuts.edit(index, input);
                    if (error != 0) {
                        MessageHelpers.showMessage(context, context.getString(error));
                        return false;
                    }
                    save(index + 1);
                    return true;
                });
    }

    private void actions(int index) {
        String query = shortcuts.queries().get(index);
        List<Integer> actions = new ArrayList<>();
        actions.add(R.string.shortcut_edit);
        if (index > 0) actions.add(R.string.shortcut_up);
        if (index + 1 < shortcuts.queries().size()) actions.add(R.string.shortcut_down);
        actions.add(R.string.shortcut_delete);
        String[] labels = new String[actions.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = context.getString(actions.get(i));
        new AlertDialog.Builder(context, R.style.SearchShortcutDialog).setTitle(query)
                .setItems(labels, (dialog, which) -> {
                    int action = actions.get(which);
                    if (action == R.string.shortcut_edit) {
                        edit(index);
                    } else if (action == R.string.shortcut_delete) {
                        new AlertDialog.Builder(context, R.style.SearchShortcutDialog)
                                .setMessage(context.getString(R.string.shortcut_confirm, query))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(R.string.shortcut_delete, (d, w) -> {
                                    shortcuts.remove(index);
                                    save(Math.min(index + 1, shortcuts.queries().size()));
                                }).show();
                    } else {
                        int target = index + (action == R.string.shortcut_up ? -1 : 1);
                        shortcuts.move(index, target);
                        save(target + 1);
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void save(int position) {
        if (!shortcuts.save()) MessageHelpers.showMessage(context, context.getString(R.string.shortcut_changed));
        refresh.accept(position);
    }
}
