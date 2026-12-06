package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import java.util.Arrays;
import java.util.Comparator;

/**
 * An explicit, non-overlapping grid with weighted rows and columns and spans on both axes.
 * Coordinates start at the top left. Positive weights share space remaining after natural
 * sizes; zero weights retain natural sizes. Below the preferred size tracks shrink towards
 * their minimums, and below the minimum size the grid overflows to the right/bottom.
 * Measurements survive unchanged frames and height-only resizing. This is an actor layout,
 * not a virtualized data view. See docs/WEIGHTED_GRID.md.
 */
public final class UiWeightedGrid extends UiRetainedLayout {
    private static final int MAX_TRACKS = 256;
    private static final class Cell {
        int column, row, columnSpan = 1, rowSpan = 1, align = Align.center;
        boolean fillX = true, fillY = true;
    }
    private final ObjectMap<Actor, Cell> cells = new ObjectMap<Actor, Cell>();
    private final Array<Item> ordered = new Array<Item>();
    private final Comparator<Item> byColumnSpan = (a, b) -> Integer.compare(cell(a.actor).columnSpan, cell(b.actor).columnSpan);
    private final Comparator<Item> byRowSpan = (a, b) -> Integer.compare(cell(a.actor).rowSpan, cell(b.actor).rowSpan);
    private int columns, rows;
    private float[] columnWeights, rowWeights, columnMinimums, rowMinimums;
    private float[] minColumns, prefColumns, assignedColumns, minRows, prefRows, assignedRows;
    private float horizontalGap = 8, verticalGap = 8, measuredWidth = Float.NaN;
    private boolean assignedWidth;

    public UiWeightedGrid(UiContext ui) { this(ui, 2, 2); }
    public UiWeightedGrid(UiContext ui, int columns, int rows) { super(ui); tracks(columns, rows); }

    /** Changes track counts, rejecting a size that would cut off any registered cell. */
    public UiWeightedGrid tracks(int columnCount, int rowCount) {
        checkTrackCount(columnCount); checkTrackCount(rowCount);
        if (columnCount == columns && rowCount == rows) return this;
        for (Cell cell : cells.values()) if (cell.column + cell.columnSpan > columnCount || cell.row + cell.rowSpan > rowCount)
            throw new IllegalArgumentException("Track counts would cut off an existing cell");
        columnWeights = resize(columnWeights, columnCount, 1); rowWeights = resize(rowWeights, rowCount, 1);
        columnMinimums = resize(columnMinimums, columnCount, 0); rowMinimums = resize(rowMinimums, rowCount, 0);
        minColumns = new float[columnCount]; prefColumns = new float[columnCount]; assignedColumns = new float[columnCount];
        minRows = new float[rowCount]; prefRows = new float[rowCount]; assignedRows = new float[rowCount];
        columns = columnCount; rows = rowCount; changed(); return this;
    }
    public int getColumnCount() { return columns; }
    public int getRowCount() { return rows; }
    public UiWeightedGrid columnWeight(int column, float weight) {
        checkColumn(column); nonnegative(weight, "Weight");
        if (columnWeights[column] != weight) { columnWeights[column] = weight; changed(); } return this;
    }
    public UiWeightedGrid rowWeight(int row, float weight) {
        checkRow(row); nonnegative(weight, "Weight");
        if (rowWeights[row] != weight) { rowWeights[row] = weight; changed(); } return this;
    }
    public float getColumnWeight(int column) { checkColumn(column); return columnWeights[column]; }
    public float getRowWeight(int row) { checkRow(row); return rowWeights[row]; }
    /** A logical track minimum, multiplied by the context's spacing scale. */
    public UiWeightedGrid columnMinWidth(int column, float width) {
        checkColumn(column); nonnegative(width, "Minimum width");
        if (columnMinimums[column] != width) { columnMinimums[column] = width; changed(); } return this;
    }
    public UiWeightedGrid rowMinHeight(int row, float height) {
        checkRow(row); nonnegative(height, "Minimum height");
        if (rowMinimums[row] != height) { rowMinimums[row] = height; changed(); } return this;
    }
    public float getColumnMinWidth(int column) { checkColumn(column); return columnMinimums[column]; }
    public float getRowMinHeight(int row) { checkRow(row); return rowMinimums[row]; }
    public UiWeightedGrid gap(float value) { return gap(value, value); }
    public UiWeightedGrid gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); } return this;
    }
    public UiWeightedGrid pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiWeightedGrid pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    /** Adds at the first vacant single cell, in row-major order. Hidden cells remain reserved. */
    public UiWeightedGrid add(Actor actor) { addActor(actor); return this; }
    public UiWeightedGrid add(Actor actor, int column, int row) { return add(actor, column, row, 1, 1); }
    public UiWeightedGrid add(Actor actor, int column, int row, int columnSpan, int rowSpan) {
        checkChild(actor); checkRegion(actor, column, row, columnSpan, rowSpan);
        Cell cell = cells.get(actor); if (cell == null) cell = new Cell();
        cell.column = column; cell.row = row; cell.columnSpan = columnSpan; cell.rowSpan = rowSpan; cells.put(actor, cell);
        super.addActorAt(getChildren().size, actor); changed(); return this;
    }
    /** Moves/resizes an existing cell atomically, retaining child identity, alignment and fill. */
    public UiWeightedGrid cell(Actor actor, int column, int row, int columnSpan, int rowSpan) {
        item(actor); checkRegion(actor, column, row, columnSpan, rowSpan); Cell cell = cell(actor);
        if (cell.column != column || cell.row != row || cell.columnSpan != columnSpan || cell.rowSpan != rowSpan) {
            cell.column = column; cell.row = row; cell.columnSpan = columnSpan; cell.rowSpan = rowSpan; changed();
        }
        return this;
    }
    public UiWeightedGrid fill(Actor actor, boolean value) { return fill(actor, value, value); }
    public UiWeightedGrid fill(Actor actor, boolean horizontal, boolean vertical) {
        item(actor); Cell cell = cell(actor);
        if (cell.fillX != horizontal || cell.fillY != vertical) { cell.fillX = horizontal; cell.fillY = vertical; changed(); } return this;
    }
    public UiWeightedGrid align(Actor actor, int alignment) {
        item(actor); checkAlignment(alignment); Cell cell = cell(actor);
        if (cell.align != alignment) { cell.align = alignment; changed(); } return this;
    }
    public int getColumn(Actor actor) { item(actor); return cell(actor).column; }
    public int getRow(Actor actor) { item(actor); return cell(actor).row; }
    public int getColumnSpan(Actor actor) { item(actor); return cell(actor).columnSpan; }
    public int getRowSpan(Actor actor) { item(actor); return cell(actor).rowSpan; }
    public int getAlignment(Actor actor) { item(actor); return cell(actor).align; }
    public boolean isFillX(Actor actor) { item(actor); return cell(actor).fillX; }
    public boolean isFillY(Actor actor) { item(actor); return cell(actor).fillY; }
    /** Final assigned track width/height, after validation. */
    public float getColumnWidth(int column) { checkColumn(column); validate(); return assignedColumns[column]; }
    public float getRowHeight(int row) { checkRow(row); validate(); return assignedRows[row]; }

    @Override public void addActor(Actor actor) { prepareNativeCell(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { prepareNativeCell(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) {
        if (before == null || before.getParent() != this) throw new IllegalArgumentException("Reference actor must belong to this grid");
        prepareNativeCell(actor); super.addActorBefore(before, actor);
    }
    @Override public void addActorAfter(Actor after, Actor actor) {
        if (after == null || after.getParent() != this) throw new IllegalArgumentException("Reference actor must belong to this grid");
        prepareNativeCell(actor); super.addActorAfter(after, actor);
    }
    private void prepareNativeCell(Actor actor) {
        checkChild(actor); if (cells.containsKey(actor)) return;
        for (int row = 0; row < rows; row++) for (int column = 0; column < columns; column++) if (vacant(actor, column, row, 1, 1)) {
            Cell cell = new Cell(); cell.column = column; cell.row = row; cells.put(actor, cell); return;
        }
        throw new IllegalStateException("No vacant grid cell remains; provide a larger track count");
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
        double px = (double)leftPadding() + rightPadding(), py = (double)topPadding() + bottomPadding();
        for (int column = 0; column < columns; column++) minColumns[column] = ui.metrics().gap(columnMinimums[column]);
        ordered.clear();
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            ordered.add(item); readWidth(item);
        }
        ordered.sort(byColumnSpan);
        for (Item item : ordered) {
            Cell cell = cell(item.actor); ensureSpan(minColumns, columnWeights, cell.column, cell.columnSpan, item.minimumWidth, gx);
        }
        System.arraycopy(minColumns, 0, prefColumns, 0, columns);
        for (Item item : ordered) {
            Cell cell = cell(item.actor); ensureSpan(prefColumns, columnWeights, cell.column, cell.columnSpan, item.preferredWidth, gx);
        }
        prefWidth = finite(sum(prefColumns, 0, columns) + (double)gx * (columns - 1) + px);
        minWidth = finite(sum(minColumns, 0, columns) + (double)gx * (columns - 1) + px);
        fit(prefColumns, minColumns, columnWeights, assignedColumns,
            assignedWidth ? Math.max(0, getWidth() - px - (double)gx * (columns - 1)) : sum(prefColumns, 0, columns));
        for (int row = 0; row < rows; row++) minRows[row] = ui.metrics().gap(rowMinimums[row]);
        for (Item item : ordered) {
            Cell cell = cell(item.actor);
            float width = spanSize(assignedColumns, cell.column, cell.columnSpan, gx);
            setWidth(item, childSize(width, item.preferredWidth, item.minimumWidth, item.maximumWidth, cell.fillX)); readHeight(item);
        }
        ordered.sort(byRowSpan);
        for (Item item : ordered) {
            Cell cell = cell(item.actor); ensureSpan(minRows, rowWeights, cell.row, cell.rowSpan, item.minimumHeight, gy);
        }
        System.arraycopy(minRows, 0, prefRows, 0, rows);
        for (Item item : ordered) {
            Cell cell = cell(item.actor); ensureSpan(prefRows, rowWeights, cell.row, cell.rowSpan, item.preferredHeight, gy);
        }
        prefHeight = finite(sum(prefRows, 0, rows) + (double)gy * (rows - 1) + py);
        minHeight = finite(sum(minRows, 0, rows) + (double)gy * (rows - 1) + py);
        measuredWidth = getWidth(); measured();
    }
    @Override public void layout() {
        if (!assignedWidth) { assignedWidth = true; measureDirty = true; }
        beginLayout(); measure(); float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        fit(prefRows, minRows, rowWeights, assignedRows,
            Math.max(0, (double)getHeight() - topPadding() - bottomPadding() - (double)gy * (rows - 1)));
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue; Cell cell = cell(item.actor);
            float availableWidth = spanSize(assignedColumns, cell.column, cell.columnSpan, gx);
            float availableHeight = spanSize(assignedRows, cell.row, cell.rowSpan, gy);
            float width = childSize(availableWidth, item.preferredWidth, item.minimumWidth, item.maximumWidth, cell.fillX);
            float height = childSize(availableHeight, item.preferredHeight, item.minimumHeight, item.maximumHeight, cell.fillY);
            float pivotX = (cell.align & Align.left) != 0 ? 0 : (cell.align & Align.right) != 0 ? 1 : .5f;
            float pivotY = (cell.align & Align.bottom) != 0 ? 0 : (cell.align & Align.top) != 0 ? 1 : .5f;
            float x = finiteSigned((double)leftPadding() + sum(assignedColumns, 0, cell.column) + (double)cell.column * gx + (availableWidth - (double)width) * pivotX);
            float y = finiteSigned((double)getHeight() - topPadding() - sum(assignedRows, 0, cell.row) - (double)cell.row * gy - availableHeight + (availableHeight - (double)height) * pivotY);
            bounds(item, x, y, width, height);
        }
    }
    @Override protected void sizeChanged() {
        boolean dirty = measureDirty, widthChanged = measuredWidth != getWidth(); super.sizeChanged();
        if (!dirty && !widthChanged) measureDirty = false;
    }
    @Override public void setWidth(float value) { boolean first = !assignedWidth; assignedWidth = true; super.setWidth(value); if (first) invalidateHierarchy(); }
    @Override public void setSize(float width, float height) { boolean first = !assignedWidth; assignedWidth = true; super.setSize(width, height); if (first) invalidateHierarchy(); }
    @Override public void setBounds(float x, float y, float width, float height) { boolean first = !assignedWidth; assignedWidth = true; super.setBounds(x, y, width, height); if (first) invalidateHierarchy(); }

    private Cell cell(Actor actor) {
        Cell result = cells.get(actor);
        if (result == null) throw new IllegalArgumentException("Actor has no registered cell in this grid");
        return result;
    }
    private void checkRegion(Actor actor, int column, int row, int columnSpan, int rowSpan) {
        if (column < 0 || row < 0 || columnSpan < 1 || rowSpan < 1 || columnSpan > columns || rowSpan > rows
            || column > columns - columnSpan || row > rows - rowSpan) throw new IllegalArgumentException("Cell must fit inside the grid");
        if (!vacant(actor, column, row, columnSpan, rowSpan)) throw new IllegalArgumentException("Grid cells may not overlap");
    }
    private boolean vacant(Actor actor, int column, int row, int columnSpan, int rowSpan) {
        for (ObjectMap.Entry<Actor, Cell> entry : cells) {
            if (entry.key == actor) continue; Cell other = entry.value;
            if (column < other.column + other.columnSpan && column + columnSpan > other.column
                && row < other.row + other.rowSpan && row + rowSpan > other.row) return false;
        }
        return true;
    }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
    }
    private static void checkTrackCount(int count) {
        if (count < 1 || count > MAX_TRACKS) throw new IllegalArgumentException("Each axis requires between 1 and " + MAX_TRACKS + " tracks");
    }
    private void checkColumn(int index) { if (index < 0 || index >= columns) throw new IndexOutOfBoundsException("Column: " + index); }
    private void checkRow(int index) { if (index < 0 || index >= rows) throw new IndexOutOfBoundsException("Row: " + index); }
    private static void checkAlignment(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
    }
    private static float[] resize(float[] previous, int length, float initial) {
        float[] result = new float[length]; Arrays.fill(result, initial);
        if (previous != null) System.arraycopy(previous, 0, result, 0, Math.min(length, previous.length)); return result;
    }
    private static double sum(float[] values, int start, int count) { double result = 0; for (int i = start; i < start + count; i++) result += values[i]; return result; }
    private static float spanSize(float[] tracks, int start, int span, float gap) { return finite(sum(tracks, start, span) + (double)gap * (span - 1)); }
    private static void ensureSpan(float[] values, float[] weights, int start, int span, float required, float gap) {
        double deficit = required - sum(values, start, span) - (double)gap * (span - 1); if (deficit <= 0) return;
        double totalWeight = sum(weights, start, span);
        for (int i = start; i < start + span; i++) values[i] = finite(values[i] + deficit * (totalWeight > 0 ? weights[i] / totalWeight : 1d / span));
    }
    private static void fit(float[] preferred, float[] minimum, float[] weights, float[] output, double available) {
        double natural = sum(preferred, 0, preferred.length), smallest = sum(minimum, 0, minimum.length);
        double grow = Math.max(0, available - natural), totalWeight = sum(weights, 0, weights.length);
        double shrink = natural <= smallest ? 0 : Math.min(1, Math.max(0, (natural - available) / (natural - smallest)));
        for (int i = 0; i < output.length; i++) output[i] = finite(preferred[i] - (preferred[i] - (double)minimum[i]) * shrink
            + (totalWeight > 0 ? grow * weights[i] / totalWeight : 0));
    }
    private static float childSize(float available, float preferred, float minimum, float maximum, boolean fill) {
        return clampSize(fill ? available : Math.min(available, preferred), minimum, maximum);
    }
    private static float finite(double value) { return (float)Math.min(Float.MAX_VALUE, Math.max(0, value)); }
    private static float finiteSigned(double value) { return (float)Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value)); }
}
