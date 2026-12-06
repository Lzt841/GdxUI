package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntMap;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * A fixed-height, vertical list that creates actors only for the viewport and overscan.
 * Factories create an unattached reusable actor; binders must reset its complete item state.
 * Focused offscreen rows remain bound to the same item until focus leaves them. All calls,
 * including updating items, belong on the render thread. See docs/VIRTUAL_LIST.md.
 *
 * @param <T> application-owned item type
 */
public final class UiVirtualList<T> extends WidgetGroup {
    private final UiContext ui;
    private final Supplier<? extends Actor> factory;
    private final BiConsumer<Actor, T> binder;
    private final Rows content;
    private final UiScrollPane scrollPane;
    private final Array<Row> rows = new Array<Row>();
    private final IntMap<Row> boundRows = new IntMap<Row>();
    private List<T> items = Collections.emptyList();
    private float rowHeight, effectiveHeight, lastFontScale = Float.NaN, lastSpacing = Float.NaN;
    private int overscan = 2, firstVisible = -1, lastVisible = -1;
    private int lastStart = -2, lastEnd = -2, version, lastVersion = -1;
    private float lastWidth = Float.NaN, lastHeight = Float.NaN, lastExtent = Float.NaN, lastRowHeight = Float.NaN;
    private Actor lastKeyboard, lastScroll;
    private boolean updating, mutating, retiringData, constructing = true, lastEffectiveVisible = true;
    private long createdRowCount, bindCount, layoutCount;

    public UiVirtualList(UiContext ui, float rowHeight, Supplier<? extends Actor> factory, BiConsumer<Actor, T> binder) {
        if (ui == null || factory == null || binder == null) throw new IllegalArgumentException("Context, row factory and binder are required");
        this.ui = ui; this.factory = factory; this.binder = binder; this.rowHeight = positive(rowHeight);
        setTransform(false); setTouchable(Touchable.childrenOnly);
        content = new Rows();
        scrollPane = new UiScrollPane(ui, content);
        // Native UiScrollPane provides clipping, nested scroll routing and gesture arbitration.
        scrollPane.setScrollingDisabled(true, false);
        super.addActor(scrollPane);
        constructing = false;
        syncMetrics();
        addCaptureListener(event -> {
            if (!(event instanceof InputEvent) && !(event instanceof FocusListener.FocusEvent)) return false;
            if (allVisible()) return false;
            if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
            event.cancel(); return true;
        });
    }

    /** Immutable membership snapshot; contained item objects remain application-owned. */
    public List<T> getItems() { return items; }

    /**
     * Replaces the snapshot and rebinds visible rows on the next validation. Scroll is retained
     * and clamped to the new extent. Throws without replacing data if a focused row vetoes blur.
     */
    public UiVirtualList<T> items(List<? extends T> values) {
        requireMutable();
        if (values == null) throw new IllegalArgumentException("Items are required");
        return itemsSnapshot(Collections.unmodifiableList(new ArrayList<T>(values)));
    }

    // Internal owners already expose an immutable snapshot and never retain a
    // mutable backing collection. Share that snapshot instead of copying every
    // matching reference a second time. Public items() remains defensive.
    UiVirtualList<T> itemsSnapshot(List<T> snapshot) {
        requireMutable();
        if (snapshot == null) throw new IllegalArgumentException("Items are required");
        checkedExtent(snapshot.size(), scaledHeight());
        beginDataChange();
        try { items = snapshot; version++; invalidateContent(); }
        finally { mutating = false; }
        return this;
    }

    public int getItemCount() { return items.size(); }
    public UiScrollPane getScrollPane() { return scrollPane; }
    public float getRowHeight() { return rowHeight; }

    /**
     * Logical height, scaled by spacingScale * max(1, fontScaleMultiplier). This does not measure
     * item actors: wrapped or intrinsically variable-height content needs another layout.
     */
    public UiVirtualList<T> rowHeight(float value) {
        requireMutable(); positive(value);
        checkedExtent(items.size(), scaledHeight(value));
        if (rowHeight != value) { rowHeight = value; effectiveHeight = scaledHeight(); invalidateContent(); }
        return this;
    }
    public float getEffectiveRowHeight() { syncMetrics(); return effectiveHeight; }
    public int getOverscan() { return overscan; }
    public UiVirtualList<T> overscan(int value) {
        requireMutable(); if (value < 0) throw new IllegalArgumentException("Overscan must be nonnegative");
        if (overscan != value) { overscan = value; lastStart = -2; ui.requestRendering(); }
        return this;
    }

    /** Rebinds application-mutated items, respecting focus-loss vetoes as items() does. */
    public void refresh() {
        requireMutable(); beginDataChange();
        try { version++; lastVersion = -1; ui.requestRendering(); }
        finally { mutating = false; }
    }

    /** First/last actually visible item; overscan and pinned focus rows are excluded. -1 means none. */
    public int getFirstVisibleIndex() { validate(); return firstVisible; }
    public int getLastVisibleIndex() { validate(); return lastVisible; }
    /** Count of bound viewport/overscan rows; offscreen focus pins and unused pool slots are excluded. */
    public int getRenderedRowCount() { validate(); return Math.max(0, lastEnd - lastStart); }
    /** Current pool size, bounded by viewport capacity + overscan + two focus owners. */
    public int getInstantiatedRowCount() { validate(); return rows.size; }
    /** Cumulative factory calls and successful binds for performance diagnostics. */
    public long getCreatedRowCount() { return createdRowCount; }
    public long getBindCount() { return bindCount; }
    public long getLayoutCount() { return layoutCount; }

    /**
     * Currently bound actor, or null. Its identity is recyclable; never retain it as an item ID.
     * To update data use the data model and refresh(), rather than a stale row reference.
     */
    public Actor getRow(int index) { validate(); Row row = boundRows.get(index); return row == null ? null : row.actor; }

    public void scrollToIndex(int index) { scrollToIndex(index, false); }
    /** Immediately reveals an item, optionally centered, and cancels current inertial scrolling. */
    public void scrollToIndex(int index, boolean center) {
        requireMutable();
        if (index < 0 || index >= items.size()) throw new IndexOutOfBoundsException("Item index: " + index);
        validate(); scrollPane.cancel();
        float y = content.getHeight() - (float)((index + 1d) * effectiveHeight);
        scrollPane.scrollTo(0, y, content.getWidth(), effectiveHeight, false, center);
        scrollPane.updateVisualScroll(); synchronizeRows();
    }

    private void requireMutable() {
        if (updating || mutating) throw new IllegalStateException("Do not mutate a virtual list while creating, binding or retiring its rows");
    }
    private void beginDataChange() {
        mutating = true;
        try {
            if (!releaseFocus()) throw new IllegalStateException("A virtual-list row vetoed focus loss; data has not been changed");
            retiringData = true;
            try { for (int i = 0; i < rows.size; i++) retireInteraction(rows.get(i)); }
            finally { retiringData = false; }
            // Cancellation callbacks may have focused another row while the old
            // presses were retired. Never rebind an actor that regained focus.
            if (!releaseFocus()) throw new IllegalStateException("A virtual-list row retained focus while retiring input; data has not been changed");
        } catch (RuntimeException | Error failure) { mutating = false; throw failure; }
    }
    private boolean releaseFocus() {
        Stage stage = getStage(); if (stage == null) return true;
        Actor keyboard = stage.getKeyboardFocus(), scroll = stage.getScrollFocus(); boolean accepted = false;
        try {
            if (inside(keyboard, content) && !stage.setKeyboardFocus(null)) return false;
            if (inside(scroll, content) && !stage.setScrollFocus(null)) return false;
            if (inside(stage.getKeyboardFocus(), content) || inside(stage.getScrollFocus(), content)) return false;
            accepted = true; return true;
        } finally {
            if (!accepted) {
                if (stage.getKeyboardFocus() != keyboard) stage.setKeyboardFocus(keyboard);
                if (stage.getScrollFocus() != scroll) stage.setScrollFocus(scroll);
            }
        }
    }
    private void invalidateContent() {
        // UiScrollPane treats a zero preferred size as a raw actor fallback. Clear
        // the previous extent as well so an emptied list cannot retain its range.
        if (items.isEmpty()) content.setHeight(0);
        content.invalidate(); scrollPane.invalidate(); invalidateHierarchy(); lastStart = -2;
        ui.requestRendering();
    }
    private float scaledHeight() { return scaledHeight(rowHeight); }
    private float scaledHeight(float height) {
        double result = height * (double)ui.metrics().getSpacingScale() * Math.max(1, ui.fonts().getScaleMultiplier());
        if (!Double.isFinite(result) || result > Float.MAX_VALUE / 4 || result < Float.MIN_NORMAL)
            throw new IllegalArgumentException("Scaled row height is outside the supported finite range");
        return (float)result;
    }
    private void syncMetrics() {
        float font = ui.fonts().getScaleMultiplier(), spacing = ui.metrics().getSpacingScale();
        if (font == lastFontScale && spacing == lastSpacing) return;
        float next = scaledHeight(); checkedExtent(items.size(), next);
        lastFontScale = font; lastSpacing = spacing; effectiveHeight = next;
        if (scrollPane != null) invalidateContent();
    }
    private static float positive(float value) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException("Row height must be finite and positive"); return value;
    }
    private static float checkedExtent(int count, float height) {
        double value = count * (double)height;
        if (!Double.isFinite(value) || value > Float.MAX_VALUE / 4) throw new IllegalArgumentException("List extent must remain finite");
        return (float)value;
    }
    @Override public void validate() {
        if (constructing || updating) return;
        syncVisibility(); syncMetrics(); super.validate(); synchronizeRows();
    }
    @Override public void layout() {
        layoutCount++; scrollPane.setBounds(0, 0, Math.max(0, getWidth()), Math.max(0, getHeight())); scrollPane.validate();
    }
    @Override public void act(float delta) { validate(); super.act(delta); synchronizeRows(); }
    @Override public void draw(Batch batch, float parentAlpha) { validate(); super.draw(batch, parentAlpha); }
    @Override public Actor hit(float x, float y, boolean touchable) {
        validate(); if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return null; return super.hit(x, y, touchable);
    }
    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }
    @Override public float getPrefWidth() { return 320; }
    @Override public float getPrefHeight() { syncMetrics(); return Math.min(8, items.size()) * effectiveHeight; }

    private void synchronizeRows() {
        if (updating || constructing) return;
        if (scrollPane.getParent() != this || scrollPane.getActor() != content || content.getParent() != scrollPane)
            throw new IllegalStateException("The virtual list owns its scroll pane and content; update items instead of replacing internal actors");
        scrollPane.validate();
        float height = scrollPane.getScrollHeight(), width = Math.max(0, content.getWidth() - scrollPane.getScrollBarWidth());
        int start = 0, end = 0;
        if (!items.isEmpty() && height > 0 && width > 0) {
            double top = scrollPane.getVisualScrollY(), bottom = Math.min(items.size() * (double)effectiveHeight, top + height);
            firstVisible = Math.min(items.size() - 1, (int)Math.floor(top / effectiveHeight));
            lastVisible = Math.max(firstVisible, Math.min(items.size() - 1, (int)Math.ceil(bottom / effectiveHeight) - 1));
            start = Math.max(0, firstVisible - overscan); end = (int)Math.min(items.size(), lastVisible + 1L + overscan);
        } else { firstVisible = lastVisible = -1; }
        Stage stage = getStage(); Actor keyboard = stage == null ? null : stage.getKeyboardFocus(), scroll = stage == null ? null : stage.getScrollFocus();
        if (start == lastStart && end == lastEnd && width == lastWidth && height == lastHeight && content.getHeight() == lastExtent
            && effectiveHeight == lastRowHeight && version == lastVersion && keyboard == lastKeyboard && scroll == lastScroll) return;
        updating = true;
        try {
            boolean released;
            do {
                released = false;
                for (int i = 0; i < rows.size; i++) {
                    Row row = rows.get(i);
                    if (row.index >= 0 && (row.index < start || row.index >= end) && !hasFocus(row)) {
                        unbind(row); released |= row.index < 0;
                    }
                }
                // A cancellation listener may move focus away from a row skipped
                // earlier in this pass. Each repeat frees at least one row.
            } while (released);
            for (int index = start; index < end; index++) {
                Row row = boundRows.get(index);
                if (row == null) {
                    row = freeRow(); row.index = index; boundRows.put(index, row);
                }
                if (row.boundVersion != version) bind(row);
            }
            int capacity = height <= 0 || width <= 0 ? 0 : (int)Math.min(items.size(), Math.ceil(height / effectiveHeight) + 1d + 2d * overscan);
            int pins = 0;
            for (int i = 0; i < rows.size; i++) {
                Row row = rows.get(i);
                if (row.index >= 0) {
                    if (row.index < start || row.index >= end) pins++;
                    row.setBounds(0, content.getHeight() - (float)((row.index + 1d) * effectiveHeight), width, effectiveHeight);
                    row.validate();
                }
            }
            for (int i = rows.size - 1; rows.size > capacity + pins && i >= 0; i--) {
                Row row = rows.get(i); if (row.index >= 0) continue;
                row.remove(); rows.removeIndex(i);
            }
            lastStart = start; lastEnd = end; lastWidth = width; lastHeight = height; lastExtent = content.getHeight();
            lastRowHeight = effectiveHeight; lastVersion = version;
            lastKeyboard = stage == null ? null : stage.getKeyboardFocus(); lastScroll = stage == null ? null : stage.getScrollFocus();
        } finally { updating = false; }
    }
    private Row freeRow() {
        for (int i = 0; i < rows.size; i++) if (rows.get(i).index < 0) return rows.get(i);
        Actor actor = factory.get(); createdRowCount++;
        if (actor == null || actor.getParent() != null || actor == this || isDescendantOf(actor))
            throw new IllegalArgumentException("Row factory must return a new unattached actor");
        Row row = new Row(actor); rows.add(row); content.addActor(row); return row;
    }
    private void bind(Row row) {
        row.setVisible(false); row.boundVersion = -1;
        try {
            binder.accept(row.actor, items.get(row.index));
            if (row.actor.getParent() != row) throw new IllegalStateException("A row binder must not reparent its actor");
            row.boundVersion = version; bindCount++; row.setVisible(true);
        } catch (RuntimeException | Error failure) {
            boundRows.remove(row.index); row.index = -1; throw failure;
        }
    }
    private void unbind(Row row) {
        row.retiring = true;
        try {
            retireInteraction(row);
            if (hasFocus(row)) return;
            boundRows.remove(row.index); row.index = -1; row.boundVersion = -1; row.setVisible(false);
        } finally { row.retiring = false; }
    }
    private boolean hasFocus(Actor actor) {
        Stage stage = getStage(); return stage != null && (inside(stage.getKeyboardFocus(), actor) || inside(stage.getScrollFocus(), actor));
    }
    private void retireInteraction(Actor actor) {
        Stage stage = getStage(); if (stage != null) cancelTouches(stage, actor);
        // Invalidate each editor's session before an asynchronous backend can
        // deliver its final IME composition to a recycled actor. Adapter.close()
        // alone is insufficient: native close callbacks may be posted later.
        resetControls(actor);
        closeNativeInput(actor);
    }
    private void resetControls(Actor actor) {
        // Composite editors retain security/repeat state above their UiControl
        // children. Run their own hide lifecycle too, so a revealed password or
        // held submit key cannot follow a reusable row into a different item.
        if (actor instanceof UiControl || actor instanceof UiPasswordField || actor instanceof UiSearchField) {
            boolean visible = actor.isVisible();
            try { actor.setVisible(false); }
            finally { if (visible) actor.setVisible(true); }
        }
        if (actor instanceof Group) {
            Group group = (Group)actor;
            for (int i = 0; i < group.getChildren().size; i++) resetControls(group.getChildren().get(i));
        }
    }
    private void closeNativeInput(Actor actor) {
        UiTextInputAdapter adapter = ui.textInputAdapter(); if (adapter == null) return;
        if (adapter.isOpenFor(actor)) { adapter.close(false); return; }
        if (actor instanceof Group) {
            Group group = (Group)actor; for (int i = 0; i < group.getChildren().size; i++) closeNativeInput(group.getChildren().get(i));
        }
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        stage.cancelTouchFocus(actor);
        if (actor instanceof Group) {
            Group group = (Group)actor; for (int i = 0; i < group.getChildren().size; i++) cancelTouches(stage, group.getChildren().get(i));
        }
    }
    private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
    private boolean allVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true;
    }
    private void syncVisibility() {
        boolean visible = allVisible();
        if (lastEffectiveVisible == visible) return;
        lastEffectiveVisible = visible;
        if (!visible) {
            scrollPane.cancel(); releaseFocus();
            for (int i = 0; i < rows.size; i++) retireInteraction(rows.get(i));
        }
    }
    @Override public void setVisible(boolean visible) {
        if (isVisible() == visible) return;
        super.setVisible(visible); if (scrollPane != null) syncVisibility(); if (ui != null) ui.requestRendering();
    }
    @Override protected void setStage(Stage stage) {
        if (getStage() != stage && scrollPane != null) {
            scrollPane.cancel(); for (int i = 0; i < rows.size; i++) retireInteraction(rows.get(i));
        }
        super.setStage(stage);
    }
    @Override public void addActor(Actor actor) { if (!constructing) throw new UnsupportedOperationException("Virtual rows are created by the row factory"); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { if (!constructing) throw new UnsupportedOperationException("Virtual rows are created by the row factory"); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { throw new UnsupportedOperationException("Virtual rows are created by the row factory"); }
    @Override public void addActorAfter(Actor after, Actor actor) { throw new UnsupportedOperationException("Virtual rows are created by the row factory"); }
    @Override public void clearChildren() { throw new UnsupportedOperationException("Use items(Collections.emptyList()) to empty a virtual list"); }
    @Override public void clearChildren(boolean unfocus) { throw new UnsupportedOperationException("Use items(Collections.emptyList()) to empty a virtual list"); }

    private final class Rows extends WidgetGroup {
        Rows() { setTransform(false); setTouchable(Touchable.childrenOnly); }
        @Override public float getPrefWidth() { return 0; }
        @Override public float getPrefHeight() { return checkedExtent(items.size(), effectiveHeight); }
        // Item content may invalidate its own layout, but cannot change the fixed list extent.
        @Override public void invalidateHierarchy() { invalidate(); }
    }
    private final class Row extends WidgetGroup {
        final Actor actor;
        int index = -1, boundVersion = -1;
        boolean retiring;
        Row(Actor actor) {
            this.actor = actor; setTransform(false); setTouchable(Touchable.childrenOnly); addActor(actor);
            addCaptureListener(event -> {
                if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
                if (index >= 0 && boundVersion == version && isVisible() && !retiring
                    && !(retiringData && event instanceof FocusListener.FocusEvent)) return false;
                if (event instanceof InputEvent || event instanceof FocusListener.FocusEvent && ((FocusListener.FocusEvent)event).isFocused()) {
                    event.cancel(); return true;
                }
                return false;
            });
        }
        @Override public void layout() {
            actor.setBounds(0, 0, Math.max(0, getWidth()), Math.max(0, getHeight()));
            if (actor instanceof Layout) ((Layout)actor).validate();
        }
        @Override public void act(float delta) { if (index >= 0 && boundVersion == version) super.act(delta); }
    }
}
