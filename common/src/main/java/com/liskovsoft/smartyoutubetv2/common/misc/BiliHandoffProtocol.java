package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.LongSupplier;

/** BTLAN2 only. Read fixed-size frames on the peer thread; serialize all decisions on the UI thread. */
final class BiliHandoffProtocol {
    static final int MAGIC = 0x42544c32;
    static final int PAIR = 1, RECONNECT = 2;
    static final int PLAY = 1, STATUS = 2, PING = 3, REMOTE = 0x40;
    private static final long OFFER_MS = 180_000, SESSION_MS = 7_200_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    enum Status { ACCEPTED, PLAYING, FAILED, REPLACED, UNAVAILABLE }
    enum Control { RESUME, PAUSE, BACK_10, FORWARD_10 }

    interface Receiver {
        void confirm(InetAddress phone);
        boolean play(String bvid);
        boolean control(Control action);
    }

    private final Receiver receiver;
    private final LongSupplier clock;
    private final long started;
    private final ArrayDeque<byte[]> replaced = new ArrayDeque<>();
    private byte[] bootstrap = random(24);
    private byte[] credential;
    private Socket active;
    private boolean approved, closed;
    private byte[] current;
    private Status status;

    BiliHandoffProtocol(Receiver receiver, LongSupplier clock) {
        this.receiver = receiver;
        this.clock = clock;
        started = clock.getAsLong();
    }

    static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static byte[] random(int size) {
        byte[] result = new byte[size];
        RANDOM.nextBytes(result);
        return result;
    }

    String offer(String endpoint, String pin) {
        if (bootstrap == null || remaining() <= 0) throw new IllegalStateException();
        return "BTLAN2:" + endpoint + ":" + pin + ":" + encode(bootstrap);
    }

    long remaining() {
        return closed ? 0 : (approved ? SESSION_MS : OFFER_MS) - (clock.getAsLong() - started);
    }

    boolean approve() {
        approved = credential != null && remaining() > 0;
        return approved;
    }

    static byte[] read(DataInputStream input, int size) throws IOException {
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return bytes;
    }

    // The phone allows only five seconds for the TLS exchange. Issue the temporary credential
    // now, but authorize no selection or control until the TV confirms the scanning phone.
    byte[] authenticate(Socket peer, int kind, byte[] proof) throws IOException {
        byte[] expected = kind == PAIR ? bootstrap : kind == RECONNECT ? credential : null;
        if (remaining() <= 0 || expected == null || !MessageDigest.isEqual(expected, proof)) return null;
        if (kind == PAIR) {
            Arrays.fill(bootstrap, (byte) 0);
            bootstrap = null;
            credential = random(32);
            receiver.confirm(peer.getInetAddress());
        } else if (!approved && !peer.getInetAddress().equals(active.getInetAddress())) {
            return null;
        }
        Socket previous = active;
        active = peer;
        if (previous != null) previous.close();
        return kind == PAIR ? credential.clone() : new byte[0];
    }

    long lifetime() {
        return SESSION_MS - (clock.getAsLong() - started);
    }

    static final class Frame {
        final int op;
        final byte[] id;
        final String bvid;
        final Control control;

        Frame(int op, DataInputStream input) throws IOException {
            this.op = op;
            id = op == STATUS || op == REMOTE ? read(input, 16) : null;
            bvid = op == PLAY ? new String(read(input, 12), StandardCharsets.US_ASCII) : null;
            if (op == PLAY && !bvid.matches("BV[A-Za-z0-9]{10}")) throw new IOException("Invalid BVID");
            // TV extension: 0x40 + current 16-byte PLAY receipt + command (1..4); reply 1/0.
            if (op == REMOTE) {
                int command = input.readUnsignedByte();
                if (command < 1 || command > Control.values().length) throw new IOException("Unknown control");
                control = Control.values()[command - 1];
            } else {
                if (op != PLAY && op != STATUS && op != PING) throw new IOException("Unknown operation");
                control = null;
            }
        }
    }

    byte[] respond(Socket peer, Frame frame) throws IOException {
        if (peer != active || remaining() <= 0) throw new IOException("Session unavailable");
        switch (frame.op) {
            case PING:
                return new byte[]{PING};
            case PLAY:
                if (current != null) {
                    if (replaced.size() == 16) replaced.removeFirst();
                    replaced.addLast(current);
                }
                current = random(16);
                status = approved && receiver.play(frame.bvid) ? Status.ACCEPTED : Status.UNAVAILABLE;
                return current;
            case STATUS:
                Status result = Status.UNAVAILABLE;
                if (Arrays.equals(current, frame.id)) result = status;
                else for (byte[] id : replaced) {
                    if (Arrays.equals(id, frame.id)) result = Status.REPLACED;
                }
                return new byte[]{(byte) result.ordinal()};
            case REMOTE:
                boolean ok = approved && status == Status.PLAYING && Arrays.equals(current, frame.id)
                        && receiver.control(frame.control);
                return new byte[]{(byte) (ok ? 1 : 0)};
            default:
                throw new IOException("Unknown operation");
        }
    }

    void complete(Status result) {
        if (status == Status.ACCEPTED) status = result;
    }

    void close() {
        closed = true;
        active = null;
        if (bootstrap != null) Arrays.fill(bootstrap, (byte) 0);
        if (credential != null) Arrays.fill(credential, (byte) 0);
    }
}
