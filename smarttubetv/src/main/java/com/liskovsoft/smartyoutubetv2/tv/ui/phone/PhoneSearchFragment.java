package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.annotation.NonNull;

import com.liskovsoft.bilibili.BiliLinks;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.MediaServiceSearchTagProvider;
import com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView;
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

public final class PhoneSearchFragment extends PhoneFeedFragment implements SearchView {
    private static final int VOICE = 1;
    private EditText input;
    private View erase;
    private SearchPresenter presenter;
    private MediaServiceSearchTagProvider tags;
    private boolean submitted;
    private final Runnable suggest = this::loadTags;
    private final List<SettingsItem> suggestions = new ArrayList<>();

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        presenter = SearchPresenter.instance(requireContext());
        bind(presenter, this);
        body.refresh = this::submit;
        title.setVisibility(View.GONE);
        input = view.findViewById(R.id.search_query_input);
        input.setVisibility(View.VISIBLE);
        erase = view.findViewById(R.id.phone_clear);
        erase.setOnClickListener(v -> startSearch(null));
        View voice = view.findViewById(R.id.phone_voice);
        voice.setVisibility(View.VISIBLE);
        voice.setOnClickListener(v -> startVoiceRecognition());
        search.setOnClickListener(v -> submit());
        filter(presenter::onSearchSettingsClicked);
        action.setContentDescription(getString(R.string.settings_search) + " · " + getString(R.string.content_type)
                + " · " + getString(R.string.search_sorting));
        submitOnEnter(input, this::submit);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                erase.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                voice.setVisibility(text.length() == 0 ? View.VISIBLE : View.GONE);
                submitted = false;
                presenter.disposeActions();
                clear();
                input.removeCallbacks(suggest);
                input.postDelayed(suggest, 250);
            }
        });
    }

    @Override public void startSearch(String query) {
        input.setText(query);
        input.setSelection(input.length());
        if (getSearchText().isEmpty()) {
            input.requestFocus();
            input.post(() -> {
                if (isResumed() && !submitted) input.getContext().getSystemService(InputMethodManager.class)
                        .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            });
        } else submit();
    }

    @Override boolean canRefresh() {
        return submitted && !getSearchText().isEmpty() && !BiliLinks.isLinkInput(getSearchText()) && super.canRefresh();
    }

    private void submit() {
        String query = getSearchText();
        if (query.isEmpty()) {
            startSearch(null);
            return;
        }
        input.removeCallbacks(suggest);
        submitted = true;
        closeKeyboard(input);
        presenter.onSearch(query);
    }

    private void loadTags() {
        if (tags == null || submitted) return;
        String query = getSearchText();
        MediaServiceSearchTagProvider provider = tags;
        provider.search(query, result -> {
            if (provider != tags || getView() == null || submitted || !query.equals(getSearchText())) return;
            suggestions.clear();
            if (result != null) {
                for (Tag tag : result) {
                    suggestions.add(new SettingsItem(tag.tag, () -> startSearch(tag.tag)));
                }
            }
            feed.optionMenu = query.isEmpty() ? option -> presenter.onTagLongClicked(new Tag(option.title)) : null;
            feed.options(new ArrayList<>(suggestions));
        });
    }

    @Override public void setTagsProvider(MediaServiceSearchTagProvider provider) { tags = provider; }
    @Override public String getSearchText() { return input.getText().toString().trim(); }
    @Override public void clearSearch() {
        submitted = true;
        input.removeCallbacks(suggest);
        clear();
    }

    @Override public void updateSearch(VideoGroup group) {
        if (submitted) {
            hideEmpty();
            feed.update(group);
        }
    }

    @Override public void onSearchCompleted() {
        super.showProgressBar(false);
        if (submitted && feed.getItemCount() == 0) {
            showMessage(getString(R.string.nothing_found), getString(R.string.title_search), this::submit);
        }
    }

    @Override public void showLoadError() {
        super.showProgressBar(false);
        if (submitted && feed.getItemCount() == 0) {
            showMessage(getString(R.string.msg_cant_load_content), getString(R.string.phone_retry), this::submit);
        }
    }

    @Override public void showPageAction(int message, int label, Runnable action) {
        if (!submitted) return;
        if (message == 0) feed.setPageAction(label, action);
        super.showProgressBar(false);
        if (message != 0) showMessage(getString(message), getString(label), action);
    }

    @Override public void clearSearchTags() { startSearch(null); }

    @Override public void removeSearchTag(Tag tag) {
        if (submitted || !getSearchText().isEmpty()) return;
        suggestions.removeIf(row -> row.title.equals(tag.tag));
        feed.options(new ArrayList<>(suggestions));
    }

    @Override public void startVoiceRecognition() {
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), VOICE);
        } catch (ActivityNotFoundException | SecurityException e) {
            startSearch(null);
        }
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != VOICE) return;
        List<String> matches = result == Activity.RESULT_OK && data != null
                ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        startSearch(matches != null && !matches.isEmpty() ? matches.get(0) : null);
    }

    @Override public void finishReally() {
        ((MotherActivity) requireActivity()).finishReally();
    }

    @Override public void onDestroyView() {
        tags = null;
        input.removeCallbacks(suggest);
        super.onDestroyView();
    }
}
