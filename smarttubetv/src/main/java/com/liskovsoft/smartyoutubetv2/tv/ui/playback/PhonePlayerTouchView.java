package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.Context;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.Consumer;

public final class PhonePlayerTouchView extends View {
    private final GestureDetector gestures;
    Consumer<Boolean> onSkip;

    public PhonePlayerTouchView(Context context, AttributeSet attrs) {
        super(context, attrs);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (onSkip == null) return false;
                onSkip.accept(e.getX() > getWidth() / 2f);
                return true;
            }
        });
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (!isEnabled() || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            return super.dispatchTouchEvent(event);
        }
        return onFilterTouchEventForSecurity(event) && gestures.onTouchEvent(event);
    }
}
