package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

final class WebLoginCursor {
    private final View page;
    private final View cursor;
    private final View toolbar;
    private final int step;
    private int x;
    private int y;
    private long pressTime;

    WebLoginCursor(View page, View cursor, View toolbar) {
        this.page = page;
        this.cursor = cursor;
        this.toolbar = toolbar;
        step = Math.round(10 * page.getResources().getDisplayMetrics().density);
        page.setOnFocusChangeListener((v, focused) -> {
            cursor.setVisibility(focused ? View.VISIBLE : View.INVISIBLE);
            if (!focused && pressTime != 0) touch(MotionEvent.ACTION_CANCEL, android.os.SystemClock.uptimeMillis());
        });
        page.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (oldR == oldL) {
                x = v.getWidth() / 2;
                y = v.getHeight() / 2;
            }
            move(0, 0);
        });
    }

    boolean dispatch(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                touch(MotionEvent.ACTION_DOWN, event.getEventTime());
            } else if (event.getAction() == KeyEvent.ACTION_UP && pressTime != 0) {
                touch(event.isCanceled() ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, event.getEventTime());
            }
            return true;
        }
        int dx = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx == 0 && dy == 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int distance = event.getRepeatCount() > 4 ? 2 * step : step;
            move(dx * distance, dy * distance);
            if (pressTime != 0) touch(MotionEvent.ACTION_MOVE, event.getEventTime());
        }
        return true;
    }

    private void move(int dx, int dy) {
        int height = page.getHeight();
        if (pressTime == 0 && (y + dy < 0 || y + dy >= height)) {
            if (page.canScrollVertically(dy)) page.scrollBy(0, 3 * dy);
            else if (dy < 0) toolbar.requestFocus();
        }
        x = Math.max(0, Math.min(page.getWidth() - 1, x + dx));
        y = Math.max(0, Math.min(height - 1, y + dy));
        cursor.setX(page.getLeft() + x - cursor.getMeasuredWidth() / 2f);
        cursor.setY(page.getTop() + y - cursor.getMeasuredHeight() / 2f);
    }

    private void touch(int action, long time) {
        if (action == MotionEvent.ACTION_DOWN) pressTime = time;
        MotionEvent event = MotionEvent.obtain(pressTime, time, action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) pressTime = 0;
        try {
            page.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }
}
