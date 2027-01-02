package com.liskovsoft.smartyoutubetv2.tv.ui.phone;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

/** Only the feed body participates; tabs, text inputs and player controls own their gestures. */
public final class PhoneFeedLayout extends FrameLayout {
    private final int slop, threshold;
    private float startX, startY;
    private boolean tracking, atTop, horizontal, intercepted;
    BooleanSupplier canRefresh;
    Runnable refresh;
    IntPredicate turnPage;
    private ObjectAnimator slide;

    public PhoneFeedLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        threshold = PhoneFeedAdapter.dp(this, 64);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                tracking = !systemEdge(startX);
                // A drag that scrolls back to the top must never refresh on the same stroke.
                atTop = tracking && canRefresh.getAsBoolean();
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (!tracking) break;
                float dx = Math.abs(event.getX() - startX), dy = event.getY() - startY;
                if (Math.max(dx, Math.abs(dy)) <= slop) break;
                horizontal = turnPage != null && dx > Math.abs(dy) * 1.5f;
                tracking = event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()
                        && (horizontal || (atTop && dy > dx * 1.5f));
                // A fast swipe can arrive as DOWN + UP. Cancel the card instead of clicking it.
                intercepted = tracking || event.getActionMasked() == MotionEvent.ACTION_UP;
                return intercepted;
            default:
                tracking = false;
        }
        return false;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            intercepted = false;
            resetSlide();
        }
        boolean handled = super.dispatchTouchEvent(event);
        if (!intercepted) return handled;
        float dx = event.getX() - startX, dy = event.getY() - startY;
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            tracking = false;
            settle(0);
        } else if (tracking && horizontal && action == MotionEvent.ACTION_MOVE && ValueAnimator.areAnimatorsEnabled()) {
            // Scroll the contents, not the touch target. Add resistance on long drags.
            int width = getWidth();
            scrollTo(Math.round(-dx * width / (width + 2 * Math.abs(dx))), 0);
        } else if (action == MotionEvent.ACTION_UP && tracking) {
            if (horizontal) {
                int step = dx < 0 ? 1 : -1;
                boolean change = Math.abs(dx) >= threshold && Math.abs(dx) > Math.abs(dy) * 1.5f && turnPage.test(step);
                settle(change ? step : 0);
            } else if (dy >= threshold && dy > Math.abs(dx) * 1.5f && canRefresh.getAsBoolean()) {
                refresh.run();
            }
        }
        return true;
    }

    private void settle(int step) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            resetSlide();
            return;
        }
        // The presenter swaps the page synchronously. Only the new page slides in; no delayed navigation.
        if (step != 0) scrollTo(-step * getWidth() / 3, 0);
        if (getScrollX() == 0) return;
        slide = ObjectAnimator.ofInt(this, "scrollX", getScrollX(), 0);
        slide.setInterpolator(new DecelerateInterpolator());
        slide.setDuration(step == 0 ? 160 : 220).start();
    }

    private void resetSlide() {
        if (slide != null) {
            slide.cancel();
            slide = null;
        }
        scrollTo(0, 0);
    }

    @Override protected void onDetachedFromWindow() {
        resetSlide();
        super.onDetachedFromWindow();
    }

    private boolean systemEdge(float x) {
        WindowInsets insets = getRootWindowInsets();
        if (Build.VERSION.SDK_INT < 29 || insets == null) return false;
        return x < insets.getSystemGestureInsets().left || x >= getWidth() - insets.getSystemGestureInsets().right;
    }
}
