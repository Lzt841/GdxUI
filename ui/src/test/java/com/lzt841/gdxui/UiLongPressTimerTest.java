package com.lzt841.gdxui;

import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiLongPressTimerTest {
    @Test void realTimeWinsWhenAnimationDeltaIsClampedAtLowFrameRates() {
        Clock clock = new Clock(); UiLongPressTimer timer = new UiLongPressTimer(clock);
        timer.start(); clock.now = 600_000_000L;
        assertTrue(timer.hasElapsed(1f / 15, .5f), "One low-FPS frame still observes the full real hold");
    }

    @Test void fixedClockStillAllowsDeterministicStageDeltaAndDoesNotDoubleCountTime() {
        Clock clock = new Clock(); UiLongPressTimer timer = new UiLongPressTimer(clock);
        timer.start(); clock.now = 250_000_000L;
        assertFalse(timer.hasElapsed(.25f, .5f), "Clock and Stage time use max, not a sum");
        assertTrue(timer.hasElapsed(.25f, .5f), "Fixture Stage.act can advance time without sleeping");
    }

    @Test void resettingAnElapsedOrPendingHoldRequiresANewStart() {
        Clock clock = new Clock(); UiLongPressTimer timer = new UiLongPressTimer(clock);
        assertFalse(timer.hasElapsed(1, .5f));
        timer.start(); assertFalse(timer.hasElapsed(.4f, .5f)); timer.reset();
        clock.now = 2_000_000_000L; assertFalse(timer.hasElapsed(1, .5f));
        timer.start(); assertFalse(timer.hasElapsed(.1f, .5f));
        clock.now += 600_000_000L; assertTrue(timer.hasElapsed(0, .5f));
        timer.reset(); assertFalse(timer.hasElapsed(1, .5f));
    }

    @Test void invalidDeltasAndBackwardClockSamplesCannotSynthesizeAHold() {
        Clock clock = new Clock(); clock.now = 1_000_000_000L;
        UiLongPressTimer timer = new UiLongPressTimer(clock); timer.start();
        assertFalse(timer.hasElapsed(Float.NaN, .5f));
        assertFalse(timer.hasElapsed(Float.POSITIVE_INFINITY, .5f));
        assertFalse(timer.hasElapsed(Float.NEGATIVE_INFINITY, .5f));
        assertFalse(timer.hasElapsed(-1, .5f));
        clock.now += 200_000_000L; assertFalse(timer.hasElapsed(0, .5f));
        clock.now = 100_000_000L; assertFalse(timer.hasElapsed(0, .5f));
        clock.now = 1_300_000_000L;
        assertFalse(timer.hasElapsed(0, .5f), "Recovering from a clock rollback must not count its recovery as elapsed time");
        clock.now = 1_600_000_000L; assertTrue(timer.hasElapsed(0, .5f));
    }

    @Test void nanoTimeWrapKeepsShortElapsedIntervalsValid() {
        Clock clock = new Clock(); clock.now = Long.MAX_VALUE - 200_000_000L;
        UiLongPressTimer timer = new UiLongPressTimer(clock); timer.start();
        clock.now += 600_000_000L;
        assertTrue(timer.hasElapsed(0, .5f));
        assertThrows(IllegalArgumentException.class, () -> new UiLongPressTimer(null));
    }

    private static final class Clock implements LongSupplier {
        long now;
        @Override public long getAsLong() { return now; }
    }
}
