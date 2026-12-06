package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiTagInputTest {
    private static UiTagInput input() { return new UiTagInput(NoGlUiContext.create(), "Add a tag"); }

    @Test void trimsAndDeduplicatesCaseSensitivelyWhilePreservingInsertionOrder() {
        UiTagInput input = input().tags(" alpha ", "", "beta", "alpha", "Alpha", "   ");
        assertEquals(Arrays.asList("alpha", "beta", "Alpha"), input.getTags());
        assertFalse(input.addTag(" alpha ")); assertFalse(input.addTag("   "));
        assertTrue(input.addTag("gamma")); assertTrue(input.removeTag(" beta "));
        assertEquals(Arrays.asList("alpha", "Alpha", "gamma"), input.getTags());
        assertFalse(input.removeTag("missing"));
    }

    @Test void invalidReplacementDoesNotPartiallyChangeState() {
        UiTagInput input = input().tags("kept");
        assertThrows(IllegalArgumentException.class, () -> input.tags("first", null));
        assertThrows(IllegalArgumentException.class, () -> input.setTags(null));
        assertThrows(IllegalArgumentException.class, () -> input.addTag("two\nlines"));
        assertThrows(IllegalArgumentException.class, () -> input.removeTag(null));
        assertEquals(Collections.singletonList("kept"), input.getTags());
    }

    @Test void immutableSnapshotsSurviveLaterChangesAndAcceptedCallbacksOnlyFireOnce() {
        UiTagInput input = input().tags("a");
        List<String> old = input.getTags(); int[] calls = {0}, events = {0};
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { events[0]++; } });
        input.onChange(values -> {
            calls[0]++; assertEquals(input.getTags(), values);
            assertThrows(UnsupportedOperationException.class, () -> values.add("x"));
        });
        assertTrue(input.addTag("b")); assertFalse(input.addTag("b"));
        assertFalse(input.setTags(Arrays.asList("a", "b")));
        assertEquals(Collections.singletonList("a"), old);
        assertThrows(UnsupportedOperationException.class, old::clear);
        assertEquals(1, calls[0]); assertEquals(1, events[0]);
    }

    @Test void draftTypingDoesNotEmitMembershipEvents() {
        UiTagInput input = input(); int[] membership = {0}, draft = {0};
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { membership[0]++; } });
        input.getField().onChange(text -> draft[0]++);
        input.setDraft("alpha");
        assertEquals(0, membership[0]); assertEquals(1, draft[0]);
        assertTrue(input.submitDraft());
        assertEquals(1, membership[0]); assertEquals(1, draft[0]); assertEquals("", input.getDraft());
    }

    @Test void successfulCommitTrimsTheDraftAndClearsItInTheSameEvent() {
        UiTagInput input = input(); input.setDraft("  alpha  ");
        input.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                assertEquals(Collections.singletonList("alpha"), input.getTags()); assertEquals("", input.getDraft());
            }
        });
        assertTrue(input.submitDraft()); assertEquals("", input.getDraft());
        input.setDraft("alpha"); assertFalse(input.submitDraft()); assertEquals("alpha", input.getDraft());
        input.setDraft("  "); assertFalse(input.submitDraft()); assertEquals("  ", input.getDraft());
    }

    @Test void cancellationRestoresTagsDraftSelectionAndUndoHistory() {
        UiTagInput input = input().tags("kept");
        input.setDraft("draft"); input.getField().model().insert(" changed");
        input.getField().setSelection(9, 2);
        int anchor = input.getField().model().getAnchor(), caret = input.getField().getCaretPosition();
        int[] calls = {0}; input.onChange(values -> calls[0]++);
        UiButton original = input.getTagButton("kept");
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        assertFalse(input.submitDraft());
        assertEquals(Collections.singletonList("kept"), input.getTags());
        assertEquals("draft changed", input.getDraft());
        assertEquals(anchor, input.getField().model().getAnchor()); assertEquals(caret, input.getField().getCaretPosition());
        assertTrue(input.getField().model().undo()); assertEquals("draft", input.getDraft());
        assertEquals(0, calls[0]); assertSame(original, input.getTagButton("kept"));
        assertFalse(input.clearTags()); assertSame(original, input.getTagButton("kept"));
    }

    @Test void listenerFailureAndReentrancyRollbackAndReleaseTheGuard() {
        UiTagInput input = input().tags("kept"); input.setDraft("draft"); int[] calls = {0};
        input.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { if (calls[0]++ == 0) input.addTag("nested"); }
        });
        RuntimeException failure = assertThrows(RuntimeException.class, input::submitDraft);
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals(Collections.singletonList("kept"), input.getTags()); assertEquals("draft", input.getDraft());
        assertTrue(input.submitDraft()); assertEquals(Arrays.asList("kept", "draft"), input.getTags());
    }

    @Test void limitRejectsOverflowAndPreservesDraftUntilCapacityIsAvailable() {
        UiTagInput input = input().maxTags(2).tags("one", "two"); input.setDraft("three");
        assertFalse(input.submitDraft()); assertFalse(input.addTag("three")); assertEquals("three", input.getDraft());
        assertThrows(IllegalArgumentException.class, () -> input.tags("a", "b", "c"));
        assertThrows(IllegalArgumentException.class, () -> input.maxTags(1));
        assertEquals(2, input.getMaxTags()); assertEquals(Arrays.asList("one", "two"), input.getTags());
        input.removeTag("one"); assertTrue(input.submitDraft()); assertEquals(Arrays.asList("two", "three"), input.getTags());
        input.maxTags(0); assertTrue(input.addTag("four"));
        assertThrows(IllegalArgumentException.class, () -> input.maxTags(-1));
    }

    @Test void disabledAndReadOnlyPreventUserCommitsButAllowApplicationValueUpdates() {
        UiTagInput input = input().tags("one"); input.setDraft("two"); input.setDisabled(true);
        assertTrue(input.getField().isDisabled()); assertTrue(input.getTagButton("one").isDisabled());
        assertFalse(input.submitDraft()); assertTrue(input.addTag("programmatic"));
        assertTrue(input.getTagButton("programmatic").isDisabled());
        input.setDisabled(false); input.readOnly(true);
        assertFalse(input.getField().isDisabled()); assertTrue(input.getField().isReadOnly()); assertFalse(input.submitDraft());
        assertTrue(input.getTagButton("one").isDisabled());
        input.readOnly(false); assertTrue(input.submitDraft()); assertEquals("", input.getDraft());
    }

    @Test void keyboardEnterCommitsBackspaceOnlyRemovesWhenEmptyAndTabIsAvailable() {
        withInput(() -> {
            UiTagInput input = input().tags("one", "two");
            input.setDraft("three"); assertTrue(key(input.getField(), Input.Keys.ENTER));
            assertEquals(Arrays.asList("one", "two", "three"), input.getTags());
            assertTrue(key(input.getField(), Input.Keys.BACKSPACE)); assertEquals(Arrays.asList("one", "two"), input.getTags());
            input.setDraft("x"); key(input.getField(), Input.Keys.BACKSPACE);
            assertEquals("", input.getDraft()); assertEquals(Arrays.asList("one", "two"), input.getTags());
            assertFalse(key(input.getField(), Input.Keys.TAB));
            input.readOnly(true); key(input.getField(), Input.Keys.BACKSPACE); assertEquals(2, input.getTags().size());
        });
    }

    @Test void compositionIsNotSubmittedOrRemovedAsAnEmptyBackspace() throws Exception {
        UiTagInput input = input().tags("one"); input.setDraft("pending");
        java.lang.reflect.Field composing = UiTextField.class.getDeclaredField("composingStart"); composing.setAccessible(true);
        composing.setInt(input.getField(), 0);
        withInput(() -> key(input.getField(), Input.Keys.ENTER));
        assertEquals(Collections.singletonList("one"), input.getTags()); assertEquals("pending", input.getDraft());
        input.getField().model().setText("");
        withInput(() -> key(input.getField(), Input.Keys.BACKSPACE));
        assertEquals(Collections.singletonList("one"), input.getTags());
    }

    @Test void actualSharedButtonRemovesItsTagAndUnchangedButtonsRemainAttached() {
        UiTagInput input = input().tags("one", "two"); UiButton one = input.getTagButton("one");
        Actor editor = input.getField();
        withInput(() -> {
            key(input.getTagButton("two"), Input.Keys.ENTER);
            InputEvent release = new InputEvent(); release.setType(InputEvent.Type.keyUp); release.setKeyCode(Input.Keys.ENTER);
            input.getTagButton("two").fire(release);
        });
        assertEquals(Collections.singletonList("one"), input.getTags()); assertSame(one, input.getTagButton("one"));
        assertSame(input, editor.getParent()); assertNull(input.getTagButton("missing"));
    }

    @Test void narrowWrappingContainsMixedLongCaptionsAndKeepsEditorOnAUsableRow() {
        UiTagInput input = input().tags("Long 中文 😀 caption repeated repeated repeated", "short", "another");
        input.setWidth(160); input.setHeight(input.getPrefHeight()); input.validate();
        assertTrue(input.getRowCount() >= 3);
        assertEquals(input.getPrefHeight(), input.getMinHeight(), .001f,
            "A parent honoring the minimum must preserve every wrapped tag row and the editor");
        for (Actor child : input.getChildren()) {
            assertTrue(child.getX() >= 0); assertTrue(child.getY() >= -.001f);
            assertTrue(child.getX() + child.getWidth() <= input.getWidth() + .001f);
            assertTrue(child.getY() + child.getHeight() <= input.getHeight() + .001f);
        }
        assertTrue(input.getTagButton(input.getTags().get(0)) instanceof UiButton);
        assertTrue(input.getField().getWidth() >= 120);
        assertEquals(Touchable.childrenOnly, input.getTouchable());
    }

    @Test void stableFramesAndDraftEditsRetainCompletedMeasurementsAndPlacements() {
        UiTagInput input = input().tags("one", "two", "three");
        input.setWidth(320); input.setHeight(input.getPrefHeight()); input.validate();
        long measurements = input.getMeasurementCount(), layouts = input.getLayoutCount();
        for (int i = 0; i < 120; i++) { input.act(1f / 60); input.getPrefWidth(); input.getPrefHeight(); input.validate(); }
        assertEquals(measurements, input.getMeasurementCount()); assertEquals(layouts, input.getLayoutCount());
        input.setDraft("Draft scrolls within its existing field"); input.validate();
        assertEquals(measurements, input.getMeasurementCount()); assertEquals(layouts, input.getLayoutCount());
        input.addTag("four"); input.setHeight(input.getPrefHeight()); input.validate();
        assertTrue(input.getMeasurementCount() > measurements); assertTrue(input.getLayoutCount() > layouts);
    }

    @Test void fontSpacingAndWidthChangesInvalidateOnlyUntilTheySettle() {
        UiContext ui = NoGlUiContext.create(); UiTagInput input = new UiTagInput(ui).tags("one", "two");
        input.setWidth(300); input.setHeight(input.getPrefHeight()); input.validate(); long before = input.getMeasurementCount();
        ui.fonts().setScaleMultiplier(1.6f); ui.metrics().setSpacingScale(1.4f); ui.metrics().setPaddingScale(1.2f);
        input.setHeight(input.getPrefHeight()); input.validate();
        assertTrue(input.getMeasurementCount() > before); assertTrue(input.getField().getHeight() > 36);
        assertTrue(input.getTagButton("one").getHeight() > 36);
        before = input.getMeasurementCount(); input.validate(); assertEquals(before, input.getMeasurementCount());
        input.setWidth(140); input.setHeight(input.getPrefHeight()); input.validate(); assertTrue(input.getMeasurementCount() > before);
    }

    @Test void validationStyleAndSpacingArgumentsAreExplicit() {
        UiTagInput input = input().error(true).placeholder("Tags").gap(8).pad(4).inputMinWidth(100);
        assertTrue(input.hasError()); assertFalse(input.error(false).hasError());
        assertThrows(IllegalArgumentException.class, () -> input.gap(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> input.pad(-1));
        assertThrows(IllegalArgumentException.class, () -> input.inputMinWidth(0));
        assertThrows(IllegalArgumentException.class, () -> new UiTagInput(null));
    }

    private static boolean key(Actor actor, int keycode) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(keycode);
        actor.fire(event); return event.isHandled();
    }
    private static void withInput(Runnable action) {
        Input previous = Gdx.input;
        Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class}, (proxy, method, args) -> {
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == long.class) return 0L;
            if (method.getReturnType() == float.class) return 0f;
            return null;
        });
        try { action.run(); } finally { Gdx.input = previous; }
    }
}
