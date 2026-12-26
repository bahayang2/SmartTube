package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.bilibili.BiliFollowTags;
import com.liskovsoft.bilibili.BiliFollowTags.Groups;
import com.liskovsoft.bilibili.BiliFollowTags.Member;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import io.reactivex.disposables.Disposable;

public final class BiliFollowGroups {
    private static boolean sending;
    private final Activity activity;
    private final BiliFollowTags tags = new BiliFollowTags();

    private BiliFollowGroups(Activity activity) {
        this.activity = activity;
    }

    public static void show(Context context) {
        open(context, dialog -> dialog.load(dialog.tags::list, dialog::menu));
    }

    public static void assign(Context context, String owner, String mid, String name) {
        open(context, dialog -> {
            if (!dialog.tags.owner().equals(owner)) throw new IllegalStateException("帳號已變更，請重新開啟關注清單");
            dialog.load(dialog.tags::list, groups -> dialog.choose(groups, mid, name));
        });
    }

    private static void open(Context context, Consumer<BiliFollowGroups> start) {
        if (!(context instanceof Activity) || !Utils.checkActivity((Activity) context)) return;
        try {
            if (sending) throw new IllegalStateException("正在儲存分組，請稍候");
            start.accept(new BiliFollowGroups((Activity) context));
        } catch (IllegalStateException unavailable) {
            MessageHelpers.showMessage(context, unavailable.getMessage());
        }
    }

    private boolean active() {
        if (!Utils.checkActivity(activity)) return false;
        try {
            tags.check();
            return true;
        } catch (IllegalStateException changed) {
            MessageHelpers.showMessage(activity, changed.getMessage());
            return false;
        }
    }

    private <T> void load(Callable<T> read, Consumer<T> display) {
        if (!active()) return;
        AlertDialog loading = new AlertDialog.Builder(activity).setMessage("正在讀取關注分組…")
                .setNegativeButton("取消", null).show();
        Disposable request = RxHelper.execute(RxHelper.fromCallable(read), result -> {
            if (!loading.isShowing()) return;
            loading.dismiss();
            if (active()) display.accept(result);
        }, error -> {
            loading.dismiss();
            if (active()) MessageHelpers.showLongMessage(activity, error.getMessage());
        });
        loading.setOnDismissListener(dialog -> request.dispose());
    }

    private void menu(Groups groups) {
        List<String> ids = new ArrayList<>(groups.names.keySet());
        List<String> labels = new ArrayList<>();
        labels.add("建立分組");
        labels.add("設定 UP 主的分組");
        for (String id : ids) {
            labels.add(groups.names.get(id) + "（" + groups.counts.get(id) + "）"
                    + (groups.editable(id) ? " · 改名" : " · 系統分組"));
        }
        new AlertDialog.Builder(activity).setTitle("關注分組 · UID " + tags.owner())
                .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                    if (!active()) return;
                    if (index == 0) edit(groups, null);
                    else if (index == 1) load(tags::following, list -> followers(groups, list));
                    else {
                        String id = ids.get(index - 2);
                        if (groups.editable(id)) edit(groups, id);
                        else {
                            MessageHelpers.showMessage(activity, "系統分組無法改名");
                            menu(groups);
                        }
                    }
                }).setNegativeButton("關閉", null).show();
    }

    private void edit(Groups groups, String id) {
        String title = id == null ? "建立分組" : "重新命名分組";
        SimpleEditDialog.show(activity, title, "輸入 1 至 16 個字", groups.names.get(id), input -> {
            try {
                String name = groups.validateName(id, input);
                String before = id == null ? "" : "「" + groups.names.get(id) + "」改為";
                confirm(title, before + "「" + name + "」", () -> tags.save(groups, id, name));
                return true;
            } catch (IllegalArgumentException invalid) {
                MessageHelpers.showMessage(activity, invalid.getMessage());
                return false;
            }
        });
    }

    private void followers(Groups groups, List<MediaItem> list) {
        if (list.isEmpty()) {
            MessageHelpers.showMessage(activity, "目前沒有關注的 UP 主");
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            MediaItem item = list.get(i);
            labels[i] = item.getTitle() + " · UID " + item.getChannelId();
        }
        new AlertDialog.Builder(activity).setTitle("選擇已關注的 UP 主")
                .setItems(labels, (dialog, i) -> choose(groups, list.get(i).getChannelId(), list.get(i).getTitle()))
                .setNegativeButton("取消", null).show();
    }

    private void choose(Groups groups, String mid, String name) {
        if (!active()) return;
        List<String> ids = new ArrayList<>();
        for (String id : groups.names.keySet()) if (groups.editable(id)) ids.add(id);
        if (ids.isEmpty()) {
            MessageHelpers.showMessage(activity, "請先建立自訂分組");
            edit(groups, null);
            return;
        }
        load(() -> tags.member(groups, mid), member -> {
            String[] labels = new String[ids.size()];
            boolean[] checked = new boolean[ids.size()];
            for (int i = 0; i < ids.size(); i++) {
                labels[i] = groups.names.get(ids.get(i));
                checked[i] = member.selected.contains(ids.get(i));
            }
            Set<String> selected = new LinkedHashSet<>(member.selected);
            new AlertDialog.Builder(activity).setTitle(name + " · 選擇分組（可複選）")
                    .setMultiChoiceItems(labels, checked, (dialog, i, on) -> {
                        if (on) selected.add(ids.get(i));
                        else selected.remove(ids.get(i));
                    })
                    .setPositiveButton("下一步", (dialog, which) -> review(groups, member, name, selected))
                    .setNegativeButton("取消", null).show();
        });
    }

    private void review(Groups groups, Member member, String name, Set<String> selected) {
        if (member.selected.equals(selected)) {
            MessageHelpers.showMessage(activity, "分組沒有變更");
            return;
        }
        String detail = name + "（UID " + member.mid + "）\n原分組：" + names(groups, member.selected)
                + "\n新分組：" + names(groups, selected) + (member.special ? "\n保留特別關注" : "");
        confirm("變更關注分組", detail, () -> tags.assign(member, selected));
    }

    private static String names(Groups groups, Set<String> selected) {
        List<String> labels = new ArrayList<>();
        for (String id : selected) labels.add(groups.names.get(id));
        return labels.isEmpty() ? "未分組" : String.join("、", labels);
    }

    private void confirm(String title, String detail, Callable<Groups> write) {
        if (!active()) return;
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("確認" + title + "？")
                .setMessage("帳號 UID " + tags.owner() + "\n\n" + detail)
                .setNegativeButton("取消", null).setPositiveButton("確認送出", null).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (sending || !dialog.isShowing()) return;
            dialog.dismiss();
            if (!active()) return;
            sending = true;
            MessageHelpers.showMessage(activity, "正在儲存分組…");
            RxHelper.execute(RxHelper.fromCallable(write), groups -> {
                sending = false;
                if (!active()) return;
                MessageHelpers.showMessage(activity, "已更新關注分組");
                menu(groups);
            }, error -> {
                sending = false;
                if (active()) MessageHelpers.showLongMessage(activity, "請重新整理分組後核對結果：" + error.getMessage());
            });
        });
    }
}
