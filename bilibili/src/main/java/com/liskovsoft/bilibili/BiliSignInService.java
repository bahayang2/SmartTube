package com.liskovsoft.bilibili;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.liskovsoft.mediaserviceinterfaces.SignInService;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

import org.json.JSONException;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.TimeoutException;

import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;

public final class BiliSignInService implements SignInService {
    private static final BiliSignInService INSTANCE = new BiliSignInService();
    private final CopyOnWriteArraySet<OnAccountChange> listeners = new CopyOnWriteArraySet<>();
    private volatile BiliAccounts accounts = new BiliAccounts();
    private BiliAccountStore store;
    private long revision;

    private BiliSignInService() {}

    public static BiliSignInService instance() {
        return INSTANCE;
    }

    public static void init(Context context) {
        INSTANCE.restore(context);
    }

    private synchronized void restore(Context context) {
        if (store != null) {
            return;
        }
        try {
            store = new BiliAccountStore(context);
            accounts = store.read();
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException unavailable) {
            // A corrupt or unavailable keystore must never cause a plaintext fallback.
            accounts = new BiliAccounts();
        }
    }

    BiliSession currentSession() {
        return accounts.current();
    }

    public String cookie() {
        BiliSession session = accounts.current();
        return session == null ? "" : session.cookie;
    }

    public String mid() {
        BiliSession session = accounts.current();
        return session == null ? "" : session.mid;
    }

    public String csrf() {
        BiliSession session = accounts.current();
        return session == null ? "" : session.csrf;
    }

    @Override public boolean isSigned() { return accounts.current() != null; }
    @Override public List<Account> getAccounts() { return accounts.profiles(); }
    @Override public Account getSelectedAccount() { return accounts.selectedAccount(); }
    @Override public String printDebugInfo() { return isSigned() ? "signed" : "guest"; }

    @Override
    public void addOnAccountChange(OnAccountChange listener) {
        listeners.add(listener);
    }

    @Override
    public synchronized void selectAccount(Account account) {
        BiliAccounts next = new BiliAccounts(accounts);
        if (!next.select(account)) {
            throw new IllegalStateException("帳號已失效，請重新登入");
        }
        if (next.current() != accounts.current()) {
            commit(next);
        }
    }

    @Override
    public synchronized void removeAccount(Account account) {
        BiliAccounts next = new BiliAccounts(accounts);
        BiliSession removed = next.remove(account);
        if (removed != null) {
            commit(next);
            Schedulers.io().scheduleDirect(() -> BiliPassport.logout(removed));
        }
    }

    private void commit(BiliAccounts next) {
        try {
            if (store == null) {
                throw new IOException();
            }
            store.write(next);
        } catch (GeneralSecurityException | IOException | JSONException | RuntimeException failure) {
            throw new IllegalStateException("無法安全儲存帳號");
        }
        accounts = next;
        revision++;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            notifyChange(next);
        } else {
            new Handler(Looper.getMainLooper()).post(() -> notifyChange(next));
        }
    }

    private void notifyChange(BiliAccounts snapshot) {
        Account selected = snapshot.selectedAccount();
        for (OnAccountChange listener : listeners) {
            if (accounts != snapshot) {
                return;
            }
            listener.onAccountChanged(selected);
        }
    }

    /** One local-only QR URL, then an empty string when scanned. Completion means verified and saved. */
    @Override
    public Observable<String> signInObserve() {
        return Observable.defer(() -> {
            final long attempt;
            synchronized (this) {
                attempt = ++revision;
            }
            return Observable.<String>create(emitter -> {
                try {
                    BiliSession session = BiliPassport.login(emitter);
                    synchronized (this) {
                        if (emitter.isDisposed()) {
                            return;
                        }
                        if (attempt != revision) {
                            throw new IOException();
                        }
                        BiliAccounts next = new BiliAccounts(accounts);
                        next.add(session);
                        commit(next);
                    }
                    emitter.onComplete();
                } catch (TimeoutException expired) {
                    emitter.tryOnError(new TimeoutException("QR Code 已過期"));
                } catch (InterruptedException | IOException | JSONException | RuntimeException failure) {
                    // Never pass the request URL, response, or exception chain to the UI or Rx logs.
                    emitter.tryOnError(new IOException("登入失敗，請重新取得 QR Code"));
                }
            }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread());
        });
    }

    public static Bitmap qrBitmap(String url) {
        final int size = 512;
        try {
            BitMatrix matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565);
        } catch (WriterException | IllegalArgumentException invalid) {
            throw new IllegalStateException("無法產生 QR Code");
        }
    }
}
