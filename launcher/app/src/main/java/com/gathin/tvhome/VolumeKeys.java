package com.gathin.tvhome;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

/**
 * consume_volume_keys: some firmware (TCL G03, Android 11, #1100) applies a volume key before the key
 * services' filter and again when the service hands it back, so one tap moved two steps. The services swallow
 * Volume Up/Down instead, which leaves the firmware's first step; a swallowed key gets no auto-repeat, so a held
 * one is repeated here, from the same delay and at about the rate Android uses.
 *
 * The state is per process, not per service: with HomeKeyService and InputKeyService both bound, each sees the
 * same press, and the second call restarts the same repeat instead of adding a second one.
 */
final class VolumeKeys {
    static final long REPEAT_DELAY_MS = 500;
    static final long REPEAT_INTERVAL_MS = 60;
    static final long HOLD_DELAY_MS = 350;
    static final long HOLD_INTERVAL_MS = 70;
    static final int MAX_REPEATS = 120;

    /** Created on first use, so the class loads in JVM tests that only call the pure methods. */
    private static Handler handler;
    private static Runnable step;
    private static long activeDownTime = -1;
    private static int activeKeyCode;

    private VolumeKeys() {
    }

    /** AudioManager direction for a volume key, or 0 for any other key. */
    static int direction(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) return AudioManager.ADJUST_RAISE;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return AudioManager.ADJUST_LOWER;
        return 0;
    }

    /** Whether this event starts or ends a press; a repeated down event changes nothing. */
    static boolean changesPress(int action, int repeatCount) {
        return action != KeyEvent.ACTION_DOWN || repeatCount == 0;
    }

    /** True when releasing or canceling {@code keyCode} belongs to the repeat currently running. */
    static boolean releaseMatchesActive(int activeKey, int releaseKey) {
        return activeKey == 0 || releaseKey == activeKey;
    }

    private static boolean releaseMatchesActive(int keyCode) {
        return releaseMatchesActive(activeKeyCode, keyCode);
    }

    /** In hold-repeat mode, the initial down passes through cleanly for a +/-1 tap before repeat kicks in. */
    static boolean shouldPassInitialPress(int action, int repeatCount) {
        return action == KeyEvent.ACTION_DOWN && repeatCount == 0;
    }

    /**
     * Long-press volume repeat: passes initial press and release through cleanly so short taps keep their exact +/-1
     * step, while holding Volume Up or Down repeats smoothly every HOLD_INTERVAL_MS after HOLD_DELAY_MS.
     */
    static boolean handleHoldRepeat(Context context, KeyEvent event) {
        int direction = direction(event.getKeyCode());
        if (direction == 0) return false;
        int action = event.getAction();
        int repeat = event.getRepeatCount();
        long downTime = event.getDownTime();
        if (action == KeyEvent.ACTION_DOWN) {
            if (shouldPassInitialPress(action, repeat)) {
                if (activeDownTime == downTime && activeKeyCode == event.getKeyCode() && step != null) {
                    return false;
                }
                startRepeat(context, direction, event.getKeyCode(), downTime, HOLD_DELAY_MS, HOLD_INTERVAL_MS);
                return false;
            }
            return activeDownTime == downTime && activeKeyCode == event.getKeyCode();
        }
        if (action == KeyEvent.ACTION_UP || action == KeyEvent.ACTION_MULTIPLE) {
            if (releaseMatchesActive(event.getKeyCode())) stop();
            return false;
        }
        return false;
    }

    /** Swallows a volume key (true) and repeats it while held; any other key is left alone (false). */
    static boolean handle(Context context, KeyEvent event) {
        int direction = direction(event.getKeyCode());
        if (direction == 0) return false;
        if (!changesPress(event.getAction(), event.getRepeatCount())) return true;
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            if (releaseMatchesActive(event.getKeyCode())) stop();
            return true;
        }
        stop();
        startRepeat(context, direction, event.getKeyCode(), event.getDownTime(), REPEAT_DELAY_MS, REPEAT_INTERVAL_MS);
        return true;
    }

    private static void startRepeat(Context context, int direction, int keyCode, long downTime,
                                    long delayMs, long intervalMs) {
        stop();
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (audio == null) return;
        activeDownTime = downTime;
        activeKeyCode = keyCode;
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        step = new Runnable() {
            private int repeats = 0;

            @Override
            public void run() {
                if (repeats++ >= MAX_REPEATS) {
                    stop();
                    return;
                }
                try {
                    audio.adjustVolume(direction, AudioManager.FLAG_SHOW_UI);
                } catch (SecurityException | IllegalArgumentException ignored) {
                    stop();
                    return;
                }
                handler.postDelayed(this, intervalMs);
            }
        };
        handler.postDelayed(step, delayMs);
    }

    /** Ends a repeat in progress, e.g. when the service goes away while a key is held. */
    static void stop() {
        if (handler != null && step != null) handler.removeCallbacks(step);
        step = null;
        activeDownTime = -1;
        activeKeyCode = 0;
    }
}
