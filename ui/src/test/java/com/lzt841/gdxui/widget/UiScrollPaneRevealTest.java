package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UiScrollPaneRevealTest {
    @Test void firstAndLastRowsBecomeFullyVisible() {
        assertEquals(0, UiScrollPane.revealScrollY(500, 600, 400, 956, 44, false));
        assertEquals(600, UiScrollPane.revealScrollY(0, 600, 400, 0, 44, false));
    }
    @Test void alreadyVisibleRowsDoNotMoveTheViewport() {
        assertEquals(200, UiScrollPane.revealScrollY(200, 600, 400, 600, 44, false));
        assertEquals(200, UiScrollPane.revealScrollY(200, 600, 400, 400, 44, false));
    }
    @Test void clippedRowsMoveOnlyTheNecessaryDistance() {
        assertEquals(156, UiScrollPane.revealScrollY(200, 600, 400, 800, 44, false));
        assertEquals(300, UiScrollPane.revealScrollY(200, 600, 400, 300, 44, false));
    }
    @Test void centeringUsesFullContentHeightAndClampsAtEdges() {
        assertEquals(378, UiScrollPane.revealScrollY(0, 600, 400, 400, 44, true));
        assertEquals(0, UiScrollPane.revealScrollY(200, 600, 400, 956, 44, true));
        assertEquals(600, UiScrollPane.revealScrollY(200, 600, 400, 0, 44, true));
    }
}
