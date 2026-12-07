package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Shared 60 fps GPU-compositor transitions across CleanYourTV v8.3 Native Blue:
 * pure alpha/scale/translation curves with zero bitmap allocation or FBO layer churn,
 * respecting {@code animations}, {@code reduced_motion}, and system animator scale.
 */
final class Motion {

    /** The longest any reduced-motion animation runs, in milliseconds. */
    static final int REDUCED_MS = 90;
    /** Critically damped (no bounce) and stiff enough that any move, even across the screen, settles in 5 frames. */
    static final float REDUCED_STIFFNESS = 15000f;
    /** The spring stops once it is within this many pixels of its target. */
    static final float REDUCED_MIN_CHANGE = 2f;

    // Centralized Native Blue motion timings
    static final float APP_FOCUS_SCALE = 1.055f;
    static final long APP_FOCUS_IN_MS = 165L;
    static final long APP_FOCUS_OUT_MS = 140L;
    static final float ROW_FOCUS_SCALE = 1.02f;
    static final long ROW_FOCUS_MS = 120L;
    static final float QS_ROW_FOCUS_SCALE = 1.025f;
    static final long QS_ROW_FOCUS_MS = 135L;
    static final float POPUP_ROW_FOCUS_SCALE = 1.02f;
    static final long POPUP_ROW_FOCUS_MS = 120L;
    static final float PRESS_SCALE = 0.97f;
    static final long PRESS_MS = 70L;

    static final long DRAWER_OPEN_MS = 230L;
    static final long DRAWER_CLOSE_MS = 170L;
    static final long SETTINGS_NAV_FWD_MS = 200L;
    static final long SETTINGS_NAV_BACK_MS = 180L;
    static final int SETTINGS_NAV_TRAVEL_DP = 32;

    static final long POPUP_OPEN_MS = 175L;
    static final long POPUP_CLOSE_MS = 135L;
    static final float POPUP_OPEN_START_SCALE = 0.94f;
    static final float POPUP_CLOSE_END_SCALE = 0.96f;

    static final long MODAL_OPEN_MS = 155L;
    static final long MODAL_CLOSE_MS = 125L;
    static final float MODAL_OPEN_START_SCALE = 0.98f;
    static final float MODAL_CLOSE_END_SCALE = 0.985f;
    static final long CONTROL_ANIM_MS = 120L;

    static final DecelerateInterpolator EASE_OUT = new DecelerateInterpolator(2.0f);
    private static final DecelerateInterpolator SMOOTH_DECEL = new DecelerateInterpolator(1.6f);
    private static volatile float animationScale = 1f;

    private Motion() {
    }

    static void setAnimationScale(float scale) {
        animationScale = Config.clampAnimationScale(scale, 1f);
    }

    static float getAnimationScale() {
        return animationScale;
    }

    static long scaleDuration(long baseMs) {
        if (baseMs <= 0L) return 0L;
        return Math.max(0L, Math.round(baseMs * animationScale));
    }

    /** True when system animator duration scale and launcher animation_scale are non-zero. */
    static boolean animatorsEnabled() {
        if (animationScale <= 0f) return false;
        try {
            return ValueAnimator.areAnimatorsEnabled();
        } catch (Throwable ignored) {
            return true;
        }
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
            boolean canAnimate = animate && animatorsEnabled() && targetScale != 1f;
            if (canAnimate) {
                v.animate()
                        .scaleX(hasFocus ? targetScale : 1f)
                        .scaleY(hasFocus ? targetScale : 1f)
                        .setDuration(scaleDuration(120))
                        .setInterpolator(EASE_OUT)
                        .start();
            } else {
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        });
    }

    /** Seamless depth entry transition for full-screen launcher activities. */
    @SuppressWarnings("deprecation")
    static void applyEnterTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate && animatorsEnabled()) {
            activity.overridePendingTransition(R.anim.screen_enter, R.anim.screen_exit);
        } else {
            activity.overridePendingTransition(0, 0);
        }
    }

    /** Seamless depth return transition when closing a full-screen launcher activity. */
    @SuppressWarnings("deprecation")
    static void applyExitTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate && animatorsEnabled()) {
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

    /** Quiet fade transition (zero zoom) for screensaver and reduced-motion handoffs. */
    @SuppressWarnings("deprecation")
    static void applyFadeTransition(Activity activity, boolean animate) {
        if (activity == null) return;
        if (animate && animatorsEnabled()) {
            activity.overridePendingTransition(R.anim.screen_fade_in, R.anim.screen_fade_out);
        } else {
            activity.overridePendingTransition(0, 0);
        }
    }

    /**
     * Exact off-edge horizontal travel for a trailing-edge drawer using its measured width
     * and actual end margin, mirrored in RTL.
     */
    static float drawerOffEdgeX(View panel, float density) {
        if (panel == null) return 340f * density;
        boolean rtl = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int w = panel.getWidth();
        if (w <= 0) w = panel.getMeasuredWidth();
        int marginEnd = 0;
        ViewGroup.LayoutParams lp = panel.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            marginEnd = mlp.getMarginEnd();
            if (w <= 0 && mlp.width > 0) w = mlp.width;
        }
        float travel = w > 0 ? (w + marginEnd + Math.round(8f * density)) : 340f * density;
        return rtl ? -travel : travel;
    }

    /** Invalidates any in-flight drawer animation token and cancels running animators. */
    static void cancelDrawer(View scrim, View panel, int[] token) {
        if (token != null && token.length > 0) token[0]++;
        if (scrim != null) scrim.animate().cancel();
        if (panel != null) panel.animate().cancel();
    }

    /**
     * Smooth Apple TV side-drawer entrance: leaf scrim fades in while the panel glides purely via
     * translationX from its measured trailing edge (no ViewGroup alpha -> zero saveLayerAlpha FBO on Mali).
     */
    static void animateDrawerOpen(View scrim, View panel, boolean animations, boolean reducedMotion, float density) {
        animateDrawerOpen(scrim, panel, animations, reducedMotion, density, null, false);
    }

    static void animateDrawerOpen(View scrim, View panel, boolean animations, boolean reducedMotion,
                                  float density, int[] token, boolean fromMidFlight) {
        final int myToken = (token != null && token.length > 0) ? ++token[0] : 0;
        if (!animations || !animatorsEnabled()) {
            if (scrim != null) {
                scrim.animate().cancel();
                scrim.setAlpha(1f);
            }
            if (panel != null) {
                panel.animate().cancel();
                panel.setAlpha(1f);
                panel.setTranslationX(0f);
            }
            return;
        }
        final long fullDur = scaleDuration(reducedMotion ? REDUCED_MS : DRAWER_OPEN_MS);
        if (panel == null) {
            if (scrim != null) {
                scrim.animate().cancel();
                if (!fromMidFlight) scrim.setAlpha(0f);
                scrim.animate().alpha(1f).setDuration(fullDur).setInterpolator(SMOOTH_DECEL).start();
            }
            return;
        }

        Runnable startAnim = () -> {
            if (token != null && token.length > 0 && token[0] != myToken) return;
            float offEdgeX = drawerOffEdgeX(panel, density);
            long dur = fullDur;
            if (!reducedMotion && fromMidFlight) {
                float curX = panel.getTranslationX();
                float frac = Math.min(1f, Math.abs(curX) / Math.max(1f, Math.abs(offEdgeX)));
                dur = Math.max(75L, Math.round(fullDur * frac));
            }
            if (scrim != null) {
                scrim.animate().cancel();
                if (!fromMidFlight) scrim.setAlpha(0f);
                scrim.animate().alpha(1f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
            }
            panel.animate().cancel();
            panel.setAlpha(1f);
            if (reducedMotion) {
                panel.setTranslationX(0f);
            } else {
                if (!fromMidFlight) panel.setTranslationX(offEdgeX);
                panel.animate()
                        .translationX(0f)
                        .setDuration(dur)
                        .setInterpolator(EASE_OUT)
                        .start();
            }
        };

        if (!fromMidFlight && !reducedMotion && panel.getWidth() <= 0) {
            // Wait for the first layout pass before Frame 1 draws so off-edge travel matches actual width + margins.
            panel.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (panel.getViewTreeObserver().isAlive()) {
                        panel.getViewTreeObserver().removeOnPreDrawListener(this);
                    }
                    startAnim.run();
                    return true;
                }
            });
        } else {
            startAnim.run();
        }
    }

    /**
     * Coordinated drawer handoff (e.g. Quick Settings -> Notifications): keeps the shared scrim steady
     * at full opacity (zero double-scrim flash) and glides only the new panel cleanly into place.
     */
    static void animateDrawerSwapIn(View scrim, View panel, boolean animations, boolean reducedMotion,
                                    float density, int[] token) {
        if (token != null && token.length > 0) token[0]++;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.setAlpha(1f);
        }
        if (panel == null) return;
        panel.animate().cancel();
        panel.setAlpha(1f);
        if (!animations || !animatorsEnabled() || reducedMotion) {
            panel.setTranslationX(0f);
            return;
        }
        boolean rtl = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        panel.setTranslationX((rtl ? -28f : 28f) * density);
        panel.animate()
                .translationX(0f)
                .setDuration(scaleDuration(155L))
                .setInterpolator(EASE_OUT)
                .start();
    }

    /** Smooth Apple TV side-drawer exit: pure translationX from current position + leaf scrim fade (zero FBO). */
    static void animateDrawerClose(View scrim, View panel, boolean animations, boolean reducedMotion,
                                   float density, Runnable onDone) {
        animateDrawerClose(scrim, panel, animations, reducedMotion, density, null, onDone);
    }

    static void animateDrawerClose(View scrim, View panel, boolean animations, boolean reducedMotion,
                                   float density, int[] token, Runnable onDone) {
        final int myToken = (token != null && token.length > 0) ? ++token[0] : 0;
        final boolean[] completed = {false};
        Runnable finishOnce = () -> {
            if (completed[0]) return;
            if (token != null && token.length > 0 && token[0] != myToken) return;
            completed[0] = true;
            if (onDone != null) onDone.run();
        };
        if (!animations || !animatorsEnabled() || panel == null) {
            if (scrim != null) scrim.animate().cancel();
            if (panel != null) panel.animate().cancel();
            finishOnce.run();
            return;
        }
        float offEdgeX = drawerOffEdgeX(panel, density);
        long baseDur = scaleDuration(reducedMotion ? 70L : DRAWER_CLOSE_MS);
        long dur = baseDur;
        if (!reducedMotion) {
            float curX = panel.getTranslationX();
            float frac = Math.min(1f, Math.abs(offEdgeX - curX) / Math.max(1f, Math.abs(offEdgeX)));
            dur = Math.max(65L, Math.round(baseDur * frac));
        }
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.animate().alpha(0f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        panel.animate().cancel();
        if (reducedMotion) {
            if (scrim != null) {
                scrim.animate().withEndAction(finishOnce).start();
            } else {
                finishOnce.run();
            }
            return;
        }
        panel.animate()
                .translationX(offEdgeX)
                .setDuration(dur)
                .setInterpolator(SMOOTH_DECEL)
                .withEndAction(finishOnce)
                .start();
    }

    /** Smooth modal dialog entrance: leaf scrim fade + restrained 0.98 -> 1.00 card settle (zero FBO). */
    static void animateModalOpen(View scrim, View card, boolean animations, boolean reducedMotion) {
        animateModalOpen(scrim, card, animations, reducedMotion, null);
    }

    static void animateModalOpen(View scrim, View card, boolean animations, boolean reducedMotion, int[] token) {
        if (token != null && token.length > 0) token[0]++;
        if (!animations || !animatorsEnabled()) {
            if (scrim != null) {
                scrim.animate().cancel();
                scrim.setAlpha(1f);
            }
            if (card != null) {
                card.animate().cancel();
                card.setAlpha(1f);
                card.setScaleX(1f);
                card.setScaleY(1f);
            }
            return;
        }
        long dur = scaleDuration(reducedMotion ? REDUCED_MS : MODAL_OPEN_MS);
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        if (card != null) {
            card.forceHasOverlappingRendering(false);
            card.animate().cancel();
            card.setAlpha(0f);
            float startScale = reducedMotion ? 1f : MODAL_OPEN_START_SCALE;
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

    /** Smooth modal dialog exit: restrained 1.00 -> 0.985 settle + leaf scrim fade (zero FBO). */
    static void animateModalClose(View scrim, View card, boolean animations, boolean reducedMotion, Runnable onDone) {
        animateModalClose(scrim, card, animations, reducedMotion, null, onDone);
    }

    static void animateModalClose(View scrim, View card, boolean animations, boolean reducedMotion,
                                  int[] token, Runnable onDone) {
        final int myToken = (token != null && token.length > 0) ? ++token[0] : 0;
        final boolean[] completed = {false};
        Runnable finishOnce = () -> {
            if (completed[0]) return;
            if (token != null && token.length > 0 && token[0] != myToken) return;
            completed[0] = true;
            if (onDone != null) onDone.run();
        };
        if (!animations || !animatorsEnabled() || card == null) {
            if (scrim != null) scrim.animate().cancel();
            if (card != null) card.animate().cancel();
            finishOnce.run();
            return;
        }
        long dur = scaleDuration(reducedMotion ? 70L : MODAL_CLOSE_MS);
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.animate().alpha(0f).setDuration(dur).setInterpolator(SMOOTH_DECEL).start();
        }
        card.forceHasOverlappingRendering(false);
        card.animate().cancel();
        float endScale = reducedMotion ? 1f : MODAL_CLOSE_END_SCALE;
        card.animate()
                .alpha(0f)
                .scaleX(endScale)
                .scaleY(endScale)
                .setDuration(dur)
                .setInterpolator(SMOOTH_DECEL)
                .withEndAction(finishOnce)
                .start();
    }

    /** Native Blue long-press / context menu open: 0.94 -> 1.00 scale + fade over 175ms. */
    static void animatePopupOpen(View panel, boolean animations, boolean reducedMotion) {
        if (panel == null) return;
        panel.forceHasOverlappingRendering(false);
        panel.animate().cancel();
        if (!animations || !animatorsEnabled()) {
            panel.setAlpha(1f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            return;
        }
        long dur = scaleDuration(reducedMotion ? REDUCED_MS : POPUP_OPEN_MS);
        float startScale = reducedMotion ? 1f : POPUP_OPEN_START_SCALE;
        panel.setAlpha(0f);
        panel.setScaleX(startScale);
        panel.setScaleY(startScale);
        panel.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(dur)
                .setInterpolator(EASE_OUT)
                .start();
    }

    /** Native Blue long-press / context menu close: 1.00 -> 0.96 scale + fade over 135ms. */
    static void animatePopupClose(View panel, boolean animations, boolean reducedMotion, Runnable onDone) {
        if (panel == null || !animations || !animatorsEnabled()) {
            if (panel != null) panel.animate().cancel();
            if (onDone != null) onDone.run();
            return;
        }
        panel.forceHasOverlappingRendering(false);
        panel.animate().cancel();
        long dur = scaleDuration(reducedMotion ? 70L : POPUP_CLOSE_MS);
        float endScale = reducedMotion ? 1f : POPUP_CLOSE_END_SCALE;
        panel.animate()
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

    static void animateButtonPressDown(View v, boolean animate) {
        if (v == null || !animate || !animatorsEnabled()) return;
        v.animate().cancel();
        v.animate().scaleX(PRESS_SCALE).scaleY(PRESS_SCALE)
                .setDuration(scaleDuration(PRESS_MS)).setInterpolator(SMOOTH_DECEL).start();
    }

    static void animateButtonPressUp(View v, boolean animate, float focusedScale) {
        if (v == null) return;
        float target = v.hasFocus() ? focusedScale : 1f;
        if (!animate || !animatorsEnabled()) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.animate().cancel();
        v.animate().scaleX(target).scaleY(target)
                .setDuration(scaleDuration(PRESS_MS)).setInterpolator(EASE_OUT).start();
    }
}
