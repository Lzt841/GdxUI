package com.lzt841.gdxui.widget;

import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiTouchSelectionTest {
    @Test void crossedHandlesKeepAtLeastOneCompleteGraphemeSelected() {
        String text = "a👩🏽‍💻中文";
        int fixed = UiTextBoundary.next(text, 1);
        assertEquals(1, UiTouchSelection.nonEmptyEndpoint(text, fixed, fixed, UiTouchSelection.START));
        assertEquals(fixed + 1, UiTouchSelection.nonEmptyEndpoint(text, fixed, fixed, UiTouchSelection.END));
        assertEquals(1, UiTouchSelection.nonEmptyEndpoint(text, 1, fixed, UiTouchSelection.END));
        assertEquals(1, UiTouchSelection.nonEmptyEndpoint(text, 0, 0, UiTouchSelection.START));
        assertEquals(text.length() - 1, UiTouchSelection.nonEmptyEndpoint(text, text.length(), text.length(), UiTouchSelection.END));
    }
    @Test void edgeVelocityIsContinuousSymmetricAndBounded() {
        assertEquals(0, UiTouchSelection.edgeVelocity(50, 0, 100, 14, 340));
        assertEquals(0, UiTouchSelection.edgeVelocity(14, 0, 100, 14, 340));
        float near = UiTouchSelection.edgeVelocity(8, 0, 100, 14, 340);
        float far = UiTouchSelection.edgeVelocity(-20, 0, 100, 14, 340);
        assertTrue(near < 0 && far < near);
        assertEquals(-far, UiTouchSelection.edgeVelocity(120, 0, 100, 14, 340));
        assertEquals(-340, far);
        assertEquals(0, UiTouchSelection.edgeVelocity(2, 10, 5, 14, 340));
    }
    @Test void knobsSitBelowTextAndSelectionDirectionsHaveSeparateCenters() {
        assertEquals(91, UiTouchSelection.knobX(100, UiTouchSelection.START));
        assertEquals(109, UiTouchSelection.knobX(100, UiTouchSelection.END));
        assertEquals(100, UiTouchSelection.knobX(100, UiTouchSelection.INSERTION));
        assertEquals(41, UiTouchSelection.knobY(50));
        assertEquals(48, UiTouchSelection.HIT_RADIUS * 2);
    }
}
