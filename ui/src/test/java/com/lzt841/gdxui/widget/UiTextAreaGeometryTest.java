package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiTextAreaGeometryTest {
    @Test void selectionAndCaretShareTheSameTextMarkerGeometry() {
        float baseline = 177;
        assertEquals(162, UiTextArea.textMarkerY(baseline));
        assertEquals(18, UiTextArea.textMarkerHeight());
    }

    @Test void pointerRowsAlignWithRenderedBaselines() {
        float height = 200;
        // UiTextArea renders its first baseline at height - 10 - 13 = 177,
        // then each following row 20 px lower.
        assertEquals(0, UiTextArea.visualRowAt(height, 177, 0, 4));
        // This lies just above/below the historical boundary (170), which
        // was biased downward by FONT_SIZE from the rendered row center.
        assertEquals(0, UiTextArea.visualRowAt(height, 168, 0, 4));
        assertEquals(1, UiTextArea.visualRowAt(height, 166, 0, 4));
        assertEquals(1, UiTextArea.visualRowAt(height, 157, 0, 4));
        assertEquals(2, UiTextArea.visualRowAt(height, 137, 0, 4));
    }

    @Test void pointerRowsRemainAlignedDuringFractionalVerticalScroll() {
        float height = 200;
        float scrollLine = 0.5f;
        // Rendering offsets each row by (row - scrollLine) * line height.
        assertEquals(0, UiTextArea.visualRowAt(height, 187, scrollLine, 4));
        assertEquals(1, UiTextArea.visualRowAt(height, 167, scrollLine, 4));
        assertEquals(2, UiTextArea.visualRowAt(height, 147, scrollLine, 4));
    }

    @Test void rowHitTestingClampsAboveAndBelowTheDocument() {
        assertEquals(0, UiTextArea.visualRowAt(200, 1000, 0, 4));
        assertEquals(3, UiTextArea.visualRowAt(200, -1000, 0, 4));
        assertEquals(0, UiTextArea.visualRowAt(200, 1000, 0, 1));
    }

    @Test void scaledRowsUseTheSameGeometryForHitTestingAndDrawing() {
        for (float scale : new float[] {.75f, 1, 1.6f, 2}) {
            for (int row = 0; row < 8; row++) {
                float baseline = UiTextArea.visualBaselineAt(300, row, .5f, scale);
                assertEquals(row, UiTextArea.visualRowAt(300, baseline, .5f, 8, scale));
                assertEquals(18 * scale, UiTextArea.textMarkerHeight(scale), .001f);
                assertEquals(baseline - 15 * scale, UiTextArea.textMarkerY(baseline, scale), .001f);
            }
        }
    }
}
