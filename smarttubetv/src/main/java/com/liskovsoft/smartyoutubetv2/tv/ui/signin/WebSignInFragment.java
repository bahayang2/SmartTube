package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.webkit.CookieManagerCompat;
import androidx.webkit.Profile;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

public final class WebSignInFragment extends Fragment {
    private static final String PROFILE = "bilibili-login";
    private static final long SESSION_CHECK_MS = 1200;
    private final Runnable sessionCheck = () -> checkAccount(false);
    private FrameLayout container;
    private TextView status;
    private View verify;
    private View reload;
    private WebView web;
    private WebLoginCursor cursor;
    private CookieManager cookies;
    private WebStorage storage;
    private boolean touch;
    private Disposable verification;
    private boolean waitingForSession;
    private boolean failed;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        return inflater.inflate(R.layout.web_sign_in, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View root, Bundle state) {
        touch = ((SignInActivity) requireActivity()).isTouchUi();
        container = root.findViewById(R.id.login_container);
        container.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (touch && web != null) sizePage(getResources().getConfiguration());
        });
        status = root.findViewById(R.id.login_status);
        verify = root.findViewById(R.id.login_verify);
        reload = root.findViewById(R.id.login_reload);
        root.findViewById(R.id.login_back).setOnClickListener(v -> requireActivity().onBackPressed());
        verify.setOnClickListener(v -> checkAccount(true));
        reload.setOnClickListener(v -> start());
        start();
    }

    private void start() {
        if (verifying()) return;
        stopSessionChecks();
        status.setText(R.string.bili_web_loading);
        verify.setEnabled(false);
        reload.setEnabled(false);
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
                unavailable();
                return;
            }
            if (web == null) {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    web = new WebView(requireContext()) {
                        @Override
                        public boolean dispatchKeyEvent(KeyEvent event) {
                            return (cursor != null && cursor.dispatch(event)) || super.dispatchKeyEvent(event);
                        }
                    };
                    WebViewCompat.setProfile(web, PROFILE);
                    Profile profile = WebViewCompat.getProfile(web);
                    cookies = profile.getCookieManager();
                    storage = profile.getWebStorage();
                    configurePage();
                } else {
                    unavailable();
                    return;
                }
            }
            WebView current = web;
            current.stopLoading();
            storage.deleteAllData();
            cookies.removeAllCookies(removed -> {
                if (web != current) return;
                failed = false;
                reload.setEnabled(true);
                waitingForSession = true;
                current.loadUrl(WebLoginPolicy.START);
                scheduleSessionCheck();
            });
        } catch (RuntimeException unavailable) {
            unavailable();
        }
    }

    private void configurePage() {
        web.setSaveEnabled(false);
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        web.setWebViewClient(new LoginClient());
        if (!touch) {
            cursor = new WebLoginCursor(web, container.findViewById(R.id.login_cursor), reload);
        }
        container.addView(web, 0);
        arrangePage(getResources().getConfiguration());
    }

    private void arrangePage(Configuration config) {
        boolean side = touch && config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root = (LinearLayout) container.getParent();
        root.setOrientation(side ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int fill = ViewGroup.LayoutParams.MATCH_PARENT;
        root.getChildAt(0).setLayoutParams(side ? new LinearLayout.LayoutParams(0, fill, 1) :
                new LinearLayout.LayoutParams(fill, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.setLayoutParams(side ? new LinearLayout.LayoutParams(0, fill, 1) :
                new LinearLayout.LayoutParams(fill, 0, 1));
        sizePage(config);
    }

    private void sizePage(Configuration config) {
        LinearLayout root = (LinearLayout) container.getParent();
        boolean side = root.getOrientation() == LinearLayout.HORIZONTAL;
        float density = getResources().getDisplayMetrics().density;
        // The login form scales with width but pins its terms to the bottom. Keep the width stable while typing.
        int height = Math.round(config.screenHeightDp * density);
        if (touch && !side) height -= root.getChildAt(0).getHeight();
        int width = Math.round(Math.min(500, config.screenWidthDp / (side ? 2f : 1f)) * density);
        width = Math.min(width, Math.max(1, Math.round(height * (touch ? .67f : .64f))));
        if (web.getLayoutParams().width != width) {
            web.setLayoutParams(new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration config) {
        super.onConfigurationChanged(config);
        if (web != null) arrangePage(config);
    }

    private void unavailable() {
        releaseWebView();
        status.setText(R.string.bili_web_unavailable);
        reload.setEnabled(true);
        verify.setEnabled(false);
    }

    private boolean verifying() {
        return verification != null && !verification.isDisposed();
    }

    @Override
    public void onResume() {
        super.onResume();
        scheduleSessionCheck();
    }

    @Override
    public void onPause() {
        if (web != null) web.removeCallbacks(sessionCheck);
        super.onPause();
    }

    private void scheduleSessionCheck() {
        if (web == null || !waitingForSession || !isResumed()) return;
        web.removeCallbacks(sessionCheck);
        web.postDelayed(sessionCheck, SESSION_CHECK_MS);
    }

    private void stopSessionChecks() {
        waitingForSession = false;
        if (web != null) web.removeCallbacks(sessionCheck);
    }

    private void checkAccount(boolean manual) {
        if (web == null || !isResumed() || verifying() || !reload.isEnabled()) return;
        if (!manual && !waitingForSession) return;
        final List<String> session;
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
                session = CookieManagerCompat.getCookieInfo(cookies, BiliSignInService.WEB_SESSION_URL);
            } else {
                unavailable();
                return;
            }
        } catch (RuntimeException unavailable) {
            unavailable();
            return;
        }
        Observable<String> login = BiliSignInService.instance().prepareWebSignIn(session);
        if (login == null) {
            if (manual) status.setText(R.string.bili_web_incomplete);
            scheduleSessionCheck();
            return;
        }
        // A web login can set cookies without redirecting. Verify once, then leave retries to the user.
        stopSessionChecks();
        verify.setEnabled(false);
        reload.setEnabled(false);
        status.setText(R.string.bili_web_checking);
        verification = login
                .subscribe(ignored -> {}, error -> {
                    verification = null;
                    reload.setEnabled(true);
                    verify.setEnabled(true);
                    status.setText(error instanceof BiliSignInService.NetworkException ? R.string.bili_web_network :
                            error instanceof BiliSignInService.StorageException ? R.string.bili_web_storage :
                                    R.string.bili_web_incomplete);
                }, () -> requireActivity().finish());
    }

    private final class LoginClient extends WebViewClient {
        private boolean handle(WebView view, String url) {
            if (web != view) return true;
            switch (WebLoginPolicy.target(url)) {
                case COMPLETE:
                    checkAccount(false);
                    return true;
                case LOGIN:
                    return false;
                default:
                    status.setText(R.string.bili_web_blocked);
                    return true;
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return request.isForMainFrame() && handle(view, request.getUrl().toString());
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            if (handle(view, url)) view.stopLoading();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (web != view || failed || !waitingForSession ||
                    WebLoginPolicy.target(url) != WebLoginPolicy.Target.LOGIN) return;
            status.setText(touch ? R.string.bili_web_hint : R.string.bili_web_hint_tv);
            verify.setEnabled(true);
            if (!touch) view.requestFocus();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (web == view && waitingForSession && request.isForMainFrame()) networkError();
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (web == view && waitingForSession && request.isForMainFrame()) networkError();
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (web == view) {
                releaseWebView();
                networkError();
            }
            return true;
        }
    }

    private void networkError() {
        failed = true;
        status.setText(R.string.bili_web_network);
        verify.setEnabled(false);
        reload.setEnabled(true);
    }

    private void releaseWebView() {
        stopSessionChecks();
        if (verification != null) verification.dispose();
        verification = null;
        if (web != null) {
            container.removeView(web);
            web.destroy();
            web = null;
            cursor = null;
        }
        if (cookies != null) {
            CookieManager isolated = cookies;
            cookies = null;
            isolated.removeAllCookies(removed -> isolated.flush());
        }
        if (storage != null) {
            storage.deleteAllData();
            storage = null;
        }
    }

    @Override
    public void onDestroyView() {
        releaseWebView();
        super.onDestroyView();
    }
}
