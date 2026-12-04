package com.lzt841.gdxui;

import com.badlogic.gdx.math.Rectangle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiWindowInsetsTest {
    @Test void keyboardAndNavigationOverlapRatherThanAdding() {
        UiWindowInsets insets = new UiWindowInsets(12, 30, 8, 24, 290);
        Rectangle safe = insets.bounds(390, 844, false, new Rectangle());
        assertEquals(new Rectangle(12, 24, 370, 790), safe);
        assertEquals(new Rectangle(12, 290, 370, 524), insets.bounds(390, 844, true, new Rectangle()));
    }

    @Test void resizedSurfaceHasNoSecondKeyboardGap() {
        UiWindowInsets resized = new UiWindowInsets(0, 30, 0, 0, 0);
        assertEquals(new Rectangle(0, 0, 390, 524), resized.bounds(390, 554, true, new Rectangle()));
    }

    @Test void hiddenKeyboardKeepsGestureBarAndInvalidInsetsNeverMakeNegativeBounds() {
        UiWindowInsets insets = new UiWindowInsets(-1, 10, -2, 24, 0);
        assertEquals(new Rectangle(0, 24, 100, 66), insets.bounds(100, 100, true, new Rectangle()));
        UiWindowInsets oversized = new UiWindowInsets(300, 300, 300, 300, 500);
        Rectangle empty = oversized.bounds(100, 100, true, new Rectangle());
        assertEquals(new Rectangle(100, 100, 0, 0), empty);
    }
}
