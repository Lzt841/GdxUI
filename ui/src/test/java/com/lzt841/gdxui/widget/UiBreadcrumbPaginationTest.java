package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiBreadcrumbPaginationTest {
    @Test void breadcrumbHitAreasUseHalfOpenBoundsAndIgnoreSeparators() {
        float[] left = {4, 40, 76};
        float[] width = {28, 28, 24};
        assertEquals(0, UiBreadcrumb.itemAt(4, left, width));
        assertEquals(0, UiBreadcrumb.itemAt(31.99f, left, width));
        assertEquals(-1, UiBreadcrumb.itemAt(32, left, width));
        assertEquals(1, UiBreadcrumb.itemAt(40, left, width));
        assertEquals(-1, UiBreadcrumb.itemAt(104, left, width));
        assertEquals(-1, UiBreadcrumb.itemAt(-1, left, width));
    }

    @Test void breadcrumbOnlyNavigatesWhenReleaseMatchesAnEarlierItem() {
        assertEquals(0, UiBreadcrumb.navigationTarget(0, 0, 3));
        assertEquals(1, UiBreadcrumb.navigationTarget(1, 1, 3));
        assertEquals(-1, UiBreadcrumb.navigationTarget(0, 1, 3), "dragging to another crumb must not activate it");
        assertEquals(-1, UiBreadcrumb.navigationTarget(1, -1, 3), "releasing in a separator must cancel navigation");
        assertEquals(-1, UiBreadcrumb.navigationTarget(2, 2, 3), "the current crumb is not a navigation target");
        assertEquals(-1, UiBreadcrumb.navigationTarget(0, 0, 1), "a single current crumb has no back target");
    }

    @Test void paginationStepClampsKeyboardAndWheelAtBothEndsAndForEmptyData() {
        assertEquals(1, UiPagination.pageAfterStep(1, 9, -1));
        assertEquals(2, UiPagination.pageAfterStep(1, 9, 1));
        assertEquals(8, UiPagination.pageAfterStep(9, 9, -1));
        assertEquals(9, UiPagination.pageAfterStep(9, 9, 1));
        assertEquals(0, UiPagination.pageAfterStep(0, 0, 1));
        assertEquals(4, UiPagination.pageAfterStep(4, 9, 0));
    }

    @Test void pageRangesKeepTheSelectedPageVisibleAtEachCollapseBoundary() {
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, -1, 12}, UiPagination.pageTargets(1, 12));
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, -1, 12}, UiPagination.pageTargets(4, 12));
        assertArrayEquals(new int[] {1, -1, 4, 5, 6, -1, 12}, UiPagination.pageTargets(5, 12));
        assertArrayEquals(new int[] {1, -1, 8, 9, 10, 11, 12}, UiPagination.pageTargets(9, 12));
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, 6, 7}, UiPagination.pageTargets(7, 7));
        assertArrayEquals(new int[0], UiPagination.pageTargets(0, 0));
    }

    @Test void paginationHitTestingRejectsGapsEllipsesAndUnavailableNavigation() {
        float[] left = {0, 36, 72, 108};
        float[] width = {32, 32, 32, 32};
        int[] targets = {-2, 1, -1, -3};
        assertEquals(0, UiPagination.targetAt(0, left, width, targets, 1, 3), "previous is disabled on page one");
        assertEquals(1, UiPagination.targetAt(36, left, width, targets, 1, 3));
        assertEquals(0, UiPagination.targetAt(68, left, width, targets, 1, 3), "gaps do not bleed into adjacent targets");
        assertEquals(0, UiPagination.targetAt(72, left, width, targets, 1, 3), "ellipsis is visual only");
        assertEquals(0, UiPagination.targetAt(108, left, width, targets, 3, 3), "next is disabled on the last page");
        assertEquals(-2, UiPagination.targetAt(0, left, width, targets, 2, 3));
        assertEquals(-3, UiPagination.targetAt(108, left, width, targets, 2, 3));
        assertEquals(0, UiPagination.targetAt(32, left, width, targets, 2, 3), "target ranges are half-open");
        assertEquals(0, UiPagination.targetAt(0, left, width, targets, 0, 0), "empty pagination has no active targets");
    }

    @Test void paginationClickabilityRejectsOutOfRangeAndPlaceholderTargets() {
        assertTrue(UiPagination.isClickableTarget(1, 1, 3));
        assertFalse(UiPagination.isClickableTarget(4, 1, 3));
        assertFalse(UiPagination.isClickableTarget(-1, 2, 5));
        assertFalse(UiPagination.isClickableTarget(-2, 1, 5));
        assertTrue(UiPagination.isClickableTarget(-2, 2, 5));
        assertFalse(UiPagination.isClickableTarget(-3, 5, 5));
        assertFalse(UiPagination.isClickableTarget(-3, 0, 0));
    }

    @Test void paginationReleaseMustStayOnThePressedEnabledTarget() {
        assertEquals(2, UiPagination.targetAfterRelease(2, 2, 1, 5));
        assertEquals(0, UiPagination.targetAfterRelease(2, 3, 1, 5), "dragging to a different page cancels the press");
        assertEquals(0, UiPagination.targetAfterRelease(-2, -2, 1, 5), "the disabled previous button cannot activate");
        assertEquals(0, UiPagination.targetAfterRelease(-3, -3, 5, 5), "the disabled next button cannot activate");
        assertEquals(0, UiPagination.targetAfterRelease(3, 3, 1, 0), "an empty result set cannot activate a page");
        assertEquals(0, UiPagination.targetAfterRelease(0, 0, 1, 5), "gaps and ellipses cannot activate");
    }
}
