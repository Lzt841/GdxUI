package com.lzt841.gdxui.graph;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeHitTestTest {
    @Test void decisionOnlyHitsInsideDiamond() {
        UiNodeGraph.Node node = node(UiNodeGraph.Shape.DECISION);
        assertTrue(NodeHitTest.contains(node, 88, 0));
        assertTrue(NodeHitTest.contains(node, 10, 36));
        assertFalse(NodeHitTest.contains(node, 1, 1));
        assertFalse(NodeHitTest.contains(node, 175, 71));
    }

    @Test void dataOnlyHitsInsideParallelogram() {
        UiNodeGraph.Node node = node(UiNodeGraph.Shape.DATA);
        assertTrue(NodeHitTest.contains(node, 88, 36));
        assertFalse(NodeHitTest.contains(node, 2, 70));
        assertFalse(NodeHitTest.contains(node, 174, 1));
    }

    @Test void terminatorDoesNotCaptureItsRoundedOffCorners() {
        UiNodeGraph.Node node = node(UiNodeGraph.Shape.TERMINATOR);
        assertTrue(NodeHitTest.contains(node, 20, 36));
        assertFalse(NodeHitTest.contains(node, 0, 0));
    }

    private static UiNodeGraph.Node node(UiNodeGraph.Shape shape) {
        UiNodeGraph.Node node = new UiNodeGraph.Node("test", "Node", "", 0, 0);
        node.size(176, 72).shape(shape);
        return node;
    }
}
