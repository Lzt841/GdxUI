package com.lzt841.gdxui.graph;

import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;
import java.util.IdentityHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowLayoutTest {
    @Test void verticalLayoutPreservesGapBetweenMixedSymbolHeights() {
        UiNodeGraph.Node start = node(176, 54), decision = node(154, 72), finish = node(176, 54);
        FlowLayout.vertical(Array.with(start, decision, finish), 32);
        assertEquals(32, start.y - (decision.y + decision.height), .001f);
        assertEquals(32, decision.y - (finish.y + finish.height), .001f);
    }

    @Test void rowLayoutUsesTallestPreviousRowAndAlignsBranchesAtTheTop() {
        UiNodeGraph.Node start = node(176, 54), left = node(176, 54), right = node(154, 72), finish = node(176, 54);
        Array<Array<UiNodeGraph.Node>> rows = new Array<Array<UiNodeGraph.Node>>();
        rows.add(Array.with(start)); rows.add(Array.with(left, right)); rows.add(Array.with(finish));
        FlowLayout.rows(rows, 32);
        assertEquals(left.y + left.height, right.y + right.height, .001f);
        assertEquals(32, start.y - (right.y + right.height), .001f);
        assertEquals(32, right.y - (finish.y + finish.height), .001f);
        assertTrue(left.x + left.width < right.x);
    }

    @Test void cyclicAndDisconnectedGraphsGetFiniteBreadthFirstLayers() {
        UiNodeGraph.Node a = node(176, 54), b = node(176, 54), c = node(176, 54), d = node(176, 54);
        UiNodeGraph.Node e = node(176, 54), f = node(176, 54);
        Array<UiNodeGraph.Node> nodes = Array.with(a, b, c, d, e, f);
        Array<UiNodeGraph.Edge> edges = Array.with(
            new UiNodeGraph.Edge(a, b, ""), new UiNodeGraph.Edge(b, c, ""),
            new UiNodeGraph.Edge(c, a, ""), new UiNodeGraph.Edge(c, d, ""),
            new UiNodeGraph.Edge(e, f, ""), new UiNodeGraph.Edge(f, e, ""));

        IdentityHashMap<UiNodeGraph.Node, Integer> depth =
            FlowLayout.depths(nodes, edges, edge -> edge.from, edge -> edge.to, null);

        assertEquals(0, depth.get(a));
        assertEquals(1, depth.get(b));
        assertEquals(2, depth.get(c));
        assertEquals(3, depth.get(d));
        assertEquals(0, depth.get(e));
        assertEquals(1, depth.get(f));
    }

    private static UiNodeGraph.Node node(float width, float height) {
        return new UiNodeGraph.Node("test", "Node", "", 0, 0).size(width, height);
    }
}
