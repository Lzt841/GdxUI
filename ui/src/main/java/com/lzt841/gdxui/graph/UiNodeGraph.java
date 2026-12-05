package com.lzt841.gdxui.graph;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Interactive node graph with batched edges, draggable cards and touch/mouse navigation. */
public class UiNodeGraph extends UiCanvas {
    public enum Shape { CARD, TERMINATOR, DECISION, DATA }
    public enum Alignment { LEFT, CENTER_X, RIGHT, TOP, CENTER_Y, BOTTOM }
    public enum Distribution { HORIZONTAL, VERTICAL }
    public enum Port { AUTO, LEFT, RIGHT, TOP, BOTTOM }
    /** Bezier control points and the curve midpoint used by the route editor. */
    public enum EdgeHandle { SOURCE_CONTROL, TARGET_CONTROL, PATH }
    private static final Port[] PORTS = {Port.LEFT, Port.RIGHT, Port.TOP, Port.BOTTOM};
    private static final EdgeHandle[] EDGE_HANDLES = EdgeHandle.values();
    private static final int EDGE_SEGMENTS = 32;

    private final Array<Node> nodes = new Array<Node>();
    private final Array<Edge> edges = new Array<Edge>();
    private final Array<Node> selection = new Array<Node>();
    private final Array<Snapshot> undo = new Array<Snapshot>();
    private final Array<Snapshot> redo = new Array<Snapshot>();
    private final Rectangle selectionBox = new Rectangle();
    private Node selected, dragging, connectFrom, hovered;
    private float dragOffsetX, dragOffsetY;
    private boolean connectMode;
    private boolean selecting, draggingGroup, dragMoved, snapEnabled = true, frameSelectionMode;
    private float snap = 16f, downX, downY, lastDragX, lastDragY;
    private Snapshot gestureBefore;
    private final Array<NodeState> clipboard = new Array<NodeState>();
    private final Array<EdgeState> clipboardEdges = new Array<EdgeState>();
    private int pasteCount;
    private int nextCopy = 1;
    private boolean framePending;
    private float pointerWorldX, pointerWorldY;
    private boolean pointerInside;
    private NodeListener nodeListener;
    private SelectionListener selectionListener;
    private Edge selectedEdge, hoveredEdge;
    private Edge draggingEdge;
    private EdgeHandle draggingEdgeHandle, hoveredEdgeHandle;
    private final float[] edgeDragOffsets = new float[4];
    private Port connectingPort = Port.AUTO;
    private boolean portConnecting, resizing;
    private float resizeTop, resizeLeft;
    private long lastTapAt;
    private Node lastTapped;
    private Edge lastTappedEdge;
    private float lastTapX, lastTapY;
    private EditListener editListener;
    private final float[] edgeCurve = new float[8];
    private float[] edgeLabelObstacles = new float[0];
    private int nodeObstacleCount;
    private long nodeObstacleRevision, edgeLabelLayoutCount;
    private boolean drawingContent;
    private int mutationDepth;

    public UiNodeGraph(UiContext ui) {
        super(ui);
        setName("ui-node-graph");
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) { return handleKey(keycode); }
        });
    }

    public Node addNode(String id, String title, String subtitle, float x, float y) {
        if (id == null || id.trim().isEmpty() || findNode(id) != null)
            throw new IllegalArgumentException("A node needs a unique non-empty id");
        Snapshot before = snapshot();
        Node node = new Node(id, title, subtitle, x, y);
        nodes.add(node);
        record(before);
        viewportChanged();
        return node;
    }

    public Node addNode(String id, String title, float x, float y) { return addNode(id, title, "", x, y); }
    public Array<Node> getNodes() { return nodes; }
    /** Expensive collision searches; stable frames reuse each connection's placement. */
    public long getEdgeLabelLayoutCount() { return edgeLabelLayoutCount; }
    public Array<Edge> getEdges() { return edges; }
    public Node getSelectedNode() { return selected; }
    public Edge getSelectedEdge() { return selectedEdge; }
    public Node find(String id) { return findNode(id); }
    public boolean canUndo() { return undo.size > 0; }
    public boolean canRedo() { return redo.size > 0; }
    @Override public Cursor.SystemCursor getCursor(Actor actor) {
        Cursor.SystemCursor navigation = super.getCursor(actor);
        if (navigation == Cursor.SystemCursor.Hand) return navigation;
        if (isEditingEnabled()) {
            if (draggingEdgeHandle != null || selectedEdge != null && hitEdgeHandle(selectedEdge, pointerWorldX, pointerWorldY) != null)
                return Cursor.SystemCursor.Crosshair;
            if (resizing || selected != null && selection.size == 1 && resizeHit(selected, pointerWorldX, pointerWorldY))
                return Cursor.SystemCursor.NWSEResize;
            if (portConnecting || hitPortNode(pointerWorldX, pointerWorldY) != null) return Cursor.SystemCursor.Crosshair;
        }
        return hovered != null || hoveredEdge != null ? Cursor.SystemCursor.Hand : Cursor.SystemCursor.Arrow;
    }
    /** Replaces the default property dialog; useful for an inspector or domain-specific editor. */
    public UiNodeGraph onEditRequested(EditListener listener) { editListener = listener; return this; }

    public void editNode(Node node, String title, String subtitle) {
        requireNode(node);
        recordGraphMutation(() -> { node.title = title == null ? "" : title; node.subtitle = subtitle == null ? "" : subtitle; });
    }
    public void editEdge(Edge edge, String label) {
        requireEdge(edge);
        recordGraphMutation(() -> edge.label = label == null ? "" : label);
    }
    /**
     * Sets world-space offsets from the automatic Bezier control points. The
     * endpoint ports remain attached when either node is moved or resized.
     * Returns false in read-only mode or when no geometry changes.
     */
    public boolean setEdgePathOffsets(Edge edge, float sourceX, float sourceY, float targetX, float targetY) {
        requireEdge(edge);
        requireFinite(sourceX, sourceY, targetX, targetY);
        if (!isEditingEnabled() || edge.sourceControlOffsetX == sourceX && edge.sourceControlOffsetY == sourceY
            && edge.targetControlOffsetX == targetX && edge.targetControlOffsetY == targetY) return false;
        recordGraphMutation(() -> setPathOffsets(edge, sourceX, sourceY, targetX, targetY));
        return true;
    }
    /** Positions a visible route-editor handle; PATH is the actual curve midpoint. */
    public boolean moveEdgeHandle(Edge edge, EdgeHandle handle, float worldX, float worldY) {
        requireEdge(edge);
        if (handle == null) throw new IllegalArgumentException("An edge handle is required");
        requireFinite(worldX, worldY);
        if (!isEditingEnabled()) return false;
        routeEdge(edge, edgeCurve);
        float dx = worldX - handleX(edgeCurve, handle), dy = worldY - handleY(edgeCurve, handle);
        if (handle == EdgeHandle.SOURCE_CONTROL)
            return setEdgePathOffsets(edge, edge.sourceControlOffsetX + dx, edge.sourceControlOffsetY + dy,
                edge.targetControlOffsetX, edge.targetControlOffsetY);
        if (handle == EdgeHandle.TARGET_CONTROL)
            return setEdgePathOffsets(edge, edge.sourceControlOffsetX, edge.sourceControlOffsetY,
                edge.targetControlOffsetX + dx, edge.targetControlOffsetY + dy);
        return offsetEdgePath(edge, dx, dy);
    }
    /** Moves the curve midpoint by a world-space delta while keeping both endpoints anchored. */
    public boolean offsetEdgePath(Edge edge, float deltaX, float deltaY) {
        requireEdge(edge); requireFinite(deltaX, deltaY);
        // Each cubic control point contributes 3/8 at t=.5. Moving both by
        // 4/3 of the requested delta keeps the midpoint exactly under the hand.
        float dx = deltaX * (4f / 3f), dy = deltaY * (4f / 3f);
        return setEdgePathOffsets(edge, edge.sourceControlOffsetX + dx, edge.sourceControlOffsetY + dy,
            edge.targetControlOffsetX + dx, edge.targetControlOffsetY + dy);
    }
    public boolean resetEdgePath(Edge edge) { return setEdgePathOffsets(edge, 0, 0, 0, 0); }
    public boolean resetSelectedEdgePath() { return selectedEdge != null && resetEdgePath(selectedEdge); }
    /** Reads the exact cubic used by rendering, handles and hit testing into an eight-float array. */
    public void getEdgeCurve(Edge edge, float[] out) {
        requireEdge(edge);
        if (out == null || out.length < 8) throw new IllegalArgumentException("A curve needs eight coordinates");
        routeEdge(edge, out);
    }
    public void removeEdge(Edge edge) {
        if (edge == null || !edges.contains(edge, true)) return;
        recordGraphMutation(() -> { edges.removeValue(edge, true); if (selectedEdge == edge) selectedEdge = null; });
    }
    public void select(Node node) {
        requireNode(node); selection.clear(); selection.add(node); selected = node; selectedEdge = null;
        hoveredEdgeHandle = null;
        notifySelection(); viewportChanged();
    }
    public void selectEdge(Edge edge) {
        requireEdge(edge); selection.clear(); selected = null; selectedEdge = edge;
        hoveredEdgeHandle = null;
        notifySelection(); viewportChanged();
    }
    public boolean editSelection() {
        if (!isEditingEnabled()) return false;
        if (selectedEdge != null) {
            final Edge edge = selectedEdge;
            if (editListener != null) { editListener.editEdge(this, edge); return true; }
            if (getStage() == null) return false;
            GraphEditSupport.edit(ui, ui.tr("graph.editEdge"), edge.label, null, (label, ignored) -> {
                if (edges.contains(edge, true) && isEditingEnabled()) editEdge(edge, label);
            });
            return true;
        }
        if (selected == null) return false;
        final Node node = selected;
        if (editListener != null) { editListener.editNode(this, node); return true; }
        if (getStage() == null) return false;
        GraphEditSupport.edit(ui, ui.tr("graph.editNode"), node.title, node.subtitle, (title, subtitle) -> {
            if (nodes.contains(node, true) && isEditingEnabled()) editNode(node, title, subtitle);
        });
        return true;
    }
    /** Returns a defensive copy of the current multi-selection. */
    public Array<Node> getSelection() { return new Array<Node>(selection); }
    public boolean isSnapEnabled() { return snapEnabled; }
    public float getSnapSize() { return snap; }
    public UiNodeGraph snap(boolean enabled) { snapEnabled = enabled; return this; }
    /** Enables touch-friendly box selection from an empty canvas drag. */
    public UiNodeGraph frameSelectionMode(boolean enabled) { frameSelectionMode = enabled; return this; }
    public boolean isFrameSelectionMode() { return frameSelectionMode; }
    public UiNodeGraph snapSize(float value) {
        if (!(value > 0) || Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException("Snap size must be positive and finite");
        snap = value;
        return this;
    }

    public void removeNode(Node node) {
        if (node == null || !nodes.contains(node, true)) return;
        Snapshot before = snapshot();
        nodes.removeValue(node, true);
        if (selected == node) selected = null;
        selection.removeValue(node, true);
        if (connectFrom == node) connectFrom = null;
        for (int i = edges.size - 1; i >= 0; i--) {
            Edge edge = edges.get(i);
            if (edge.from == node || edge.to == node) { if (selectedEdge == edge) selectedEdge = null; edges.removeIndex(i); }
        }
        notifySelection();
        record(before);
        viewportChanged();
    }

    public Edge connect(Node from, Node to) { return connect(from, to, ""); }
    public Edge connect(Node from, Node to, String label) {
        return connect(from, Port.AUTO, to, Port.AUTO, label);
    }
    /** Creates a connection with persistent explicit endpoints, or automatic routing for AUTO ports. */
    public Edge connect(Node from, Port fromPort, Node to, Port toPort, String label) {
        if (from == null || to == null || from == to) throw new IllegalArgumentException("An edge needs two different nodes");
        requireNode(from); requireNode(to);
        Port source = fromPort == null ? Port.AUTO : fromPort, target = toPort == null ? Port.AUTO : toPort;
        String text = label == null ? "" : label;
        for (Edge existing : edges) if (existing.from == from && existing.to == to
            && existing.fromPort == source && existing.toPort == target && existing.label.equals(text)) return existing;
        Snapshot before = snapshot();
        Edge edge = new Edge(from, to, text);
        edge.fromPort = source; edge.toPort = target;
        edges.add(edge);
        record(before);
        viewportChanged();
        return edge;
    }

    public void clearGraph() {
        if (nodes.size == 0 && edges.size == 0) return;
        Snapshot before = snapshot();
        nodes.clear(); edges.clear(); selection.clear(); selected = dragging = connectFrom = null; selectedEdge = null;
        notifySelection();
        record(before); viewportChanged();
    }
    public UiNodeGraph connectMode(boolean enabled) { connectMode = enabled; connectFrom = null; ui.requestRendering(); return this; }
    public boolean isConnectMode() { return connectMode; }
    public UiNodeGraph onNodeSelected(NodeListener listener) { nodeListener = listener; return this; }
    public UiNodeGraph onSelectionChanged(SelectionListener listener) { selectionListener = listener; return this; }

    public void selectAll() { selection.clear(); selection.addAll(nodes); selected = selection.size == 0 ? null : selection.peek(); selectedEdge = null; notifySelection(); viewportChanged(); }
    public void clearSelection() { if (selection.size == 0 && selected == null && selectedEdge == null) return; selection.clear(); selected = null; selectedEdge = null; notifySelection(); viewportChanged(); }
    public void removeSelection() {
        if (selectedEdge != null) { removeEdge(selectedEdge); return; }
        if (selection.size == 0) return;
        Snapshot before = snapshot();
        Set<Node> removed = new HashSet<Node>();
        for (Node node : selection) removed.add(node);
        for (int i = edges.size - 1; i >= 0; i--) {
            Edge edge = edges.get(i);
            if (removed.contains(edge.from) || removed.contains(edge.to)) edges.removeIndex(i);
        }
        for (Node node : selection) nodes.removeValue(node, true);
        selection.clear(); selected = dragging = connectFrom = null;
        notifySelection();
        record(before); viewportChanged();
    }
    /** Alias matching common editor APIs. */
    public void deleteSelection() { removeSelection(); }
    public boolean undo() {
        if (gestureBefore != null) { onCanvasGestureCancelled(); return true; }
        if (undo.size == 0) return false;
        redo.add(snapshot()); restore(undo.pop()); notifySelection(); graphChanged(); viewportChanged(); return true;
    }
    public boolean redo() {
        if (gestureBefore != null) { onCanvasGestureCancelled(); return true; }
        if (redo.size == 0) return false;
        undo.add(snapshot()); restore(redo.pop()); notifySelection(); graphChanged(); viewportChanged(); return true;
    }
    public void copySelection() {
        clipboard.clear(); clipboardEdges.clear(); pasteCount = 0;
        for (Node node : selection) clipboard.add(new NodeState(node));
        for (Edge edge : edges) if (selection.contains(edge.from, true) && selection.contains(edge.to, true))
            clipboardEdges.add(new EdgeState(edge));
    }
    public void pasteSelection() {
        if (clipboard.size == 0) return;
        Snapshot before = snapshot();
        selection.clear(); selectedEdge = null; pasteCount++;
        Map<String, Node> clones = new HashMap<String, Node>();
        for (NodeState state : clipboard) {
            Node clone = new Node(uniqueCopyId(state.id), state.title, state.subtitle,
                state.x + snap * 2 * pasteCount, state.y - snap * 2 * pasteCount);
            clone.width = state.width; clone.height = state.height; clone.shape = state.shape;
            clone.color = state.color == null ? null : new Color(state.color);
            nodes.add(clone); selection.add(clone); clones.put(state.id, clone);
        }
        for (EdgeState edge : clipboardEdges) {
            Node from = clones.get(edge.from), to = clones.get(edge.to);
            if (from != null && to != null) edges.add(edge.create(from, to));
        }
        selected = selection.size == 0 ? null : selection.peek();
        notifySelection();
        record(before); viewportChanged();
    }
    public void duplicateSelection() { copySelection(); pasteSelection(); }

    /** Arranges nodes in a compact grid while preserving their model order. */
    public void arrangeGrid(float gapX, float gapY, int columns) {
        if (nodes.size == 0) return;
        Snapshot before = snapshot();
        int count = Math.max(1, columns);
        for (int i = 0; i < nodes.size; i++) {
            Node node = nodes.get(i);
            int col = i % count, row = i / count;
            node.x = col * (node.width + Math.max(0, gapX));
            node.y = -row * (node.height + Math.max(0, gapY));
        }
        record(before); viewportChanged();
    }
    public void arrangeGrid() { arrangeGrid(48, 40, 3); }

    /** Aligns all selected nodes to a shared edge or center while preserving their sizes. */
    public boolean alignSelection(Alignment alignment) {
        if (alignment == null || selection.size < 2) return false;
        Snapshot before = snapshot();
        alignNodes(selection, alignment);
        record(before); viewportChanged();
        return true;
    }

    static void alignNodes(Array<Node> nodes, Alignment alignment) {
        if (alignment == null || nodes == null || nodes.size < 2) return;
        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (Node node : nodes) {
            minX = Math.min(minX, node.x); maxX = Math.max(maxX, node.x + node.width);
            minY = Math.min(minY, node.y); maxY = Math.max(maxY, node.y + node.height);
        }
        for (Node node : nodes) {
            switch (alignment) {
                case LEFT: node.x = minX; break;
                case CENTER_X: node.x = (minX + maxX - node.width) * .5f; break;
                case RIGHT: node.x = maxX - node.width; break;
                case TOP: node.y = maxY - node.height; break;
                case CENTER_Y: node.y = (minY + maxY - node.height) * .5f; break;
                case BOTTOM: node.y = minY; break;
            }
        }
    }

    /**
     * Distributes selected nodes evenly by the empty gaps between their bounds.
     * The outermost nodes remain anchored and their original order is preserved.
     */
    public boolean distributeSelection(Distribution axis) {
        if (axis == null || selection.size < 3) return false;
        Snapshot before = snapshot();
        distributeNodes(selection, axis);
        record(before); viewportChanged();
        return true;
    }

    static boolean distributeNodes(Array<Node> nodes, Distribution axis) {
        if (axis == null || nodes == null || nodes.size < 3) return false;
        final boolean horizontal = axis == Distribution.HORIZONTAL;
        Array<Node> ordered = new Array<Node>(nodes);
        ordered.sort((left, right) -> {
            float a = horizontal ? left.centerX() : left.centerY();
            float b = horizontal ? right.centerX() : right.centerY();
            return Float.compare(a, b);
        });
        Node first = ordered.first(), last = ordered.peek();
        float start = horizontal ? first.x : first.y;
        float end = horizontal ? last.x + last.width : last.y + last.height;
        float occupied = 0;
        for (Node node : ordered) occupied += horizontal ? node.width : node.height;
        float gap = (end - start - occupied) / (ordered.size - 1);
        float cursor = start;
        for (int i = 0; i < ordered.size; i++) {
            Node node = ordered.get(i);
            if (horizontal) node.x = cursor; else node.y = cursor;
            cursor += (horizontal ? node.width : node.height) + gap;
        }
        return true;
    }

    /** Frames the current selection while preserving node layout. */
    public void fitSelection() {
        if (selectedEdge != null) {
            Rectangle bounds = edgeBounds(selectedEdge);
            frame(bounds.x, bounds.y, Math.max(1, bounds.width), Math.max(1, bounds.height), framingMargin());
            return;
        }
        if (selection.size == 0) { fitToContent(); return; }
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (Node node : selection) {
            minX = Math.min(minX, node.x); minY = Math.min(minY, node.y);
            maxX = Math.max(maxX, node.x + node.width); maxY = Math.max(maxY, node.y + node.height);
        }
        frame(minX, minY, maxX - minX, maxY - minY, framingMargin());
    }

    /** Fits all nodes and their connecting edges into the current view. */
    public void fitToContent() {
        if (nodes.size == 0) return;
        if (getWidth() <= 0 || getHeight() <= 0) { framePending = true; return; }
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (Node node : nodes) {
            minX = Math.min(minX, node.x); minY = Math.min(minY, node.y);
            maxX = Math.max(maxX, node.x + node.width); maxY = Math.max(maxY, node.y + node.height);
        }
        for (Edge edge : edges) {
            Rectangle bounds = edgeBounds(edge);
            minX = Math.min(minX, bounds.x); minY = Math.min(minY, bounds.y);
            maxX = Math.max(maxX, bounds.x + bounds.width); maxY = Math.max(maxY, bounds.y + bounds.height);
        }
        frame(minX, minY, maxX - minX, maxY - minY, framingMargin());
        framePending = false;
    }

    /** Leaves room for edge labels that sit beyond tightly spaced node cards. */
    protected float framingMargin() { return edges.size == 0 ? 32 : 68; }

    @Override public void layout() {
        super.layout();
        if (framePending && getWidth() > 0 && getHeight() > 0) fitToContent();
    }

    @Override protected void drawContent(CanvasGraphics g, Batch batch, float alpha) {
        prepareNodeObstacles();
        drawingContent = true;
        try {
            for (Edge edge : edges) drawEdge(g, edge, alpha);
        } finally { drawingContent = false; }
        if ((connectMode || portConnecting) && connectFrom != null && pointerInside) {
            float startX = portX(connectFrom, connectingPort), startY = portY(connectFrom, connectingPort);
            g.line(startX, startY, pointerWorldX, pointerWorldY, 1.5f, ui.theme().accent, .7f);
        }
        float nodeMargin = Math.max(12, 12 / getZoom());
        for (Node node : nodes)
            if (isWorldBoundsVisible(node.x, node.y, node.width, node.height, nodeMargin)) drawNode(g, node, alpha);
        if (selectedEdge != null && isEditingEnabled()) drawEdgeHandles(g, selectedEdge, alpha);
        if (selected != null && selection.size == 1 && isEditingEnabled()) {
            float size = (isTouchInput() ? 12 : 8) / getZoom();
            g.roundRect(selected.x + selected.width - size * .5f, selected.y - size * .5f,
                size, size, 2 / getZoom(), ui.theme().surface, alpha);
            g.border(selected.x + selected.width - size * .5f, selected.y - size * .5f,
                size, size, 2 / getZoom(), 1 / getZoom(), ui.theme().accent, alpha);
        }
        if (selecting && selectionBox.width > 0 && selectionBox.height > 0) {
            g.rect(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, ui.theme().accent, .12f);
            g.border(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, 2, 1, ui.theme().accent, .9f);
        }
    }

    protected void drawNode(CanvasGraphics g, Node node, float alpha) {
        boolean active = selection.contains(node, true) || selected == node;
        Color fill = active || connectFrom == node ? ui.theme().accentSoft : hovered == node ? ui.theme().hover : ui.theme().surface;
        Color outline = active || connectFrom == node ? ui.theme().accent : ui.theme().border;
        float outlineWidth = active || connectFrom == node ? 1.7f : 1;
        if (node.shape == Shape.TERMINATOR) {
            float radius = Math.min(node.width, node.height) * .48f;
            g.roundRect(node.x, node.y, node.width, node.height, radius, fill, .98f);
            g.border(node.x, node.y, node.width, node.height, radius, outlineWidth, outline, alpha);
            drawNodeText(g, node, 12, 9, false, alpha);
        } else if (node.shape == Shape.DECISION) {
            float cx = node.centerX(), cy = node.centerY();
            float top = node.y + node.height, right = node.x + node.width;
            g.triangle(cx, top, right, cy, cx, node.y, fill, .98f);
            g.triangle(cx, top, cx, node.y, node.x, cy, fill, .98f);
            g.line(cx, top, right, cy, outlineWidth, outline, alpha);
            g.line(right, cy, cx, node.y, outlineWidth, outline, alpha);
            g.line(cx, node.y, node.x, cy, outlineWidth, outline, alpha);
            g.line(node.x, cy, cx, top, outlineWidth, outline, alpha);
            drawNodeText(g, node, 12, 9, false, alpha);
        } else if (node.shape == Shape.DATA) {
            float inset = Math.min(15, node.width * .12f);
            float left = node.x, right = node.x + node.width, bottom = node.y, top = node.y + node.height;
            g.triangle(left + inset, top, right, top, right - inset, bottom, fill, .98f);
            g.triangle(left + inset, top, right - inset, bottom, left, bottom, fill, .98f);
            g.line(left + inset, top, right, top, outlineWidth, outline, alpha);
            g.line(right, top, right - inset, bottom, outlineWidth, outline, alpha);
            g.line(right - inset, bottom, left, bottom, outlineWidth, outline, alpha);
            g.line(left, bottom, left + inset, top, outlineWidth, outline, alpha);
            drawNodeText(g, node, 12, 9, false, alpha);
        } else {
            g.roundRect(node.x, node.y, node.width, node.height, 9, fill, .98f);
            g.border(node.x, node.y, node.width, node.height, 9, outlineWidth, outline, alpha);
            g.roundRect(node.x + 11, node.y + 12, 4, node.height - 24, 2,
                node.color == null ? ui.theme().accent : node.color, alpha);
            drawNodeText(g, node, 13, 10, true, alpha);
        }
        if (isEditingEnabled()) drawPorts(g, node, alpha);
    }

    /** Fits content into the safe interior of each symbol; text never overlaps ports or resize handles. */
    protected void drawNodeText(CanvasGraphics g, Node node, float titleSize, float subtitleSize, boolean card, float alpha) {
        float left = card ? node.x + 25 : node.x + 12;
        float width = Math.max(0, node.width - (card ? 42 : 24));
        float bottom = node.y + 9, height = Math.max(0, node.height - 18);
        if (node.shape == Shape.DECISION) {
            width = Math.max(0, node.width * .5f - 8);
            bottom = node.y + node.height * .27f; height = node.height * .46f;
            left = node.centerX() - width * .5f;
        } else if (node.shape == Shape.DATA) {
            width = Math.max(0, node.width - Math.min(15, node.width * .12f) * 2 - 24);
            left = node.centerX() - width * .5f;
        } else if (node.shape == Shape.TERMINATOR) {
            width = Math.max(0, node.width - Math.min(node.width, node.height) * .65f - 16);
            left = node.centerX() - width * .5f;
        } else if (node.shape == Shape.CARD && !card) {
            left = node.x + 22; width = Math.max(0, node.width - 38);
        }
        float titleLine = g.textSize(titleSize) * ui.fonts().getScaleMultiplier() * 1.35f;
        float subtitleLine = g.textSize(subtitleSize) * ui.fonts().getScaleMultiplier() * 1.35f;
        if (height < titleLine || width <= 0) return;
        boolean showSubtitle = !node.subtitle.isEmpty() && height >= titleLine + subtitleLine + 2;
        float blockHeight = titleLine + (showSubtitle ? subtitleLine + 2 : 0);
        float blockBottom = bottom + (height - blockHeight) * .5f;
        String title = fittedNodeText(node.titleFit, g, node.title, width, titleSize, true);
        float titleX = card ? left : left + (width - g.textMediumWidth(title, titleSize)) * .5f;
        float titleBottom = blockBottom + (showSubtitle ? subtitleLine + 2 : 0);
        g.textMedium(title, titleX, g.centeredTextBaseline(titleBottom, titleLine, titleSize, true), titleSize, ui.theme().text, alpha);
        if (showSubtitle) {
            String subtitle = fittedNodeText(node.subtitleFit, g, node.subtitle, width, subtitleSize, false);
            float subtitleX = card ? left : left + (width - g.textWidth(subtitle, subtitleSize)) * .5f;
            g.text(subtitle, subtitleX, g.centeredTextBaseline(blockBottom, subtitleLine, subtitleSize, false), subtitleSize, ui.theme().muted, alpha);
        }
    }

    private String fittedNodeText(TextFit cache, CanvasGraphics g, String source, float width, float size, boolean medium) {
        long generation = ui.fonts().generation();
        if (source.equals(cache.source) && cache.width == width && cache.size == size && cache.zoom == getZoom()
            && cache.fontGeneration == generation) return cache.result;
        cache.source = source; cache.width = width; cache.size = size; cache.zoom = getZoom(); cache.fontGeneration = generation;
        cache.result = GraphTextLayout.fit(source, width, text -> medium ? g.textMediumWidth(text, size) : g.textWidth(text, size));
        return cache.result;
    }

    protected void drawEdge(CanvasGraphics g, Edge edge, float alpha) {
        routeEdge(edge, edgeCurve);
        float sx = edgeCurve[0], sy = edgeCurve[1], c1x = edgeCurve[2], c1y = edgeCurve[3];
        float c2x = edgeCurve[4], c2y = edgeCurve[5], ex = edgeCurve[6], ey = edgeCurve[7];
        boolean active = edge == selectedEdge || edge == hoveredEdge;
        Color stroke = active ? ui.theme().accent : edge.color == null ? ui.theme().subtle : edge.color;
        if (isWorldCurveVisible(sx, sy, c1x, c1y, c2x, c2y, ex, ey, Math.max(12, 12 / getZoom()))) {
            float lastX = sx, lastY = sy;
            for (int i = 1; i <= EDGE_SEGMENTS; i++) {
                float t = i / (float)EDGE_SEGMENTS, inv = 1 - t;
                float x = inv * inv * inv * sx + 3 * inv * inv * t * c1x
                    + 3 * inv * t * t * c2x + t * t * t * ex;
                float y = inv * inv * inv * sy + 3 * inv * inv * t * c1y + 3 * inv * t * t * c2y + t * t * t * ey;
                g.line(lastX, lastY, x, y, active ? 3 : 2, stroke, alpha);
                lastX = x; lastY = y;
            }
            float tangentX = ex - c2x, tangentY = ey - c2y;
            drawArrow(g, ex, ey, tangentX, tangentY, active ? ui.theme().accent : edge.color == null ? ui.theme().accent : edge.color, alpha);
        }
        // Labels can be placed inside the viewport with a leader even when the
        // curve is outside it. Keep their retained layout and hit boxes alive.
        if (!edge.label.isEmpty()) {
            float inverseZoom = 1 / getZoom();
            float maximumTextWidth = Math.min(220, Math.max(0, getWidth() - 28)) * inverseZoom;
            String label = fittedNodeText(edge.labelFit, g, edge.label, maximumTextWidth, 9, false);
            if (label.isEmpty()) { edge.labelHitBox.set(0, 0, 0, 0); return; }
            float textWidth = g.textWidth(label, 9);
            float labelWidth = textWidth + 12 * inverseZoom;
            float labelHeight = g.textSize(9) * ui.fonts().getScaleMultiplier() * 1.45f + 8 * inverseZoom;
            if (!drawingContent) prepareNodeObstacles();
            int obstacleCount = nodeObstacleCount;
            boolean editingRoute = edge == selectedEdge && isEditingEnabled();
            // Keep the editable midpoint/control markers from covering the
            // selected connection's label text.
            if (editingRoute) for (EdgeHandle handle : EDGE_HANDLES) {
                float size = (isTouchInput() ? 18 : 14) * inverseZoom;
                int p = obstacleCount++ * 4;
                edgeLabelObstacles[p] = handleX(edgeCurve, handle) - size * .5f;
                edgeLabelObstacles[p + 1] = handleY(edgeCurve, handle) - size * .5f;
                edgeLabelObstacles[p + 2] = size; edgeLabelObstacles[p + 3] = size;
            }
            long before = edge.labelLayout.layoutCount();
            long obstacleVersion = nodeObstacleRevision * 3 + (editingRoute ? isTouchInput() ? 2 : 1 : 0);
            EdgeLabelLayout.Placement placement = edge.labelLayout.place(obstacleVersion, edgeCurve,
                edgeLabelObstacles, obstacleCount, labelWidth, labelHeight,
                worldX(8), worldY(8), worldX(getWidth() - 8), worldY(getHeight() - 8), 6 * inverseZoom);
            edgeLabelLayoutCount += edge.labelLayout.layoutCount() - before;
            if (placement == null) { edge.labelHitBox.set(0, 0, 0, 0); return; }
            edge.labelHitBox.set(placement.centerX - labelWidth * .5f, placement.centerY - labelHeight * .5f,
                labelWidth, labelHeight);
            // Tight gaps can force a label outside its curve. A fine leader and
            // anchor dot keep that label associated with its actual connection.
            if (placement.detached) {
                g.line(placement.anchorX, placement.anchorY, placement.leaderX, placement.leaderY,
                    inverseZoom, active ? ui.theme().accent : ui.theme().subtle, alpha * .45f);
                g.roundRect(placement.anchorX - 1.5f * inverseZoom, placement.anchorY - 1.5f * inverseZoom,
                    3 * inverseZoom, 3 * inverseZoom, 1.5f * inverseZoom,
                    active ? ui.theme().accent : ui.theme().subtle, alpha * .65f);
            }
            // A solid themed chip masks the edge beneath the text and remains
            // legible when the closest clear spot lies outside the curve.
            g.roundRect(placement.centerX - labelWidth * .5f, placement.centerY - labelHeight * .5f,
                labelWidth, labelHeight, 6 * inverseZoom, ui.theme().surface, alpha);
            g.border(placement.centerX - labelWidth * .5f, placement.centerY - labelHeight * .5f,
                labelWidth, labelHeight, 6 * inverseZoom, inverseZoom, active ? ui.theme().accent : ui.theme().border, alpha);
            g.text(label, placement.centerX - textWidth * .5f,
                g.centeredTextBaseline(edge.labelHitBox.y, labelHeight, 9, false), 9, ui.theme().muted, alpha);
        } else edge.labelHitBox.set(0, 0, 0, 0);
    }

    private void prepareNodeObstacles() {
        int required = (nodes.size + EDGE_HANDLES.length) * 4;
        if (edgeLabelObstacles.length < required) {
            edgeLabelObstacles = java.util.Arrays.copyOf(edgeLabelObstacles, required);
        }
        boolean changed = nodeObstacleCount != nodes.size;
        for (int i = 0; i < nodes.size; i++) {
            Node node = nodes.get(i); int p = i * 4;
            changed |= edgeLabelObstacles[p] != node.x || edgeLabelObstacles[p + 1] != node.y
                || edgeLabelObstacles[p + 2] != node.width || edgeLabelObstacles[p + 3] != node.height;
            edgeLabelObstacles[p] = node.x; edgeLabelObstacles[p + 1] = node.y;
            edgeLabelObstacles[p + 2] = node.width; edgeLabelObstacles[p + 3] = node.height;
        }
        nodeObstacleCount = nodes.size;
        if (changed) nodeObstacleRevision++;
    }

    /** Override to customize the route-editor overlay without replacing edge rendering. */
    protected void drawEdgeHandles(CanvasGraphics g, Edge edge, float alpha) {
        routeEdge(edge, edgeCurve);
        float inverseZoom = 1 / getZoom();
        g.line(edgeCurve[0], edgeCurve[1], edgeCurve[2], edgeCurve[3], inverseZoom, ui.theme().accent, alpha * .38f);
        g.line(edgeCurve[6], edgeCurve[7], edgeCurve[4], edgeCurve[5], inverseZoom, ui.theme().accent, alpha * .38f);
        for (EdgeHandle handle : EDGE_HANDLES) {
            float cx = handleX(edgeCurve, handle), cy = handleY(edgeCurve, handle);
            float size = (isTouchInput() ? 14 : handle == EdgeHandle.PATH ? 10 : 9) * inverseZoom;
            float radius = handle == EdgeHandle.PATH ? 2 * inverseZoom : size * .5f;
            boolean active = draggingEdgeHandle == handle || hoveredEdgeHandle == handle;
            g.roundRect(cx - size * .5f, cy - size * .5f, size, size, radius,
                active || handle == EdgeHandle.PATH ? ui.theme().accent : ui.theme().surface, alpha);
            g.border(cx - size * .5f, cy - size * .5f, size, size, radius, 1.5f * inverseZoom,
                ui.theme().accent, alpha);
        }
    }

    protected void drawPorts(CanvasGraphics g, Node node, float alpha) {
        float y = node.y + node.height * .5f;
        g.roundRect(node.x - 4, y - 4, 8, 8, 4, ui.theme().surface, alpha);
        g.border(node.x - 4, y - 4, 8, 8, 4, 1.4f, ui.theme().accent, alpha);
        g.roundRect(node.x + node.width - 4, y - 4, 8, 8, 4, ui.theme().accent, alpha);
        g.roundRect(node.centerX() - 4, node.y - 4, 8, 8, 4, ui.theme().surface, alpha);
        g.border(node.centerX() - 4, node.y - 4, 8, 8, 4, 1.4f, ui.theme().accent, alpha);
        g.roundRect(node.centerX() - 4, node.y + node.height - 4, 8, 8, 4, ui.theme().accent, alpha);
    }

    protected void drawArrow(CanvasGraphics g, float x, float y, float tangentX, float tangentY, Color color, float alpha) {
        float angle = (float)Math.atan2(tangentY, tangentX);
        float wing = .62f;
        g.line(x - (float)Math.cos(angle - wing) * 9, y - (float)Math.sin(angle - wing) * 9,
            x, y, 1.8f, color, alpha);
        g.line(x - (float)Math.cos(angle + wing) * 9, y - (float)Math.sin(angle + wing) * 9,
            x, y, 1.8f, color, alpha);
    }

    @Override protected boolean onCanvasPointerDown(float x, float y, int pointer, int button) {
        if (button != Input.Buttons.LEFT) return false;
        pointerWorldX = x; pointerWorldY = y; pointerInside = true;
        downX = x; downY = y; dragMoved = false;
        if (selectedEdge != null && isEditingEnabled()) {
            EdgeHandle handle = hitEdgeHandle(selectedEdge, x, y);
            if (handle != null) {
                draggingEdge = selectedEdge; draggingEdgeHandle = handle;
                edgeDragOffsets[0] = selectedEdge.sourceControlOffsetX;
                edgeDragOffsets[1] = selectedEdge.sourceControlOffsetY;
                edgeDragOffsets[2] = selectedEdge.targetControlOffsetX;
                edgeDragOffsets[3] = selectedEdge.targetControlOffsetY;
                gestureBefore = snapshot();
                viewportChanged(); return true;
            }
        }
        if (selected != null && selection.size == 1 && isEditingEnabled() && resizeHit(selected, x, y)) {
            resizing = true; dragging = selected; resizeTop = selected.y + selected.height; resizeLeft = selected.x;
            gestureBefore = snapshot(); return true;
        }
        Node portNode = isEditingEnabled() && !connectMode ? hitPortNode(x, y) : null;
        if (portNode != null) {
            connectFrom = portNode; connectingPort = hitPort(portNode, x, y); portConnecting = true;
            return true;
        }
        Node node = hitNode(x, y);
        if (node == null) {
            Edge edge = hitEdge(x, y);
            if (edge != null) { selectEdge(edge); return true; }
            if (!shiftDown() && !commandDown()) clearSelection();
            selecting = frameSelectionMode || !isTouchInput() || shiftDown() || commandDown();
            if (selecting) selectionBox.set(x, y, 0, 0);
            connectFrom = null;
            return selecting;
        }
        selectedEdge = null;
        if (connectMode && isEditingEnabled()) {
            if (connectFrom == null) connectFrom = node;
            else {
                if (connectFrom != node) connect(connectFrom, node);
                connectFrom = null;
            }
        } else {
            boolean additive = shiftDown() || commandDown();
            if (!selection.contains(node, true)) {
                if (!additive) selection.clear();
                selection.add(node);
            } else if (commandDown()) {
                selection.removeValue(node, true);
                selected = selection.size == 0 ? null : selection.peek();
                notifySelection();
                ui.requestRendering();
                return true;
            }
            selected = node;
            notifySelection();
            dragging = isEditingEnabled() ? node : null;
            dragOffsetX = x - node.x;
            dragOffsetY = y - node.y;
            draggingGroup = selection.size > 1 && selection.contains(node, true);
            dragMoved = false;
            lastDragX = x; lastDragY = y;
            gestureBefore = dragging == null ? null : snapshot();
            if (nodeListener != null) nodeListener.selected(node);
        }
        ui.requestRendering();
        return true;
    }

    @Override protected void onCanvasGestureCancelled() {
        selecting = false;
        selectionBox.set(0, 0, 0, 0);
        dragging = null;
        draggingGroup = false;
        dragMoved = false;
        draggingEdge = null; draggingEdgeHandle = hoveredEdgeHandle = null;
        resizing = portConnecting = false;
        connectFrom = null;
        if (gestureBefore != null) {
            restore(gestureBefore);
            gestureBefore = null;
        }
        viewportChanged();
    }

    @Override protected void onCanvasPointerDragged(float x, float y, int pointer) {
        pointerWorldX = x; pointerWorldY = y;
        if (Math.hypot(x - downX, y - downY) * getZoom() >= 3) dragMoved = true;
        if (draggingEdge != null) {
            if (dragMoved && isEditingEnabled()) {
                float dx = x - downX, dy = y - downY;
                float factor = draggingEdgeHandle == EdgeHandle.PATH ? 4f / 3f : 1;
                boolean source = draggingEdgeHandle != EdgeHandle.TARGET_CONTROL;
                boolean target = draggingEdgeHandle != EdgeHandle.SOURCE_CONTROL;
                setPathOffsets(draggingEdge,
                    edgeDragOffsets[0] + (source ? dx * factor : 0), edgeDragOffsets[1] + (source ? dy * factor : 0),
                    edgeDragOffsets[2] + (target ? dx * factor : 0), edgeDragOffsets[3] + (target ? dy * factor : 0));
                viewportChanged();
            }
            return;
        }
        if (portConnecting) { hovered = hitNode(x, y); viewportChanged(); return; }
        if (selecting) {
            selectionBox.set(Math.min(downX, x), Math.min(downY, y), Math.abs(x - downX), Math.abs(y - downY));
            viewportChanged();
            return;
        }
        if (dragging == null || connectMode) return;
        if (!dragMoved) return;
        if (resizing) {
            dragging.width = Math.max(64, x - resizeLeft);
            dragging.height = Math.max(44, resizeTop - y);
            dragging.y = resizeTop - dragging.height;
            viewportChanged(); return;
        }
        if (draggingGroup) {
            float dx = x - lastDragX, dy = y - lastDragY;
            for (Node node : selection) { node.x += dx; node.y += dy; }
            lastDragX = x; lastDragY = y;
        } else {
            dragging.x = x - dragOffsetX;
            dragging.y = y - dragOffsetY;
        }
        viewportChanged();
    }

    @Override protected void onCanvasPointerUp(float x, float y, int pointer, int button) {
        if (draggingEdge != null) {
            if (snapEnabled && dragMoved && isEditingEnabled()) {
                routeEdge(draggingEdge, edgeCurve);
                float hx = handleX(edgeCurve, draggingEdgeHandle), hy = handleY(edgeCurve, draggingEdgeHandle);
                float dx = snap(hx) - hx, dy = snap(hy) - hy;
                float factor = draggingEdgeHandle == EdgeHandle.PATH ? 4f / 3f : 1;
                boolean source = draggingEdgeHandle != EdgeHandle.TARGET_CONTROL;
                boolean target = draggingEdgeHandle != EdgeHandle.SOURCE_CONTROL;
                setPathOffsets(draggingEdge,
                    draggingEdge.sourceControlOffsetX + (source ? dx * factor : 0),
                    draggingEdge.sourceControlOffsetY + (source ? dy * factor : 0),
                    draggingEdge.targetControlOffsetX + (target ? dx * factor : 0),
                    draggingEdge.targetControlOffsetY + (target ? dy * factor : 0));
            }
            draggingEdge = null; draggingEdgeHandle = null;
            if (gestureBefore != null) { record(gestureBefore); gestureBefore = null; }
        }
        if (portConnecting) {
            Node target = hitPortNode(x, y);
            if (target == null) target = hitNode(x, y);
            if (dragMoved && target != null && target != connectFrom) {
                Edge edge = connect(connectFrom, connectingPort, target, hitPort(target, x, y), "");
                selectEdge(edge);
            }
            portConnecting = false; connectFrom = null; connectingPort = Port.AUTO;
            viewportChanged(); return;
        }
        boolean clicked = !dragMoved && !selecting;
        if (selecting) {
            for (Node node : nodes) if (selectionBox.overlaps(nodeBounds(node)) && !selection.contains(node, true)) selection.add(node);
            selecting = false;
            selected = selection.size == 0 ? null : selection.peek();
            notifySelection();
        }
        if (dragging != null) {
            if (snapEnabled && dragMoved) {
                if (resizing) {
                    dragging.width = Math.max(64, snap(dragging.width));
                    dragging.height = Math.max(44, snap(dragging.height)); dragging.y = resizeTop - dragging.height;
                } else {
                    float dx = snap(dragging.x) - dragging.x, dy = snap(dragging.y) - dragging.y;
                    for (Node node : selection) { node.x += dx; node.y += dy; }
                }
            }
            dragging = null; draggingGroup = false; resizing = false;
            if (gestureBefore != null) { record(gestureBefore); gestureBefore = null; }
        }
        if (clicked && !connectMode) {
            long now = TimeUtils.millis();
            boolean same = selectedEdge != null ? selectedEdge == lastTappedEdge : selected != null && selected == lastTapped;
            if (same && now - lastTapAt < 350 && Math.hypot(x - lastTapX, y - lastTapY) * getZoom() < 12) {
                editSelection(); lastTapAt = 0;
            } else {
                lastTapAt = now; lastTapped = selected; lastTappedEdge = selectedEdge; lastTapX = x; lastTapY = y;
            }
        }
        viewportChanged();
    }

    @Override protected void onCanvasPointerMoved(float x, float y) {
        pointerWorldX = x; pointerWorldY = y; pointerInside = true;
        EdgeHandle handle = selectedEdge != null && isEditingEnabled() ? hitEdgeHandle(selectedEdge, x, y) : null;
        Node node = hitNode(x, y);
        Edge edge = node == null ? hitEdge(x, y) : null;
        if (node != hovered || edge != hoveredEdge || handle != hoveredEdgeHandle || (connectMode || portConnecting) && connectFrom != null) {
            hovered = node; hoveredEdge = edge; hoveredEdgeHandle = handle; ui.requestRendering();
        }
    }

    @Override protected void onCanvasPointerExit() { pointerInside = false; if (hovered != null || hoveredEdge != null || hoveredEdgeHandle != null || connectFrom != null) { hovered = null; hoveredEdge = null; hoveredEdgeHandle = null; ui.requestRendering(); } }

    /** Exposes pointer feedback to custom flow-symbol renderers. */
    protected boolean isNodeHovered(Node node) { return hovered == node; }
    protected boolean isConnectionSource(Node node) { return connectFrom == node; }
    protected boolean isNodeSelected(Node node) { return selection.contains(node, true) || selected == node; }

    protected boolean isEditingEnabled() { return true; }

    /** Hook for specialized graphs to clear transient layout flags after restore. */
    protected void graphRestored() { }

    /**
     * Called once after a committed graph-model edit, undo, or redo. Viewport
     * changes and selection-only updates do not invoke this hook. Specialized
     * editors can use it to persist one complete edit without observing every
     * pointer-move frame.
     */
    protected void graphChanged() { }

    @Override protected boolean onCanvasContextMenu(float x, float y) {
        if (getStage() == null) return false;
        Node node = hitNode(x, y);
        if (selectedEdge != null && isEditingEnabled() && hitEdgeHandle(selectedEdge, x, y) != null) { /* Keep the visible handle's edge selected. */ }
        else if (node != null && !selection.contains(node, true)) select(node);
        else if (node == null) {
            Edge edge = hitEdge(x, y);
            if (edge != null) selectEdge(edge); else clearSelection();
        }
        boolean editable = isEditingEnabled();
        Vector2 point = localToStageCoordinates(new Vector2(getPanX() + x * getZoom(), getPanY() + y * getZoom()));
        ui.overlays().contextMenu(point.x, point.y,
            UiOverlays.MenuItem.action(ui.tr("graph.addNode"), () -> addNodeAt(x, y)).disabled(!editable),
            UiOverlays.MenuItem.action(ui.tr(selectedEdge == null ? "graph.editNode" : "graph.editEdge"), this::editSelection)
                .shortcut("F2").disabled(!editable || selected == null && selectedEdge == null),
            UiOverlays.MenuItem.action(ui.tr("graph.resetPath"), this::resetSelectedEdgePath)
                .disabled(!editable || selectedEdge == null || !selectedEdge.hasCustomPath()),
            UiOverlays.MenuItem.action(ui.tr("graph.duplicate"), this::duplicateSelection).shortcut("Ctrl+D")
                .disabled(!editable || selection.size == 0),
            UiOverlays.MenuItem.action(ui.tr("graph.delete"), this::removeSelection).shortcut("Delete")
                .disabled(!editable || selection.size == 0 && selectedEdge == null),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.action(ui.tr("input.copy"), this::copySelection).shortcut("Ctrl+C").disabled(selection.size == 0),
            UiOverlays.MenuItem.action(ui.tr("input.paste"), this::pasteSelection).shortcut("Ctrl+V").disabled(!editable || clipboard.size == 0),
            UiOverlays.MenuItem.action(ui.tr("graph.undo"), this::undo).shortcut("Ctrl+Z").disabled(!editable || !canUndo()),
            UiOverlays.MenuItem.action(ui.tr("graph.redo"), this::redo).shortcut("Ctrl+Shift+Z").disabled(!editable || !canRedo()),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.toggle(ui.tr("graph.boxSelect"), frameSelectionMode, this::frameSelectionMode),
            UiOverlays.MenuItem.action(ui.tr("graph.select"), this::selectAll).shortcut("Ctrl+A"),
            UiOverlays.MenuItem.action(ui.tr("graph.fit"), this::fitToContent).shortcut("Ctrl+F"));
        return true;
    }

    /** Creates and opens an editable node. Applications can override the factory for custom node types. */
    public Node addNodeAt(float x, float y) {
        if (!isEditingEnabled()) return null;
        Node node = createNodeAt(x, y);
        select(node); editSelection(); return node;
    }
    protected Node createNodeAt(float x, float y) {
        return addNode(uniqueCopyId("node"), ui.tr("graph.newNode"), x - 88, y - 36);
    }

    protected boolean handleKey(int key) {
        boolean command = commandDown();
        if (command) {
            if (key == Input.Keys.A) { selectAll(); return true; }
            if (key == Input.Keys.C) { copySelection(); return true; }
            if (key == Input.Keys.F) { fitToContent(); return true; }
        }
        if (key == Input.Keys.ESCAPE) {
            onCanvasGestureCancelled(); clearSelection(); return true;
        }
        if (!isEditingEnabled()) return false;
        if (command) {
            if (key == Input.Keys.Z) return shiftDown() ? redo() : undo();
            if (key == Input.Keys.Y || key == Input.Keys.R) return redo();
            if (key == Input.Keys.V) { pasteSelection(); return true; }
            if (key == Input.Keys.D) { duplicateSelection(); return true; }
            if (key == Input.Keys.G) { arrangeGrid(); return true; }
            if (key == Input.Keys.L) { return alignSelection(Alignment.LEFT); }
            if (key == Input.Keys.E) { return distributeSelection(Distribution.HORIZONTAL); }
        }
        switch (key) {
            case Input.Keys.BACKSPACE:
            case Input.Keys.FORWARD_DEL: removeSelection(); return true;
            case Input.Keys.F2: case Input.Keys.ENTER: return editSelection();
            case Input.Keys.INSERT: addNodeAt(worldX(getWidth() * .5f), worldY(getHeight() * .5f)); return true;
            case Input.Keys.LEFT: case Input.Keys.RIGHT: case Input.Keys.UP: case Input.Keys.DOWN:
                nudge(key); return true;
            default: return false;
        }
    }

    private void nudge(int key) {
        if (selection.size == 0) return;
        Snapshot before = snapshot();
        float amount = shiftDown() ? snap * 4 : snap;
        float dx = key == Input.Keys.LEFT ? -amount : key == Input.Keys.RIGHT ? amount : 0;
        float dy = key == Input.Keys.DOWN ? -amount : key == Input.Keys.UP ? amount : 0;
        for (Node node : selection) { node.x += dx; node.y += dy; }
        record(before); viewportChanged();
    }

    protected final String uniqueCopyId(String base) {
        String id;
        do { id = base + "_copy" + nextCopy++; } while (findNode(id) != null);
        return id;
    }
    private Node findNode(String id) { for (Node node : nodes) if (node.id.equals(id)) return node; return null; }
    private float snap(float value) { return Math.round(value / snap) * snap; }
    private boolean shiftDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)); }
    private boolean commandDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SYM)); }
    private Snapshot snapshot() { return new Snapshot(nodes, edges, selection, selected, selectedEdge); }
    private void record(Snapshot before) {
        if (mutationDepth > 0) return;
        if (before == null || before.same(snapshot())) return;
        undo.add(before);
        if (undo.size > 100) undo.removeIndex(0);
        redo.clear();
        graphChanged();
    }

    /**
     * Records a model mutation performed by a specialized graph (for example a
     * flowchart auto-layout). Keeping this transaction here makes layout edits
     * participate in the same undo/redo history as node drags and connections.
     */
    protected final void recordGraphMutation(Runnable mutation) {
        if (mutation == null) return;
        Snapshot before = snapshot();
        mutationDepth++;
        try { mutation.run(); }
        finally { mutationDepth--; }
        record(before);
        viewportChanged();
    }
    private void restore(Snapshot state) {
        nodes.clear(); edges.clear(); selection.clear(); selected = dragging = connectFrom = hovered = null;
        selectedEdge = hoveredEdge = null;
        draggingEdge = null; draggingEdgeHandle = hoveredEdgeHandle = null;
        gestureBefore = null;
        draggingGroup = selecting = resizing = portConnecting = false;
        selectionBox.set(0, 0, 0, 0);
        Map<String, Node> byId = new HashMap<String, Node>();
        for (NodeState nodeState : state.nodes) { Node node = nodeState.create(); nodes.add(node); byId.put(node.id, node); }
        for (EdgeState edgeState : state.edges) {
            Node from = byId.get(edgeState.from), to = byId.get(edgeState.to);
            if (from != null && to != null) edges.add(edgeState.create(from, to));
        }
        // Preserve the editor selection when a gesture is cancelled or an edit is
        // undone. Rebuilding the graph used to clear these references, making a
        // pinch takeover feel like a second edit and breaking follow-up drags.
        for (String id : state.selection) {
            Node node = byId.get(id);
            if (node != null && !selection.contains(node, true)) selection.add(node);
        }
        selected = state.selected == null ? null : byId.get(state.selected);
        if (selected == null && selection.size > 0) selected = selection.peek();
        if (state.selectedEdge >= 0 && state.selectedEdge < edges.size) selectedEdge = edges.get(state.selectedEdge);
        graphRestored();
    }

    private Rectangle nodeBounds(Node node) { return new Rectangle(node.x, node.y, node.width, node.height); }

    private Node hitNode(float x, float y) {
        for (int i = nodes.size - 1; i >= 0; i--) {
            Node node = nodes.get(i);
            if (NodeHitTest.contains(node, x, y)) return node;
        }
        return null;
    }

    private void requireNode(Node node) {
        if (node == null || !nodes.contains(node, true)) throw new IllegalArgumentException("Node is not in this graph");
    }
    private void requireEdge(Edge edge) {
        if (edge == null || !edges.contains(edge, true)) throw new IllegalArgumentException("Edge is not in this graph");
    }
    private boolean resizeHit(Node node, float x, float y) {
        float radius = (isTouchInput() ? 14 : 8) / getZoom();
        return Math.abs(x - node.x - node.width) <= radius && Math.abs(y - node.y) <= radius;
    }
    private Node hitPortNode(float x, float y) {
        for (int i = nodes.size - 1; i >= 0; i--) if (hitPort(nodes.get(i), x, y) != Port.AUTO) return nodes.get(i);
        return null;
    }
    private Port hitPort(Node node, float x, float y) {
        // At far zoom-out, enlarged screen-space targets must not swallow the
        // center of a small node: the body still needs to select and drag.
        float radius = Math.min((isTouchInput() ? 16 : 9) / getZoom(), Math.min(node.width, node.height) * .28f);
        for (Port port : PORTS) {
            float dx = x - portX(node, port), dy = y - portY(node, port);
            if (dx * dx + dy * dy <= radius * radius) return port;
        }
        return Port.AUTO;
    }
    private static float portX(Node node, Port port) {
        return port == Port.LEFT ? node.x : port == Port.RIGHT ? node.x + node.width : node.centerX();
    }
    private static float portY(Node node, Port port) {
        return port == Port.BOTTOM ? node.y : port == Port.TOP ? node.y + node.height : node.centerY();
    }
    /**
     * A custom router can override this while retaining selection and editing.
     * Begin with super.routeEdge so persistent user control offsets participate
     * in the customized cubic. All drawing and hit tests use this same hook.
     */
    protected void routeEdge(Edge edge, float[] out) { curve(edge, out); }

    /** Customize alongside drawEdgeHandles when providing a different handle appearance. */
    protected EdgeHandle hitEdgeHandle(Edge edge, float x, float y) {
        routeEdge(edge, edgeCurve);
        float radius = (isTouchInput() ? 20 : 10) / getZoom();
        float closest = radius * radius;
        EdgeHandle nearest = null;
        // Enlarged touch targets can overlap. Pick the closest visible handle
        // rather than allowing the midpoint target to swallow both controls.
        for (int i = EDGE_HANDLES.length - 1; i >= 0; i--) {
            EdgeHandle handle = EDGE_HANDLES[i];
            float dx = x - handleX(edgeCurve, handle), dy = y - handleY(edgeCurve, handle);
            float distance = dx * dx + dy * dy;
            if (distance <= closest && (nearest == null || distance < closest)) { nearest = handle; closest = distance; }
        }
        return nearest;
    }

    private static float handleX(float[] p, EdgeHandle handle) {
        return handle == EdgeHandle.SOURCE_CONTROL ? p[2] : handle == EdgeHandle.TARGET_CONTROL ? p[4]
            : (p[0] + 3 * p[2] + 3 * p[4] + p[6]) * .125f;
    }
    private static float handleY(float[] p, EdgeHandle handle) {
        return handle == EdgeHandle.SOURCE_CONTROL ? p[3] : handle == EdgeHandle.TARGET_CONTROL ? p[5]
            : (p[1] + 3 * p[3] + 3 * p[5] + p[7]) * .125f;
    }
    private static void setPathOffsets(Edge edge, float sourceX, float sourceY, float targetX, float targetY) {
        edge.sourceControlOffsetX = sourceX; edge.sourceControlOffsetY = sourceY;
        edge.targetControlOffsetX = targetX; edge.targetControlOffsetY = targetY;
        edge.labelHitBox.set(0, 0, 0, 0);
    }
    private static void requireFinite(float... values) {
        for (float value : values) if (Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException("Edge coordinates must be finite");
    }
    private Rectangle edgeBounds(Edge edge) {
        routeEdge(edge, edgeCurve);
        float minX = edgeCurve[0], maxX = edgeCurve[0], minY = edgeCurve[1], maxY = edgeCurve[1];
        for (int i = 1; i <= EDGE_SEGMENTS; i++) {
            float t = i / (float)EDGE_SEGMENTS, inv = 1 - t;
            float px = inv * inv * inv * edgeCurve[0] + 3 * inv * inv * t * edgeCurve[2]
                + 3 * inv * t * t * edgeCurve[4] + t * t * t * edgeCurve[6];
            float py = inv * inv * inv * edgeCurve[1] + 3 * inv * inv * t * edgeCurve[3]
                + 3 * inv * t * t * edgeCurve[5] + t * t * t * edgeCurve[7];
            minX = Math.min(minX, px); maxX = Math.max(maxX, px);
            minY = Math.min(minY, py); maxY = Math.max(maxY, py);
        }
        return new Rectangle(minX, minY, maxX - minX, maxY - minY);
    }
    /** Shares the exact routed cubic between drawing, selection, and hit testing. */
    static void curve(Edge edge, float[] out) {
        float dx = edge.to.centerX() - edge.from.centerX(), dy = edge.to.centerY() - edge.from.centerY();
        boolean vertical = Math.abs(dy) > Math.abs(dx) * .65f;
        Port from = edge.fromPort == Port.AUTO ? vertical ? (dy >= 0 ? Port.TOP : Port.BOTTOM) : (dx >= 0 ? Port.RIGHT : Port.LEFT) : edge.fromPort;
        Port to = edge.toPort == Port.AUTO ? vertical ? (dy >= 0 ? Port.BOTTOM : Port.TOP) : (dx >= 0 ? Port.LEFT : Port.RIGHT) : edge.toPort;
        out[0] = portX(edge.from, from); out[1] = portY(edge.from, from);
        out[6] = portX(edge.to, to); out[7] = portY(edge.to, to);
        float bend = Math.max(34, (float)Math.hypot(out[6] - out[0], out[7] - out[1]) * .42f);
        out[2] = out[0] + (from == Port.RIGHT ? bend : from == Port.LEFT ? -bend : 0);
        out[3] = out[1] + (from == Port.TOP ? bend : from == Port.BOTTOM ? -bend : 0);
        out[4] = out[6] + (to == Port.RIGHT ? bend : to == Port.LEFT ? -bend : 0);
        out[5] = out[7] + (to == Port.TOP ? bend : to == Port.BOTTOM ? -bend : 0);
        out[2] += edge.sourceControlOffsetX; out[3] += edge.sourceControlOffsetY;
        out[4] += edge.targetControlOffsetX; out[5] += edge.targetControlOffsetY;
    }
    private Edge hitEdge(float x, float y) {
        float tolerance = (isTouchInput() ? 14 : 7) / getZoom();
        for (int i = edges.size - 1; i >= 0; i--) {
            Edge edge = edges.get(i); routeEdge(edge, edgeCurve);
            if (edge.labelHitBox.width > 0 && edge.labelHitBox.contains(x, y)) return edge;
            if (nearCurve(edgeCurve, x, y, tolerance)) return edge;
        }
        return null;
    }
    static boolean nearCurve(float[] p, float x, float y, float tolerance) {
        float lastX = p[0], lastY = p[1];
        for (int i = 1; i <= EDGE_SEGMENTS; i++) {
            float t = i / (float)EDGE_SEGMENTS, inv = 1 - t;
            float px = inv * inv * inv * p[0] + 3 * inv * inv * t * p[2] + 3 * inv * t * t * p[4] + t * t * t * p[6];
            float py = inv * inv * inv * p[1] + 3 * inv * inv * t * p[3] + 3 * inv * t * t * p[5] + t * t * t * p[7];
            float dx = px - lastX, dy = py - lastY, length = dx * dx + dy * dy;
            float u = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - lastX) * dx + (y - lastY) * dy) / length));
            float ox = x - lastX - u * dx, oy = y - lastY - u * dy;
            if (ox * ox + oy * oy <= tolerance * tolerance) return true;
            lastX = px; lastY = py;
        }
        return false;
    }

    public interface NodeListener { void selected(Node node); }
    public interface SelectionListener { void changed(Array<Node> selection); }
    public interface EditListener {
        void editNode(UiNodeGraph graph, Node node);
        void editEdge(UiNodeGraph graph, Edge edge);
    }

    private void notifySelection() { if (selectionListener != null) selectionListener.changed(getSelection()); }

    private static final class Snapshot {
        final List<NodeState> nodes = new ArrayList<NodeState>();
        final List<EdgeState> edges = new ArrayList<EdgeState>();
        final List<String> selection = new ArrayList<String>();
        final String selected;
        final int selectedEdge;
        Snapshot(Array<Node> sourceNodes, Array<Edge> sourceEdges,
                 Array<Node> sourceSelection, Node sourceSelected, Edge sourceSelectedEdge) {
            for (Node node : sourceNodes) nodes.add(new NodeState(node));
            for (Edge edge : sourceEdges) edges.add(new EdgeState(edge));
            if (sourceSelection != null) {
                for (Node node : sourceSelection) if (node != null) selection.add(node.id);
            }
            selected = sourceSelected == null ? null : sourceSelected.id;
            selectedEdge = sourceEdges.indexOf(sourceSelectedEdge, true);
        }
        boolean same(Snapshot other) {
            if (nodes.size() != other.nodes.size() || edges.size() != other.edges.size()) return false;
            for (int i = 0; i < nodes.size(); i++) if (!nodes.get(i).same(other.nodes.get(i))) return false;
            for (int i = 0; i < edges.size(); i++) if (!edges.get(i).same(other.edges.get(i))) return false;
            if (selected == null ? other.selected != null : !selected.equals(other.selected)) return false;
            if (selectedEdge != other.selectedEdge) return false;
            if (!selection.equals(other.selection)) return false;
            return true;
        }
    }
    private static final class NodeState {
        final String id, title, subtitle; final float x, y, width, height; final Shape shape; final Color color;
        NodeState(Node node) { id = node.id; title = node.title; subtitle = node.subtitle; x = node.x; y = node.y; width = node.width; height = node.height; shape = node.shape; color = node.color == null ? null : new Color(node.color); }
        boolean same(NodeState other) {
            return id.equals(other.id) && title.equals(other.title) && subtitle.equals(other.subtitle)
                && x == other.x && y == other.y && width == other.width && height == other.height && shape == other.shape
                && (color == null ? other.color == null : other.color != null && color.equals(other.color));
        }
        Node create() { Node node = new Node(id, title, subtitle, x, y); node.width = width; node.height = height; node.shape = shape; node.color = color == null ? null : new Color(color); return node; }
    }
    private static final class EdgeState {
        final String from, to, label; final Color color; final Port fromPort, toPort;
        final float sourceX, sourceY, targetX, targetY;
        EdgeState(Edge edge) {
            from = edge.from.id; to = edge.to.id; label = edge.label;
            color = edge.color == null ? null : new Color(edge.color); fromPort = edge.fromPort; toPort = edge.toPort;
            sourceX = edge.sourceControlOffsetX; sourceY = edge.sourceControlOffsetY;
            targetX = edge.targetControlOffsetX; targetY = edge.targetControlOffsetY;
        }
        boolean same(EdgeState other) {
            return from.equals(other.from) && to.equals(other.to) && label.equals(other.label) && fromPort == other.fromPort && toPort == other.toPort
                && sourceX == other.sourceX && sourceY == other.sourceY && targetX == other.targetX && targetY == other.targetY
                && (color == null ? other.color == null : other.color != null && color.equals(other.color));
        }
        Edge create(Node fromNode, Node toNode) {
            Edge edge = new Edge(fromNode, toNode, label).color(color);
            edge.fromPort = fromPort; edge.toPort = toPort;
            setPathOffsets(edge, sourceX, sourceY, targetX, targetY);
            return edge;
        }
    }

    public static class Node {
        public final String id;
        public String title;
        public String subtitle;
        public float x, y, width = 176, height = 72;
        public Color color;
        public Shape shape = Shape.CARD;
        private final TextFit titleFit = new TextFit(), subtitleFit = new TextFit();

        public Node(String id, String title, String subtitle, float x, float y) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.x = x; this.y = y;
        }

        public Node size(float width, float height) { this.width = Math.max(64, width); this.height = Math.max(44, height); return this; }
        public Node color(Color color) { this.color = color == null ? null : new Color(color); return this; }
        public Node shape(Shape shape) { this.shape = shape == null ? Shape.CARD : shape; return this; }
        public float centerX() { return x + width * .5f; }
        public float centerY() { return y + height * .5f; }
    }

    private static final class TextFit {
        String source, result;
        float width, size, zoom;
        long fontGeneration;
    }

    public static class Edge {
        public final Node from, to;
        public String label;
        public Color color;
        public Port fromPort = Port.AUTO, toPort = Port.AUTO;
        private float sourceControlOffsetX, sourceControlOffsetY, targetControlOffsetX, targetControlOffsetY;
        private final Rectangle labelHitBox = new Rectangle();
        private final TextFit labelFit = new TextFit();
        private final EdgeLabelLayout.Cache labelLayout = new EdgeLabelLayout.Cache();
        public Edge(Node from, Node to, String label) { this.from = from; this.to = to; this.label = label == null ? "" : label; }
        public Edge color(Color color) { this.color = color == null ? null : new Color(color); return this; }
        public boolean hasCustomPath() {
            return sourceControlOffsetX != 0 || sourceControlOffsetY != 0 || targetControlOffsetX != 0 || targetControlOffsetY != 0;
        }
        public float getSourceControlOffsetX() { return sourceControlOffsetX; }
        public float getSourceControlOffsetY() { return sourceControlOffsetY; }
        public float getTargetControlOffsetX() { return targetControlOffsetX; }
        public float getTargetControlOffsetY() { return targetControlOffsetY; }
    }
}
