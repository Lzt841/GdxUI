package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Cursor;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiNativeWindowAdapter;
import org.junit.jupiter.api.Test;

import static com.lzt841.gdxui.UiNativeWindowAdapter.*;
import static org.junit.jupiter.api.Assertions.*;

class UiNativeResizeBorderTest {
    @Test void onlySixPixelOuterEdgesAndCornersAreHit() {
        assertEquals(RESIZE_LEFT, hit(0, 270));
        assertEquals(RESIZE_LEFT, hit(5.99f, 270));
        assertEquals(RESIZE_RIGHT, hit(674, 270));
        assertEquals(RESIZE_RIGHT, hit(679.99f, 270));
        assertEquals(RESIZE_BOTTOM, hit(340, 0));
        assertEquals(RESIZE_BOTTOM, hit(340, 5.99f));
        assertEquals(RESIZE_TOP, hit(340, 534));
        assertEquals(RESIZE_TOP, hit(340, 539.99f));
        assertEquals(RESIZE_LEFT | RESIZE_TOP, hit(0, 539));
        assertEquals(RESIZE_RIGHT | RESIZE_TOP, hit(679, 539));
        assertEquals(RESIZE_LEFT | RESIZE_BOTTOM, hit(0, 0));
        assertEquals(RESIZE_RIGHT | RESIZE_BOTTOM, hit(679, 0));
    }

    @Test void centerTitlebarButtonsAndPointsOutsideWindowPassThrough() {
        assertEquals(0, hit(6, 270));
        assertEquals(0, hit(673.99f, 270));
        assertEquals(0, hit(340, 6));
        assertEquals(0, hit(340, 533.99f));
        assertEquals(0, hit(650, 520));
        assertEquals(0, hit(-.01f, 270));
        assertEquals(0, hit(680, 270));
        assertEquals(0, hit(340, -.01f));
        assertEquals(0, hit(340, 540));
        assertEquals(0, UiNativeResizeBorder.edgesAt(0, 0, 0, 540, 6));
        assertEquals(0, UiNativeResizeBorder.edgesAt(0, 0, 680, 0, 6));
    }

    @Test void eightLogicalPixelHitBandWorksAtDifferentWindowSizesAndUiScales() {
        assertEquals(RESIZE_RIGHT, UiNativeResizeBorder.edgesAt(672, 390, 680, 540, 8));
        assertEquals(0, UiNativeResizeBorder.edgesAt(671.99f, 390, 680, 540, 8));
        assertEquals(RESIZE_RIGHT, UiNativeResizeBorder.edgesAt(1352, 780, 1360, 1080, 8));
        assertEquals(0, UiNativeResizeBorder.edgesAt(1351.99f, 780, 1360, 1080, 8));
        assertEquals(RESIZE_RIGHT, UiNativeResizeBorder.edgesAt(472, 180, 480, 320, 8));
    }

    @Test void oversizedTouchInsetsStillChooseOneValidEdgePerAxis() {
        assertEquals(RESIZE_LEFT | RESIZE_BOTTOM, UiNativeResizeBorder.edgesAt(1, 1, 10, 10, 8));
        assertEquals(RESIZE_RIGHT | RESIZE_TOP, UiNativeResizeBorder.edgesAt(9, 9, 10, 10, 8));
        assertEquals(RESIZE_LEFT | RESIZE_TOP, UiNativeResizeBorder.edgesAt(1, 9, 10, 10, 8));
        assertEquals(RESIZE_RIGHT | RESIZE_BOTTOM, UiNativeResizeBorder.edgesAt(9, 1, 10, 10, 8));
    }

    @Test void cursorsMatchVisualCornerOrientation() {
        assertEquals(Cursor.SystemCursor.HorizontalResize, UiNativeResizeBorder.cursorFor(RESIZE_LEFT));
        assertEquals(Cursor.SystemCursor.HorizontalResize, UiNativeResizeBorder.cursorFor(RESIZE_RIGHT));
        assertEquals(Cursor.SystemCursor.VerticalResize, UiNativeResizeBorder.cursorFor(RESIZE_TOP));
        assertEquals(Cursor.SystemCursor.VerticalResize, UiNativeResizeBorder.cursorFor(RESIZE_BOTTOM));
        assertEquals(Cursor.SystemCursor.NWSEResize, UiNativeResizeBorder.cursorFor(RESIZE_LEFT | RESIZE_TOP));
        assertEquals(Cursor.SystemCursor.NWSEResize, UiNativeResizeBorder.cursorFor(RESIZE_RIGHT | RESIZE_BOTTOM));
        assertEquals(Cursor.SystemCursor.NESWResize, UiNativeResizeBorder.cursorFor(RESIZE_RIGHT | RESIZE_TOP));
        assertEquals(Cursor.SystemCursor.NESWResize, UiNativeResizeBorder.cursorFor(RESIZE_LEFT | RESIZE_BOTTOM));
        assertEquals(Cursor.SystemCursor.Arrow, UiNativeResizeBorder.cursorFor(0));
    }

    @Test void edgeHitBandRejectsNonFiniteSizes() {
        UiNativeResizeBorder border = new UiNativeResizeBorder(NoGlUiContext.create(), new UiNativeWindowAdapter() {
            @Override public boolean isAvailable() { return false; }
            @Override public void beginDrag() { }
            @Override public void drag() { }
            @Override public void endDrag() { }
            @Override public void minimize() { }
            @Override public void toggleMaximize() { }
            @Override public boolean isMaximized() { return false; }
            @Override public void close() { }
        });
        assertThrows(IllegalArgumentException.class, () -> border.edgeSize(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> border.edgeSize(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> border.edgeSize(Float.NEGATIVE_INFINITY));
    }

    private static int hit(float x, float y) { return UiNativeResizeBorder.edgesAt(x, y, 680, 540, 6); }
}
