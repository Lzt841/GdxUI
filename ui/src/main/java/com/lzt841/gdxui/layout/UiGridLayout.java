package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import java.util.Arrays;

/** Equal-width grid with insertion-order packing, column spans and width-aware row heights. */
public final class UiGridLayout extends UiRetainedLayout {
    private static final class Cell {
        int span = 1, column, row;
    }
    private final ObjectMap<Actor, Cell> cells = new ObjectMap<Actor, Cell>();
    private int columns = 2, rows;
    private float horizontalGap = 8, verticalGap = 8, columnWidth;
    private float[] rowHeights = new float[0], rowMinimums = new float[0], assignedRows = new float[0];
    private float measuredWidth = Float.NaN;

    public UiGridLayout(UiContext ui) { super(ui); }
    public UiGridLayout(UiContext ui, int columns) { this(ui); columns(columns); }
    public UiGridLayout columns(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one column is required");
        if (columns != value) { columns = value; changed(); } return this;
    }
    public int getColumnCount() { return columns; }
    public int getRowCount() { measure(); return rows; }
    public UiGridLayout gap(float value) { return gap(value, value); }
    public UiGridLayout gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); } return this;
    }
    public UiGridLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiGridLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    public UiGridLayout add(Actor actor) { return add(actor, 1); }
    public UiGridLayout add(Actor actor, int columnSpan) {
        validSpan(columnSpan);
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
        addActor(actor); return span(actor, columnSpan);
    }
    /** Spans larger than the current column count occupy a whole row. */
    public UiGridLayout span(Actor actor, int value) {
        validSpan(value); item(actor); Cell cell = cell(actor);
        if (cell.span != value) { cell.span = value; changed(); } return this;
    }
    public int getColumnSpan(Actor actor) { item(actor); return cell(actor).span; }
    public int getColumn(Actor actor) { measure(); item(actor); return actor.isVisible() ? cell(actor).column : -1; }
    public int getRow(Actor actor) { measure(); item(actor); return actor.isVisible() ? cell(actor).row : -1; }
    private static void validSpan(int value) { if (value < 1) throw new IllegalArgumentException("Column span must be positive"); }
    private Cell cell(Actor actor) {
        Cell result = cells.get(actor);
        if (result == null) { result = new Cell(); cells.put(actor, result); }
        return result;
    }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (cells != null) {
            ObjectMap.Keys<Actor> keys = cells.keys();
            while (keys.hasNext) if (keys.next().getParent() != this) keys.remove();
        }
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalColumn = 0, minimumColumn = 0;
        int row = 0, column = 0, count = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Cell cell = cell(item.actor); int span = Math.min(columns, cell.span);
            if (column > 0 && span > columns - column) { row++; column = 0; }
            cell.column = column; cell.row = row; count++;
            column += span; if (column == columns) { row++; column = 0; }
            readWidth(item);
            naturalColumn = Math.max(naturalColumn, Math.max(0, (item.preferredWidth - gx * (span - 1)) / span));
            minimumColumn = Math.max(minimumColumn, Math.max(0, (item.minimumWidth - gx * (span - 1)) / span));
        }
        rows = count == 0 ? 0 : row + (column > 0 ? 1 : 0);
        float gaps = count == 0 ? 0 : gx * (columns - 1);
        prefWidth = (count == 0 ? 0 : naturalColumn * columns) + gaps + px;
        minWidth = (count == 0 ? 0 : minimumColumn * columns) + gaps + px;
        columnWidth = getWidth() <= 0 ? naturalColumn : Math.max(minimumColumn, Math.max(0, getWidth() - px - gaps) / columns);
        if (rowHeights.length < rows) { int capacity = Math.max(rows, rowHeights.length * 2 + 4); rowHeights = new float[capacity]; rowMinimums = new float[capacity]; assignedRows = new float[capacity]; }
        Arrays.fill(rowHeights, 0, rows, 0); Arrays.fill(rowMinimums, 0, rows, 0);
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Cell cell = cell(item.actor); int span = Math.min(columns, cell.span);
            float width = columnWidth * span + gx * (span - 1);
            setWidth(item, clampSize(width, item.minimumWidth, item.maximumWidth)); readHeight(item);
            rowHeights[cell.row] = Math.max(rowHeights[cell.row], item.preferredHeight);
            rowMinimums[cell.row] = Math.max(rowMinimums[cell.row], item.minimumHeight);
        }
        prefHeight = minHeight = py + Math.max(0, rows - 1) * gy;
        for (int i = 0; i < rows; i++) { prefHeight += rowHeights[i]; minHeight += rowMinimums[i]; }
        measuredWidth = getWidth(); measured();
    }
    @Override protected void sizeChanged() {
        boolean wasDirty = measureDirty, widthChanged = measuredWidth != getWidth();
        super.sizeChanged();
        // Height changes only redistribute the measured rows; wrapped-width measurements remain valid.
        if (!wasDirty && !widthChanged) measureDirty = false;
    }
    @Override public void layout() {
        beginLayout(); measure();
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float available = Math.max(0, getHeight() - topPadding() - bottomPadding() - Math.max(0, rows - 1) * gy);
        float preferred = 0, minimum = 0;
        for (int row = 0; row < rows; row++) { preferred += rowHeights[row]; minimum += rowMinimums[row]; }
        float capacity = preferred - minimum;
        float shrink = capacity <= 0 ? 0 : Math.min(1, Math.max(0, (preferred - available) / capacity));
        for (int row = 0; row < rows; row++) assignedRows[row] = rowHeights[row] - (rowHeights[row] - rowMinimums[row]) * shrink;
        float y = getHeight() - topPadding(); int lastRow = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Cell cell = cell(item.actor);
            while (lastRow < cell.row) { y -= assignedRows[lastRow] + gy; lastRow++; }
            int span = Math.min(columns, cell.span);
            float availableWidth = columnWidth * span + gx * (span - 1);
            float width = clampSize(availableWidth, item.minimumWidth, item.maximumWidth);
            float height = clampSize(assignedRows[cell.row], item.minimumHeight, item.maximumHeight);
            bounds(item, leftPadding() + cell.column * (columnWidth + gx), y - height, width, height);
        }
    }
}
