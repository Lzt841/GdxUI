package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiMotionTest {
    @Test void easingIsMonotonicAndFrameRateIndependent() {
        float oneFrame = UiMotion.approach(0, 1, 1f / 30f, UiMotion.STANDARD, false);
        float twoFrames = UiMotion.approach(
            UiMotion.approach(0, 1, 1f / 60f, UiMotion.STANDARD, false),
            1, 1f / 60f, UiMotion.STANDARD, false);
        assertTrue(oneFrame > 0 && oneFrame < 1);
        assertEquals(oneFrame, twoFrames, .0001f);
        assertTrue(UiMotion.approach(oneFrame, 1, 1f / 60f, UiMotion.STANDARD, false) > oneFrame);
    }

    @Test void reducedMotionAndInvalidDurationResolveImmediately() {
        assertEquals(1, UiMotion.approach(.2f, 1, .016f, UiMotion.STANDARD, true));
        assertEquals(1, UiMotion.approach(.2f, 1, .016f, 0, false));
        assertEquals(.2f, UiMotion.approach(.2f, 1, 0, UiMotion.STANDARD, false));
    }
}
