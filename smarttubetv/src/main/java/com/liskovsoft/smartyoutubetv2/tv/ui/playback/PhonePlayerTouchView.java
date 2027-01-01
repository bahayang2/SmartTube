package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.Context;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.function.Consumer;

public final class PhonePlayerTouchView extends View {
    enum Swipe { BRIGHTNESS, VOLUME, SEEK, VIDEO }

    interface SwipeListener {
        void onSwipeStart(Swipe swipe);
        void onSwipe(Swipe swipe, float distance);
        void onSwipeEnd(Swipe swipe, boolean commit);
    }

    private final GestureDetector gestures;
    private final int edge;
    private SwipeListener listener;
    private Swipe swipe;
    private boolean canSwipe;
    private float startX, startY;
    Consumer<Boolean> onSkip;

    public PhonePlayerTouchView(Context context, AttributeSet attrs) {
        super(context, attrs);
        edge = Math.max(ViewConfiguration.get(context).getScaledEdgeSlop(),
                Math.round(24 * getResources().getDisplayMetrics().density));
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                startX = e.getX();
                startY = e.getY();
                canSwipe = listener != null && startX >= edge && startX < getWidth() - edge
                        && startY >= edge && startY < getHeight() - edge;
                return true;
            }
            @Override public boolean onScroll(MotionEvent first, MotionEvent current, float dx, float dy) {
                if (!canSwipe) return false;
                if (swipe == null) {
                    float x = Math.abs(current.getX() - startX);
                    float y = Math.abs(current.getY() - startY);
                    if (x > y * 1.3f) swipe = Swipe.SEEK;
                    else if (y > x * 1.3f) {
                        if (startX < getWidth() / 3f) swipe = Swipe.BRIGHTNESS;
                        else if (startX > getWidth() * 2 / 3f) swipe = Swipe.VOLUME;
                        else swipe = Swipe.VIDEO;
                    } else return true;
                    listener.onSwipeStart(swipe);
                }
                updateSwipe(current);
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (onSkip == null) return false;
                onSkip.accept(e.getX() > getWidth() / 2f);
                return true;
            }
        });
    }

    void setSwipeListener(SwipeListener listener) {
        if (this.listener != listener) finishSwipe(false);
        this.listener = listener;
        gestures.setIsLongpressEnabled(listener == null);
    }

    private void updateSwipe(MotionEvent event) {
        float distance = swipe == Swipe.SEEK ? (event.getX() - startX) / getWidth()
                : (startY - event.getY()) / getHeight();
        listener.onSwipe(swipe, distance);
    }

    private void finishSwipe(boolean commit) {
        canSwipe = false;
        Swipe finished = swipe;
        swipe = null;
        if (finished != null) listener.onSwipeEnd(finished, commit);
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) finishSwipe(false);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (!isEnabled() || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            return super.dispatchTouchEvent(event);
        }
        if (!onFilterTouchEventForSecurity(event)) {
            finishSwipe(false);
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) finishSwipe(false);
        boolean handled = gestures.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP && swipe != null) {
            updateSwipe(event);
            finishSwipe(true);
            return true;
        }
        return handled;
    }
}
