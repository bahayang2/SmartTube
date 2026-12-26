package com.liskovsoft.smartyoutubetv2.common.app.models.errors;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;

public class CategoryEmptyError implements ErrorFragmentData {
    private final Context mContext;
    private final Throwable mError;

    public CategoryEmptyError(Context context, @Nullable Throwable error) {
        mContext = context;
        mError = error;
    }

    @Override
    public void onAction() {
        SignInPresenter.instance(mContext).start();
    }

    @Override
    public String getMessage() {
        String result = mContext.getString(R.string.msg_cant_load_content);
        if (needsSignIn()) return mContext.getString(R.string.library_signin_to_show_more);
        if (mError instanceof IllegalStateException && Helpers.startsWith(mError.getMessage(), "Bilibili "))
            return result + " · " + mError.getMessage();
        return result;
    }

    private boolean needsSignIn() {
        return mError != null && Helpers.startsWith(mError.getMessage(), "請先登入 Bilibili");
    }

    @Override
    public String getActionText() {
        return needsSignIn() ? mContext.getString(R.string.action_signin) : null;
    }
}
