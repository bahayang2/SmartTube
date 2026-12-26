package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.WindowManager;
import android.widget.ListView;

import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.bilibili.BiliSocialAccount;
import com.liskovsoft.bilibili.BiliSocialArticle;
import com.liskovsoft.bilibili.BiliSocialFeed;
import com.liskovsoft.bilibili.BiliSocialFeed.Post;
import com.liskovsoft.bilibili.BiliSocialInbox;
import com.liskovsoft.bilibili.BiliSocialInbox.Entry;
import com.liskovsoft.bilibili.BiliSocialInbox.Kind;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import io.reactivex.Single;
import io.reactivex.SingleObserver;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.disposables.SerialDisposable;
import io.reactivex.schedulers.Schedulers;

public final class BiliSocial {
    private static Disposable sending;
    private final Activity activity;
    private final BiliSocialAccount account;

    private BiliSocial(Activity activity) {
        this.activity = activity;
        account = BiliSignInService.instance().isSigned() ? new BiliSocialAccount() : null;
    }

    public static void show(Context context) {
        if (!(context instanceof Activity)) return;
        Activity activity = (Activity) context;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            new BiliSocial(activity).menu();
        } catch (IllegalStateException expired) {
            new AlertDialog.Builder(activity).setMessage("登入狀態已變更，請重新開啟。")
                    .setNegativeButton("返回", null).show();
        }
    }

    private void menu() {
        list("動態與訊息", new String[]{"圖文與轉發", "專欄排行", "私訊", "通知"}, index -> {
            if (index == 1) {
                load("專欄排行", BiliSocialArticle::rank, articles -> {
                    String[] labels = new String[articles.size()];
                    for (int i = 0; i < labels.length; i++) labels[i] = articles.get(i).title;
                    list("專欄排行", labels, i -> article(articles.get(i)));
                });
            } else if (account == null) {
                notice("請先登入 Bilibili", "請返回主選單，在帳號設定中登入後再開啟。");
            } else if (index == 0) {
                feed("");
            } else if (index == 2) {
                load("私訊", () -> BiliSocialInbox.sessions(account), rows -> entries("私訊", rows, true));
            } else {
                Kind[] kinds = Kind.values();
                String[] labels = new String[kinds.length];
                for (int i = 0; i < labels.length; i++) labels[i] = kinds[i].title;
                list("通知", labels, i -> load(labels[i], () -> BiliSocialInbox.notifications(account, kinds[i]),
                        rows -> entries(labels[i], rows, false)));
            }
        });
    }

    private void entries(String title, List<Entry> rows, boolean sessions) {
        String[] labels = new String[rows.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = rows.get(i).label();
        list(title, labels, i -> {
            Entry row = rows.get(i);
            if (sessions) {
                load(row.title, () -> BiliSocialInbox.messages(account, row.talker), messages -> {
                    if (messages.isEmpty()) {
                        notice(row.title, "目前沒有訊息");
                        return;
                    }
                    BiliSocialReader reader = new BiliSocialReader(activity);
                    for (Entry message : messages) {
                        reader.heading(message.title);
                        reader.text(message.body);
                        reader.image(message.image);
                    }
                    reader.show(row.title, true);
                });
            } else {
                BiliSocialReader reader = new BiliSocialReader(activity);
                reader.text(row.body);
                reader.image(row.image);
                reader.show(row.title, false);
            }
        });
    }

    private void feed(String offset) {
        load("圖文與轉發", () -> BiliSocialFeed.load(offset), page -> {
            List<String> labels = new ArrayList<>();
            for (Post post : page.posts) labels.add(post.label());
            if (!page.next.isEmpty()) labels.add("下一頁");
            list("圖文與轉發", labels.toArray(new String[0]), i -> {
                if (i == page.posts.size()) feed(page.next);
                else read(page.posts.get(i));
            });
        });
    }

    private void read(Post post) {
        BiliSocialReader reader = new BiliSocialReader(activity);
        Post full = null;
        for (Post item = post; item != null; item = item.original) {
            if (item != post) reader.heading("轉發自　" + item.author);
            reader.heading(item.title);
            reader.text(item.body);
            if (item.body.isEmpty() && item.title.isEmpty() && item.images.isEmpty()) {
                reader.text("此類動態目前無法顯示內容");
            }
            for (String image : item.images) reader.image(image);
            if (item.opus || !item.article.isEmpty()) full = item;
        }
        if (full != null) {
            Post target = full;
            reader.action("閱讀全文", () -> article(new BiliSocialArticle(target)));
        }
        if (!post.id.isEmpty()) reader.forward(() -> confirm(post));
        reader.show(post.author.isEmpty() ? "動態" : post.author, false);
    }

    private void article(BiliSocialArticle article) {
        load("閱讀全文", article::read, parts -> {
            BiliSocialReader reader = new BiliSocialReader(activity);
            for (BiliSocialArticle.Part part : parts) {
                if (part.html) reader.html(part.text);
                else reader.text(part.text);
                reader.image(part.image);
            }
            reader.show(article.title, false);
        });
    }

    private void confirm(Post post) {
        if (!current() || sending != null) return;
        String message = "帳號 UID " + account.mid() + " 將以「轉發動態」公開分享：\n" + preview(post.label());
        confirmForward(activity, message, () -> send(new BiliSocialAccount.PostTarget(post)));
    }

    static void confirmForward(Activity activity, String message, Runnable submit) {
        AlertDialog dialog = open(new AlertDialog.Builder(activity).setTitle("確認公開轉發？")
                .setMessage(message)
                .setNegativeButton("取消", null).setPositiveButton("公開轉發", null));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (!dialog.isShowing() || !button.isEnabled()) return;
            button.setEnabled(false);
            dialog.dismiss();
            submit.run();
        });
    }

    private void send(BiliSocialAccount.PostTarget target) {
        if (!current() || sending != null) return;
        AlertDialog progress = open(new AlertDialog.Builder(activity).setTitle("正在轉發…").setCancelable(false));
        // Closing the screen cannot undo a submitted repost. Keep it single-flight until the result.
        Single.fromCallable(() -> {
            account.forward(target);
            return true;
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(new SingleObserver<Boolean>() {
                    @Override public void onSubscribe(Disposable request) { sending = request; }
                    @Override public void onSuccess(Boolean ok) { sent(progress, true); }
                    @Override public void onError(Throwable error) { sent(progress, false); }
                });
    }

    private void sent(AlertDialog progress, boolean success) {
        sending = null;
        if (!alive() || !progress.isShowing()) return;
        progress.dismiss();
        if (success && account.current()) notice("轉發成功", "已分享到你的動態");
        else notice("無法確認轉發結果", "請先到原帳號核對動態，避免重複轉發。");
    }

    private <T> void load(String title, Callable<T> task, Consumer<T> display) {
        if (!current()) return;
        SerialDisposable request = new SerialDisposable();
        AlertDialog progress = open(new AlertDialog.Builder(activity).setTitle(title)
                .setMessage("正在讀取…").setNegativeButton("取消", null), request::dispose);
        request.set(Single.fromCallable(() -> {
            try {
                return task.call();
            } catch (Exception error) {
                // Never pass server messages, URLs or personal content to Rx error handlers.
                throw new IllegalStateException("讀取失敗");
            }
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(value -> {
            if (!alive() || !progress.isShowing()) return;
            progress.dismiss();
            if (current()) display.accept(value);
        }, error -> {
            if (!alive() || !progress.isShowing()) return;
            progress.dismiss();
            if (current()) open(new AlertDialog.Builder(activity).setTitle(title)
                    .setMessage("無法讀取。請檢查網路和登入狀態，或稍後再試。")
                    .setNegativeButton("返回", null).setPositiveButton("重試", (d, i) -> load(title, task, display)));
        }));
    }

    private void list(String title, String[] labels, IntConsumer selected) {
        if (labels.length == 0) {
            notice(title, "目前沒有可顯示的項目");
            return;
        }
        for (int i = 0; i < labels.length; i++) labels[i] = preview(labels[i]);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity).setTitle(title)
                .setItems(labels, null).setNegativeButton("返回", null);
        AlertDialog dialog = account == null ? builder.show() : open(builder);
        ListView list = dialog.getListView();
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (current()) selected.accept(position);
        });
        list.requestFocus();
        list.setSelection(0);
    }

    private static String preview(String text) {
        String line = text.replace('\n', ' ').replace('\r', ' ');
        return line.length() > 72 ? line.substring(0, 72) + "…" : line;
    }

    private boolean alive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private boolean current() {
        if (!alive()) return false;
        if (account == null ? !BiliSignInService.instance().isSigned() : account.current()) return true;
        notice("帳號已變更", "請返回主選單，重新開啟動態與訊息。");
        return false;
    }

    private void notice(String title, String message) {
        open(new AlertDialog.Builder(activity).setTitle(title).setMessage(message).setNegativeButton("返回", null));
    }

    static AlertDialog open(AlertDialog.Builder builder) {
        return open(builder, null);
    }

    static AlertDialog open(AlertDialog.Builder builder, Runnable cleanup) {
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        MediaServiceManager service = MediaServiceManager.instance();
        MediaServiceManager.AccountChangeListener changed = account -> dialog.dismiss();
        dialog.setOnDismissListener(ignored -> {
            service.removeAccountListener(changed);
            if (cleanup != null) cleanup.run();
        });
        dialog.show();
        service.addAccountListener(changed);
        return dialog;
    }
}
