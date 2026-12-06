package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import java.util.Arrays;

/** Responsive, equal-width masonry columns. Each visible child goes into the shortest column. */
public final class UiMasonryLayout extends UiRetainedLayout {
    private static final class Placement { int column; float offset; }
    private final ObjectMap<Actor, Placement> placements = new ObjectMap<Actor, Placement>();
    private float minimumColumnWidth = 180, horizontalGap = 12, verticalGap = 12, columnWidth;
    private int maximumColumns = 4, columns = 1, visibleCount;
    private float[] columnHeights = new float[0], columnMinimums = new float[0], columnOffsets = new float[0], columnShrink = new float[0];
    private int[] columnCounts = new int[0];
    private float measuredWidth = Float.NaN;

    public UiMasonryLayout(UiContext ui) { super(ui); }
    public UiMasonryLayout minColumnWidth(float value) {
        positive(value, "Column width"); if (minimumColumnWidth != value) { minimumColumnWidth = value; changed(); } return this;
    }
    public UiMasonryLayout maxColumns(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one column is required");
        if (maximumColumns != value) { maximumColumns = value; changed(); } return this;
    }
    public UiMasonryLayout gap(float value) { return gap(value, value); }
    public UiMasonryLayout gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); } return this;
    }
    public UiMasonryLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiMasonryLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    public UiMasonryLayout add(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
        addActor(actor); return this;
    }
    public int getColumnCount() { measure(); return columns; }
    public int getColumn(Actor actor) { measure(); item(actor); return actor.isVisible() ? placement(actor).column : -1; }
    private Placement placement(Actor actor) {
        Placement result = placements.get(actor);
        if (result == null) { result = new Placement(); placements.put(actor, result); }
        return result;
    }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (placements != null) {
            ObjectMap.Keys<Actor> keys = placements.keys();
            while (keys.hasNext) if (keys.next().getParent() != this) keys.remove();
        }
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        visibleCount = 0; float childNaturalWidth = 0, childMinimumWidth = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            visibleCount++; readWidth(item);
            childNaturalWidth = Math.max(childNaturalWidth, item.preferredWidth);
            childMinimumWidth = Math.max(childMinimumWidth, item.minimumWidth);
        }
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        int naturalColumns = Math.min(maximumColumns, Math.max(1, visibleCount));
        float minimum = Math.max(childMinimumWidth, ui.metrics().padding(minimumColumnWidth));
        float naturalWidth = Math.max(minimum, childNaturalWidth);
        prefWidth = visibleCount == 0 ? px : naturalWidth * naturalColumns + gx * (naturalColumns - 1) + px;
        minWidth = visibleCount == 0 ? px : childMinimumWidth + px;
        float width = Math.max(0, (getWidth() > 0 ? getWidth() : prefWidth) - px);
        double divisor = (double)minimum + gx;
        int fitting = divisor <= 0 ? naturalColumns : (int)Math.min(Integer.MAX_VALUE, Math.floor(((double)width + gx) / divisor));
        columns = Math.max(1, Math.min(naturalColumns, fitting));
        columnWidth = visibleCount == 0 ? 0 : Math.max(childMinimumWidth, Math.max(0, width - gx * (columns - 1)) / columns);
        if (columnHeights.length < columns) {
            columnHeights = new float[columns]; columnMinimums = new float[columns]; columnCounts = new int[columns];
            columnOffsets = new float[columns]; columnShrink = new float[columns];
        }
        Arrays.fill(columnHeights, 0, columns, 0); Arrays.fill(columnMinimums, 0, columns, 0); Arrays.fill(columnCounts, 0, columns, 0);
        prefHeight = minHeight = py;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            int shortest = 0;
            for (int column = 1; column < columns; column++) if (columnHeights[column] < columnHeights[shortest]) shortest = column;
            Placement placement = placement(item.actor); placement.column = shortest;
            placement.offset = columnHeights[shortest] + (columnCounts[shortest] == 0 ? 0 : gy);
            setWidth(item, clampSize(columnWidth, item.minimumWidth, item.maximumWidth)); readHeight(item);
            columnHeights[shortest] = placement.offset + item.preferredHeight;
            columnMinimums[shortest] += (columnCounts[shortest] == 0 ? 0 : gy) + item.minimumHeight;
            columnCounts[shortest]++;
        }
        for (int column = 0; column < columns; column++) {
            prefHeight = Math.max(prefHeight, columnHeights[column] + py);
            minHeight = Math.max(minHeight, columnMinimums[column] + py);
        }
        measuredWidth = getWidth(); measured();
    }
    @Override protected void sizeChanged() {
        boolean wasDirty = measureDirty, widthChanged = measuredWidth != getWidth();
        super.sizeChanged();
        // Each column can shrink at placement time without repeating width-aware child measurement.
        if (!wasDirty && !widthChanged) measureDirty = false;
    }
    @Override public void layout() {
        beginLayout(); measure(); float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float available = Math.max(0, getHeight() - topPadding() - bottomPadding());
        for (int column = 0; column < columns; column++) {
            columnOffsets[column] = 0; columnCounts[column] = 0;
            float capacity = columnHeights[column] - columnMinimums[column];
            columnShrink[column] = capacity <= 0 ? 0 : Math.min(1, Math.max(0, (columnHeights[column] - available) / capacity));
        }
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Placement placement = placement(item.actor);
            float width = clampSize(columnWidth, item.minimumWidth, item.maximumWidth);
            int column = placement.column;
            float offset = columnOffsets[column] + (columnCounts[column] == 0 ? 0 : gy);
            float height = Math.max(item.minimumHeight, item.preferredHeight - (item.preferredHeight - item.minimumHeight) * columnShrink[column]);
            bounds(item, leftPadding() + column * (columnWidth + gx), getHeight() - topPadding() - offset - height, width, height);
            columnOffsets[column] = offset + height; columnCounts[column]++;
        }
    }
}
