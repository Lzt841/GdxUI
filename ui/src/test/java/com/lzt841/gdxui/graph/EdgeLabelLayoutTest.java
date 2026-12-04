package com.lzt841.gdxui.graph;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EdgeLabelLayoutTest {
    private static final float NODE_WIDTH = 176;
    private static final float NODE_HEIGHT = 72;
    private static final float LABEL_WIDTH = 112;
    private static final float LABEL_HEIGHT = 28;

    @Test void retainedPlacementReusesStableGeometryIncludingAnOmittedLabel() {
        EdgeLabelLayout.Cache cache = new EdgeLabelLayout.Cache();
        float[] curve = {100, 40, 230, 40, 370, 40, 500, 40};
        float[] nodes = {0, 0, 100, 80, 500, 0, 100, 80};
        EdgeLabelLayout.Placement first = cache.place(1, curve, nodes, 2, 100, 24, -20, -100, 620, 220, 6);
        assertNotNull(first);
        for (int frame = 0; frame < 120; frame++)
            assertSame(first, cache.place(1, curve, nodes, 2, 100, 24, -20, -100, 620, 220, 6));
        assertEquals(1, cache.layoutCount());
        assertNull(cache.place(1, curve, nodes, 2, 100, 24, 0, 0, 80, 80, 6));
        for (int frame = 0; frame < 120; frame++)
            assertNull(cache.place(1, curve, nodes, 2, 100, 24, 0, 0, 80, 80, 6));
        assertEquals(2, cache.layoutCount(), "An impossible viewport must not repeat the complete collision search");
    }

    @Test void retainedPlacementInvalidatesEveryRouteDimensionObstacleRevisionAndViewportValue() {
        EdgeLabelLayout.Cache cache = new EdgeLabelLayout.Cache();
        float[] curve = {100, 40, 230, 40, 370, 40, 500, 40};
        float[] nodes = {0, 0, 100, 80, 500, 0, 100, 80};
        float[] base = {100, 24, -20, -100, 620, 220, 6};
        cache.place(1, curve, nodes, 2, 100, 24, -20, -100, 620, 220, 6);
        long expected = 1;
        for (int coordinate = 0; coordinate < curve.length; coordinate++) {
            curve[coordinate] += 1;
            cache.place(1, curve, nodes, 2, 100, 24, -20, -100, 620, 220, 6);
            assertEquals(++expected, cache.layoutCount());
        }
        cache.place(2, curve, nodes, 2, 100, 24, -20, -100, 620, 220, 6);
        assertEquals(++expected, cache.layoutCount());
        cache.place(2, curve, nodes, 1, 100, 24, -20, -100, 620, 220, 6);
        assertEquals(++expected, cache.layoutCount());
        for (int dimension = 0; dimension < base.length; dimension++) {
            base[dimension] += 1;
            cache.place(2, curve, nodes, 1, base[0], base[1], base[2], base[3], base[4], base[5], base[6]);
            assertEquals(++expected, cache.layoutCount());
        }
    }

    @Test void horizontalForwardEdgeKeepsChipClearOfBothCards() {
        assertClear(176, 36, 214, 36, 222, 36, 260, 36,
            0, 0, NODE_WIDTH, NODE_HEIGHT, 260, 0, NODE_WIDTH, NODE_HEIGHT);
    }

    @Test void horizontalReverseEdgeKeepsChipClearOfBothCards() {
        assertClear(260, 36, 222, 36, 214, 36, 176, 36,
            260, 0, NODE_WIDTH, NODE_HEIGHT, 0, 0, NODE_WIDTH, NODE_HEIGHT);
    }

    @Test void verticalForwardAndReverseEdgesKeepChipClearOfBothCards() {
        assertClear(88, 72, 88, 104, 88, 68, 88, 100,
            0, 0, NODE_WIDTH, NODE_HEIGHT, 0, 100, NODE_WIDTH, NODE_HEIGHT);
        assertClear(88, 100, 88, 68, 88, 104, 88, 72,
            0, 100, NODE_WIDTH, NODE_HEIGHT, 0, 0, NODE_WIDTH, NODE_HEIGHT);
    }

    @Test void shortGapUsesLeaderFromActualCurveToChipBoundary() {
        float[] nodes = {0, 0, NODE_WIDTH, NODE_HEIGHT, 220, 0, NODE_WIDTH, NODE_HEIGHT};
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(176, 36, 190, 36, 206, 36, 220, 36,
            nodes, 2, LABEL_WIDTH, LABEL_HEIGHT, -20, -100, 450, 200, 6);
        assertNotNull(placement);
        assertTrue(placement.detached);
        assertEquals(36, placement.anchorY, .001f);
        assertTrue(placement.anchorX >= 176 && placement.anchorX <= 220);
        assertTrue(Math.abs(Math.abs(placement.leaderX - placement.centerX) - LABEL_WIDTH * .5f) < .001f
            || Math.abs(Math.abs(placement.leaderY - placement.centerY) - LABEL_HEIGHT * .5f) < .001f,
            "The leader must terminate on the chip boundary");
        assertAvoidsAll(placement, LABEL_WIDTH, LABEL_HEIGHT, nodes, 6);
    }

    @Test void labelAvoidsThirdPartyNodeAsWellAsItsEndpoints() {
        float[] nodes = {0, 0, 100, 80, 500, 0, 100, 80, 260, 20, 80, 40};
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(100, 40, 230, 40, 370, 40, 500, 40,
            nodes, 3, 100, 24, -20, -100, 620, 220, 6);
        assertNotNull(placement);
        assertAvoidsAll(placement, 100, 24, nodes, 6);
    }

    @Test void boundedPlacementKeepsEntireChipInsideViewport() {
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(0, 0, 200, 0, 600, 0, 800, 0,
            new float[0], 0, 100, 28, 100, 100, 360, 220, 6);
        assertNotNull(placement);
        assertTrue(placement.centerX - 50 >= 100);
        assertTrue(placement.centerX + 50 <= 360);
        assertTrue(placement.centerY - 14 >= 100);
        assertTrue(placement.centerY + 14 <= 220);
    }

    @Test void impossibleViewportOmitsChipRatherThanOverlappingNodes() {
        assertNull(EdgeLabelLayout.place(0, 40, 100, 40, 200, 40, 300, 40,
            new float[0], 0, 112, 28, 0, 0, 80, 80, 6));
        assertNull(EdgeLabelLayout.place(0, 40, 100, 40, 200, 40, 300, 40,
            new float[] {-100, -100, 1000, 1000}, 1, 112, 28, 0, 0, 400, 200, 6));
    }

    @Test void chipOnSpaciousCurveDoesNotNeedLeader() {
        float[] nodes = {0, 0, 100, 80, 500, 0, 100, 80};
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(100, 40, 230, 40, 370, 40, 500, 40,
            nodes, 2, 100, 24, -20, -100, 620, 220, 6);
        assertNotNull(placement);
        assertFalse(placement.detached);
        assertEquals(300, placement.centerX, .001f);
        assertEquals(40, placement.centerY, .001f);
    }

    @Test void concealedCurveCannotProduceLeaderThroughNode() {
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(40, 40, 45, 40, 55, 40, 60, 40,
            new float[] {0, 0, 100, 80}, 1, 40, 20, -100, -100, 200, 200, 6);
        assertNull(placement);
        assertNotNull(EdgeLabelLayout.place(40, 40, 45, 40, 55, 40, 60, 40,
            0, 0, 100, 80, 0, 0, 100, 80, 40, 20),
            "The older center-only diagram placement API must stay non-null");
    }

    @Test void leaderMayTouchBorderButCannotCrossCardInterior() {
        assertFalse(EdgeLabelLayout.crossesNode(0, 0, 100, 0, 20, 0, 60, 60));
        assertFalse(EdgeLabelLayout.crossesNode(20, -20, 20, 80, 20, 0, 60, 60));
        assertTrue(EdgeLabelLayout.crossesNode(0, 30, 100, 30, 20, 0, 60, 60));
        assertTrue(EdgeLabelLayout.crossesNode(50, -20, 50, 80, 20, 0, 60, 60));
    }

    private static void assertAvoidsAll(EdgeLabelLayout.Placement placement, float width, float height,
                                        float[] nodes, float gap) {
        for (int i = 0; i < nodes.length; i += 4) {
            assertFalse(EdgeLabelLayout.overlapsNode(placement.centerX, placement.centerY, width, height,
                nodes[i], nodes[i + 1], nodes[i + 2], nodes[i + 3], gap));
            if (placement.detached) assertFalse(EdgeLabelLayout.crossesNode(
                placement.anchorX, placement.anchorY, placement.leaderX, placement.leaderY,
                nodes[i], nodes[i + 1], nodes[i + 2], nodes[i + 3]));
        }
    }

    private static void assertClear(float sx, float sy, float c1x, float c1y, float c2x, float c2y,
                                    float ex, float ey, float fromX, float fromY, float fromWidth,
                                    float fromHeight, float toX, float toY, float toWidth, float toHeight) {
        EdgeLabelLayout.Placement placement = EdgeLabelLayout.place(sx, sy, c1x, c1y, c2x, c2y, ex, ey,
            fromX, fromY, fromWidth, fromHeight, toX, toY, toWidth, toHeight, LABEL_WIDTH, LABEL_HEIGHT);
        assertTrue(Float.isFinite(placement.centerX));
        assertTrue(Float.isFinite(placement.centerY));
        assertFalse(EdgeLabelLayout.overlapsNode(placement.centerX, placement.centerY,
            LABEL_WIDTH, LABEL_HEIGHT, fromX, fromY, fromWidth, fromHeight, 7));
        assertFalse(EdgeLabelLayout.overlapsNode(placement.centerX, placement.centerY,
            LABEL_WIDTH, LABEL_HEIGHT, toX, toY, toWidth, toHeight, 7));
    }
}
