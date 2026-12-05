package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A keyed, multi-select transfer with independent, virtualized scrolling columns. */
public final class UiTransfer extends WidgetGroup {
    public enum Side { SOURCE, TARGET }

    /** Immutable item data. Labels need not be unique; keys must be unique and nonempty. */
    public static final class Item {
        public final String key, label;
        public final boolean disabled;
        public Item(String key, String label) { this(key, label, false); }
        public Item(String key, String label, boolean disabled) {
            if (key == null || key.trim().isEmpty()) throw new IllegalArgumentException("An item key is required");
            this.key = key; this.label = label == null ? "" : label; this.disabled = disabled;
        }
        public Item disabled(boolean value) { return new Item(key, label, value); }
    }

    private final UiContext ui;
    private List<Item> items = Collections.emptyList(), sourceItems = Collections.emptyList(), targetItems = Collections.emptyList();
    private List<String> targetSnapshot = Collections.emptyList();
    private Map<String, Item> byKey = Collections.emptyMap();
    private Set<String> targetKeys = new LinkedHashSet<String>();
    private final Set<String> sourceSelection = new LinkedHashSet<String>(), targetSelection = new LinkedHashSet<String>();
    private final Column source, target;
    private final UiButton add, remove;
    private boolean disabled, changing, showSelectionControls = true;
    private float breakpoint = 560, preferredListHeight = 220;
    private float layoutWidth = Float.NaN;
    private Consumer<List<String>> change;
    private String emptyText = "No items", emptyKey;

    public UiTransfer(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly);
        source = new Column(Side.SOURCE, "Available"); target = new Column(Side.TARGET, "Selected");
        add = new UiButton(ui, "Add selected", UiButton.Variant.PRIMARY).onClick(() -> moveToTarget());
        remove = new UiButton(ui, "Remove selected").onClick(() -> moveToSource());
        add.setName("transfer-add"); remove.setName("transfer-remove");
        addActor(source); addActor(target); addActor(add); addActor(remove);
        syncControls(); setWidth(getPrefWidth()); setHeight(getPrefHeight());
    }

    /** Replaces item data, preserving membership/selection by surviving enabled keys. No value event is fired. */
    public UiTransfer items(Item... values) { return setItems(values == null ? Collections.<Item>emptyList() : Arrays.asList(values)); }
    public UiTransfer setItems(Collection<Item> values) {
        requireNotChanging();
        List<Item> next = new ArrayList<Item>(); Map<String, Item> map = new HashMap<String, Item>();
        if (values != null) for (Item item : values) {
            if (item == null || map.put(item.key, item) != null) throw new IllegalArgumentException("Items need unique, non-null keys");
            next.add(item);
        }
        items = Collections.unmodifiableList(next); byKey = map;
        targetKeys.retainAll(byKey.keySet()); rebuild(); return this;
    }

    /** Immutable source-order snapshots. Previously returned snapshots remain unchanged. */
    public List<Item> getItems() { return items; }
    public List<Item> getSourceItems() { return sourceItems; }
    public List<Item> getTargetItems() { return targetItems; }
    public List<String> getTargetKeys() { return targetSnapshot; }
    public int getRowCount(Side side) { return rows(side).size(); }
    public int getSelectedCount(Side side) { return selection(side).size(); }

    /** Programmatic membership may initialize disabled entries. Unknown keys are rejected atomically. */
    public UiTransfer targetKeys(String... keys) { setTargetKeys(keys == null ? Collections.<String>emptyList() : Arrays.asList(keys)); return this; }
    public boolean setTargetKeys(Collection<String> keys) {
        requireNotChanging(); Set<String> next = new LinkedHashSet<String>();
        if (keys != null) for (String key : keys) {
            if (!byKey.containsKey(key)) throw new IllegalArgumentException("Unknown transfer key: " + key);
            next.add(key);
        }
        return commit(next);
    }

    public List<String> getSelectedKeys(Side side) {
        Set<String> selected = selection(side); List<String> keys = new ArrayList<String>(selected.size());
        for (Item item : rows(side)) if (selected.contains(item.key)) keys.add(item.key);
        return Collections.unmodifiableList(keys);
    }

    /** Selection is local UI state; only accepted membership changes emit ChangeEvent. */
    public boolean select(String key, boolean selected) {
        requireNotChanging(); Item item = byKey.get(key);
        if (disabled || item == null || item.disabled) return false;
        Set<String> set = selection(targetKeys.contains(key) ? Side.TARGET : Side.SOURCE);
        boolean changed = selected ? set.add(key) : set.remove(key);
        if (changed) syncControls(); return changed;
    }
    public void selectAll(Side side, boolean selected) {
        requireNotChanging(); if (disabled) return;
        Set<String> set = selection(side);
        if (!selected) set.clear();
        else for (Item item : rows(side)) if (!item.disabled) set.add(item.key);
        syncControls();
    }
    public boolean moveToTarget() { return move(Side.SOURCE); }
    public boolean moveToSource() { return move(Side.TARGET); }
    private boolean move(Side side) {
        requireNotChanging(); if (disabled || selection(side).isEmpty()) return false;
        Set<String> next = new LinkedHashSet<String>(targetKeys);
        if (side == Side.SOURCE) next.addAll(sourceSelection); else next.removeAll(targetSelection);
        return commit(next);
    }

    private boolean commit(Set<String> next) {
        if (targetKeys.equals(next)) return false;
        Set<String> old = targetKeys;
        Set<String> oldSourceSelection = new LinkedHashSet<String>(sourceSelection);
        Set<String> oldTargetSelection = new LinkedHashSet<String>(targetSelection);
        boolean accepted = false;
        changing = true;
        try {
            targetKeys = next; rebuild();
            accepted = WidgetSupport.changed(this);
        } finally {
            if (!accepted) {
                targetKeys = old;
                sourceSelection.clear(); sourceSelection.addAll(oldSourceSelection);
                targetSelection.clear(); targetSelection.addAll(oldTargetSelection);
                rebuild();
            }
            changing = false;
        }
        if (accepted && change != null) change.accept(targetSnapshot);
        return accepted;
    }

    private void rebuild() {
        List<Item> left = new ArrayList<Item>(), right = new ArrayList<Item>(); List<String> keys = new ArrayList<String>();
        for (Item item : items) {
            if (targetKeys.contains(item.key)) { right.add(item); keys.add(item.key); }
            else left.add(item);
        }
        sourceItems = Collections.unmodifiableList(left); targetItems = Collections.unmodifiableList(right);
        targetSnapshot = Collections.unmodifiableList(keys);
        prune(sourceSelection, false); prune(targetSelection, true);
        source.list.replaceRows(sourceItems); target.list.replaceRows(targetItems);
        source.count.setText(Integer.toString(sourceItems.size())); target.count.setText(Integer.toString(targetItems.size()));
        syncControls(); invalidateHierarchy(); ui.requestRendering();
    }
    private void prune(Set<String> selected, boolean right) {
        for (Iterator<String> iterator = selected.iterator(); iterator.hasNext();) {
            String key = iterator.next(); Item item = byKey.get(key);
            if (item == null || item.disabled || targetKeys.contains(key) != right) iterator.remove();
        }
    }
    private void syncControls() {
        add.setDisabled(disabled || sourceSelection.isEmpty()); remove.setDisabled(disabled || targetSelection.isEmpty());
        source.sync(); target.sync(); ui.requestRendering();
    }
    private List<Item> rows(Side side) { requireSide(side); return side == Side.SOURCE ? sourceItems : targetItems; }
    private Set<String> selection(Side side) { requireSide(side); return side == Side.SOURCE ? sourceSelection : targetSelection; }
    private static void requireSide(Side side) { if (side == null) throw new IllegalArgumentException("A transfer side is required"); }
    private void requireNotChanging() { if (changing) throw new IllegalStateException("Do not mutate a transfer inside its ChangeEvent; use onChange after acceptance"); }

    public UiTransfer onChange(Consumer<List<String>> listener) { change = listener; return this; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) { requireNotChanging(); if (disabled != value) { disabled = value; syncControls(); } }
    public UiTransfer titles(String available, String chosen) {
        source.title.localize(null).setText(available); target.title.localize(null).setText(chosen); return this;
    }
    public UiTransfer showSelectionControls(boolean visible) {
        if (showSelectionControls != visible) { showSelectionControls = visible; source.sync(); target.sync(); invalidateHierarchy(); }
        return this;
    }
    public UiTransfer breakpoint(float width) { breakpoint = positive(width); invalidateHierarchy(); return this; }
    public UiTransfer listHeight(float height) { preferredListHeight = positive(height); invalidateHierarchy(); return this; }
    public boolean isStacked() { return getWidth() < breakpoint; }
    public UiTransfer emptyText(String value) { emptyKey = null; emptyText = value == null ? "" : value; ui.requestRendering(); return this; }
    public UiTransfer localizeEmpty(String key) { emptyKey = key; ui.requestRendering(); return this; }
    public UiLabel getTitleLabel(Side side) { requireSide(side); return side == Side.SOURCE ? source.title : target.title; }
    public UiButton getAddButton() { return add; }
    public UiButton getRemoveButton() { return remove; }
    public UiButton getSelectAllButton(Side side) { requireSide(side); return side == Side.SOURCE ? source.all : target.all; }
    public UiButton getClearSelectionButton(Side side) { requireSide(side); return side == Side.SOURCE ? source.clear : target.clear; }
    public UiScrollPane getScrollPane(Side side) { requireSide(side); return side == Side.SOURCE ? source.pane : target.pane; }
    /** Diagnostics count only actually visited draw rows and caption fits, not model item count. */
    public int getLastDrawnRowCount(Side side) { requireSide(side); return side == Side.SOURCE ? source.list.drawnRows : target.list.drawnRows; }
    public long getCaptionLayoutCount() { return source.list.captionLayouts + target.list.captionLayouts; }

    @Override protected void sizeChanged() {
        super.sizeChanged();
        // Crossing the stacking breakpoint changes preferred height, not just placement.
        if (layoutWidth != getWidth()) { layoutWidth = getWidth(); invalidateHierarchy(); }
    }

    @Override public void layout() {
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight()), gap = 12, buttonHeight = buttonHeight();
        if (isStacked()) {
            float boardHeight = Math.max(0, (height - buttonHeight - gap * 2) * .5f);
            source.setBounds(0, height - boardHeight, width, boardHeight); target.setBounds(0, 0, width, boardHeight);
            float buttonWidth = Math.max(0, (width - gap) * .5f);
            add.setBounds(0, boardHeight + gap, buttonWidth, buttonHeight);
            remove.setBounds(buttonWidth + gap, boardHeight + gap, buttonWidth, buttonHeight);
        } else {
            float controls = Math.min(176, Math.max(88, width * .25f));
            float boardWidth = Math.max(0, (width - controls - gap * 2) * .5f);
            source.setBounds(0, 0, boardWidth, height); target.setBounds(width - boardWidth, 0, boardWidth, height);
            add.setBounds(boardWidth + gap, height * .5f + 4, controls, buttonHeight);
            remove.setBounds(boardWidth + gap, height * .5f - buttonHeight - 4, controls, buttonHeight);
        }
        source.validate(); target.validate();
    }
    private float buttonHeight() { return Math.max(36, 14 * ui.fonts().getScaleMultiplier() + 16); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 640; }
    @Override public float getPrefHeight() {
        float board = source == null ? preferredListHeight + 100 : source.headerHeight() + preferredListHeight + 12;
        return isStacked() ? board * 2 + buttonHeight() + 24 : Math.max(board, buttonHeight() * 2 + 8);
    }
    private static float positive(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0) throw new IllegalArgumentException("A finite positive size is required");
        return value;
    }

    private final class Column extends WidgetGroup {
        final Side side;
        final UiLabel title, count;
        final UiButton all, clear;
        final Rows list;
        final UiScrollPane pane;
        int enabledRows;
        Column(Side side, String caption) {
            this.side = side; setTransform(false); setTouchable(Touchable.childrenOnly);
            title = new UiLabel(ui, caption, 13).medium(); count = new UiLabel(ui, "0", 11);
            all = new UiButton(ui, "Select all", UiButton.Variant.GHOST).onClick(() -> selectAll(side, true));
            clear = new UiButton(ui, "Clear", UiButton.Variant.GHOST).onClick(() -> selectAll(side, false));
            all.setName("transfer-" + side.name().toLowerCase(java.util.Locale.ROOT) + "-all");
            clear.setName("transfer-" + side.name().toLowerCase(java.util.Locale.ROOT) + "-clear");
            list = new Rows(this); pane = new UiScrollPane(ui, list);
            pane.setScrollingDisabled(true, false); pane.setFadeScrollBars(false);
            pane.setName("transfer-" + side.name().toLowerCase(java.util.Locale.ROOT) + "-scroll");
            addActor(title); addActor(count); addActor(all); addActor(clear); addActor(pane);
        }
        void sync() {
            all.setVisible(showSelectionControls); clear.setVisible(showSelectionControls);
            all.setDisabled(disabled || enabledRows == selection(side).size());
            clear.setDisabled(disabled || selection(side).isEmpty()); list.setDisabled(disabled);
        }
        float headerHeight() { return Math.max(24, title.getPrefHeight()) + 20 + (showSelectionControls ? buttonHeight() + 6 : 0); }
        @Override public void layout() {
            float width = getWidth(), height = getHeight(), titleHeight = Math.max(24, title.getPrefHeight());
            float inner = Math.max(0, width - 24), countWidth = Math.min(inner * .35f, count.getPrefWidth());
            title.setBounds(12, height - titleHeight - 8, Math.max(0, inner - countWidth - 8), titleHeight);
            count.setBounds(width - 12 - countWidth, height - titleHeight - 8, countWidth, titleHeight);
            if (showSelectionControls) {
                float controlWidth = Math.max(0, (inner - 6) * .5f);
                all.setBounds(12, height - titleHeight - 14 - buttonHeight(), controlWidth, buttonHeight());
                clear.setBounds(18 + controlWidth, all.getY(), controlWidth, buttonHeight());
            }
            pane.setBounds(6, 6, Math.max(0, width - 12), Math.max(0, height - headerHeight() - 6));
            pane.validate();
        }
        @Override public void draw(Batch batch, float alpha) {
            validate();
            if (getWidth() <= 0 || getHeight() <= 0) return;
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 8, ui.theme().surface, alpha * getColor().a);
            ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 8, 1, ui.theme().border, alpha * getColor().a);
            if (getStage() == null) { super.draw(batch, alpha); return; }
            batch.flush();
            if (clipBegin(getX() + 1, getY() + 1, Math.max(0, getWidth() - 2), Math.max(0, getHeight() - 2))) {
                try { super.draw(batch, alpha); }
                finally { batch.flush(); clipEnd(); }
            }
        }
        @Override public Actor hit(float x, float y, boolean touchable) {
            return x < 0 || y < 0 || x >= getWidth() || y >= getHeight() ? null : super.hit(x, y, touchable);
        }
    }

    private final class Rows extends UiControl {
        final Column column;
        List<Item> values = Collections.emptyList();
        final Caption[] captions = new Caption[128];
        final Vector2 hitPoint = new Vector2();
        float captionWidth = Float.NaN;
        long fontGeneration = Long.MIN_VALUE, captionLayouts;
        int cursor = -1, pressedRow = -1, releasedRow = -1, drawnRows, pointer = -1;
        Rows(Column column) {
            super(UiTransfer.this.ui); this.column = column;
            accessibleName(column.side == Side.SOURCE ? "Available transfer items" : "Selected transfer items");
            addCaptureListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int id, int button) {
                    if (isDisabled() || button != Input.Buttons.LEFT || pointer != -1) return false;
                    pointer = id; pressedRow = rowAt(x, y); releasedRow = -1;
                    if (pressedRow >= 0 && !values.get(pressedRow).disabled) { cursor = pressedRow; ui.requestRendering(); }
                    // Stage sends touchUp only to listeners that acquired touch focus.
                    // Capture first so the released row is recorded before UiControl activates.
                    return true;
                }
                @Override public void touchUp(InputEvent event, float x, float y, int id, int button) {
                    if (pointer == id) { releasedRow = event.isTouchFocusCancel() ? -1 : rowAt(x, y); pointer = -1; }
                }
            });
            addListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int key) {
                    if (isDisabled()) return false;
                    if (key == Input.Keys.A && commandDown()) { selectAll(column.side, true); return true; }
                    if (key == Input.Keys.ESCAPE) { selectAll(column.side, false); return true; }
                    if (key == Input.Keys.SPACE || key == Input.Keys.ENTER) {
                        if (cursor >= 0 && cursor < values.size()) toggle(cursor);
                        return true;
                    }
                    int direction = key == Input.Keys.UP || key == Input.Keys.HOME || key == Input.Keys.PAGE_UP ? -1
                        : key == Input.Keys.DOWN || key == Input.Keys.END || key == Input.Keys.PAGE_DOWN ? 1 : 0;
                    if (direction == 0) return false;
                    int at = key == Input.Keys.HOME ? 0 : key == Input.Keys.END ? values.size() - 1
                        : cursor < 0 ? direction > 0 ? 0 : values.size() - 1
                        : Math.max(0, Math.min(values.size() - 1, cursor + direction * (key == Input.Keys.PAGE_UP || key == Input.Keys.PAGE_DOWN ? 8 : 1)));
                    int skip = key == Input.Keys.HOME ? 1 : key == Input.Keys.END ? -1 : direction;
                    while (at >= 0 && at < values.size() && values.get(at).disabled) at += skip;
                    if (at >= 0 && at < values.size()) {
                        cursor = at;
                        column.pane.scrollTo(0, getHeight() - (cursor + 1) * rowHeight(), getWidth(), rowHeight());
                        column.pane.updateVisualScroll(); ui.requestRendering();
                    }
                    return true;
                }
            });
        }
        void replaceRows(List<Item> next) {
            String previousKey = cursor >= 0 && cursor < values.size() ? values.get(cursor).key : null;
            values = next; cursor = -1; column.enabledRows = 0;
            for (int i = 0; i < values.size(); i++) {
                Item item = values.get(i); if (!item.disabled) column.enabledRows++;
                if (item.key.equals(previousKey) && !item.disabled) cursor = i;
            }
            if (cursor < 0) for (int i = 0; i < values.size(); i++) if (!values.get(i).disabled) { cursor = i; break; }
            pressedRow = releasedRow = pointer = -1;
            Arrays.fill(captions, null); invalidateHierarchy();
        }
        float rowHeight() { return Math.max(44, 13 * ui.fonts().getScaleMultiplier() * 1.45f + 18); }
        int rowAt(float x, float y) {
            if (x < 0 || x >= getWidth() || y < 0 || y >= getHeight()) return -1;
            int row = (int)((getHeight() - y) / rowHeight());
            return row >= 0 && row < values.size() ? row : -1;
        }
        void toggle(int row) { Item item = values.get(row); if (!item.disabled) select(item.key, !selection(column.side).contains(item.key)); }
        @Override protected boolean containsPointer(float x, float y) {
            if (!super.containsPointer(x, y)) return false;
            if (getStage() == null) return true;
            localToStageCoordinates(hitPoint.set(x, y));
            return getStage().hit(hitPoint.x, hitPoint.y, true) == this;
        }
        @Override protected void activated() { if (pressedRow >= 0 && pressedRow == releasedRow && pressedRow < values.size()) toggle(pressedRow); }
        @Override protected boolean handlesActivationKey(int key) { return false; }
        @Override protected void interactionCancelled() { pressedRow = releasedRow = pointer = -1; }
        @Override public float getMinWidth() { return 0; }
        @Override public float getPrefWidth() { return 220; }
        @Override public float getPrefHeight() { return Math.max(rowHeight(), values.size() * rowHeight()); }
        String caption(int index, float width) {
            long generation = ui.fonts().generation();
            if (captionWidth != width || fontGeneration != generation) {
                Arrays.fill(captions, null); captionWidth = width; fontGeneration = generation;
            }
            int slot = index % captions.length; Item item = values.get(index); Caption cached = captions[slot];
            if (cached == null || cached.item != item) {
                cached = new Caption(item, WidgetSupport.ellipsis(ui, item.label, 13, width)); captions[slot] = cached; captionLayouts++;
            }
            return cached.text;
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            drawnRows = 0; float alpha = parentAlpha * getColor().a, rowHeight = rowHeight();
            if (values.isEmpty()) {
                String empty = emptyKey == null ? emptyText : ui.tr(emptyKey);
                ui.fonts().draw(batch, empty, getX() + 10, ui.fonts().centeredBaseline(getY(), getHeight(), 13), 13, ui.theme().subtle, alpha);
                return;
            }
            int first = Math.max(0, (int)(column.pane.getVisualScrollY() / rowHeight) - 1);
            int last = Math.min(values.size(), (int)Math.ceil((column.pane.getVisualScrollY() + column.pane.getScrollHeight()) / rowHeight) + 1);
            Set<String> selected = selection(column.side);
            for (int i = first; i < last; i++) {
                Item item = values.get(i); boolean checked = selected.contains(item.key);
                float y = getY() + getHeight() - (i + 1) * rowHeight, opacity = alpha * (disabled || item.disabled ? .43f : 1);
                if (checked) ui.renderer().roundRect(batch, getX() + 2, y + 2, Math.max(0, getWidth() - 4), rowHeight - 4, 5, ui.theme().accentSoft, opacity);
                if (i == cursor && isFocused()) ui.renderer().border(batch, getX() + 2, y + 2, Math.max(0, getWidth() - 4), rowHeight - 4, 5, 1, ui.theme().accent, opacity);
                float boxY = y + (rowHeight - 16) * .5f;
                ui.renderer().border(batch, getX() + 9, boxY, 16, 16, 4, 1, checked ? ui.theme().accent : ui.theme().border, opacity);
                if (checked) ui.renderer().icon(batch, UiIcon.CHECK, getX() + 11, boxY + 2, 12, ui.theme().accent, opacity);
                ui.fonts().draw(batch, caption(i, Math.max(0, getWidth() - 44)), getX() + 35,
                    ui.fonts().centeredBaseline(y, rowHeight, 13), 13, ui.theme().text, opacity);
                drawnRows++;
            }
        }
    }
    private static final class Caption {
        final Item item; final String text;
        Caption(Item item, String text) { this.item = item; this.text = text; }
    }
    private static boolean commandDown() {
        return Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
            || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT) || Gdx.input.isKeyPressed(Input.Keys.SYM));
    }
}
