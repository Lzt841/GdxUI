package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiPanVelocityTest {
    @Test void equalSpeedProducesEqualReleaseVelocityAtDifferentSampleRates() {
        for (int interval : new int[]{5, 10, 20, 40}) {
            UiPanVelocity tracker = new UiPanVelocity(); tracker.reset(1_000_000_000L);
            for (int ms = interval; ms <= 200; ms += interval) tracker.add(-interval * .8f, interval * .5f, 1_000_000_000L + ms * 1_000_000L);
            assertEquals(-800, tracker.velocity(true, 1_200_000_000L), .01f);
            assertEquals(500, tracker.velocity(false, 1_200_000_000L), .01f);
        }
    }

    @Test void holdingBeforeReleaseCannotReplayAnOldFling() {
        UiPanVelocity tracker = new UiPanVelocity(); tracker.reset(1_000_000_000L);
        tracker.add(60, 80, 1_040_000_000L);
        tracker.add(0, 0, 1_150_000_000L);
        assertEquals(0, tracker.velocity(true, 1_150_000_000L));
        assertEquals(0, tracker.velocity(false, 1_150_000_000L));
    }

    @Test void lastSampleJitterCannotDetermineTheEntireFlingSpeed() {
        UiPanVelocity tracker = new UiPanVelocity(); tracker.reset(1_000_000_000L);
        for (int i = 1; i <= 10; i++) tracker.add(0, 10, 1_000_000_000L + i * 10_000_000L);
        tracker.add(0, -1, 1_110_000_000L);
        assertTrue(tracker.velocity(false, 1_110_000_000L) > 900);
    }

    @Test void insufficientAndOutOfOrderTimestampsAreFiniteAndBounded() {
        UiPanVelocity tracker = new UiPanVelocity(); tracker.reset(1_000_000_000L);
        tracker.add(20, 30, 1_000_000_000L);
        assertEquals(0, tracker.velocity(false, 1_000_000_000L));
        tracker.add(10000, 10000, 1_010_000_000L);
        assertEquals(6000, tracker.velocity(false, 1_010_000_000L));
        tracker.add(0, 10, 1_005_000_000L);
        assertTrue(Float.isFinite(tracker.velocity(false, 1_010_000_000L)));
    }
}
