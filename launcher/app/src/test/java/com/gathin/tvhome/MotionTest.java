package com.gathin.tvhome;

import androidx.dynamicanimation.animation.SpringForce;
import androidx.dynamicanimation.animation.SpringFrames;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

/** Reduced motion's spring: no bounce, and settled within 5 frames at 60 Hz for any move on a 1080p screen. */
public class MotionTest {

    @Test
    public void reducedSpringSettlesWithinFiveFrames() {
        for (float px : new float[]{50, 150, 300, 600, 1000, 1920}) {
            int frames = SpringFrames.toSettle(Motion.REDUCED_STIFFNESS, SpringForce.DAMPING_RATIO_NO_BOUNCY,
                    Motion.REDUCED_MIN_CHANGE, px);
            assertTrue(px + " px took " + frames + " frames", frames <= 5);
        }
    }

    @Test
    public void reducedAnimationsLastAtMost100ms() {
        assertTrue(Motion.REDUCED_MS <= 100);
    }

    @Test
    public void clampAnimationScaleBoundsAndHandlesNonFinite() {
        org.junit.Assert.assertEquals(1.0f, Config.clampAnimationScale(Float.NaN, 1.0f), 0f);
        org.junit.Assert.assertEquals(1.0f, Config.clampAnimationScale(Float.POSITIVE_INFINITY, 1.0f), 0f);
        org.junit.Assert.assertEquals(0.5f, Config.clampAnimationScale(Float.NEGATIVE_INFINITY, 0.5f), 0f);
        org.junit.Assert.assertEquals(0.0f, Config.clampAnimationScale(-1.5f, 1.0f), 0f);
        org.junit.Assert.assertEquals(0.5f, Config.clampAnimationScale(0.5f, 1.0f), 0f);
        org.junit.Assert.assertEquals(5.0f, Config.clampAnimationScale(9.0f, 1.0f), 0f);
    }

    @Test
    public void drawerAndModalTimingsStayInRestrainedTvOsBudgets() {
        assertTrue(Motion.DRAWER_OPEN_MS >= 180 && Motion.DRAWER_OPEN_MS <= 230);
        assertTrue(Motion.DRAWER_CLOSE_MS >= 130 && Motion.DRAWER_CLOSE_MS <= 180);
        assertTrue(Motion.MODAL_OPEN_MS >= 120 && Motion.MODAL_OPEN_MS <= 160);
        assertTrue(Motion.MODAL_CLOSE_MS >= 80 && Motion.MODAL_CLOSE_MS <= 130);
        org.junit.Assert.assertEquals(0.98f, Motion.MODAL_OPEN_START_SCALE, 0.005f);
        assertTrue(Motion.MODAL_CLOSE_END_SCALE >= 0.97f && Motion.MODAL_CLOSE_END_SCALE < 1.0f);
    }

    @Test
    public void skippedDrawerAndModalClosuresRunCompletionExactlyOnce() {
        int[] drawerToken = {0};
        int[] drawerDone = {0};
        Motion.animateDrawerClose(null, null, false, false, 2f, drawerToken, () -> drawerDone[0]++);
        org.junit.Assert.assertEquals(1, drawerDone[0]);
        org.junit.Assert.assertEquals(1, drawerToken[0]);

        Motion.cancelDrawer(null, null, drawerToken);
        org.junit.Assert.assertEquals(2, drawerToken[0]);

        int[] modalToken = {0};
        int[] modalDone = {0};
        Motion.animateModalClose(null, null, false, false, modalToken, () -> modalDone[0]++);
        org.junit.Assert.assertEquals(1, modalDone[0]);
        org.junit.Assert.assertEquals(1, modalToken[0]);
    }
}
