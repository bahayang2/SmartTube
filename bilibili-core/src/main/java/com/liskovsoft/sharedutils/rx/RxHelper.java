package com.liskovsoft.sharedutils.rx;

import java.util.concurrent.Callable;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.schedulers.Schedulers;

public final class RxHelper {
    private RxHelper() {}

    public static <T> Observable<T> create(ObservableOnSubscribe<T> source) {
        return Observable.create(source).subscribeOn(Schedulers.io());
    }

    public static <T> Observable<T> fromCallable(Callable<T> task) {
        return Observable.fromCallable(task).subscribeOn(Schedulers.io());
    }

    public static Observable<Void> fromRunnable(Runnable task) {
        return create(emitter -> {
            task.run();
            emitter.onComplete();
        });
    }
}
