package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;

/**
 * Insertion-order grid with equally sized cells on both axes. Hidden actors do
 * not occupy cells. Natural row height is the tallest child at the final cell
 * width; available height is then shared equally between all rows. Child minimums
 * are retained, so allocations below the grid minimum may overflow to the right/bottom.
 */
public final class UiUniformGrid extends UiRetainedLayout {
    private int columns = 2, rows, alignment = Align.center;
    private float horizontalGap = 8, verticalGap = 8;
    private float cellWidth, rowPreferred, rowMinimum, measuredWidth = Float.NaN;
    private boolean fillX = true, fillY = true, hasAssignedWidth;

    public UiUniformGrid(UiContext ui) { super(ui); }
    public UiUniformGrid(UiContext ui, int columns) { this(ui); columns(columns); }
    public UiUniformGrid columns(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one column is required");
        if (columns != value) { columns = value; changed(); } return this;
    }
    public int getColumnCount() { return columns; }
    public int getRowCount() { measure(); return rows; }
    public UiUniformGrid gap(float value) { return gap(value, value); }
    public UiUniformGrid gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); } return this;
    }
    public UiUniformGrid pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiUniformGrid pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    public UiUniformGrid add(Actor actor) { addActor(actor); return this; }
    public UiUniformGrid fill(boolean value) { return fill(value, value); }
    public UiUniformGrid fill(boolean horizontal, boolean vertical) {
        if (fillX != horizontal || fillY != vertical) { fillX = horizontal; fillY = vertical; changed(); } return this;
    }
    public boolean isFillX() { return fillX; }
    public boolean isFillY() { return fillY; }
    public UiUniformGrid align(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
        if (alignment != value) { alignment = value; changed(); } return this;
    }
    public int getAlignment() { return alignment; }
    public int getRow(Actor actor) { int index = visibleIndex(actor); return index < 0 ? -1 : index / columns; }
    public int getColumn(Actor actor) { int index = visibleIndex(actor); return index < 0 ? -1 : index % columns; }
    private int visibleIndex(Actor actor) {
        syncState(); item(actor); if (!actor.isVisible()) return -1;
        int visible = 0;
        for (int i = 0; i < items.size; i++) if (items.get(i).visible) { if (items.get(i).actor == actor) return visible; visible++; }
        return -1;
    }
    @Override public void addActor(Actor actor) { checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { checkChild(actor); super.addActorAfter(after, actor); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
    }

    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalColumn = 0, minimumColumn = 0; int count = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            count++; readWidth(item); naturalColumn = Math.max(naturalColumn, item.preferredWidth); minimumColumn = Math.max(minimumColumn, item.minimumWidth);
        }
        rows = count == 0 ? 0 : 1 + (count - 1) / columns;
        float gaps = count == 0 ? 0 : finite((double)gx * (columns - 1));
        prefWidth = finite((count == 0 ? 0 : (double)naturalColumn * columns) + gaps + px);
        minWidth = finite((count == 0 ? 0 : (double)minimumColumn * columns) + gaps + px);
        cellWidth = hasAssignedWidth ? Math.max(minimumColumn, Math.max(0, getWidth() - px - gaps) / columns) : naturalColumn;
        rowPreferred = rowMinimum = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            setWidth(item, childSize(cellWidth, item.preferredWidth, item.minimumWidth, item.maximumWidth, fillX)); readHeight(item);
            rowPreferred = Math.max(rowPreferred, item.preferredHeight); rowMinimum = Math.max(rowMinimum, item.minimumHeight);
        }
        float rowGaps = finite((double)Math.max(0, rows - 1) * gy);
        prefHeight = finite((double)rowPreferred * rows + rowGaps + py);
        minHeight = finite((double)rowMinimum * rows + rowGaps + py);
        measuredWidth = getWidth(); measured();
    }
    @Override protected void sizeChanged() {
        boolean dirty = measureDirty, widthChanged = measuredWidth != getWidth(); super.sizeChanged();
        if (!dirty && !widthChanged) measureDirty = false;
    }
    @Override public void setWidth(float value) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setWidth(value); if (first) invalidateHierarchy(); }
    @Override public void setSize(float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setSize(width, height); if (first) invalidateHierarchy(); }
    @Override public void setBounds(float x, float y, float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setBounds(x, y, width, height); if (first) invalidateHierarchy(); }
    @Override public void layout() {
        if (!hasAssignedWidth) { hasAssignedWidth = true; measureDirty = true; }
        beginLayout(); measure(); if (rows == 0) return;
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float available = Math.max(0, getHeight() - topPadding() - bottomPadding() - (rows - 1) * gy);
        float cellHeight = Math.max(rowMinimum, available / rows);
        float pivotX = (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f;
        float pivotY = (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f;
        int visible = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            int column = visible % columns, row = visible / columns; visible++;
            float width = childSize(cellWidth, item.preferredWidth, item.minimumWidth, item.maximumWidth, fillX);
            float height = childSize(cellHeight, item.preferredHeight, item.minimumHeight, item.maximumHeight, fillY);
            float x = leftPadding() + column * (cellWidth + gx) + (cellWidth - width) * pivotX;
            float y = getHeight() - topPadding() - (row + 1) * cellHeight - row * gy + (cellHeight - height) * pivotY;
            bounds(item, x, y, width, height);
        }
    }
    private static float childSize(float available, float preferred, float minimum, float maximum, boolean fill) {
        return clampSize(fill ? available : Math.min(available, preferred), minimum, maximum);
    }
    private static float finite(double value) { return (float)Math.min(Float.MAX_VALUE, Math.max(0, value)); }
}
