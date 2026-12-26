package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.app.Activity;
import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.bilibili.DanmakuSend;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;

import java.util.function.BooleanSupplier;

final class DanmakuSendDialog {
    private static boolean submitting;

    static void show(Context context, String id, long position, BooleanSupplier current) {
        if (!(context instanceof Activity) || ((Activity) context).isFinishing() || submitting) return;
        DanmakuSend send;
        try {
            send = new DanmakuSend(id, position);
        } catch (IllegalStateException error) {
            MessageHelpers.showMessage(context, error.getMessage());
            return;
        }
        SimpleEditDialog.show(context, "輸入彈幕", "", input -> {
            String text;
            try {
                text = DanmakuSend.validate(input, id.startsWith("live:"));
            } catch (IllegalArgumentException invalid) {
                MessageHelpers.showMessage(context, invalid.getMessage());
                return false;
            }
            AlertDialog confirm = new AlertDialog.Builder(context).setTitle("確認公開發送彈幕？")
                    .setMessage(send.target() + "\n\n" + text)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("確認發送", (dialog, which) -> {
                        if (submitting) return;
                        if (!current.getAsBoolean()) {
                            MessageHelpers.showMessage(context, "播放內容已變更，已取消發送");
                            return;
                        }
                        submitting = true;
                        RxHelper.execute(RxHelper.fromCallable(() -> send.sendConfirmed(text)), result -> {
                            submitting = false;
                            MessageHelpers.showMessage(context, result);
                        }, error -> {
                            submitting = false;
                            MessageHelpers.showLongMessage(context, "彈幕未確認送出，請先核對：" + error.getMessage());
                        });
                    }).show();
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
            return true;
        });
    }
}
