package com.lzt841.gdxui.data;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDataTableInteractionTest {
    @Test void rowHitTestingRejectsHeaderBlankSpaceAndOutOfBounds() {
        assertEquals(-1, UiDataTable.rowAt(150, 176, 44, 44, 3));
        assertEquals(-1, UiDataTable.rowAt(132, 176, 44, 44, 3));
        assertEquals(0, UiDataTable.rowAt(131, 176, 44, 44, 3));
        assertEquals(1, UiDataTable.rowAt(87, 176, 44, 44, 3));
        assertEquals(2, UiDataTable.rowAt(0, 176, 44, 44, 3));
        assertEquals(-1, UiDataTable.rowAt(-1, 176, 44, 44, 3));
        assertEquals(-1, UiDataTable.rowAt(20, 220, 44, 44, 2));
        assertEquals(-1, UiDataTable.rowAt(10, 176, 44, 44, 0));
    }

    @Test void rowHitTestingUsesScaledResolvedRowGeometry() {
        assertEquals(0, UiDataTable.rowAt(150, 220, 50, 56, 3));
        assertEquals(1, UiDataTable.rowAt(100, 220, 50, 56, 3));
        assertEquals(2, UiDataTable.rowAt(20, 220, 50, 56, 3));
        assertEquals(-1, UiDataTable.rowAt(20, 220, 50, 0, 3));
    }

    @Test void releaseMustMatchTheOriginalValidTarget() {
        assertTrue(UiDataTable.matchingRelease(0, 0));
        assertTrue(UiDataTable.matchingRelease(4, 4));
        assertFalse(UiDataTable.matchingRelease(0, 1));
        assertFalse(UiDataTable.matchingRelease(2, -1));
        assertFalse(UiDataTable.matchingRelease(-1, -1));
    }

    @Test void visibleRangeSkipsThousandsOfRowsAboveAndBelowTheViewport() {
        float height = 44 + 10000 * 44;
        float visibleTop = height - 44 - 5000 * 44;
        float visibleBottom = visibleTop - 8 * 44;
        assertEquals(5000, UiDataTable.firstVisibleRow(height, 44, 44, visibleTop, 10000));
        assertEquals(5008, UiDataTable.lastVisibleRow(height, 44, 44, visibleBottom, 10000));
        assertEquals(0, UiDataTable.firstVisibleRow(height, 44, 44, height + 100, 10000));
        assertEquals(10000, UiDataTable.lastVisibleRow(height, 44, 44, -100, 10000));
    }

    @Test void visibleRangeIncludesPartiallyVisibleRows() {
        assertEquals(2, UiDataTable.firstVisibleRow(484, 44, 44, 330, 10));
        assertEquals(5, UiDataTable.lastVisibleRow(484, 44, 44, 221, 10));
        assertEquals(0, UiDataTable.firstVisibleRow(0, 0, 0, 0, 0));
    }
}
