package com.liskovsoft.smartyoutubetv2.common.prefs;

import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

final class ProfileSave implements Runnable {
    private final Runnable write;
    private boolean pending;

    ProfileSave(Runnable write) {
        this.write = write;
    }

    void schedule(long delayMs) {
        pending = true;
        Utils.postDelayed(this, delayMs);
    }

    void flush() {
        if (pending) {
            Utils.removeCallbacks(this);
            run();
        }
    }

    @Override public void run() {
        pending = false;
        write.run();
    }
}
