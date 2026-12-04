package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiLocalization;
import com.lzt841.gdxui.UiTextInputAdapter;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class UiTextInputLifecycleTest {
    @Test void tappingAnExistingNativeSessionReshowsKeyboardWithoutReplacingComposition() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("ni"); field.requestNativeInput();
        UiTextInputAdapter.Session session = adapter.session;
        session.updateComposition("ni", 2, 2, 0, 2);
        field.requestNativeInput();
        assertSame(session, adapter.session); assertEquals(1, adapter.keyboardShows);
        assertEquals(0, field.getComposingStart()); assertEquals(2, field.getComposingEnd());
        UiTextArea area = new UiTextArea(ui).text("draft"); area.requestNativeInput();
        session = adapter.session; area.requestNativeInput();
        assertSame(session, adapter.session); assertEquals(2, adapter.keyboardShows);
    }
    @Test void passwordVisibilityPreservesDirectedSelectionAndSecureSessionOptions() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).password(true).text("a👩‍💻b");
        field.setSelection(field.getText().length(), 1); field.requestNativeInput();
        UiTextInputAdapter.Session session = adapter.session;
        int caret = session.getCaretPosition(), anchor = session.getSelectionAnchor();
        field.passwordVisible(true);
        assertSame(session, adapter.session);
        assertTrue(session.isPassword()); assertTrue(session.isPasswordVisible());
        assertFalse(session.isAutocorrectEnabled());
        assertEquals(caret, session.getCaretPosition()); assertEquals(anchor, session.getSelectionAnchor());
        assertEquals(1, adapter.configurationChanges);
        assertEquals(field.getText(), invoke(field, "displayText", new Class<?>[0]));
        field.passwordVisible(false);
        assertEquals("***", invoke(field, "displayText", new Class<?>[0]));
        assertTrue(session.isPassword());
    }

    @Test void keyboardOptionsRefreshAnOpenSessionAndPasswordTypeEnablesPrivacy() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("name@example.test"); field.requestNativeInput();
        field.keyboardType(Input.OnscreenKeyboardType.Email).autocorrect(false);
        assertEquals(Input.OnscreenKeyboardType.Email, adapter.session.getKeyboardType());
        assertFalse(adapter.session.isAutocorrectEnabled());
        assertEquals(2, adapter.configurationChanges);
        field.keyboardType(Input.OnscreenKeyboardType.Password);
        assertTrue(field.isPassword()); assertTrue(adapter.session.isPassword());
        UiTextArea area = new UiTextArea(ui).text("draft"); area.requestNativeInput(); area.autocorrect(false);
        assertTrue(adapter.session.isMultiline()); assertFalse(adapter.session.isAutocorrectEnabled());
    }

    @Test void compositionCommitsWithoutLosingTheDirectedSelectionAndStaleUpdatesAreIgnored() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("prefix "); field.requestNativeInput();
        UiTextInputAdapter.Session session = adapter.session;
        session.updateComposition("prefix ni", 9, 9, 7, 9);
        assertEquals("prefix ni", field.getText()); assertEquals(7, field.getComposingStart()); assertEquals(9, field.getComposingEnd());
        session.updateComposition("prefix 你", 8, 8, -1, -1);
        assertEquals("prefix 你", field.getText()); assertEquals(-1, field.getComposingStart());
        session.update("prefix 你", 1, 6);
        assertEquals(1, field.getCaretPosition()); assertEquals(6, field.model().getAnchor());
        field.setDisabled(true);
        session.updateComposition("stale", 5, 5, 0, 5);
        assertEquals("prefix 你", field.getText()); assertEquals(-1, field.getComposingStart());
    }

    @Test void multilineCompositionTracksRangesAndReadOnlyCancelsTheSession() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextArea area = new UiTextArea(ui).text("first\n"); area.requestNativeInput();
        UiTextInputAdapter.Session session = adapter.session;
        session.updateComposition("first\nni", 8, 8, 6, 8);
        assertEquals(6, area.getComposingStart()); assertEquals(8, area.getComposingEnd());
        area.readOnly(true); assertEquals(-1, area.getComposingStart());
        session.updateComposition("stale", 5, 5, 0, 5);
        assertEquals("first\nni", area.getText()); assertNull(adapter.session);
    }
    @Test void staleFieldNativeCallbacksCannotEditOrCloseTheNewSession() throws Exception {
        UiContext ui = context();
        RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("original");
        field.requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        old.closed();
        field.requestNativeInput(); UiTextInputAdapter.Session current = adapter.session;
        old.update("stale", 5, 5); old.submit(); old.cancel(); old.closed();
        assertEquals("original", field.getText()); assertSame(current, adapter.session);
        current.update("current", 7, 7);
        assertEquals("current", field.getText());
    }

    @Test void disablingOrMakingAFieldReadOnlyInvalidatesPendingNativeEdits() throws Exception {
        UiContext ui = context();
        RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("original");
        field.requestNativeInput(); UiTextInputAdapter.Session disabledSession = adapter.session;
        field.setDisabled(true); disabledSession.update("disabled", 8, 8);
        assertEquals("original", field.getText());
        field.setDisabled(false); field.requestNativeInput(); UiTextInputAdapter.Session readOnlySession = adapter.session;
        field.readOnly(true); readOnlySession.update("read only", 9, 9);
        assertEquals("original", field.getText());
    }

    @Test void staleAreaNativeCallbacksCannotEditOrCloseTheNewSession() throws Exception {
        UiContext ui = context();
        RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextArea area = new UiTextArea(ui).text("original");
        area.requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        old.closed(); area.requestNativeInput(); UiTextInputAdapter.Session current = adapter.session;
        old.update("stale", 5, 5); old.submit(); old.cancel(); old.closed();
        assertEquals("original", area.getText()); assertSame(current, adapter.session);
        current.update("current\ntext", 12, 12);
        assertEquals("current\ntext", area.getText());
    }

    @Test void disablingAnAreaInvalidatesPendingNativeEditsAndGestureCapture() throws Exception {
        UiContext ui = context();
        RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextArea area = new UiTextArea(ui).text("original");
        area.requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        area.setDisabled(true); old.update("disabled", 8, 8);
        assertEquals("original", area.getText());
        assertFalse(area.capturesPointerGesture(30, 20, Input.Buttons.LEFT, 15, 0));
    }

    @Test void secondTouchDoesNotRepositionAnActiveFieldSelection() throws Exception {
        UiTextField field = new UiTextField(context()).text("alpha beta gamma");
        touchDown(field, 18, 18, 0);
        int caret = field.getCaretPosition();
        touchDown(field, 170, 18, 1);
        assertEquals(caret, field.getCaretPosition());
    }

    @Test void secondTouchDoesNotRepositionAnActiveAreaSelection() throws Exception {
        UiTextArea area = new UiTextArea(context()).text("alpha\nbeta\ngamma");
        touchDown(area, 18, 177, 0);
        int caret = area.model().getCaret();
        touchDown(area, 60, 137, 1);
        assertEquals(caret, area.model().getCaret());
    }

    @Test void areaHandleDragKeepsItsRowAndMakesTheMovingEndTheActiveCaret() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text("alpha\nbeta\ngamma");
        area.model().setSelection(0, 5);
        // The handle is below the baseline. Mapping its raw finger y to a
        // character row used to jump into "beta" even without moving a pixel.
        touchDown(area, 44.5f, 162, 0);
        touchDragged(area, 44.5f, 162, 0);
        assertEquals("alpha", area.selectedText());
        assertEquals(5, area.model().getCaret());
        assertEquals(0, area.model().getAnchor());
    }

    @Test void fieldHandleDragRetainsFingerOffsetAndTheMovingCaret() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta");
        field.setSelection(0, 5);
        // A finger can land near, rather than exactly on, the visible knob.
        touchDown(field, 50.5f, 7, 0);
        touchDragged(field, 50.5f, 7, 0);
        assertEquals("alpha", field.selectedText());
        assertEquals(5, field.getCaretPosition());
    }

    @Test void areaCaretAndScrollRowsFollowTheCurrentFontScale() throws Exception {
        UiContext ui = context();
        UiTextArea area = new UiTextArea(ui).text("one\ntwo\nthree\nfour\nfive\nsix\nseven\neight");
        area.model().setCaret(4, false);
        float originalY = area.getCaretBounds().y;
        assertEquals(142, originalY, .001f);
        ui.fonts().setScaleMultiplier(1.6f);
        assertEquals(113.2f, area.getCaretBounds().y, .001f);
        assertEquals(28.8f, area.getCaretBounds().height, .001f);
        area.setScrollLine(100);
        assertEquals(3, area.getScrollLine(), .001f,
            "180 content pixels fit five scaled rows, leaving three scrollable rows");
    }

    @Test void fieldCaretAndPreferredHeightFollowTheCurrentFontScale() throws Exception {
        UiContext ui = context(); UiTextField field = new UiTextField(ui).text("scaled");
        assertEquals(18, field.getCaretBounds().height, .001f);
        ui.fonts().setScaleMultiplier(2);
        assertEquals(44, field.getPrefHeight(), .001f);
        field.setHeight(field.getPrefHeight());
        assertEquals(36, field.getCaretBounds().height, .001f);
    }

    @Test void wrappedAreaKeepsEveryGraphemeAndUsesContinuousMonospaceCaretWidths() throws Exception {
        UiTextArea area = new UiTextArea(context()).wrap(true).text("one two three four five six seven eight");
        area.setWidth(75);
        area.model().setCaret(area.getText().length(), false);
        assertTrue(area.getCaretBounds().y < 200);
        assertEquals("one two three four five six seven eight", area.getText());
    }

    @Test void assigningUnchangedFieldTextPreservesSelectionAndUndoHistory() throws Exception {
        UiTextField field = new UiTextField(context()).text("alpha");
        field.model().insert(" beta"); field.setSelection(0, 5);
        field.setText("alpha beta");
        assertEquals("alpha", field.selectedText());
        assertTrue(field.model().undo()); assertEquals("alpha", field.getText());
    }

    @Test void assigningUnchangedAreaTextPreservesSelectionAndUndoHistory() throws Exception {
        UiTextArea area = new UiTextArea(context()).text("alpha");
        area.model().insert("\nbeta"); area.model().setSelection(0, 5);
        area.setText("alpha\nbeta");
        assertEquals("alpha", area.selectedText());
        assertTrue(area.model().undo()); assertEquals("alpha", area.getText());
    }

    @Test void hidingAFieldInvalidatesItsPendingNativeSession() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextField field = new UiTextField(ui).text("original");
        field.requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        field.setVisible(false); old.update("hidden", 6, 6);
        assertNull(adapter.session); assertEquals("original", field.getText());
    }

    @Test void hidingAnAreaInvalidatesItsPendingNativeSession() throws Exception {
        UiContext ui = context(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextArea area = new UiTextArea(ui).text("original");
        area.requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        area.setVisible(false); old.update("hidden", 6, 6);
        assertNull(adapter.session); assertEquals("original", area.getText());
    }

    @Test void keyboardContextMenuUsesTheCaretWithoutChangingTheSelection() throws Exception {
        UiTextField field = new UiTextField(context()).text("alpha beta");
        field.setSelection(0, 5);
        int[] fieldIndex = {-1}; field.onContextMenu((position, index) -> fieldIndex[0] = index);
        keyDown(field, Input.Keys.MENU);
        assertEquals(5, fieldIndex[0]); assertEquals("alpha", field.selectedText());
        UiTextArea area = new UiTextArea(context()).text("alpha\nbeta");
        area.model().setSelection(0, 5);
        int[] areaIndex = {-1}; area.onContextMenu((position, index) -> areaIndex[0] = index);
        keyDown(area, Input.Keys.MENU);
        assertEquals(5, areaIndex[0]); assertEquals("alpha", area.selectedText());
    }

    @Test void touchAreaYieldsOnlyTheCurrentFramesUnconsumedDistanceAtItsEdge() throws Exception {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 30; i++) text.append("scrolling line\n");
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text(text.toString());
        area.setScrollLine(1000); float maximum = area.getScrollLine(); area.setScrollLine(maximum - 1);
        touchDown(area, 60, 75, 0); touchDragged(area, 60, 145, 0);
        assertEquals(maximum, area.getScrollLine(), .001f);
        assertFalse(area.capturesPointerGesture(60, 75, Input.Buttons.LEFT, 0, 70));
        com.badlogic.gdx.math.Vector2 remainder = new com.badlogic.gdx.math.Vector2();
        area.getUnconsumedPointerGestureDelta(60, 75, Input.Buttons.LEFT, 0, 70, remainder);
        assertEquals(50, remainder.y, .001f);
        assertEquals(0, remainder.x, .001f);
    }

    @Test void scrolledOutAreaEndpointsAreNeitherVisibleNorHittable() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH)
            .text("alpha\nbeta\ngamma\ndelta\nepsilon\nzeta\neta\ntheta\niota\nkappa\nlambda\nmu");
        area.model().setSelection(0, 10); area.setScrollLine(3);
        assertFalse(endpointVisible(area, 0)); assertFalse(endpointVisible(area, 10));
        com.badlogic.gdx.math.Vector2 start = (com.badlogic.gdx.math.Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, 0);
        com.badlogic.gdx.math.Vector2 end = (com.badlogic.gdx.math.Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, 10);
        assertEquals(0, invoke(area, "handleAt", new Class<?>[] {float.class, float.class}, start.x, start.y));
        assertEquals(0, invoke(area, "handleAt", new Class<?>[] {float.class, float.class}, end.x, end.y));
        area.setScrollLine(.5f);
        assertTrue(endpointVisible(area, 0), "A partially visible first rendered row retains its handle");
        area.setScrollLine(0);
        assertTrue(endpointVisible(area, 0)); assertTrue(endpointVisible(area, 10));
        assertFalse(endpointVisible(area, area.getText().length()), "Rows beneath the visible editor cannot paint a handle");
    }

    @Test void horizontalFieldScrollHidesAndExcludesTheOffscreenEndpoint() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH);
        field.setWidth(100); field.setText("alpha beta gamma delta epsilon"); field.selectAll();
        assertFalse(endpointVisible(field, 0)); assertTrue(endpointVisible(field, field.getText().length()));
        field.model().setCaret(0, false); float hiddenX = field.getCaretBounds().x; field.model().selectAll();
        assertEquals(0, invoke(field, "handleAt", new Class<?>[] {float.class, float.class}, hiddenX, 7f));
        field.setSelection(field.getText().length(), 0);
        assertTrue(endpointVisible(field, 0)); assertFalse(endpointVisible(field, field.getText().length()));
    }

    @Test void horizontalAreaScrollHidesItsOffscreenEndpoint() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH);
        area.setWidth(100); area.setText("alpha beta gamma delta epsilon"); area.selectAll();
        assertFalse(endpointVisible(area, 0)); assertTrue(endpointVisible(area, area.getText().length()));
        com.badlogic.gdx.math.Vector2 start = (com.badlogic.gdx.math.Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, 0);
        assertEquals(0, invoke(area, "handleAt", new Class<?>[] {float.class, float.class}, start.x, start.y));
    }

    @Test void holdingInsideAnExistingFieldSelectionRetainsBothEndpoints() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta gamma");
        field.setSelection(0, 10);
        touchDown(field, 28, 18, 0);
        assertEquals("alpha beta", field.selectedText(), "Touch down must not discard an existing selection");
        touchDragged(field, 29, 20, 0);
        expireLongPress(field); field.act(.01f);
        assertEquals("alpha beta", field.selectedText(), "A hold with finger jitter must not reselect just one word");
        touchUp(field, 29, 20, 0);
        assertEquals(0, field.model().getAnchor()); assertEquals(10, field.getCaretPosition());
    }

    @Test void tappingBlankSpaceAfterASelectedFieldCollapsesToTheActualTextEnd() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha");
        field.selectAll();
        touchDown(field, 180, 18, 0); touchUp(field, 180, 18, 0);
        assertFalse(field.hasSelection()); assertEquals(5, field.getCaretPosition());
        assertEquals(UiTouchSelection.INSERTION, invoke(field, "handleAt", new Class<?>[]{float.class, float.class}, field.getCaretBounds().x, 0f));
        assertEquals(Boolean.FALSE, getField(field, "pointerDownInsideSelection"));
    }

    @Test void aShortTapInsideSelectedTextCollapsesOnReleaseWhileThePressRetainsTheRange() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta");
        field.selectAll(); touchDown(field, 28, 18, 0);
        assertEquals("alpha beta", field.selectedText());
        touchUp(field, 28, 18, 0);
        assertFalse(field.hasSelection()); assertEquals(2, field.getCaretPosition());
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text("alpha\nbeta");
        area.selectAll(); touchDown(area, 28, 177, 0);
        assertTrue(area.hasSelection()); touchUp(area, 28, 177, 0);
        assertFalse(area.hasSelection()); assertEquals(2, area.model().getCaret());
    }

    @Test void blankSpaceInATextAreaIsNotTheClampedLastCharacterOfAnExistingSelection() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text("alpha\nbeta");
        area.selectAll();
        touchDown(area, 300, 157, 0); touchUp(area, 300, 157, 0);
        assertFalse(area.hasSelection()); assertEquals(10, area.model().getCaret());
        area.selectAll();
        touchDown(area, 28, 60, 0); touchUp(area, 28, 60, 0);
        assertFalse(area.hasSelection(), "Blank rows below the document cannot preserve the clamped last line's selection");
        area.selectAll();
        touchDown(area, 300, 177, 0); touchUp(area, 300, 177, 0);
        assertFalse(area.hasSelection()); assertEquals(5, area.model().getCaret());
    }

    @Test void holdingInsideAnExistingMultilineSelectionRetainsBothEndpoints() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text("alpha beta\nsecond line\nthird line");
        area.model().setSelection(0, 17);
        touchDown(area, 28, 177, 0); touchDragged(area, 29, 179, 0);
        assertEquals(0, area.model().getAnchor()); assertEquals(17, area.model().getCaret());
        expireLongPress(area); area.act(.01f); touchUp(area, 29, 179, 0);
        assertEquals("alpha beta\nsecond", area.selectedText());
    }

    @Test void fieldTouchPanScrollsWithoutCreatingAMouseStyleSelection() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH)
            .text("alpha beta gamma delta epsilon zeta");
        field.setWidth(100); field.setCaretPosition(0, false);
        touchDown(field, 42, 18, 0); touchDragged(field, 12, 18, 0); touchUp(field, 12, 18, 0);
        assertFalse(field.hasSelection());
        assertTrue(field.getCaretBounds().x < 42, "A horizontal swipe moves the content rather than extending a selection");
        assertEquals(0, invoke(field, "handleAt", new Class<?>[] {float.class, float.class}, field.getCaretBounds().x, 0f),
            "Finishing a pan must not expose an insertion handle");
    }

    @Test void verticalFieldMovementCancelsThePendingLongPress() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta");
        touchDown(field, 25, 18, 0); touchDragged(field, 25, 45, 0);
        expireLongPress(field); field.act(.01f);
        assertFalse(field.hasSelection(), "A vertical scroll gesture must not turn into a delayed word selection");
    }

    @Test void inputRepositionDuringKeyboardAnimationDoesNotBecomeFingerMovement() throws Exception {
        com.badlogic.gdx.scenes.scene2d.Group parent = new com.badlogic.gdx.scenes.scene2d.Group();
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH)
            .text("alpha beta gamma delta epsilon zeta");
        field.setWidth(100); field.setCaretPosition(0, false); parent.addActor(field);
        touchDown(field, 42, 18, 0); parent.setX(80);
        touchDragged(field, 40, 18, 0);
        assertEquals(0, ((Number)getField(field, "scroll")).floatValue(), .001f);
        assertEquals(Boolean.FALSE, getField(field, "longPressTriggered"), "Moving the parent must not cancel a pending hold");

        parent.clearChildren(); parent.setPosition(0, 0);
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH)
            .text("alpha\nbeta\ngamma\ndelta\nepsilon\nzeta\neta\ntheta\niota");
        area.setHeight(80); parent.addActor(area); area.model().setCaret(0, false); area.setScrollLine(0);
        touchDown(area, 40, 42, 0); touchDragged(area, 40, 62, 0);
        float before = area.getScrollLine(); parent.setY(80); area.act(.01f);
        touchDragged(area, 40, 67, 0);
        assertEquals(before + .25f, area.getScrollLine(), .001f, "Only the true 5-pixel gesture enters the multiline scroll distance");
    }

    @Test void tappingAFieldExposesAnInsertionHandleThatMovesOnlyTheCaret() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta");
        touchDown(field, 25, 18, 0); touchUp(field, 25, 18, 0);
        float x = field.getCaretBounds().x; int before = field.getCaretPosition();
        assertEquals(UiTouchSelection.INSERTION, invoke(field, "handleAt", new Class<?>[] {float.class, float.class}, x, 0f));
        touchDown(field, x, 0, 0); touchDragged(field, x + 13, 0, 0); touchUp(field, x + 13, 0, 0);
        assertTrue(field.getCaretPosition() > before); assertFalse(field.hasSelection());
    }

    @Test void tappingAnAreaExposesAnInsertionHandleThatKeepsItsRowOnGrab() throws Exception {
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text("alpha\nbeta");
        touchDown(area, 25, 177, 0); touchUp(area, 25, 177, 0);
        com.badlogic.gdx.math.Rectangle caret = area.getCaretBounds(); int before = area.model().getCaret();
        touchDown(area, caret.x, caret.y - 9, 0); touchDragged(area, caret.x, caret.y - 9, 0);
        assertEquals(before, area.model().getCaret()); assertFalse(area.hasSelection());
        touchDragged(area, caret.x + 13, caret.y - 29, 0);
        assertTrue(area.model().getCaret() >= 6); assertFalse(area.hasSelection());
    }

    @Test void stationaryFingerAtTheFieldEdgeContinuesSelectingOnAnimationFrames() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH)
            .text("alpha beta gamma delta epsilon zeta eta theta iota kappa");
        field.setWidth(100); field.setSelection(0, 5);
        float knobX = field.getCaretBounds().x + UiTouchSelection.DIAMETER * .5f;
        touchDown(field, knobX, 0, 0); touchDragged(field, 125, 0, 0);
        int initially = field.getCaretPosition();
        for (int i = 0; i < 10; i++) field.act(.05f);
        assertEquals(0, field.model().getAnchor());
        assertTrue(field.getCaretPosition() > initially, "No additional pointer move events are required for edge selection");
    }

    @Test void stationaryFingerAtTheAreaEdgeContinuesSelectingOnAnimationFrames() throws Exception {
        StringBuilder text = new StringBuilder(); for (int i = 0; i < 50; i++) text.append("alpha beta\n");
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.TOUCH).text(text.toString());
        area.setHeight(100); area.model().setSelection(0, 5); area.setScrollLine(0);
        com.badlogic.gdx.math.Vector2 handle = (com.badlogic.gdx.math.Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, 5);
        touchDown(area, handle.x, handle.y, 0); touchDragged(area, handle.x, -40, 0);
        int initially = area.model().getCaret();
        for (int i = 0; i < 10; i++) area.act(.05f);
        assertEquals(0, area.model().getAnchor()); assertTrue(area.getScrollLine() > 0);
        assertTrue(area.model().getCaret() > initially);
    }

    @Test void touchFieldHandsOffOnlyItsUnusedHorizontalPanDistance() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.TOUCH)
            .text("alpha beta gamma delta epsilon zeta eta theta");
        field.setWidth(100); field.selectAll();
        Field scroll = UiTextField.class.getDeclaredField("scroll"); scroll.setAccessible(true);
        float maximum = scroll.getFloat(field); scroll.setFloat(field, maximum - 10);
        touchDown(field, 60, 18, 0); touchDragged(field, 30, 18, 0);
        assertEquals(maximum, scroll.getFloat(field), .001f);
        assertFalse(field.capturesPointerGesture(60, 18, Input.Buttons.LEFT, -30, 0));
        com.badlogic.gdx.math.Vector2 remainder = new com.badlogic.gdx.math.Vector2();
        field.getUnconsumedPointerGestureDelta(60, 18, Input.Buttons.LEFT, -30, 0, remainder);
        assertEquals(-20, remainder.x, .001f); assertEquals(0, remainder.y, .001f);
    }

    @Test void mouseDragStillExtendsTextSelections() throws Exception {
        UiTextField field = new UiTextField(context()).interactionMode(UiTextField.InteractionMode.MOUSE).text("alpha beta gamma");
        touchDown(field, 12, 18, 0); touchDragged(field, 44.5f, 18, 0); touchUp(field, 44.5f, 18, 0);
        assertEquals("alpha", field.selectedText());
        UiTextArea area = new UiTextArea(context()).interactionMode(UiTextArea.InteractionMode.MOUSE).text("alpha\nbeta");
        touchDown(area, 12, 177, 0); touchDragged(area, 38, 157, 0); touchUp(area, 38, 157, 0);
        assertEquals("alpha\nbeta", area.selectedText());
    }

    private static void expireLongPress(Object actor) throws Exception {
        Field field = actor.getClass().getDeclaredField("pointerDownAt"); field.setAccessible(true);
        field.set(actor, com.badlogic.gdx.utils.TimeUtils.millis() - 700);
    }

    private static Object getField(Object actor, String name) throws Exception {
        Field field = actor.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(actor);
    }

    private static boolean endpointVisible(Object actor, int index) throws Exception {
        return (Boolean)invoke(actor, "selectionEndpointVisible", new Class<?>[] {int.class}, index);
    }
    private static Object invoke(Object actor, String name, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method method = actor.getClass().getDeclaredMethod(name, types); method.setAccessible(true);
        return method.invoke(actor, args);
    }

    private static void touchDown(com.badlogic.gdx.scenes.scene2d.Actor actor, float x, float y, int pointer) {
        Input previous = Gdx.input;
        Gdx.input = (Input)java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
            (proxy, method, args) -> method.getReturnType() == boolean.class ? false : null);
        try {
            InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchDown);
            event.setTouchFocus(false); // These isolated actors have no Stage; GL fixtures cover actual touch-focus registration.
            event.setStageX(x); event.setStageY(y); event.setPointer(pointer); event.setButton(Input.Buttons.LEFT);
            actor.fire(event);
        } finally { Gdx.input = previous; }
    }

    private static void touchDragged(com.badlogic.gdx.scenes.scene2d.Actor actor, float x, float y, int pointer) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchDragged);
        event.setStageX(x); event.setStageY(y); event.setPointer(pointer); event.setButton(Input.Buttons.LEFT);
        actor.fire(event);
    }

    private static void touchUp(com.badlogic.gdx.scenes.scene2d.Actor actor, float x, float y, int pointer) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchUp);
        event.setStageX(x); event.setStageY(y); event.setPointer(pointer); event.setButton(Input.Buttons.LEFT);
        actor.fire(event);
    }

    private static void keyDown(com.badlogic.gdx.scenes.scene2d.Actor actor, int keycode) {
        Input previous = Gdx.input;
        Gdx.input = (Input)java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
            (proxy, method, args) -> method.getReturnType() == boolean.class ? false : null);
        try {
            InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(keycode);
            actor.fire(event);
        } finally { Gdx.input = previous; }
    }

    private static UiContext context() throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field instance = unsafeClass.getDeclaredField("theUnsafe"); instance.setAccessible(true);
        UiContext ui = (UiContext)unsafeClass.getMethod("allocateInstance", Class.class).invoke(instance.get(null), UiContext.class);
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
        data.lineHeight = 32; data.capHeight = 24; data.spaceXadvance = 16; data.descent = -6;
        for (int c = 32; c < 127; c++) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = c;
            glyph.xadvance = glyph.width = 16; glyph.height = 24; data.setGlyph(c, glyph);
        }
        BitmapFont font = new BitmapFont(data, Array.with(new TextureRegion()), false) {
            @Override protected void load(BitmapFontData ignored) { }
        };
        Field fonts = UiContext.class.getDeclaredField("fonts"); fonts.setAccessible(true);
        fonts.set(ui, new UiFonts(font, font, font, 32, false));
        Field localization = UiContext.class.getDeclaredField("localization"); localization.setAccessible(true);
        localization.set(ui, new UiLocalization());
        return ui;
    }

    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session session;
        int configurationChanges;
        int keyboardShows;
        @Override public void open(Session value) { session = value; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { session = null; }
        @Override public void updateConfiguration(Object owner) { if (isOpenFor(owner)) configurationChanges++; }
        @Override public void showKeyboard(Object owner) { if (isOpenFor(owner)) keyboardShows++; }
    }
}
