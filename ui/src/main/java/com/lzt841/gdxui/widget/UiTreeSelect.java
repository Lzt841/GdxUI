package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiTokens;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A standard button with a virtualized hierarchical single-value chooser.
 * Tree navigation previews a value; Confirm or Enter commits one cancellable ChangeEvent.
 * Keys identify values independently of duplicate or subsequently replaced labels.
 */
public class UiTreeSelect extends UiButton {
    private static final int MAX_DEPTH = 128;
    private final UiTreeView tree;
    private final Map<String, Node> byKey = new HashMap<String, Node>();
    private final Map<String, UiTreeView.Node> treeByKey = new HashMap<String, UiTreeView.Node>();
    private List<Node> roots = Collections.emptyList();
    private Node value;
    private Consumer<Node> change;
    private boolean branchesAllowed, changing, revealOnOpen;
    private String placeholder = "Select an item", placeholderKey;
    private float popupWidth = 320, popupHeight = 360, savedScroll;
    private Popup popup;

    /** Immutable application data. Keys must be non-empty and unique across the complete tree. */
    public static final class Node {
        private final String key, label;
        private final UiIcon icon;
        private final List<Node> children;
        public Node(String key, String label, Node... children) { this(key, label, null, children); }
        public Node(String key, String label, UiIcon icon, Node... children) {
            if (key == null || key.isEmpty() || label == null || children == null)
                throw new IllegalArgumentException("A non-empty key, label and children are required");
            List<Node> copy = new ArrayList<Node>(children.length);
            for (Node child : children) {
                if (child == null) throw new IllegalArgumentException("Tree children cannot be null");
                copy.add(child);
            }
            this.key = key; this.label = label; this.icon = icon;
            this.children = Collections.unmodifiableList(copy);
        }
        public String getKey() { return key; }
        public String getLabel() { return label; }
        public UiIcon getIcon() { return icon; }
        public List<Node> getChildren() { return children; }
        public boolean isBranch() { return !children.isEmpty(); }
    }

    public UiTreeSelect(UiContext ui, Node... roots) {
        super(ui, "Select an item");
        leftAligned(true); trailingIcon(UiIcon.CHEVRON_DOWN);
        tree = new UiTreeView(ui);
        tree.setName("tree-select-tree");
        tree.onSelect(node -> { if (popup != null) popup.updateConfirm(); });
        items(roots);
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (!isDisabled() && (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP)) {
                    open(); return true;
                }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    /**
     * Replaces data atomically after validation. Preserves an existing key and its expansion state;
     * a removed key is cleared without a value event, as part of configuring the new data.
     */
    public UiTreeSelect items(Node... nodes) {
        if (nodes == null) throw new IllegalArgumentException("Tree roots are required");
        if (changing) throw new IllegalStateException("Do not replace tree data inside a ChangeEvent");
        Map<String, Node> next = new HashMap<String, Node>();
        Map<String, UiTreeView.Node> mapped = new HashMap<String, UiTreeView.Node>();
        UiTreeView.Node[] nextRoots = new UiTreeView.Node[nodes.length];
        List<Node> nextData = new ArrayList<Node>(nodes.length);
        for (int i = 0; i < nodes.length; i++) {
            nextRoots[i] = map(nodes[i], 0, next, mapped);
            nextData.add(nodes[i]);
        }
        String selected = getSelectedKey();
        close();
        tree.setRoots(nextRoots);
        roots = Collections.unmodifiableList(nextData);
        byKey.clear(); byKey.putAll(next);
        treeByKey.clear(); treeByKey.putAll(mapped);
        value = selected == null ? null : byKey.get(selected);
        if (!selectable(value)) value = null;
        savedScroll = 0; revealOnOpen = value != null;
        refreshCaption();
        return this;
    }

    private UiTreeView.Node map(Node node, int depth, Map<String, Node> next, Map<String, UiTreeView.Node> mapped) {
        if (node == null || depth >= MAX_DEPTH)
            throw new IllegalArgumentException("Tree nodes must be non-null and at most 128 levels deep");
        if (next.put(node.key, node) != null) throw new IllegalArgumentException("Duplicate tree key: " + node.key);
        UiTreeView.Node result = new UiTreeView.Node(node.label, node.icon, node.key);
        for (Node child : node.children) result.add(map(child, depth + 1, next, mapped));
        UiTreeView.Node previous = treeByKey.get(node.key);
        if (previous != null && previous.isExpanded()) result.setExpanded(true);
        mapped.put(node.key, result);
        return result;
    }

    public List<Node> getItems() { return roots; }
    public Node getSelectedNode() { return value; }
    public String getSelectedKey() { return value == null ? null : value.key; }
    public String getSelectedLabel() { return value == null ? null : value.label; }

    /** Selects or clears a key through the same cancellable event as user confirmation. */
    public boolean setSelectedKey(String key) {
        Node candidate = key == null ? null : byKey.get(key);
        if (key != null && candidate == null) throw new IllegalArgumentException("Unknown tree key: " + key);
        if (candidate != null && !selectable(candidate)) throw new IllegalArgumentException("Branch selection is disabled");
        boolean accepted = commit(candidate);
        if (accepted && popup != null) {
            UiTreeView.Node selected = value == null ? null : treeByKey.get(value.key);
            expandParents(selected);
            tree.setSelected(selected);
            if (selected != null) reveal(selected);
            revealOnOpen = false;
            popup.updateConfirm();
        }
        return accepted;
    }
    public UiTreeSelect selectedKey(String key) { setSelectedKey(key); return this; }
    public UiTreeSelect onChange(Consumer<Node> listener) { change = listener; return this; }
    public boolean isBranchSelectionAllowed() { return branchesAllowed; }

    /** A cancelled clear leaves both the previous branch value and branch policy intact. */
    public UiTreeSelect allowBranchSelection(boolean allow) {
        if (!allow && value != null && value.isBranch() && !commit(null)) return this;
        branchesAllowed = allow;
        if (popup != null) popup.updateConfirm();
        return this;
    }
    public UiTreeSelect placeholder(String text) {
        if (text == null) throw new IllegalArgumentException("Placeholder is required");
        placeholderKey = null; placeholder = text; refreshCaption(); return this;
    }
    /** Localizes the empty-value placeholder; selected labels always come from application data. */
    @Override public UiTreeSelect localize(String key) {
        placeholderKey = key;
        if (key != null) placeholder = ui.tr(key);
        refreshCaption(); return this;
    }
    public UiTreeSelect popupSize(float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0)
            throw new IllegalArgumentException("Popup dimensions must be finite and positive");
        popupWidth = width; popupHeight = height;
        if (popup != null) popup.position();
        return this;
    }

    /** Owned view for expansion and interaction-mode configuration; do not reparent it or replace its roots/listener. */
    public UiTreeView getTreeView() { return tree; }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }

    public void open() {
        Stage stage = getStage();
        if (isOpen() || stage == null || isDisabled() || !ownerVisible() || roots.isEmpty()) return;
        Popup opening = new Popup(stage);
        popup = opening;
        stage.addActor(opening);
        if (!stage.setKeyboardFocus(tree)) { close(); return; }
        stage.setScrollFocus(tree);
        UiTreeView.Node node = value == null ? null : treeByKey.get(value.key);
        expandParents(node);
        tree.setSelected(node);
        tree.setScrollOffset(savedScroll);
        if (revealOnOpen && node != null) reveal(node);
        revealOnOpen = false;
        opening.updateConfirm();
        selected(true); ui.requestRendering();
    }

    /** Confirms the highlighted eligible node. Cancellation keeps the popup and preview open. */
    public boolean confirmSelection() {
        UiTreeView.Node highlighted = tree.getSelected();
        Node candidate = highlighted == null ? null : byKey.get(highlighted.getValue());
        if (candidate == null || !selectable(candidate) || !commit(candidate)) return false;
        close(); return true;
    }

    private boolean commit(Node candidate) {
        if (value == candidate) return true;
        if (changing) throw new IllegalStateException("Do not change a tree selection inside a ChangeEvent");
        Node previous = value;
        changing = true; value = candidate; refreshCaption();
        boolean accepted;
        try { accepted = WidgetSupport.changed(this); }
        catch (RuntimeException error) { value = previous; refreshCaption(); throw error; }
        finally { changing = false; }
        if (!accepted) { value = previous; refreshCaption(); return false; }
        revealOnOpen = true;
        refreshCaption();
        if (change != null) change.accept(candidate);
        ui.requestRendering(); return true;
    }

    public void close() {
        if (popup == null) return;
        Popup closing = popup; popup = null;
        Stage stage = closing.getStage();
        savedScroll = tree.getScrollOffset();
        boolean keyboard = stage != null && inside(stage.getKeyboardFocus(), closing);
        boolean scrolling = stage != null && inside(stage.getScrollFocus(), closing);
        tree.remove(); closing.remove(); selected(false);
        if (stage != null) {
            if (keyboard) {
                Actor target = validFocus(closing.previousFocus, stage) ? closing.previousFocus
                    : validFocus(this, stage) ? this : null;
                stage.setKeyboardFocus(target);
            }
            if (scrolling) stage.setScrollFocus(validFocus(closing.previousScroll, stage) ? closing.previousScroll : null);
        }
        ui.requestRendering();
    }

    private boolean selectable(Node node) { return node != null && (branchesAllowed || !node.isBranch()); }
    private boolean ownerVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false;
        return true;
    }
    private static boolean inside(Actor actor, Actor parent) { return actor == parent || actor != null && actor.isDescendantOf(parent); }
    private static boolean validFocus(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage || actor instanceof UiControl && !((UiControl)actor).isFocusable()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false;
        return true;
    }
    private void reveal(UiTreeView.Node node) {
        List<UiTreeView.Node> rows = tree.getVisibleNodes();
        int index = rows.indexOf(node);
        if (index < 0) return;
        float rowHeight = Math.max(UiTokens.HEIGHT_TOUCH_TARGET,
            UiTokens.FONT_BODY * ui.fonts().getScaleMultiplier() * 1.45f + 12);
        float top = index * rowHeight, bottom = top + rowHeight, scroll = tree.getScrollOffset();
        if (top < scroll) tree.setScrollOffset(top);
        else if (bottom > scroll + tree.getHeight()) tree.setScrollOffset(bottom - tree.getHeight());
    }
    private static void expandParents(UiTreeView.Node node) {
        if (node == null) return;
        List<UiTreeView.Node> parents = new ArrayList<UiTreeView.Node>();
        for (UiTreeView.Node parent = node.getParent(); parent != null; parent = parent.getParent()) parents.add(parent);
        for (int i = parents.size() - 1; i >= 0; i--) parents.get(i).setExpanded(true);
    }
    private void refreshCaption() {
        if (placeholderKey != null) placeholder = ui.tr(placeholderKey);
        super.setText(value == null ? placeholder : value.label);
    }

    @Override protected void activated() { if (isOpen()) close(); else open(); }
    @Override protected void interactionCancelled() { close(); }
    @Override public boolean remove() { close(); return super.remove(); }
    @Override public void act(float delta) {
        super.act(delta);
        if (popup != null && !isOpen()) close();
        if (placeholderKey != null && value == null) refreshCaption();
    }
    @Override public UiTreeSelect icon(UiIcon icon) { super.icon(icon); return this; }
    @Override public UiTreeSelect variant(Variant variant) { super.variant(variant); return this; }
    @Override public UiTreeSelect onClick(Runnable listener) { super.onClick(listener); return this; }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        final Stage ownerStage;
        final Actor previousFocus, previousScroll;
        final UiPanel panel = new UiPanel(ui);
        final UiButton cancel = new UiButton(ui, ui.tr("action.cancel")).localize("action.cancel");
        final UiButton confirm = new UiButton(ui, ui.tr("action.confirm"), Variant.PRIMARY).localize("action.confirm");
        final PickerPopupLayout placement = new PickerPopupLayout();
        final Vector2 anchor = new Vector2();
        float anchorX, anchorY, stageWidth, stageHeight, ownerWidth, ownerHeight;
        boolean shift;
        Popup(Stage stage) {
            ownerStage = stage; previousFocus = stage.getKeyboardFocus(); previousScroll = stage.getScrollFocus();
            setName("tree-select-popup");
            cancel.setName("tree-select-cancel"); confirm.setName("tree-select-confirm");
            cancel.onClick(UiTreeSelect.this::close); confirm.onClick(UiTreeSelect.this::confirmSelection);
            panel.pad(0); panel.addActor(tree); panel.addActor(cancel); panel.addActor(confirm); addActor(panel);
            position();
            addCaptureListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = true;
                    if (keycode == Input.Keys.ESCAPE) { close(); event.stop(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        boolean backwards = shift || Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                            || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                        nextFocus(backwards); event.stop(); return true;
                    }
                    if ((keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE) && event.getTarget() == tree) {
                        UiTreeView.Node node = tree.getSelected();
                        if (node != null && selectable(byKey.get(node.getValue()))) {
                            confirmSelection(); event.stop(); return true;
                        }
                    }
                    return false;
                }
                @Override public boolean keyUp(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = false;
                    return false;
                }
            });
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() != Popup.this) return false;
                    if (button == Input.Buttons.LEFT || button == Input.Buttons.RIGHT) { close(); event.stop(); return true; }
                    return false;
                }
            });
        }
        @Override public boolean capturesTab(boolean backwards) { return true; }
        void updateConfirm() {
            UiTreeView.Node node = tree.getSelected();
            confirm.setDisabled(node == null || !selectable(byKey.get(node.getValue())));
        }
        void nextFocus(boolean backwards) {
            Actor focus = ownerStage.getKeyboardFocus();
            if (backwards) ownerStage.setKeyboardFocus(focus == tree ? (confirm.isDisabled() ? cancel : confirm)
                : focus == confirm ? cancel : tree);
            else ownerStage.setKeyboardFocus(focus == tree ? cancel : focus == cancel && !confirm.isDisabled() ? confirm : tree);
        }
        void position() {
            stageWidth = ownerStage.getWidth(); stageHeight = ownerStage.getHeight();
            ownerWidth = UiTreeSelect.this.getWidth(); ownerHeight = UiTreeSelect.this.getHeight();
            setBounds(0, 0, stageWidth, stageHeight);
            UiTreeSelect.this.localToStageCoordinates(anchor.set(0, 0)); anchorX = anchor.x; anchorY = anchor.y;
            float width = Math.min(Math.max(UiTreeSelect.this.getWidth(), popupWidth), Math.max(1, stageWidth - 16));
            float height = Math.min(popupHeight, Math.max(1, stageHeight - 16));
            placement.layout(stageWidth, stageHeight, width, height, anchorX, anchorY, UiTreeSelect.this.getHeight(), false);
            panel.setBounds(placement.panelX, placement.panelY, placement.panelWidth, placement.panelHeight);
            float footer = Math.min(56, Math.max(0, panel.getHeight() - 16));
            tree.setBounds(8, footer + 8, Math.max(0, panel.getWidth() - 16), Math.max(0, panel.getHeight() - footer - 16));
            float actionWidth = Math.max(0, (panel.getWidth() - 24) * .5f);
            cancel.setBounds(8, 8, actionWidth, Math.min(44, footer));
            confirm.setBounds(16 + actionWidth, 8, actionWidth, Math.min(44, footer));
        }
        @Override public void act(float delta) {
            super.act(delta);
            if (popup != this) return;
            UiTreeSelect.this.localToStageCoordinates(anchor.set(0, 0));
            if (UiTreeSelect.this.getStage() != ownerStage || isDisabled() || !ownerVisible() || !isVisible()
                || ownerStage.getWidth() != stageWidth || ownerStage.getHeight() != stageHeight
                || UiTreeSelect.this.getWidth() != ownerWidth || UiTreeSelect.this.getHeight() != ownerHeight
                || Math.abs(anchor.x - anchorX) > .5f || Math.abs(anchor.y - anchorY) > .5f
                || !inside(ownerStage.getKeyboardFocus(), this)) close();
        }
    }
}
