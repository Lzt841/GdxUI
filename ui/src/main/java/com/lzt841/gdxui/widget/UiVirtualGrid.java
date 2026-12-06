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
 * Equal-height cards in fixed or width-dependent columns, creating actors only around the
 * viewport. Cells retain their item identity across responsive reflow and are recycled only
 * after keyboard/scroll focus leaves them. Factories, binders and updates run on the render thread.
 *
 * @param <T> application-owned item type
 */
public final class UiVirtualGrid<T> extends WidgetGroup {
    private final UiContext ui;
    private final Supplier<? extends Actor> factory;
    private final BiConsumer<Actor, T> binder;
    private final Surface surface;
    private final UiScrollPane scrollPane;
    private final Array<Cell> cells = new Array<Cell>(), available = new Array<Cell>();
    private final IntMap<Cell> boundCells = new IntMap<Cell>();
    private List<T> items = Collections.emptyList();
    private int configuredColumns, columns = 1, rowCount, overscan = 2, version;
    private float cellHeight, minimumCellWidth = 160, horizontalGap = 8, verticalGap = 8;
    private float effectiveHeight, gapX, gapY, cellWidth, extent, rowStride;
    private float geometryWidth = Float.NaN, geometryHeight = Float.NaN, fontScale = Float.NaN, spacingScale = Float.NaN;
    private boolean geometryDirty = true, constructing = true, updating, mutating, retiringData, lastEffectiveVisible = true;
    private float pendingScroll = Float.NaN;
    private int firstVisibleRow = -1, lastVisibleRow = -1, renderedStart, renderedEnd;
    private int lastStart = -2, lastEnd = -2, lastVersion = -1, lastColumns;
    private float lastCellWidth = Float.NaN, lastHeight = Float.NaN, lastExtent = Float.NaN, lastGapX = Float.NaN, lastGapY = Float.NaN, lastCellHeight = Float.NaN;
    private Actor lastKeyboard, lastScroll;
    private long createdCellCount, bindCount, layoutCount, cellLayoutCount;

    public UiVirtualGrid(UiContext ui, float cellHeight, Supplier<? extends Actor> factory, BiConsumer<Actor, T> binder) {
        if (ui == null || factory == null || binder == null) throw new IllegalArgumentException("Context, cell factory and binder are required");
        this.ui = ui; this.factory = factory; this.binder = binder; this.cellHeight = positive(cellHeight, "Cell height");
        setTransform(false); setTouchable(Touchable.childrenOnly);
        surface = new Surface(); scrollPane = new UiScrollPane(ui, surface); scrollPane.setScrollingDisabled(true, false); super.addActor(scrollPane);
        constructing = false; syncGeometry();
        addCaptureListener(event -> {
            if (!(event instanceof InputEvent) && !(event instanceof FocusListener.FocusEvent)) return false;
            if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
            // A vetoed old Stage focus must not dispatch keys into a cell after
            // the grid was reparented to a different Stage.
            if (allVisible() && (event.getStage() == null || event.getStage() == getStage())) return false;
            event.cancel(); return true;
        });
    }

    /** Immutable membership snapshot. Contained item objects remain application-owned. */
    public List<T> getItems() { return items; }
    public int getItemCount() { return items.size(); }
    public UiVirtualGrid<T> items(List<? extends T> values) {
        requireMutable(); if (values == null) throw new IllegalArgumentException("Items are required");
        checkedExtent(values.size(), scaledHeight(cellHeight), scaledGap(verticalGap));
        List<T> snapshot = Collections.unmodifiableList(new ArrayList<T>(values));
        // Validate against one column too, so a later narrow resize cannot turn
        // previously accepted data into an infinite Scene2D content extent.
        checkedExtent(snapshot.size(), scaledHeight(cellHeight), scaledGap(verticalGap));
        beginDataChange();
        try { items = snapshot; version++; geometryDirty = true; changed(); }
        finally { mutating = false; }
        return this;
    }
    /** Rebinds application-mutated items; a vetoed focus loss leaves the old bindings intact. */
    public void refresh() {
        requireMutable(); beginDataChange();
        try { version++; lastVersion = -1; ui.requestRendering(); }
        finally { mutating = false; }
    }
    public UiScrollPane getScrollPane() { return scrollPane; }
    /** A positive fixed column count; use autoColumns to restore responsive behavior. */
    public UiVirtualGrid<T> columns(int value) {
        requireMutable(); if (value < 1) throw new IllegalArgumentException("At least one column is required");
        if (configuredColumns != value) { configuredColumns = value; geometryDirty = true; changed(); } return this;
    }
    /** Responsive columns with a positive logical minimum; at least one column always remains. */
    public UiVirtualGrid<T> autoColumns(float minimumWidth) {
        requireMutable(); positive(minimumWidth, "Minimum cell width"); scaledMinimum(minimumWidth);
        if (configuredColumns != 0 || minimumCellWidth != minimumWidth) { configuredColumns = 0; minimumCellWidth = minimumWidth; geometryDirty = true; changed(); } return this;
    }
    public boolean isAutoColumns() { return configuredColumns == 0; }
    /** Zero denotes automatic columns. */
    public int getConfiguredColumns() { return configuredColumns; }
    public int getColumnCount() { validate(); return columns; }
    public int getRowCount() { validate(); return rowCount; }
    public float getMinimumCellWidth() { return minimumCellWidth; }
    public float getCellHeight() { return cellHeight; }
    /** Height scales by spacingScale * max(1, fontScaleMultiplier), independently of child preferences. */
    public UiVirtualGrid<T> cellHeight(float value) {
        requireMutable(); positive(value, "Cell height"); checkedExtent(items.size(), scaledHeight(value), scaledGap(verticalGap));
        scaled(scaledHeight(value) + (double)scaledGap(verticalGap), "Row stride", true);
        if (cellHeight != value) { cellHeight = value; geometryDirty = true; changed(); } return this;
    }
    public UiVirtualGrid<T> gap(float value) { return gap(value, value); }
    /** Logical horizontal and vertical gaps, scaled by the shared spacing scale. */
    public UiVirtualGrid<T> gap(float horizontal, float vertical) {
        requireMutable(); nonnegative(horizontal, "Horizontal gap"); nonnegative(vertical, "Vertical gap");
        scaledGap(horizontal); checkedExtent(items.size(), scaledHeight(cellHeight), scaledGap(vertical));
        scaled(scaledHeight(cellHeight) + (double)scaledGap(vertical), "Row stride", true);
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; geometryDirty = true; changed(); } return this;
    }
    public float getHorizontalGap() { return horizontalGap; }
    public float getVerticalGap() { return verticalGap; }
    public int getOverscan() { return overscan; }
    /** Extra complete rows above/below the viewport. */
    public UiVirtualGrid<T> overscan(int rows) {
        requireMutable(); if (rows < 0) throw new IllegalArgumentException("Overscan must be nonnegative");
        if (overscan != rows) { overscan = rows; lastStart = -2; ui.requestRendering(); } return this;
    }
    public float getEffectiveCellHeight() { validate(); return effectiveHeight; }
    public float getCellWidth() { validate(); return cellWidth; }
    /** Inclusive visible indices, excluding gaps, overscan and offscreen focus pins; -1 means none. */
    public int getFirstVisibleIndex() { validate(); return firstVisibleRow < 0 ? -1 : (int)((long)firstVisibleRow * columns); }
    public int getLastVisibleIndex() { validate(); return lastVisibleRow < 0 ? -1 : (int)Math.min(items.size() - 1L, (lastVisibleRow + 1L) * columns - 1); }
    public int getFirstVisibleRow() { validate(); return firstVisibleRow; }
    public int getLastVisibleRow() { validate(); return lastVisibleRow; }
    public int getRenderedCellCount() { validate(); return renderedEnd - renderedStart; }
    /** Current pool, including at most two offscreen focus cells and a small set of free slots. */
    public int getInstantiatedCellCount() { validate(); return cells.size; }
    public long getCreatedCellCount() { return createdCellCount; }
    public long getBindCount() { return bindCount; }
    public long getLayoutCount() { return layoutCount; }
    /** Completed placement passes over the cell pool, independent of scrolling pixel movement. */
    public long getCellLayoutCount() { return cellLayoutCount; }
    /** Bound actor or null. A returned actor is recyclable, not a persistent item identity. */
    public Actor getCell(int index) { validate(); Cell cell = boundCells.get(index); return cell == null ? null : cell.actor; }
    public void scrollToIndex(int index) { scrollToIndex(index, false); }
    public void scrollToIndex(int index, boolean center) {
        requireMutable(); if (index < 0 || index >= items.size()) throw new IndexOutOfBoundsException("Item index: " + index);
        validate(); scrollPane.cancel();
        int row = index / columns; float bottom = surface.getHeight() - (float)(row * (double)rowStride + effectiveHeight);
        scrollPane.scrollTo(0, bottom, surface.getWidth(), effectiveHeight, false, center); scrollPane.updateVisualScroll(); synchronizeCells();
    }

    private void requireMutable() {
        if (updating || mutating) throw new IllegalStateException("Do not mutate a virtual grid while creating, binding or retiring cells");
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void beginDataChange() {
        mutating = true;
        try {
            if (!releaseFocus()) throw new IllegalStateException("A virtual-grid cell vetoed focus loss; data has not changed");
            retiringData = true;
            try { for (int i = 0; i < cells.size; i++) retireInteraction(cells.get(i)); }
            finally { retiringData = false; }
            if (!releaseFocus()) throw new IllegalStateException("A virtual-grid cell regained focus while retiring input; data has not changed");
        } catch (RuntimeException | Error failure) { mutating = false; throw failure; }
    }
    private boolean releaseFocus() {
        Stage stage = getStage(); if (stage == null) return true;
        Actor keyboard = stage.getKeyboardFocus(), scroll = stage.getScrollFocus(); boolean accepted = false;
        try {
            if (inside(keyboard, surface) && !stage.setKeyboardFocus(null)) return false;
            if (inside(scroll, surface) && !stage.setScrollFocus(null)) return false;
            if (inside(stage.getKeyboardFocus(), surface) || inside(stage.getScrollFocus(), surface)) return false;
            accepted = true; return true;
        } finally {
            if (!accepted) {
                if (stage.getKeyboardFocus() != keyboard) stage.setKeyboardFocus(keyboard);
                if (stage.getScrollFocus() != scroll) stage.setScrollFocus(scroll);
            }
        }
    }
    private float scaledHeight(float value) { return scaled(value * (double)ui.metrics().getSpacingScale() * Math.max(1, ui.fonts().getScaleMultiplier()), "Scaled cell height", true); }
    private float scaledMinimum(float value) { return scaled(value * (double)ui.metrics().getSpacingScale() * Math.max(1, ui.fonts().getScaleMultiplier()), "Scaled minimum cell width", true); }
    private float scaledGap(float value) { return scaled(value * (double)ui.metrics().getSpacingScale(), "Scaled gap", false); }
    private static float scaled(double value, String name, boolean positive) {
        if (!Double.isFinite(value) || value > Float.MAX_VALUE / 4 || value < (positive ? Float.MIN_NORMAL : 0)) throw new IllegalArgumentException(name + " is outside the supported finite range");
        return (float)value;
    }
    private static float positive(float value, String name) { if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be finite and positive"); return value; }
    private static void nonnegative(float value, String name) { if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException(name + " must be finite and nonnegative"); }
    private static float checkedExtent(int rows, float height, float gap) { return scaled(rows == 0 ? 0 : rows * (double)height + (rows - 1d) * gap, "Grid extent", false); }
    private static int rowsFor(int count, int columns) { return count == 0 ? 0 : 1 + (count - 1) / columns; }
    private int columnsFor(float width, float minimum, float gap) {
        return configuredColumns > 0 ? configuredColumns : (int)Math.max(1, Math.min(Integer.MAX_VALUE, Math.floor((width + (double)gap) / (minimum + (double)gap))));
    }
    private void syncGeometry() {
        if (constructing || updating) return;
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight()), font = ui.fonts().getScaleMultiplier(), spacing = ui.metrics().getSpacingScale();
        if (!geometryDirty && width == geometryWidth && height == geometryHeight && font == fontScale && spacing == spacingScale) return;
        float nextHeight = scaledHeight(cellHeight), requestedGapX = scaledGap(horizontalGap), nextGapY = scaledGap(verticalGap), minimum = scaledMinimum(minimumCellWidth);
        checkedExtent(items.size(), nextHeight, nextGapY);
        float availableWidth = width; int nextColumns = columnsFor(availableWidth, minimum, requestedGapX), nextRows = rowsFor(items.size(), nextColumns);
        float nextExtent = checkedExtent(nextRows, nextHeight, nextGapY);
        if (nextExtent > height + .01f) {
            // Reserve the existing UiScrollPane track only when scrolling is
            // necessary. Fewer columns cannot remove that need, so no feedback loop.
            availableWidth = Math.max(0, width - 8); nextColumns = columnsFor(availableWidth, minimum, requestedGapX);
            nextRows = rowsFor(items.size(), nextColumns); nextExtent = checkedExtent(nextRows, nextHeight, nextGapY);
        }
        float nextGapX = nextColumns <= 1 ? 0 : Math.min(requestedGapX, (float)(availableWidth / (nextColumns - 1d)));
        float nextCellWidth = Math.max(0, (float)((availableWidth - (nextColumns - 1d) * nextGapX) / nextColumns));
        float nextStride = scaled(nextHeight + (double)nextGapY, "Row stride", true);
        if (!Float.isNaN(geometryWidth) && rowStride > 0 && !items.isEmpty() && (columns != nextColumns || rowStride != nextStride)) {
            double oldScroll = scrollPane.getVisualScrollY(), oldRow = Math.floor(oldScroll / rowStride), fraction = (oldScroll - oldRow * rowStride) / rowStride;
            long anchor = Math.min(items.size() - 1L, (long)oldRow * columns);
            pendingScroll = (float)((anchor / nextColumns + fraction) * nextStride);
        }
        columns = nextColumns; rowCount = nextRows; effectiveHeight = nextHeight; gapX = nextGapX; gapY = nextGapY; cellWidth = nextCellWidth; extent = nextExtent; rowStride = nextStride;
        geometryWidth = width; geometryHeight = height; fontScale = font; spacingScale = spacing; geometryDirty = false;
        if (items.isEmpty()) { surface.setHeight(0); pendingScroll = Float.NaN; }
        surface.invalidate(); scrollPane.invalidate(); super.invalidate(); ui.requestRendering();
    }
    @Override public void validate() {
        if (constructing || updating) return;
        syncVisibility(); syncGeometry(); super.validate(); scrollPane.validate();
        if (!Float.isNaN(pendingScroll)) { float value = pendingScroll; pendingScroll = Float.NaN; scrollPane.cancel(); scrollPane.setScrollY(value); scrollPane.updateVisualScroll(); }
        synchronizeCells();
    }
    @Override public void layout() { layoutCount++; scrollPane.setBounds(0, 0, Math.max(0, getWidth()), Math.max(0, getHeight())); scrollPane.validate(); }
    @Override public void act(float delta) { validate(); super.act(delta); synchronizeCells(); }
    @Override public void draw(Batch batch, float parentAlpha) { validate(); super.draw(batch, parentAlpha); }
    @Override public Actor hit(float x, float y, boolean touchable) { validate(); if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return null; return super.hit(x, y, touchable); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getPrefHeight() { syncGeometry(); return checkedExtent(Math.min(4, rowCount), effectiveHeight, gapY); }

    private void synchronizeCells() {
        if (updating || constructing) return;
        if (scrollPane.getParent() != this || scrollPane.getActor() != surface || surface.getParent() != scrollPane)
            throw new IllegalStateException("The grid owns its scroll pane and surface; update items instead of replacing internal actors");
        scrollPane.validate(); float height = scrollPane.getScrollHeight(); int start = 0, end = 0;
        if (!items.isEmpty() && cellWidth > 0 && height > 0) {
            double top = scrollPane.getVisualScrollY(), bottom = Math.min(extent, top + height);
            int topRow = Math.min(rowCount - 1, (int)Math.floor(top / rowStride));
            int bottomRow = Math.min(rowCount - 1, (int)Math.ceil(bottom / rowStride) - 1);
            firstVisibleRow = topRow + (top >= topRow * (double)rowStride + effectiveHeight ? 1 : 0); lastVisibleRow = bottomRow;
            if (lastVisibleRow < firstVisibleRow || firstVisibleRow >= rowCount) firstVisibleRow = lastVisibleRow = -1;
            start = (int)Math.min(items.size(), Math.max(0L, (long)topRow - overscan) * columns);
            end = (int)Math.min(items.size(), Math.min(rowCount, bottomRow + 1L + overscan) * columns);
        } else firstVisibleRow = lastVisibleRow = -1;
        renderedStart = start; renderedEnd = end;
        Stage stage = getStage(); Actor keyboard = stage == null ? null : stage.getKeyboardFocus(), scroll = stage == null ? null : stage.getScrollFocus();
        if (start == lastStart && end == lastEnd && cellWidth == lastCellWidth && height == lastHeight && surface.getHeight() == lastExtent
            && columns == lastColumns && gapX == lastGapX && gapY == lastGapY && effectiveHeight == lastCellHeight
            && version == lastVersion && keyboard == lastKeyboard && scroll == lastScroll) return;
        updating = true;
        try {
            boolean released;
            do {
                released = false;
                for (int i = 0; i < cells.size; i++) {
                    Cell cell = cells.get(i);
                    if (cell.index >= 0 && (cell.index < start || cell.index >= end) && !hasFocus(cell)) { unbind(cell); released |= cell.index < 0; }
                }
            } while (released);
            available.clear(); for (int i = 0; i < cells.size; i++) if (cells.get(i).index < 0) available.add(cells.get(i));
            for (int index = start; index < end; index++) {
                Cell cell = boundCells.get(index);
                if (cell == null) { cell = obtain(); cell.index = index; boundCells.put(index, cell); }
                if (cell.boundVersion != version) bind(cell);
            }
            long capacity = height <= 0 || cellWidth <= 0 ? 0 : Math.min(items.size(), (long)Math.min(Integer.MAX_VALUE, Math.ceil(height / (double)rowStride) + 1 + 2d * overscan) * columns);
            int pins = 0; cellLayoutCount++;
            for (int i = 0; i < cells.size; i++) {
                Cell cell = cells.get(i); if (cell.index < 0) continue;
                if (cell.index < start || cell.index >= end) pins++;
                int row = cell.index / columns, column = cell.index % columns;
                cell.setBounds((float)(column * (cellWidth + (double)gapX)), surface.getHeight() - (float)(row * (double)rowStride + effectiveHeight), cellWidth, effectiveHeight); cell.validate();
            }
            for (int i = cells.size - 1; cells.size > capacity + pins && i >= 0; i--) {
                Cell cell = cells.get(i); if (cell.index >= 0) continue; cell.remove(); cells.removeIndex(i);
            }
            lastStart = start; lastEnd = end; lastCellWidth = cellWidth; lastHeight = height; lastExtent = surface.getHeight(); lastColumns = columns;
            lastGapX = gapX; lastGapY = gapY; lastCellHeight = effectiveHeight; lastVersion = version;
            lastKeyboard = stage == null ? null : stage.getKeyboardFocus(); lastScroll = stage == null ? null : stage.getScrollFocus();
        } finally { available.clear(); updating = false; }
    }
    private Cell obtain() {
        if (available.size > 0) return available.pop();
        createdCellCount++; Actor actor = factory.get();
        if (actor == null || actor.getParent() != null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("Cell factory must return a new unattached actor");
        Cell cell = new Cell(actor); cells.add(cell); surface.addActor(cell); return cell;
    }
    private void bind(Cell cell) {
        cell.setVisible(false); cell.boundVersion = -1;
        try {
            binder.accept(cell.actor, items.get(cell.index));
            if (cell.actor.getParent() != cell) throw new IllegalStateException("A cell binder must not reparent its actor");
            cell.boundVersion = version; bindCount++; cell.setVisible(true);
        } catch (RuntimeException | Error failure) {
            cell.retiring = true;
            try { retireInteraction(cell); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            finally { cell.retiring = false; boundCells.remove(cell.index); cell.index = -1; }
            throw failure;
        }
    }
    private void unbind(Cell cell) {
        cell.retiring = true;
        try { retireInteraction(cell); if (hasFocus(cell)) return; boundCells.remove(cell.index); cell.index = -1; cell.boundVersion = -1; cell.setVisible(false); }
        finally { cell.retiring = false; }
    }
    private boolean hasFocus(Actor actor) { Stage stage = getStage(); return stage != null && (inside(stage.getKeyboardFocus(), actor) || inside(stage.getScrollFocus(), actor)); }
    private void retireInteraction(Actor actor) {
        // Snapshot before callbacks: cancelling a press/menu can mutate children.
        Array<Actor> retired = new Array<Actor>(); collect(actor, retired); Stage stage = getStage();
        if (stage != null) for (int i = 0; i < retired.size; i++) stage.cancelTouchFocus(retired.get(i));
        for (int i = 0; i < retired.size; i++) {
            Actor current = retired.get(i);
            if (current instanceof UiScrollPane) ((UiScrollPane)current).cancel();
            if (current instanceof UiControl || current instanceof UiPasswordField || current instanceof UiSearchField || current instanceof UiCommandPalette) {
                boolean visible = current.isVisible(); try { current.setVisible(false); } finally { if (visible) current.setVisible(true); }
            }
            // Native editors invalidate their session generation above, before
            // async platform close can post its final IME composition callback.
            UiTextInputAdapter adapter = ui.textInputAdapter(); if (adapter != null && adapter.isOpenFor(current)) adapter.close(false);
        }
    }
    private static void collect(Actor actor, Array<Actor> out) {
        out.add(actor); if (actor instanceof Group) { Group group = (Group)actor; for (int i = 0; i < group.getChildren().size; i++) collect(group.getChildren().get(i), out); }
    }
    private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
    private boolean allVisible() { for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true; }
    private void syncVisibility() {
        boolean visible = allVisible(); if (visible == lastEffectiveVisible) return; lastEffectiveVisible = visible;
        if (!visible) {
            scrollPane.cancel(); releaseFocus(); retiringData = true;
            try { for (int i = 0; i < cells.size; i++) retireInteraction(cells.get(i)); }
            finally { retiringData = false; }
        }
    }
    @Override public void setVisible(boolean visible) { if (isVisible() == visible) return; super.setVisible(visible); if (scrollPane != null) syncVisibility(); if (ui != null) ui.requestRendering(); }
    @Override protected void setStage(Stage stage) {
        if (getStage() != stage && scrollPane != null) {
            scrollPane.cancel(); releaseFocus(); retiringData = true;
            try { for (int i = 0; i < cells.size; i++) retireInteraction(cells.get(i)); }
            finally { retiringData = false; }
        }
        super.setStage(stage);
    }
    @Override public void addActor(Actor actor) { if (!constructing) throw new UnsupportedOperationException("Virtual cells are created by the factory"); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { if (!constructing) throw new UnsupportedOperationException("Virtual cells are created by the factory"); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { throw new UnsupportedOperationException("Virtual cells are created by the factory"); }
    @Override public void addActorAfter(Actor after, Actor actor) { throw new UnsupportedOperationException("Virtual cells are created by the factory"); }
    @Override public void clearChildren() { throw new UnsupportedOperationException("Use items(Collections.emptyList()) to empty a virtual grid"); }
    @Override public void clearChildren(boolean unfocus) { throw new UnsupportedOperationException("Use items(Collections.emptyList()) to empty a virtual grid"); }

    private final class Surface extends WidgetGroup {
        Surface() { setTransform(false); setTouchable(Touchable.childrenOnly); }
        @Override public float getPrefWidth() { return 0; }
        @Override public float getPrefHeight() { return extent; }
        // A cell cannot change the extent of this explicitly fixed-height grid.
        @Override public void invalidateHierarchy() { invalidate(); }
    }
    private final class Cell extends WidgetGroup {
        final Actor actor;
        int index = -1, boundVersion = -1;
        boolean retiring;
        Cell(Actor actor) {
            this.actor = actor; setTransform(false); setTouchable(Touchable.childrenOnly); addActor(actor);
            addCaptureListener(event -> {
                if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
                if (index >= 0 && boundVersion == version && isVisible() && !retiring && !(retiringData && event instanceof FocusListener.FocusEvent)) return false;
                if (event instanceof InputEvent || event instanceof FocusListener.FocusEvent && ((FocusListener.FocusEvent)event).isFocused()) { event.cancel(); return true; }
                return false;
            });
        }
        @Override public void layout() { actor.setBounds(0, 0, Math.max(0, getWidth()), Math.max(0, getHeight())); if (actor instanceof Layout) ((Layout)actor).validate(); }
        @Override public void act(float delta) { if (index >= 0 && boundVersion == version) super.act(delta); }
    }
}
