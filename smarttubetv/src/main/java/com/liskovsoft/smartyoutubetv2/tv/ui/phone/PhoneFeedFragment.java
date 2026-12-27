package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.tv.R;

public abstract class PhoneFeedFragment extends Fragment {
    PhoneFeedAdapter feed;
    RecyclerView list;
    TextView title;
    ImageButton back, search, action;
    private BasePresenter<?> presenter;
    private View progress, empty;
    private TextView message, retry;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        return inflater.inflate(R.layout.phone_feed, container, false);
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        list = view.findViewById(R.id.phone_list);
        title = view.findViewById(R.id.phone_title);
        back = view.findViewById(R.id.phone_back);
        search = view.findViewById(R.id.phone_search);
        action = view.findViewById(R.id.phone_action);
        progress = view.findViewById(R.id.phone_progress);
        empty = view.findViewById(R.id.phone_empty);
        message = view.findViewById(R.id.phone_message);
        retry = view.findViewById(R.id.phone_retry);
        back.setOnClickListener(v -> requireActivity().onBackPressed());
        search.setOnClickListener(v -> SearchPresenter.instance(requireContext()).startSearch(null));
    }

    <T, P extends BasePresenter<T> & VideoGroupPresenter> void bind(P source, T view) {
        presenter = source;
        feed = new PhoneFeedAdapter(list, item -> {
            source.onVideoItemSelected(item);
            source.onVideoItemClicked(item);
        }, source::onVideoItemLongClicked, item -> {
            if (!source.hasPendingActions()) source.onScrollEnd(item);
        });
        source.setView(view);
    }

    @Override public void onActivityCreated(Bundle state) {
        super.onActivityCreated(state);
        presenter.onViewInitialized();
    }

    @Override public void onResume() {
        super.onResume();
        presenter.onViewResumed();
    }

    @Override public void onPause() {
        presenter.onViewPaused();
        super.onPause();
    }

    @Override public void onDestroyView() {
        if (presenter.getView() == this || presenter.getView() == null) presenter.onViewDestroyed();
        list.setAdapter(null);
        super.onDestroyView();
    }

    public void onFinish() {
        presenter.onFinish();
    }

    public void showProgressBar(boolean show) {
        if (show) hideEmpty();
        progress.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    public boolean isProgressBarShowing() {
        return progress.getVisibility() == View.VISIBLE;
    }

    public void clear() {
        hideEmpty();
        feed.clear();
        feed.scrollTo(0);
    }

    void hideEmpty() {
        empty.setVisibility(View.GONE);
    }

    void showMessage(String text, String button, Runnable onAction) {
        progress.setVisibility(View.GONE);
        empty.setVisibility(View.VISIBLE);
        message.setText(text);
        retry.setVisibility(onAction == null ? View.GONE : View.VISIBLE);
        retry.setText(button);
        retry.setOnClickListener(onAction == null ? null : v -> onAction.run());
    }

    void filter(Runnable onClick) {
        action.setImageResource(R.drawable.phone_filter);
        action.setContentDescription(getString(R.string.content_type));
        action.setOnClickListener(v -> onClick.run());
    }
}
