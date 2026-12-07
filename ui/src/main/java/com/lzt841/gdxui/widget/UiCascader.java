package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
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
 * Hierarchical single-value selection using adjacent sibling columns and explicit confirmation.
 * Each column is a fixed-row-height virtual list. Narrow popups show the current column with
 * a breadcrumb and Back action; browsing never changes the committed value.
 */
public final class UiCascader extends UiButton {
    private static final int MAX_DEPTH = 128;
    private final Map<String, Entry> byKey = new HashMap<String, Entry>();
    private List<Node> roots = Collections.emptyList();
    private Node value;
    private Consumer<Node> change;
    private boolean branchesAllowed, changing, openingPopup;
    private String placeholderKey = "cascader.placeholder", placeholder;
    private float popupWidth = 640, popupHeight = 380, columnWidth = 200;
    private Popup popup;

    /** Immutable data; keys are unique across the complete hierarchy, labels may repeat. */
    public static final class Node {
        private final String key, label;
        private final List<Node> children;
        public Node(String key, String label, Node... children) {
            if (key == null || key.trim().isEmpty() || label == null || children == null)
                throw new IllegalArgumentException("A nonblank key, label and children array are required");
            List<Node> copy = new ArrayList<Node>(children.length);
            for (Node child : children) {
                if (child == null) throw new IllegalArgumentException("Cascader children cannot be null");
                copy.add(child);
            }
            this.key = key; this.label = label; this.children = Collections.unmodifiableList(copy);
        }
        public String getKey() { return key; }
        public String getLabel() { return label; }
        public List<Node> getChildren() { return children; }
        public boolean isBranch() { return !children.isEmpty(); }
    }
    private static final class Entry {
        final Node node;
        final Entry parent;
        final int index;
        Entry(Node node, Entry parent, int index) { this.node = node; this.parent = parent; this.index = index; }
    }

    public UiCascader(UiContext ui, Node... nodes) {
        super(ui, ""); placeholder = ui.tr(placeholderKey);
        leftAligned(true); trailingIcon(UiIcon.CHEVRON_DOWN); items(nodes);
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (!isDisabled() && (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP)) { open(); return true; }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    /** Validates the whole replacement before closing the popup or changing current data. */
    public UiCascader items(Node... nodes) {
        requireMutable();
        if (nodes == null) throw new IllegalArgumentException("Cascader roots are required");
        Map<String, Entry> next = new HashMap<String, Entry>();
        List<Node> snapshot = new ArrayList<Node>(nodes.length);
        for (int i = 0; i < nodes.length; i++) { validateNode(nodes[i], null, i, 0, next); snapshot.add(nodes[i]); }
        String selected = getSelectedKey(); close();
        roots = Collections.unmodifiableList(snapshot); byKey.clear(); byKey.putAll(next);
        Entry entry = selected == null ? null : byKey.get(selected); value = entry != null && selectable(entry.node) ? entry.node : null;
        refreshCaption(); ui.requestRendering(); return this;
    }
    private static void validateNode(Node node, Entry parent, int index, int depth, Map<String, Entry> entries) {
        if (node == null || depth >= MAX_DEPTH) throw new IllegalArgumentException("Cascader nodes must be non-null and no deeper than 128 levels");
        Entry entry = new Entry(node, parent, index);
        if (entries.put(node.key, entry) != null) throw new IllegalArgumentException("Duplicate cascader key: " + node.key);
        for (int i = 0; i < node.children.size(); i++) validateNode(node.children.get(i), entry, i, depth + 1, entries);
    }
    public List<Node> getItems() { return roots; }
    public Node getSelectedNode() { return value; }
    public String getSelectedKey() { return value == null ? null : value.key; }
    public String getSelectedLabel() { return value == null ? null : value.label; }
    public List<Node> getSelectedPath() { return immutablePath(value); }
    public UiCascader onChange(Consumer<Node> listener) { change = listener; return this; }
    public UiCascader selectedKey(String key) { setSelectedKey(key); return this; }
    /** Null clears; a non-null key must exist and satisfy the current branch-selection policy. */
    public boolean setSelectedKey(String key) {
        requireMutable(); Node candidate = resolve(key);
        if (candidate != null && !selectable(candidate)) throw new IllegalArgumentException("Branch selection is disabled");
        Popup current = popup; Actor keyboard = current == null ? null : current.ownerStage.getKeyboardFocus(), scroll = current == null ? null : current.ownerStage.getScrollFocus();
        if (current != null && !current.prepareNavigation()) return false;
        boolean accepted;
        try { accepted = commit(candidate); }
        catch (RuntimeException | Error failure) { if (popup == current && current != null) current.restoreFocus(keyboard, scroll); throw failure; }
        if (!accepted) { if (popup == current && current != null) current.restoreFocus(keyboard, scroll); return false; }
        if (popup != null) { popup.resetTo(value); popup.focusActive(); }
        return true;
    }
    public boolean isBranchSelectionAllowed() { return branchesAllowed; }
    /** Turning this off clears an existing branch through the same cancellable change event. */
    public UiCascader allowBranchSelection(boolean value) {
        requireMutable(); if (branchesAllowed == value) return this;
        if (!value && this.value != null && this.value.isBranch()) {
            Node previous = this.value; branchesAllowed = false;
            try { if (!commit(null)) branchesAllowed = true; }
            catch (RuntimeException | Error failure) {
                // Event failures restored the old branch, so restore its policy.
                // An accepted onChange failure keeps the new value and policy.
                if (this.value == previous) branchesAllowed = true;
                throw failure;
            } finally { if (popup != null) popup.updateActions(); }
        } else { branchesAllowed = value; if (popup != null) popup.updateActions(); }
        return this;
    }
    public UiCascader placeholder(String text) {
        requireMutable(); if (text == null) throw new IllegalArgumentException("Placeholder is required");
        placeholderKey = null; placeholder = text; refreshCaption(); return this;
    }
    /** Localizes only the empty placeholder, never application-supplied node labels. */
    @Override public UiCascader localize(String key) {
        requireMutable(); placeholderKey = key; if (key != null) placeholder = ui.tr(key); refreshCaption(); return this;
    }
    public UiCascader popupSize(float width, float height) {
        requireMutable(); positive(width, "Popup width"); positive(height, "Popup height"); popupWidth = width; popupHeight = height;
        if (popup != null) popup.position(); return this;
    }
    /** Base logical column width; wider fonts request proportionally wider columns. */
    public UiCascader columnWidth(float width) {
        requireMutable(); positive(width, "Column width"); columnWidth = width; if (popup != null) popup.position(); return this;
    }
    private static void positive(float value, String name) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be finite and positive");
    }
    private void requireMutable() {
        if (changing || openingPopup) throw new IllegalStateException("Do not mutate cascader selection or configuration during ChangeEvent or popup opening");
    }
    private Node resolve(String key) {
        if (key == null) return null;
        Entry entry = byKey.get(key); if (entry == null) throw new IllegalArgumentException("Unknown cascader key: " + key); return entry.node;
    }
    private boolean selectable(Node node) { return node != null && (branchesAllowed || !node.isBranch()); }
    private List<Node> mutablePath(Node node) {
        List<Node> result = new ArrayList<Node>();
        for (Entry entry = node == null ? null : byKey.get(node.key); entry != null; entry = entry.parent) result.add(entry.node);
        Collections.reverse(result); return result;
    }
    private List<Node> immutablePath(Node node) { return Collections.unmodifiableList(mutablePath(node)); }
    private boolean commit(Node candidate) {
        if (candidate == value) return true;
        requireMutable(); Node previous = value; value = candidate; changing = true; refreshCaption();
        boolean accepted;
        try { accepted = WidgetSupport.changed(this); }
        catch (RuntimeException | Error failure) { value = previous; refreshCaption(); throw failure; }
        finally { changing = false; }
        if (!accepted) { value = previous; refreshCaption(); return false; }
        if (change != null) change.accept(value); ui.requestRendering(); return true;
    }
    private void refreshCaption() {
        if (placeholderKey != null) placeholder = ui.tr(placeholderKey);
        super.setText(value == null ? placeholder == null ? "" : placeholder : value.label);
    }

    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        requireMutable(); Stage stage = getStage();
        if (isOpen() || stage == null || isDisabled() || !ownerVisible() || roots.isEmpty()) return;
        Group ownerParent = getParent(); Popup opening = new Popup(stage); popup = opening; openingPopup = true;
        try {
            stage.addActor(opening); opening.resetTo(value);
            if (!stage.setKeyboardFocus(opening.activeList()) || !openingIsValid(opening, stage, ownerParent)
                || !stage.setScrollFocus(opening.activeList().getScrollPane()) || !openingIsValid(opening, stage, ownerParent)) {
                retireOpening(opening); return;
            }
            selected(true); ui.requestRendering();
        } catch (RuntimeException | Error failure) {
            try { retireOpening(opening); }
            catch (RuntimeException | Error cleanupFailure) { if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure); }
            throw failure;
        } finally { openingPopup = false; }
    }
    private boolean openingIsValid(Popup opening, Stage stage, Group ownerParent) {
        return popup == opening && opening.getStage() == stage && inside(stage.getKeyboardFocus(), opening) && !isDisabled() && ownerVisible()
            && getStage() == stage && getParent() == ownerParent;
    }
    private void retireOpening(Popup opening) {
        if (popup == opening) close();
        // A focus callback can close the popup before Stage finishes assigning
        // its incoming focus. Clear that late assignment even after removal.
        Stage stage = opening.ownerStage;
        if (inside(stage.getKeyboardFocus(), opening))
            stage.setKeyboardFocus(validFocus(opening.previousFocus, stage) ? opening.previousFocus : validFocus(this, stage) ? this : null);
        if (inside(stage.getScrollFocus(), opening))
            stage.setScrollFocus(validFocus(opening.previousScroll, stage) ? opening.previousScroll : null);
    }
    /** Cancels browsing without sending a value event. */
    public void close() {
        if (popup == null) return;
        Popup closing = popup; popup = null; Stage stage = closing.getStage();
        boolean keyboard = stage != null && inside(stage.getKeyboardFocus(), closing), scroll = stage != null && inside(stage.getScrollFocus(), closing);
        if (stage != null) cancelTouches(stage, closing);
        for (Column column : closing.columns) column.list.setVisible(false);
        closing.remove(); selected(false);
        if (stage != null) {
            if (keyboard) stage.setKeyboardFocus(validFocus(closing.previousFocus, stage) ? closing.previousFocus : validFocus(this, stage) ? this : null);
            if (scroll) stage.setScrollFocus(validFocus(closing.previousScroll, stage) ? closing.previousScroll : null);
        }
        ui.requestRendering();
    }
    /** Leaves the popup open after a veto or thrown change listener; Confirm is the only browsing commit. */
    public boolean confirmSelection() {
        requireMutable(); if (!isOpen()) return false; Popup current = popup;
        Node candidate = current.preview.isEmpty() ? null : current.preview.get(current.preview.size() - 1);
        if (!selectable(candidate) || !commit(candidate)) return false;
        if (popup == current) close(); return true;
    }
    /** Previews the full ancestry of a key without committing it. Requires an open popup. */
    public boolean previewKey(String key) {
        requireMutable(); Node node = resolve(key); if (popup == null || node == null) return false;
        if (!popup.prepareNavigation()) return false;
        popup.resetTo(node); popup.focusActive(); return true;
    }
    public String getPreviewKey() {
        List<Node> path = popup == null ? getSelectedPath() : popup.preview;
        return path.isEmpty() ? null : path.get(path.size() - 1).key;
    }
    public List<Node> getPreviewPath() { return popup == null ? getSelectedPath() : Collections.unmodifiableList(new ArrayList<Node>(popup.preview)); }
    /** Moves the visible column to its parent while retaining the current preview. */
    public boolean back() {
        requireMutable(); if (popup == null || popup.active == 0) return false;
        if (!popup.prepareNavigation()) return false;
        popup.active--; popup.positionColumns(); popup.focusActive(); return true;
    }
    public int getColumnCount() { return popup == null ? 0 : popup.columns.size(); }
    public int getActiveColumnIndex() { return popup == null ? -1 : popup.active; }
    public boolean isCompactMode() { return popup != null && popup.compact; }
    /** Owned column for scrolling/diagnostics only; do not replace its data, callbacks or parent. */
    public UiVirtualList<Node> getColumnList(int depth) { return popup == null || depth < 0 || depth >= popup.columns.size() ? null : popup.columns.get(depth).list; }
    public UiButton getConfirmButton() { return popup == null ? null : popup.confirm; }
    public UiButton getCancelButton() { return popup == null ? null : popup.cancel; }
    public UiButton getBackButton() { return popup == null ? null : popup.back; }

    private boolean ownerVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true;
    }
    private static boolean inside(Actor actor, Actor ancestor) { return actor != null && (actor == ancestor || actor.isDescendantOf(ancestor)); }
    private static boolean validFocus(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage || actor instanceof UiControl && !((UiControl)actor).isFocusable()) return false;
        // Group.removeActor clears parent before invoking setStage(null). During
        // that callback the old Stage identity alone does not prove attachment.
        if (actor.getParent() == null && actor != stage.getRoot()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false; return true;
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        stage.cancelTouchFocus(actor);
        if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) cancelTouches(stage, child);
    }
    @Override protected void activated() { if (isOpen()) close(); else open(); }
    @Override protected void interactionCancelled() { close(); super.interactionCancelled(); }
    @Override public boolean remove() { close(); return super.remove(); }
    @Override public void act(float delta) {
        super.act(delta); if (popup != null && !isOpen()) close(); if (placeholderKey != null && value == null) refreshCaption();
    }
    @Override public UiCascader icon(UiIcon value) { super.icon(value); return this; }
    @Override public UiCascader variant(Variant value) { super.variant(value); return this; }
    @Override public UiCascader onClick(Runnable listener) { super.onClick(listener); return this; }

    private final class Column {
        final int depth;
        final UiVirtualList<Node> list;
        List<Node> data;
        Column(int depth) {
            this.depth = depth;
            list = new UiVirtualList<Node>(ui, 44, () -> {
                UiButton row = new UiButton(ui, "", Variant.GHOST).leftAligned(true); row.setFocusable(false); return row;
            }, (actor, node) -> {
                UiButton row = (UiButton)actor; row.setText(node.label); row.trailingIcon(node.isBranch() ? UiIcon.CHEVRON_RIGHT : null);
                boolean current = popup != null && depth < popup.preview.size() && popup.preview.get(depth) == node;
                row.selected(current); row.variant(current ? Variant.SECONDARY : Variant.GHOST);
                row.onClick(() -> { if (popup != null) popup.choose(depth, node, true); });
            });
            list.setName("cascader-column-" + depth);
        }
        void data(List<Node> next) {
            if (data == next) return; data = next; list.items(next); list.getScrollPane().setScrollY(0); list.getScrollPane().updateVisualScroll();
        }
    }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        final Stage ownerStage;
        final Actor previousFocus, previousScroll;
        final UiPanel panel = new UiPanel(ui);
        final UiButton back = new UiButton(ui, ui.tr("cascader.back"), Variant.GHOST).localize("cascader.back").icon(UiIcon.CHEVRON_LEFT);
        final UiButton cancel = new UiButton(ui, ui.tr("action.cancel")).localize("action.cancel");
        final UiButton confirm = new UiButton(ui, ui.tr("action.confirm"), Variant.PRIMARY).localize("action.confirm");
        final UiLabel breadcrumb = new UiLabel(ui, "", UiTokens.FONT_BODY);
        final PickerPopupLayout placement = new PickerPopupLayout();
        final Vector2 anchor = new Vector2();
        final List<Column> columns = new ArrayList<Column>();
        List<Node> preview = new ArrayList<Node>();
        float anchorX, anchorY, stageWidth, stageHeight, ownerWidth, ownerHeight, header, footer, inset, gap;
        float fontScale = Float.NaN, spacing = Float.NaN, padding = Float.NaN;
        String locale;
        int active;
        boolean compact, shift, configuring;
        Popup(Stage stage) {
            ownerStage = stage; previousFocus = stage.getKeyboardFocus(); previousScroll = stage.getScrollFocus();
            setName("cascader-popup"); setTouchable(Touchable.enabled); setTransform(false);
            back.setName("cascader-back"); cancel.setName("cascader-cancel"); confirm.setName("cascader-confirm"); breadcrumb.setName("cascader-breadcrumb");
            back.onClick(UiCascader.this::back); cancel.onClick(UiCascader.this::close); confirm.onClick(UiCascader.this::confirmSelection);
            panel.pad(0); panel.setTouchable(Touchable.enabled); panel.addActor(back); panel.addActor(breadcrumb); panel.addActor(cancel); panel.addActor(confirm); addActor(panel);
            addCaptureListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = true;
                    if (keycode == Input.Keys.ESCAPE) { close(); event.stop(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        boolean backwards = shift || Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                        nextFocus(backwards); event.stop(); return true;
                    }
                    if (!inColumn(event.getTarget())) return false;
                    if (keycode == Input.Keys.LEFT || keycode == Input.Keys.BACKSPACE) { UiCascader.this.back(); event.stop(); return true; }
                    if (keycode == Input.Keys.UP || keycode == Input.Keys.DOWN || keycode == Input.Keys.HOME || keycode == Input.Keys.END) {
                        navigate(keycode); event.stop(); return true;
                    }
                    if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE) {
                        Node node = active < preview.size() ? preview.get(active) : null;
                        if (node == null && !columns.get(active).data.isEmpty()) node = columns.get(active).data.get(0);
                        if (node != null) choose(active, node, true);
                        event.stop(); return true;
                    }
                    return false;
                }
                @Override public boolean keyUp(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = false; return false;
                }
            });
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() != Popup.this || button != Input.Buttons.LEFT && button != Input.Buttons.RIGHT) return false;
                    close(); event.stop(); return true;
                }
            });
        }
        @Override public boolean capturesTab(boolean backwards) { return true; }
        UiVirtualList<Node> activeList() { return columns.get(active).list; }
        boolean inColumn(Actor actor) {
            if (actor == this) return true;
            for (Column column : columns) if (inside(actor, column.list)) return true; return false;
        }
        void resetTo(Node node) {
            preview = mutablePath(node); active = preview.isEmpty() ? 0 : preview.size() - 1 + (preview.get(preview.size() - 1).isBranch() ? 1 : 0);
            rebuildColumns(); position(); revealSelections();
        }
        void rebuildColumns() {
            if (configuring) return; configuring = true;
            try {
                int count = Math.max(1, preview.size() + (!preview.isEmpty() && preview.get(preview.size() - 1).isBranch() ? 1 : 0));
                while (columns.size() > count) { Column column = columns.remove(columns.size() - 1); column.list.setVisible(false); column.list.remove(); }
                while (columns.size() < count) { Column column = new Column(columns.size()); columns.add(column); panel.addActor(column.list); }
                for (int depth = 0; depth < count; depth++) {
                    Column column = columns.get(depth); List<Node> data = depth == 0 ? roots : preview.get(depth - 1).children;
                    if (column.data != data) column.data(data); else column.list.refresh();
                }
                active = Math.min(active, count - 1); updateActions();
            } finally { configuring = false; }
        }
        boolean choose(int depth, Node node, boolean advance) {
            if (popup != this || depth < 0 || depth >= columns.size()) return false;
            // Preflight focus loss before hiding/removing the old column. If a
            // listener vetoes it, preserve the old preview and visible controller.
            if (!prepareNavigation()) return false;
            List<Node> next = new ArrayList<Node>(preview.subList(0, Math.min(depth, preview.size()))); next.add(node);
            preview = next; active = depth + (advance && node.isBranch() ? 1 : 0);
            rebuildColumns(); positionColumns(); revealSelections(); focusActive(); ui.requestRendering(); return true;
        }
        void navigate(int key) {
            Column column = columns.get(active); if (column.data.isEmpty()) return;
            Node selected = active < preview.size() ? preview.get(active) : null;
            Entry entry = selected == null ? null : byKey.get(selected.key); int index = entry == null ? -1 : entry.index;
            if (key == Input.Keys.HOME) index = 0;
            else if (key == Input.Keys.END) index = column.data.size() - 1;
            else if (index < 0) index = key == Input.Keys.UP ? column.data.size() - 1 : 0;
            else index = Math.max(0, Math.min(column.data.size() - 1, index + (key == Input.Keys.UP ? -1 : 1)));
            choose(active, column.data.get(index), false);
        }
        void revealSelections() {
            for (int depth = 0; depth < columns.size() && depth < preview.size(); depth++) {
                Column column = columns.get(depth); if (!column.list.isVisible()) continue;
                Entry entry = byKey.get(preview.get(depth).key); if (entry != null) column.list.scrollToIndex(entry.index);
            }
        }
        void focusActive() {
            if (getStage() == null || columns.isEmpty()) return;
            // A focus-gain veto leaves the visible Popup controller in charge;
            // it handles the same navigation keys and Tab can retry the list.
            if (ownerStage.setKeyboardFocus(activeList())) ownerStage.setScrollFocus(activeList().getScrollPane());
        }
        boolean prepareNavigation() {
            Actor keyboard = ownerStage.getKeyboardFocus(), scroll = ownerStage.getScrollFocus();
            if (!ownerStage.setKeyboardFocus(this)) return false;
            if (inside(scroll, this) && !ownerStage.setScrollFocus(null)) { restoreFocus(keyboard, scroll); return false; }
            return true;
        }
        void restoreFocus(Actor keyboard, Actor scroll) {
            if (validFocus(keyboard, ownerStage)) ownerStage.setKeyboardFocus(keyboard);
            else if (keyboard == null) ownerStage.setKeyboardFocus(null);
            if (validFocus(scroll, ownerStage)) ownerStage.setScrollFocus(scroll);
            else if (scroll == null) ownerStage.setScrollFocus(null);
        }
        void updateActions() {
            Node node = preview.isEmpty() ? null : preview.get(preview.size() - 1); confirm.setDisabled(!selectable(node)); back.setDisabled(active == 0);
            StringBuilder text = new StringBuilder(ui.tr("cascader.root"));
            for (int i = 0; i < active && i < preview.size(); i++) text.append(" / ").append(preview.get(i).label);
            breadcrumb.setText(text.toString());
        }
        void nextFocus(boolean backwards) {
            List<Actor> order = new ArrayList<Actor>(); order.add(activeList()); if (!back.isDisabled()) order.add(back); order.add(cancel); if (!confirm.isDisabled()) order.add(confirm);
            int index = order.indexOf(ownerStage.getKeyboardFocus()); index = index < 0 ? 0 : (index + (backwards ? order.size() - 1 : 1)) % order.size();
            ownerStage.setKeyboardFocus(order.get(index));
        }
        void position() {
            stageWidth = Math.max(0, ownerStage.getWidth()); stageHeight = Math.max(0, ownerStage.getHeight());
            ownerWidth = UiCascader.this.getWidth(); ownerHeight = UiCascader.this.getHeight(); setBounds(0, 0, stageWidth, stageHeight);
            UiCascader.this.localToStageCoordinates(anchor.set(0, 0)); anchorX = anchor.x; anchorY = anchor.y;
            float width = Math.min(Math.max(ownerWidth, popupWidth), Math.max(0, stageWidth - 16));
            float height = Math.min(popupHeight * Math.max(1, ui.fonts().getScaleMultiplier()), Math.max(0, stageHeight - 16));
            placement.layout(stageWidth, stageHeight, width, height, anchorX, anchorY, ownerHeight, false);
            // PickerPopupLayout reserves a one-pixel surface for empty stages; clamp again
            // here so even an externally resized zero-size Stage remains contained.
            float panelWidth = Math.min(width, stageWidth), panelHeight = Math.min(height, stageHeight);
            panel.setBounds(Math.max(0, Math.min(placement.panelX, stageWidth - panelWidth)), Math.max(0, Math.min(placement.panelY, stageHeight - panelHeight)), panelWidth, panelHeight);
            fontScale = ui.fonts().getScaleMultiplier(); spacing = ui.metrics().getSpacingScale(); padding = ui.metrics().getPaddingScale(); locale = ui.localization().getLocale().toLanguageTag();
            inset = Math.min(ui.metrics().padding(8), Math.min(panelWidth, panelHeight) / 4); gap = Math.min(ui.metrics().gap(8), panelWidth / 8);
            float row = Math.max(44, 13 * fontScale + 18), innerHeight = Math.max(0, panelHeight - 2 * inset);
            header = Math.min(row, innerHeight / 2); footer = Math.min(row, Math.max(0, innerHeight - header));
            // UiButton refreshes localization during measurement/draw. Measure
            // both footer captions when the popup's locale/metrics are refreshed.
            cancel.getPrefWidth(); confirm.getPrefWidth();
            float innerWidth = Math.max(0, panelWidth - 2 * inset), backWidth = Math.min(Math.max(row, back.getPrefWidth()), innerWidth * .45f);
            back.setBounds(inset, panelHeight - inset - header, backWidth, header);
            breadcrumb.setBounds(inset + backWidth + gap, panelHeight - inset - header, Math.max(0, innerWidth - backWidth - gap), header);
            float actionGap = Math.min(gap, innerWidth), actionWidth = Math.max(0, (innerWidth - actionGap) / 2);
            cancel.setBounds(inset, inset, actionWidth, footer); confirm.setBounds(inset + actionWidth + actionGap, inset, actionWidth, footer);
            positionColumns();
        }
        void positionColumns() {
            if (columns.isEmpty()) return;
            float width = Math.max(0, panel.getWidth() - 2 * inset), availableHeight = Math.max(0, panel.getHeight() - 2 * inset - header - footer - 2 * gap);
            double preferredColumn = columnWidth * (double)ui.metrics().getSpacingScale() * Math.max(1, ui.fonts().getScaleMultiplier());
            int capacity = Math.max(1, Math.min(3, (int)Math.floor((width + gap) / (preferredColumn + gap))));
            compact = capacity == 1; int count = Math.min(columns.size(), capacity);
            int end = count == 1 ? active + 1 : Math.min(columns.size(), Math.max(count, active + 2)), start = Math.max(0, end - count);
            float columnGap = Math.min(gap, count <= 1 ? 0 : width / (count - 1)), cellWidth = Math.max(0, (width - (count - 1) * columnGap) / count);
            for (int depth = 0; depth < columns.size(); depth++) {
                Column column = columns.get(depth); boolean visible = depth >= start && depth < end;
                column.list.setVisible(visible); column.list.setBounds(visible ? inset + (depth - start) * (cellWidth + columnGap) : inset,
                    inset + footer + gap, visible ? cellWidth : 0, visible ? availableHeight : 0); column.list.validate();
            }
            updateActions(); panel.invalidate();
        }
        @Override public void act(float delta) {
            super.act(delta); if (popup != this) return;
            UiCascader.this.localToStageCoordinates(anchor.set(0, 0));
            if (UiCascader.this.getStage() != ownerStage || UiCascader.this.isDisabled() || !ownerVisible() || !isVisible()
                || ownerStage.getWidth() != stageWidth || ownerStage.getHeight() != stageHeight || UiCascader.this.getWidth() != ownerWidth || UiCascader.this.getHeight() != ownerHeight
                || Math.abs(anchor.x - anchorX) > .5f || Math.abs(anchor.y - anchorY) > .5f || !inside(ownerStage.getKeyboardFocus(), this)) { close(); return; }
            if (fontScale != ui.fonts().getScaleMultiplier() || spacing != ui.metrics().getSpacingScale() || padding != ui.metrics().getPaddingScale()
                || !ui.localization().getLocale().toLanguageTag().equals(locale)) { position(); revealSelections(); }
        }
    }
}
