package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiSelectScrollTest {
    @Test void partialRowScrollingKeepsHitTestingOnTheDrawnRow() {
        assertEquals(0, UiSelect.rowAt(0, 22, 10, 44));
        assertEquals(0, UiSelect.rowAt(21, 22, 10, 44));
        assertEquals(1, UiSelect.rowAt(22, 22, 10, 44));
        assertEquals(9, UiSelect.rowAt(43, 396, 10, 44));
        assertEquals(-1, UiSelect.rowAt(44, 396, 10, 44));
        assertEquals(-1, UiSelect.rowAt(-1, 0, 10, 44));
    }

    @Test void keyboardRevealBringsEntireLastRowIntoTheViewport() {
        assertEquals(132, UiSelect.revealScroll(0, 9, 10, 44, 308));
        assertEquals(0, UiSelect.revealScroll(132, 0, 10, 44, 308));
        assertEquals(22, UiSelect.revealScroll(22, 2, 10, 44, 308));
    }

    @Test void smallScreensAndNonOverflowingListsClampScroll() {
        assertEquals(400, UiSelect.revealScroll(0, 9, 10, 44, 40));
        assertEquals(0, UiSelect.revealScroll(300, 1, 2, 44, 308));
    }
}
