package com.lzt841.gdxui.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiSplitPaneGestureTest {
    @Test void dividerClaimsHorizontalDragButLeavesVerticalScrollToParent() {
        assertTrue(UiSplitPane.ownsPointerGesture(false, true, 12, 2));
        assertFalse(UiSplitPane.ownsPointerGesture(false, true, 2, 12));
        assertFalse(UiSplitPane.ownsPointerGesture(false, false, 12, 2));
    }

    @Test void confirmedDividerDragKeepsPointerWhenDirectionChanges() {
        assertTrue(UiSplitPane.ownsPointerGesture(true, false, 1, 15));
        assertTrue(UiSplitPane.ownsPointerGesture(true, true, -2, 12));
    }
}
