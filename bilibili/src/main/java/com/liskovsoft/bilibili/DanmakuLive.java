package com.liskovsoft.bilibili;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.InflaterInputStream;

import io.reactivex.Observable;
import io.reactivex.ObservableEmitter;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

final class DanmakuLive extends WebSocketListener {
    static final String API = "https://api.live.bilibili.com/";
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).pingInterval(30, TimeUnit.SECONDS).build();
    private final ObservableEmitter<Danmaku> stream;
    private final ByteString join;
    private volatile long lastPacket = System.nanoTime();

    private DanmakuLive(ObservableEmitter<Danmaku> stream, ByteString join) {
        this.stream = stream;
        this.join = join;
    }

    static String room(String id) {
        if (id == null || !id.matches("live:[1-9][0-9]{0,17}")) throw new IllegalArgumentException("直播間編號無效");
        String requested = id.substring(5);
        JSONObject data = BiliHttp.get(API + "room/v1/Room/room_init?id=" + requested).optJSONObject("data");
        String room = BiliItem.text(data, "room_id");
        if (!BiliItem.numeric(room) || (!room.equals(requested) && !requested.equals(data.optString("short_id")))
                || data.optInt("live_status") != 1) throw new IllegalStateException("直播間未開播");
        return room;
    }

    static Observable<Danmaku> watch(String id) {
        return Observable.<Danmaku>create(emitter -> {
            try {
                String room = room(id);
                if (emitter.isDisposed()) return;
                Map<String, String> params = new HashMap<>();
                params.put("id", room);
                params.put("type", "0");
                JSONObject data = BiliHttp.wbi(API + "xlive/web-room/v1/index/getDanmuInfo", params).getJSONObject("data");
                String host = data.getJSONArray("host_list").getJSONObject(0).getString("host");
                String token = data.getString("token");
                if (!host.matches("[a-zA-Z0-9-]+\\.chat\\.bilibili\\.com") || token.isEmpty()) throw new IOException();
                String mid = BiliSignInService.instance().mid();
                JSONObject auth = new JSONObject().put("roomid", Long.parseLong(room))
                        .put("uid", mid.isEmpty() ? 0L : Long.parseLong(mid)).put("protover", 2)
                        .put("platform", "web").put("type", 2).put("key", token);
                Request request = new Request.Builder().url("wss://" + host + "/sub")
                        .header("User-Agent", BiliHttp.USER_AGENT).header("Origin", "https://live.bilibili.com").build();
                if (emitter.isDisposed()) return;
                DanmakuLive listener = new DanmakuLive(emitter.serialize(), packet(7, auth.toString()));
                WebSocket socket = CLIENT.newWebSocket(request, listener);
                Disposable heartbeat = Schedulers.io().schedulePeriodicallyDirect(() -> {
                    if (System.nanoTime() - listener.lastPacket > TimeUnit.SECONDS.toNanos(65)
                            || !socket.send(packet(2, "[object Object]"))) listener.failed();
                }, 25, 25, TimeUnit.SECONDS);
                emitter.setCancellable(() -> {
                    heartbeat.dispose();
                    socket.cancel();
                });
            } catch (IOException | JSONException | RuntimeException error) {
                emitter.tryOnError(new IOException("無法連線至直播聊天室"));
            }
        }).subscribeOn(Schedulers.io());
    }

    private void failed() {
        stream.tryOnError(new IOException("直播聊天室連線中斷"));
    }

    @Override public void onOpen(WebSocket socket, Response response) {
        if (!socket.send(join)) failed();
    }

    @Override public void onFailure(WebSocket socket, Throwable error, Response response) {
        failed();
    }

    @Override public void onClosing(WebSocket socket, int code, String reason) {
        failed();
    }

    @Override public void onMessage(WebSocket socket, ByteString bytes) {
        try {
            decode(bytes.toByteArray(), stream::onNext, true);
            lastPacket = System.nanoTime();
        } catch (IOException | JSONException | RuntimeException invalid) {
            failed();
        }
    }

    static ByteString packet(int operation, String body) {
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(16 + payload.length);
        frame.putInt(frame.capacity()).putShort((short) 16).putShort((short) 1).putInt(operation).putInt(1).put(payload);
        return ByteString.of(frame.array());
    }

    static void decode(byte[] data, Consumer<Danmaku> display, boolean allowCompressed) throws IOException, JSONException {
        ByteBuffer input = ByteBuffer.wrap(data);
        while (input.hasRemaining()) {
            int start = input.position();
            if (input.remaining() < 16) throw new IOException();
            int length = input.getInt();
            int header = input.getShort();
            int version = input.getShort();
            int operation = input.getInt();
            if (header < 16 || length < header || length > data.length - start) throw new IOException();
            input.position(start + length);
            if (operation != 5 && operation != 8) continue;
            if (version == 2 && allowCompressed) {
                try (InflaterInputStream zip = new InflaterInputStream(
                        new ByteArrayInputStream(data, start + header, length - header))) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] part = new byte[8192];
                    int n;
                    while ((n = zip.read(part)) != -1) {
                        if (out.size() + n > 4 * 1024 * 1024) throw new IOException();
                        out.write(part, 0, n);
                    }
                    decode(out.toByteArray(), display, false);
                }
                continue;
            }
            if (version != 0 && version != 1) throw new IOException();
            JSONObject message = new JSONObject(new String(data, start + header, length - header, StandardCharsets.UTF_8));
            if (operation == 8 && message.optInt("code", -1) != 0) throw new IOException();
            if (!message.optString("cmd").startsWith("DANMU_MSG")) continue;
            JSONArray info = message.optJSONArray("info");
            if (info == null || info.optJSONArray(0) == null || info.optJSONArray(2) == null) continue;
            String text = info.optString(1, "").trim();
            if (text.isEmpty() || text.length() > 512) continue;
            JSONArray style = info.optJSONArray(0);
            display.accept(new Danmaku(style.optLong(4), style.optInt(1, 1), style.optInt(3, 0xffffff),
                    text, info.optJSONArray(2).optString(1, "觀眾")));
        }
    }
}
