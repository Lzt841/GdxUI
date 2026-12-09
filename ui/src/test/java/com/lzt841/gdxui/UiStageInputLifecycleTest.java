package com.lzt841.gdxui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.widget.UiTextArea;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Proxy;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Real Stage focus/event dispatch with a caller-supplied batch; no GL backend is needed. */
class UiStageInputLifecycleTest {
    @Test void focusedEditorsOnlyKeepRenderingForABlinkingCaretOrActiveGesture() {
        for (boolean multiline : new boolean[]{false, true}) withStage(f -> {
            Actor editor = editor(f.ui, multiline);
            f.stage.addActor(editor); assertTrue(f.stage.setKeyboardFocus(editor));
            f.ui.setReducedMotion(true);
            editor.act(1f / 60); // Settle the focus transition before counting.
            assertEquals(0, frameRequests(f, editor, 120), "A steady caret does not animate");

            f.ui.setReducedMotion(false);
            assertTrue(frameRequests(f, editor, 120) >= 120, "A visible blinking caret must still advance");
            if (multiline) ((UiTextArea)editor).selectAll(); else ((UiTextField)editor).selectAll();
            assertEquals(0, frameRequests(f, editor, 120), "A selection hides the blinking caret");

            if (multiline) ((UiTextArea)editor).readOnly(true).model().setCaret(0, false);
            else ((UiTextField)editor).readOnly(true).setCaretPosition(0, false);
            assertEquals(0, frameRequests(f, editor, 120), "A read-only editor has no caret to blink");

            // A held finger must continue receiving act() until the long-press deadline,
            // even though the caret itself is static.
            f.ui.setReducedMotion(true);
            InputEvent down = new InputEvent(); down.setType(InputEvent.Type.touchDown);
            down.setStageX(20); down.setStageY(16); down.setButton(Input.Buttons.LEFT);
            editor.fire(down); assertTrue(down.isHandled());
            editor.act(1f / 60);
            assertTrue(frameRequests(f, editor, 1) > 0, "Do not put a pending touch gesture to sleep");
            f.stage.cancelTouchFocus();
            editor.act(1f / 60);
            assertEquals(0, frameRequests(f, editor, 120), "Cancelling the gesture must let rendering settle");
        });
    }

    private static int frameRequests(Fixture f, Actor editor, int frames) {
        int before = f.renderRequests[0];
        for (int frame = 0; frame < frames; frame++) editor.act(1f / 60);
        return f.renderRequests[0] - before;
    }

    @Test void hiddenPlainGroupAndTableRetireNativeEditsBeforeTheNextStageFrame() {
        for (boolean multiline : new boolean[]{false, true}) {
            for (boolean table : new boolean[]{false, true}) {
                withStage(f -> {
                    Actor editor = editor(f.ui, multiline);
                    Group host = table ? new Table() : new Group();
                    host.addActor(editor); f.stage.addActor(host);
                    assertTrue(f.stage.setKeyboardFocus(editor)); open(editor);
                    UiTextInputAdapter.Session old = f.adapter.live;
                    old.updateComposition("draft ni", 8, 8, 6, 8);
                    host.setVisible(false);
                    old.updateComposition("late hidden change", 4, 4, 0, 4);
                    assertEquals("draft ni", text(editor)); assertNull(f.adapter.live);
                    f.stage.act(1f / 60); assertNull(f.stage.getKeyboardFocus());
                    assertEquals(-1, composingStart(editor));
                    host.setVisible(true); f.stage.act(1f / 60);
                    old.update("late after reveal", 4, 4); old.submit();
                    assertEquals("draft ni", text(editor));
                    assertTrue(f.stage.setKeyboardFocus(editor)); open(editor);
                    UiTextInputAdapter.Session current = f.adapter.live;
                    old.cancel(); old.closed(); old.update("old", 3, 3);
                    assertSame(current, f.adapter.live);
                    current.update("current", 7, 7); assertEquals("current", text(editor));
                });
            }
        }
    }

    @Test void hidingAnAncestorClosesItsNativeSessionWithoutWaitingForAnotherCallback() {
        for (boolean multiline : new boolean[]{false, true}) withStage(f -> {
            Actor editor = editor(f.ui, multiline); Group host = new Group(); host.addActor(editor); f.stage.addActor(host);
            f.stage.setKeyboardFocus(editor); open(editor); UiTextInputAdapter.Session old = f.adapter.live;
            host.setVisible(false); f.stage.act(1f / 60);
            assertNull(f.adapter.live); assertNull(f.stage.getKeyboardFocus());
            host.setVisible(true); old.update("late", 4, 4); assertEquals("original", text(editor));
        });
    }

    @Test void aFocusLossVetoCannotRouteKeyboardOrNativeEditsIntoTheHiddenEditor() {
        for (boolean multiline : new boolean[]{false, true}) withStage(f -> {
            Actor editor = editor(f.ui, multiline); Group host = new Group(); host.addActor(editor); f.stage.addActor(host);
            FocusListener veto = new FocusListener() {
                @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
            };
            editor.addListener(veto); assertTrue(f.stage.setKeyboardFocus(editor)); open(editor);
            UiTextInputAdapter.Session old = f.adapter.live;
            host.setVisible(false); f.stage.act(1f / 60);
            assertSame(editor, f.stage.getKeyboardFocus(), "The ordinary focus-loss veto remains cancellable");
            assertNull(f.adapter.live); assertFalse(f.stage.setKeyboardFocus(editor));
            assertFalse(f.stage.keyTyped('X')); assertFalse(f.stage.keyDown(Input.Keys.BACKSPACE));
            assertFalse(f.stage.keyUp(Input.Keys.BACKSPACE)); old.update("late", 4, 4);
            assertEquals("original", text(editor));
            host.setVisible(true); old.update("still late", 4, 4); assertEquals("original", text(editor));
            editor.removeListener(veto); f.stage.setKeyboardFocus(null); assertNull(f.stage.getKeyboardFocus());
        });
    }

    @Test void stageActionsThatHideAParentRetireItsFocusedEditorInTheSameFrame() {
        withStage(f -> {
            UiTextField field = new UiTextField(f.ui).text("original"); Group host = new Group(); host.addActor(field); f.stage.addActor(host);
            f.stage.setKeyboardFocus(field); field.requestNativeInput();
            host.addAction(com.badlogic.gdx.scenes.scene2d.actions.Actions.visible(false));
            f.stage.act(1f / 60); assertNull(f.adapter.live); assertNull(f.stage.getKeyboardFocus());
        });
    }

    @Test void movingAnEditorToAnotherStageRejectsItsOldSessionAndKeyboardEvents() {
        for (boolean multiline : new boolean[]{false, true}) withStage(f -> {
            Actor editor = editor(f.ui, multiline); f.stage.addActor(editor); f.stage.setKeyboardFocus(editor); open(editor);
            UiTextInputAdapter.Session old = f.adapter.live;
            UiContext otherUi = NoGlUiContext.create(); UiStage other = stage(otherUi, f.batch);
            other.addActor(editor); assertNull(f.adapter.live);
            old.update("late", 4, 4); old.cancel(); assertEquals("original", text(editor));
            InputEvent key = new InputEvent(); key.setType(InputEvent.Type.keyTyped); key.setStage(f.stage); key.setCharacter('X'); editor.fire(key);
            assertEquals("original", text(editor));
            open(editor); assertNull(f.adapter.live, "A widget cannot reopen its context's native editor from an unrelated Stage");
            f.stage.addActor(editor); f.stage.setKeyboardFocus(editor); open(editor); UiTextInputAdapter.Session current = f.adapter.live;
            assertNotNull(current); old.closed(); old.update("late again", 4, 4); assertSame(current, f.adapter.live);
        });
    }

    @Test void closingOrReplacingTheAdapterInvalidatesAnOldSessionEvenWithoutAClosedCallback() {
        for (boolean multiline : new boolean[]{false, true}) withStage(f -> {
            Actor first = editor(f.ui, multiline), next = editor(f.ui, !multiline);
            f.stage.addActor(first); f.stage.addActor(next); f.stage.setKeyboardFocus(first); open(first);
            UiTextInputAdapter.Session old = f.adapter.live;
            f.stage.setKeyboardFocus(next); open(next); UiTextInputAdapter.Session current = f.adapter.live;
            old.update("late", 4, 4); old.cancel(); assertEquals("original", text(first)); assertSame(current, f.adapter.live);
            RecordingAdapter replacement = new RecordingAdapter(); f.ui.setTextInputAdapter(replacement);
            current.update("late replacement", 4, 4); assertEquals("original", text(next));
        });
    }

    @Test void aCallerSuppliedBatchRemainsOwnedByItsCaller() {
        withStage(f -> { f.stage.dispose(); assertEquals(0, f.batchDisposals[0]); });
    }

    @Test void onlyTheSourceFieldKeepsItsSelectionVisibleWhileAContextMenuOwnsFocus() {
        withStage(f -> {
            UiTextField first = new UiTextField(f.ui).text("first value"), second = new UiTextField(f.ui).text("second value");
            f.stage.addActor(first); f.stage.addActor(second);
            first.setSelection(5, 0); second.setSelection(0, 6);
            assertTrue(f.stage.setKeyboardFocus(first));
            assertTrue(selectionVisible(first)); assertFalse(selectionVisible(second));
            UiOverlays.ContextMenu firstMenu = f.ui.overlays().contextMenu(40, 180,
                UiOverlays.MenuItem.action("Copy", () -> { }));
            assertFalse(first.isFocused());
            assertTrue(selectionVisible(first)); assertFalse(selectionVisible(second));
            firstMenu.close();
            assertSame(first, f.stage.getKeyboardFocus()); assertEquals("first", first.selectedText());
            assertEquals(0, first.getCaretPosition()); assertEquals(5, first.model().getAnchor());

            assertTrue(f.stage.setKeyboardFocus(second));
            UiOverlays.ContextMenu secondMenu = f.ui.overlays().contextMenu(40, 180,
                UiOverlays.MenuItem.action("Copy", () -> { }));
            assertFalse(selectionVisible(first)); assertTrue(selectionVisible(second));
            secondMenu.close();
            assertSame(second, f.stage.getKeyboardFocus()); assertEquals("second", second.selectedText());
        });
    }

    private static boolean selectionVisible(UiTextField field) {
        try {
            java.lang.reflect.Method method = UiTextField.class.getDeclaredMethod("selectionVisible");
            method.setAccessible(true); return (Boolean)method.invoke(field);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static Actor editor(UiContext ui, boolean multiline) { return multiline ? new UiTextArea(ui).text("original") : new UiTextField(ui).text("original"); }
    private static void open(Actor editor) { if (editor instanceof UiTextField) ((UiTextField)editor).requestNativeInput(); else ((UiTextArea)editor).requestNativeInput(); }
    private static String text(Actor editor) { return editor instanceof UiTextField ? ((UiTextField)editor).getText() : ((UiTextArea)editor).getText(); }
    private static int composingStart(Actor editor) { return editor instanceof UiTextField ? ((UiTextField)editor).getComposingStart() : ((UiTextArea)editor).getComposingStart(); }

    private static void withStage(Consumer<Fixture> test) {
        Application previousApp = Gdx.app; Graphics previousGraphics = Gdx.graphics; Input previousInput = Gdx.input; Files previousFiles = Gdx.files;
        try {
            int[] renderRequests = {0};
            Gdx.graphics = proxy(Graphics.class, (method, args) -> {
                if (method.equals("requestRendering")) renderRequests[0]++;
                return method.equals("getWidth") || method.equals("getHeight") ? 800 : null;
            });
            Gdx.app = proxy(Application.class, (method, args) -> method.equals("getType") ? Application.ApplicationType.Android : null);
            Gdx.input = proxy(Input.class, (method, args) -> null);
            Gdx.files = proxy(Files.class, (method, args) -> null);
            Fixture fixture = new Fixture(renderRequests); test.accept(fixture);
        } finally { Gdx.app = previousApp; Gdx.graphics = previousGraphics; Gdx.input = previousInput; Gdx.files = previousFiles; }
    }

    private static UiStage stage(UiContext ui, Batch batch) {
        Graphics previous = Gdx.graphics;
        Gdx.graphics = proxy(Graphics.class, (method, args) -> method.equals("getWidth") || method.equals("getHeight") ? 800 : null);
        try {
            Viewport viewport = new Viewport() {
                @Override public void update(int width, int height, boolean centerCamera) { setScreenBounds(0, 0, width, height); setWorldSize(width, height); }
            };
            viewport.setCamera(new OrthographicCamera());
            UiStage stage = new UiStage(ui, viewport, batch);
            stage.setActionsRequestRendering(false);
            return stage;
        } finally { Gdx.graphics = previous; }
    }

    private interface Call { Object result(String method, Object[] args); }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, Call call) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (instance, method, args) -> {
            Object result = call.result(method.getName(), args);
            if (result != null) return result;
            Class<?> returns = method.getReturnType();
            if (returns == boolean.class) return false; if (returns == int.class) return 0;
            if (returns == long.class) return 0L; if (returns == float.class) return 0f;
            if (returns == double.class) return 0d; return null;
        });
    }

    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create(); final int[] batchDisposals = {0};
        final Batch batch = proxy(Batch.class, (method, args) -> { if (method.equals("dispose")) batchDisposals[0]++; return null; });
        final RecordingAdapter adapter = new RecordingAdapter(); final UiStage stage;
        final int[] renderRequests;
        Fixture(int[] renderRequests) {
            this.renderRequests = renderRequests;
            ui.setWindowInsets(0, 0, 0, 0, 0);
            ui.setTextInputAdapter(adapter); stage = stage(ui, batch);
        }
    }
    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session live;
        @Override public void open(Session value) { live = value; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { live = null; }
    }
}
