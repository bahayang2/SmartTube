package com.liskovsoft.bilibili;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** One six-minute DmSegMobileReply. Progress is absolute, including in later segments. */
public final class DanmakuSegment {
    public static final long LENGTH_MS = 360_000;
    private final List<Danmaku> items = new ArrayList<>();
    private int cursor;
    private long last = -1;

    public static DanmakuSegment load(String id, long index) {
        BiliVideoDetails video = BiliVideoDetails.load(id);
        byte[] bytes = BiliHttp.bytes(BiliVideoDetails.API + "v2/dm/web/seg.so?type=1&oid=" + video.cid
                + "&segment_index=" + index);
        return new DanmakuSegment(bytes);
    }

    DanmakuSegment(byte[] data) {
        ByteBuffer input = ByteBuffer.wrap(data);
        while (input.hasRemaining()) {
            int tag = number(input);
            if (tag != 10) {
                skip(input, tag);
                continue;
            }
            int end = end(input);
            input.limit(end);
            readItem(input);
            input.limit(data.length);
        }
        items.sort(Comparator.comparingLong(item -> item.timeMs));
    }

    private void readItem(ByteBuffer input) {
        int progress = 0, mode = 0, color = 0;
        String text = "";
        while (input.hasRemaining()) {
            int tag = number(input);
            switch (tag) {
                case 16: progress = number(input); break;
                case 24: mode = number(input); break;
                case 40: color = number(input); break;
                case 58:
                    int end = end(input);
                    int size = end - input.position();
                    if (size <= 512) text = new String(input.array(), input.position(), size, StandardCharsets.UTF_8);
                    input.position(end);
                    break;
                default: skip(input, tag);
            }
        }
        // Never render executable/code, advanced or BAS payloads as viewer text.
        if (progress >= 0 && mode >= 1 && mode <= 6 && !text.trim().isEmpty()) {
            items.add(new Danmaku(progress, mode, color, text, ""));
        }
    }

    private static int number(ByteBuffer input) {
        long value = 0;
        for (int shift = 0; shift <= 63 && input.hasRemaining(); shift += 7) {
            int b = input.get() & 255;
            value |= (long) (b & 127) << shift;
            if (b < 128) return (int) value;
        }
        throw new IllegalArgumentException("彈幕整數格式有誤");
    }

    private static int end(ByteBuffer input) {
        int length = number(input);
        if (length < 0 || length > input.remaining()) throw new IllegalArgumentException("彈幕長度有誤");
        return input.position() + length;
    }

    private static void skip(ByteBuffer input, int tag) {
        if (tag < 8) throw new IllegalArgumentException("彈幕欄位有誤");
        switch (tag & 7) {
            case 0: number(input); break;
            case 1: input.position(input.position() + 8); break;
            case 2: input.position(end(input)); break;
            case 5: input.position(input.position() + 4); break;
            default: throw new IllegalArgumentException("彈幕格式有誤");
        }
    }

    public void advance(long now, Consumer<Danmaku> display) {
        if (last < 0 || now < last || now - last > 1000) {
            // Seek or late network response: don't replay a backlog of stale comments.
            int low = 0, high = items.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (items.get(middle).timeMs < now - 750) low = middle + 1;
                else high = middle;
            }
            cursor = low;
        }
        last = now;
        while (cursor < items.size() && items.get(cursor).timeMs <= now) display.accept(items.get(cursor++));
    }
}
