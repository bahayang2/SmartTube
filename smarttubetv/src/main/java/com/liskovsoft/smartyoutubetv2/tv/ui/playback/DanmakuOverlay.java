package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import com.google.android.exoplayer2.Player;
import com.liskovsoft.bilibili.Danmaku;
import com.liskovsoft.bilibili.DanmakuSegment;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.ChatReceiverImpl;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.DanmakuSettings;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.chat.LiveChatView;

import java.util.concurrent.TimeUnit;

import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;

final class DanmakuOverlay extends View implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int DURATION = 7000;
    private final Player player;
    private final DanmakuSettings settings;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ChatReceiverImpl chat = new ChatReceiverImpl();
    private final Runnable tick = this::advance;
    private final Line[] lines = new Line[10];
    private final LiveChatView sidebar;
    private String id;
    private boolean live;
    private long segmentIndex;
    private DanmakuSegment segment;
    private Disposable request;
    private long lastTime;
    private int rows;
    private int alpha;

    private static final class Line {
        Danmaku item;
        float width;
        long start;
    }

    DanmakuOverlay(ViewGroup root, Player player) {
        super(root.getContext());
        this.player = player;
        sidebar = root.findViewById(R.id.live_chat);
        settings = new DanmakuSettings(getContext());
        settings.prefs.registerOnSharedPreferenceChangeListener(this);
        for (int i = 0; i < lines.length; i++) lines[i] = new Line();
        root.addView(this, 1, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setVisibility(GONE);
    }

    void bind(String videoId) {
        id = Danmaku.supports(videoId) ? videoId : null;
        live = id != null && id.startsWith("live:");
        stop();
        update();
    }

    void release() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this);
        bind(null);
        ((ViewGroup) getParent()).removeView(this);
    }

    private void clear() {
        for (Line line : lines) line.item = null;
        invalidate();
    }

    private void stop() {
        removeCallbacks(tick);
        RxHelper.disposeActions(request);
        request = null;
        segmentIndex = 0;
        segment = null;
        lastTime = 0;
        clear();
        sidebar.setChatReceiver(null);
        setVisibility(GONE);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        settings.refresh();
        // Discard messages accepted by the old filters, not by unrelated style changes.
        if (live && ("words".equals(key) || "mono".equals(key) || "scroll".equals(key))) {
            sidebar.setChatReceiver(null);
        }
        update();
    }

    private void update() {
        if (id == null || (!settings.enabled() && !(live && settings.chat()))) {
            stop();
            return;
        }
        setVisibility(VISIBLE);
        clear();
        rows = settings.rows();
        alpha = settings.opacity();
        float density = getResources().getDisplayMetrics().density;
        paint.setTextSize(settings.size() * density);
        paint.setShadowLayer(3 * density, 1, 1, 0xff000000);
        if (live) {
            sidebar.setChatReceiver(settings.chat() ? chat : null);
            if (request == null || request.isDisposed()) connect();
        } else {
            removeCallbacks(tick);
            advance();
        }
    }

    private void connect() {
        request = Danmaku.watchLive(id)
                .retryWhen(errors -> errors.zipWith(io.reactivex.Observable.range(1, 4), (error, attempt) -> attempt)
                        .flatMap(attempt -> attempt < 4 ? io.reactivex.Observable.timer(5L * attempt, TimeUnit.SECONDS)
                                : io.reactivex.Observable.error(new IllegalStateException())))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::display, error -> MessageHelpers.showMessage(getContext(), "直播聊天室已斷線，請關閉再開啟彈幕"));
    }

    private void advance() {
        long now = Math.max(0, player.getCurrentPosition());
        long index = now / DanmakuSegment.LENGTH_MS + 1;
        if (now < lastTime || now - lastTime > 1000) clear();
        lastTime = now;
        if (segmentIndex != index) {
            segmentIndex = index;
            segment = null;
            RxHelper.disposeActions(request);
            String video = id;
            request = RxHelper.execute(RxHelper.fromCallable(() -> DanmakuSegment.load(video, index)),
                    result -> segment = result,
                    error -> MessageHelpers.showMessage(getContext(), "無法載入此段彈幕"));
        }
        if (segment != null) segment.advance(now, this::display);
        postDelayed(tick, 100);
    }

    private void display(Danmaku item) {
        if (!settings.accepts(item)) return;
        if (live && settings.chat()) chat.addChatItem(item);
        if (!settings.enabled() || getWidth() == 0) return;
        long now = clock();
        int count = Math.min(rows, (int) (getHeight() * .75f / (paint.getTextSize() * 1.35f)));
        for (int i = 0; i < count; i++) {
            Line line = lines[item.mode == 4 ? count - 1 - i : i];
            if (line.item != null && now - line.start < DURATION) continue;
            line.item = item;
            line.width = paint.measureText(item.text);
            line.start = live ? now : item.timeMs;
            invalidate();
            break;
        }
    }

    private long clock() {
        return live ? SystemClock.elapsedRealtime() : player.getCurrentPosition();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = clock();
        boolean active = false;
        for (int i = 0; i < rows; i++) {
            Line line = lines[i];
            if (line.item == null) continue;
            long elapsed = now - line.start;
            if (elapsed < 0 || elapsed >= DURATION) {
                line.item = null;
                continue;
            }
            active = true;
            Danmaku item = line.item;
            float travel = (getWidth() + line.width) * elapsed / DURATION;
            float x = item.mode == 4 || item.mode == 5 ? (getWidth() - line.width) / 2
                    : item.mode == 6 ? travel - line.width : getWidth() - travel;
            float y = item.mode == 4 ? getHeight() * .8f - (rows - 1 - i) * paint.getTextSize() * 1.35f
                    : (i + 1) * paint.getTextSize() * 1.35f;
            paint.setColor(item.color | alpha << 24);
            canvas.drawText(item.text, x, y, paint);
        }
        if (active) {
            if (live || (player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_READY)) {
                postInvalidateOnAnimation();
            } else {
                postInvalidateDelayed(200);
            }
        }
    }

    void showSettings() {
        if (id == null) return;
        AppDialogPresenter dialog = AppDialogPresenter.instance(getContext());
        String video = id;
        settings.append(dialog);
        dialog.appendSingleButton(UiOptionItem.from(live ? "發送直播彈幕" : "發送影片彈幕", option -> {
            if (video.equals(id)) DanmakuSendDialog.show(dialog.getContext(), video, player.getCurrentPosition(),
                    () -> video.equals(id));
        }));
        dialog.showDialog(live ? "直播彈幕" : "影片彈幕");
    }
}
