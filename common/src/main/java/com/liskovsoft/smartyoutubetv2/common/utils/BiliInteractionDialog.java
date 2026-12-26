package com.liskovsoft.smartyoutubetv2.common.utils;

import android.app.Activity;
import android.content.Context;

import android.app.AlertDialog;

import com.liskovsoft.bilibili.BiliCommentsService;
import com.liskovsoft.bilibili.BiliInteraction;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;

import java.util.concurrent.Callable;

/** Open on the dialog activity, not the player behind it. All UI callbacks run on the main thread. */
public final class BiliInteractionDialog {
    public interface Prompt {
        void show(BiliInteractionDialog dialog);
    }

    private static boolean submitting;
    private final Context context;
    private final String video;
    private final BiliInteraction action;

    private BiliInteractionDialog(Context context, String title) {
        this.context = context;
        video = title;
        action = new BiliInteraction();
    }

    public static void open(Context context, String title, Prompt prompt) {
        if (!(context instanceof Activity) || !Utils.checkActivity((Activity) context)) return;
        if (submitting) {
            MessageHelpers.showMessage(context, "正在送出，請稍候");
            return;
        }
        try {
            prompt.show(new BiliInteractionDialog(context, title));
        } catch (IllegalStateException unavailable) {
            MessageHelpers.showMessage(context, unavailable.getMessage());
        }
    }

    public void coin(String id) {
        new AlertDialog.Builder(context)
                .setTitle("選擇投幣數量")
                .setItems(new String[]{"1 枚硬幣", "2 枚硬幣"}, (dialog, index) -> {
                    int count = index + 1;
                    confirm("投 " + count + " 枚硬幣", "投幣後無法撤回。", () -> action.coin(id, count), null);
                })
                .setNegativeButton("取消", null).show();
    }

    public void triple(String id) {
        confirm("一鍵三連", "按讚、收藏並投幣，最多扣除 2 枚硬幣。投幣後無法撤回。", () -> action.triple(id), null);
    }

    public void followSeason(String key, boolean follow, Runnable onSuccess) {
        confirm(follow ? "追番" : "取消追番", follow ? "加入我的追番。" : "從我的追番移除。",
                () -> action.followSeason(key, follow), onSuccess);
    }

    public void notInterested(String id, String trackId, Runnable onSuccess) {
        confirm("不感興趣", "向 Bilibili 回報，減少推薦這類內容。", () -> action.notInterested(id, trackId), onSuccess);
    }

    public void compose(String key, CommentItem selected, Runnable onSuccess) {
        String label = selected == null ? "發表留言" : "回覆 " + selected.getAuthorName();
        String selectedKey = selected == null ? null : selected.getNestedCommentsKey();
        SimpleEditDialog.show(context, label, "輸入留言，下一步確認", null, input -> {
            try {
                String text = BiliCommentsService.message(input);
                String quote = selected == null ? "" : "原留言：" + selected.getMessage() + "\n";
                confirm(label, quote + "將公開發表：\n" + text, () -> action.comment(key, selectedKey, text), onSuccess);
                return true;
            } catch (IllegalArgumentException invalid) {
                MessageHelpers.showMessage(context, invalid.getMessage());
                return false;
            }
        });
    }

    private void confirm(String label, String detail, Callable<String> send, Runnable onSuccess) {
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("確認" + label + "？")
                .setMessage("帳號 UID " + action.mid() + "\n" + video + "\n\n" + detail)
                .setNegativeButton("取消", null)
                .setPositiveButton("確認送出", null).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (!dialog.isShowing() || submitting) return;
            button.setEnabled(false);
            dialog.dismiss();
            submitting = true;
            MessageHelpers.showMessage(context, "正在送出…");
            RxHelper.execute(RxHelper.fromCallable(send), result -> {
                submitting = false;
                if (!action.mid().equals(BiliSignInService.instance().mid())) {
                    MessageHelpers.showMessage(context, "帳號已變更，請核對原帳號的操作結果");
                    return;
                }
                if (onSuccess != null) onSuccess.run();
                MessageHelpers.showMessage(context, result);
            }, error -> {
                submitting = false;
                MessageHelpers.showLongMessage(context, error.getMessage());
            });
        });
    }
}
