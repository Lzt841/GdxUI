package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiOverlays.MenuItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Editable, touch/mouse mind map with arbitrary-depth branches, collapse,
 * multi-selection, group dragging, grid snapping, keyboard editing, layout,
 * fit-to-content and undo/redo. Tree content is independent of visible nodes,
 * so folded descendants are retained and restore without losing edits.
 */
public class UiMindMap extends UiCanvas implements UiKeyboardCapture {
    public enum Layout { LEFT_TO_RIGHT, TOP_TO_BOTTOM }
    /** The center adopts a branch; the leading/trailing strips reorder siblings. */
    public enum DropPosition { CHILD, BEFORE, AFTER }

    private final Array<MindNode> roots = new Array<MindNode>();
    private final Array<MindNode> nodes = new Array<MindNode>();
    private final Array<MindNode> selected = new Array<MindNode>();
    private final Array<Snapshot> undo = new Array<Snapshot>();
    private final Array<Snapshot> redo = new Array<Snapshot>();
    private final Array<NodeState> clipboard = new Array<NodeState>();
    private final Rectangle selectionBox = new Rectangle();
    private Layout layout = Layout.LEFT_TO_RIGHT;
    private boolean selecting, dragging, dragMoved, snapEnabled = true;
    private float snap = 16, downX, downY, dragX, dragY;
    private float depthGap = 260, siblingGap = 34, rootGap = 80;
    private float rootWidth = 216, childWidth = 188, nodeHeight = 68;
    private MindNode hovered;
    private MindNode dragAnchor, pressedFold;
    private final Array<MindNode> dragNodes = new Array<MindNode>();
    private final Array<MindNode> dragRoots = new Array<MindNode>();
    private DropPreview dropPreview;
    private boolean branchDragEnabled = true, autoLayoutBranchMoves = true;
    private float dropZoneFraction = .25f, branchDragThreshold = 12f;
    private BranchMovePolicy branchMovePolicy;
    private BranchMoveListener branchMoveListener;
    private boolean frameSelectionMode;
    private MindNode lastClicked;
    private long lastClickNanos;
    private float lastClickX, lastClickY;
    private Snapshot gestureBefore;
    private int nextCopy = 1;
    private boolean framePending;
    private MindMapListener mapListener;
    private final Array<MindNode> drawNodes = new Array<MindNode>();
    private final Rectangle drawTextBounds = new Rectangle();
    private CanvasGraphics drawingGraphics;
    private final GraphTextLayout.Measure titleMeasure = text -> drawingGraphics.textMediumWidth(text, 12);
    private final GraphTextLayout.Measure detailMeasure = text -> drawingGraphics.textWidth(text, 9);
    private long textLayoutCount;

    public UiMindMap(UiContext ui) {
        super(ui);
        setName("ui-mind-map");
        addListener(new com.badlogic.gdx.scenes.scene2d.InputListener() {
            @Override public boolean keyDown(com.badlogic.gdx.scenes.scene2d.InputEvent event, int keycode) { return handleKey(keycode); }
        });
    }

    public Array<MindNode> getRoots() { return new Array<MindNode>(roots); }
    /** Returns all model nodes, including descendants currently folded away. */
    public Array<MindNode> getNodes() { return new Array<MindNode>(nodes); }
    public Array<MindNode> getVisibleNodes() {
        Array<MindNode> result = new Array<MindNode>();
        for (MindNode root : roots) collectVisible(root, result);
        return result;
    }
    public Array<MindNode> getSelection() { return new Array<MindNode>(selected); }
    /** Text-fitting work only; panning an unchanged map performs no repeated fit. */
    public long getTextLayoutCount() { return textLayoutCount; }
    public MindNode getSelectedNode() { return selected.size == 1 ? selected.first() : null; }
    public Layout getLayout() { return layout; }
    public boolean isSnapEnabled() { return snapEnabled; }
    public UiMindMap snap(boolean enabled) { snapEnabled = enabled; return this; }
    /** Enables box selection for an empty-space drag on touch devices. */
    public UiMindMap frameSelectionMode(boolean value) { frameSelectionMode = value; return this; }
    public boolean isFrameSelectionMode() { return frameSelectionMode; }
    public boolean isBranchDragEnabled() { return branchDragEnabled; }
    public boolean isAutoLayoutBranchMoves() { return autoLayoutBranchMoves; }
    public float getDropZoneFraction() { return dropZoneFraction; }
    public float getBranchDragThreshold() { return branchDragThreshold; }
    /** Disables structural drop targets while retaining ordinary free-position branch dragging. */
    public UiMindMap branchDragEnabled(boolean value) { branchDragEnabled = value; if (!value) dropPreview = null; return this; }
    /** Reflows the tree after structural moves; disabled moves keep their current world positions. */
    public UiMindMap autoLayoutBranchMoves(boolean value) { autoLayoutBranchMoves = value; return this; }
    /** Fraction at each leading/trailing edge reserved for sibling insertion (between 0 and .5). */
    public UiMindMap dropZoneFraction(float value) {
        if (!(value > 0) || value >= .5f || Float.isInfinite(value)) throw new IllegalArgumentException("Drop edge fraction must be between 0 and .5");
        dropZoneFraction = value; return this;
    }
    /** Minimum screen-space drag distance before a structural move can be proposed. */
    public UiMindMap branchDragThreshold(float pixels) {
        requireNonNegativeFinite(pixels, "Branch drag threshold"); branchDragThreshold = pixels; return this;
    }
    /** The policy is queried during preview and commit and should be free of side effects. */
    public UiMindMap branchMovePolicy(BranchMovePolicy policy) { branchMovePolicy = policy; return this; }
    public UiMindMap onBranchMoved(BranchMoveListener listener) { branchMoveListener = listener; return this; }
    /** Current immutable drag proposal, or null when dragging over empty space. */
    public DropPreview getDropPreview() { return dropPreview; }
    /** Shift+Tab and Ctrl/Cmd+Tab remain available for leaving the editor. */
    @Override public boolean capturesTab(boolean shiftDown) { return !shiftDown && selected.size == 1; }

    public void selectNode(MindNode node) {
        if (node != null) requireNode(node);
        selected.clear(); if (node != null) selected.add(node); viewportChanged();
    }

    /** Replaces multi-selection without exposing the mutable internal selection array. */
    public void selectNodes(MindNode... values) {
        if (values != null) for (MindNode node : values) if (node != null) requireNode(node);
        selected.clear();
        if (values != null) for (MindNode node : values) if (node != null && !selected.contains(node, true)) selected.add(node);
        viewportChanged();
    }

    /** Opens the shared editor; callers may override the surface while keeping commands intact. */
    public boolean editSelection() {
        if (selected.size != 1) return false;
        requestNodeEditor(selected.first()); return true;
    }

    protected void requestNodeEditor(MindNode node) {
        if (getStage() == null) return;
        final String id = node.id;
        GraphEditSupport.edit(ui, ui.tr("graph.editNode"), node.title, node.note, (title, note) -> {
            MindNode current = find(id); if (current != null) edit(current, title, note);
        });
    }

    /** Adds a new selected root exactly at the requested world-space position. */
    public MindNode createRoot(float x, float y) {
        Snapshot before = snapshot();
        MindNode node = new MindNode(uniqueCopyId("idea"), ui.tr("graph.newIdea"), null);
        node.width = rootWidth; node.height = nodeHeight;
        node.x = snapEnabled ? snap(x) : x; node.y = snapEnabled ? snap(y) : y;
        nodes.add(node); roots.add(node); selected.clear(); selected.add(node);
        record(before); viewportChanged(); requestNodeEditor(node); return node;
    }

    /** Adds and starts editing a child of the single selected node (Tab). */
    public MindNode createChild() {
        if (selected.size != 1) return null;
        MindNode parent = selected.first();
        MindNode child = addChild(parent, uniqueCopyId(parent.id + "_child"), ui.tr("graph.newIdea"));
        selectNode(child); requestNodeEditor(child); return child;
    }

    /** Adds and starts editing a sibling of the single selected node (Enter). */
    public MindNode createSibling() {
        if (selected.size != 1) return null;
        MindNode sibling = selected.first();
        MindNode next = addSibling(sibling, uniqueCopyId(sibling.id + "_sibling"), ui.tr("graph.newIdea"));
        selectNode(next); requestNodeEditor(next); return next;
    }
    public float getDepthGap() { return depthGap; }
    public float getSiblingGap() { return siblingGap; }
    public float getRootGap() { return rootGap; }
    public float getRootNodeWidth() { return rootWidth; }
    public float getChildNodeWidth() { return childWidth; }
    public float getNodeHeight() { return nodeHeight; }
    /** Configures separation between levels, siblings, and separate root branches. */
    public UiMindMap layoutSpacing(float depthGap, float siblingGap, float rootGap) {
        requireNonNegativeFinite(depthGap, "Depth gap");
        requireNonNegativeFinite(siblingGap, "Sibling gap");
        requireNonNegativeFinite(rootGap, "Root gap");
        this.depthGap = depthGap; this.siblingGap = siblingGap; this.rootGap = rootGap;
        arrange(layout); return this;
    }
    /** Configures default root/child node geometry used by automatic layouts. */
    public UiMindMap nodeSize(float rootWidth, float childWidth, float height) {
        requirePositiveFinite(rootWidth, "Root width");
        requirePositiveFinite(childWidth, "Child width");
        requirePositiveFinite(height, "Node height");
        this.rootWidth = rootWidth; this.childWidth = childWidth; this.nodeHeight = height;
        arrange(layout); return this;
    }
    /** Receives structural edits and undo/redo notifications for persistence or collaboration. */
    public UiMindMap onMapChanged(MindMapListener listener) { mapListener = listener; return this; }
    public UiMindMap snapSize(float value) {
        if (!(value > 0) || Float.isNaN(value) || Float.isInfinite(value)) throw new IllegalArgumentException("Snap size must be positive and finite");
        snap = value; return this;
    }

    public MindNode addRoot(String id, String title) {
        requireUniqueId(id);
        Snapshot before = snapshot();
        MindNode node = new MindNode(id, title, null);
        roots.add(node); nodes.add(node);
        layoutNodes(layout); record(before); viewportChanged();
        return node;
    }

    public MindNode addChild(MindNode parent, String id, String title) {
        requireNode(parent); requireUniqueId(id);
        Snapshot before = snapshot();
        MindNode node = new MindNode(id, title, parent);
        parent.children.add(node); nodes.add(node);
        parent.collapsed = false;
        layoutNodes(layout); record(before); viewportChanged();
        return node;
    }

    public MindNode addSibling(MindNode sibling, String id, String title) {
        requireNode(sibling); requireUniqueId(id);
        Snapshot before = snapshot();
        MindNode node = new MindNode(id, title, sibling.parent);
        Array<MindNode> siblings = sibling.parent == null ? roots : sibling.parent.children;
        siblings.insert(siblings.indexOf(sibling, true) + 1, node); nodes.add(node);
        if (sibling.parent != null) sibling.parent.collapsed = false;
        layoutNodes(layout); record(before); viewportChanged(); return node;
    }

    /**
     * Moves a branch to a parent (null means the root list). The insertion index
     * addresses the destination after the moving branch has been removed.
     * Foreign nodes, self/descendant parenting, policy vetoes and no-ops return false.
     */
    public boolean reparent(MindNode branch, MindNode parent, int index) {
        Array<MindNode> moving = new Array<MindNode>(); moving.add(branch);
        return applyMove(prepareMove(moving, parent, index), null);
    }

    /** Moves one complete branch relative to another visible or folded model node. */
    public boolean moveBranch(MindNode branch, MindNode target, DropPosition position) {
        Array<MindNode> moving = new Array<MindNode>(); moving.add(branch);
        return applyMove(prepareRelativeMove(moving, target, position), null);
    }

    /** Moves only topmost selected branches, in their original tree order, as one undoable edit. */
    public boolean moveSelection(MindNode target, DropPosition position) {
        return applyMove(prepareRelativeMove(selected, target, position), null);
    }

    public boolean canReparent(MindNode branch, MindNode parent, int index) {
        Array<MindNode> moving = new Array<MindNode>(); moving.add(branch);
        MovePlan plan = prepareMove(moving, parent, index);
        return plan != null && plan.allowed;
    }

    /** Promotes sibling branches to immediately after their current parent. */
    public boolean promoteSelection() {
        return applyMove(promotionPlan(), null);
    }
    public boolean canPromoteSelection() { return executable(promotionPlan()); }
    private MovePlan promotionPlan() {
        Array<MindNode> moving = selectedBranchRoots();
        MindNode parent = commonParent(moving);
        return moving.size == 0 || parent == null ? null : prepareRelativeMove(moving, parent, DropPosition.AFTER);
    }

    /** Nests selected siblings beneath the preceding unselected sibling. */
    public boolean indentSelection() {
        return applyMove(indentationPlan(), null);
    }
    public boolean canIndentSelection() { return executable(indentationPlan()); }
    private MovePlan indentationPlan() {
        Array<MindNode> moving = selectedBranchRoots();
        if (!shareParent(moving)) return null;
        Array<MindNode> siblings = siblingsOf(moving.first());
        int first = siblings.indexOf(moving.first(), true);
        return first <= 0 ? null : prepareRelativeMove(moving, siblings.get(first - 1), DropPosition.CHILD);
    }

    public boolean moveSelectionEarlier() { return shiftSelection(-1); }
    public boolean moveSelectionLater() { return shiftSelection(1); }
    public boolean canMoveSelectionEarlier() { return executable(siblingShiftPlan(-1)); }
    public boolean canMoveSelectionLater() { return executable(siblingShiftPlan(1)); }

    /** Detaches selected branches to the end of the root list without losing descendants. */
    public boolean makeSelectionRoots() {
        Array<MindNode> moving = selectedBranchRoots();
        boolean nested = false;
        for (MindNode node : moving) if (node.parent != null) { nested = true; break; }
        return nested && applyMove(prepareMove(moving, null, roots.size), null);
    }

    private boolean shiftSelection(int direction) {
        return applyMove(siblingShiftPlan(direction), null);
    }
    private MovePlan siblingShiftPlan(int direction) {
        Array<MindNode> moving = selectedBranchRoots();
        if (!shareParent(moving)) return null;
        Array<MindNode> siblings = siblingsOf(moving.first());
        int neighbor = direction < 0 ? siblings.indexOf(moving.first(), true) - 1 : siblings.indexOf(moving.peek(), true) + 1;
        return neighbor < 0 || neighbor >= siblings.size ? null
            : prepareRelativeMove(moving, siblings.get(neighbor), direction < 0 ? DropPosition.BEFORE : DropPosition.AFTER);
    }

    private static boolean executable(MovePlan plan) { return plan != null && plan.allowed && plan.changed; }

    private MindNode commonParent(Array<MindNode> moving) { return shareParent(moving) ? moving.first().parent : null; }
    private boolean shareParent(Array<MindNode> moving) {
        if (moving.size == 0) return false;
        MindNode parent = moving.first().parent;
        for (MindNode node : moving) if (node.parent != parent) return false;
        return true;
    }
    private Array<MindNode> siblingsOf(MindNode node) { return node.parent == null ? roots : node.parent.children; }
    private Array<MindNode> selectedBranchRoots() { return topmostBranches(selected); }
    private Array<MindNode> topmostBranches(Array<MindNode> requested) {
        Array<MindNode> result = new Array<MindNode>();
        for (MindNode root : roots) collectTopmost(root, requested, result);
        return result;
    }
    private void collectTopmost(MindNode node, Array<MindNode> requested, Array<MindNode> result) {
        if (requested.contains(node, true)) result.add(node);
        else for (MindNode child : node.children) collectTopmost(child, requested, result);
    }

    private MovePlan prepareRelativeMove(Array<MindNode> requested, MindNode target, DropPosition position) {
        if (target == null || position == null || !nodes.contains(target, true)) return null;
        Array<MindNode> moving = topmostBranches(requested);
        if (moving.contains(target, true)) return null;
        MindNode parent = position == DropPosition.CHILD ? target : target.parent;
        Array<MindNode> destination = parent == null ? roots : parent.children;
        int index = position == DropPosition.CHILD ? destination.size : destination.indexOf(target, true);
        int removedBefore = 0;
        for (MindNode node : moving) if (node.parent == parent && destination.indexOf(node, true) < index) removedBefore++;
        index -= removedBefore;
        if (position == DropPosition.AFTER) index++;
        return prepareMove(requested, parent, index);
    }

    private MovePlan prepareMove(Array<MindNode> requested, MindNode parent, int insertionIndex) {
        if (requested == null || requested.size == 0 || parent != null && !nodes.contains(parent, true)) return null;
        for (MindNode node : requested) if (node == null || !nodes.contains(node, true)) return null;
        Array<MindNode> moving = topmostBranches(requested);
        if (moving.size == 0) return null;
        for (MindNode node : moving) for (MindNode ancestor = parent; ancestor != null; ancestor = ancestor.parent)
            if (ancestor == node) return null;
        Array<MindNode> destination = parent == null ? roots : parent.children;
        int remaining = destination.size;
        for (MindNode node : moving) if (node.parent == parent) remaining--;
        int index = Math.max(0, Math.min(insertionIndex, remaining));
        MovePlan plan = new MovePlan(moving, parent, index);
        for (int i = 0; i < moving.size; i++) {
            MindNode node = moving.get(i);
            if (node.parent != parent || siblingsOf(node).indexOf(node, true) != index + i) plan.changed = true;
            if (branchMovePolicy != null && !branchMovePolicy.canMove(this, node, parent, index + i)) plan.allowed = false;
        }
        return plan;
    }

    private boolean applyMove(MovePlan plan, Snapshot before) {
        if (plan == null || !plan.allowed || !plan.changed) return false;
        if (before == null) before = snapshot();
        Array<BranchMove> events = new Array<BranchMove>();
        for (int i = 0; i < plan.branches.size; i++) {
            MindNode node = plan.branches.get(i);
            events.add(new BranchMove(node.id, node.parent == null ? null : node.parent.id,
                plan.parent == null ? null : plan.parent.id, siblingsOf(node).indexOf(node, true), plan.index + i));
        }
        for (MindNode node : plan.branches) siblingsOf(node).removeValue(node, true);
        Array<MindNode> destination = plan.parent == null ? roots : plan.parent.children;
        for (int i = 0; i < plan.branches.size; i++) {
            MindNode node = plan.branches.get(i); node.parent = plan.parent; destination.insert(plan.index + i, node);
        }
        if (plan.parent != null) plan.parent.collapsed = false;
        if (autoLayoutBranchMoves) layoutNodes(layout);
        record(before); viewportChanged();
        if (branchMoveListener != null) branchMoveListener.moved(this, events);
        return true;
    }

    public MindNode find(String id) { for (MindNode node : nodes) if (node.id.equals(id)) return node; return null; }

    public void edit(MindNode node, String title, String note) {
        requireNode(node); Snapshot before = snapshot();
        node.title = title == null ? "" : title;
        node.note = note == null ? "" : note;
        record(before); viewportChanged();
    }

    public void copySelection() {
        clipboard.clear();
        for (MindNode node : selected) {
            boolean selectedAncestor = false;
            for (MindNode parent = node.parent; parent != null; parent = parent.parent)
                if (selected.contains(parent, true)) { selectedAncestor = true; break; }
            if (!selectedAncestor) clipboard.add(new NodeState(node));
        }
    }

    /** Pastes copied branches beneath the single selected node or as new roots. */
    public Array<MindNode> pasteSelection() {
        if (clipboard.size == 0) return new Array<MindNode>();
        Snapshot before = snapshot();
        MindNode parent = selected.size == 1 ? selected.first() : null;
        selected.clear();
        for (NodeState state : clipboard) {
            MindNode copy = cloneBranch(state, parent);
            if (parent == null) roots.add(copy); else parent.children.add(copy);
            selected.add(copy);
        }
        if (parent != null) parent.collapsed = false;
        layoutNodes(layout); record(before); viewportChanged();
        return getSelection();
    }

    /** Duplicates branches beside their originals, rather than nesting them beneath themselves. */
    public void duplicateSelection() {
        copySelection(); if (clipboard.size == 0) return;
        Snapshot before = snapshot(); selected.clear();
        for (NodeState state : clipboard) {
            MindNode original = find(state.id);
            if (original == null) continue;
            MindNode copy = cloneBranch(state, original.parent);
            Array<MindNode> siblings = original.parent == null ? roots : original.parent.children;
            siblings.insert(siblings.indexOf(original, true) + 1, copy); selected.add(copy);
        }
        layoutNodes(layout); record(before); viewportChanged();
    }

    public void removeBranch(MindNode node) {
        requireNode(node); Snapshot before = snapshot();
        if (node.parent == null) roots.removeValue(node, true); else node.parent.children.removeValue(node, true);
        removeRecursive(node);
        for (int i = selected.size - 1; i >= 0; i--) if (!nodes.contains(selected.get(i), true)) selected.removeIndex(i);
        record(before); viewportChanged();
    }

    private void removeRecursive(MindNode node) { for (MindNode child : node.children) removeRecursive(child); nodes.removeValue(node, true); }

    public void toggleCollapsed(MindNode node) {
        requireNode(node); if (node.children.size == 0) return;
        Snapshot before = snapshot(); node.collapsed = !node.collapsed; pruneHiddenSelection(node); record(before); viewportChanged();
    }
    public void setCollapsed(MindNode node, boolean collapsed) {
        requireNode(node); if (node.children.size == 0 || node.collapsed == collapsed) return;
        Snapshot before = snapshot(); node.collapsed = collapsed; pruneHiddenSelection(node); record(before); viewportChanged();
    }
    public void collapseAll() { setAllCollapsed(true); }
    public void expandAll() { setAllCollapsed(false); }
    private void setAllCollapsed(boolean value) {
        Snapshot before = snapshot(); boolean changed = false;
        for (MindNode node : nodes) if (node.children.size > 0 && node.collapsed != value) { node.collapsed = value; changed = true; }
        if (changed) { pruneHiddenSelection(roots.size == 0 ? null : roots.first()); record(before); viewportChanged(); }
    }

    private void pruneHiddenSelection(MindNode fallback) {
        boolean hadSelection = selected.size > 0;
        for (int i = selected.size - 1; i >= 0; i--) if (!isVisible(selected.get(i))) selected.removeIndex(i);
        if (hadSelection && selected.size == 0 && fallback != null) selected.add(fallback);
    }

    public void selectAllVisible() { selected.clear(); selected.addAll(getVisibleNodes()); viewportChanged(); }
    public void clearSelection() { if (selected.size > 0) { selected.clear(); viewportChanged(); } }

    public void removeSelection() {
        if (selected.size == 0) return;
        Snapshot before = snapshot();
        Array<MindNode> topmost = new Array<MindNode>();
        for (MindNode node : selected) {
            boolean ancestorSelected = false;
            for (MindNode parent = node.parent; parent != null; parent = parent.parent) if (selected.contains(parent, true)) { ancestorSelected = true; break; }
            if (!ancestorSelected) topmost.add(node);
        }
        for (MindNode node : topmost) {
            if (node.parent == null) roots.removeValue(node, true); else node.parent.children.removeValue(node, true);
            removeRecursive(node);
        }
        selected.clear(); record(before); viewportChanged();
    }

    public void arrange(Layout direction) {
        Snapshot before = snapshot();
        layoutNodes(direction);
        record(before);
        viewportChanged();
    }

    private void layoutNodes(Layout direction) {
        if (direction != null) layout = direction;
        float[] cursor = new float[] {0};
        if (layout == Layout.LEFT_TO_RIGHT) {
            for (MindNode root : roots) { layoutHorizontal(root, 0, cursor); cursor[0] += rootGap; }
        } else {
            for (MindNode root : roots) { layoutVertical(root, 0, cursor); cursor[0] += rootGap; }
        }
    }

    public boolean undo() {
        if (undo.size == 0) return false;
        redo.add(snapshot()); restore(undo.pop()); mapChanged(); viewportChanged(); return true;
    }
    public boolean redo() {
        if (redo.size == 0) return false;
        undo.add(snapshot()); restore(redo.pop()); mapChanged(); viewportChanged(); return true;
    }

    @Override public void layout() {
        super.layout();
        if (framePending && getWidth() > 0 && getHeight() > 0) fitToContent();
    }

    public void fitToContent() {
        Array<MindNode> visible = getVisibleNodes();
        if (visible.size == 0) { framePending = false; return; }
        if (getWidth() <= 0 || getHeight() <= 0) { framePending = true; return; }
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (MindNode node : visible) { minX = Math.min(minX, node.x); minY = Math.min(minY, node.y); maxX = Math.max(maxX, node.x + node.width); maxY = Math.max(maxY, node.y + node.height); }
        frame(minX, minY, maxX - minX, maxY - minY, 48);
        framePending = false;
    }

    @Override protected boolean onCanvasPointerDown(float x, float y, int pointer, int button) {
        if (button != Input.Buttons.LEFT) return false;
        if (getStage() != null) getStage().setKeyboardFocus(this);
        downX = x; downY = y; hovered = hit(x, y);
        pressedFold = null; dragAnchor = null; dropPreview = null; dragRoots.clear();
        boolean additive = shiftDown() || commandDown();
        if (hovered == null) {
            if (!additive) selected.clear();
            selecting = !isTouchInput() || frameSelectionMode || additive;
            if (selecting) selectionBox.set(x, y, 0, 0);
            return selecting;
        }
        if (foldButtonHit(hovered, x, y)) { pressedFold = hovered; return true; }
        if (!selected.contains(hovered, true)) {
            if (!additive) selected.clear();
            selected.add(hovered);
        } else if (commandDown()) { selected.removeValue(hovered, true); return true; }
        dragging = true; dragMoved = false; dragX = x; dragY = y; gestureBefore = snapshot();
        dragAnchor = hovered; dragNodes.clear();
        // Moving a branch keeps descendants (including folded ones) attached.
        // An ancestor and selected child still appear only once in the drag set.
        for (MindNode node : selected) collectDragNodes(node, dragNodes);
        dragRoots.addAll(selectedBranchRoots());
        return true;
    }

    @Override protected void onCanvasGestureCancelled() {
        selecting = false;
        selectionBox.set(0, 0, 0, 0);
        dragging = false;
        dragMoved = false;
        dragAnchor = pressedFold = null; dragNodes.clear(); dragRoots.clear(); dropPreview = null;
        if (gestureBefore != null) {
            restore(gestureBefore);
            gestureBefore = null;
        }
        viewportChanged();
    }

    @Override protected void onCanvasPointerDragged(float x, float y, int pointer) {
        if (pressedFold != null && Math.hypot(x - downX, y - downY) * getZoom() > 5) pressedFold = null;
        if (selecting) { selectionBox.set(Math.min(downX, x), Math.min(downY, y), Math.abs(x - downX), Math.abs(y - downY)); viewportChanged(); return; }
        if (!dragging || selected.size == 0) return;
        if (!dragMoved && (float)Math.hypot(x - downX, y - downY) * getZoom() < 3) return;
        dragMoved = true;
        float dx = x - dragX, dy = y - dragY; dragX = x; dragY = y;
        for (MindNode node : dragNodes) { node.x += dx; node.y += dy; }
        updateDropPreview(x, y);
        viewportChanged();
    }

    @Override protected void onCanvasPointerUp(float x, float y, int pointer, int button) {
        if (pressedFold != null) {
            MindNode fold = pressedFold; pressedFold = null;
            if (foldButtonHit(fold, x, y)) toggleCollapsed(fold);
            lastClickNanos = 0; return;
        }
        boolean clicked = Math.hypot(x - downX, y - downY) * getZoom() < 4;
        MindNode clickTarget = dragAnchor;
        if (selecting) {
            for (MindNode node : getVisibleNodes()) if (selectionBox.overlaps(node.bounds()) && !selected.contains(node, true)) selected.add(node);
            selecting = false; viewportChanged();
        }
        if (dragging) {
            if (dragMoved) updateDropPreview(x, y);
            MovePlan move = dropPreview == null ? null : prepareRelativeMove(dragRoots, dropPreview.target, dropPreview.position);
            if (dropPreview != null && (move == null || !move.allowed)) {
                Snapshot cancelled = gestureBefore; gestureBefore = null;
                if (cancelled != null) restore(cancelled);
                dragging = dragMoved = false; dragAnchor = null; dragNodes.clear(); dragRoots.clear(); dropPreview = null;
                lastClickNanos = 0; viewportChanged(); return;
            }
            boolean moved = applyMove(move, gestureBefore);
            boolean reflowed = !moved && move != null && autoLayoutBranchMoves;
            if (reflowed) layoutNodes(layout);
            if (!moved && !reflowed && snapEnabled && dragMoved && dragAnchor != null) {
                float dx = snap(dragAnchor.x) - dragAnchor.x, dy = snap(dragAnchor.y) - dragAnchor.y;
                for (MindNode node : dragNodes) { node.x += dx; node.y += dy; }
            }
            dragging = false; dragMoved = false;
            if (!moved) record(gestureBefore);
            gestureBefore = null; viewportChanged();
        }
        dragAnchor = null; dragNodes.clear(); dragRoots.clear(); dropPreview = null;
        if (clicked) handleClick(clickTarget, x, y);
    }

    private void updateDropPreview(float x, float y) {
        dropPreview = null;
        if (!branchDragEnabled || !dragMoved || dragRoots.size == 0
            || Math.hypot(x - downX, y - downY) * getZoom() < branchDragThreshold) return;
        float slop = (isTouchInput() ? 10 : 4) / getZoom();
        Array<MindNode> visible = getVisibleNodes();
        for (int i = visible.size - 1; i >= 0; i--) {
            MindNode node = visible.get(i);
            if (dragNodes.contains(node, true) || x < node.x - slop || x > node.x + node.width + slop
                || y < node.y - slop || y > node.y + node.height + slop) continue;
            float fraction = layout == Layout.LEFT_TO_RIGHT ? (y - node.y) / Math.max(1, node.height) : (x - node.x) / Math.max(1, node.width);
            DropPosition position;
            if (layout == Layout.LEFT_TO_RIGHT)
                position = fraction >= 1 - dropZoneFraction ? DropPosition.BEFORE : fraction <= dropZoneFraction ? DropPosition.AFTER : DropPosition.CHILD;
            else position = fraction <= dropZoneFraction ? DropPosition.BEFORE : fraction >= 1 - dropZoneFraction ? DropPosition.AFTER : DropPosition.CHILD;
            dropPreview = new DropPreview(node, position, prepareRelativeMove(dragRoots, node, position));
            return;
        }
    }

    private void collectDragNodes(MindNode node, Array<MindNode> output) {
        if (output.contains(node, true)) return;
        output.add(node);
        for (MindNode child : node.children) collectDragNodes(child, output);
    }

    private void handleClick(MindNode node, float x, float y) {
        long now = System.nanoTime();
        if (lastClickNanos != 0 && now - lastClickNanos < 400000000L && lastClicked == node
            && Math.hypot(x - lastClickX, y - lastClickY) * getZoom() < 10) {
            lastClickNanos = 0;
            if (node != null) requestNodeEditor(node); else createRoot(x, y);
        } else {
            lastClicked = node; lastClickNanos = now; lastClickX = x; lastClickY = y;
        }
    }

    @Override protected boolean onCanvasContextMenu(float x, float y) {
        if (getStage() == null) return false;
        MindNode node = hit(x, y);
        if (node != null && !selected.contains(node, true)) selectNode(node);
        else if (node == null) clearSelection();
        Array<MenuItem> actions = new Array<MenuItem>();
        if (node != null) {
            actions.add(MenuItem.action(ui.tr("graph.editNode"), () -> editSelection()).shortcut("F2").disabled(selected.size != 1));
            actions.add(MenuItem.action(ui.tr("graph.addChild"), () -> createChild()).shortcut("Tab").disabled(selected.size != 1));
            actions.add(MenuItem.action(ui.tr("graph.addSibling"), () -> createSibling()).shortcut("Enter").disabled(selected.size != 1));
            actions.add(MenuItem.action(ui.tr(node.collapsed ? "graph.expand" : "graph.collapse"), () -> toggleCollapsed(node)).disabled(!node.hasChildren()));
            actions.add(MenuItem.action(ui.tr("graph.promote"), () -> promoteSelection()).shortcut("Alt+←").disabled(!canPromoteSelection()));
            actions.add(MenuItem.action(ui.tr("graph.indent"), () -> indentSelection()).shortcut("Alt+→").disabled(!canIndentSelection()));
            actions.add(MenuItem.action(ui.tr("graph.moveUp"), () -> moveSelectionEarlier()).shortcut("Alt+↑").disabled(!canMoveSelectionEarlier()));
            actions.add(MenuItem.action(ui.tr("graph.moveDown"), () -> moveSelectionLater()).shortcut("Alt+↓").disabled(!canMoveSelectionLater()));
            actions.add(MenuItem.action(ui.tr("graph.makeRoot"), () -> makeSelectionRoots()).disabled(!hasNestedSelection()));
            actions.add(MenuItem.action(ui.tr("graph.copy"), this::copySelection));
            actions.add(MenuItem.action(ui.tr("graph.paste"), () -> pasteSelection()).disabled(clipboard.size == 0));
            actions.add(MenuItem.action(ui.tr("graph.delete"), this::removeSelection));
            actions.add(MenuItem.separator());
        } else {
            actions.add(MenuItem.action(ui.tr("graph.addRoot"), () -> createRoot(x, y)));
            actions.add(MenuItem.action(ui.tr("graph.paste"), () -> pasteSelection()).disabled(clipboard.size == 0));
        }
        actions.add(MenuItem.toggle(ui.tr("graph.boxSelect"), frameSelectionMode, value -> frameSelectionMode(value)));
        actions.add(MenuItem.action(ui.tr("graph.arrange"), () -> arrange(layout)));
        actions.add(MenuItem.action(ui.tr("graph.fit"), this::fitToContent));
        actions.add(MenuItem.action(ui.tr("graph.undo"), () -> undo()).disabled(undo.size == 0));
        actions.add(MenuItem.action(ui.tr("graph.redo"), () -> redo()).disabled(redo.size == 0));
        Vector2 point = localToStageCoordinates(worldToLocal(x, y, new Vector2()));
        ui.overlays().contextMenu(point.x, point.y, actions.toArray(MenuItem.class));
        return true;
    }

    @Override protected void onCanvasPointerMoved(float x, float y) { MindNode next = hit(x, y); if (next != hovered) { hovered = next; ui.requestRendering(); } }

    @Override protected void drawContent(CanvasGraphics g, Batch batch, float alpha) {
        drawNodes.clear();
        for (MindNode root : roots) collectVisible(root, drawNodes);
        for (MindNode node : drawNodes) if (node.parent != null) drawEdge(g, node.parent, node, alpha);
        float nodeMargin = Math.max(12, 12 / getZoom());
        for (MindNode node : drawNodes) {
            // Folded subtree counts intentionally extend beyond the node card.
            // Retain those few badges until their complete measured bounds are available.
            if (node.collapsed && node.children.size > 0
                || isWorldBoundsVisible(node.x, node.y, node.width, node.height, nodeMargin)) drawNode(g, node, alpha);
        }
        if (dropPreview != null) drawDropPreview(g, dropPreview, alpha);
        if (selecting && selectionBox.width > 0 && selectionBox.height > 0) {
            g.rect(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, ui.theme().accent, .12f);
            g.border(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, 2, 1, ui.theme().accent, .9f);
        }
    }

    /** Override to customize the structural move target and insertion feedback. */
    protected void drawDropPreview(CanvasGraphics g, DropPreview preview, float alpha) {
        MindNode target = preview.target;
        float unit = 1 / getZoom();
        Color color = preview.allowed ? ui.theme().accent : ui.theme().danger;
        if (preview.position == DropPosition.CHILD) {
            g.border(target.x - 4 * unit, target.y - 4 * unit, target.width + 8 * unit, target.height + 8 * unit,
                12 * unit, 2 * unit, color, alpha);
        } else if (layout == Layout.LEFT_TO_RIGHT) {
            float y = preview.position == DropPosition.BEFORE ? target.y + target.height + 6 * unit : target.y - 6 * unit;
            g.line(target.x - 6 * unit, y, target.x + target.width + 6 * unit, y, 3 * unit, color, alpha);
        } else {
            float x = preview.position == DropPosition.BEFORE ? target.x - 6 * unit : target.x + target.width + 6 * unit;
            g.line(x, target.y - 6 * unit, x, target.y + target.height + 6 * unit, 3 * unit, color, alpha);
        }
        String key = !preview.allowed ? "graph.dropRejected" : preview.position == DropPosition.CHILD ? "graph.dropAsChild"
            : preview.position == DropPosition.BEFORE ? "graph.dropBefore" : "graph.dropAfter";
        String hint = ui.tr(key);
        float width = g.textWidth(hint, 10) + 16 * unit;
        float height = g.textSize(10) * ui.fonts().getScaleMultiplier() * 1.4f + 8 * unit;
        float x = target.x + (target.width - width) * .5f, y = target.y + target.height + 14 * unit;
        g.roundRect(x, y, width, height, 5 * unit, ui.theme().surface, alpha);
        g.border(x, y, width, height, 5 * unit, unit, color, alpha);
        g.text(hint, x + 8 * unit, g.centeredTextBaseline(y, height, 10, false), 10, color, alpha);
    }

    protected void drawNode(CanvasGraphics g, MindNode node, float alpha) {
        boolean active = selected.contains(node, true);
        Color border = active ? ui.theme().accent : node == hovered ? ui.theme().muted : ui.theme().border;
        Color fill = active ? ui.theme().accentSoft : node == roots.first() ? ui.theme().surface : ui.theme().surface;
        g.roundRect(node.x, node.y, node.width, node.height, 10, fill, 1);
        g.border(node.x, node.y, node.width, node.height, 10, active ? 2 : 1, border, alpha);
        g.roundRect(node.x + 10, node.y + 10, 4, node.height - 20, 2, ui.theme().accent, alpha);
        float rightInset = node.hasChildren() ? 38 : 14;
        Rectangle textBox = drawTextBounds.set(node.x + 24, node.y + 10,
            Math.max(0, node.width - 24 - rightInset), Math.max(0, node.height - 20));
        float titleHeight = g.textSize(12) * ui.fonts().getScaleMultiplier() * 1.35f;
        float detailHeight = g.textSize(9) * ui.fonts().getScaleMultiplier() * 1.4f;
        if (textBox.height >= titleHeight && textBox.width > 0) {
            drawingGraphics = g;
            long before = node.titleFit.layoutCount() + node.detailFit.layoutCount();
            String title = node.titleFit.fit(node.title, textBox.width, 12, getZoom(), ui.fonts().generation(), titleMeasure);
            String detail = node.detailFit.fit(node.note, textBox.width, 9, getZoom(), ui.fonts().generation(), detailMeasure);
            textLayoutCount += node.titleFit.layoutCount() + node.detailFit.layoutCount() - before;
            boolean showDetail = !detail.isEmpty() && textBox.height >= titleHeight + detailHeight + 4;
            float groupHeight = titleHeight + (showDetail ? detailHeight + 4 : 0);
            float bottom = textBox.y + (textBox.height - groupHeight) * .5f;
            float titleBottom = bottom + (showDetail ? detailHeight + 4 : 0);
            g.textMedium(title, textBox.x, g.centeredTextBaseline(titleBottom, titleHeight, 12, true), 12, ui.theme().text, alpha);
            if (showDetail) g.text(detail, textBox.x, g.centeredTextBaseline(bottom, detailHeight, 9, false), 9, ui.theme().muted, alpha);
        }
        if (node.children.size > 0) {
            float cx = node.x + node.width - 16, cy = node.y + node.height * .5f;
            g.roundRect(cx - 8, cy - 8, 16, 16, 8, ui.theme().surfaceAlt, alpha);
            g.border(cx - 8, cy - 8, 16, 16, 8, 1, ui.theme().border, alpha);
            g.line(cx - 4, cy, cx + 4, cy, 1.2f, ui.theme().muted, alpha);
            if (node.collapsed) g.line(cx, cy - 4, cx, cy + 4, 1.2f, ui.theme().muted, alpha);
            if (node.collapsed) {
                String count = Integer.toString(hiddenCount(node));
                float width = g.textWidth(count, 8);
                g.roundRect(cx + 10, cy - 7, width + 10, 14, 7, ui.theme().accentSoft, alpha);
                g.text(count, cx + 15, cy - 3, 8, ui.theme().accent, alpha);
            }
        }
    }

    static Rectangle nodeTextBounds(MindNode node) {
        float rightInset = node.hasChildren() ? 38 : 14;
        return new Rectangle(node.x + 24, node.y + 10, Math.max(0, node.width - 24 - rightInset), Math.max(0, node.height - 20));
    }

    private void drawEdge(CanvasGraphics g, MindNode parent, MindNode child, float alpha) {
        float sx, sy, ex, ey;
        if (layout == Layout.LEFT_TO_RIGHT) {
            sx = parent.x + parent.width; sy = parent.y + parent.height * .5f;
            ex = child.x; ey = child.y + child.height * .5f;
        } else {
            sx = parent.x + parent.width * .5f; sy = parent.y;
            ex = child.x + child.width * .5f; ey = child.y + child.height;
        }
        float cx1 = layout == Layout.LEFT_TO_RIGHT ? sx + Math.max(28, (ex - sx) * .45f) : sx;
        float cy1 = layout == Layout.LEFT_TO_RIGHT ? sy : sy - Math.max(28, (sy - ey) * .45f);
        float cx2 = layout == Layout.LEFT_TO_RIGHT ? ex - Math.max(28, (ex - sx) * .45f) : ex;
        float cy2 = layout == Layout.LEFT_TO_RIGHT ? ey : ey + Math.max(28, (sy - ey) * .45f);
        if (!isWorldCurveVisible(sx, sy, cx1, cy1, cx2, cy2, ex, ey, Math.max(12, 12 / getZoom()))) return;
        float px = sx, py = sy;
        for (int i = 1; i <= 12; i++) {
            float t = i / 12f, inv = 1 - t;
            float x = inv * inv * inv * sx + 3 * inv * inv * t * cx1 + 3 * inv * t * t * cx2 + t * t * t * ex;
            float y = inv * inv * inv * sy + 3 * inv * inv * t * cy1 + 3 * inv * t * t * cy2 + t * t * t * ey;
            g.line(px, py, x, y, 1.8f, ui.theme().subtle, alpha); px = x; py = y;
        }
    }

    protected boolean handleKey(int key) {
        if (altDown()) {
            if (key == Input.Keys.LEFT) return promoteSelection();
            if (key == Input.Keys.RIGHT) return indentSelection();
            if (key == Input.Keys.UP) return moveSelectionEarlier();
            if (key == Input.Keys.DOWN) return moveSelectionLater();
        }
        boolean command = commandDown();
        if (command && key == Input.Keys.A) { selectAllVisible(); return true; }
        if (command && key == Input.Keys.Z) return shiftDown() ? redo() : undo();
        if (command && (key == Input.Keys.Y || key == Input.Keys.R)) return redo();
        if (command && key == Input.Keys.G) { arrange(layout); fitToContent(); return true; }
        if (command && key == Input.Keys.F) { fitToContent(); return true; }
        switch (key) {
            case Input.Keys.BACKSPACE: case Input.Keys.FORWARD_DEL: removeSelection(); return true;
            case Input.Keys.ESCAPE: onCanvasGestureCancelled(); clearSelection(); return true;
            case Input.Keys.F2: return editSelection();
            case Input.Keys.TAB: if (shiftDown()) return false; return createChild() != null;
            case Input.Keys.ENTER: return createSibling() != null;
            case Input.Keys.INSERT: createRoot(worldX(getWidth() * .5f), worldY(getHeight() * .5f)); return true;
            case Input.Keys.MENU: return onCanvasContextMenu(worldX(getWidth() * .5f), worldY(getHeight() * .5f));
            case Input.Keys.C: if (command) { copySelection(); return true; } return false;
            case Input.Keys.V: if (command) { pasteSelection(); return true; } return false;
            case Input.Keys.D: if (command) { duplicateSelection(); return true; } return false;
            case Input.Keys.LEFT: case Input.Keys.RIGHT: case Input.Keys.UP: case Input.Keys.DOWN: return navigateSelection(key);
            default: return false;
        }
    }

    private boolean navigateSelection(int key) {
        MindNode node = getSelectedNode();
        if (node == null) return false;
        if (key == Input.Keys.RIGHT) {
            if (node.hasChildren() && node.collapsed) setCollapsed(node, false);
            else if (node.hasChildren()) selectNode(node.children.first());
        } else if (key == Input.Keys.LEFT) {
            if (node.hasChildren() && !node.collapsed) setCollapsed(node, true);
            else if (node.parent != null) selectNode(node.parent);
        } else {
            Array<MindNode> visible = getVisibleNodes();
            int next = visible.indexOf(node, true) + (key == Input.Keys.UP ? -1 : 1);
            if (next >= 0 && next < visible.size) selectNode(visible.get(next));
        }
        return true;
    }

    private void layoutHorizontal(MindNode node, int depth, float[] cursor) {
        node.width = node.parent == null ? rootWidth : childWidth; node.height = nodeHeight;
        Array<MindNode> visibleChildren = node.collapsed ? new Array<MindNode>() : node.children;
            if (visibleChildren.size == 0) { node.y = -cursor[0]; cursor[0] += node.height + siblingGap; }
        else {
            float first = 0, last = 0;
            for (int i = 0; i < visibleChildren.size; i++) {
                MindNode child = visibleChildren.get(i); layoutHorizontal(child, depth + 1, cursor);
                if (i == 0) first = child.y + child.height * .5f;
                last = child.y + child.height * .5f;
            }
            node.y = (first + last) * .5f - node.height * .5f;
        }
        node.x = depth * (Math.max(rootWidth, childWidth) + depthGap);
    }

    private void layoutVertical(MindNode node, int depth, float[] cursor) {
        node.width = node.parent == null ? rootWidth : childWidth; node.height = nodeHeight;
        Array<MindNode> visibleChildren = node.collapsed ? new Array<MindNode>() : node.children;
            if (visibleChildren.size == 0) { node.x = cursor[0]; cursor[0] += node.width + siblingGap; }
        else {
            float first = 0, last = 0;
            for (int i = 0; i < visibleChildren.size; i++) {
                MindNode child = visibleChildren.get(i); layoutVertical(child, depth + 1, cursor);
                if (i == 0) first = child.x + child.width * .5f;
                last = child.x + child.width * .5f;
            }
            node.x = (first + last) * .5f - node.width * .5f;
        }
        node.y = -depth * (nodeHeight + depthGap);
    }

    private MindNode hit(float x, float y) {
        // Preserve a usable touch target when the map is zoomed out.  Hit
        // slop is applied only to input; rendered node bounds are unchanged.
        float slop = Math.max(0f, 8f / Math.max(.01f, getZoom()));
        Array<MindNode> visible = getVisibleNodes();
        for (int i = visible.size - 1; i >= 0; i--) {
            MindNode node = visible.get(i);
            if (x >= node.x - slop && x <= node.x + node.width + slop
                && y >= node.y - slop && y <= node.y + node.height + slop) return node;
        }
        return null;
    }

    private boolean foldButtonHit(MindNode node, float px, float py) {
        if (node == null || !node.hasChildren()) return false;
        float radius = Math.max(13f, 16f / Math.max(.01f, getZoom()));
        float cx = node.x + node.width - 16;
        return Math.abs(px - cx) <= radius && Math.abs(py - (node.y + node.height * .5f)) <= radius;
    }
    private boolean isVisible(MindNode node) { for (MindNode n = node; n.parent != null; n = n.parent) if (n.parent.collapsed) return false; return true; }
    private int hiddenCount(MindNode node) { int total = 0; for (MindNode child : node.children) total += 1 + hiddenCount(child); return total; }
    private void collectVisible(MindNode node, Array<MindNode> result) { result.add(node); if (!node.collapsed) for (MindNode child : node.children) collectVisible(child, result); }
    private float snap(float value) { return Math.round(value / snap) * snap; }
    private static void requireNonNegativeFinite(float value, String name) {
        if (value < 0 || Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException(name + " must be finite and non-negative");
    }
    private static void requirePositiveFinite(float value, String name) {
        if (!(value > 0) || Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException(name + " must be finite and positive");
    }
    private String uniqueCopyId(String base) { String id; do { id = base + "_" + nextCopy++; } while (find(id) != null); return id; }
    private void requireUniqueId(String id) { if (id == null || id.trim().isEmpty() || find(id) != null) throw new IllegalArgumentException("Mind map node id must be non-empty and unique"); }
    private void requireNode(MindNode node) { if (node == null || !nodes.contains(node, true)) throw new IllegalArgumentException("Node is not in this mind map"); }
    private boolean shiftDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)); }
    private boolean commandDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SYM)); }
    private boolean altDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT)); }
    private boolean hasNestedSelection() { for (MindNode node : selectedBranchRoots()) if (node.parent != null) return true; return false; }
    /** Extension hook for subclasses that render or persist a custom mind-map model. */
    protected void mapChanged() { if (mapListener != null) mapListener.changed(this); }
    private void record(Snapshot before) {
        if (before == null || before.same(snapshot())) return;
        undo.add(before); if (undo.size > 100) undo.removeIndex(0); redo.clear(); mapChanged();
    }
    private MindNode cloneBranch(NodeState source, MindNode parent) {
        MindNode node = new MindNode(uniqueCopyId(source.id), source.title, parent);
        node.note = source.note; node.collapsed = source.collapsed; nodes.add(node);
        for (NodeState child : source.children) node.children.add(cloneBranch(child, node));
        return node;
    }
    private Snapshot snapshot() { return new Snapshot(this); }
    private void restore(Snapshot snapshot) {
        dragging = dragMoved = selecting = false;
        dragAnchor = hovered = pressedFold = null; dragNodes.clear(); dragRoots.clear(); dropPreview = null; lastClickNanos = 0;
        gestureBefore = null;
        roots.clear(); nodes.clear(); selected.clear(); layout = snapshot.layout;
        Map<String, MindNode> byId = new HashMap<String, MindNode>();
        for (NodeState state : snapshot.roots) restoreRoot(state, byId);
        for (String id : snapshot.selection) {
            MindNode node = byId.get(id);
            if (node != null) selected.add(node);
        }
    }
    private MindNode restoreRoot(NodeState state, Map<String, MindNode> byId) {
        MindNode node = restoreNode(state, null, byId);
        roots.add(node);
        return node;
    }
    private MindNode restoreNode(NodeState state, MindNode parent, Map<String, MindNode> byId) {
        MindNode node = new MindNode(state.id, state.title, parent);
        node.note = state.note; node.collapsed = state.collapsed; node.x = state.x; node.y = state.y;
        node.width = state.width; node.height = state.height; nodes.add(node); byId.put(node.id, node);
        for (NodeState child : state.children) node.children.add(restoreNode(child, node, byId));
        return node;
    }

    public static final class MindNode {
        public final String id;
        public String title, note = "";
        /** Read the current parent here; use the owning map's move APIs to change it safely. */
        public MindNode parent;
        private final Array<MindNode> children = new Array<MindNode>();
        private final GraphTextLayout.Cache titleFit = new GraphTextLayout.Cache(), detailFit = new GraphTextLayout.Cache();
        public boolean collapsed;
        public float x, y, width = 188, height = 68;
        MindNode(String id, String title, MindNode parent) { this.id = id; this.title = title == null ? "" : title; this.parent = parent; }
        public Rectangle bounds() { return new Rectangle(x, y, width, height); }
        public Array<MindNode> getChildren() { return new Array<MindNode>(children); }
        public boolean hasChildren() { return children.size > 0; }
        public boolean isLeaf() { return children.size == 0; }
        public MindNode getParent() { return parent; }
    }

    public interface MindMapListener { void changed(UiMindMap map); }

    public interface BranchMovePolicy {
        /** Null parent means the root list; index addresses the final destination order. */
        boolean canMove(UiMindMap map, MindNode branch, MindNode parent, int index);
    }
    public interface BranchMoveListener {
        /** Called once for a committed move, not preview, cancellation, undo, or redo. */
        void moved(UiMindMap map, Array<BranchMove> moves);
    }
    public static final class BranchMove {
        public final String nodeId, previousParentId, parentId;
        public final int previousIndex, index;
        BranchMove(String nodeId, String previousParentId, String parentId, int previousIndex, int index) {
            this.nodeId = nodeId; this.previousParentId = previousParentId; this.parentId = parentId;
            this.previousIndex = previousIndex; this.index = index;
        }
    }
    public static final class DropPreview {
        public final MindNode target, parent;
        public final DropPosition position;
        public final int index;
        public final boolean allowed;
        DropPreview(MindNode target, DropPosition position, MovePlan plan) {
            this.target = target; this.position = position; parent = plan == null ? null : plan.parent;
            index = plan == null ? -1 : plan.index; allowed = plan != null && plan.allowed;
        }
    }
    private static final class MovePlan {
        final Array<MindNode> branches;
        final MindNode parent;
        final int index;
        boolean allowed = true, changed;
        MovePlan(Array<MindNode> branches, MindNode parent, int index) {
            this.branches = branches; this.parent = parent; this.index = index;
        }
    }

    private static final class Snapshot {
        final List<NodeState> roots = new ArrayList<NodeState>();
        final List<String> selection = new ArrayList<String>();
        final Layout layout;
        Snapshot(UiMindMap owner) {
            layout = owner.layout;
            for (MindNode node : owner.roots) roots.add(new NodeState(node));
            for (MindNode node : owner.selected) if (node != null) selection.add(node.id);
        }
        boolean same(Snapshot other) {
            if (layout != other.layout || roots.size() != other.roots.size() || !selection.equals(other.selection)) return false;
            for (int i = 0; i < roots.size(); i++) if (!roots.get(i).same(other.roots.get(i))) return false;
            return true;
        }
    }
    private static final class NodeState {
        final String id, title, note; final boolean collapsed; final float x, y, width, height; final List<NodeState> children = new ArrayList<NodeState>();
        NodeState(MindNode node) { id = node.id; title = node.title; note = node.note; collapsed = node.collapsed; x = node.x; y = node.y; width = node.width; height = node.height; for (MindNode child : node.children) children.add(new NodeState(child)); }
        boolean same(NodeState other) { if (!id.equals(other.id) || !title.equals(other.title) || !note.equals(other.note) || collapsed != other.collapsed || x != other.x || y != other.y || width != other.width || height != other.height || children.size() != other.children.size()) return false; for (int i = 0; i < children.size(); i++) if (!children.get(i).same(other.children.get(i))) return false; return true; }
    }
}
