package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLSocket;

import static com.liskovsoft.smartyoutubetv2.common.misc.BiliHandoffProtocol.*;

final class BiliHandoffServer implements Closeable {
    private static final int IO_MS = 5_000;
    private final BiliHandoffProtocol protocol;
    private final Executor main;
    private final BiliHandoffTls tls;
    private final Set<Socket> peers = new HashSet<>();
    private final ScheduledThreadPoolExecutor deadlines = new ScheduledThreadPoolExecutor(1);
    private ServerSocket listener;
    private volatile boolean closed;

    BiliHandoffServer(BiliHandoffProtocol protocol, Executor main, BiliHandoffTls tls) {
        this.protocol = protocol;
        this.main = main;
        this.tls = tls;
        deadlines.setRemoveOnCancelPolicy(true);
    }

    String bind(Inet4Address address) throws IOException {
        if (!address.isSiteLocalAddress()) throw new IOException("Private IPv4 required");
        listener = new ServerSocket(0, 4, address);
        String endpoint = address.getHostAddress() + ":" + listener.getLocalPort();
        return onMain(() -> protocol.offer(endpoint, tls.pin));
    }

    static boolean onLink(InetAddress local, InetAddress remote, int prefix) {
        if (!(local instanceof Inet4Address) || !(remote instanceof Inet4Address)
                || !local.isSiteLocalAddress() || !remote.isSiteLocalAddress()
                || prefix < 8 || prefix > 31 || local.equals(remote)) return false;
        byte[] a = local.getAddress(), b = remote.getAddress();
        for (int i = 0; i < prefix; i++) {
            if (((a[i / 8] ^ b[i / 8]) & (128 >> (i % 8))) != 0) return false;
        }
        return true;
    }

    void listen(int prefix) throws IOException {
        while (!closed) {
            Socket peer = listener.accept();
            synchronized (peers) {
                if (closed || peers.size() >= 4 || !onLink(listener.getInetAddress(), peer.getInetAddress(), prefix)) {
                    shut(peer);
                    continue;
                }
                peers.add(peer);
            }
            new Thread(() -> {
                try {
                    exchange(peer);
                } catch (IOException | IllegalArgumentException rejected) {
                    // Malformed, timed out or disconnected. Never log peer data.
                } finally {
                    shut(peer);
                    synchronized (peers) { peers.remove(peer); }
                }
            }, "Bili TV peer").start();
        }
    }

    private <T> T onMain(Callable<T> action) throws IOException {
        FutureTask<T> task = new FutureTask<>(() -> {
            if (closed) throw new IOException("Closed");
            return action.call();
        });
        main.execute(task);
        try {
            return task.get(IO_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IOException(failure);
        } finally {
            task.cancel(false);
        }
    }

    private ScheduledFuture<?> deadline(Socket peer, long delay) throws IOException {
        synchronized (peers) {
            if (closed) throw new IOException("Closed");
            return deadlines.schedule(() -> shut(peer), delay, TimeUnit.MILLISECONDS);
        }
    }

    void exchange(Socket peer) throws IOException {
        ScheduledFuture<?> guard = deadline(peer, IO_MS);
        try {
            peer.setTcpNoDelay(true);
            SSLSocket socket = (SSLSocket) tls.context.getSocketFactory().createSocket(
                    peer, peer.getInetAddress().getHostAddress(), peer.getPort(), true);
            socket.setUseClientMode(false);
            boolean modern = Arrays.asList(socket.getSupportedProtocols()).contains("TLSv1.3");
            socket.setEnabledProtocols(modern ? new String[]{"TLSv1.3", "TLSv1.2"} : new String[]{"TLSv1.2"});
            socket.startHandshake();
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            if (in.readInt() != MAGIC) return;
            int kind = in.readUnsignedByte();
            if (kind != PAIR && kind != RECONNECT) return;
            byte[] proof = read(in, kind == PAIR ? 24 : 32);
            byte[] key;
            try {
                key = onMain(() -> peer.isClosed() ? null : protocol.authenticate(peer, kind, proof));
            } finally {
                Arrays.fill(proof, (byte) 0);
            }
            long lifetime = protocol.lifetime();
            try {
                out.writeInt(MAGIC);
                out.writeByte(key == null || lifetime <= 0 ? 0 : 1);
                if (key != null && lifetime > 0) {
                    out.writeLong(lifetime);
                    out.write(key);
                }
                out.flush();
            } finally {
                if (key != null) Arrays.fill(key, (byte) 0);
            }
            if (key == null || lifetime <= 0) return;
            guard.cancel(false);
            guard = deadline(peer, lifetime);
            int op;
            while ((op = in.read()) >= 0) {
                ScheduledFuture<?> limit = deadline(peer, IO_MS);
                try {
                    Frame frame = new Frame(op, in);
                    out.write(onMain(() -> {
                        if (peer.isClosed()) throw new IOException("Expired frame");
                        return protocol.respond(peer, frame);
                    }));
                    out.flush();
                } finally {
                    limit.cancel(false);
                }
            }
        } finally {
            shut(peer);
            guard.cancel(false);
        }
    }

    private static void shut(Closeable value) {
        if (value != null) {
            try { value.close(); } catch (IOException alreadyClosed) { /* best effort on teardown */ }
        }
    }

    @Override public void close() {
        synchronized (peers) {
            closed = true;
            shut(listener);
            for (Socket peer : peers) shut(peer);
            deadlines.shutdownNow();
        }
    }
}
