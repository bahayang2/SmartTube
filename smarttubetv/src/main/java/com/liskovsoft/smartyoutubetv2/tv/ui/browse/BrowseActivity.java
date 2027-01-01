package com.liskovsoft.smartyoutubetv2.tv.ui.browse;

import android.content.Context;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.GridFragmentHelper;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.LeanbackActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.phone.PhoneBrowseFragment;

public class BrowseActivity extends LeanbackActivity {
    private static final String TAG = BrowseActivity.class.getSimpleName();

    private int appliedOverlay;
    private int appliedLayout;

    public static CharSequence homeTitle(Context context) {
        return new SpannableStringBuilder(context.getText(R.string.phone_brand)).append(" ")
                .append(BuildConfig.VERSION_NAME, new RelativeSizeSpan(.6f), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        appliedOverlay = desktopOverlay();
        if (isTouchUi()) {
            showPhoneFragment(new PhoneBrowseFragment());
            return;
        }
        appliedLayout = MainUIData.instance(this).getLayoutRevision();
        GridFragmentHelper.invalidate();
        try {
            setContentView(R.layout.fragment_main);
        } catch (NoClassDefFoundError e) {
            // Failed resolution of: Landroidx/lifecycle/ViewTreeLifecycleOwner;
            MessageHelpers.showMessage(this, e.getMessage());
        }
    }

    @Override
    public void onBackPressed() {
        if (isTouchUi()) {
            PhoneBrowseFragment page = (PhoneBrowseFragment) getSupportFragmentManager().findFragmentById(android.R.id.content);
            if (page != null && page.goHome()) return;
            moveTaskToBack(true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The active profile may have changed while an account dialog was open.
        if (appliedOverlay != desktopOverlay() ||
                (!isTouchUi() && appliedLayout != MainUIData.instance(this).getLayoutRevision())) recreate();
    }

    @Override
    protected int desktopOverlay() {
        return MainUIData.instance(this).getColorScheme().overlay;
    }

    @Override
    protected void initTheme() {
        int browseThemeResId = MainUIData.instance(this).getColorScheme().browseThemeResId;
        if (browseThemeResId > 0) {
            setTheme(browseThemeResId);
        }
    }
}
