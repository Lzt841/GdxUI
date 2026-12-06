package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;

/**
 * Docks each visible child against the rectangle left by earlier children.
 * Repeated edges are supported. FILL overlays the current remaining rectangle
 * without consuming it, so subsequent children may keep docking in that area.
 * For the usual application body, add its FILL actor last.
 */
public final class UiDockLayout extends UiRetainedLayout {
    public enum Edge { TOP, BOTTOM, LEFT, RIGHT, FILL }
    private static final class Dock {
        Edge edge = Edge.FILL;
        int alignment = Align.center;
        boolean fill = true;
        Item item;
        float remainingMinWidth, remainingMinHeight, assignedWidth;
    }
    private final ObjectMap<Actor, Dock> docks = new ObjectMap<Actor, Dock>();
    private final Array<Dock> visible = new Array<Dock>();
    private float horizontalGap = 8, verticalGap = 8, measuredWidth = Float.NaN;
    private boolean hasAssignedWidth;

    public UiDockLayout(UiContext ui) { super(ui); }
    /** Native unconfigured additions occupy the current remaining rectangle as FILL. */
    public UiDockLayout add(Actor actor) { addActor(actor); return this; }
    public UiDockLayout add(Actor actor, Edge edge) {
        if (edge == null) throw new IllegalArgumentException("Dock edge is required");
        addActor(actor); return dock(actor, edge);
    }
    public UiDockLayout dock(Actor actor, Edge edge) {
        if (edge == null) throw new IllegalArgumentException("Dock edge is required");
        item(actor); Dock dock = dock(actor);
        if (dock.edge != edge) { dock.edge = edge; changed(); } return this;
    }
    public Edge getEdge(Actor actor) { syncState(); item(actor); return dock(actor).edge; }
    /** Controls the edge's cross axis, or both axes for FILL; main-axis thickness remains natural. */
    public UiDockLayout fill(Actor actor, boolean value) {
        item(actor); Dock dock = dock(actor); if (dock.fill != value) { dock.fill = value; changed(); } return this;
    }
    public boolean isFill(Actor actor) { syncState(); item(actor); return dock(actor).fill; }
    /** Aligns a child inside its docked cell when a maximum or fill(false) makes it smaller. */
    public UiDockLayout align(Actor actor, int value) {
        validAlignment(value); item(actor); Dock dock = dock(actor);
        if (dock.alignment != value) { dock.alignment = value; changed(); } return this;
    }
    public int getAlignment(Actor actor) { syncState(); item(actor); return dock(actor).alignment; }
    public UiDockLayout gap(float value) { return gap(value, value); }
    public UiDockLayout gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); } return this;
    }
    public UiDockLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiDockLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    @Override public void addActor(Actor actor) { checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { checkChild(actor); super.addActorAfter(after, actor); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A layout cannot contain null, itself or an ancestor");
    }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (docks != null) {
            ObjectMap.Keys<Actor> keys = docks.keys();
            while (keys.hasNext) if (keys.next().getParent() != this) keys.remove();
        }
    }
    private Dock dock(Actor actor) {
        Dock result = docks.get(actor);
        if (result == null) { result = new Dock(); docks.put(actor, result); } return result;
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        visible.clear();
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Dock dock = dock(item.actor); dock.item = item; readWidth(item); visible.add(dock);
        }
        float natural = 0, minimum = 0;
        for (int i = visible.size - 1; i >= 0; i--) {
            Dock dock = visible.get(i); Item item = dock.item; dock.remainingMinWidth = minimum;
            if (horizontal(dock.edge)) {
                float gap = i + 1 < visible.size ? gx : 0;
                natural = finite((double)item.preferredWidth + gap + natural); minimum = finite((double)item.minimumWidth + gap + minimum);
            } else { natural = Math.max(natural, item.preferredWidth); minimum = Math.max(minimum, item.minimumWidth); }
        }
        prefWidth = finite((double)natural + px); minWidth = finite((double)minimum + px);
        float remainingWidth = Math.max(0, (hasAssignedWidth ? getWidth() : prefWidth) - px);
        for (int i = 0; i < visible.size; i++) {
            Dock dock = visible.get(i); Item item = dock.item;
            if (horizontal(dock.edge)) {
                float gap = i + 1 < visible.size ? gx : 0;
                dock.assignedWidth = thickness(item.preferredWidth, item.minimumWidth, remainingWidth - dock.remainingMinWidth - gap);
                remainingWidth = Math.max(0, remainingWidth - dock.assignedWidth - gap);
            } else dock.assignedWidth = crossSize(remainingWidth, item.preferredWidth, item.minimumWidth, item.maximumWidth, dock.fill);
            setWidth(item, dock.assignedWidth);
            // A Table/UiPanel assigns its wrapping descendants' actual widths
            // during validation. Settle that subtree before reading its height,
            // including the very first preferred-size query after a resize.
            if (item.actor instanceof Layout) ((Layout)item.actor).validate();
            readHeight(item);
        }
        natural = minimum = 0;
        for (int i = visible.size - 1; i >= 0; i--) {
            Dock dock = visible.get(i); Item item = dock.item; dock.remainingMinHeight = minimum;
            if (vertical(dock.edge)) {
                float gap = i + 1 < visible.size ? gy : 0;
                natural = finite((double)item.preferredHeight + gap + natural); minimum = finite((double)item.minimumHeight + gap + minimum);
            } else { natural = Math.max(natural, item.preferredHeight); minimum = Math.max(minimum, item.minimumHeight); }
        }
        prefHeight = finite((double)natural + py); minHeight = finite((double)minimum + py);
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
        beginLayout(); measure();
        float x = leftPadding(), y = bottomPadding(), width = Math.max(0, getWidth() - x - rightPadding()), height = Math.max(0, getHeight() - y - topPadding());
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        for (int i = 0; i < visible.size; i++) {
            Dock dock = visible.get(i); Item item = dock.item; float cellX = x, cellY = y, cellWidth = width, cellHeight = height;
            if (horizontal(dock.edge)) {
                cellWidth = dock.assignedWidth;
                if (dock.edge == Edge.RIGHT) cellX = x + width - cellWidth;
                float consumed = cellWidth + (i + 1 < visible.size ? gx : 0);
                if (dock.edge == Edge.LEFT) x += consumed;
                width = Math.max(0, width - consumed);
            } else if (vertical(dock.edge)) {
                cellHeight = thickness(item.preferredHeight, item.minimumHeight, height - dock.remainingMinHeight - (i + 1 < visible.size ? gy : 0));
                if (dock.edge == Edge.TOP) cellY = y + height - cellHeight;
                float consumed = cellHeight + (i + 1 < visible.size ? gy : 0);
                if (dock.edge == Edge.BOTTOM) y += consumed;
                height = Math.max(0, height - consumed);
            }
            float childWidth = dock.assignedWidth;
            float childHeight = vertical(dock.edge) ? cellHeight : crossSize(cellHeight, item.preferredHeight, item.minimumHeight, item.maximumHeight, dock.fill);
            float pivotX = (dock.alignment & Align.left) != 0 ? 0 : (dock.alignment & Align.right) != 0 ? 1 : .5f;
            float pivotY = (dock.alignment & Align.bottom) != 0 ? 0 : (dock.alignment & Align.top) != 0 ? 1 : .5f;
            bounds(item, cellX + (cellWidth - childWidth) * pivotX, cellY + (cellHeight - childHeight) * pivotY, childWidth, childHeight);
        }
    }
    private static boolean horizontal(Edge edge) { return edge == Edge.LEFT || edge == Edge.RIGHT; }
    private static boolean vertical(Edge edge) { return edge == Edge.TOP || edge == Edge.BOTTOM; }
    private static float thickness(float preferred, float minimum, float available) { return Math.max(minimum, Math.min(preferred, Math.max(0, available))); }
    private static float crossSize(float available, float preferred, float minimum, float maximum, boolean fill) {
        return clampSize(fill ? available : Math.min(preferred, available), minimum, maximum);
    }
    private static float finite(double value) { return (float)Math.min(Float.MAX_VALUE, Math.max(0, value)); }
    private static void validAlignment(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
    }
}
