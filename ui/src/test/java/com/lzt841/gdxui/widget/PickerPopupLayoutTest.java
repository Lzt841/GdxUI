package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PickerPopupLayoutTest {
    @Test void preservesFullSizeContentOnDesktopWithoutNavigation() {
        PickerPopupLayout layout = new PickerPopupLayout();
        layout.layout(1280, 720, 320, 480, 1200, 650, 36, false);
        assertFalse(layout.scrolling);
        assertEquals(320, layout.viewWidth);
        assertEquals(480, layout.viewHeight);
        assertEquals(0, layout.maxScrollX());
        assertEquals(0, layout.maxScrollY());
        assertTrue(layout.panelX >= 8 && layout.panelX + layout.panelWidth <= 1272);
        assertTrue(layout.panelY >= 8 && layout.panelY + layout.panelHeight <= 712);
    }

    @Test void fitsSmallStageAndReachesBothEdgesWithoutScalingTouchTargets() {
        PickerPopupLayout layout = new PickerPopupLayout();
        layout.layout(240, 240, 340, 504, 210, 210, 36, false);
        assertTrue(layout.scrolling);
        assertEquals(340, layout.contentWidth);
        assertEquals(504, layout.contentHeight);
        assertEquals(224, layout.panelWidth);
        assertEquals(224, layout.panelHeight);
        assertEquals(172, layout.viewHeight);
        assertEquals(44, PickerPopupLayout.TOUCH);
        assertEquals(layout.viewY + layout.viewHeight, layout.contentY() + layout.contentHeight);
        layout.scroll(10000, 10000);
        assertEquals(layout.viewX + layout.viewWidth, layout.contentX() + layout.contentWidth);
        assertEquals(layout.viewY, layout.contentY());
        layout.scroll(-10000, -10000);
        assertEquals(0, layout.scrollX);
        assertEquals(0, layout.scrollY);
    }

    @Test void fixedNavigationRemainsUsableAfterContentScrolls() {
        PickerPopupLayout layout = new PickerPopupLayout();
        layout.layout(280, 260, 320, 480, 0, 0, 0, true);
        float navLeft = layout.panelX + (layout.panelWidth - 4 * 44) / 2;
        float navY = layout.panelY + 26;
        assertTrue(layout.navigate(navLeft + 2 * 44 + 22, navY));
        assertTrue(layout.scrollY > 0);
        assertTrue(layout.navigate(navLeft + 3 * 44 + 22, navY));
        assertEquals(layout.maxScrollX(), layout.scrollX);
        assertTrue(layout.navigate(navLeft + 44 + 22, navY));
        assertEquals(0, layout.scrollY);
        assertFalse(layout.containsView(navLeft + 22, navY));
        assertFalse(layout.navigate(navLeft + 22, layout.viewY + 1));
    }

    @Test void revealsOffscreenFocusAndClampsScrollAfterResize() {
        PickerPopupLayout layout = new PickerPopupLayout();
        layout.layout(240, 240, 340, 504, 0, 0, 0, true);
        layout.reveal(280, 12, 44, 44);
        assertTrue(layout.contentX() + 280 >= layout.viewX);
        assertTrue(layout.contentX() + 324 <= layout.viewX + layout.viewWidth);
        assertTrue(layout.contentY() + 12 >= layout.viewY);
        assertTrue(layout.contentY() + 56 <= layout.viewY + layout.viewHeight);
        layout.layout(1000, 800, 340, 504, 0, 0, 0, true);
        assertFalse(layout.scrolling);
        assertEquals(0, layout.scrollX);
        assertEquals(0, layout.scrollY);
    }
}
