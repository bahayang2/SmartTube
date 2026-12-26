package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.AccountsData;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.security.GeneralSecurityException;

public final class BiliHandoff implements Application.ActivityLifecycleCallbacks, BiliHandoffProtocol.Receiver {
    private static WeakReference<BiliHandoff> session = new WeakReference<>(null);
    private final Application app;
    private final ConnectivityManager network;
    private final Network route;
    private final LinkAddress link;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BiliHandoffProtocol protocol = new BiliHandoffProtocol(this, SystemClock::elapsedRealtime);
    private final BiliHandoffPlayer player = new BiliHandoffPlayer();
    private final Runnable check = this::check;
    private final Runnable leave = this::stop;
    private final MediaServiceManager.AccountChangeListener changed = account -> stop();
    private Activity screen;
    private AlertDialog dialog;
    private BiliHandoffServer server;
    private boolean approved;

    public static void show(Context context) {
        if (!(context instanceof Activity)) return;
        Activity activity = (Activity) context;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        BiliHandoff current = session.get();
        if (current != null) {
            if (current.dialog == null) {
                current.showDialog(new AlertDialog.Builder(activity).setTitle("手機已配對")
                        .setMessage("中斷後，手機必須重新掃碼配對。")
                        .setPositiveButton("中斷連線", (d, i) -> current.stop())
                        .setNegativeButton("保持連線", null), false);
            }
            return;
        }
        new AlertDialog.Builder(activity).setTitle("手機投放與遙控")
                .setMessage("允許同一區域網路的一支手機選片並控制投放的影片。配對最長兩小時，離開應用程式即中斷。")
                .setNegativeButton("取消", null)
                .setPositiveButton("開始配對", (d, i) -> {
                    if (session.get() == null && !activity.isFinishing() && !activity.isDestroyed()) {
                        new BiliHandoff(activity).start();
                    }
                }).show();
    }

    private BiliHandoff(Activity activity) {
        screen = activity;
        app = activity.getApplication();
        network = app.getSystemService(ConnectivityManager.class);
        route = network.getActiveNetwork();
        link = localAddress();
    }

    private LinkAddress localAddress() {
        if (route == null || !route.equals(network.getActiveNetwork())) return null;
        NetworkCapabilities caps = network.getNetworkCapabilities(route);
        if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return null;
        LinkProperties properties = network.getLinkProperties(route);
        if (properties == null) return null;
        for (LinkAddress address : properties.getLinkAddresses()) {
            if (address.getAddress() instanceof Inet4Address && address.getAddress().isSiteLocalAddress()
                    && address.getPrefixLength() >= 8 && address.getPrefixLength() <= 31) return address;
        }
        return null;
    }

    private boolean available() {
        return link != null && screen != null && !screen.isFinishing() && !screen.isDestroyed()
                && !screen.isInPictureInPictureMode() && allowedScreen(screen)
                && app.getSystemService(PowerManager.class).isInteractive()
                && !app.getSystemService(KeyguardManager.class).isKeyguardLocked()
                && AccountsData.instance(app).isPasswordAccepted() && !GeneralData.instance(app).isChildModeEnabled()
                && link.equals(localAddress());
    }

    private boolean allowedScreen(Activity activity) {
        ViewManager manager = ViewManager.instance(app);
        return activity.getClass() == manager.getActivity(BrowseView.class)
                || activity.getClass() == manager.getActivity(PlaybackView.class);
    }

    private void start() {
        if (!available()) {
            message(link == null ? "請連上同一個 Wi-Fi 或有線區域網路，並關閉 VPN。" : "目前無法在此畫面或帳號配對。");
            return;
        }
        session = new WeakReference<>(this);
        app.registerActivityLifecycleCallbacks(this);
        MediaServiceManager.instance().addAccountListener(changed);
        showDialog(new AlertDialog.Builder(screen).setTitle("正在建立安全連線…")
                .setNegativeButton("取消", (d, i) -> stop()), true);
        main.postDelayed(check, 500);
        new Thread(this::serve, "Bili TV handoff").start();
    }

    private void serve() {
        try (BiliHandoffServer opened = new BiliHandoffServer(protocol, main::post, new BiliHandoffTls())) {
            String offer = opened.bind((Inet4Address) link.getAddress());
            Bitmap qr = BiliSignInService.qrBitmap(offer);
            main.post(() -> ready(opened, qr));
            opened.listen(link.getPrefixLength());
        } catch (GeneralSecurityException | IOException | RuntimeException error) {
            main.post(() -> {
                if (session.get() == this) {
                    message("安全連線已中斷，請重新配對。");
                    stop();
                }
            });
        }
    }

    private void ready(BiliHandoffServer opened, Bitmap qr) {
        if (session.get() != this || !available() || dialog == null || !dialog.isShowing()) {
            opened.close();
            stop();
            return;
        }
        server = opened;
        ImageView image = new ImageView(screen);
        image.setImageBitmap(qr);
        image.setAdjustViewBounds(true);
        image.setMaxHeight(screen.getResources().getDisplayMetrics().heightPixels / 2);
        image.setContentDescription("一次性配對碼");
        showDialog(new AlertDialog.Builder(screen).setTitle("用 BiliTube 手機版掃碼")
                .setMessage("配對碼三分鐘內有效，請勿分享。掃碼後請在電視上確認。")
                .setView(image).setNegativeButton("取消配對", (d, i) -> stop()), true);
    }

    @Override public void confirm(InetAddress phone) {
        if (!available() || dialog == null || !dialog.isShowing()) {
            stop();
            return;
        }
        showDialog(new AlertDialog.Builder(screen).setTitle("允許這支手機投放與遙控？")
                .setMessage("手機位址：" + phone.getHostAddress() + "\n如果不是您剛才掃碼的手機，請拒絕。")
                .setNegativeButton("拒絕", null)
                .setPositiveButton("允許", (d, i) -> {
                    if (session.get() == this && available() && protocol.approve()) {
                        approved = true;
                        message("已配對，請用手機選片。回到此設定可中斷連線。");
                    } else stop();
                }), true);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private void showDialog(AlertDialog.Builder builder, boolean pairing) {
        if (dialog != null) dialog.dismiss();
        dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> {
            if (dialog != d) return;
            dialog = null;
            if (pairing && !approved) stop();
        });
        dialog.show();
    }

    private boolean canDispatch() {
        return approved && dialog == null && available() && screen.hasWindowFocus();
    }

    @Override public boolean play(String bvid) {
        if (!canDispatch()) return false;
        player.open(screen, bvid);
        return true;
    }

    @Override public boolean control(BiliHandoffProtocol.Control action) {
        return canDispatch() && player.control(screen, action);
    }

    private void check() {
        if (protocol.remaining() <= 0 || (screen != null && !available())) {
            if (screen != null) message("手機連線已結束，請重新配對。");
            stop();
            return;
        }
        if (screen != null) player.update(screen, protocol);
        main.postDelayed(check, 500);
    }

    private void message(String text) {
        Toast.makeText(app, text, Toast.LENGTH_LONG).show();
    }

    private void stop() {
        if (session.get() != this) return;
        session.clear();
        app.unregisterActivityLifecycleCallbacks(this);
        MediaServiceManager.instance().removeAccountListener(changed);
        main.removeCallbacks(check);
        main.removeCallbacks(leave);
        protocol.close();
        if (server != null) server.close();
        if (dialog != null) dialog.dismiss();
        dialog = null;
        screen = null;
    }

    @Override public void onActivityPaused(Activity activity) {
        if (screen != activity) return;
        screen = null;
        // Never dispatch during the Browse → Playback gap. Pairing cannot cross screens.
        if (!approved || dialog != null) stop();
        else main.postDelayed(leave, 1_500);
    }

    @Override public void onActivityResumed(Activity activity) {
        main.removeCallbacks(leave);
        screen = activity;
        if (!available()) stop();
    }

    @Override public void onActivityDestroyed(Activity activity) { if (screen == activity) stop(); }
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) { if (screen == null) stop(); }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
}
