package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Route-editing model and pointer regressions; no renderer or GL context is needed. */
class NodeGraphPathEditingTest {
    @Test void controlOffsetsPreserveEveryExplicitPortAnchor() {
        TestGraph graph = graph();
        UiNodeGraph.Node a = graph.addNode("a", "A", 0, 0).size(100, 60);
        UiNodeGraph.Node b = graph.addNode("b", "B", 300, 160).size(100, 60);
        UiNodeGraph.Port[] ports = {UiNodeGraph.Port.LEFT, UiNodeGraph.Port.RIGHT,
            UiNodeGraph.Port.TOP, UiNodeGraph.Port.BOTTOM};
        for (UiNodeGraph.Port source : ports) for (UiNodeGraph.Port target : ports) {
            UiNodeGraph.Edge edge = graph.connect(a, source, b, target, "");
            float[] original = curve(graph, edge);
            assertTrue(graph.setEdgePathOffsets(edge, 25, -30, -40, 55));
            float[] changed = curve(graph, edge);
            assertEquals(original[0], changed[0]); assertEquals(original[1], changed[1]);
            assertEquals(original[6], changed[6]); assertEquals(original[7], changed[7]);
            assertEquals(original[2] + 25, changed[2], .001f);
            assertEquals(original[3] - 30, changed[3], .001f);
            assertEquals(original[4] - 40, changed[4], .001f);
            assertEquals(original[5] + 55, changed[5], .001f);
        }
    }

    @Test void sourceHandleMovesIndependentlyAndNodeMovementRetainsRelativeOffsets() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph);
        float[] original = curve(graph, edge);
        assertTrue(graph.moveEdgeHandle(edge, UiNodeGraph.EdgeHandle.SOURCE_CONTROL, 150, 120));
        float[] changed = curve(graph, edge);
        assertEquals(150, changed[2]); assertEquals(120, changed[3]);
        assertEquals(original[4], changed[4]); assertEquals(original[5], changed[5]);
        float offsetX = edge.getSourceControlOffsetX(), offsetY = edge.getSourceControlOffsetY();
        edge.from.x += 40; edge.from.height += 20;
        changed = curve(graph, edge);
        assertEquals(140, changed[0]); assertEquals(40, changed[1]);
        assertEquals(offsetX, edge.getSourceControlOffsetX());
        assertEquals(offsetY, edge.getSourceControlOffsetY());
        assertEquals(UiNodeGraph.Port.RIGHT, edge.fromPort);
    }

    @Test void midpointDragTracksPointerAndCommitsOneUndoTransaction() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph);
        graph.selectEdge(edge);
        int[] changes = {0}; graph.onGraphChanged(editor -> changes[0]++);
        float[] original = curve(graph, edge);
        float mx = midpoint(original, 0), my = midpoint(original, 1);
        assertTrue(graph.down(mx, my));
        graph.drag(mx + 18, my + 25); graph.drag(mx + 40, my + 60);
        assertEquals(0, changes[0], "A pointer move must not become a separate persisted edit");
        graph.up(mx + 40, my + 60);
        assertEquals(1, changes[0]);
        float[] changed = curve(graph, edge);
        assertEquals(mx + 40, midpoint(changed, 0), .001f);
        assertEquals(my + 60, midpoint(changed, 1), .001f);
        assertEquals(original[0], changed[0]); assertEquals(original[7], changed[7]);
        assertTrue(graph.undo());
        assertArrayEquals(original, curve(graph, graph.getSelectedEdge()), .001f);
        assertTrue(graph.redo());
        assertArrayEquals(changed, curve(graph, graph.getSelectedEdge()), .001f);
        assertTrue(graph.undo()); assertTrue(graph.undo());
        assertEquals(0, graph.getEdges().size, "Only one route edit may be inserted after connection creation");
    }

    @Test void individualControlDragUsesNearestHandleAndSnapsOnlyOnRelease() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph);
        graph.snap(true); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        assertTrue(graph.down(original[2], original[3]));
        graph.drag(original[2] + 5, original[3] + 25);
        float[] moving = curve(graph, edge);
        assertEquals(original[2] + 5, moving[2], .001f);
        assertEquals(original[3] + 25, moving[3], .001f);
        graph.up(original[2] + 5, original[3] + 25);
        float[] finalCurve = curve(graph, edge);
        assertEquals(192, finalCurve[2]); assertEquals(48, finalCurve[3]);
        assertEquals(original[4], finalCurve[4]); assertEquals(original[5], finalCurve[5]);
    }

    @Test void touchTargetsDoNotMakeNearbyControlHandlesUnreachable() {
        TestGraph graph = graph(); graph.touch = true;
        UiNodeGraph.Edge edge = connect(graph); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        assertEquals(UiNodeGraph.EdgeHandle.SOURCE_CONTROL, graph.handleAt(edge, original[2], original[3]));
        assertEquals(UiNodeGraph.EdgeHandle.TARGET_CONTROL, graph.handleAt(edge, original[4], original[5]));
        assertEquals(UiNodeGraph.EdgeHandle.PATH, graph.handleAt(edge, midpoint(original, 0), midpoint(original, 1)));
        graph.setEdgePathOffsets(edge, 0, 80, 0, -80);
        float[] changed = curve(graph, edge);
        assertEquals(UiNodeGraph.EdgeHandle.TARGET_CONTROL, graph.handleAt(edge, changed[4] + 16, changed[5]));
        graph.down(changed[4] + 16, changed[5]);
        graph.drag(changed[4] + 30, changed[5] - 25);
        graph.up(changed[4] + 30, changed[5] - 25);
        assertEquals(changed[4] + 14, curve(graph, edge)[4], .001f);
        assertEquals(changed[5] - 25, curve(graph, edge)[5], .001f);
    }

    @Test void cancelledRouteDragRestoresGeometryWithoutAddingHistory() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        float mx = midpoint(original, 0), my = midpoint(original, 1);
        graph.down(mx, my); graph.drag(mx - 35, my + 70); graph.cancel();
        assertArrayEquals(original, curve(graph, graph.getSelectedEdge()), .001f);
        graph.up(mx - 35, my + 70);
        assertTrue(graph.undo());
        assertEquals(0, graph.getEdges().size);
    }

    @Test void undoDuringDragCancelsTheGestureBeforeRemovingAnEarlierConnection() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        float mx = midpoint(original, 0), my = midpoint(original, 1);
        graph.down(mx, my); graph.drag(mx + 25, my + 75);
        assertTrue(graph.undo());
        assertEquals(1, graph.getEdges().size);
        assertArrayEquals(original, curve(graph, graph.getSelectedEdge()), .001f);
        graph.up(mx + 25, my + 75);
        assertTrue(graph.undo()); assertEquals(0, graph.getEdges().size);
    }

    @Test void readOnlyModeCancelsActiveDragAndBlocksRouteApisAndPointerEdits() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        float mx = midpoint(original, 0), my = midpoint(original, 1);
        graph.down(mx, my); graph.drag(mx, my + 90); graph.readOnly(true);
        UiNodeGraph.Edge restored = graph.getSelectedEdge();
        assertArrayEquals(original, curve(graph, restored), .001f);
        assertFalse(graph.setEdgePathOffsets(restored, 1, 2, 3, 4));
        assertFalse(graph.offsetEdgePath(restored, 20, 30));
        assertFalse(graph.moveEdgeHandle(restored, UiNodeGraph.EdgeHandle.TARGET_CONTROL, 10, 20));
        assertFalse(graph.resetEdgePath(restored));
        graph.down(mx, my); graph.drag(mx, my + 50); graph.up(mx, my + 50);
        assertArrayEquals(original, curve(graph, restored), .001f);
    }

    @Test void copiedConnectionsPreserveCustomPathAndPortGeometry() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph);
        graph.setEdgePathOffsets(edge, 30, 100, -25, -60);
        float[] original = curve(graph, edge);
        graph.selectAll(); graph.duplicateSelection();
        UiNodeGraph.Edge copy = graph.getEdges().peek(); float[] shifted = curve(graph, copy);
        assertTrue(copy.hasCustomPath());
        assertEquals(edge.fromPort, copy.fromPort); assertEquals(edge.toPort, copy.toPort);
        for (int i = 0; i < 8; i += 2) {
            assertEquals(original[i] + 32, shifted[i], .001f);
            assertEquals(original[i + 1] - 32, shifted[i + 1], .001f);
        }
        assertTrue(graph.undo()); assertEquals(2, graph.getNodes().size);
        assertTrue(graph.redo());
        assertArrayEquals(shifted, curve(graph, graph.getEdges().peek()), .001f);
    }

    @Test void resetIsUndoableAndNoOpDoesNotDestroyRedoOrCreateAnEdit() {
        TestGraph graph = graph(); UiNodeGraph.Edge edge = connect(graph); graph.selectEdge(edge);
        graph.setEdgePathOffsets(edge, 0, 120, 0, 120);
        float[] adjusted = curve(graph, edge);
        assertTrue(graph.resetSelectedEdgePath()); assertFalse(edge.hasCustomPath());
        assertTrue(graph.undo()); assertTrue(graph.getSelectedEdge().hasCustomPath());
        assertArrayEquals(adjusted, curve(graph, graph.getSelectedEdge()), .001f);
        assertTrue(graph.undo());
        UiNodeGraph.Edge automatic = graph.getSelectedEdge();
        assertFalse(graph.resetEdgePath(automatic));
        assertTrue(graph.canRedo());
        assertThrows(IllegalArgumentException.class, () -> graph.setEdgePathOffsets(automatic, Float.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> graph.moveEdgeHandle(automatic, UiNodeGraph.EdgeHandle.PATH, Float.POSITIVE_INFINITY, 0));
        assertThrows(IllegalArgumentException.class, () -> graph.getEdgeCurve(automatic, new float[7]));
        assertFalse(automatic.hasCustomPath());
    }

    @Test void hitTestingAndHandleEditingUseOverriddenRoute() {
        TestGraph graph = new TestGraph(testContext()) {
            @Override protected void routeEdge(Edge edge, float[] out) {
                super.routeEdge(edge, out); out[3] += 80; out[5] += 80;
            }
        };
        graph.snap(false); UiNodeGraph.Edge edge = connect(graph);
        float[] routed = curve(graph, edge);
        float mx = midpoint(routed, 0), my = midpoint(routed, 1);
        assertEquals(90, my, .001f);
        assertTrue(graph.down(mx, my)); graph.up(mx, my);
        assertSame(edge, graph.getSelectedEdge());
        assertTrue(graph.moveEdgeHandle(edge, UiNodeGraph.EdgeHandle.PATH, mx + 20, my + 40));
        assertEquals(mx + 20, midpoint(curve(graph, edge), 0), .001f);
        assertEquals(my + 40, midpoint(curve(graph, edge), 1), .001f);
    }

    @Test void fitIncludesAdjustedRouteBeyondNodeBounds() {
        TestGraph graph = graph(); graph.setSize(640, 420);
        UiNodeGraph.Edge edge = connect(graph); graph.setEdgePathOffsets(edge, 0, 800, 0, 800);
        float[] routed = curve(graph, edge); graph.fitToContent();
        Vector2 point = graph.worldToLocal(midpoint(routed, 0), midpoint(routed, 1), new Vector2());
        assertTrue(point.x >= 0 && point.x <= graph.getWidth());
        assertTrue(point.y >= 0 && point.y <= graph.getHeight());
        graph.selectEdge(edge); graph.fitSelection();
        point = graph.worldToLocal(midpoint(routed, 0), midpoint(routed, 1), point);
        assertTrue(point.y >= 0 && point.y <= graph.getHeight());
    }

    @Test void flowChartUsesSameRouteHandlesAndHistory() {
        TestFlow graph = new TestFlow(testContext()); graph.autoArrange(false); graph.snap(false);
        UiNodeGraph.Node a = graph.addStep("a", "Start", UiFlowChart.Kind.START_END);
        UiNodeGraph.Node b = graph.addStep("b", "Process", UiFlowChart.Kind.PROCESS); b.y = -180;
        UiNodeGraph.Edge edge = graph.connectSteps(a, b, ""); graph.selectEdge(edge);
        float[] original = curve(graph, edge);
        float mx = midpoint(original, 0), my = midpoint(original, 1);
        graph.down(mx, my); graph.drag(mx + 70, my); graph.up(mx + 70, my);
        assertEquals(mx + 70, midpoint(curve(graph, edge), 0), .001f);
        assertTrue(graph.undo()); assertArrayEquals(original, curve(graph, graph.getSelectedEdge()), .001f);
    }

    private static UiNodeGraph.Edge connect(UiNodeGraph graph) {
        UiNodeGraph.Node a = graph.addNode("a", "A", 0, 0).size(100, 60);
        UiNodeGraph.Node b = graph.addNode("b", "B", 300, 0).size(100, 60);
        return graph.connect(a, UiNodeGraph.Port.RIGHT, b, UiNodeGraph.Port.LEFT, "");
    }
    private static float[] curve(UiNodeGraph graph, UiNodeGraph.Edge edge) {
        float[] result = new float[8]; graph.getEdgeCurve(edge, result); return result;
    }
    private static float midpoint(float[] p, int axis) { return (p[axis] + 3 * p[axis + 2] + 3 * p[axis + 4] + p[axis + 6]) * .125f; }
    private static TestGraph graph() { TestGraph graph = new TestGraph(testContext()); graph.snap(false); return graph; }
    private static class TestGraph extends UiGraphEditor {
        boolean touch;
        TestGraph(UiContext ui) { super(ui); }
        @Override protected boolean isTouchInput() { return touch; }
        boolean down(float x, float y) { return onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
        void cancel() { onCanvasGestureCancelled(); }
        EdgeHandle handleAt(Edge edge, float x, float y) { return hitEdgeHandle(edge, x, y); }
    }
    private static class TestFlow extends UiFlowChart {
        TestFlow(UiContext ui) { super(ui); }
        boolean down(float x, float y) { return onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
    }
    private static UiContext testContext() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field field = type.getDeclaredField("theUnsafe"); field.setAccessible(true);
            return (UiContext) type.getMethod("allocateInstance", Class.class).invoke(field.get(null), UiContext.class);
        } catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
    }
}
