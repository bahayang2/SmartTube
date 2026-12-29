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
    private String channelId;
    private ChannelPresenter creator;

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        if (requireActivity() instanceof ChannelActivity) {
            creator = ChannelPresenter.instance(requireContext());
            bind(creator, this);
            reload = creator::refresh;
            bindChannel(view, creator);
        } else {
            ChannelUploadsPresenter source = ChannelUploadsPresenter.instance(requireContext());
            bind(source, this);
            showTitle(channelTitle(source.getChannel()));
            action.setOnClickListener(v -> source.refresh());
            reload = source::refresh;
        }
    }

    @Override public void clear() {
        super.clear();
        if (creator != null && !TextUtils.equals(channelId, creator.getChannelId())) bindChannel(requireView(), creator);
    }

    private void showTitle(String name) {
        title.setText(TextUtils.isEmpty(name) ? getString(R.string.content_type_video) : name);
    }

    private void bindChannel(View view, ChannelPresenter source) {
        channelId = source.getChannelId();
        String name = channelTitle(source.getChannel());
        showTitle(name);
        boolean isCreator = source.isCreator();
        if (isCreator) {
            filter(source::onSearchSettingsClicked);
            action.setContentDescription(getString(R.string.search_sorting));
        } else {
            action.setImageResource(R.drawable.phone_refresh);
            action.setContentDescription(getString(R.string.refresh_section));
            action.setOnClickListener(v -> reload.run());
        }
        boolean searchable = isCreator && MainUIData.instance(requireContext()).isChannelSearchBarEnabled();
        view.findViewById(R.id.phone_channel_search).setVisibility(searchable ? View.VISIBLE : View.GONE);
        EditText query = view.findViewById(R.id.phone_channel_query);
        if (query.hasFocus()) closeKeyboard(query);
        query.setText(source.getSearchQuery());
        if (!searchable) return;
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
        boolean noResults = !show && creator != null && creator.hasEmptySearch();
        requireView().findViewById(R.id.channel_search_empty).setVisibility(noResults ? View.VISIBLE : View.GONE);
        if (!show && !noResults) showPlaceholder(R.string.section_is_empty);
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
