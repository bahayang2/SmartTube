package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;

import com.liskovsoft.bilibili.BiliServiceManager;
import com.liskovsoft.sharedutils.rx.RxHelper;

import java.util.concurrent.TimeoutException;

import io.reactivex.disposables.Disposable;

public class YTSignInPresenter extends SignInPresenter {
    @SuppressLint("StaticFieldLeak")
    private static YTSignInPresenter sInstance;
    private Disposable mSignInAction;

    private YTSignInPresenter(Context context) {
        super(context);
    }

    public static YTSignInPresenter instance(Context context) {
        if (sInstance == null) {
            sInstance = new YTSignInPresenter(context);
        }

        sInstance.setContext(context);

        return sInstance;
    }

    public void unhold() {
        RxHelper.disposeActions(mSignInAction);
        sInstance = null;
    }

    @Override
    public void onViewInitialized() {
        super.onViewInitialized();
        refreshCode();
    }

    @Override
    public void onActionClicked() {
        RxHelper.disposeActions(mSignInAction);
        if (getView() != null) {
            getView().close();
        }
    }

    public void refreshCode() {
        RxHelper.disposeActions(mSignInAction);
        if (getView() == null) {
            return;
        }
        getView().showCode("登入 Bilibili", "正在取得 QR Code…");
        mSignInAction = BiliServiceManager.instance().getSignInService().signInObserve()
                .subscribe(
                        url -> {
                            if (getView() != null) {
                                if (url.isEmpty()) {
                                    getView().showCode("已掃碼", "請在手機上確認登入。");
                                } else {
                                    getView().showCode("掃碼登入", "請開啟手機上的 Bilibili App，使用「掃一掃」掃描左側 QR Code。", url);
                                }
                            }
                        },
                        error -> {
                            if (getView() != null) {
                                getView().showCode(error instanceof TimeoutException ? "QR Code 已過期" : "登入失敗",
                                        "請選擇「重新取得 QR Code」再試一次。");
                            }
                        },
                        this::onActionClicked
                 );
    }
}
