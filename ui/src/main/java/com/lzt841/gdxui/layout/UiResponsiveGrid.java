package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;

/** Equal-width responsive columns with retained width-aware row measurement and top alignment. */
public final class UiResponsiveGrid extends UiRetainedLayout {
    private final Array<Item> visibleItems = new Array<Item>();
    private float minimumColumnWidth = 180, columnGap = 16, rowGap = 16, padding;
    private int maximumColumns = 4, columns = 1, rows;
    private float[] rowHeights = new float[0];
    private float cellWidth, measuredWidth = Float.NaN;

    public UiResponsiveGrid(UiContext ui) { super(ui); }
    public UiResponsiveGrid add(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required"); addActor(actor); return this;
    }
    public UiResponsiveGrid minColumnWidth(float value) {
        positive(value, "Column width");
        if (minimumColumnWidth != value) { minimumColumnWidth = value; changed(); } return this;
    }
    public UiResponsiveGrid maxColumns(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one column is required");
        if (maximumColumns != value) { maximumColumns = value; changed(); } return this;
    }
    public UiResponsiveGrid gap(float value) { return gap(value, value); }
    public UiResponsiveGrid gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (columnGap != horizontal || rowGap != vertical) { columnGap = horizontal; rowGap = vertical; changed(); } return this;
    }
    public UiResponsiveGrid pad(float value) {
        nonnegative(value, "Padding");
        if (padding != value) { padding = value; changed(); } return this;
    }
    public int getColumnCount() { measure(); return columns; }
    public int getRowCount() { measure(); return rows; }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() {
        // Natural width depends only on configuration. Do not wrap descendants
        // at a temporary zero width when an ancestor is still choosing its width.
        int count = Math.min(maximumColumns, Math.max(1, getChildren().size));
        return minimumColumnWidth * count + ui.metrics().gap(columnGap) * (count - 1) + ui.metrics().padding(padding) * 2;
    }

    static int columnsFor(float available, float minimum, float gap, int maximum, int count) {
        return Math.max(1, Math.min(Math.min(Math.max(1, count), maximum), (int)Math.floor((Math.max(0, available) + gap) / (minimum + gap))));
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        visibleItems.clear();
        for (int i = 0; i < items.size; i++) if (items.get(i).visible) visibleItems.add(items.get(i));
        float pad = ui.metrics().padding(padding), gx = ui.metrics().gap(columnGap), gy = ui.metrics().gap(rowGap);
        float width = Math.max(0, getWidth() - pad * 2);
        columns = columnsFor(width, minimumColumnWidth, gx, maximumColumns, visibleItems.size);
        rows = visibleItems.size == 0 ? 0 : 1 + (visibleItems.size - 1) / columns;
        cellWidth = Math.max(0, (width - gx * (columns - 1)) / columns);
        if (rowHeights.length < rows) rowHeights = new float[Math.max(rows, rowHeights.length * 2 + 4)];
        float total = pad * 2;
        for (int offset = 0, row = 0; offset < visibleItems.size; offset += columns, row++) {
            float rowHeight = 0;
            for (int col = 0; col < columns && offset + col < visibleItems.size; col++) {
                Item item = visibleItems.get(offset + col); Actor child = item.actor;
                setWidth(item, cellWidth);
                // Settle nested layouts at the column width before reading wrapped
                // height, including the first query and responsive column changes.
                if (child instanceof Layout) ((Layout)child).validate();
                // A raw Actor's row allocation is not its authored natural height.
                rowHeight = Math.max(rowHeight, child instanceof Layout ? ((Layout)child).getPrefHeight() : item.authoredHeight);
            }
            rowHeights[row] = Math.max(0, rowHeight);
            total += rowHeights[row] + (offset == 0 ? 0 : gy);
        }
        // WidgetGroup's previous minimum-height contract was the preferred height.
        prefHeight = minHeight = total;
        measuredWidth = getWidth(); measured();
    }
    @Override public void layout() {
        beginLayout(); measure();
        float pad = ui.metrics().padding(padding), gx = ui.metrics().gap(columnGap), gy = ui.metrics().gap(rowGap);
        float top = getHeight() - pad;
        for (int offset = 0, row = 0; offset < visibleItems.size; offset += columns, row++) {
            float height = rowHeights[row];
            for (int col = 0; col < columns && offset + col < visibleItems.size; col++)
                bounds(visibleItems.get(offset + col), pad + col * (cellWidth + gx), top - height, cellWidth, height);
            top -= height + gy;
        }
    }
    @Override protected void sizeChanged() {
        boolean dirty = measureDirty, widthChanged = measuredWidth != getWidth(); super.sizeChanged();
        // Changing only the available height reanchors rows, without remeasuring wrapped children.
        if (!dirty && !widthChanged) measureDirty = false;
    }
}
