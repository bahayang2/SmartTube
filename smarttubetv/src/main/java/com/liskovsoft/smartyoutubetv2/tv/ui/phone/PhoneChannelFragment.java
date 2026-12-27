package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import androidx.annotation.NonNull;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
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
            filter(source::onSearchSettingsClicked);
            action.setContentDescription(getString(R.string.search_sorting));
            reload = source::onViewInitialized;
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

    static String channelTitle(Video channel) {
        if (channel == null) return null;
        String author = channel.hasVideo() ? channel.getAuthor() : null;
        return TextUtils.isEmpty(author) ? channel.getTitle() : author;
    }

    @Override public void update(VideoGroup group) {
        hideEmpty();
        feed.update(group);
        if (group.getAction() == VideoGroup.ACTION_REPLACE) feed.scrollTo(0);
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

    private void showPlaceholder(int message) {
        if (feed.getItemCount() == 0) {
            showMessage(getString(message), getString(R.string.refresh_section), reload);
        }
    }
}
