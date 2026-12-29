package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.ProgressBarManager;

public final class LoadStatus {
    private final ProgressBarManager progress = new ProgressBarManager();
    private final View panel;
    private final TextView message;
    private final TextView retry;
    private final int emptyMessage;
    private final int defaultAction;
    private final Runnable refresh;

    public LoadStatus(ViewGroup root, Runnable refresh) {
        this(root, R.string.section_is_empty, R.string.refresh_section, refresh);
    }

    public LoadStatus(ViewGroup root, int emptyMessage, int action, Runnable refresh) {
        this.emptyMessage = emptyMessage;
        defaultAction = action;
        this.refresh = refresh;
        progress.setRootView(root);
        if (root.findViewById(R.id.load_status) == null) {
            LayoutInflater.from(root.getContext()).inflate(R.layout.tv_load_status, root);
        }
        panel = root.findViewById(R.id.load_status);
        message = panel.findViewById(R.id.load_message);
        retry = panel.findViewById(R.id.load_retry);
        retry.setActivated(true);
    }

    public boolean isVisible() {
        return panel.getVisibility() == View.VISIBLE;
    }

    public void showProgressBar(boolean show, boolean empty) {
        if (show) {
            panel.setVisibility(View.GONE);
            progress.show();
        } else {
            finish(empty, emptyMessage);
        }
    }

    public void showLoadError(boolean empty) {
        finish(empty, R.string.msg_cant_load_content);
    }

    private void finish(boolean empty, int text) {
        if (empty) {
            showAction(text, defaultAction, refresh);
        } else {
            progress.hide();
            panel.setVisibility(View.GONE);
        }
    }

    public void showAction(int text, int label, Runnable action) {
        progress.hide();
        panel.setVisibility(View.VISIBLE);
        message.setText(text);
        retry.setText(label);
        retry.setOnClickListener(v -> action.run());
        retry.post(() -> {
            if (retry.isShown()) retry.requestFocus();
        });
    }
}
