package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiNavigationGeometryTest {
    @Test void stepMarkersOccupyTheCentersOfContainedCells() {
        assertEquals(50, UiSteps.markerCenter(0, 3, 300), .001f);
        assertEquals(150, UiSteps.markerCenter(1, 3, 300), .001f);
        assertEquals(250, UiSteps.markerCenter(2, 3, 300), .001f);
        assertEquals(40, UiSteps.markerCenter(0, 1, 80), .001f);
        assertEquals(0, UiSteps.markerCenter(0, 0, 80), .001f);
    }

    @Test void narrowPaginationKeepsOnlyCurrentPageBetweenNavigationArrows() {
        assertArrayEquals(new int[] {5}, UiPagination.compactPageTargets(5, 12, 180, 32));
        assertArrayEquals(new int[] {1}, UiPagination.compactPageTargets(1, 12, 104, 32));
        assertArrayEquals(new int[] {12}, UiPagination.compactPageTargets(12, 12, 104, 32));
        assertArrayEquals(new int[0], UiPagination.compactPageTargets(0, 0, 104, 32));
    }

    @Test void intermediatePaginationRetainsFirstCurrentAndLastWithoutDuplicatePages() {
        assertArrayEquals(new int[] {1, -1, 6, -1, 12}, UiPagination.compactPageTargets(6, 12, 260, 32));
        assertArrayEquals(new int[] {1, -1, 12}, UiPagination.compactPageTargets(1, 12, 260, 32));
        assertArrayEquals(new int[] {1, -1, 12}, UiPagination.compactPageTargets(12, 12, 260, 32));
        assertArrayEquals(UiPagination.pageTargets(6, 12), UiPagination.compactPageTargets(6, 12, 400, 32));
    }

    @Test void largerTypographySwitchesToUsableCompactPageTargetsSooner() {
        assertArrayEquals(new int[] {6}, UiPagination.compactPageTargets(6, 12, 260, 44));
        assertArrayEquals(new int[] {1, 2, 3}, UiPagination.compactPageTargets(2, 3, 220, 32));
    }
}
