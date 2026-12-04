package com.lzt841.gdxui.graph;

/** Shape-aware pointer hit testing for node symbols. */
final class NodeHitTest {
    private NodeHitTest() { }

    static boolean contains(UiNodeGraph.Node node, float x, float y) {
        if (node == null || x < node.x || x > node.x + node.width
            || y < node.y || y > node.y + node.height) return false;
        if (node.shape == UiNodeGraph.Shape.DECISION) {
            float nx = Math.abs((x - node.centerX()) / Math.max(1, node.width * .5f));
            float ny = Math.abs((y - node.centerY()) / Math.max(1, node.height * .5f));
            return nx + ny <= 1;
        }
        if (node.shape == UiNodeGraph.Shape.DATA) {
            float slant = Math.min(15, node.width * .12f);
            float heightFraction = (y - node.y) / Math.max(1, node.height);
            float left = node.x + slant * heightFraction;
            float right = node.x + node.width - slant * (1 - heightFraction);
            return x >= left && x <= right;
        }
        if (node.shape == UiNodeGraph.Shape.TERMINATOR) {
            float radius = Math.min(node.width, node.height) * .48f;
            float leftCenter = node.x + radius, rightCenter = node.x + node.width - radius;
            float cy = node.centerY();
            if (x >= leftCenter && x <= rightCenter) return true;
            float cx = x < leftCenter ? leftCenter : rightCenter;
            float dx = x - cx, dy = y - cy;
            return dx * dx + dy * dy <= radius * radius;
        }
        return true;
    }

}
