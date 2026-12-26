package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.os.SystemClock;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.misc.BiliHandoffProtocol.Control;
import com.liskovsoft.smartyoutubetv2.common.misc.BiliHandoffProtocol.Status;

final class BiliHandoffPlayer {
    private Video selection;
    private long pendingUntil;

    void open(Activity screen, String bvid) {
        Video video = Video.from(bvid);
        video.incognito = true;
        video.pendingPosMs = -1;
        PlaybackPresenter.instance(screen).openVideo(video);
        selection = video;
        pendingUntil = SystemClock.elapsedRealtime() + 30_000;
    }

    // Match the actual Video instance, not just the ID: replaying the same BV locally
    // must not grant a phone control of the replacement.
    private PlaybackView player(Activity screen) {
        if (selection == null || screen.getClass() != ViewManager.instance(screen).getActivity(PlaybackView.class)) {
            return null;
        }
        PlaybackPresenter presenter = PlaybackPresenter.instance(screen);
        PlaybackView view = presenter.getView();
        return view != null && presenter.getActivity() == screen && presenter.getVideo() == selection
                && view.getVideo() == selection && !view.isEmbed() && view.isEngineInitialized()
                && view.containsMedia() ? view : null;
    }

    void update(Activity screen, BiliHandoffProtocol protocol) {
        if (pendingUntil == 0) return;
        PlaybackView view = player(screen);
        if (view != null && view.isPlaying()) {
            protocol.complete(Status.PLAYING);
            pendingUntil = 0;
        } else if (SystemClock.elapsedRealtime() >= pendingUntil) {
            protocol.complete(Status.FAILED);
            pendingUntil = 0;
        }
    }

    boolean control(Activity screen, Control command) {
        PlaybackView view = player(screen);
        if (view == null) return false;
        switch (command) {
            case RESUME:
            case PAUSE:
                view.setPlayWhenReady(command == Control.RESUME);
                return true;
            case BACK_10:
            case FORWARD_10:
                long duration = view.getDurationMs();
                long position = view.getPositionMs();
                if (duration <= 0 || position < 0 || position > duration) return false;
                long delta = command == Control.BACK_10 ? -10_000 : Math.min(10_000, duration - position);
                view.setPositionMs(Math.max(0, position + delta));
                return true;
            default:
                return false;
        }
    }
}
