package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import com.lzt841.gdxui.UiGestureTarget;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiScrollPaneChainTest {
    @Test void childConsumesMovementUntilItsBoundaryThenReturnsOnlyTheRemainder() {
        assertEquals(0, UiScrollPane.deltaRemainder(40, 100, 30), .001f);
        assertEquals(15, UiScrollPane.deltaRemainder(95, 100, 20), .001f);
        assertEquals(-15, UiScrollPane.deltaRemainder(5, 100, -20), .001f);
    }

    @Test void movementAtAnEdgeFlowsToTheParentWithoutReversingDirection() {
        float childAtBottom = 100;
        float parent = 30;
        float remainder = UiScrollPane.deltaRemainder(childAtBottom, 100, 18);
        float parentRemainder = UiScrollPane.deltaRemainder(parent, 80, remainder);
        parent += remainder - parentRemainder;
        assertEquals(18, remainder, .001f);
        assertEquals(48, parent, .001f);
    }

    @Test void diagonalTouchLocksToItsDominantScrollableAxis() {
        assertEquals(1, UiScrollPane.resolveGestureAxis(true, true, 12, 5));
        assertEquals(2, UiScrollPane.resolveGestureAxis(true, true, 5, -12));
        assertEquals(2, UiScrollPane.resolveGestureAxis(false, true, 30, 2));
        assertEquals(1, UiScrollPane.resolveGestureAxis(true, false, 2, 30));
        assertEquals(0, UiScrollPane.resolveGestureAxis(false, false, 30, 30));
    }

    @Test void childHandoffRequiresAnAncestorThatCanConsumeTheRemainingAxis() {
        assertFalse(UiScrollPane.canRouteGestureRemainder(12, 0, false, true));
        assertTrue(UiScrollPane.canRouteGestureRemainder(0, 12, false, true));
        assertTrue(UiScrollPane.canRouteGestureRemainder(12, 0, true, false));
    }

    @Test void aSecondPointerCannotReplaceTheActiveScrollGesture() {
        assertTrue(UiScrollPane.canAcceptPointerDown(-1, 0));
        assertTrue(UiScrollPane.canAcceptPointerDown(0, 0));
        assertFalse(UiScrollPane.canAcceptPointerDown(0, 1));
    }

    @Test void childGestureArbitrationForwardsTheOriginalPointerIntent() {
        final float[] received = new float[5];
        UiGestureTarget child = (x, y, button, dx, dy) -> {
            received[0] = x; received[1] = y; received[2] = button;
            received[3] = dx; received[4] = dy;
            return true;
        };

        assertTrue(UiScrollPane.shouldYieldGestureToChild(child, 14, 26, 0, -9, 3));
        assertEquals(14, received[0], .001f);
        assertEquals(26, received[1], .001f);
        assertEquals(0, received[2], .001f);
        assertEquals(-9, received[3], .001f);
        assertEquals(3, received[4], .001f);
        assertFalse(UiScrollPane.shouldYieldGestureToChild(null, 0, 0, 0, 1, 0));
    }

    @Test void scrollbarPointerDirectionMatchesScene2dCoordinates() {
        // A vertical knob moves down when the content moves toward its top;
        // dragging it upward therefore increases the normalized scroll value.
        assertEquals(.25f, UiScrollPane.scrollbarPercentDelta(-10, 40, true), .001f);
        assertEquals(-.25f, UiScrollPane.scrollbarPercentDelta(10, 40, true), .001f);
        assertEquals(.25f, UiScrollPane.scrollbarPercentDelta(10, 40, false), .001f);
    }

    @Test void zeroScrollbarTravelCannotProduceAnInvalidDelta() {
        assertEquals(0, UiScrollPane.scrollbarPercentDelta(10, 0, true), .001f);
    }

    @Test void nestedPanesPreserveTrackpadMotionForAnAncestorOnTheOtherAxis() {
        float[] wheel = UiScrollPane.routeWheelDeltas(2, -3, false, true, true, false);
        assertEquals(2, wheel[0], .001f);
        assertEquals(-3, wheel[1], .001f);
    }

    @Test void isolatedSingleAxisPaneMapsWheelInputToItsOnlyScrollableAxis() {
        float[] vertical = UiScrollPane.routeWheelDeltas(0, 2, false, true, false, false);
        assertEquals(0, vertical[0], .001f);
        assertEquals(2, vertical[1], .001f);
        float[] mapped = UiScrollPane.routeWheelDeltas(2, 0, false, true, false, false);
        assertEquals(0, mapped[0], .001f);
        assertEquals(2, mapped[1], .001f);
    }

    @Test void horizontalWheelAxisIsNotReinterpretedWhenAnAncestorCanScrollIt() {
        float[] wheel = UiScrollPane.routeWheelDeltas(0, -2, true, false, false, true);
        assertEquals(0, wheel[0], .001f);
        assertEquals(-2, wheel[1], .001f);
    }
}
