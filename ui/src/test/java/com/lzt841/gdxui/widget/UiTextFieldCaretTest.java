package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import com.lzt841.gdxui.text.UiTextBoundary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class UiTextFieldCaretTest {
    @Test void clickHitTestingUsesCaretBoundariesAndMeasuredAdvances() {
        int[] offsets = {0, 1, 3, 4};
        float[] advances = {0, 7, 18, 24};
        assertEquals(0, UiTextField.nearestCaretIndex(3.4f, offsets, advances));
        assertEquals(1, UiTextField.nearestCaretIndex(9.0f, offsets, advances));
        assertEquals(3, UiTextField.nearestCaretIndex(20.0f, offsets, advances));
        assertEquals(4, UiTextField.nearestCaretIndex(80.0f, offsets, advances));
    }

    @Test void hitTestingNeverReturnsTheLowSurrogateInterior() {
        int[] offsets = {0, 1, 3, 4};
        float[] advances = {0, 10, 20, 30};
        assertEquals(3, UiTextField.nearestCaretIndex(15, offsets, advances));
    }

    @Test void maskedEmojiCaretUsesDocumentOffsetsInsteadOfMaskGlyphOffsets() {
        // Password display has one '*' for the emoji, but the editable source
        // still indexes that grapheme as a two-unit UTF-16 sequence.
        int[] sourceOffsets = UiTextBoundary.boundaries("🔒a");
        float[] maskedAdvances = {0, 8, 16};
        assertEquals(2, UiTextField.nearestCaretIndex(12, sourceOffsets, maskedAdvances));
        assertEquals(3, UiTextField.nearestCaretIndex(80, sourceOffsets, maskedAdvances));
    }

    @Test void touchSelectionHandleHitAreaIncludesTheVisibleHandleAndChoosesTheNearestEndpoint() {
        assertEquals(1, UiTextField.selectionHandleAt(14, 9, 10, 8, 100, 8, 22));
        assertEquals(2, UiTextField.selectionHandleAt(96, 8, 10, 8, 100, 8, 22));
        assertEquals(0, UiTextField.selectionHandleAt(55, 8, 10, 8, 100, 8, 22));
        // When two short-range handles overlap, use the closest target.
        assertEquals(2, UiTextField.selectionHandleAt(26, 8, 10, 8, 30, 8, 22));
    }

    @Test void draggedEndpointChangesSidesWithoutLosingTheFixedEndpoint() {
        assertEquals(1, UiTextField.handleSideAfterDrag(true, 4, 8));
        assertEquals(2, UiTextField.handleSideAfterDrag(true, 11, 8));
        assertEquals(2, UiTextField.handleSideAfterDrag(false, 11, 8));
        assertEquals(1, UiTextField.handleSideAfterDrag(false, 4, 8));
    }

    @Test void endpointVisibilityFollowsTheTextClipWhileAllowingAnEdgeKnobToExtend() {
        assertTrue(UiTextField.textEndpointVisible(12, 9, 18, 12, 208, 2, 34));
        assertTrue(UiTextField.textEndpointVisible(208, 9, 18, 12, 208, 2, 34));
        assertFalse(UiTextField.textEndpointVisible(11.9f, 9, 18, 12, 208, 2, 34));
        assertFalse(UiTextField.textEndpointVisible(208.1f, 9, 18, 12, 208, 2, 34));
        assertFalse(UiTextField.textEndpointVisible(20, 34, 18, 12, 208, 2, 34));
        assertFalse(UiTextField.textEndpointVisible(20, -16, 18, 12, 208, 2, 34));
        assertTrue(UiTextField.textEndpointVisible(20, -15.9f, 18, 12, 208, 2, 34));
        assertFalse(UiTextField.textEndpointVisible(20, 9, 18, 30, 20, 2, 34));
    }

    @Test void invisibleEndpointsNeverTakeAVisibleHandlesTouchTarget() {
        assertEquals(0, UiTextField.selectionHandleAt(10, 8, 10, 8, 100, 8, 22, false, true));
        assertEquals(2, UiTextField.selectionHandleAt(100, 8, 10, 8, 100, 8, 22, false, true));
        assertEquals(2, UiTextField.selectionHandleAt(10, 8, 10, 8, 20, 8, 22, false, true));
        assertEquals(0, UiTextField.selectionHandleAt(10, 8, 10, 8, 20, 8, 22, false, false));
    }
}
