package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import com.liskovsoft.bilibili.BiliSignInService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.signin.SignInActivity;

public final class PhoneSignInFragment extends Fragment implements SignInView {
    private SignInPresenter presenter;
    private ImageView qr;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        View view = inflater.inflate(R.layout.phone_sign_in, parent, false);
        qr = view.findViewById(R.id.phone_qr);
        view.findViewById(R.id.phone_web_login).setOnClickListener(v ->
                ((SignInActivity) requireActivity()).openWebSignIn());
        view.findViewById(R.id.phone_retry).setOnClickListener(v -> presenter.refreshCode());
        view.findViewById(R.id.phone_back).setOnClickListener(v -> presenter.onActionClicked());
        return view;
    }

    @Override public void onStart() {
        super.onStart();
        presenter = SignInPresenter.instance(requireContext());
        presenter.setView(this);
        presenter.onViewInitialized();
    }

    @Override public void onStop() {
        presenter.onViewDestroyed();
        qr.setImageDrawable(null);
        super.onStop();
    }

    @Override public void showCode(String title, String description) {
        showCode(title, description, null);
    }

    @Override public void showCode(String title, String description, String url) {
        qr.setImageDrawable(null);
        if (url != null) {
            try {
                qr.setImageBitmap(BiliSignInService.qrBitmap(url));
                description = getString(R.string.phone_qr_hint);
            } catch (IllegalStateException e) {
                description = getString(R.string.phone_qr_failed);
            }
        }
        qr.setVisibility(qr.getDrawable() == null ? View.GONE : View.VISIBLE);
        ((TextView) requireView().findViewById(R.id.phone_title)).setText(title);
        ((TextView) requireView().findViewById(R.id.phone_message)).setText(description);
    }

    @Override public void close() {
        if (isAdded()) requireActivity().finish();
    }
}
