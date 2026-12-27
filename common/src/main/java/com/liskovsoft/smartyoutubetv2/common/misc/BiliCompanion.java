package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.liskovsoft.bilibili.BiliCatalog;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

public final class BiliCompanion {
    private static final String UPLOAD = "https://member.bilibili.com/platform/upload/video/frame";
    private static final String PROFILE = "https://account.bilibili.com/account/setting";

    public static List<SettingsItem> items(Context context) {
        List<SettingsItem> items = new ArrayList<>();
        items.add(new SettingsItem("動態與訊息", () -> BiliSocial.show(context), R.drawable.desk_icon_messages));
        items.add(new SettingsItem("關注分組", () -> BiliFollowGroups.show(context), R.drawable.desk_icon_groups));
        items.add(new SettingsItem("手機投屏與遙控", () -> BiliHandoff.show(context), R.drawable.desk_icon_cast));
        for (BiliCatalog catalog : BiliCatalog.values()) {
            int icon = catalog == BiliCatalog.COMICS ? R.drawable.desk_icon_comics :
                    catalog == BiliCatalog.COURSES ? R.drawable.desk_icon_courses : R.drawable.desk_icon_tickets;
            items.add(new SettingsItem(catalog == BiliCatalog.TICKETS ? "會員購票" : catalog.title,
                    () -> browse(context, catalog), icon));
        }
        items.add(new SettingsItem("掃碼投稿", () -> qr(context, "創作中心 · 影片投稿", UPLOAD), R.drawable.desk_icon_upload));
        items.add(new SettingsItem("掃碼編輯資料", () -> qr(context, "個人資料", PROFILE), R.drawable.desk_icon_edit));
        return items;
    }

    private static void browse(Context context, BiliCatalog catalog) {
        AlertDialog loading = new AlertDialog.Builder(context).setTitle(catalog.title)
                .setMessage("正在讀取…").setNegativeButton(android.R.string.cancel, null).show();
        Disposable action = Single.fromCallable(catalog::load).subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread()).subscribe(result -> {
                    if (!loading.isShowing()) return;
                    loading.dismiss();
                    if (result.isEmpty()) {
                        MessageHelpers.showMessage(context, "目前沒有可顯示的項目");
                        return;
                    }
                    String[] labels = result.values().toArray(new String[0]);
                    String[] urls = result.keySet().toArray(new String[0]);
                    new AlertDialog.Builder(context).setTitle(catalog.title + " · 選取後掃碼開啟官方頁面")
                            .setItems(labels, (dialog, i) -> qr(context, labels[i], urls[i]))
                            .setNegativeButton(android.R.string.cancel, null).show();
                }, error -> {
                    loading.dismiss();
                    MessageHelpers.showMessage(context, "無法讀取" + catalog.title + "，請稍後重試");
                });
        loading.setOnDismissListener(dialog -> action.dispose());
    }

    public static void showVideo(Context context, Video video) {
        if (video == null) return;
        if (video.videoId != null && video.videoId.matches("live:[1-9][0-9]*")) {
            qr(context, "直播間 · 禮物與粉絲牌", "https://live.bilibili.com/" + video.videoId.substring(5));
        } else if (video.channelId != null && video.channelId.matches("[1-9][0-9]*")) {
            qr(context, "UP 主空間 · 充電", "https://space.bilibili.com/" + video.channelId);
        } else {
            MessageHelpers.showMessage(context, "此內容無法開啟手機互動");
        }
    }

    public static void qr(Context context, String title, String url) {
        if (context instanceof Activity && ((Activity) context).isFinishing()) return;
        int size = Math.min(640, context.getResources().getDisplayMetrics().heightPixels / 2);
        Bitmap code;
        try {
            code = BiliSignInService.qrBitmap(url);
        } catch (IllegalStateException invalid) {
            MessageHelpers.showMessage(context, "無法建立 QR Code");
            return;
        }
        ImageView image = new ImageView(context);
        image.setImageBitmap(code);
        image.setContentDescription(title);
        image.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        image.setMaxHeight(size);
        image.setAdjustViewBounds(true);
        new AlertDialog.Builder(context).setTitle(title).setView(image)
                .setMessage("用手機掃碼開啟嗶哩嗶哩官方頁面。請在手機確認帳號與操作。")
                .setPositiveButton(android.R.string.ok, null).show();
    }
}
