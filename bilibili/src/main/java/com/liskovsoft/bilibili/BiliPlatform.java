package com.liskovsoft.bilibili;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.util.Map;

import io.reactivex.Scheduler;
import io.reactivex.android.schedulers.AndroidSchedulers;

final class BiliPlatform {
    private final SharedPreferences prefs;

    BiliPlatform(String name) {
        prefs = BiliServiceManager.context().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    static BiliAccountStore accountStore() {
        return new BiliAccountStore(BiliServiceManager.context());
    }

    static Scheduler mainThread() {
        return AndroidSchedulers.mainThread();
    }

    static void dispatch(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else new Handler(Looper.getMainLooper()).post(task);
    }

    static void warn(String tag, String message) {
        android.util.Log.w(tag, message);
    }

    long getLong(String key, long fallback) {
        return prefs.getLong(key, fallback);
    }

    String getString(String key, String fallback) {
        return prefs.getString(key, fallback);
    }

    void putString(String key, String value) {
        prefs.edit().putString(key, value).apply();
    }

    void putLongs(Map<String, Long> values) {
        SharedPreferences.Editor edit = prefs.edit();
        for (Map.Entry<String, Long> pair : values.entrySet()) edit.putLong(pair.getKey(), pair.getValue());
        edit.apply();
    }
}
