package com.gathin.tvhome;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded 2-thread background executor and main-thread handler for launcher I/O
 * (Config loading, wallpaper decoding, tile icons, and file checks) to avoid head-of-line
 * blocking while preventing thread proliferation on 1-2 GB RAM / Cortex-A55 TVs.
 */
final class LauncherExecutors {
    private static final AtomicInteger THREAD_ID = new AtomicInteger(1);
    private static final ExecutorService IO = createIoPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LauncherExecutors() {
    }

    private static ExecutorService createIoPool() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                2, 2, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "TvHome-IO-" + THREAD_ID.getAndIncrement());
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.setDaemon(true);
            return t;
        });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    static ExecutorService io() {
        return IO;
    }

    static Handler main() {
        return MAIN;
    }
}
