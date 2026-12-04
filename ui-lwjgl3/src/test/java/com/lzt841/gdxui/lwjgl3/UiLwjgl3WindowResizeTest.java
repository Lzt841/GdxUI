package com.lzt841.gdxui.lwjgl3;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.lzt841.gdxui.UiNativeWindowAdapter;
import org.junit.jupiter.api.Test;

import static com.lzt841.gdxui.UiNativeWindowAdapter.*;
import static org.junit.jupiter.api.Assertions.*;

class UiLwjgl3WindowResizeTest {
    @Test void allEdgesAndCornersUseScreenCoordinates() {
        assertResize(RESIZE_LEFT, 140, 200, 960, 700);
        assertResize(RESIZE_RIGHT, 100, 200, 1040, 700);
        assertResize(RESIZE_TOP, 100, 230, 1000, 670);
        assertResize(RESIZE_BOTTOM, 100, 200, 1000, 730);
        assertResize(RESIZE_LEFT | RESIZE_TOP, 140, 230, 960, 670);
        assertResize(RESIZE_RIGHT | RESIZE_TOP, 100, 230, 1040, 670);
        assertResize(RESIZE_LEFT | RESIZE_BOTTOM, 140, 200, 960, 730);
        assertResize(RESIZE_RIGHT | RESIZE_BOTTOM, 100, 200, 1040, 730);
    }

    @Test void mainWindowMinimumKeepsOppositeEdgesFixed() {
        int[] topLeft = UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
            RESIZE_LEFT | RESIZE_TOP, 9999, 9999, 680, 540);
        assertArrayEquals(new int[] {420, 360, 680, 540}, topLeft);
        assertEquals(1100, topLeft[0] + topLeft[2]);
        assertEquals(900, topLeft[1] + topLeft[3]);
        assertArrayEquals(new int[] {100, 200, 680, 540},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
                RESIZE_RIGHT | RESIZE_BOTTOM, -9999, -9999, 680, 540));
    }

    @Test void childMinimumDoesNotMoveTheFixedRightOrBottomEdge() {
        assertArrayEquals(new int[] {240, 220, 480, 320},
            UiLwjgl3WindowAdapter.resizeBounds(20, 40, 700, 500,
                RESIZE_LEFT | RESIZE_TOP, 400, 400, 480, 320));
    }

    @Test void eachUpdateUsesOriginalRectangleAfterHittingMinimum() {
        int[] minimum = UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
            RESIZE_LEFT | RESIZE_TOP, 600, 600, 680, 540);
        assertArrayEquals(new int[] {420, 360, 680, 540}, minimum);
        assertArrayEquals(new int[] {150, 220, 950, 680},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
                RESIZE_LEFT | RESIZE_TOP, 50, 20, 680, 540));
        assertArrayEquals(new int[] {100, 200, 1000, 700},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
                RESIZE_LEFT | RESIZE_TOP, 0, 0, 680, 540));
    }

    @Test void secondaryMonitorCoordinatesAndOutwardGrowthArePreserved() {
        assertArrayEquals(new int[] {-1600, -240, 1200, 840},
            UiLwjgl3WindowAdapter.resizeBounds(-1500, -200, 1100, 800,
                RESIZE_LEFT | RESIZE_TOP, -100, -40, 480, 320));
    }

    @Test void pointerDeltasRetainFractionalScreenPrecisionUntilFinalSize() {
        assertArrayEquals(new int[] {100, 200, 1000, 700},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
                RESIZE_RIGHT | RESIZE_BOTTOM, .4, .4, 680, 540));
        assertArrayEquals(new int[] {100, 200, 1001, 701},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700,
                RESIZE_RIGHT | RESIZE_BOTTOM, .6, .6, 680, 540));
    }

    @Test void unavailableAdapterNeverStartsNativeResizing() {
        UiNativeWindowAdapter adapter = new UiLwjgl3WindowAdapter((Lwjgl3Window)null).minimumSize(680, 540);
        assertFalse(adapter.isAvailable());
        assertFalse(adapter.supportsEdgeResize());
        assertDoesNotThrow(() -> {
            adapter.beginResize(RESIZE_RIGHT | RESIZE_BOTTOM);
            adapter.resizeToPointer();
            adapter.endResize();
        });
        assertThrows(IllegalArgumentException.class,
            () -> new UiLwjgl3WindowAdapter((Lwjgl3Window)null).minimumSize(0, 100));
    }

    private static void assertResize(int edges, int x, int y, int width, int height) {
        assertArrayEquals(new int[] {x, y, width, height},
            UiLwjgl3WindowAdapter.resizeBounds(100, 200, 1000, 700, edges, 40, 30, 680, 540));
    }
}
