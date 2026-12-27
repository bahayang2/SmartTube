package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import android.os.Bundle;
import android.view.WindowManager;
import androidx.leanback.app.GuidedStepSupportFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.LeanbackActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.phone.PhoneSignInFragment;

public class SignInActivity extends LeanbackActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        if (isTouchUi()) {
            showPhoneFragment(new PhoneSignInFragment());
        } else if (null == savedInstanceState) {
            GuidedStepSupportFragment.addAsRoot(this, new SignInFragment(), android.R.id.content);
        }
    }

    public void openWebSignIn() {
        if (getSupportFragmentManager().isStateSaved()) return;
        getSupportFragmentManager().beginTransaction()
                .replace(android.R.id.content, new WebSignInFragment())
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void finish() {
        super.finish();

        if (!isTouchUi()) finishReally();
    }
}
