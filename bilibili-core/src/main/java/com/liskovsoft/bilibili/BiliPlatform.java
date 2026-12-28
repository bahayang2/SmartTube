package com.liskovsoft.bilibili;

import java.awt.EventQueue;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Properties;

import io.reactivex.Scheduler;
import io.reactivex.schedulers.Schedulers;

final class BiliPlatform {
    private static final long MAX_BYTES = 8L * 1024 * 1024;
    static final Path DATA = Path.of(System.getProperty("smarttube.data",
            Path.of(System.getenv("LOCALAPPDATA"), "SmartTube-Bilibili").toString())).toAbsolutePath();
    private static final Scheduler MAIN = Schedulers.from(EventQueue::invokeLater);
    private final Path file;
    private volatile Properties values;

    BiliPlatform(String name) {
        if (!name.matches("[a-z_]+[0-9]*")) throw new IllegalArgumentException("設定名稱無效");
        file = DATA.resolve(name + ".properties");
        synchronized (BiliPlatform.class) {
            values = read();
        }
    }

    static BiliAccountStore accountStore() {
        return new BiliAccountStore();
    }

    static Scheduler mainThread() {
        return MAIN;
    }

    static void dispatch(Runnable task) {
        if (EventQueue.isDispatchThread()) task.run();
        else EventQueue.invokeLater(task);
    }

    static void warn(String tag, String message) {
        System.err.println(tag + ": " + message);
    }

    private Properties read() {
        Properties data = new Properties();
        if (Files.notExists(file)) return data;
        try (InputStream input = Files.newInputStream(file)) {
            if (Files.size(file) > MAX_BYTES) throw new IOException();
            data.load(input);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("無法讀取本機設定");
        }
        return data;
    }

    @FunctionalInterface
    interface Write {
        void accept(OutputStream output) throws IOException;
    }

    static void save(Path file, Write write) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "store-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temp)) {
                write.accept(output);
            }
            if (Files.size(temp) > MAX_BYTES) throw new IOException("本機設定超過大小限制");
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    long getLong(String key, long fallback) {
        try {
            return Long.parseLong(values.getProperty(key));
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    String getString(String key, String fallback) {
        return values.getProperty(key, fallback);
    }

    void putString(String key, String value) {
        synchronized (BiliPlatform.class) {
            Properties next = read();
            if (value == null) next.remove(key);
            else next.setProperty(key, value);
            persist(next);
        }
    }

    void putLongs(Map<String, Long> entries) {
        synchronized (BiliPlatform.class) {
            Properties next = read();
            entries.forEach((key, value) -> next.setProperty(key, value.toString()));
            persist(next);
        }
    }

    private void persist(Properties next) {
        try {
            save(file, out -> next.store(out, null));
            values = next;
        } catch (IOException failure) {
            throw new IllegalStateException("無法儲存本機設定", failure);
        }
    }
}
