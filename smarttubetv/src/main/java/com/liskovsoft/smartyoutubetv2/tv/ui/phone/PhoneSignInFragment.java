package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import com.liskovsoft.bilibili.BiliImages;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.signin.SignInActivity;

public final class PhoneSignInFragment extends Fragment implements SignInView {
    private SignInPresenter presenter;
    private ImageView qr;
    private boolean waitingForApp;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        View view = inflater.inflate(R.layout.phone_sign_in, parent, false);
        qr = view.findViewById(R.id.phone_qr);
        view.findViewById(R.id.phone_app_login).setOnClickListener(v -> {
            String url = (String) v.getTag();
            if (url == null) return;
            TextView message = view.findViewById(R.id.phone_message);
            for (String app : new String[]{"tv.danmaku.bili", "com.bilibili.app.in", "com.bilibili.app.blue"}) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(app));
                    waitingForApp = true;
                    message.setText(R.string.phone_app_pending);
                    return;
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    // Try the next Bilibili edition, never a browser or an arbitrary URL handler.
                }
            }
            message.setText(R.string.phone_app_unavailable);
        });
        view.findViewById(R.id.phone_web_login).setOnClickListener(v ->
                ((SignInActivity) requireActivity()).openWebSignIn());
        view.findViewById(R.id.phone_retry).setOnClickListener(v -> presenter.refreshCode());
        view.findViewById(R.id.phone_back).setOnClickListener(v -> presenter.onActionClicked());
        return view;
    }

    @Override public void onStart() {
        super.onStart();
        waitingForApp = false;
        if (presenter != null) return;
        presenter = SignInPresenter.instance(requireContext());
        presenter.setView(this);
        presenter.onViewInitialized();
    }

    @Override public void onStop() {
        if (!waitingForApp) releaseLogin();
        super.onStop();
    }

    @Override public void onDestroyView() {
        releaseLogin();
        qr = null;
        super.onDestroyView();
    }

    private void releaseLogin() {
        if (presenter == null) return;
        presenter.onViewDestroyed();
        presenter = null;
        qr.setImageDrawable(null);
        setAppLink(null);
    }

    private void setAppLink(String url) {
        View button = requireView().findViewById(R.id.phone_app_login);
        button.setTag(url);
        button.setEnabled(url != null);
        button.setAlpha(url == null ? 0.5f : 1f);
    }

    @Override public void showCode(String title, String description) {
        showCode(title, description, null);
    }

    @Override public void showCode(String title, String description, String url) {
        setAppLink(url);
        qr.setImageDrawable(null);
        if (url != null) {
            try {
                qr.setImageBitmap(BiliImages.qrBitmap(url));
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
