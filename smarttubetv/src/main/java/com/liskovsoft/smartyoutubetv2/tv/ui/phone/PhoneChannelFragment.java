package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import androidx.annotation.NonNull;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.channel.ChannelActivity;

public final class PhoneChannelFragment extends PhoneFeedFragment implements ChannelView, ChannelUploadsView {
    private Runnable reload;

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        Video channel;
        if (requireActivity() instanceof ChannelActivity) {
            ChannelPresenter source = ChannelPresenter.instance(requireContext());
            bind(source, this);
            channel = source.getChannel();
            reload = source::refresh;
            String mid = source.getChannelId();
            if (mid != null && mid.matches("[1-9][0-9]{0,19}")) {
                filter(source::onSearchSettingsClicked);
                action.setContentDescription(getString(R.string.search_sorting));
                if (MainUIData.instance(requireContext()).isChannelSearchBarEnabled()) {
                    bindChannelSearch(view, source, channelTitle(channel));
                }
            } else {
                action.setOnClickListener(v -> reload.run());
            }
        } else {
            ChannelUploadsPresenter source = ChannelUploadsPresenter.instance(requireContext());
            bind(source, this);
            channel = source.getChannel();
            action.setOnClickListener(v -> source.refresh());
            reload = source::refresh;
        }
        String name = channelTitle(channel);
        title.setText(TextUtils.isEmpty(name) ? getString(R.string.content_type_video) : name);
    }

    private void bindChannelSearch(View view, ChannelPresenter source, String name) {
        view.findViewById(R.id.phone_channel_search).setVisibility(View.VISIBLE);
        EditText query = view.findViewById(R.id.phone_channel_query);
        String hint = TextUtils.isEmpty(name) ? getString(R.string.channel_search_bar) :
                getString(R.string.lb_search_bar_hint_with_title, name);
        query.setHint(hint);
        View submit = view.findViewById(R.id.phone_channel_submit);
        submit.setContentDescription(hint);
        Runnable run = () -> {
            closeKeyboard(query);
            source.onSearchSubmit(query.getText().toString().trim());
        };
        submitOnEnter(query, run);
        submit.setOnClickListener(v -> run.run());
        view.findViewById(R.id.phone_channel_clear).setOnClickListener(v -> {
            query.setText(null);
            run.run();
        });
    }

    @Override void onTextScaleChanged(float scale) {
        EditText query = requireView().findViewById(R.id.phone_channel_query);
        query.setTextSize(16 * scale);
    }

    static String channelTitle(Video channel) {
        if (channel == null) return null;
        String author = channel.hasVideo() ? channel.getAuthor() : null;
        return TextUtils.isEmpty(author) ? channel.getTitle() : author;
    }

    @Override public void update(VideoGroup group) {
        hideEmpty();
        // A new channel search may insert the first uploads row, not replace one.
        boolean newUploads = group.getId() == MediaGroup.TYPE_CHANNEL && group.getPosition() == 0 && !feed.contains(group);
        feed.update(group);
        if (group.getAction() == VideoGroup.ACTION_REPLACE || newUploads) feed.scrollTo(0);
    }

    @Override public void setPosition(int index) { feed.scrollTo(index); }

    @Override public void showProgressBar(boolean show) {
        super.showProgressBar(show);
        if (!show) showPlaceholder(R.string.section_is_empty);
    }

    @Override public void showLoadError() {
        super.showProgressBar(false);
        showPlaceholder(R.string.msg_cant_load_content);
    }

    @Override public boolean isEmpty() {
        return feed.getItemCount() == 0;
    }

    private void showPlaceholder(int message) {
        if (isEmpty()) {
            showMessage(getString(message), getString(R.string.refresh_section), reload);
        }
    }
}
