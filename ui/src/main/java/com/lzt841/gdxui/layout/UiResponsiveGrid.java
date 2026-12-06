package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;

/** Equal-width responsive columns with width-aware row measurement and top alignment. */
public final class UiResponsiveGrid extends WidgetGroup {
    private final UiContext ui;
    private final Array<Actor> items = new Array<Actor>();
    private float minimumColumnWidth = 180, columnGap = 16, rowGap = 16, padding;
    private int maximumColumns = 4, columns = 1, rows;
    private float measuredHeight;

    public UiResponsiveGrid(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly);
    }
    public UiResponsiveGrid add(Actor actor) { if (actor == null) throw new IllegalArgumentException("Actor is required"); addActor(actor); return this; }
    public UiResponsiveGrid minColumnWidth(float value) { minimumColumnWidth = positive(value, "Column width"); invalidateHierarchy(); return this; }
    public UiResponsiveGrid maxColumns(int value) { if (value < 1) throw new IllegalArgumentException("At least one column is required"); maximumColumns = value; invalidateHierarchy(); return this; }
    public UiResponsiveGrid gap(float value) { return gap(value, value); }
    public UiResponsiveGrid gap(float horizontal, float vertical) { columnGap = nonnegative(horizontal); rowGap = nonnegative(vertical); invalidateHierarchy(); return this; }
    public UiResponsiveGrid pad(float value) { padding = nonnegative(value); invalidateHierarchy(); return this; }
    public int getColumnCount() { measure(false); return columns; }
    public int getRowCount() { measure(false); return rows; }

    static int columnsFor(float available, float minimum, float gap, int maximum, int count) {
        return Math.max(1, Math.min(Math.min(Math.max(1, count), maximum), (int)Math.floor((Math.max(0, available) + gap) / (minimum + gap))));
    }
    private float measure(boolean place) {
        items.clear();
        for (Actor actor : getChildren()) if (actor.isVisible()) items.add(actor);
        float pad = ui.metrics().padding(padding), gx = ui.metrics().gap(columnGap), gy = ui.metrics().gap(rowGap);
        float width = Math.max(0, getWidth() - pad * 2);
        columns = columnsFor(width, minimumColumnWidth, gx, maximumColumns, items.size);
        rows = (items.size + columns - 1) / columns;
        float cell = Math.max(0, (width - gx * (columns - 1)) / columns), top = getHeight() - pad;
        float total = pad * 2;
        for (int offset = 0; offset < items.size; offset += columns) {
            float rowHeight = 0;
            for (int col = 0; col < columns && offset + col < items.size; col++) {
                Actor child = items.get(offset + col);
                child.setWidth(cell);
                // Settle nested layouts at the column width before reading wrapped
                // height, including the first query and responsive column changes.
                if (child instanceof Layout) ((Layout)child).validate();
                rowHeight = Math.max(rowHeight, child instanceof Layout ? ((Layout)child).getPrefHeight() : child.getHeight());
            }
            rowHeight = Math.max(0, rowHeight);
            if (place) for (int col = 0; col < columns && offset + col < items.size; col++) {
                Actor child = items.get(offset + col);
                child.setBounds(pad + col * (cell + gx), top - rowHeight, cell, rowHeight);
                if (child instanceof Layout) ((Layout)child).validate();
            }
            top -= rowHeight + gy;
            total += rowHeight + (offset == 0 ? 0 : gy);
        }
        return total;
    }
    @Override public void layout() {
        float height = measure(true);
        if (Math.abs(height - measuredHeight) > .01f) { measuredHeight = height; if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy(); }
    }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { int count = Math.min(maximumColumns, Math.max(1, getChildren().size)); return minimumColumnWidth * count + ui.metrics().gap(columnGap) * (count - 1) + ui.metrics().padding(padding) * 2; }
    @Override public float getPrefHeight() { return measure(false); }
    private static float positive(float value, String name) { if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be finite and positive"); return value; }
    private static float nonnegative(float value) { if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Spacing must be finite and nonnegative"); return value; }
}
