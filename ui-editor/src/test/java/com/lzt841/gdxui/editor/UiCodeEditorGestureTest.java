package com.lzt841.gdxui.editor;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.math.Rectangle;
import com.lzt841.editor.input.CodeEditorInteractionMode;
import com.lzt841.gdxui.UiTextHandleStyle;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UiCodeEditorGestureTest {
    @Test public void editorEdgeHandoffKeepsOnlyOutwardMovement() {
        assertEquals(0f, UiCodeEditor.unconsumedPointerDelta(12f, 12f), .001f);
        assertEquals(5f, UiCodeEditor.unconsumedPointerDelta(12f, 7f), .001f);
        assertEquals(-5f, UiCodeEditor.unconsumedPointerDelta(-12f, -7f), .001f);
    }

    @Test public void scrollMovementCannotConsumePointerMovementInTheOppositeDirection() {
        assertEquals(12f, UiCodeEditor.unconsumedPointerDelta(12f, -4f), .001f);
        assertEquals(-12f, UiCodeEditor.unconsumedPointerDelta(-12f, 4f), .001f);
    }

    @Test public void editorHorizontalAndVerticalScrollOffsetsMapBackToFingerMovement() {
        assertEquals(3f, UiCodeEditor.horizontalScrollRemainder(12f, 100f, 91f), .001f);
        assertEquals(5f, UiCodeEditor.verticalScrollRemainder(12f, 20f, 27f), .001f);
        assertEquals(0f, UiCodeEditor.horizontalScrollRemainder(-12f, 50f, 62f), .001f);
    }

    @Test public void explicitInteractionModeOverridesThePlatformDefault() {
        assertTrue(UiCodeEditor.isTouchInteractionEnabled(
            CodeEditorInteractionMode.TOUCH, Application.ApplicationType.Desktop));
        assertFalse(UiCodeEditor.isTouchInteractionEnabled(
            CodeEditorInteractionMode.MOUSE, Application.ApplicationType.Android));
    }

    @Test public void automaticInteractionModeUsesTouchSemanticsOnlyOnMobile() {
        assertTrue(UiCodeEditor.isTouchInteractionEnabled(
            CodeEditorInteractionMode.AUTO, Application.ApplicationType.iOS));
        assertFalse(UiCodeEditor.isTouchInteractionEnabled(
            CodeEditorInteractionMode.AUTO, Application.ApplicationType.Desktop));
        assertFalse(UiCodeEditor.isTouchInteractionEnabled(
            CodeEditorInteractionMode.AUTO, null));
    }

    @Test public void codeTextBaselineUsesTheLowerRowPosition() {
        assertEquals(-6f, UiCodeEditor.codeTextBaselineOffset(), .001f);
    }

    @Test public void nativeCaretBoundsUseTheCurrentCodeRowBottom() {
        Rectangle bounds = UiCodeEditor.codeCaretBounds(new Rectangle(), 48, 120, 17);
        assertEquals(48, bounds.x, .001f);
        assertEquals(120, bounds.y, .001f);
        assertEquals(1, bounds.width, .001f);
        assertEquals(17, bounds.height, .001f);
    }

    @Test public void compactFindReplacementFieldStopsBeforeTheActionButtons() {
        for (float width : new float[] {360, 390, 480, 579}) {
            float fieldRight = 12 + UiCodeEditor.replacementFieldWidth(width);
            float buttonLeft = width - 192;
            assertTrue("Replace field must not overlap its actions at width " + width,
                fieldRight + 12 <= buttonLeft);
            assertEquals(87f, UiCodeEditor.findPanelHeight(width), .001f);
        }
    }

    @Test public void narrowFindUsesASeparateActionRowAndFullReplacementLane() {
        for (float width : new float[] {240, 280, 320, 359}) {
            assertEquals(width - 24, UiCodeEditor.replacementFieldWidth(width), .001f);
            assertEquals(125f, UiCodeEditor.findPanelHeight(width), .001f);
        }
        assertEquals(282f, UiCodeEditor.replacementFieldWidth(580), .001f);
    }

    @Test public void codeHandleTargetsKeepTextLineTapsOutsideTheExpandedHitCircle() {
        assertTrue(UiTextHandleStyle.hit(91, 91, 100, 100, UiTextHandleStyle.START));
        assertTrue(UiTextHandleStyle.hit(109, 70, 100, 100, UiTextHandleStyle.END));
        assertFalse(UiTextHandleStyle.hit(109, 106, 100, 100, UiTextHandleStyle.END));
        assertFalse(UiTextHandleStyle.hit(135, 80, 100, 100, UiTextHandleStyle.END));
    }

    @Test public void codeHandleCrossingNeverSplitsAJoinedEmojiOrAnAccentCluster() {
        String text = "a👩🏽‍💻e\u0301z";
        int emojiEnd = text.indexOf('e');
        for (int offset = 2; offset < emojiEnd; offset++)
            assertEquals(1, UiCodeEditorTouchSelection.snapOffset(text, offset));
        assertEquals(emojiEnd, UiCodeEditorTouchSelection.snapOffset(text, emojiEnd + 1));
        assertEquals(1, UiTextHandleStyle.nonEmptyEndpoint(text, emojiEnd, emojiEnd, UiTextHandleStyle.START));
        assertEquals(emojiEnd + 2, UiTextHandleStyle.nonEmptyEndpoint(text, emojiEnd, emojiEnd, UiTextHandleStyle.END));
    }

    @Test public void heldCodeSelectionEdgesUseBoundedVelocityAndNoInteriorMotion() {
        assertEquals(0, UiTextHandleStyle.edgeVelocity(100, 0, 200, 24, 400), .001f);
        assertEquals(-400, UiTextHandleStyle.edgeVelocity(-100, 0, 200, 24, 400), .001f);
        assertEquals(400, UiTextHandleStyle.edgeVelocity(300, 0, 200, 24, 400), .001f);
        assertEquals(-UiTextHandleStyle.edgeVelocity(8, 0, 200, 24, 400),
            UiTextHandleStyle.edgeVelocity(192, 0, 200, 24, 400), .001f);
    }
}
