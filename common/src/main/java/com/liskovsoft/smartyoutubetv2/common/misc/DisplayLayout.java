package com.liskovsoft.smartyoutubetv2.common.misc;

final class DisplayLayout {
    private static final int[][] PRESETS = {{90, 6}, {100, 5}, {125, 4}, {150, 3}};
    int percent;
    int columns;
    int lines;
    int zoom;
    boolean dim;
    boolean info;

    DisplayLayout(int percent, int columns) {
        this.percent = percent;
        this.columns = columns;
    }

    int mode() {
        for (int i = 0; i < PRESETS.length; i++) {
            if (percent == PRESETS[i][0] && columns == PRESETS[i][1]) return i;
        }
        return PRESETS.length;
    }

    void stepMode(int direction) {
        int mode = mode();
        if (mode == PRESETS.length) mode = direction > 0 ? -1 : 0;
        int[] preset = PRESETS[(mode + direction + PRESETS.length) % PRESETS.length];
        percent = preset[0];
        columns = preset[1];
    }

    void stepText(int direction) {
        percent = Math.max(75, Math.min(200, percent + direction * 5));
    }

    void stepColumns(int direction) {
        if (columns == 0) columns = direction > 0 ? 3 : 8;
        else {
            columns += direction;
            if (columns < 3 || columns > 8) columns = 0;
        }
    }
}
