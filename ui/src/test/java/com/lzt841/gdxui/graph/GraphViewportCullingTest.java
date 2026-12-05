package com.lzt841.gdxui.graph;

import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphViewportCullingTest {
    @Test void thousandOffscreenNodesDoNotExecuteNodeDrawingOrLoseModelState() {
        CountingGraph graph = new CountingGraph();
        graph.setSize(300, 200); graph.setPan(0, 0);
        for (int i = 0; i < 1000; i++)
            graph.getNodes().add(new UiNodeGraph.Node("n" + i, "Node " + i, "", i * 400, 20));
        graph.paint();
        assertEquals(1, graph.drawn);
        assertEquals(1000, graph.getNodes().size);
        graph.setViewportCullingEnabled(false); graph.paint();
        assertEquals(1000, graph.drawn);
        graph.setViewportCullingEnabled(true); graph.setPan(-400, 0); graph.paint();
        assertEquals(1, graph.drawn);
        assertEquals("n1", graph.last.id);
    }

    @Test void directModelPositionEditsAndCameraChangesAreObservedImmediately() {
        CountingGraph graph = new CountingGraph();
        graph.setSize(300, 200); graph.setPan(0, 0);
        UiNodeGraph.Node a = new UiNodeGraph.Node("a", "A", "", 20, 20);
        UiNodeGraph.Node b = new UiNodeGraph.Node("b", "B", "", 800, 20);
        graph.getNodes().add(a, b); graph.paint(); assertSame(a, graph.last);
        a.x = -1000; b.x = 40;
        graph.paint(); assertEquals(1, graph.drawn); assertSame(b, graph.last);
        graph.zoomAt(0, 0, .25f); graph.paint(); assertEquals(1, graph.drawn);
    }

    @Test void strokeMarginsAndControlPointHullKeepVisibleGeometry() {
        BoundsCanvas canvas = new BoundsCanvas();
        canvas.setSize(300, 200); canvas.setPan(0, 0);
        assertTrue(canvas.box(-20, 20, 10, 10, 12));
        assertFalse(canvas.box(-30, 20, 10, 10, 12));
        assertTrue(canvas.curve(-100, 80, 150, 80, 150, 120, -100, 120));
        assertFalse(canvas.curve(-100, 80, -50, 80, -50, 120, -100, 120));
        canvas.zoomAt(0, 0, .5f);
        assertTrue(canvas.box(500, 20, 40, 40, 12));
        canvas.setPan(-300, 0);
        assertTrue(canvas.box(650, 20, 40, 40, 12));
    }

    @Test void workflowSkipsOffscreenStepsAndRetainsAllEditableSteps() {
        CountingWorkflow workflow = new CountingWorkflow();
        workflow.setSize(300, 200); workflow.setPan(0, 0);
        for (int i = 0; i < 24; i++) workflow.addStep("s" + i, "Step " + i, UiWorkflow.StepType.TASK, 400 * i, 20);
        workflow.paint(); assertEquals(1, workflow.drawn);
        assertEquals(24, workflow.getSteps().size);
        workflow.setViewportCullingEnabled(false); workflow.paint(); assertEquals(24, workflow.drawn);
    }

    @Test void mindMapSkipsOffscreenCardsButKeepsFoldedBadgeDrawing() {
        CountingMindMap mind = new CountingMindMap();
        UiMindMap.MindNode root = mind.addRoot("r", "Root");
        UiMindMap.MindNode child = mind.addChild(root, "c", "Child");
        root.x = 20; root.y = 20; child.x = 1000; child.y = 20;
        mind.setSize(300, 200); mind.setPan(0, 0);
        mind.paint(); assertEquals(1, mind.drawn);
        root.collapsed = true; root.x = -1000;
        mind.paint(); assertEquals(1, mind.drawn);
        assertEquals(2, mind.getNodes().size);
    }

    private static class BoundsCanvas extends UiCanvas {
        BoundsCanvas() { super(context()); }
        boolean box(float x, float y, float width, float height, float margin) {
            return isWorldBoundsVisible(x, y, width, height, margin);
        }
        boolean curve(float sx, float sy, float c1x, float c1y, float c2x, float c2y, float ex, float ey) {
            return isWorldCurveVisible(sx, sy, c1x, c1y, c2x, c2y, ex, ey, 12);
        }
    }

    private static class CountingGraph extends UiNodeGraph {
        int drawn; Node last;
        CountingGraph() { super(context()); }
        void paint() { drawn = 0; drawContent(null, null, 1); }
        @Override protected void drawNode(CanvasGraphics g, Node node, float alpha) { drawn++; last = node; }
    }

    private static class CountingWorkflow extends UiWorkflow {
        int drawn;
        CountingWorkflow() { super(context()); }
        void paint() { drawn = 0; drawContent(null, null, 1); }
        @Override protected void drawStep(CanvasGraphics g, Step node, float alpha) { drawn++; }
    }

    private static class CountingMindMap extends UiMindMap {
        int drawn;
        CountingMindMap() { super(context()); }
        void paint() { drawn = 0; drawContent(null, null, 1); }
        @Override protected void drawNode(CanvasGraphics g, MindNode node, float alpha) { drawn++; }
        @Override protected boolean isWorldCurveVisible(float sx, float sy, float c1x, float c1y,
                                                       float c2x, float c2y, float ex, float ey, float margin) {
            return false; // These tests count cards; curve pixels are covered by actual GL QA.
        }
    }

    private static UiContext context() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field field = type.getDeclaredField("theUnsafe"); field.setAccessible(true);
            return (UiContext)type.getMethod("allocateInstance", Class.class).invoke(field.get(null), UiContext.class);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
