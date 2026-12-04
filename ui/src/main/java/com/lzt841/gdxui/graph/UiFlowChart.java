package com.lzt841.gdxui.graph;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;

import java.util.Map;

/** Flowchart canvas with process, start/end, decision and input/output symbols. */
public class UiFlowChart extends UiNodeGraph {
    public enum Kind { START_END, PROCESS, DECISION, INPUT_OUTPUT }

    private boolean autoArrange = true;
    private float verticalGap = 32;
    private boolean needsInitialFrame = true;

    public UiFlowChart(UiContext ui) { super(ui); }

    public Node addStep(String id, String title, Kind kind) {
        final Kind actualKind = kind == null ? Kind.PROCESS : kind;
        final Node[] result = new Node[1];
        recordGraphMutation(() -> {
            Node node = addNode(id, title, 0, 0);
            node.size(actualKind == Kind.DECISION ? 154 : 176, actualKind == Kind.DECISION ? 72 : 54);
            node.shape(shapeFor(actualKind));
            result[0] = node;
            if (autoArrange) FlowLayout.vertical(getNodes(), verticalGap);
            needsInitialFrame = true;
        });
        return result[0];
    }

    public Edge connectSteps(Node from, Node to, String label) {
        final Edge[] result = new Edge[1];
        recordGraphMutation(() -> {
            result[0] = connect(from, to, label);
            if (autoArrange) arrangeFlow();
        });
        return result[0];
    }

    /** User placement respects the pointer and does not re-layout the existing diagram. */
    @Override protected Node createNodeAt(float x, float y) {
        final Node[] result = new Node[1];
        recordGraphMutation(() -> result[0] = addNode(uniqueCopyId("process"), ui.tr("graph.newNode"), x - 88, y - 27).size(176, 54));
        return result[0];
    }

    public UiFlowChart autoArrange(boolean enabled) { autoArrange = enabled; return this; }
    public UiFlowChart verticalGap(float gap) {
        if (Float.isNaN(gap) || Float.isInfinite(gap))
            throw new IllegalArgumentException("Vertical gap must be finite");
        verticalGap = Math.max(20, gap);
        if (autoArrange) arrangeVertical();
        return this;
    }

    /** Places each flow node in a readable top-to-bottom sequence. */
    public UiFlowChart arrangeVertical() {
        recordGraphMutation(() -> FlowLayout.vertical(getNodes(), verticalGap));
        needsInitialFrame = true;
        return this;
    }

    /** Lays out connected steps by graph depth so decision branches share a row. */
    public UiFlowChart arrangeFlow() {
        final Array<Node> nodes = getNodes();
        if (nodes.size == 0) return this;
        Runnable layout = () -> {
            Map<Node, Integer> depth = FlowLayout.depths(nodes, getEdges(), edge -> edge.from, edge -> edge.to, null);
            int maxDepth = 0;
            for (Node node : nodes) maxDepth = Math.max(maxDepth, depth.get(node));
            Array<Array<Node>> rows = new Array<Array<Node>>(maxDepth + 1);
            for (int i = 0; i <= maxDepth; i++) rows.add(new Array<Node>());
            for (Node node : nodes) rows.get(depth.get(node)).add(node);
            FlowLayout.rows(rows, verticalGap);
        };
        recordGraphMutation(layout);
        needsInitialFrame = true;
        return this;
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (needsInitialFrame && getWidth() > 0 && getHeight() > 0 && getNodes().size > 0) {
            needsInitialFrame = false;
            fitToContent();
        }
    }

    @Override protected float framingMargin() { return 32; }

    @Override protected void graphRestored() {
        // An undo/cancel restores the exact world positions. Do not let the
        // deferred first-frame fit immediately overwrite that restored layout.
        needsInitialFrame = false;
    }

    @Override protected void drawEdge(CanvasGraphics g, Edge edge, float alpha) {
        // Share the direction-aware bezier router and collision-aware label
        // placement with the node graph. Branches can leave through side ports,
        // while ordinary top-to-bottom flow keeps using top/bottom ports.
        super.drawEdge(g, edge, alpha);
    }

    @Override protected void drawNode(CanvasGraphics g, Node node, float alpha) {
        Color fill = isNodeSelected(node) || isConnectionSource(node) ? ui.theme().accentSoft
            : isNodeHovered(node) ? ui.theme().hover : ui.theme().surface;
        Color accent = node.color == null ? ui.theme().accent : node.color;
        if (node.shape == Shape.DECISION) {
            float cx = node.centerX(), cy = node.centerY();
            g.triangle(cx, node.y + node.height, node.x + node.width, cy, cx, cy, fill, .98f);
            g.triangle(cx, node.y + node.height, cx, cy, node.x, cy, fill, .98f);
            g.triangle(node.x, cy, cx, cy, cx, node.y, fill, .98f);
            g.triangle(cx, cy, node.x + node.width, cy, cx, node.y, fill, .98f);
            g.line(cx, node.y + node.height, node.x + node.width, cy, 1.5f,
                isNodeSelected(node) ? ui.theme().accent : ui.theme().border, alpha);
            g.line(node.x + node.width, cy, cx, node.y, 1.5f,
                isNodeSelected(node) ? ui.theme().accent : ui.theme().border, alpha);
            g.line(cx, node.y, node.x, cy, 1.5f,
                isNodeSelected(node) ? ui.theme().accent : ui.theme().border, alpha);
            g.line(node.x, cy, cx, node.y + node.height, 1.5f,
                isNodeSelected(node) ? ui.theme().accent : ui.theme().border, alpha);
        } else if (node.shape == Shape.DATA) {
            float slant = Math.min(15, node.width * .12f);
            g.triangle(node.x + slant, node.y + node.height, node.x + node.width, node.y + node.height,
                node.x + node.width - slant, node.y, fill, .98f);
            g.triangle(node.x + slant, node.y + node.height, node.x + node.width - slant, node.y,
                node.x, node.y, fill, .98f);
            Color border = isNodeSelected(node) ? ui.theme().accent : ui.theme().border;
            g.line(node.x + slant, node.y + node.height, node.x + node.width, node.y + node.height, 1.5f, border, alpha);
            g.line(node.x + node.width, node.y + node.height, node.x + node.width - slant, node.y, 1.5f, border, alpha);
            g.line(node.x + node.width - slant, node.y, node.x, node.y, 1.5f, border, alpha);
            g.line(node.x, node.y, node.x + slant, node.y + node.height, 1.5f, border, alpha);
        } else {
            float radius = node.shape == Shape.TERMINATOR ? node.height * .5f : 8;
            g.roundRect(node.x, node.y, node.width, node.height, radius, fill, .98f);
            g.border(node.x, node.y, node.width, node.height, radius, 1.5f,
                isNodeSelected(node) ? ui.theme().accent : ui.theme().border, alpha);
            if (node.shape == Shape.CARD) g.roundRect(node.x + 10, node.y + 10, 4, node.height - 20, 2, accent, alpha);
        }
        drawNodeText(g, node, 11, 9, false, alpha);
        if (isEditingEnabled()) drawPorts(g, node, alpha);
    }

    @Override protected void drawPorts(CanvasGraphics g, Node node, float alpha) {
        float cx = node.centerX();
        g.roundRect(cx - 4, node.y - 4, 8, 8, 4, ui.theme().accent, alpha);
        g.roundRect(cx - 4, node.y + node.height - 4, 8, 8, 4, ui.theme().accent, alpha);
        float cy = node.centerY();
        g.roundRect(node.x - 4, cy - 4, 8, 8, 4, ui.theme().surface, alpha);
        g.border(node.x - 4, cy - 4, 8, 8, 4, 1.4f, ui.theme().accent, alpha);
        g.roundRect(node.x + node.width - 4, cy - 4, 8, 8, 4, ui.theme().accent, alpha);
    }

    private static Shape shapeFor(Kind kind) {
        if (kind == Kind.START_END) return Shape.TERMINATOR;
        if (kind == Kind.DECISION) return Shape.DECISION;
        if (kind == Kind.INPUT_OUTPUT) return Shape.DATA;
        return Shape.CARD;
    }
}
