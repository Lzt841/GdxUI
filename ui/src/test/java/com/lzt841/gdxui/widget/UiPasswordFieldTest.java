package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Clipboard;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiPasswordFieldTest {
    @Test void startsMaskedAndRevealKeepsSecureModeAndDirectedSelection() throws Exception {
        UiPasswordField input = password().text("a👩‍💻b");
        assertFalse(input.isRevealed()); assertTrue(input.getField().isPassword());
        assertEquals(Input.OnscreenKeyboardType.Password, input.getField().getKeyboardType());
        assertEquals("***", displayed(input));
        input.getField().model().insert("!"); input.getField().setSelection(input.getText().length(), 1);
        int caret = input.getField().getCaretPosition(), anchor = input.getField().model().getAnchor();
        assertTrue(input.setRevealed(true)); assertEquals(input.getText(), displayed(input));
        assertTrue(input.getField().isPassword()); assertFalse(input.getField().isAutocorrectEnabled());
        assertEquals(caret, input.getField().getCaretPosition()); assertEquals(anchor, input.getField().model().getAnchor());
        assertTrue(input.getField().model().undo()); assertEquals("a👩‍💻b", input.getText());
        assertFalse(input.setRevealed(true)); assertTrue(input.toggleReveal()); assertFalse(input.isRevealed());
    }

    @Test void oneCompositeValueEventReachesAncestorCaptureAndAcceptedObserversOnce() {
        UiPasswordField input = password(); Group parent = new Group(); parent.addActor(input);
        AtomicInteger captured = new AtomicInteger(), changes = new AtomicInteger(), observer = new AtomicInteger();
        parent.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent) { assertSame(input, event.getTarget()); captured.incrementAndGet(); }
            return false;
        });
        input.onChange(text -> changes.incrementAndGet()); input.getField().onChange(text -> observer.incrementAndGet());
        input.text("initial").text("initial"); withInput(() -> typed(input.getField(), 'x'));
        assertEquals("initialx", input.getText()); assertEquals(2, captured.get());
        assertEquals(2, changes.get()); assertEquals(2, observer.get());
        input.toggleReveal(); assertEquals(2, changes.get()); assertEquals(2, captured.get());
    }

    @Test void vetoRestoresTypingProgrammaticTextSelectionAndUndo() {
        UiPasswordField input = password().text("base"); input.getField().model().insert(" kept"); input.getField().setSelection(8, 2);
        AtomicInteger changes = new AtomicInteger(); input.onChange(text -> changes.incrementAndGet()); input.addListener(veto());
        withInput(() -> typed(input.getField(), 'x')); assertEquals("base kept", input.getText());
        input.setText("rejected"); assertEquals("base kept", input.getText());
        assertEquals(8, input.getField().model().getAnchor()); assertEquals(2, input.getField().getCaretPosition());
        assertEquals(0, changes.get()); assertTrue(input.getField().model().undo()); assertEquals("base", input.getText());
    }

    @Test void eventAndAcceptedCallbackFailuresRestoreValueAndReleaseMutationGuard() {
        UiPasswordField input = password().text("before"); AtomicInteger attempts = new AtomicInteger();
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (attempts.getAndIncrement() == 0) input.text("nested");
        }});
        RuntimeException eventFailure = assertThrows(RuntimeException.class, () -> input.text("after"));
        assertInstanceOf(IllegalStateException.class, eventFailure.getCause()); assertEquals("before", input.getText());
        AssertionError observerFailure = new AssertionError("observer"); input.onChange(text -> { throw observerFailure; });
        assertSame(observerFailure, assertThrows(AssertionError.class, () -> input.text("after"))); assertEquals("before", input.getText());
        input.onChange(null); input.text("accepted"); assertEquals("accepted", input.getText());
    }

    @Test void ancestorVetoSeesOnlyTheCompositeAndPreservesItsSecret() {
        UiPasswordField input = password().text("kept"); Group parent = new Group(); parent.addActor(input); AtomicInteger events = new AtomicInteger();
        parent.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent) { events.incrementAndGet(); assertSame(input, event.getTarget()); event.cancel(); }
            return false;
        });
        input.text("rejected"); assertEquals("kept", input.getText()); assertEquals(1, events.get());
    }

    @Test void standardButtonSupportsKeyboardRevealWithoutChangingPasswordOrCaret() {
        UiPasswordField input = password().text("secret"); input.getField().setSelection(5, 1);
        activate(input.getRevealButton()); assertTrue(input.isRevealed());
        assertTrue(input.getField().isPassword()); assertEquals(1, input.getField().getCaretPosition());
        assertEquals(5, input.getField().model().getAnchor()); activate(input.getRevealButton()); assertFalse(input.isRevealed());
    }

    @Test void revealCannotBypassPasswordModeEvenViaEditorAccessor() {
        UiPasswordField input = password();
        assertThrows(IllegalArgumentException.class, () -> input.getField().password(false));
        input.getField().passwordVisible(true); assertTrue(input.isRevealed());
        input.setDisabled(true); input.getField().passwordVisible(true); assertFalse(input.isRevealed());
    }

    @Test void copyingAndCuttingAreBlockedEvenWhileRevealed() {
        Application previous = Gdx.app; final String[] clipboard = {"unrelated"};
        Clipboard bridge = new Clipboard() {
            @Override public String getContents() { return clipboard[0]; }
            @Override public void setContents(String value) { clipboard[0] = value; }
            @Override public boolean hasContents() { return true; }
        };
        Gdx.app = (Application)Proxy.newProxyInstance(Application.class.getClassLoader(), new Class<?>[]{Application.class},
            (proxy, method, args) -> method.getName().equals("getClipboard") ? bridge : null);
        try {
            UiPasswordField input = password().text("secret").revealed(true); input.getField().selectAll();
            input.getField().copySelection(); input.getField().cutSelection();
            assertEquals("unrelated", clipboard[0]); assertEquals("secret", input.getText());
        } finally { Gdx.app = previous; }
    }

    @Test void disabledMasksAndBlocksActionsButReadOnlyAllowsRevealAndProgrammaticText() {
        UiPasswordField input = password().text("secret").revealed(true); AtomicInteger submissions = new AtomicInteger(); input.onSubmit(submissions::incrementAndGet);
        input.setDisabled(true); assertFalse(input.isRevealed()); assertTrue(input.getField().isDisabled()); assertTrue(input.getRevealButton().isDisabled());
        assertFalse(input.toggleReveal()); assertFalse(input.submit()); activate(input.getRevealButton()); assertFalse(input.isRevealed());
        input.text("programmatic"); input.setDisabled(false); input.readOnly(true);
        withInput(() -> typed(input.getField(), 'x')); assertEquals("programmatic", input.getText());
        activate(input.getRevealButton()); assertTrue(input.isRevealed()); assertTrue(input.getField().isReadOnly());
        assertTrue(input.submit()); assertEquals(1, submissions.get());
    }

    @Test void movingFocusWithinCompositeKeepsRevealAndLeavingMasksImmediately() {
        UiPasswordField input = password().text("secret"); TestStage stage = TestStage.create(); stage.addActor(input);
        Actor elsewhere = new Actor(); stage.addActor(elsewhere);
        stage.setKeyboardFocus(input.getField()); input.revealed(true);
        stage.setKeyboardFocus(input.getRevealButton()); assertTrue(input.isRevealed());
        stage.setKeyboardFocus(input.getField()); assertTrue(input.isRevealed());
        stage.setKeyboardFocus(elsewhere); assertFalse(input.isRevealed()); assertEquals("secret", input.getText());
    }

    @Test void hideDetachAndHiddenAncestorMaskWithoutChangingTheValue() {
        UiPasswordField input = password().text("secret").revealed(true);
        input.setVisible(false); assertFalse(input.isRevealed()); assertFalse(input.setRevealed(true));
        input.setVisible(true); Group parent = new Group(); parent.addActor(input); input.revealed(true);
        parent.setVisible(false); input.act(0); assertFalse(input.isRevealed()); assertFalse(input.setRevealed(true));
        parent.setVisible(true); TestStage stage = TestStage.create(); stage.addActor(parent); input.revealed(true); input.remove();
        assertFalse(input.isRevealed()); assertEquals("secret", input.getText());
    }

    @Test void heldEnterSubmitsOnceAndCompositionCannotSubmitPrematurely() throws Exception {
        UiPasswordField input = password().text("secret"); AtomicInteger submissions = new AtomicInteger(), observers = new AtomicInteger();
        input.onSubmit(submissions::incrementAndGet); input.getField().onSubmit(observers::incrementAndGet);
        key(input.getField(), Input.Keys.ENTER, true); key(input.getField(), Input.Keys.ENTER, true);
        withInput(() -> typed(input.getField(), '\n')); assertEquals(1, submissions.get()); assertEquals(1, observers.get());
        key(input.getField(), Input.Keys.ENTER, false);
        Field composition = UiTextField.class.getDeclaredField("composingStart"); composition.setAccessible(true); composition.setInt(input.getField(), 0);
        key(input.getField(), Input.Keys.ENTER, true); assertEquals(1, submissions.get());
        composition.setInt(input.getField(), -1); key(input.getField(), Input.Keys.ENTER, true); assertEquals(1, submissions.get());
        key(input.getField(), Input.Keys.ENTER, false); key(input.getField(), Input.Keys.ENTER, true); assertEquals(2, submissions.get());
    }

    @Test void nativeRevealUpdatesConfigurationInPlaceAndKeepsSecureSessionAndComposition() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiPasswordField input = new UiPasswordField(ui).text("ni"); input.getField().requestNativeInput(); UiTextInputAdapter.Session session = adapter.session;
        session.updateComposition("ni", 2, 1, 0, 2); input.revealed(true);
        assertSame(session, adapter.session); assertEquals(1, adapter.configurations); assertTrue(session.isPassword()); assertTrue(session.isPasswordVisible());
        assertFalse(session.isAutocorrectEnabled()); assertEquals(2, session.getCaretPosition()); assertEquals(1, session.getSelectionAnchor());
        assertEquals(0, input.getField().getComposingStart()); assertEquals(2, input.getField().getComposingEnd());
        input.revealed(false); assertEquals(2, adapter.configurations); assertFalse(session.isPasswordVisible()); assertTrue(session.isPassword());
    }

    @Test void missingAdapterNeverFallsBackToGenericTextDialogAndScene2dEditingStillWorks() {
        UiContext ui = NoGlUiContext.create(); ui.setTextInputAdapter(null); AtomicInteger dialogs = new AtomicInteger(); Input previous = Gdx.input;
        Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class}, (proxy, method, args) -> {
            if (method.getName().equals("getTextInput")) dialogs.incrementAndGet();
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == long.class) return 0L;
            if (method.getReturnType() == float.class) return 0f;
            return null;
        });
        try {
            UiPasswordField input = new UiPasswordField(ui).text("secret"); input.getField().requestNativeInput();
            input.revealed(true); input.getField().requestNativeInput(); typed(input.getField(), 'x');
            assertEquals(0, dialogs.get()); assertEquals("secretx", input.getText()); assertTrue(input.getField().isPassword());
        } finally { Gdx.input = previous; }
    }

    @Test void disabledReadOnlyAndHiddenPasswordsDoNotOpenAnInstalledNativeAdapter() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiPasswordField input = new UiPasswordField(ui); input.setDisabled(true); input.getField().requestNativeInput(); assertNull(adapter.session);
        input.setDisabled(false); input.readOnly(true); input.getField().requestNativeInput(); assertNull(adapter.session);
        input.readOnly(false); input.setVisible(false); input.getField().requestNativeInput(); assertNull(adapter.session);
        input.setVisible(true); Group parent = new Group(); parent.addActor(input); parent.setVisible(false);
        input.getField().requestNativeInput(); assertNull(adapter.session);
        parent.setVisible(true); input.getField().requestNativeInput(); assertNotNull(adapter.session); assertTrue(adapter.session.isPassword());
    }

    @Test void nativeEventFailurePreservesValueSelectionAndUndo() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiPasswordField input = new UiPasswordField(ui).text("base"); input.getField().model().insert(" kept"); input.getField().setSelection(8, 2);
        input.getField().requestNativeInput(); UiTextInputAdapter.Session session = adapter.session;
        input.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { throw new IllegalStateException("failure"); } });
        assertThrows(RuntimeException.class, () -> session.update("replacement", 11, 11)); assertEquals("base kept", input.getText());
        assertEquals(8, session.getSelectionAnchor()); assertEquals(2, session.getCaretPosition()); assertSame(session, adapter.session);
        assertTrue(input.getField().model().undo()); assertEquals("base", input.getText());
    }

    @Test void geometryStaysContainedAtTinySizesAndEditorWidthDoesNotJumpOnReveal() {
        UiPasswordField input = password();
        for (float width : new float[]{320, 120, 20, 0}) {
            input.setSize(width, input.getPrefHeight()); input.validate(); float editor = input.getField().getWidth();
            input.toggleReveal(); input.validate(); assertEquals(editor, input.getField().getWidth(), .001f);
            for (Actor child : input.getChildren()) {
                assertTrue(child.getX() >= 0); assertTrue(child.getWidth() >= 0); assertTrue(child.getRight() <= width + .001f);
            }
        }
    }

    @Test void staticFramesReuseGeometryWhileLocaleAndFontChangesRefreshCaptionsAndHeight() {
        UiContext ui = NoGlUiContext.create(); UiPasswordField input = new UiPasswordField(ui);
        input.setSize(320, input.getPrefHeight()); input.validate(); long measured = input.getMeasurementCount(), layouts = input.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { input.act(1f / 60); input.getPrefHeight(); input.validate(); }
        assertEquals(measured, input.getMeasurementCount()); assertEquals(layouts, input.getLayoutCount());
        input.text("value"); input.validate(); assertEquals(measured, input.getMeasurementCount());
        ui.setLocale(Locale.CHINESE); input.act(0); assertEquals(ui.tr("password.show"), input.getRevealButton().getText());
        input.revealed(true); assertEquals(ui.tr("password.hide"), input.getRevealButton().getText());
        ui.fonts().setScaleMultiplier(2); input.setHeight(input.getPrefHeight()); input.validate();
        assertTrue(input.getMeasurementCount() > measured); assertTrue(input.getHeight() > 36);
    }

    @Test void constructorRejectsMissingContextAndNullTextHasUsualEmptySemantics() {
        assertThrows(IllegalArgumentException.class, () -> new UiPasswordField(null));
        UiPasswordField input = password().text("value"); input.text(null).placeholder(null); assertEquals("", input.getText());
    }

    private static UiPasswordField password() { return new UiPasswordField(NoGlUiContext.create(), "Password"); }
    private static String displayed(UiPasswordField input) throws Exception {
        Method method = UiTextField.class.getDeclaredMethod("displayText"); method.setAccessible(true); return (String)method.invoke(input.getField());
    }
    private static ChangeListener veto() { return new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }; }
    private static void activate(Actor actor) { key(actor, Input.Keys.ENTER, true); key(actor, Input.Keys.ENTER, false); }
    private static void key(Actor actor, int code, boolean down) {
        InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(code); actor.fire(event);
    }
    private static void typed(Actor actor, char value) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyTyped); event.setCharacter(value); actor.fire(event);
    }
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
    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session session; int configurations;
        @Override public void open(Session value) { session = value; }
        @Override public void updateConfiguration(Object owner) { assertSame(session.getOwner(), owner); configurations++; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { session = null; }
    }
    private static final class Root extends Group { void stage(Stage stage) { setStage(stage); } }
    private static final class TestStage extends Stage {
        Root root; Actor keyboard;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
                stage.root = new Root(); stage.root.stage(stage); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return null; }
        @Override public Group getRoot() { return root; }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) { if (keyboard == actor || keyboard != null && keyboard.isDescendantOf(actor)) setKeyboardFocus(null); }
        @Override public boolean setKeyboardFocus(Actor next) {
            if (keyboard == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(FocusListener.FocusEvent.Type.keyboard);
            event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (keyboard != null && keyboard.fire(event)) return false;
            if (next != null) {
                event = new FocusListener.FocusEvent(); event.setType(FocusListener.FocusEvent.Type.keyboard);
                event.setStage(this); event.setFocused(true); event.setRelatedActor(keyboard); if (next.fire(event)) return false;
            }
            keyboard = next; return true;
        }
    }
}
