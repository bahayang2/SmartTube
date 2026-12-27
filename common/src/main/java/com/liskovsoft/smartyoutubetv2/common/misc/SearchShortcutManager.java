package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;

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
            items.add(new SettingsItem(shortcuts.queries().get(i), () -> actions(index), R.drawable.desk_icon_search));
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

    private AlertDialog.Builder dialogBuilder() {
        int theme = DesktopThemes.color(context, R.attr.deskPanel) == 0 ?
                R.style.SearchShortcutDialog : R.style.DesktopSearchDialog;
        return new AlertDialog.Builder(context, theme);
    }

    private void actions(int index) {
        String query = shortcuts.queries().get(index);
        List<Integer> actions = new ArrayList<>();
        actions.add(R.string.shortcut_edit);
        if (shortcuts.queries().size() > 1) actions.add(R.string.shortcut_reorder);
        actions.add(R.string.shortcut_delete);
        String[] labels = new String[actions.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = context.getString(actions.get(i));
        dialogBuilder().setTitle(query)
                .setItems(labels, (dialog, which) -> {
                    int action = actions.get(which);
                    if (action == R.string.shortcut_edit) {
                        edit(index);
                    } else if (action == R.string.shortcut_delete) {
                        dialogBuilder()
                                .setMessage(context.getString(R.string.shortcut_confirm, query))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(R.string.shortcut_delete, (d, w) -> {
                                    shortcuts.remove(index);
                                    save(Math.min(index + 1, shortcuts.queries().size()));
                                }).show();
                    } else {
                        reorder(index);
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void reorder(int index) {
        AlertDialog.Builder builder = dialogBuilder();
        ArrayAdapter<String> rows = new ArrayAdapter<>(builder.getContext(),
                android.R.layout.simple_list_item_single_choice, shortcuts.queries());
        AlertDialog dialog = builder.setTitle(R.string.shortcut_moving).setSingleChoiceItems(rows, index, null).show();
        ListView list = dialog.getListView();
        list.requestFocus();
        list.setSelection(index);

        class Reorder implements AdapterView.OnItemClickListener, View.OnKeyListener {
            int position = index;
            boolean moving = true;

            @Override
            public void onItemClick(AdapterView<?> parent, View view, int selected, long id) {
                position = selected;
                moving = !moving;
                dialog.setTitle(moving ? R.string.shortcut_moving : R.string.shortcut_pick);
                if (!moving) {
                    list.clearChoices();
                    rows.notifyDataSetChanged();
                }
                list.setSelection(position);
            }

            @Override
            public boolean onKey(View view, int key, KeyEvent event) {
                if (!moving || (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN)) return false;
                int target = position + (key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (event.getAction() == KeyEvent.ACTION_DOWN && target >= 0 && target < rows.getCount()) {
                    shortcuts.move(position, target);
                    position = target;
                    rows.notifyDataSetChanged();
                    list.setItemChecked(target, true);
                    list.setSelection(target);
                }
                return true;
            }
        }
        Reorder reorder = new Reorder();
        list.setOnItemClickListener(reorder);
        list.setOnKeyListener(reorder);
        dialog.setOnCancelListener(d -> save(reorder.position + 1));
    }

    private void save(int position) {
        if (!shortcuts.save()) MessageHelpers.showMessage(context, context.getString(R.string.shortcut_changed));
        refresh.accept(position);
    }
}
