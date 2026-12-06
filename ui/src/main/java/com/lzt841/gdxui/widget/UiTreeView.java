package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.UiIcon;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * A virtualized, keyboard accessible tree for navigation and file browsing.
 * Build ordinary nodes with {@code new Node("src", UiIcon.FOLDER).add("Main.java")}
 * or use {@link #fileTree(FileHandle, int)} for a lazily expanded directory tree.
 * Use {@link #update(Runnable)} when adding many nodes to an attached tree to rebuild rows once.
 */
public class UiTreeView extends UiControl implements UiScrollTarget, UiGestureTarget {
    public enum InteractionMode { AUTO, MOUSE, TOUCH }
    // Rows are direct selection and disclosure targets on both desktop and touch.
    private static final float ROW_HEIGHT = UiTokens.HEIGHT_TOUCH_TARGET;
    private static final float LEFT = 10;
    private static final float DISCLOSURE_TARGET = UiTokens.HEIGHT_TOUCH_TARGET;
    private final List<Node> roots = new ArrayList<Node>();
    private final List<Row> visibleRows = new ArrayList<Row>();
    private Node selected;
    private Node hovered;
    private float scroll;
    private float contentWidth;
    private int activePointer = -1;
    private Node pressedNode;
    private float downX, downY, lastY, consumedPointerY, framePointerY;
    private boolean dragging, pressedDisclosure;
    private boolean longPressed;
    private float holdTime;
    private InteractionMode interactionMode = InteractionMode.AUTO;
    private long measuredFontGeneration = Long.MIN_VALUE;
    private boolean widthDirty = true;
    private long preferredWidthBuildCount;
    private Consumer<Node> selection;
    private BiConsumer<Node, Vector2> contextMenu;
    private CachedLabel[] clippedLabels = new CachedLabel[0];
    private int updateDepth;

    /** A mutable branch or leaf. Children are loaded on first expansion for file nodes. */
    public static final class Node {
        private final String label;
        private final UiIcon icon;
        private final Object value;
        private final List<Node> children = new ArrayList<Node>();
        private final List<Node> readOnlyChildren = Collections.unmodifiableList(children);
        private Node parent;
        private UiTreeView owner;
        private Runnable loader;
        private boolean loaded = true;
        private boolean expanded;
        private boolean branch;

        public Node(String label) { this(label, null, null); }
        public Node(String label, UiIcon icon) { this(label, icon, null); }
        public Node(String label, UiIcon icon, Object value) {
            if (label == null) throw new IllegalArgumentException("Node label cannot be null");
            this.label = label; this.icon = icon; this.value = value;
        }
        public String getLabel() { return label; }
        public UiIcon getIcon() { return icon != null ? icon : isBranch() ? UiIcon.FOLDER : UiIcon.FILE; }
        public Object getValue() { return value; }
        public Node getParent() { return parent; }
        public List<Node> getChildren() { ensureLoaded(); return readOnlyChildren; }
        public boolean hasChildren() { ensureLoaded(); return !children.isEmpty(); }
        public boolean isBranch() { return branch || !children.isEmpty(); }
        public boolean isExpanded() { return expanded; }
        public void setExpanded(boolean expanded) {
            if (expanded && !isBranch()) return;
            UiTreeView tree = owner;
            if (tree != null) tree.beginUpdate();
            try {
                if (expanded && !loaded) ensureLoaded();
                if (expanded && !isBranch()) return;
                if (this.expanded == expanded) return;
                this.expanded = expanded;
                if (owner != null) owner.structureChanged();
            } finally { if (tree != null) tree.endUpdate(); }
        }
        public Node add(Node child) {
            if (child == null) throw new IllegalArgumentException("Child cannot be null");
            if (child == this || isAncestor(child, this)) throw new IllegalArgumentException("A tree cannot contain a cycle");
            if (child.parent != null || child.owner != null) throw new IllegalArgumentException("Remove the node from its current tree before moving it");
            ensureLoaded();
            child.parent = this; children.add(child); loaded = true; branch = true;
            if (owner != null) child.attach(owner);
            if (owner != null) owner.structureChanged();
            return this;
        }
        public Node add(String label) { return add(new Node(label)); }
        public boolean remove(Node child) {
            if (!children.remove(child)) return false;
            UiTreeView tree = owner;
            if (tree != null && tree.isInside(child, tree.selected)) tree.select(null);
            child.parent = null; child.attach(null);
            if (tree != null) tree.structureChanged();
            return true;
        }
        private static boolean isAncestor(Node possibleAncestor, Node node) {
            for (Node parent = node; parent != null; parent = parent.parent) if (parent == possibleAncestor) return true;
            return false;
        }
        private void attach(UiTreeView tree) {
            owner = tree;
            for (Node child : children) child.attach(tree);
        }
        private void ensureLoaded() {
            if (loaded) return;
            loaded = true;
            Runnable load = loader; loader = null;
            UiTreeView tree = owner;
            if (tree != null) tree.beginUpdate();
            try { if (load != null) load.run(); }
            finally {
                branch = !children.isEmpty();
                if (tree != null) { tree.structureChanged(); tree.endUpdate(); }
            }
        }
        private void setLoader(Runnable loader) { this.loader = loader; loaded = false; branch = loader != null; }
    }

    private static final class Row {
        final Node node; final int depth;
        Row(Node node, int depth) { this.node = node; this.depth = depth; }
    }

    public UiTreeView(UiContext ui) {
        super(ui);
        accessibleName("Tree");
        setSize(260, 320);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled()) return false;
                if (button == Input.Buttons.RIGHT) {
                    Node row = hitRow(y);
                    if (row != null) {
                        select(row);
                        if (contextMenu != null) contextMenu.accept(row, new Vector2(event.getStageX(), event.getStageY()));
                    }
                    return true;
                }
                if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                activePointer = pointer;
                pressedNode = hitRow(y);
                downX = x; downY = lastY = y;
                consumedPointerY = framePointerY = 0;
                dragging = pressedDisclosure = longPressed = false;
                holdTime = 0;
                Row row = rowOf(pressedNode);
                if (row == null) return true;
                float disclosureX = LEFT + row.depth * 16;
                pressedDisclosure = pressedNode.isBranch() && x >= disclosureX - 2 && x <= disclosureX + DISCLOSURE_TARGET;
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer || isDisabled()) return;
                framePointerY = y - lastY;
                lastY = y;
                consumedPointerY = 0;
                if (longPressed) return;
                if ((x - downX) * (x - downX) + (y - downY) * (y - downY) > 36) holdTime = -.5f;
                if (!dragging && Math.abs(y - downY) > 6 && Math.abs(y - downY) > Math.abs(x - downX)) dragging = true;
                if (!dragging) return;
                float before = scroll;
                setScrollOffset(scroll + framePointerY);
                consumedPointerY = scroll - before;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                Node node = pressedNode;
                boolean commit = !isDisabled() && !event.isTouchFocusCancel() && !dragging && !longPressed
                    && x >= 0 && x < getWidth() && node == hitRow(y);
                boolean disclosure = pressedDisclosure;
                clearPointer();
                if (!commit) return;
                select(node);
                if (node == null) return;
                Row row = rowOf(node);
                if (row == null) return;
                float disclosureX = LEFT + row.depth * 16;
                boolean releasedDisclosure = node.isBranch() && x >= disclosureX - 2 && x <= disclosureX + DISCLOSURE_TARGET;
                if (disclosure && releasedDisclosure || !disclosure && !releasedDisclosure && node.isBranch()
                    && node == lastClicked && System.currentTimeMillis() - lastClick < 400) node.setExpanded(!node.isExpanded());
                lastClicked = node; lastClick = System.currentTimeMillis();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                Node next = isDisabled() ? null : hitRow(y);
                if (hovered != next) { hovered = next; ui.requestRendering(); }
                return true;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, com.badlogic.gdx.scenes.scene2d.Actor toActor) {
                if (pointer == -1) { hovered = null; ui.requestRendering(); }
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (isDisabled()) return false;
                float before = scroll;
                setScrollOffset(scroll + amountY * rowHeight() * 3);
                if (before == scroll) return false;
                event.cancel();
                return true;
            }
            @Override public boolean keyDown(InputEvent event, int keycode) { return handleKey(keycode); }
        });
    }

    private Node lastClicked;
    private long lastClick;
    private boolean rebuilding, structureDirty;

    /** Creates a lazily populated file/directory node. The depth limit avoids loading huge workspaces eagerly. */
    public static Node fileTree(final FileHandle file, final int maxDepth) {
        return fileTree(file, maxDepth, new java.util.function.Predicate<FileHandle>() {
            @Override public boolean test(FileHandle child) { return !child.name().startsWith("."); }
        });
    }
    /** Builds a lazily loaded directory node with a caller supplied file visibility filter. */
    public static Node fileTree(final FileHandle file, final int maxDepth, final java.util.function.Predicate<FileHandle> filter) {
        if (file == null) throw new IllegalArgumentException("FileHandle is required");
        if (filter == null) throw new IllegalArgumentException("File filter is required");
        String name = file.name().isEmpty() ? file.path() : file.name();
        if (!file.isDirectory()) return new Node(name, fileIcon(file), file);
        final Node node = new Node(name, UiIcon.FOLDER, file);
        if (maxDepth <= 0) return node;
        node.setLoader(new Runnable() {
            @Override public void run() {
                FileHandle[] files;
                try { files = file.list(); } catch (RuntimeException exception) { return; }
                if (files == null) return;
                java.util.Arrays.sort(files, new Comparator<FileHandle>() {
                    @Override public int compare(FileHandle a, FileHandle b) {
                        if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                        return a.name().compareToIgnoreCase(b.name());
                    }
                });
                for (FileHandle child : files) {
                    if (filter.test(child)) node.add(fileTree(child, maxDepth - 1, filter));
                }
            }
        });
        return node;
    }
    private static UiIcon fileIcon(FileHandle file) {
        String extension = file.extension().toLowerCase(java.util.Locale.ROOT);
        return extension.equals("java") || extension.equals("kt") || extension.equals("js") || extension.equals("ts")
            || extension.equals("json") || extension.equals("xml") || extension.equals("gradle") || extension.equals("gdx")
            ? UiIcon.CODE : extension.equals("md") || extension.equals("txt") ? UiIcon.TYPE : UiIcon.FILE;
    }

    public UiTreeView add(Node root) {
        if (root == null || root.parent != null || root.owner != null) throw new IllegalArgumentException("Root must be detached");
        roots.add(root); root.attach(this); structureChanged(); return this;
    }
    public boolean remove(Node root) {
        if (!roots.remove(root)) return false;
        root.attach(null);
        if (isInside(root, selected)) select(null);
        structureChanged(); return true;
    }
    private boolean isInside(Node root, Node node) {
        for (Node current = node; current != null; current = current.parent) if (current == root) return true;
        return false;
    }
    public UiTreeView setRoots(Node... nodes) {
        java.util.IdentityHashMap<Node, Boolean> unique = new java.util.IdentityHashMap<Node, Boolean>();
        if (nodes != null) for (Node node : nodes) {
            if (node == null || node.parent != null || node.owner != null && node.owner != this || unique.put(node, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Roots must be distinct and detached or already owned by this tree");
        }
        for (Node root : roots) root.attach(null);
        clearPointer();
        roots.clear(); selected = null;
        if (nodes != null) for (Node node : nodes) { roots.add(node); node.attach(this); }
        structureChanged(); return this;
    }
    public List<Node> getRoots() { return Collections.unmodifiableList(roots); }
    /** Defers row rebuilding until the matching outermost {@link #endUpdate()}. Calls may be nested. */
    public void beginUpdate() { updateDepth++; }
    /** Commits accumulated structural changes. Pair with {@code beginUpdate()} in a {@code finally} block. */
    public void endUpdate() {
        if (updateDepth == 0) throw new IllegalStateException("No tree update is active");
        updateDepth--;
        if (updateDepth == 0 && structureDirty) structureChanged();
    }
    /** Runs a group of mutations with one row rebuild, including when the mutation callback throws. */
    public UiTreeView update(Runnable changes) {
        if (changes == null) throw new IllegalArgumentException("Changes are required");
        beginUpdate();
        try { changes.run(); }
        finally { endUpdate(); }
        return this;
    }
    /** Returns the currently visible rows in screen order. */
    public List<Node> getVisibleNodes() {
        List<Node> result = new ArrayList<Node>(visibleRows.size());
        for (Row row : visibleRows) result.add(row.node);
        return Collections.unmodifiableList(result);
    }
    public Node getSelected() { return selected; }
    public void setSelected(Node node) {
        if (node != null && !contains(node)) throw new IllegalArgumentException("Selected node does not belong to this tree");
        select(node);
    }
    public UiTreeView onSelect(Consumer<Node> listener) { selection = listener; return this; }
    /** Runs on right-click, touch long-press or the keyboard menu key, with stage-space coordinates. */
    public UiTreeView onContextMenu(BiConsumer<Node, Vector2> listener) { contextMenu = listener; return this; }
    public UiTreeView interactionMode(InteractionMode mode) { clearPointer(); interactionMode = mode == null ? InteractionMode.AUTO : mode; return this; }
    public InteractionMode getInteractionMode() { return interactionMode; }
    public void expandAll() { expandRoots(true); }
    public void collapseAll() { expandRoots(false); }
    private void expandRoots(boolean expanded) {
        beginUpdate();
        try { for (Node root : roots) { if (expanded) expand(root); else collapse(root); } }
        finally { endUpdate(); }
    }
    public void setScrollOffset(float pixels) {
        if (!Float.isFinite(pixels)) throw new IllegalArgumentException("Scroll offset must be finite");
        scroll = MathUtils.clamp(pixels, 0, maxScroll());
        ui.requestRendering();
    }
    public float getScrollOffset() { return scroll; }
    @Override public com.badlogic.gdx.scenes.scene2d.Actor getScrollTarget() { return this; }
    @Override public Cursor.SystemCursor getCursor() { return isDisabled() ? Cursor.SystemCursor.Arrow : Cursor.SystemCursor.Hand; }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void activated() { }
    @Override protected boolean shouldInvokeClickCallback() { return !dragging && !longPressed; }
    @Override protected void interactionCancelled() { clearPointer(); hovered = lastClicked = null; }
    private void clearPointer() {
        activePointer = -1; pressedNode = null; dragging = pressedDisclosure = longPressed = false; holdTime = 0;
        consumedPointerY = framePointerY = 0;
    }
    private float rowHeight() { return Math.max(ROW_HEIGHT, UiTokens.FONT_BODY * ui.fonts().getScaleMultiplier() * 1.45f + 12); }
    private float maxScroll() { return Math.max(0, visibleRows.size() * rowHeight() - getHeight()); }
    @Override protected void sizeChanged() { super.sizeChanged(); if (visibleRows != null) scroll = MathUtils.clamp(scroll, 0, maxScroll()); }
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (isDisabled() || activePointer == -1 || button != Input.Buttons.LEFT) return false;
        if (longPressed) return true;
        if (Math.abs(deltaX) > Math.abs(deltaY) && !dragging) return false;
        float direction = framePointerY == 0 ? deltaY : framePointerY;
        return direction > 0 ? scroll < maxScroll() : direction < 0 && scroll > 0;
    }
    @Override public void getUnconsumedPointerGestureDelta(float localX, float localY, int button, float deltaX, float deltaY, Vector2 out) {
        out.set(deltaX, deltaY - consumedPointerY);
        consumedPointerY = 0;
    }
    @Override public float getPrefWidth() {
        if (widthDirty || measuredFontGeneration != ui.fonts().typographyGeneration()) {
            contentWidth = 0;
            for (Row row : visibleRows) measureRow(row.node, row.depth);
            measuredFontGeneration = ui.fonts().typographyGeneration();
            widthDirty = false;
            preferredWidthBuildCount++;
        }
        return Math.max(180, contentWidth + 30);
    }
    @Override public void invalidate() { super.invalidate(); widthDirty = true; }
    long preferredWidthBuildCount() { return preferredWidthBuildCount; }
    @Override public float getPrefHeight() { return 240; }

    private boolean contains(Node find) {
        for (Node root : roots) if (contains(root, find)) return true;
        return false;
    }
    private boolean contains(Node current, Node find) {
        if (current == find) return true;
        if (current.loaded) for (Node child : current.children) if (contains(child, find)) return true;
        return false;
    }
    private void select(Node node) {
        if (selected == node) return;
        Node previous = selected; selected = node;
        if (!WidgetSupport.changed(this)) { selected = previous; return; }
        if (selection != null) selection.accept(node);
        ui.requestRendering();
    }
    private void structureChanged() {
        structureDirty = true;
        if (rebuilding || updateDepth > 0) return;
        rebuilding = true;
        boolean complete = false;
        try {
            do { structureDirty = false; rebuildRows(); } while (structureDirty);
            complete = true;
        } finally {
            rebuilding = false;
            if (!complete) structureDirty = true;
            invalidateHierarchy(); ui.requestRendering();
        }
    }
    private void rebuildRows() {
        visibleRows.clear(); widthDirty = true;
        java.util.Arrays.fill(clippedLabels, null);
        for (Node root : roots) flatten(root, 0);
        scroll = MathUtils.clamp(scroll, 0, maxScroll());
        if (selected != null && rowOf(selected) == null) {
            Node visible = selected.parent;
            while (visible != null && rowOf(visible) == null) visible = visible.parent;
            select(visible);
        }
        if (pressedNode != null && rowOf(pressedNode) == null) clearPointer();
    }
    private void flatten(Node node, int depth) {
        visibleRows.add(new Row(node, depth));
        if (node.expanded) {
            node.ensureLoaded();
            for (Node child : node.children) flatten(child, depth + 1);
        }
    }
    private void measureRow(Node node, int depth) { contentWidth = Math.max(contentWidth, LEFT + depth * 16 + (node.isBranch() ? 82 : 52) + ui.fonts().width(this, node.label, 13)); }
    private void expand(Node node) { if (node.isBranch()) { node.setExpanded(true); for (Node child : node.children) expand(child); } }
    private void collapse(Node node) { node.setExpanded(false); if (node.loaded) for (Node child : node.children) collapse(child); }
    private Row rowOf(Node node) { for (Row row : visibleRows) if (row.node == node) return row; return null; }
    private Node hitRow(float localY) {
        if (localY < 0 || localY >= getHeight()) return null;
        int index = (int)Math.ceil((getHeight() - localY + scroll) / rowHeight()) - 1;
        return index >= 0 && index < visibleRows.size() ? visibleRows.get(index).node : null;
    }
    private boolean handleKey(int keycode) {
        if (isDisabled() || visibleRows.isEmpty()) return false;
        int index = selected == null ? -1 : indexOf(selected);
        Node node = selected;
        switch (keycode) {
            case Input.Keys.DOWN: select(visibleRows.get(Math.min(visibleRows.size() - 1, index + 1)).node); revealSelection(); return true;
            case Input.Keys.UP: select(visibleRows.get(Math.max(0, index < 0 ? 0 : index - 1)).node); revealSelection(); return true;
            case Input.Keys.HOME: select(visibleRows.get(0).node); revealSelection(); return true;
            case Input.Keys.END: select(visibleRows.get(visibleRows.size() - 1).node); revealSelection(); return true;
            case Input.Keys.RIGHT:
                if (node == null) select(visibleRows.get(0).node);
                else if (node.isBranch() && !node.isExpanded()) node.setExpanded(true);
                else if (node.isBranch() && node.hasChildren()) select(node.children.get(0));
                revealSelection(); return true;
            case Input.Keys.LEFT:
                if (node == null) select(visibleRows.get(0).node);
                else if (node.isBranch() && node.isExpanded()) node.setExpanded(false);
                else if (node.parent != null) select(node.parent);
                revealSelection(); return true;
            case Input.Keys.ENTER: case Input.Keys.SPACE:
                if (node != null && node.isBranch()) node.setExpanded(!node.isExpanded());
                return true;
            case Input.Keys.MENU:
                if (node != null && contextMenu != null) {
                    revealSelection();
                    contextMenu.accept(node, localToStageCoordinates(new Vector2(Math.min(getWidth() - 4, 60),
                        getHeight() - (indexOf(node) + .5f) * rowHeight() + scroll)));
                    return true;
                }
                return false;
            default: return false;
        }
    }
    private int indexOf(Node node) { for (int i = 0; i < visibleRows.size(); i++) if (visibleRows.get(i).node == node) return i; return -1; }
    private void revealSelection() {
        if (selected == null) return;
        int index = indexOf(selected);
        if (index < 0) return;
        float top = index * rowHeight(), bottom = top + rowHeight();
        float topVisible = scroll, bottomVisible = scroll + getHeight();
        if (top < topVisible) setScrollOffset(top);
        else if (bottom > bottomVisible) setScrollOffset(bottom - getHeight());
    }
    @Override public void act(float delta) {
        super.act(delta);
        if (activePointer < 0 || pressedNode == null || dragging || longPressed || holdTime < 0 || contextMenu == null || !touchInteraction()) return;
        holdTime += delta;
        if (holdTime < .5f) { ui.requestRendering(); return; }
        longPressed = true;
        select(pressedNode);
        if (rowOf(pressedNode) != null) contextMenu.accept(pressedNode, localToStageCoordinates(new Vector2(downX, downY)));
    }
    private boolean touchInteraction() {
        if (interactionMode != InteractionMode.AUTO) return interactionMode == InteractionMode.TOUCH;
        return Gdx.app != null && (Gdx.app.getType() == Application.ApplicationType.Android || Gdx.app.getType() == Application.ApplicationType.iOS);
    }

    /** One prepared caption per on-screen row; scrolling replaces old node references. */
    String fittedLabel(int index) {
        int needed = Math.min(visibleRows.size(), Math.max(1, (int)Math.ceil(Math.max(0, getHeight()) / rowHeight()) + 1));
        if (clippedLabels.length < needed || clippedLabels.length > Math.max(1, needed) * 2)
            clippedLabels = new CachedLabel[needed];
        Row row = visibleRows.get(index);
        int slot = index % clippedLabels.length;
        CachedLabel cached = clippedLabels[slot];
        if (cached == null || cached.node != row.node) clippedLabels[slot] = cached = new CachedLabel(row.node);
        float iconOffset = row.node.isBranch() ? DISCLOSURE_TARGET + 2 : 16;
        float width = Math.max(0, getWidth() - LEFT - row.depth * 16 - iconOffset - 35);
        return cached.fit.fit(ui, row.node.label, UiTokens.FONT_BODY, width, false);
    }

    private static final class CachedLabel {
        final Node node;
        final WidgetSupport.TextFit fit = new WidgetSupport.TextFit();
        CachedLabel(Node node) { this.node = node; }
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .45f : 1);
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        float rowHeight = rowHeight();
        scroll = MathUtils.clamp(scroll, 0, maxScroll());
        ui.renderer().roundRect(batch, x, y, width, height, UiTokens.RADIUS_SURFACE, ui.theme().surface, alpha);
        ui.renderer().border(batch, x, y, width, height, UiTokens.RADIUS_SURFACE, UiTokens.BORDER_WIDTH, isFocused() ? ui.theme().accent : ui.theme().border, alpha);
        batch.flush();
        if (!clipBegin(x + 1, y + 1, Math.max(0, width - 2), Math.max(0, height - 2))) return;
        int first = Math.max(0, (int)(scroll / rowHeight));
        int last = Math.min(visibleRows.size(), (int)Math.ceil((scroll + height) / rowHeight));
        for (int i = first; i < last; i++) {
            Row row = visibleRows.get(i);
            float rowY = y + height - (i + 1) * rowHeight + scroll;
            if (row.node == selected) ui.renderer().roundRect(batch, x + 5, rowY + 1, width - 10, rowHeight - 2, 5, ui.theme().accentSoft, alpha);
            else if (row.node == hovered) ui.renderer().roundRect(batch, x + 5, rowY + 1, width - 10, rowHeight - 2, 5, ui.theme().hover, alpha);
            float indentX = x + LEFT + row.depth * 16;
            float iconOffset = row.node.isBranch() ? DISCLOSURE_TARGET + 2 : 16;
            if (row.node.isBranch()) ui.renderer().icon(batch, row.node.isExpanded() ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT,
                indentX + (DISCLOSURE_TARGET - 12) * .5f, rowY + (rowHeight - 12) * .5f, 12, ui.theme().muted, alpha);
            ui.renderer().icon(batch, row.node.getIcon(), indentX + iconOffset, rowY + (rowHeight - 14) * .5f, 14,
                row.node.getIcon() == UiIcon.FOLDER ? ui.theme().warning : ui.theme().muted, alpha);
            float labelX = indentX + iconOffset + 21;
            String label = fittedLabel(i);
            ui.fonts().draw(batch, label, labelX, ui.fonts().centeredBaseline(rowY, rowHeight, UiTokens.FONT_BODY), UiTokens.FONT_BODY,
                row.node == selected ? ui.theme().text : ui.theme().muted, alpha);
        }
        batch.flush(); clipEnd();
        if (visibleRows.size() * rowHeight > height) {
            float thumbHeight = Math.max(20, height * height / (visibleRows.size() * rowHeight));
            float maxScroll = visibleRows.size() * rowHeight - height;
            float thumbY = y + height - thumbHeight - (height - thumbHeight) * scroll / maxScroll;
            ui.renderer().roundRect(batch, x + width - 5, thumbY + 3, 2, thumbHeight - 6, 1, ui.theme().muted, alpha * .45f);
        }
        drawFocus(batch, alpha, UiTokens.RADIUS_SURFACE);
    }
}
