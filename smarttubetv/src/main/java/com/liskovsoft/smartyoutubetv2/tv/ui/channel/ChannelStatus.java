package com.liskovsoft.smartyoutubetv2.tv.ui.channel;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.ProgressBarManager;

public final class ChannelStatus {
    private final ProgressBarManager progress = new ProgressBarManager();
    private final View panel;
    private final TextView message;
    private final View retry;

    public ChannelStatus(ViewGroup root, Runnable refresh) {
        progress.setRootView(root);
        if (root.findViewById(R.id.channel_status) == null) {
            LayoutInflater.from(root.getContext()).inflate(R.layout.tv_channel_status, root);
        }
        panel = root.findViewById(R.id.channel_status);
        message = panel.findViewById(R.id.channel_message);
        retry = panel.findViewById(R.id.channel_retry);
        retry.setActivated(true);
        retry.setOnClickListener(v -> refresh.run());
    }

    public void showProgressBar(boolean show, boolean empty) {
        if (show) {
            panel.setVisibility(View.GONE);
            progress.show();
        } else {
            finish(empty, R.string.section_is_empty);
        }
    }

    public void showLoadError(boolean empty) {
        finish(empty, R.string.msg_cant_load_content);
    }

    private void finish(boolean empty, int text) {
        progress.hide();
        panel.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            message.setText(text);
            retry.post(() -> {
                if (retry.isShown()) retry.requestFocus();
            });
        }
    }
}
