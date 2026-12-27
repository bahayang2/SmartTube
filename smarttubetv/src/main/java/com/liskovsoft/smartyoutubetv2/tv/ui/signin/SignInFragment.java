package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.leanback.app.GuidedStepSupportFragment;
import androidx.leanback.widget.GuidanceStylist;
import androidx.leanback.widget.GuidedAction;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;

import java.util.List;

public class SignInFragment extends GuidedStepSupportFragment implements SignInView {
    private static final int WEB = 1;
    private static final int REFRESH = 2;
    private static final int CANCEL = 3;
    private SignInPresenter mSignInPresenter;

    @Override
    public void onStart() {
        super.onStart();
        mSignInPresenter = SignInPresenter.instance(getContext());
        mSignInPresenter.setView(this);
        mSignInPresenter.onViewInitialized();
    }

    @Override
    public void onStop() {
        mSignInPresenter.onViewDestroyed();
        getGuidanceStylist().getIconView().setImageDrawable(null);
        super.onStop();
    }

    @Override
    public void showCode(String title, String description) {
        showCode(title, description, null);
    }

    @Override
    public void showCode(String title, String description, String url) {
        GuidanceStylist guidance = getGuidanceStylist();
        ImageView icon = guidance.getIconView();
        icon.setImageDrawable(null);
        icon.setVisibility(View.GONE);
        if (url != null) {
            try {
                int size = getResources().getDimensionPixelSize(R.dimen.tv_qr_size);
                icon.getLayoutParams().width = size;
                icon.getLayoutParams().height = size;
                icon.setImageBitmap(BiliSignInService.qrBitmap(url));
                icon.setVisibility(View.VISIBLE);
            } catch (IllegalStateException failure) {
                title = "無法顯示 QR Code";
                description = "請重新取得 QR Code。";
            }
        }
        guidance.getTitleView().setTextSize(24);
        guidance.getTitleView().setTextColor(requireContext().getColor(R.color.tv_focus));
        guidance.getDescriptionView().setTextColor(requireContext().getColor(R.color.tv_text));
        guidance.getDescriptionView().setTextSize(16);
        guidance.getTitleView().setText(title);
        guidance.getDescriptionView().setText(description);
        ((View) icon.getParent()).setContentDescription(title + "。 " + description);
    }

    @Override
    public void close() {
        if (getActivity() != null) {
            getActivity().finish();
        }
    }

    @Override
    @NonNull
    public GuidanceStylist.Guidance onCreateGuidance(Bundle savedInstanceState) {
        return new GuidanceStylist.Guidance("登入 Bilibili", "正在取得 QR Code…", "", null);
    }

    @Override
    public void onCreateActions(@NonNull List<GuidedAction> actions, Bundle savedInstanceState) {
        actions.add(new GuidedAction.Builder().id(WEB).title(getString(R.string.bili_web_login)).build());
        actions.add(new GuidedAction.Builder().id(REFRESH).title("重新取得 QR Code").build());
        actions.add(new GuidedAction.Builder().id(CANCEL).title("取消登入").build());
    }

    @Override
    public void onGuidedActionClicked(GuidedAction action) {
        if (action.getId() == WEB) {
            ((SignInActivity) requireActivity()).openWebSignIn();
        } else if (action.getId() == REFRESH) {
            mSignInPresenter.refreshCode();
        } else if (action.getId() == CANCEL) {
            mSignInPresenter.onActionClicked();
        }
    }
}
