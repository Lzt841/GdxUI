package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiCanvasLifecycleTest {
    @Test void hidingARunningEditRestoresItsSnapshotAndIgnoresStaleDragEvents() {
        UiNodeGraph graph = graph();
        InputListener listener = listener(graph);
        beginDrag(listener);
        assertEquals(50, graph.find("a").x);
        graph.setVisible(false);
        assertOriginalPosition(graph);
        listener.touchDragged(new InputEvent(), 120, 100, 0);
        listener.touchUp(new InputEvent(), 120, 100, 0, Input.Buttons.LEFT);
        assertOriginalPosition(graph);

        graph.setVisible(true);
        beginDrag(listener);
        listener.touchUp(new InputEvent(), 90, 75, 0, Input.Buttons.LEFT);
        assertEquals(50, graph.find("a").x);
        assertTrue(graph.undo());
        assertOriginalPosition(graph);
        assertTrue(graph.undo());
        assertEquals(0, graph.getNodes().size, "Canceled edit must not insert a history entry");
    }

    @Test void hidingAnAncestorCancelsTheDescendantEditOnAct() {
        UiNodeGraph graph = graph();
        Group parent = new Group();
        parent.addActor(graph);
        beginDrag(listener(graph));
        parent.setVisible(false);
        parent.act(.016f);
        assertOriginalPosition(graph);
        assertFalse(graph.capturesPointerGesture(60, 50, Input.Buttons.LEFT, 30, 25));
    }

    @Test void removingACanvasCancelsItsEditEvenBeforeAStageIsAttached() {
        UiNodeGraph graph = graph();
        Group parent = new Group();
        parent.addActor(graph);
        beginDrag(listener(graph));
        assertTrue(graph.remove());
        assertOriginalPosition(graph);
        assertNull(graph.getParent());
    }

    @Test void disablingPointerInputCancelsTheEditAndReleasesGestureOwnership() {
        UiNodeGraph graph = graph();
        beginDrag(listener(graph));
        graph.setTouchable(Touchable.disabled);
        assertOriginalPosition(graph);
        assertFalse(graph.capturesPointerGesture(60, 50, Input.Buttons.LEFT, 30, 25));
        graph.setTouchable(Touchable.enabled);
        beginDrag(listener(graph));
        listener(graph).touchUp(new InputEvent(), 90, 75, 0, Input.Buttons.LEFT);
        assertEquals(50, graph.find("a").x);
    }

    @Test void explicitCancellationIsIdempotentAndDoesNotPreventTheNextGesture() {
        UiNodeGraph graph = graph();
        beginDrag(listener(graph));
        graph.cancelGesture();
        graph.cancelGesture();
        assertOriginalPosition(graph);
        beginDrag(listener(graph));
        listener(graph).touchUp(new InputEvent(), 90, 75, 0, Input.Buttons.LEFT);
        assertEquals(50, graph.find("a").x);
    }

    private static UiNodeGraph graph() {
        UiNodeGraph graph = new UiNodeGraph(context());
        graph.setSize(500, 300);
        graph.setPan(0, 0);
        graph.snap(false);
        graph.addNode("a", "A", 20, 20).size(100, 60);
        return graph;
    }

    private static InputListener listener(UiCanvas canvas) { return (InputListener)canvas.getListeners().first(); }
    private static void beginDrag(InputListener listener) {
        assertTrue(listener.touchDown(new InputEvent(), 60, 50, 0, Input.Buttons.LEFT));
        listener.touchDragged(new InputEvent(), 90, 75, 0);
    }
    private static void assertOriginalPosition(UiNodeGraph graph) {
        assertEquals(20, graph.find("a").x);
        assertEquals(20, graph.find("a").y);
    }

    private static UiContext context() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field singleton = unsafe.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            return (UiContext)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), UiContext.class);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
