package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UiTitleBarHitTest {
    @Test void chromeActionsRequireReleaseInsideBothAxes() {
        assertEquals(3, UiNativeTitleBar.titleButtonAt(490, 22, 500, 44));
        assertEquals(2, UiNativeTitleBar.titleButtonAt(430, 22, 500, 44));
        assertEquals(1, UiNativeTitleBar.titleButtonAt(380, 22, 500, 44));
        assertEquals(0, UiNativeTitleBar.titleButtonAt(500, 22, 500, 44));
        assertEquals(0, UiNativeTitleBar.titleButtonAt(490, -1, 500, 44));
        assertEquals(0, UiNativeTitleBar.titleButtonAt(490, 44, 500, 44));
        assertEquals(0, UiNativeTitleBar.titleButtonAt(-1, 22, 500, 44));
        assertEquals(0, UiNativeTitleBar.titleButtonAt(100, 22, 500, 44));
    }
}
