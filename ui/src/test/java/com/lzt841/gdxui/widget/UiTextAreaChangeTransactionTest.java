package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiTextAreaChangeTransactionTest {
    @Test void aThrowingChangeListenerRollsBackTheDocumentDirectedSelectionAndUndoHistory() {
        UiTextArea area = area(); Rectangle before = new Rectangle(area.getCaretBounds());
        IllegalStateException failure = new IllegalStateException("reject edit");
        AtomicInteger attempts = new AtomicInteger();
        ChangeListener listener = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) throw failure; } };
        area.addListener(listener);
        RuntimeException actual = assertThrows(RuntimeException.class, () -> area.setText("after\nwith\nmore\nrows"));
        assertSame(failure, actual.getCause()); assertRetained(area, before);
        area.setText("accepted"); assertEquals("accepted", area.getText());
    }

    @Test void aThrowingOnChangeCallbackRollsBackAndReleasesTheVisualStateForFollowingEdits() {
        UiTextArea area = area(); Rectangle before = new Rectangle(area.getCaretBounds());
        AssertionError failure = new AssertionError("observer"); area.onChange(value -> { throw failure; });
        assertSame(failure, assertThrows(AssertionError.class, () -> area.setText("after"))); assertRetained(area, before);
        area.onChange(null); area.setText("accepted"); assertEquals("accepted", area.getText());
    }

    @Test void aCancelledChangeRestoresTheModelAndDoesNotNotifyTheAcceptedObserver() {
        UiTextArea area = area(); Rectangle before = new Rectangle(area.getCaretBounds()); AtomicInteger observed = new AtomicInteger();
        area.onChange(value -> observed.incrementAndGet());
        area.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        area.setText("after"); assertEquals(0, observed.get()); assertRetained(area, before);
    }

    @Test void aRejectedTypedEditRestoresSelectionAndLeavesNoRejectedUndoEntry() {
        UiTextArea area = area(); Rectangle before = new Rectangle(area.getCaretBounds());
        ChangeListener listener = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { throw new IllegalArgumentException("typing"); } };
        area.addListener(listener); Input previous = Gdx.input;
        Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class}, (proxy, method, args) -> method.getReturnType() == boolean.class ? false : null);
        try {
            InputEvent typed = new InputEvent(); typed.setType(InputEvent.Type.keyTyped); typed.setCharacter('X');
            assertThrows(RuntimeException.class, () -> area.fire(typed)); assertRetained(area, before);
        } finally { Gdx.input = previous; }
    }

    @Test void nativeCompositionFailuresRestoreTheModelAndTheSessionCanKeepEditing() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiTextArea area = prepared(new UiTextArea(ui)); area.requestNativeInput(); UiTextInputAdapter.Session session = adapter.live;
        session.updateComposition(area.getText(), 2, 8, 0, 4); Rectangle before = new Rectangle(area.getCaretBounds());
        IllegalStateException failure = new IllegalStateException("native edit");
        area.onChange(value -> { throw failure; });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> session.updateComposition("after\nrows", 10, 10, 6, 10)));
        assertEquals(-1, area.getComposingStart()); assertEquals(-1, area.getComposingEnd());
        assertRetained(area, before);
        area.onChange(null); session.update("accepted", 8, 8); assertEquals("accepted", area.getText());
    }

    private static UiTextArea area() { return prepared(new UiTextArea(NoGlUiContext.create())); }
    private static UiTextArea prepared(UiTextArea area) {
        area.setSize(160, 80); area.setText("base"); area.model().insert("\nkept"); area.model().setSelection(8, 2); return area;
    }
    private static void assertRetained(UiTextArea area, Rectangle before) {
        assertEquals("base\nkept", area.getText()); assertEquals(8, area.model().getAnchor()); assertEquals(2, area.model().getCaret());
        Rectangle after = area.getCaretBounds(); assertEquals(before.x, after.x, .001f); assertEquals(before.y, after.y, .001f);
        assertEquals(before.height, after.height, .001f);
        assertTrue(area.model().undo()); assertEquals("base", area.getText());
        assertTrue(area.model().redo()); assertEquals("base\nkept", area.getText());
    }
    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session live;
        @Override public void open(Session value) { live = value; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { live = null; }
    }
}
