package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiNumericInteractionTest {
    @Test void fractionalFloatFormattingDoesNotExposeBinaryConversionNoise() {
        assertEquals("0.1", UiNumberField.format(.1f));
        assertEquals("0.3", UiNumberField.format(.3f));
        assertEquals("-0.125", UiNumberField.format(-.125f));
        assertEquals("12", UiNumberField.format(12));
        assertEquals("0", UiNumberField.format(-0f));
    }

    @Test void numberStepMovesToTheNearestTickInTheRequestedDirection() {
        assertEquals(1, UiNumberField.steppedValue(.9f, 0, 10, 1, 1));
        assertEquals(0, UiNumberField.steppedValue(.1f, 0, 10, 1, -1));
        assertEquals(3, UiNumberField.steppedValue(2.5f, 0, 10, 1, 1));
        assertEquals(2, UiNumberField.steppedValue(2.5f, 0, 10, 1, -1));
    }

    @Test void decimalStepToleranceKeepsOrdinaryFloatTicksStable() {
        assertEquals(.4f, UiNumberField.steppedValue(.3f, 0, 1, .1f, 1), .000001f);
        assertEquals(.2f, UiNumberField.steppedValue(.3f, 0, 1, .1f, -1), .000001f);
        assertEquals(.3f, UiNumberField.steppedValue(.2f, 0, 1, .1f, 1), .000001f);
        assertEquals(.1f, UiNumberField.steppedValue(.2f, 0, 1, .1f, -1), .000001f);
    }

    @Test void numericPageStepsAndRangeClampingPreserveDirection() {
        assertEquals(10, UiNumberField.steppedValue(.9f, 0, 20, 1, 10));
        assertEquals(1, UiNumberField.steppedValue(10.1f, 0, 20, 1, -10));
        assertEquals(20, UiNumberField.steppedValue(19.8f, 0, 20, 1, 10));
        assertEquals(0, UiNumberField.steppedValue(.1f, 0, 20, 1, -10));
    }

    @Test void sliderSupportsMoreThanIntegerMaxValueSteps() {
        assertEquals(.75f, UiSlider.snapValue(.75f, 0, 1, 1e-10f), .000001f);
        assertEquals(750_000_000_000f, UiSlider.snapValue(750_000_000_000d, 0, 1e12f, 1), 100_000f);
    }

    @Test void sliderUsesFiniteGeometryForOppositeExtremeEndpoints() {
        assertEquals(.5f, UiSlider.progress(0, -Float.MAX_VALUE, Float.MAX_VALUE));
        assertEquals(0, UiSlider.progress(-Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE));
        assertEquals(1, UiSlider.progress(Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE));
        assertTrue(Float.isFinite(UiSlider.snapValue(0, -Float.MAX_VALUE, Float.MAX_VALUE, 1e20f)));
    }

    @Test void sliderClampsNonFiniteValuesAndKeepsNonAlignedMaximumReachable() {
        assertEquals(0, UiSlider.snapValue(Double.NaN, 0, 10, 3));
        assertEquals(0, UiSlider.snapValue(Double.NEGATIVE_INFINITY, 0, 10, 3));
        assertEquals(10, UiSlider.snapValue(Double.POSITIVE_INFINITY, 0, 10, 3));
        assertEquals(10, UiSlider.snapValue(10, 0, 10, 3));
        assertEquals(9, UiSlider.snapValue(8.9, 0, 10, 3));
    }

    @Test void segmentedHitTestingRejectsAllOutsideEdgesInsteadOfClamping() {
        assertEquals(0, UiSegmentedControl.segmentAt(0, 0, 300, 44, 3));
        assertEquals(1, UiSegmentedControl.segmentAt(100, 22, 300, 44, 3));
        assertEquals(2, UiSegmentedControl.segmentAt(299, 43, 300, 44, 3));
        assertEquals(-1, UiSegmentedControl.segmentAt(-1, 22, 300, 44, 3));
        assertEquals(-1, UiSegmentedControl.segmentAt(300, 22, 300, 44, 3));
        assertEquals(-1, UiSegmentedControl.segmentAt(150, -1, 300, 44, 3));
        assertEquals(-1, UiSegmentedControl.segmentAt(150, 44, 300, 44, 3));
        assertEquals(-1, UiSegmentedControl.segmentAt(0, 0, 0, 44, 3));
    }
}
