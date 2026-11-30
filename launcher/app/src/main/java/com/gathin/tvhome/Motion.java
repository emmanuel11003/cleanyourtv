package com.gathin.tvhome;

import android.app.Activity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Shared 60 fps GPU-compositor transitions across CleanYourTV v8.1:
 * pure alpha/scale/translation curves with zero bitmap allocation or FBO layer churn,
 * respecting both {@code animations} and {@code reduced_motion}.
 */
final class Motion {

    /** The longest any reduced-motion animation runs, in milliseconds. */
    static final int REDUCED_MS = 90;
    /** Critically damped (no bounce) and stiff enough that any move, even across the screen, settles in 5 frames. */
    static final float REDUCED_STIFFNESS = 15000f;
    /** The spring stops once it is within this many pixels of its target. */
    static final float REDUCED_MIN_CHANGE = 2f;
    static final DecelerateInterpolator EASE_OUT = new DecelerateInterpolator(2.0f);
    private static final DecelerateInterpolator SMOOTH_DECEL = new DecelerateInterpolator(1.6f);

    private Motion() {
    }

    static void reduce(SpringAnimation spring) {
        spring.setSpring(new SpringForce().setStiffness(REDUCED_STIFFNESS).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
        spring.setMinimumVisibleChange(REDUCED_MIN_CHANGE);
    }

    /** Smooth hardware-accelerated focus scale transition that preserves any existing focus listener. */
    static void attachSmoothFocus(View view, boolean animate, float focusedScale) {
        if (view == null) return;
        final View.OnFocusChangeListener prev = view.getOnFocusChangeListener();
        final float targetScale = (animate && focusedScale > 0f && focusedScale != 1f) ? focusedScale : 1f;
        view.setOnFocusChangeListener((v, hasFocus) -> {
            if (prev != null) prev.onFocusChange(v, hasFocus);
            v.animate().cancel();
            if (animate && targetScale != 1f) {
                v.animate()
                        .scaleX(hasFocus ? targetScale : 1f)
                        .scaleY(hasFocus ? targetScale : 1f)
                        .setDuration(130)
                        .setInterpolator(EASE_OUT)
                        .start();
            } else {
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        });
    }

    /** Seamless zoom-fade entry transition for full-screen launcher activities. */
    @SuppressWarnings("deprecation")
    static void applyEnterTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate) {
            activity.overridePendingTransition(R.anim.screen_enter, R.anim.screen_exit);
        } else {
            activity.overridePendingTransition(0, 0);
        }
    }

    /** Seamless zoom-fade return transition when closing a full-screen launcher activity. */
    @SuppressWarnings("deprecation")
    static void applyExitTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate) {
            activity.overridePendingTransition(R.anim.screen_close_enter, R.anim.screen_close_exit);
        } else {
            activity.overridePendingTransition(0, 0);
        }
    }

    /** Disables window-level transition so translucent overlays animate their own panel & scrim cleanly. */
    @SuppressWarnings("deprecation")
    static void applyNoneTransition(Activity activity) {
        if (activity == null) return;
        activity.overridePendingTransition(0, 0);
    }

    /** Standard system fade transition between launcher screens and overlays. */
    @SuppressWarnings("deprecation")
    static void applyFadeTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate) {
            activity.overridePendingTransition(R.anim.screen_enter, R.anim.screen_exit);
        } else {
            activity.overridePendingTransition(0, 0);
        }
    }

    /**
     * Smooth Apple TV side-drawer entrance: leaf scrim fades in while the panel glides purely via
     * translationX from off-edge (no ViewGroup alpha -> zero saveLayerAlpha offscreen FBO on Mali).
     */
    static void animateDrawerOpen(View scrim, View panel, boolean animations, boolean reducedMotion, float density) {
        if (!animations) return;
        boolean rtl = panel != null && panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        long dur = reducedMotion ? REDUCED_MS : 210L;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        if (panel != null) {
            panel.animate().cancel();
            panel.setAlpha(1f);
            float startX = reducedMotion ? 0f : (rtl ? -340f : 340f) * density;
            panel.setTranslationX(startX);
            if (!reducedMotion) {
                panel.animate()
                        .translationX(0f)
                        .setDuration(dur)
                        .setInterpolator(EASE_OUT)
                        .start();
            }
        }
    }

    /** Smooth Apple TV side-drawer exit: pure translationX off-edge + leaf scrim fade (zero saveLayerAlpha). */
    static void animateDrawerClose(View scrim, View panel, boolean animations, boolean reducedMotion,
                                   float density, Runnable onDone) {
        if (!animations || panel == null) {
            if (onDone != null) onDone.run();
            return;
        }
        boolean rtl = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        long dur = reducedMotion ? 70L : 155L;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.animate().alpha(0f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        panel.animate().cancel();
        if (reducedMotion) {
            if (scrim != null) {
                scrim.animate().withEndAction(() -> {
                    if (onDone != null) onDone.run();
                }).start();
            } else if (onDone != null) {
                onDone.run();
            }
            return;
        }
        panel.animate()
                .translationX((rtl ? -340f : 340f) * density)
                .setDuration(dur)
                .setInterpolator(SMOOTH_DECEL)
                .withEndAction(() -> {
                    if (onDone != null) onDone.run();
                })
                .start();
    }

    /** Smooth modal dialog entrance: leaf scrim fade + non-overlapping card 0.94 -> 1.0 settle (zero FBO). */
    static void animateModalOpen(View scrim, View card, boolean animations, boolean reducedMotion) {
        if (!animations) return;
        long dur = reducedMotion ? REDUCED_MS : 195L;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        if (card != null) {
            card.forceHasOverlappingRendering(false);
            card.animate().cancel();
            card.setAlpha(0f);
            float startScale = reducedMotion ? 1f : 0.94f;
            card.setScaleX(startScale);
            card.setScaleY(startScale);
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(dur)
                    .setInterpolator(EASE_OUT)
                    .start();
        }
    }

    /** Smooth modal dialog exit: non-overlapping card 1.0 -> 0.96 settle + leaf scrim fade (zero FBO). */
    static void animateModalClose(View scrim, View card, boolean animations, boolean reducedMotion, Runnable onDone) {
        if (!animations || card == null) {
            if (onDone != null) onDone.run();
            return;
        }
        long dur = reducedMotion ? 70L : 130L;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.animate().alpha(0f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        card.forceHasOverlappingRendering(false);
        card.animate().cancel();
        float endScale = reducedMotion ? 1f : 0.96f;
        card.animate()
                .alpha(0f)
                .scaleX(endScale)
                .scaleY(endScale)
                .setDuration(dur)
                .setInterpolator(SMOOTH_DECEL)
                .withEndAction(() -> {
                    if (onDone != null) onDone.run();
                })
                .start();
    }
}
