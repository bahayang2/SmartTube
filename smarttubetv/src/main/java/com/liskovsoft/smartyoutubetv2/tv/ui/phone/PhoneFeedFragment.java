package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.interfaces.VideoGroupPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.prefs.common.DataChangeBase;
import com.liskovsoft.smartyoutubetv2.tv.R;

public abstract class PhoneFeedFragment extends Fragment {
    PhoneFeedAdapter feed;
    PhoneFeedLayout body;
    RecyclerView list;
    TextView title;
    ImageButton back, search, action;
    private BasePresenter<?> presenter;
    private View progress, empty;
    private TextView message, retry;
    private MainUIData ui;
    private int layoutRevision, titleLines;
    private final DataChangeBase.OnDataChange layoutChanged = this::applyLayout;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        return inflater.inflate(R.layout.phone_feed, container, false);
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        ui = MainUIData.instance(view.getContext());
        layoutRevision = -1;
        list = view.findViewById(R.id.phone_list);
        title = view.findViewById(R.id.phone_title);
        back = view.findViewById(R.id.phone_back);
        search = view.findViewById(R.id.phone_search);
        action = view.findViewById(R.id.phone_action);
        progress = view.findViewById(R.id.phone_progress);
        empty = view.findViewById(R.id.phone_empty);
        message = view.findViewById(R.id.phone_message);
        retry = view.findViewById(R.id.phone_retry);
        body = view.findViewById(R.id.phone_feed_body);
        body.canRefresh = () -> !(empty.isShown() ? empty : list).canScrollVertically(-1) && canRefresh();
        back.setOnClickListener(v -> requireActivity().onBackPressed());
        search.setOnClickListener(v -> SearchPresenter.instance(requireContext()).startSearch(null));
    }

    <T, P extends BasePresenter<T> & VideoGroupPresenter> void bind(P source, T view) {
        presenter = source;
        feed = new PhoneFeedAdapter(list, item -> {
            source.onVideoItemSelected(item);
            source.onVideoItemClicked(item);
        }, source::onVideoItemLongClicked, source::onScrollEnd);
        feed.canLoad = () -> isResumed() && !source.hasPendingActions();
        source.setView(view);
    }

    @Override public void onActivityCreated(Bundle state) {
        super.onActivityCreated(state);
        presenter.onViewInitialized();
    }

    @Override public void onResume() {
        super.onResume();
        ui.setOnChange(layoutChanged);
        applyLayout();
        presenter.onViewResumed();
        feed.checkViewport();
    }

    @Override public void onPause() {
        ui.removeOnChange(layoutChanged);
        presenter.onViewPaused();
        super.onPause();
    }

    private void applyLayout() {
        if (layoutRevision == ui.getLayoutRevision() && titleLines == ui.getCardTitleLinesNum()) return;
        layoutRevision = ui.getLayoutRevision();
        titleLines = ui.getCardTitleLinesNum();
        float scale = PhoneFeedAdapter.textScale(ui);
        title.setTextSize(20 * Math.min(1.25f, scale));
        message.setTextSize(16 * scale);
        retry.setTextSize(14 * scale);
        TextView input = requireView().findViewById(R.id.search_query_input);
        input.setTextSize(16 * scale);
        feed.refreshLayout();
        onTextScaleChanged(scale);
    }

    boolean canRefresh() {
        return feed.canLoad.getAsBoolean() && !feed.isLoadingPage() && !isProgressBarShowing();
    }

    void refreshIfIdle() {
        if (canRefresh()) body.refresh.run();
    }

    void onTextScaleChanged(float scale) {}

    static void submitOnEnter(EditText input, Runnable submit) {
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH &&
                    (event == null || event.getKeyCode() != KeyEvent.KEYCODE_ENTER)) return false;
            if (event == null || (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)) {
                submit.run();
            }
            return true;
        });
    }

    static void closeKeyboard(EditText input) {
        input.clearFocus();
        input.getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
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
        if (!show) feed.pageFinished();
        progress.setVisibility(show && !feed.isLoadingPage() ? View.VISIBLE : View.GONE);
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
