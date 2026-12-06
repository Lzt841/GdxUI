package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiStateView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;

class UiDeckStateViewTest {
    private Files previousFiles;
    @BeforeEach void filesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)java.lang.reflect.Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No filesystem access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }
    @Test void keysAreUniqueInsertionOrderedAndSnapshotsStayImmutable() {
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()); Actor one = raw(60, 20), two = raw(90, 30);
        deck.add("one", one); java.util.List<String> old = deck.getKeys(); deck.add("two", two);
        assertEquals("one", deck.getActiveKey()); assertEquals(Arrays.asList("one", "two"), deck.getKeys());
        assertEquals(Collections.singletonList("one"), old); assertThrows(UnsupportedOperationException.class, old::clear);
        assertThrows(IllegalArgumentException.class, () -> deck.add("one", new Actor()));
        assertThrows(IllegalArgumentException.class, () -> deck.add("other", one));
        assertThrows(IllegalArgumentException.class, () -> deck.add(" ", new Actor()));
        assertThrows(IllegalArgumentException.class, () -> deck.show("unknown"));
        assertSame(two, deck.getPage("two")); assertNull(deck.getPage(null)); assertFalse(deck.removePage("missing"));
    }
    @Test void onlyTheActivePageActsDrawsHitsAndMeasures() {
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()); Counting one = new Counting(), two = new Counting();
        deck.add("one", one).add("two", two); deck.setSize(300, 120); deck.validate();
        deck.act(1); deck.draw(null, 1);
        assertEquals(1, one.acts); assertEquals(0, two.acts); assertEquals(1, one.draws); assertEquals(0, two.draws);
        assertEquals(0, two.prefCalls); assertSame(one, deck.hit(30, 30, true));
        assertTrue(deck.show("two")); deck.validate(); deck.act(1); deck.draw(null, 1);
        assertEquals(1, one.acts); assertEquals(1, two.acts); assertSame(two, deck.hit(30, 30, true));
        assertNull(deck.hit(-1, 2, true)); assertNull(deck.hit(20, 200, true));
    }
    @Test void visibilityAndTouchableRemainCallerOwnedAcrossEverySwitch() {
        Actor one = raw(100, 20), two = raw(200, 40); one.setTouchable(Touchable.disabled); two.setVisible(false);
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        deck.show("two"); deck.setSize(300, 200); deck.validate();
        assertFalse(two.isVisible()); assertEquals(0, deck.getPrefHeight()); assertNull(deck.hit(10, 10, true));
        deck.show("one"); assertTrue(one.isVisible()); assertEquals(Touchable.disabled, one.getTouchable());
        two.setVisible(true); deck.show("two"); assertTrue(two.isVisible()); assertEquals(40, deck.getPrefHeight(), .001f);
    }
    @Test void cancellationKeepsActiveStateAndDoesNotTouchFocusOrPointers() {
        Actor one = raw(80, 30), two = raw(100, 40); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(one); stage.setScrollFocus(one);
        int[] callbacks = {0}; deck.onChange(key -> callbacks[0]++);
        deck.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertEquals("two", deck.getActiveKey()); event.cancel(); } });
        assertFalse(deck.show("two")); assertEquals("one", deck.getActiveKey()); assertSame(one, stage.getKeyboardFocus());
        assertSame(one, stage.getScrollFocus()); assertEquals(0, stage.touchCancels); assertEquals(0, callbacks[0]);
    }
    @Test void outgoingKeyboardVetoRejectsSwitchWithoutHidingTheFocusedPage() {
        Actor one = raw(80, 30), two = raw(100, 40); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(one);
        one.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } });
        assertFalse(deck.show("two")); assertEquals("one", deck.getActiveKey()); assertSame(one, stage.getKeyboardFocus());
        assertEquals(0, stage.touchCancels); assertTrue(one.getParent().isVisible());
    }
    @Test void cancelledPreviewRestoresFocusEvenWhenTheListenerMovedItToTheIncomingPage() {
        Actor one = new Actor(), two = new Actor(); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(one); stage.setScrollFocus(one);
        deck.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            assertTrue(stage.setKeyboardFocus(two)); assertTrue(stage.setScrollFocus(two)); event.cancel();
        } });
        assertFalse(deck.show("two")); assertEquals("one", deck.getActiveKey());
        assertSame(one, stage.getKeyboardFocus()); assertSame(one, stage.getScrollFocus()); assertEquals(0, stage.touchCancels);
    }
    @Test void failedPreviewRestoresFocusAndReleasesItsGuardAfterAListenerMovedFocus() {
        Actor one = new Actor(), two = new Actor(); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(one); int[] calls = {0};
        deck.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (calls[0]++ == 0) { stage.setKeyboardFocus(two); throw new IllegalStateException("preview failure"); }
        } });
        assertThrows(RuntimeException.class, () -> deck.show("two")); assertEquals("one", deck.getActiveKey()); assertSame(one, stage.getKeyboardFocus());
        assertTrue(deck.show("two")); assertNull(stage.getKeyboardFocus());
    }
    @Test void callerHidingTheActiveGroupClearsDescendantFocusTouchesAndNativeSession() {
        UiContext ui = NoGlUiContext.create(); NativeAdapter adapter = new NativeAdapter(); ui.setTextInputAdapter(adapter);
        com.lzt841.gdxui.widget.UiTextField field = new com.lzt841.gdxui.widget.UiTextField(ui);
        Group page = new Group(); page.addActor(field);
        UiDeckLayout deck = new UiDeckLayout(ui).add("one", page); TestStage stage = TestStage.create(); stage.addActor(deck);
        stage.setKeyboardFocus(field); stage.setScrollFocus(field); field.requestNativeInput(); assertTrue(adapter.isOpenFor(field));
        page.setVisible(false); deck.act(0);
        assertNull(stage.getKeyboardFocus()); assertNull(stage.getScrollFocus()); assertTrue(stage.touchCancels >= 2);
        assertFalse(adapter.isOpenFor(field)); assertEquals(1, adapter.closes);
        assertFalse(stage.setKeyboardFocus(field)); assertFalse(page.isVisible());
    }
    @Test void hiddenIntermediateGroupAlsoRetiresItsFocusedDescendant() {
        Actor field = new Actor(); Group inner = new Group(), page = new Group(); inner.addActor(field); page.addActor(inner);
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", page); TestStage stage = TestStage.create(); stage.addActor(deck);
        stage.setKeyboardFocus(field); stage.setScrollFocus(field); inner.setVisible(false); deck.act(0);
        assertTrue(page.isVisible()); assertNull(stage.getKeyboardFocus()); assertNull(stage.getScrollFocus()); assertFalse(stage.setKeyboardFocus(field));
    }
    @Test void outgoingScrollVetoRestoresAnAlreadyClearedKeyboardFocus() {
        Actor one = raw(80, 30), two = raw(100, 40); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(one); stage.setScrollFocus(one);
        one.addListener(new FocusListener() { @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } });
        assertFalse(deck.show("two")); assertEquals("one", deck.getActiveKey());
        assertSame(one, stage.getKeyboardFocus()); assertSame(one, stage.getScrollFocus()); assertEquals(0, stage.touchCancels);
    }
    @Test void acceptedSwitchClearsOldFocusAndDescendantTouchesAndDoesNotAutoFocusTheNewPage() {
        Group one = new Group(); Actor child = new Actor(); one.addActor(child); Actor two = raw(100, 30);
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        TestStage stage = TestStage.create(); stage.addActor(deck); stage.setKeyboardFocus(child); stage.setScrollFocus(child);
        assertTrue(deck.show("two")); assertNull(stage.getKeyboardFocus()); assertNull(stage.getScrollFocus()); assertTrue(stage.touchCancels >= 3);
        assertTrue(one.isVisible()); assertFalse(one.getParent().isVisible());
        assertFalse(stage.setKeyboardFocus(child)); assertFalse(stage.setScrollFocus(child));
        assertTrue(stage.setKeyboardFocus(two));
    }
    @Test void directInputEventsCannotReachInactiveOrCallerHiddenPages() {
        int[] keys = {0}; Actor one = new Actor(); one.addListener(new InputListener() { @Override public boolean keyDown(InputEvent event, int code) { keys[0]++; return true; } });
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", new Actor()); deck.show("two");
        key(one, Input.Keys.A); assertEquals(0, keys[0]);
        deck.show("one"); key(one, Input.Keys.A); assertEquals(1, keys[0]);
        one.setVisible(false); key(one, Input.Keys.A); assertEquals(1, keys[0]);
    }
    @Test void noopsDoNotFireAndReentrancyFailureRestoresSelection() {
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", new Actor()).add("two", new Actor()); int[] count = {0};
        deck.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (count[0]++ == 0) deck.show("one"); } });
        assertFalse(deck.show("one")); assertEquals(0, count[0]);
        assertThrows(RuntimeException.class, () -> deck.show("two")); assertEquals("one", deck.getActiveKey());
        assertTrue(deck.show("two")); assertEquals(2, count[0]); assertFalse(deck.show("two"));
    }
    @Test void explicitActiveRemovalCanBeVetoedAndThenSelectsTheFirstSurvivor() {
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", new Actor()).add("two", new Actor()).add("three", new Actor());
        ChangeListener veto = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } };
        deck.addListener(veto); assertFalse(deck.removePage("one")); assertEquals(3, deck.getKeys().size());
        deck.removeListener(veto); assertTrue(deck.removePage("one")); assertEquals("two", deck.getActiveKey());
        assertTrue(deck.removePage("three")); assertEquals("two", deck.getActiveKey());
        assertTrue(deck.clearPages()); assertNull(deck.getActiveKey()); assertNull(deck.getActivePage()); assertTrue(deck.getKeys().isEmpty());
        assertFalse(deck.clearPages());
    }
    @Test void externalReparentPrunesItsKeyWithoutChangingActorVisibilityOrItsNewParent() {
        Actor one = new Actor(), two = new Actor(); UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create()).add("one", one).add("two", two);
        Group elsewhere = new Group(); elsewhere.addActor(one);
        assertEquals(Collections.singletonList("two"), deck.getKeys()); assertNull(deck.getActiveKey()); assertSame(elsewhere, one.getParent()); assertTrue(one.isVisible());
        deck.show("two"); two.remove(); assertTrue(deck.getKeys().isEmpty()); assertNull(deck.getActivePage());
    }
    @Test void widthDependentMeasurementsRawAuthoredSizeAndMetricsSettle() {
        UiContext ui = NoGlUiContext.create(); UiLabel wrapped = new UiLabel(ui, "A longer line of words that wraps with the assigned width", 13) {
            @Override public float getMinWidth() { return 0; }
        }.wrap(true);
        UiDeckLayout deck = new UiDeckLayout(ui).pad(5).add("text", wrapped).add("raw", raw(100, 40));
        deck.setWidth(140); float narrow = deck.getPrefHeight(); deck.setHeight(narrow); deck.validate();
        deck.setWidth(300); float wide = deck.getPrefHeight(); assertTrue(narrow > wide);
        deck.setHeight(wide); deck.validate(); stable(deck);
        deck.show("raw"); deck.setHeight(deck.getPrefHeight()); deck.validate(); assertEquals(110, deck.getPrefWidth(), .001f); stable(deck);
        deck.getPage("raw").setSize(120, 60); assertEquals(130, deck.getPrefWidth(), .001f); assertEquals(70, deck.getPrefHeight(), .001f);
        ui.metrics().setSpacingScale(2); assertEquals(140, deck.getPrefWidth(), .001f);
    }
    @Test void statePagesRetainContentAndOnlyOneOutwardStateEventIsFired() {
        Counting content = new Counting(); UiStateView view = new UiStateView(NoGlUiContext.create(), content); int[] changes = {0}, callbacks = {0};
        view.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (actor == view) changes[0]++; } });
        view.onChange(state -> callbacks[0]++); assertEquals(UiStateView.State.CONTENT, view.getState());
        assertTrue(view.setState(UiStateView.State.LOADING)); view.act(1); assertEquals(0, content.acts);
        assertTrue(view.setState(UiStateView.State.ERROR)); assertTrue(view.setState(UiStateView.State.CONTENT)); view.act(1);
        assertSame(content, view.getContent()); assertEquals(1, content.acts); assertEquals(3, changes[0]); assertEquals(3, callbacks[0]);
        assertFalse(view.setState(UiStateView.State.CONTENT)); assertEquals(3, changes[0]);
    }
    @Test void stateCancellationKeepsContentFocusAndDoesNotInvokeAcceptedCallback() {
        Actor content = new Actor(); UiStateView view = new UiStateView(NoGlUiContext.create(), content); TestStage stage = TestStage.create(); stage.addActor(view); stage.setKeyboardFocus(content);
        int[] calls = {0}; view.onChange(state -> calls[0]++);
        view.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (actor == view) event.cancel(); } });
        assertFalse(view.setState(UiStateView.State.ERROR)); assertEquals(UiStateView.State.CONTENT, view.getState());
        assertSame(content, stage.getKeyboardFocus()); assertEquals(0, calls[0]);
    }
    @Test void ancestorCaptureSeesOneStateTargetAndCanVetoWithoutAnInternalDeckEvent() {
        UiStateView view = new UiStateView(NoGlUiContext.create()); Group parent = new Group(); parent.addActor(view); int[] events = {0};
        parent.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent) { events[0]++; assertSame(view, event.getTarget()); event.cancel(); }
            return false;
        });
        assertFalse(view.setState(UiStateView.State.ERROR)); assertEquals(1, events[0]); assertEquals(UiStateView.State.CONTENT, view.getState());
    }
    @Test void defaultsFollowLiveLocaleWhileCustomTextRemainsCallerOwned() throws Exception {
        UiContext ui = NoGlUiContext.create(); UiStateView view = new UiStateView(ui).onRetry(() -> {});
        view.setWidth(200); view.state(UiStateView.State.ERROR); view.setHeight(view.getPrefHeight()); view.validate();
        Field loading = UiStateView.class.getDeclaredField("loadingLabel"), empty = UiStateView.class.getDeclaredField("empty"), failure = UiStateView.class.getDeclaredField("failure");
        loading.setAccessible(true); empty.setAccessible(true); failure.setAccessible(true);
        ui.setLocale(java.util.Locale.CHINESE); view.act(0);
        assertEquals(ui.tr("state.loading"), ((UiLabel)loading.get(view)).getText());
        assertEquals(ui.tr("state.empty.title"), ((com.lzt841.gdxui.widget.UiEmpty)empty.get(view)).getHeading());
        assertEquals(ui.tr("state.error.title"), ((com.lzt841.gdxui.widget.UiResult)failure.get(view)).getTitle());
        assertEquals(ui.tr("state.retry"), view.getRetryButton().getText());
        view.loadingText("Custom loading").emptyText("Custom empty", "Custom hint").errorText("Custom error", "Custom details").retryText("Custom retry");
        ui.setLocale(java.util.Locale.ENGLISH); view.act(0);
        assertEquals("Custom loading", ((UiLabel)loading.get(view)).getText());
        assertEquals("Custom empty", ((com.lzt841.gdxui.widget.UiEmpty)empty.get(view)).getHeading());
        assertEquals("Custom error", ((com.lzt841.gdxui.widget.UiResult)failure.get(view)).getTitle());
        assertEquals("Custom retry", view.getRetryButton().getText());
    }
    @Test void replacingContentHonorsOutgoingFocusVetoAndPrunesAnExternalReparent() {
        Actor one = new Actor(), two = new Actor(); UiStateView view = new UiStateView(NoGlUiContext.create(), one); TestStage stage = TestStage.create(); stage.addActor(view); stage.setKeyboardFocus(one);
        FocusListener veto = new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } };
        one.addListener(veto); view.setContent(two); assertSame(one, view.getContent()); assertSame(one, stage.getKeyboardFocus());
        one.removeListener(veto); view.setContent(two); assertSame(two, view.getContent()); assertNull(stage.getKeyboardFocus());
        Group elsewhere = new Group(); elsewhere.addActor(two); assertNull(view.getContent());
    }
    @Test void replacingStaleContentDoesNotClearFocusFromItsNewParentElsewhere() {
        Actor old = new Actor(); UiStateView view = new UiStateView(NoGlUiContext.create(), old); TestStage stage = TestStage.create(); stage.addActor(view);
        Group elsewhere = new Group(); stage.addActor(elsewhere); elsewhere.addActor(old); stage.setKeyboardFocus(old); stage.setScrollFocus(old);
        Actor replacement = new Actor(); view.setContent(replacement);
        assertSame(replacement, view.getContent()); assertSame(elsewhere, old.getParent());
        assertSame(old, stage.getKeyboardFocus()); assertSame(old, stage.getScrollFocus());
    }
    @Test void contentChangesDoNotTurnIntoStateChangeCallbacks() {
        Actor content = new Actor(); UiStateView view = new UiStateView(NoGlUiContext.create(), content); int[] calls = {0}; view.onChange(state -> calls[0]++);
        content.fire(new ChangeListener.ChangeEvent()); assertEquals(0, calls[0]); assertEquals(UiStateView.State.CONTENT, view.getState());
    }
    @Test void retryUsesActualUiButtonOnlyInErrorAndDoesNotRunAsyncWorkItself() {
        UiStateView view = new UiStateView(NoGlUiContext.create()); int[] retries = {0};
        assertFalse(view.getRetryButton().isVisible()); view.onRetry(() -> retries[0]++).retryText("Try again"); assertTrue(view.getRetryButton().isVisible());
        view.state(UiStateView.State.ERROR); activate(view.getRetryButton()); assertEquals(1, retries[0]); assertEquals(UiStateView.State.ERROR, view.getState());
        view.state(UiStateView.State.CONTENT); activate(view.getRetryButton()); assertEquals(1, retries[0]);
        view.onRetry(null); assertFalse(view.getRetryButton().isVisible());
    }
    @Test void everyStatusWrapsAtNarrowWidthsAndHonorsItsAdvertisedNaturalMinimum() {
        UiStateView view = new UiStateView(NoGlUiContext.create(), raw(100, 40))
            .loadingText("Loading a considerably longer description in a narrow window")
            .emptyText("Nothing to show", "A long empty-state explanation that wraps across multiple lines.")
            .errorText("Something went wrong", "A long failure explanation that remains readable on a small screen.")
            .onRetry(() -> {});
        for (UiStateView.State state : UiStateView.State.values()) {
            view.state(state); view.setWidth(180); float narrow = view.getPrefHeight(); view.setHeight(narrow); view.validate();
            assertTrue(Float.isFinite(narrow)); assertTrue(narrow >= view.getMinHeight() - .001f);
            if (state != UiStateView.State.CONTENT) assertEquals(narrow, view.getMinHeight(), .001f);
            view.setWidth(500); assertTrue(view.getPrefHeight() <= narrow + .001f, state.toString());
        }
    }
    @Test void deckRejectsCyclesNativeUnkeyedAdditionAndInvalidStates() {
        UiDeckLayout deck = new UiDeckLayout(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> deck.add("self", deck));
        assertThrows(UnsupportedOperationException.class, () -> deck.addActor(new Actor()));
        UiStateView view = new UiStateView(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> view.setState(null));
        assertThrows(IllegalArgumentException.class, () -> view.setContent(view));
    }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void stable(UiDeckLayout deck) {
        long measured = deck.getMeasurementCount(), placed = deck.getLayoutCount();
        for (int i = 0; i < 120; i++) { deck.act(1f / 60); deck.getPrefWidth(); deck.getPrefHeight(); deck.validate(); }
        assertEquals(measured, deck.getMeasurementCount()); assertEquals(placed, deck.getLayoutCount());
    }
    private static void key(Actor actor, int code) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(code); actor.fire(event); }
    private static void activate(Actor actor) {
        key(actor, Input.Keys.ENTER); InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyUp); event.setKeyCode(Input.Keys.ENTER); actor.fire(event);
    }
    private static final class Counting extends Widget {
        int acts, draws, prefCalls;
        @Override public void act(float delta) { acts++; }
        @Override public void draw(Batch batch, float alpha) { draws++; }
        @Override public float getPrefWidth() { prefCalls++; return 100; }
        @Override public float getPrefHeight() { prefCalls++; return 40; }
    }
    private static final class Root extends Group { void stage(Stage value) { setStage(value); } }
    private static final class NativeAdapter implements com.lzt841.gdxui.UiTextInputAdapter {
        Session session; int closes;
        @Override public void open(Session session) { this.session = session; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { Session old = session; session = null; if (old != null) { closes++; old.closed(); } }
    }
    /** Uses real Scene2D event propagation without constructing a GL-backed Stage. */
    private static final class TestStage extends Stage {
        Root root;
        Actor keyboard, scroll;
        int touchCancels;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> type = Class.forName("sun.misc.Unsafe"); Field singleton = type.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)type.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
                stage.root = new Root(); stage.root.stage(stage); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (focus(keyboard, actor, FocusListener.FocusEvent.Type.keyboard)) { keyboard = actor; return true; } return false; }
        @Override public boolean setScrollFocus(Actor actor) { if (focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) { scroll = actor; return true; } return false; }
        @Override public void cancelTouchFocus(Actor actor) { touchCancels++; }
        @Override protected void actorRemoved(Actor actor) { }
        private boolean focus(Actor previous, Actor next, FocusListener.FocusEvent.Type type) {
            if (previous == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (previous != null && previous.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(previous); if (next.fire(event)) return false; }
            return true;
        }
    }
}
