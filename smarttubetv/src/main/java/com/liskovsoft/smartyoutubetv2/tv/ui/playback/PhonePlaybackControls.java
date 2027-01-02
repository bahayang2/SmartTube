package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.PlaybackControlsRow;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.bilibili.ServiceHelper;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.phone.PhoneFeedAdapter;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.PhonePlayerTouchView.Swipe;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.other.VideoPlayerGlue;

import java.util.ArrayList;
import java.util.List;

final class PhonePlaybackControls implements SeekBar.OnSeekBarChangeListener, PhonePlayerTouchView.SwipeListener {
    private static final float VIDEO_THRESHOLD = 0.2f;
    final PhoneFeedAdapter suggestions;
    private final PlaybackActivity activity;
    private final PlaybackFragment player;
    private final PlaybackPresenter presenter;
    private final LinearLayout root;
    private final View stage, controls, playingHeader;
    private final PhonePlayerTouchView touch;
    private final TextView feedback;
    private final AudioManager audio;
    private float savedBrightness = Float.NaN, initialBrightness, brightness;
    private int initialVolume, volumeSteps, lastVolume;
    private boolean playerVolume;
    private long initialPosition, previewPosition;
    private Video swipeVideo;
    private float videoDistance;
    private final RecyclerView details;
    private final LinearLayout actions;
    private final ImageButton play, full;
    private final SeekBar seek;
    private final TextView title, author, publication, current, duration, playing, playingPublication;
    private final WindowInsetsControllerCompat bars;
    private VideoPlayerGlue glue;
    private boolean seeking, fullscreen, sidePanel;
    private AlertDialog menu;
    private final Runnable refreshActions = this::updateActions;
    private final Runnable hideFeedback;

    PhonePlaybackControls(PlaybackFragment player, PlaybackPresenter presenter) {
        this.player = player;
        this.presenter = presenter;
        activity = (PlaybackActivity) player.requireActivity();
        root = activity.findViewById(R.id.phone_player);
        stage = root.findViewById(R.id.phone_stage);
        controls = root.findViewById(R.id.phone_controls);
        details = root.findViewById(R.id.phone_suggestions);
        suggestions = new PhoneFeedAdapter(details,
                presenter::onSuggestionItemClicked, presenter::onSuggestionItemLongClicked, presenter::onScrollEnd);
        View header = suggestions.inflateHeader(details, R.layout.phone_video_details);
        touch = root.findViewById(R.id.phone_touch);
        feedback = root.findViewById(R.id.phone_gesture_feedback);
        hideFeedback = () -> feedback.setVisibility(View.GONE);
        audio = activity.getSystemService(AudioManager.class);
        actions = header.findViewById(R.id.phone_actions);
        play = root.findViewById(R.id.phone_play);
        full = root.findViewById(R.id.phone_full);
        title = header.findViewById(R.id.phone_title);
        author = header.findViewById(R.id.phone_author);
        publication = header.findViewById(R.id.phone_video_publication);
        playingHeader = controls.findViewById(R.id.phone_playing_header);
        playing = controls.findViewById(R.id.phone_playing);
        playingPublication = controls.findViewById(R.id.phone_playing_publication);
        seek = controls.findViewById(R.id.phone_seek);
        current = controls.findViewById(R.id.phone_position);
        duration = controls.findViewById(R.id.phone_duration);
        bars = WindowCompat.getInsetsController(activity.getWindow(), root);
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        root.findViewById(R.id.playback_controls_dock).setVisibility(View.GONE);
        root.findViewById(R.id.playback_fragment_background).setVisibility(View.GONE);
        controls.findViewById(R.id.phone_back).setOnClickListener(v -> activity.onBackPressed());
        controls.findViewById(R.id.phone_more).setOnClickListener(v -> showMenu());
        controls.findViewById(R.id.phone_prev).setOnClickListener(v -> player.skipToPrevious());
        controls.findViewById(R.id.phone_next).setOnClickListener(v -> player.skipToNext());
        controls.findViewById(R.id.phone_rewind).setOnClickListener(v -> skip(false));
        controls.findViewById(R.id.phone_forward).setOnClickListener(v -> skip(true));
        play.setOnClickListener(v -> {
            if (glue == null) return;
            if (player.getPlayWhenReady()) glue.pause();
            else glue.play();
            updateProgress();
        });
        full.setOnClickListener(v -> {
            if (leaveFullscreen()) return;
            if (sidePanel) {
                sidePanel = false;
                resize();
            } else {
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
        });
        seek.setOnSeekBarChangeListener(this);
        touch.setOnClickListener(v -> player.showOverlay(!player.isOverlayShown()));
        touch.onSkip = this::skip;
        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> resize());
    }

    void bind(VideoPlayerGlue glue) {
        this.glue = glue;
        updateSwipes();
        root.removeCallbacks(refreshActions);
        if (glue == null) {
            if (menu != null) menu.dismiss();
            actions.removeAllViews();
            suggestions.clear();
            return;
        }
        updateActions();
        updateProgress();
    }

    void resize() {
        if (root.getWidth() == 0 || root.getHeight() == 0) return;
        boolean pip = activity.isInPipMode();
        boolean landscape = root.getWidth() > root.getHeight();
        if (!landscape && !pip) sidePanel = false;
        boolean beside = sidePanel && !pip;
        fullscreen = landscape && !beside;
        updateSwipes();
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        int width = beside ? root.getWidth() * 3 / 5 : match;
        int height = landscape || pip ? match : root.getWidth() * 9 / 16;
        if (stage.getLayoutParams().width != width || stage.getLayoutParams().height != height) {
            root.setOrientation(beside ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            stage.setLayoutParams(new LinearLayout.LayoutParams(width, height));
            details.setLayoutParams(new LinearLayout.LayoutParams(beside ? 0 : match, beside ? match : 0, 1));
        }
        details.setVisibility(fullscreen || pip ? View.GONE : View.VISIBLE);
        touch.setVisibility(pip ? View.GONE : View.VISIBLE);
        playingHeader.setVisibility(fullscreen ? View.VISIBLE : View.INVISIBLE);
        full.setImageResource(fullscreen ? R.drawable.phone_collapse : R.drawable.phone_expand);
        full.setContentDescription(activity.getString(fullscreen ? R.string.phone_exit_fullscreen : R.string.phone_fullscreen));
        if (pip) player.showOverlay(false);
        else if (fullscreen) bars.hide(WindowInsetsCompat.Type.systemBars());
        else bars.show(WindowInsetsCompat.Type.systemBars());
    }

    boolean leaveFullscreen() {
        if (!fullscreen || activity.isInPipMode()) return false;
        sidePanel = true;
        if (activity.getRequestedOrientation() == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
        resize();
        return true;
    }

    private void updateSwipes() {
        boolean enabled = fullscreen && glue != null && !activity.isInPipMode() && !activity.isInMultiWindowMode();
        touch.setSwipeListener(enabled ? this : null);
        if (!enabled) {
            feedback.removeCallbacks(hideFeedback);
            hideFeedback.run();
        }
        if (!enabled && !Float.isNaN(savedBrightness)) {
            setBrightness(savedBrightness);
            savedBrightness = Float.NaN;
        }
    }

    private void setBrightness(float value) {
        WindowManager.LayoutParams params = activity.getWindow().getAttributes();
        params.screenBrightness = value;
        activity.getWindow().setAttributes(params);
    }

    @Override public void onSwipeStart(Swipe swipe) {
        feedback.removeCallbacks(hideFeedback);
        swipeVideo = player.getVideo();
        if (swipe == Swipe.BRIGHTNESS) {
            initialBrightness = activity.getWindow().getAttributes().screenBrightness;
            if (Float.isNaN(savedBrightness)) savedBrightness = initialBrightness;
            brightness = initialBrightness >= 0 ? initialBrightness :
                    Settings.System.getInt(activity.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
        } else if (swipe == Swipe.VOLUME) {
            volumeSteps = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            playerVolume = audio.isVolumeFixed() || volumeSteps <= 0;
            if (playerVolume) volumeSteps = 100;
            initialVolume = playerVolume ? Math.round(player.getVolume() * volumeSteps)
                    : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            lastVolume = -1;
        } else if (swipe == Swipe.SEEK) {
            initialPosition = Math.max(0, player.getPositionMs());
        }
        feedback.setVisibility(View.VISIBLE);
    }

    @Override public void onSwipe(Swipe swipe, float distance) {
        switch (swipe) {
            case BRIGHTNESS:
                float level = Math.max(0.05f, Math.min(1f, brightness + distance));
                setBrightness(level);
                feedback.setText(activity.getString(R.string.phone_brightness, Math.round(level * 100)));
                break;
            case VOLUME:
                setMediaVolume(Math.max(0, Math.min(volumeSteps, initialVolume + Math.round(volumeSteps * distance))));
                break;
            case SEEK:
                long total = player.getDurationMs();
                if (total <= 0 || glue.isSeekBlocked()) {
                    previewPosition = -1;
                    feedback.setText(R.string.phone_seek_unavailable);
                    break;
                }
                previewPosition = Math.max(0, Math.min(total, initialPosition + Math.round(distance * Math.min(total, 120_000))));
                long delta = previewPosition - initialPosition;
                feedback.setText(String.format(java.util.Locale.ROOT, "%s / %s  (%+d s)",
                        ServiceHelper.millisToTimeText(previewPosition), ServiceHelper.millisToTimeText(total), delta / 1000));
                break;
            case VIDEO:
                videoDistance = distance;
                int hint = Math.abs(distance) >= VIDEO_THRESHOLD ? R.string.phone_swipe_release : R.string.phone_swipe_more;
                int action = isNextVideoSwipe(distance) ? R.string.action_next : R.string.action_previous;
                feedback.setText(activity.getString(hint, activity.getString(action)));
                break;
        }
    }

    private void setMediaVolume(int value) {
        if (lastVolume == value) return;
        lastVolume = value;
        try {
            if (playerVolume) {
                player.setVolume(value / (float) volumeSteps);
            } else {
                int stream = AudioManager.STREAM_MUSIC;
                if (audio.getStreamVolume(stream) != value) audio.setStreamVolume(stream, value, 0);
                value = audio.getStreamVolume(stream);
            }
            feedback.setText(activity.getString(R.string.volume, String.valueOf(Math.round(100f * value / volumeSteps))));
        } catch (SecurityException denied) {
            feedback.setText(R.string.not_supported_by_device);
        }
    }

    @Override public void onSwipeEnd(Swipe swipe, boolean commit) {
        if (commit && (swipe == Swipe.BRIGHTNESS || swipe == Swipe.VOLUME)) feedback.postDelayed(hideFeedback, 650);
        else hideFeedback.run();
        if (!commit) {
            if (swipe == Swipe.BRIGHTNESS) setBrightness(initialBrightness);
            if (swipe == Swipe.VOLUME) setMediaVolume(initialVolume);
        } else if (swipeVideo != null && swipeVideo == player.getVideo()) {
            if (swipe == Swipe.SEEK && previewPosition >= 0 && previewPosition != initialPosition) seekTo(previewPosition);
            if (swipe == Swipe.VIDEO && Math.abs(videoDistance) >= VIDEO_THRESHOLD) switchVideo(isNextVideoSwipe(videoDistance));
        }
        swipeVideo = null;
    }

    static boolean isNextVideoSwipe(float distance) {
        return distance > 0;
    }

    private void switchVideo(boolean next) {
        SuggestionsController items = presenter.getController(SuggestionsController.class);
        if (next) {
            if (swipeVideo.isSynced && !swipeVideo.isLive && !GeneralData.instance(activity).isChildModeEnabled()
                    && items.getNext() == null) MessageHelpers.showMessage(activity, R.string.phone_no_next);
            else player.skipToNext();
        } else {
            Video previous = items.getPrevious();
            if (previous == null) MessageHelpers.showMessage(activity, R.string.phone_no_previous);
            else presenter.onSuggestionItemClicked(previous);
        }
    }

    void setTitle(CharSequence text) {
        title.setText(text);
        playing.setText(text);
    }

    void setInfo(CharSequence details, String published) {
        setOptionalText(author, details);
        setOptionalText(publication, published);
        setOptionalText(playingPublication, published);
    }

    private static void setOptionalText(TextView view, CharSequence text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
        view.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
    }

    void show(boolean visible) {
        controls.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) updateProgress();
    }

    private void skip(boolean forward) {
        if (glue == null || glue.isSeekBlocked()) return;
        if (forward) player.fastForward();
        else player.rewind();
        presenter.onSeekPositionChanged(player.getPositionMs());
        player.showOverlay(true);
        updateProgress();
    }

    void updateProgress() {
        if (glue == null || seeking || controls.getVisibility() != View.VISIBLE) return;
        long total = player.getDurationMs();
        long position = Math.max(0, player.getPositionMs());
        boolean seekable = total > 0 && !glue.isSeekBlocked();
        seek.setEnabled(seekable);
        controls.findViewById(R.id.phone_rewind).setEnabled(seekable);
        controls.findViewById(R.id.phone_forward).setEnabled(seekable);
        current.setText(ServiceHelper.millisToTimeText(position));
        duration.setText(glue.isSeekBlocked() ? activity.getString(R.string.badge_live) : ServiceHelper.millisToTimeText(total));
        seek.setProgress(seekable ? (int) (position * seek.getMax() / total) : 0);
        seek.setSecondaryProgress(seekable ? (int) (player.getBufferedPositionMs() * seek.getMax() / total) : 0);
        boolean running = player.getPlayWhenReady();
        play.setImageResource(running ? R.drawable.lb_ic_pause : R.drawable.lb_ic_play);
        play.setContentDescription(activity.getString(running ? R.string.phone_pause : R.string.play_video));
    }

    @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; }

    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
        if (!fromUser) return;
        long target = player.getDurationMs() * progress / bar.getMax();
        current.setText(ServiceHelper.millisToTimeText(target));
        if (!seeking) seekTo(target);
    }

    @Override public void onStopTrackingTouch(SeekBar bar) {
        seeking = false;
        seekTo(player.getDurationMs() * bar.getProgress() / bar.getMax());
    }

    private void seekTo(long target) {
        if (glue == null || glue.isSeekBlocked() || target < 0) return;
        player.setPositionMs(target);
        presenter.onSeekPositionChanged(target);
        presenter.onSeekEnd();
        presenter.onControlsShown(true);
        updateProgress();
    }

    boolean isSeeking() { return seeking; }

    private List<Action> availableActions() {
        List<Action> result = new ArrayList<>();
        PlaybackControlsRow row = glue.getControlsRow();
        for (ObjectAdapter adapter : new ObjectAdapter[]{row.getSecondaryActionsAdapter(), row.getPrimaryActionsAdapter()}) {
            for (int i = 0; i < adapter.size(); i++) {
                Action item = (Action) adapter.get(i);
                if (item instanceof PlaybackControlsRow.PlayPauseAction || item instanceof PlaybackControlsRow.SkipPreviousAction
                        || item instanceof PlaybackControlsRow.SkipNextAction || TextUtils.isEmpty(item.getLabel1())) continue;
                result.add(item);
            }
        }
        result.sort((a, b) -> priority(a) - priority(b));
        return result;
    }

    private static int priority(Action item) {
        if (item.getId() == R.id.lb_control_high_quality) return 0;
        if (item.getId() == R.id.action_video_speed) return 1;
        if (item.getId() == R.id.action_chat) return 2;
        return 3;
    }

    private CharSequence actionTitle(Action item) {
        if (item.getId() == R.id.action_subscribe) {
            return activity.getString(glue.getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON
                    ? R.string.unsubscribe_from_channel : R.string.action_subscribe);
        }
        return item.getLabel1();
    }

    void requestActionsUpdate() {
        root.removeCallbacks(refreshActions);
        root.post(refreshActions);
    }

    private void updateActions() {
        if (glue == null) return;
        actions.removeAllViews();
        int size = Math.round(22 * activity.getResources().getDisplayMetrics().density);
        for (Action item : availableActions()) {
            TextView button = (TextView) activity.getLayoutInflater().inflate(R.layout.phone_action, actions, false);
            button.setText(item.getId() == R.id.lb_control_high_quality
                    ? activity.getString(R.string.action_high_quality) : actionTitle(item));
            Drawable icon = item.getIcon();
            if (icon != null && icon.getConstantState() != null) {
                Drawable copy = icon.getConstantState().newDrawable().mutate();
                copy.setBounds(0, 0, size, size);
                button.setCompoundDrawablesRelative(copy, null, null, null);
            }
            button.setOnClickListener(v -> glue.onActionClicked(item));
            button.setOnLongClickListener(v -> glue.onActionLongClicked(item));
            actions.addView(button);
        }
    }

    private void showMenu() {
        if (glue == null) return;
        List<Action> choices = availableActions();
        CharSequence[] labels = new CharSequence[choices.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = actionTitle(choices.get(i));
        menu = new AlertDialog.Builder(activity, R.style.PhonePlayerMenu)
                .setItems(labels, (dialog, position) -> glue.onActionClicked(choices.get(position)))
                .setNegativeButton(android.R.string.cancel, null).show();
        menu.getListView().setOnItemLongClickListener((parent, view, position, id) -> {
            if (!glue.onActionLongClicked(choices.get(position))) return false;
            menu.dismiss();
            return true;
        });
        menu.setOnDismissListener(dialog -> menu = null);
    }
}
