package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NodeGraphEditingTest {
    @Test void middleButtonPansEvenWhenContentWouldCaptureThePointer() {
        final int[] contentDown = {0};
        UiCanvas canvas = new UiCanvas(testContext()) {
            @Override protected boolean onCanvasPointerDown(float x, float y, int pointer, int button) { contentDown[0]++; return true; }
        };
        InputListener listener = (InputListener) canvas.getListeners().first();
        assertTrue(listener.touchDown(new InputEvent(), 40, 40, 0, Input.Buttons.MIDDLE));
        listener.touchDragged(new InputEvent(), 75, 55, 0);
        listener.touchUp(new InputEvent(), 75, 55, 0, Input.Buttons.MIDDLE);
        assertEquals(0, contentDown[0]);
        assertEquals(59, canvas.getPanX());
        assertEquals(39, canvas.getPanY());
    }

    @Test void spaceDragBypassesNodeEditingAndKeepsSelection() {
        TestGraph graph = graph();
        UiNodeGraph.Node node = graph.addNode("a", "A", 20, 20).size(100, 60);
        graph.select(node);
        Input previous = Gdx.input;
        Gdx.input = (Input) java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> method.getName().equals("isKeyPressed") && ((Integer) args[0]) == Input.Keys.SPACE);
        try {
            InputListener listener = (InputListener) graph.getListeners().first();
            assertTrue(listener.touchDown(new InputEvent(), 84, 74, 0, Input.Buttons.LEFT));
            listener.touchDragged(new InputEvent(), 104, 89, 0);
            listener.touchUp(new InputEvent(), 104, 89, 0, Input.Buttons.LEFT);
            assertEquals(44, graph.getPanX()); assertEquals(39, graph.getPanY());
            assertEquals(20, node.x); assertEquals(20, node.y);
            assertSame(node, graph.getSelectedNode());
        } finally { Gdx.input = previous; }
    }

    @Test void desktopEmptyDragSelectsWhileNodeDragEditsAndCanUndo() {
        TestGraph graph = graph();
        graph.addNode("a", "A", 20, 20).size(100, 60);
        graph.addNode("b", "B", 180, 20).size(100, 60);
        assertTrue(graph.down(0, 0));
        graph.drag(150, 100); graph.up(150, 100);
        assertEquals(1, graph.getSelection().size);
        assertEquals("a", graph.getSelectedNode().id);
        graph.down(60, 50); graph.drag(90, 75); graph.up(90, 75);
        assertEquals(50, graph.find("a").x);
        assertEquals(45, graph.find("a").y);
        assertTrue(graph.undo());
        assertEquals(20, graph.find("a").x);
        assertEquals(20, graph.find("a").y);
        assertEquals("a", graph.getSelectedNode().id);
    }

    @Test void nodeAndEdgeEditsAreTransactionsAndExposeCustomEditors() {
        TestGraph graph = graph();
        UiNodeGraph.Node first = graph.addNode("a", "A", 0, 0);
        UiNodeGraph.Node second = graph.addNode("b", "B", 300, 0);
        final int[] requests = {0, 0};
        graph.onEditRequested(new UiNodeGraph.EditListener() {
            public void editNode(UiNodeGraph owner, UiNodeGraph.Node node) { requests[0]++; owner.editNode(node, "Renamed", "Description"); }
            public void editEdge(UiNodeGraph owner, UiNodeGraph.Edge edge) { requests[1]++; owner.editEdge(edge, "Condition"); }
        });
        graph.select(first);
        assertTrue(graph.key(Input.Keys.F2));
        assertEquals("Renamed", first.title);
        assertTrue(graph.undo());
        assertEquals("A", graph.find("a").title);
        UiNodeGraph.Edge edge = graph.connect(graph.find("a"), graph.find("b"));
        graph.selectEdge(edge);
        assertTrue(graph.key(Input.Keys.ENTER));
        assertEquals("Condition", edge.label);
        assertTrue(graph.undo());
        assertEquals("", graph.getSelectedEdge().label);
        assertArrayEquals(new int[] {1, 1}, requests);
    }

    @Test void draggingPortsCreatesRoutedConnectionAndDeletionPreservesHistory() {
        TestGraph graph = graph();
        graph.addNode("a", "A", 20, 20).size(100, 60);
        graph.addNode("b", "B", 260, 20).size(100, 60);
        graph.down(120, 50); graph.drag(260, 50); graph.up(260, 50);
        assertEquals(1, graph.getEdges().size);
        UiNodeGraph.Edge edge = graph.getEdges().first();
        assertEquals(UiNodeGraph.Port.RIGHT, edge.fromPort);
        assertEquals(UiNodeGraph.Port.LEFT, edge.toPort);
        assertSame(edge, graph.getSelectedEdge());
        graph.key(Input.Keys.FORWARD_DEL);
        assertEquals(0, graph.getEdges().size);
        assertTrue(graph.undo());
        assertEquals(UiNodeGraph.Port.RIGHT, graph.getSelectedEdge().fromPort);
        assertEquals(UiNodeGraph.Port.LEFT, graph.getSelectedEdge().toPort);
        graph.copySelection(); // selecting an edge cannot accidentally copy a stale node selection.
        graph.pasteSelection();
        assertEquals(2, graph.getNodes().size);
    }

    @Test void clickingCurveSelectsConnectionAndDoubleClickRequestsItsEditor() {
        TestGraph graph = graph();
        UiNodeGraph.Node a = graph.addNode("a", "A", 0, 0).size(100, 60);
        UiNodeGraph.Node b = graph.addNode("b", "B", 300, 0).size(100, 60);
        UiNodeGraph.Edge edge = graph.connect(a, b);
        final int[] requests = {0};
        graph.onEditRequested(new UiNodeGraph.EditListener() {
            public void editNode(UiNodeGraph owner, UiNodeGraph.Node node) { fail("Expected an edge editor"); }
            public void editEdge(UiNodeGraph owner, UiNodeGraph.Edge value) { requests[0]++; }
        });
        graph.down(200, 30); graph.up(200, 30);
        assertSame(edge, graph.getSelectedEdge());
        graph.down(200, 30); graph.up(200, 30);
        assertEquals(1, requests[0]);
    }

    @Test void selectedNodeCanResizeWithoutMovingItsTopLeftAnchor() {
        TestGraph graph = graph();
        UiNodeGraph.Node node = graph.addNode("a", "A", 20, 20).size(100, 60);
        graph.select(node);
        graph.down(120, 20); graph.drag(170, 0); graph.up(170, 0);
        assertEquals(20, node.x);
        assertEquals(80, node.y + node.height);
        assertEquals(150, node.width);
        assertEquals(80, node.height);
        assertTrue(graph.undo());
        assertEquals(100, graph.find("a").width);
        assertEquals(20, graph.find("a").y);
    }

    @Test void readOnlyEditorAllowsSelectionButCannotDragDeleteOrOpenEditor() {
        TestEditor graph = new TestEditor(testContext());
        graph.snap(false);
        graph.addNode("a", "A", 20, 20).size(100, 60);
        graph.readOnly(true);
        assertTrue(graph.down(60, 50));
        graph.drag(90, 75); graph.up(90, 75);
        assertEquals("a", graph.getSelectedNode().id);
        assertEquals(20, graph.find("a").x);
        assertFalse(graph.key(Input.Keys.FORWARD_DEL));
        assertFalse(graph.key(Input.Keys.F2));
        assertEquals(1, graph.getNodes().size);
    }

    @Test void explicitPortRoutingAndClipboardRestoreTheSameGeometry() {
        TestGraph graph = graph();
        UiNodeGraph.Node a = graph.addNode("a", "A", 0, 0).size(100, 60);
        UiNodeGraph.Node b = graph.addNode("b", "B", 300, 120).size(100, 60);
        UiNodeGraph.Edge edge = graph.connect(a, UiNodeGraph.Port.TOP, b, UiNodeGraph.Port.LEFT, "route");
        float[] curve = new float[8]; UiNodeGraph.curve(edge, curve);
        assertEquals(50, curve[0]); assertEquals(60, curve[1]);
        assertEquals(300, curve[6]); assertEquals(150, curve[7]);
        assertTrue(curve[3] > curve[1]); assertTrue(curve[4] < curve[6]);
        graph.selectAll(); graph.duplicateSelection();
        UiNodeGraph.Edge clone = graph.getEdges().peek();
        assertEquals(UiNodeGraph.Port.TOP, clone.fromPort);
        assertEquals(UiNodeGraph.Port.LEFT, clone.toPort);
        assertThrows(IllegalArgumentException.class, () -> graph.connect(a, new UiNodeGraph.Node("other", "Other", "", 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> graph.addNode("a", "Duplicate id", 0, 0));
    }

    @Test void flowchartInsertionAndAutoLayoutRemainOneUndoableEdit() {
        UiFlowChart flow = new UiFlowChart(testContext());
        flow.addStep("start", "Start", UiFlowChart.Kind.START_END);
        flow.addStep("decision", "Check", UiFlowChart.Kind.DECISION);
        assertEquals(2, flow.getNodes().size);
        assertTrue(flow.undo());
        assertEquals(1, flow.getNodes().size);
        assertEquals(UiNodeGraph.Shape.TERMINATOR, flow.find("start").shape);
        assertTrue(flow.redo());
        assertEquals(UiNodeGraph.Shape.DECISION, flow.find("decision").shape);
        flow.connectSteps(flow.find("start"), flow.find("decision"), "request");
        assertEquals(1, flow.getEdges().size);
        assertTrue(flow.undo());
        assertEquals(0, flow.getEdges().size);
        assertEquals(2, flow.getNodes().size);
    }

    private static TestGraph graph() { TestGraph graph = new TestGraph(testContext()); graph.snap(false); return graph; }
    private static class TestGraph extends UiNodeGraph {
        TestGraph(UiContext ui) { super(ui); }
        boolean down(float x, float y) { return onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
        boolean key(int key) { return handleKey(key); }
    }
    private static class TestEditor extends UiGraphEditor {
        TestEditor(UiContext ui) { super(ui); }
        boolean down(float x, float y) { return onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
        boolean key(int key) { return handleKey(key); }
    }
    private static UiContext testContext() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field field = type.getDeclaredField("theUnsafe"); field.setAccessible(true);
            return (UiContext) type.getMethod("allocateInstance", Class.class).invoke(field.get(null), UiContext.class);
        } catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
    }
}
