package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.AttributeSet;
import android.view.Display;
import android.view.View;
import android.widget.TextView;

import java.util.Calendar;

/**
 * Ultra-responsive, zero-allocation live clock for Android TV.
 *
 * Renders prominent hours and minutes accompanied by clean baseline-aligned seconds
 * via RelativeSizeSpan(0.62f) and ForegroundColorSpan.
 *
 * Ticks precisely at wall-clock second boundaries without triggering full-window
 * layout shifts, ghosting, or freezing across sleep/standby cycles.
 */
public class LiveClockView extends TextView {

    public static final class TimeComponents {
        public final int hour;
        public final int minute;
        public final int second;
        public final int secStartIndex;
        public final int secEndIndex;
        public final String timeString;

        public TimeComponents(int hour, int minute, int second, int secStartIndex, int secEndIndex, String timeString) {
            this.hour = hour;
            this.minute = minute;
            this.second = second;
            this.secStartIndex = secStartIndex;
            this.secEndIndex = secEndIndex;
            this.timeString = timeString;
        }
    }

    public static TimeComponents computeTime(Calendar cal, boolean is24) {
        int hour = is24 ? cal.get(Calendar.HOUR_OF_DAY) : cal.get(Calendar.HOUR);
        if (!is24 && hour == 0) hour = 12;
        int min = cal.get(Calendar.MINUTE);
        int sec = cal.get(Calendar.SECOND);

        StringBuilder sb = new StringBuilder(10);
        if (is24 && hour < 10) {
            sb.append('0');
        }
        sb.append(hour);
        sb.append(':');
        sb.append((char) ('0' + (min / 10)));
        sb.append((char) ('0' + (min % 10)));

        int secStart = sb.length();
        sb.append(':');
        sb.append((char) ('0' + (sec / 10)));
        sb.append((char) ('0' + (sec % 10)));
        int secEnd = sb.length();

        return new TimeComponents(hour, min, sec, secStart, secEnd, sb.toString());
    }

    private final SpannableStringBuilder spanBuilder = new SpannableStringBuilder();
    private final RelativeSizeSpan sizeSpan = new RelativeSizeSpan(0.62f);
    private final StyleSpan boldSpan = new StyleSpan(Typeface.NORMAL);
    private final StyleSpan normalSpan = new StyleSpan(Typeface.NORMAL);
    private ForegroundColorSpan colorSpan;
    private int cachedColor;
    private final Calendar calendar = Calendar.getInstance();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean attached;
    private boolean shouldTick = false;
    private boolean receiverRegistered;
    private DisplayManager displayManager;
    private Boolean cachedIs24 = null;
    private String cachedClockFormat = null;
    private int lastHour = -1;
    private int lastMin = -1;
    private int lastSec = -1;
    private int lastTextColor = 0;
    private boolean lastIs24 = false;
    private boolean showSeconds = true;
    private int lockedDigitBucket = -1;
    private float lockedTextSize = -1f;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!attached || !shouldTick || !isShown()) {
                return;
            }
            updateTime();
            scheduleNextTick();
        }
    };

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent != null ? intent.getAction() : null;
            if (!Intent.ACTION_TIME_TICK.equals(action)) {
                cachedIs24 = null;
            }
            if (Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                    || Intent.ACTION_TIME_CHANGED.equals(action)) {
                calendar.setTimeZone(java.util.TimeZone.getDefault());
                lastHour = -1;
            }
            if (attached) {
                resumeTickingIfEnabled();
            } else {
                updateTime();
            }
        }
    };

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayChanged(int displayId) {
            Display d = getDisplay();
            if (d != null && d.getState() == Display.STATE_ON && attached) {
                resumeTickingIfEnabled();
            } else if (d != null && d.getState() == Display.STATE_OFF) {
                handler.removeCallbacks(ticker);
            }
        }

        @Override public void onDisplayAdded(int displayId) {}
        @Override public void onDisplayRemoved(int displayId) {}
    };

    public LiveClockView(Context context) {
        this(context, null);
    }

    public LiveClockView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiveClockView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setSingleLine(true);
        setFontFeatureSettings("tnum");
        updateTime();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        registerReceivers();
        startTicking();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        unregisterReceivers();
        stopTicking();
        handler.removeCallbacksAndMessages(null);
    }

    private void registerReceivers() {
        if (!receiverRegistered) {
            try {
                IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_TIME_TICK);
                filter.addAction(Intent.ACTION_TIME_CHANGED);
                filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
                filter.addAction(Intent.ACTION_SCREEN_ON);
                filter.addAction(Intent.ACTION_USER_PRESENT);
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    getContext().registerReceiver(timeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    getContext().registerReceiver(timeReceiver, filter);
                }
                receiverRegistered = true;
            } catch (Exception ignored) {}
        }
        if (displayManager == null) {
            displayManager = (DisplayManager) getContext().getSystemService(Context.DISPLAY_SERVICE);
        }
        if (displayManager != null) {
            try {
                displayManager.registerDisplayListener(displayListener, handler);
            } catch (Exception ignored) {}
        }
    }

    private void unregisterReceivers() {
        if (receiverRegistered) {
            try {
                getContext().unregisterReceiver(timeReceiver);
            } catch (Exception ignored) {}
            receiverRegistered = false;
        }
        if (displayManager != null) {
            try {
                displayManager.unregisterDisplayListener(displayListener);
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (isShown()) {
            resumeTickingIfEnabled();
        } else {
            handler.removeCallbacks(ticker);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == View.VISIBLE && isShown()) {
            resumeTickingIfEnabled();
        } else {
            handler.removeCallbacks(ticker);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && isShown()) {
            resumeTickingIfEnabled();
        }
    }

    public void setClockFormat(String mode) {
        this.cachedClockFormat = mode;
        this.cachedIs24 = ClockFormat.is24(getContext(), mode);
        this.lastHour = -1;
        this.lastMin = -1;
        this.lastSec = -1;
        this.lockedDigitBucket = -1;
        updateTime();
    }

    public void setShowSeconds(boolean show) {
        if (this.showSeconds == show) return;
        this.showSeconds = show;
        this.lastHour = -1;
        this.lastMin = -1;
        this.lastSec = -1;
        this.lockedDigitBucket = -1;
        updateTime();
    }

    public void startTicking() {
        shouldTick = true;
        resumeTickingIfEnabled();
    }

    private void resumeTickingIfEnabled() {
        if (!shouldTick) return;
        handler.removeCallbacks(ticker);
        updateTime();
        if (attached && isShown()) {
            scheduleNextTick();
        }
    }

    private void scheduleNextTick() {
        long now = System.currentTimeMillis();
        long delay = 1000L - (now % 1000L);
        if (delay < 10L) delay = 10L;
        handler.postDelayed(ticker, delay);
    }

    public void stopTicking() {
        shouldTick = false;
        handler.removeCallbacks(ticker);
    }

    public void updateTime() {
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        if (!tz.equals(calendar.getTimeZone())) {
            calendar.setTimeZone(tz);
            lastHour = -1;
        }
        calendar.setTimeInMillis(System.currentTimeMillis());
        if (cachedIs24 == null) {
            if (cachedClockFormat != null) {
                cachedIs24 = ClockFormat.is24(getContext(), cachedClockFormat);
            } else {
                cachedIs24 = DateFormat.is24HourFormat(getContext());
                if (attached) {
                    final Context appCtx = getContext().getApplicationContext();
                    LauncherExecutors.io().execute(() -> {
                        try {
                            String fmt = Config.load(appCtx).clockFormat;
                            LauncherExecutors.main().post(() -> {
                                if (cachedClockFormat == null) {
                                    cachedClockFormat = fmt;
                                    cachedIs24 = ClockFormat.is24(appCtx, fmt);
                                    updateTime();
                                }
                            });
                        } catch (Exception ignored) {}
                    });
                }
            }
        }
        boolean is24 = cachedIs24 != null ? cachedIs24 : DateFormat.is24HourFormat(getContext());

        int hour = is24 ? calendar.get(Calendar.HOUR_OF_DAY) : calendar.get(Calendar.HOUR);
        if (!is24 && hour == 0) hour = 12;
        int min = calendar.get(Calendar.MINUTE);
        int sec = showSeconds ? calendar.get(Calendar.SECOND) : 0;
        int textColor = getCurrentTextColor();
        if (hour == lastHour && min == lastMin && (!showSeconds || sec == lastSec)
                && is24 == lastIs24 && textColor == lastTextColor
                && getText() != null && getText().length() > 0) {
            return;
        }
        lastHour = hour;
        lastMin = min;
        lastSec = sec;
        lastIs24 = is24;
        lastTextColor = textColor;

        spanBuilder.clear();
        spanBuilder.clearSpans();

        if (is24 && hour < 10) {
            spanBuilder.append('0');
        }
        if (hour >= 10) {
            spanBuilder.append((char) ('0' + (hour / 10)));
        }
        spanBuilder.append((char) ('0' + (hour % 10)));
        spanBuilder.append(':');
        spanBuilder.append((char) ('0' + (min / 10)));
        spanBuilder.append((char) ('0' + (min % 10)));

        if (showSeconds) {
            int secStart = spanBuilder.length();
            spanBuilder.append(':');
            spanBuilder.append((char) ('0' + (sec / 10)));
            spanBuilder.append((char) ('0' + (sec % 10)));
            int secEnd = spanBuilder.length();

            // 72% opacity matching secondary am/pm styling
            if (colorSpan == null || cachedColor != textColor) {
                cachedColor = textColor;
                int alpha = Color.alpha(textColor);
                int subAlpha = Math.round(alpha * 0.72f);
                int subColor = Color.argb(subAlpha, Color.red(textColor), Color.green(textColor), Color.blue(textColor));
                colorSpan = new ForegroundColorSpan(subColor);
            }

            spanBuilder.setSpan(boldSpan, 0, secStart, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spanBuilder.setSpan(normalSpan, secStart, secEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spanBuilder.setSpan(sizeSpan, secStart, secEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spanBuilder.setSpan(colorSpan, secStart, secEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // Lock exact tabular width when digit count changes so AOSP TextView.checkForRelayout()
        // takes the zero-relayout invalidate() fast path on every tick.
        int bucket = (is24 || hour >= 10) ? 2 : 1;
        float textSize = getTextSize();
        android.view.ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null && (bucket != lockedDigitBucket || Math.abs(textSize - lockedTextSize) > 0.5f)) {
            lockedDigitBucket = bucket;
            lockedTextSize = textSize;
            String probeStr = showSeconds
                    ? (bucket == 2 ? "88:88:88" : "8:88:88")
                    : (bucket == 2 ? "88:88" : "8:88");
            SpannableStringBuilder probe = new SpannableStringBuilder(probeStr);
            if (showSeconds) {
                int probeSecStart = bucket == 2 ? 5 : 4;
                probe.setSpan(boldSpan, 0, probeSecStart, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                probe.setSpan(normalSpan, probeSecStart, probe.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                probe.setSpan(sizeSpan, probeSecStart, probe.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            float desired = android.text.Layout.getDesiredWidth(probe, getPaint());
            int exactW = (int) Math.ceil(desired) + getCompoundPaddingLeft() + getCompoundPaddingRight() + 4;
            if (exactW > 0 && lp.width != exactW) {
                lp.width = exactW;
                setLayoutParams(lp);
            }
        }

        setText(spanBuilder, BufferType.SPANNABLE);
    }
}
