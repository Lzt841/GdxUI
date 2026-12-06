package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.utils.Clipboard;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiSearchAvatarTest {
    @Test void searchTypingAndProgrammaticUpdatesEmitOneGroupChangeAfterAcceptance() {
        UiSearchField input = search(); AtomicInteger events = new AtomicInteger(), callbacks = new AtomicInteger(), editorCallbacks = new AtomicInteger();
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            assertSame(input, event.getTarget()); events.incrementAndGet();
        }});
        input.onChange(text -> callbacks.incrementAndGet()); input.getField().onChange(text -> editorCallbacks.incrementAndGet());
        input.text("query").text("query");
        withInput(() -> typed(input.getField(), 'x'));
        assertEquals("queryx", input.getText()); assertEquals(2, events.get()); assertEquals(2, callbacks.get()); assertEquals(2, editorCallbacks.get());
    }

    @Test void cancelledClearPreservesTextCaretSelectionAndUndoHistory() {
        UiSearchField input = search().text("draft"); input.getField().model().insert(" changed"); input.getField().setSelection(9, 2);
        int anchor = input.getField().model().getAnchor(), caret = input.getField().getCaretPosition(); AtomicInteger callbacks = new AtomicInteger();
        input.onChange(text -> callbacks.incrementAndGet()); input.addListener(veto());
        assertFalse(input.clearText()); assertEquals("draft changed", input.getText());
        assertEquals(anchor, input.getField().model().getAnchor()); assertEquals(caret, input.getField().getCaretPosition());
        assertTrue(input.getField().model().undo()); assertEquals("draft", input.getText()); assertEquals(0, callbacks.get());
    }

    @Test void cancelledTypingAndProgrammaticChangeRestoreTheEditorValue() {
        UiSearchField input = search().text("kept"); input.getField().setSelection(4, 1); input.addListener(veto());
        withInput(() -> typed(input.getField(), 'x'));
        assertEquals("kept", input.getText()); assertEquals(4, input.getField().model().getAnchor()); assertEquals(1, input.getField().getCaretPosition());
        input.setText("rejected"); assertEquals("kept", input.getText());
    }

    @Test void clearAndSearchButtonsUseTheStandardButtonKeyboardLifecycle() {
        UiSearchField input = search().text(" raw query "); AtomicInteger searches = new AtomicInteger(), changes = new AtomicInteger();
        input.onSearch(text -> { assertEquals(" raw query ", text); searches.incrementAndGet(); }); input.onChange(text -> changes.incrementAndGet());
        activate(input.getSearchButton()); assertEquals(1, searches.get()); assertEquals(0, changes.get());
        activate(input.getClearButton()); assertEquals("", input.getText()); assertEquals(1, changes.get()); assertTrue(input.getClearButton().isDisabled());
        assertFalse(input.clearText());
    }

    @Test void heldEnterSearchesOnceAndKeyTypedEnterDoesNotSubmitAgain() {
        UiSearchField input = search().text("repeat"); AtomicInteger searches = new AtomicInteger(), submitObservers = new AtomicInteger();
        input.onSearch(text -> searches.incrementAndGet()); input.getField().onSubmit(submitObservers::incrementAndGet);
        key(input.getField(), Input.Keys.ENTER, true); key(input.getField(), Input.Keys.ENTER, true);
        withInput(() -> typed(input.getField(), '\n'));
        assertEquals(1, searches.get()); assertEquals(1, submitObservers.get());
        key(input.getField(), Input.Keys.ENTER, false); key(input.getField(), Input.Keys.ENTER, true); key(input.getField(), Input.Keys.ENTER, false);
        assertEquals(2, searches.get()); assertEquals("repeat", input.getText());
    }

    @Test void composingEnterAndClearAreSuppressedUntilTheNextPhysicalEnter() throws Exception {
        UiSearchField input = search().text("composing"); AtomicInteger searches = new AtomicInteger(); input.onSearch(text -> searches.incrementAndGet());
        Field composing = UiTextField.class.getDeclaredField("composingStart"); composing.setAccessible(true); composing.setInt(input.getField(), 0);
        assertFalse(input.search()); assertFalse(input.clearText()); key(input.getField(), Input.Keys.ENTER, true); assertEquals(0, searches.get());
        composing.setInt(input.getField(), -1); key(input.getField(), Input.Keys.ENTER, true); assertEquals(0, searches.get());
        key(input.getField(), Input.Keys.ENTER, false); key(input.getField(), Input.Keys.ENTER, true); assertEquals(1, searches.get());
    }

    @Test void disabledBlocksSearchAndClearWhileReadOnlyStillAllowsSearching() {
        UiSearchField input = search().text("initial"); AtomicInteger searches = new AtomicInteger(); input.onSearch(text -> searches.incrementAndGet());
        input.setDisabled(true); assertFalse(input.search()); assertFalse(input.clearText()); activate(input.getSearchButton());
        assertTrue(input.getField().isDisabled()); assertTrue(input.getClearButton().isDisabled()); assertTrue(input.getSearchButton().isDisabled());
        input.text("programmatic"); input.setDisabled(false); input.readOnly(true);
        withInput(() -> typed(input.getField(), 'x')); assertEquals("programmatic", input.getText()); assertFalse(input.clearText()); assertTrue(input.search());
        assertTrue(input.getClearButton().isDisabled()); assertFalse(input.getSearchButton().isDisabled()); assertEquals(1, searches.get());
    }

    @Test void reentrantChangeFailureRestoresClearSnapshotAndReleasesGuard() {
        UiSearchField input = search().text("before"); AtomicInteger attempts = new AtomicInteger();
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (attempts.getAndIncrement() == 0) input.text("nested");
        }});
        assertThrows(RuntimeException.class, input::clearText); assertEquals("before", input.getText());
        assertTrue(input.clearText()); assertEquals("", input.getText());
    }

    @Test void searchLayoutContainsAllChildrenEvenWhenForcedBelowItsAdvertisedMinimum() {
        UiSearchField input = search().searchText("Search products");
        for (float width : new float[]{320, 140, 64, 0}) {
            input.setSize(width, input.getPrefHeight()); input.validate();
            for (Actor child : input.getChildren()) {
                assertTrue(child.getX() >= -.001f && child.getWidth() >= 0);
                assertTrue(child.getRight() <= width + .001f); assertTrue(child.getY() >= -.001f);
            }
        }
        assertSame(input, input.getField().getParent()); assertEquals(Touchable.childrenOnly, input.getTouchable());
    }

    @Test void searchRetainsMeasurementsAcrossStableFramesAndRespondsToFontMetrics() {
        UiContext ui = NoGlUiContext.create(); UiSearchField input = new UiSearchField(ui, "Search");
        input.setSize(320, input.getPrefHeight()); input.validate(); long measures = input.getMeasurementCount(), layouts = input.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { input.act(1f / 60); input.getPrefHeight(); input.validate(); }
        assertEquals(measures, input.getMeasurementCount()); assertEquals(layouts, input.getLayoutCount());
        input.text("query"); input.validate(); assertEquals(measures, input.getMeasurementCount()); assertEquals(layouts, input.getLayoutCount());
        ui.fonts().setScaleMultiplier(2); ui.metrics().setSpacingScale(1.5f);
        input.setHeight(input.getPrefHeight()); input.validate(); assertTrue(input.getMeasurementCount() > measures); assertTrue(input.getHeight() > 36);
    }

    @Test void avatarGroupOwnsOriginalActorsAndLimitsOnlyRenderedAvatars() {
        UiContext ui = NoGlUiContext.create(); UiAvatar a = new UiAvatar(ui, "Alpha"), b = new UiAvatar(ui, "Beta"), c = new UiAvatar(ui, "Gamma");
        Group former = new Group(); former.addActor(a);
        UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(2).add(a).add(b).add(c);
        assertEquals(0, former.getChildren().size); assertSame(group, a.getParent()); assertSame(group, c.getParent());
        assertEquals(Arrays.asList(a, b, c), group.getAvatars()); assertEquals(2, group.getVisibleCount()); assertEquals(1, group.getOverflowCount());
        assertTrue(c.isVisible(), "Overflow does not overwrite the application's visible flag");
        assertEquals("+1", group.getOverflowButton().getText()); assertThrows(UnsupportedOperationException.class, () -> group.getAvatars().clear());
    }

    @Test void hiddenAvatarsAreExcludedAndNativeRemovalPermanentlyLeavesTheGroup() {
        UiContext ui = NoGlUiContext.create(); UiAvatar a = new UiAvatar(ui, "Alpha"), b = new UiAvatar(ui, "Beta"), c = new UiAvatar(ui, "Gamma");
        UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(1).add(a).add(b).add(c);
        a.setVisible(false); assertEquals(1, group.getVisibleCount()); assertEquals(1, group.getOverflowCount());
        assertEquals(3, group.getAvatars().size()); c.remove(); assertEquals(2, group.getAvatars().size()); assertEquals(0, group.getOverflowCount());
        a.setVisible(true); assertEquals(1, group.getOverflowCount()); assertNull(c.getParent());
        group.clearAvatars(); assertTrue(group.getAvatars().isEmpty()); assertEquals(0, group.getPrefWidth()); assertEquals(0, group.getPrefHeight());
    }

    @Test void avatarOverlapGeometryUsesOneSharedSizeAndPreservesContentIdentity() {
        UiContext ui = NoGlUiContext.create(); UiAvatar first = new UiAvatar(ui, "Alpha"), second = new UiAvatar(ui, "Beta");
        UiAvatarGroup group = new UiAvatarGroup(ui).size(40).overlap(10).add(first).add(second);
        group.setSize(group.getMinWidth(), group.getMinHeight()); group.validate();
        assertEquals(70, group.getPrefWidth(), .001f); assertEquals(40, first.getWidth(), .001f); assertEquals(30, second.getX(), .001f);
        assertEquals(group.getWidth(), second.getRight(), .001f);
        first.initials("A").tone(UiAvatar.Tone.SUCCESS); assertSame(first, group.getAvatars().get(0)); assertEquals("A", first.getInitials());
        group.add(first); assertEquals(2, group.getAvatars().size());
    }

    @Test void overflowActionUsesLatestCountAndCanBeActivatedByKeyboard() {
        UiContext ui = NoGlUiContext.create(); UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(1);
        for (int i = 0; i < 4; i++) group.add(new UiAvatar(ui, "User " + i));
        AtomicInteger received = new AtomicInteger(); group.onOverflow(received::set); group.getOverflowCount();
        activate(group.getOverflowButton()); assertEquals(3, received.get());
        group.remove(group.getAvatars().get(3)); activate(group.getOverflowButton()); assertEquals(2, received.get());
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate();
        UiButton counter = group.getOverflowButton(); counter.setVisible(false);
        assertNull(group.hit(counter.getX() + counter.getWidth() * .5f, counter.getHeight() * .5f, true));
        group.onOverflow(null); assertTrue(group.getOverflowButton().isDisabled());
    }

    @Test void overflowAvatarsDoNotParticipateInHitTestingAndNativeReorderChangesTheVisibleChoice() {
        UiContext ui = NoGlUiContext.create(); UiAvatar first = new UiAvatar(ui, "Alpha"), second = new UiAvatar(ui, "Beta");
        first.setTouchable(Touchable.enabled); second.setTouchable(Touchable.enabled);
        UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(1).add(first).add(second);
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate();
        assertSame(first, group.hit(4, group.getHeight() * .5f, true));
        second.toBack(); group.validate(); assertSame(second, group.hit(4, group.getHeight() * .5f, true));
        assertEquals(Arrays.asList(second, first), group.getAvatars());
    }

    @Test void avatarLayoutRetainsStableWorkAndMeasuresFontChangesForTheOverflowCounter() {
        UiContext ui = NoGlUiContext.create(); UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(1);
        for (int i = 0; i < 12; i++) group.add(new UiAvatar(ui, "User " + i));
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate(); long measures = group.getMeasurementCount(), layouts = group.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { group.act(1f / 60); group.getPrefWidth(); group.validate(); }
        assertEquals(measures, group.getMeasurementCount()); assertEquals(layouts, group.getLayoutCount());
        float original = group.getPrefWidth(); ui.fonts().setScaleMultiplier(2);
        assertTrue(group.getPrefWidth() > original); assertTrue(group.getMeasurementCount() > measures);
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate();
        assertTrue(group.getOverflowButton().getRight() <= group.getWidth() + .001f);
    }

    @Test void invalidAvatarSizesSpacingCountsAndForeignActorTypesAreRejectedAtomically() {
        UiAvatarGroup group = new UiAvatarGroup(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> group.size(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> group.size(19));
        assertThrows(IllegalArgumentException.class, () -> group.overlap(-1));
        assertThrows(IllegalArgumentException.class, () -> group.overlap(36));
        assertThrows(IllegalArgumentException.class, () -> group.maxVisible(0));
        assertThrows(IllegalArgumentException.class, () -> group.addActor(new Actor()));
        assertThrows(IllegalArgumentException.class, () -> group.add(null));
        assertEquals(36, group.getAvatarSize()); assertEquals(12, group.getOverlap()); assertEquals(5, group.getMaxVisible());
        assertThrows(IllegalArgumentException.class, () -> new UiAvatarGroup(null)); assertThrows(IllegalArgumentException.class, () -> new UiSearchField(null));
    }

    @Test void nativeClearChildrenRetainsOverflowAndAllowsTheSameGroupToBeReused() {
        UiContext ui = NoGlUiContext.create(); UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(1);
        UiButton original = group.getOverflowButton(); AtomicInteger overflow = new AtomicInteger(); group.onOverflow(overflow::set);
        group.add(new UiAvatar(ui, "Before A")).add(new UiAvatar(ui, "Before B"));
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate();
        group.clearChildren(); assertTrue(group.getAvatars().isEmpty()); assertSame(group, original.getParent()); assertEquals(0, group.getOverflowCount());
        group.add(new UiAvatar(ui, "After A")).add(new UiAvatar(ui, "After B")).add(new UiAvatar(ui, "After C"));
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); group.validate();
        assertSame(original, group.getOverflowButton()); assertTrue(original.isVisible()); assertEquals(2, group.getOverflowCount());
        activate(original); assertEquals(2, overflow.get());
        assertSame(original, group.hit(original.getX() + original.getWidth() * .5f, original.getHeight() * .5f, true));
    }

    @Test void addingNativeAvatarsInvalidatesAnAlreadyMeasuredAncestor() {
        UiContext ui = NoGlUiContext.create(); UiAvatarGroup group = new UiAvatarGroup(ui).add(new UiAvatar(ui, "One"));
        WidgetGroup root = new WidgetGroup(); root.addActor(group); root.setSize(400, 100);
        group.setSize(group.getPrefWidth(), group.getPrefHeight()); root.validate(); group.validate(); assertFalse(root.needsLayout());
        group.add(new UiAvatar(ui, "Two")); assertTrue(root.needsLayout());
        assertEquals(60, group.getPrefWidth(), .001f);
    }

    @Test void nativeSearchUpdateFailureRestoresDirectedSelectionUndoAndKeepsSessionUsable() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiSearchField input = new UiSearchField(ui).text("base"); input.getField().model().insert(" before"); input.getField().setSelection(9, 2);
        input.getField().requestNativeInput(); UiTextInputAdapter.Session session = adapter.session;
        AtomicInteger nativeFailures = new AtomicInteger();
        ChangeListener failure = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (nativeFailures.getAndIncrement() == 0) throw new IllegalStateException("Native observer failure");
        } };
        input.addListener(failure);
        assertThrows(RuntimeException.class, () -> session.update("after", 5, 5));
        assertEquals("base before", input.getText()); assertEquals(2, session.getCaretPosition()); assertEquals(9, session.getSelectionAnchor());
        assertEquals(-1, input.getField().getComposingStart()); assertTrue(adapter.isOpenFor(input.getField())); assertSame(session, adapter.session);
        assertTrue(input.getField().model().undo()); assertEquals("base", input.getText());
        assertTrue(input.getField().model().redo()); assertEquals("base before", input.getText());
        session.updateComposition("after", 3, 1, 0, 5);
        assertEquals("after", input.getText()); assertEquals(3, input.getField().getCaretPosition()); assertEquals(1, input.getField().model().getAnchor());
        assertEquals(0, input.getField().getComposingStart()); assertEquals(5, input.getField().getComposingEnd());
        session.update("done", 4, 4); assertEquals("done", input.getText()); assertEquals(-1, input.getField().getComposingStart());
    }

    @Test void publicClipboardEditFailuresRestoreQuerySelectionAndUndoAtTheSharedEditorBoundary() {
        Application previous = Gdx.app;
        Clipboard clipboard = new Clipboard() {
            String value = "replacement";
            @Override public String getContents() { return value; }
            @Override public void setContents(String value) { this.value = value; }
            @Override public boolean hasContents() { return value != null && !value.isEmpty(); }
        };
        Gdx.app = (Application)Proxy.newProxyInstance(Application.class.getClassLoader(), new Class<?>[]{Application.class},
            (proxy, method, args) -> method.getName().equals("getClipboard") ? clipboard : null);
        try {
            for (boolean cut : new boolean[]{false, true}) {
                UiSearchField input = search().text("alpha beta"); input.getField().model().insert("!"); input.getField().setSelection(8, 2);
                input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { throw new IllegalStateException("Clipboard observer failure"); } });
                if (cut) assertThrows(RuntimeException.class, () -> input.getField().cutSelection());
                else assertThrows(RuntimeException.class, () -> input.getField().pasteFromClipboard());
                assertEquals("alpha beta!", input.getText()); assertEquals(8, input.getField().model().getAnchor()); assertEquals(2, input.getField().getCaretPosition());
                assertTrue(input.getField().model().undo()); assertEquals("alpha beta", input.getText());
            }
        } finally { Gdx.app = previous; }
    }

    @Test void acceptedCallbackErrorsAlsoRestoreTheSearchEditorAndReleaseTheGuard() {
        UiSearchField input = search().text("before");
        input.onChange(text -> { throw new AssertionError("Accepted callback failure"); });
        assertThrows(AssertionError.class, () -> input.text("after")); assertEquals("before", input.getText());
        input.onChange(null); input.text("accepted"); assertEquals("accepted", input.getText());
    }

    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session session;
        @Override public void open(Session value) { session = value; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { session = null; }
    }

    private static UiSearchField search() { return new UiSearchField(NoGlUiContext.create(), "Search"); }
    private static ChangeListener veto() { return new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }; }
    private static void activate(Actor actor) { key(actor, Input.Keys.ENTER, true); key(actor, Input.Keys.ENTER, false); }
    private static void key(Actor actor, int code, boolean down) { InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(code); actor.fire(event); }
    private static void typed(Actor actor, char value) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyTyped); event.setCharacter(value); actor.fire(event); }
    private static void withInput(Runnable action) {
        Input previous = Gdx.input;
        Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class}, (proxy, method, args) -> {
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == long.class) return 0L;
            if (method.getReturnType() == float.class) return 0f;
            return null;
        });
        try { action.run(); } finally { Gdx.input = previous; }
    }
}
