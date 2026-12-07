package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Haier Display-inspired Native Blue slider card:
 * Line 1: outline icon + setting title on the left, live numeric readout on the right.
 * Line 2: full-width rounded dark-blue track with pale cyan fill and minimal end cap.
 * Supports D-pad Left/Right controlled key repeat and OK step-through with zero per-frame allocations.
 */
final class NativeBlueSliderView extends LinearLayout {

    interface OnValueChangedListener {
        void onValueChanged(int value);
    }

    private final ImageView iconView;
    private final TextView titleView;
    private final TextView valueView;
    private final SliderBarView barView;
    private final int minVal;
    private final int maxVal;
    private final int stepVal;
    private final String suffix;
    private final boolean animateChanges;
    private final OnValueChangedListener listener;
    private int currentValue;
    private TvOsTheme.Palette palette;
    private boolean okPressed;

    NativeBlueSliderView(Context ctx, String key, int iconRes, String title,
                         int initialValue, int min, int max, int step, String unitSuffix,
                         TvOsTheme.Palette palette, boolean animations, boolean reducedMotion,
                         String desc, View.OnFocusChangeListener extraFocus,
                         OnValueChangedListener listener) {
        super(ctx);
        this.minVal = min;
        this.maxVal = Math.max(min, max);
        this.stepVal = Math.max(1, step);
        this.suffix = unitSuffix != null ? unitSuffix : "";
        this.animateChanges = animations && !reducedMotion;
        this.palette = palette != null ? palette : TvOsTheme.DARK_GLASS;
        this.listener = listener;
        this.currentValue = clamp(initialValue);

        setId(View.generateViewId());
        setTag(key);
        setOrientation(VERTICAL);
        setMinimumHeight(AppleTvUi.dp(ctx, 72));
        setPaddingRelative(AppleTvUi.dp(ctx, 16), AppleTvUi.dp(ctx, 12),
                AppleTvUi.dp(ctx, 16), AppleTvUi.dp(ctx, 12));
        setFocusable(true);
        setClickable(true);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setOnClickListener(v -> {
            int next = currentValue + stepVal;
            if (next > maxVal) next = minVal;
            applyStep(next);
        });

        LayoutParams rootLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rootLp.bottomMargin = AppleTvUi.dp(ctx, 6);
        setLayoutParams(rootLp);

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setDuplicateParentStateEnabled(true);

        iconView = new ImageView(ctx);
        if (iconRes != 0) {
            iconView.setImageResource(iconRes);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setDuplicateParentStateEnabled(true);
            int iconSz = AppleTvUi.dp(ctx, 22);
            LayoutParams iLp = new LayoutParams(iconSz, iconSz);
            iLp.setMarginEnd(AppleTvUi.dp(ctx, 12));
            headerRow.addView(iconView, iLp);
        } else {
            iconView.setVisibility(GONE);
        }

        titleView = new TextView(ctx);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        titleView.setTypeface(AppleTvUi.sansMedium());
        titleView.setSingleLine(true);
        titleView.setDuplicateParentStateEnabled(true);
        headerRow.addView(titleView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        valueView = new TextView(ctx);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        valueView.setTypeface(AppleTvUi.sansMedium());
        valueView.setSingleLine(true);
        valueView.setDuplicateParentStateEnabled(true);
        LayoutParams vLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.setMarginStart(AppleTvUi.dp(ctx, 12));
        headerRow.addView(valueView, vLp);

        addView(headerRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        barView = new SliderBarView(ctx, minVal, maxVal, currentValue, this.palette);
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AppleTvUi.dp(ctx, 14));
        bLp.topMargin = AppleTvUi.dp(ctx, 10);
        addView(barView, bLp);

        updateValueLabel();
        setPalette(this.palette);

        setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.SeekBar");
                info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                        AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, minVal, maxVal, currentValue));
            }
        });

        AppleTvUi.attachRowFocus(this, animations, reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, (v, hasFocus) -> {
                    barView.setParentFocused(hasFocus);
                    if (extraFocus != null) extraFocus.onFocusChange(v, hasFocus);
                });
    }

    int getValue() {
        return currentValue;
    }

    void setPalette(TvOsTheme.Palette p) {
        if (p == null) return;
        this.palette = p;
        setBackground(AppleTvUi.rowDrawable(getContext(), p));
        titleView.setTextColor(AppleTvUi.rowTitleColors(p));
        valueView.setTextColor(AppleTvUi.rowTitleColors(p));
        if (iconView.getVisibility() == VISIBLE) {
            iconView.setImageTintList(AppleTvUi.tileIconColors(p));
            iconView.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
        barView.setPalette(p);
    }

    private int clamp(int v) {
        return Math.max(minVal, Math.min(maxVal, v));
    }

    private void updateValueLabel() {
        String text = currentValue + suffix;
        valueView.setText(text);
        setContentDescription(titleView.getText() + ", " + text);
    }

    private void applyStep(int next) {
        int clamped = clamp(next);
        if (clamped == currentValue) return;
        currentValue = clamped;
        updateValueLabel();
        barView.setProgressValue(currentValue, animateChanges);
        UiFeedback.playFocus(getContext());
        if (listener != null) listener.onValueChanged(currentValue);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int decKey = rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        int incKey = rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        if (keyCode == decKey) {
            applyStep(currentValue - stepVal);
            return true;
        }
        if (keyCode == incKey) {
            applyStep(currentValue + stepVal);
            return true;
        }
        if (isOkKey(keyCode)) {
            if (event.getRepeatCount() == 0) {
                okPressed = true;
                event.startTracking();
                Motion.animateButtonPressDown(this, animateChanges);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isOkKey(keyCode)) {
            boolean valid = okPressed && event.isTracking() && !event.isCanceled();
            okPressed = false;
            Motion.animateButtonPressUp(this, animateChanges, Motion.ROW_FOCUS_SCALE);
            if (valid) {
                performClick();
            }
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private static boolean isOkKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A;
    }

    @Override
    protected void onDetachedFromWindow() {
        barView.cancelAnim();
        super.onDetachedFromWindow();
    }

    private static final class SliderBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final float density;
        private final int min;
        private final int max;
        private float displayValue;
        private TvOsTheme.Palette palette;
        private boolean parentFocused;
        private ValueAnimator animator;

        SliderBarView(Context ctx, int min, int max, int initial, TvOsTheme.Palette palette) {
            super(ctx);
            this.density = ctx.getResources().getDisplayMetrics().density;
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.displayValue = initial;
            this.palette = palette;
            syncPaintColors();
        }

        void setPalette(TvOsTheme.Palette p) {
            this.palette = p;
            syncPaintColors();
            invalidate();
        }

        void setParentFocused(boolean focused) {
            if (this.parentFocused == focused) return;
            this.parentFocused = focused;
            syncPaintColors();
            invalidate();
        }

        private void syncPaintColors() {
            trackPaint.setColor(parentFocused ? palette.sliderFocusedTrack : palette.sliderTrack);
            int fillColor = parentFocused ? palette.sliderFocusedFill : palette.sliderFill;
            fillPaint.setColor(fillColor);
            thumbPaint.setColor(fillColor);
        }

        void setProgressValue(int target, boolean animate) {
            cancelAnim();
            if (!animate || !Motion.animatorsEnabled()) {
                displayValue = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(displayValue, target);
            animator.setDuration(Motion.scaleDuration(Motion.CONTROL_ANIM_MS));
            animator.setInterpolator(Motion.EASE_OUT);
            animator.addUpdateListener(a -> {
                displayValue = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        void cancelAnim() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float trackH = 8f * density;
            float thumbR = 5f * density;
            float cy = h * 0.5f;
            float padX = 1f * density;
            float left = padX;
            float right = w - padX;
            if (right <= left) return;

            float top = cy - trackH * 0.5f;
            float bot = cy + trackH * 0.5f;
            float r = trackH * 0.5f;

            trackRect.set(left, top, right, bot);
            canvas.drawRoundRect(trackRect, r, r, trackPaint);

            float frac = Math.max(0f, Math.min(1f, (displayValue - min) / (float) (max - min)));
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            if (frac > 0.005f) {
                float fillSpan = (right - left) * frac;
                if (rtl) {
                    float fillStart = right - fillSpan;
                    fillRect.set(Math.min(right - trackH, fillStart), top, right, bot);
                    canvas.drawRoundRect(fillRect, r, r, fillPaint);
                    float thumbCx = Math.max(left + thumbR, Math.min(right - thumbR, fillStart));
                    canvas.drawCircle(thumbCx, cy, thumbR, thumbPaint);
                } else {
                    float fillEnd = left + fillSpan;
                    fillRect.set(left, top, Math.max(left + trackH, fillEnd), bot);
                    canvas.drawRoundRect(fillRect, r, r, fillPaint);
                    float thumbCx = Math.max(left + thumbR, Math.min(right - thumbR, fillEnd));
                    canvas.drawCircle(thumbCx, cy, thumbR, thumbPaint);
                }
            }
        }
    }
}
