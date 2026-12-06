package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;

/**
 * A single child with explicit outer min/max constraints, optional fill and aligned overflow.
 * Parent allocations below the reported minimum overflow according to alignment. Explicit
 * maximums take priority over a conflicting child minimum, allowing that child to shrink.
 */
public final class UiConstrainedBox extends UiRetainedLayout {
    private float minimumWidth, minimumHeight, maximumWidth, maximumHeight;
    private float measuredWidth = Float.NaN;
    private boolean hasAssignedWidth;
    private boolean fillX = true, fillY = true;
    private int alignment = Align.center;

    public UiConstrainedBox(UiContext ui) { super(ui); }
    public UiConstrainedBox(UiContext ui, Actor actor) { this(ui); setActor(actor); }
    public UiConstrainedBox actor(Actor actor) { setActor(actor); return this; }
    public Actor getActor() { return getChildren().size == 0 ? null : getChildren().first(); }
    public void setActor(Actor actor) {
        if (actor == getActor()) return; checkChild(actor); clearChildren(); if (actor != null) super.addActor(actor); changed();
    }
    public UiConstrainedBox minSize(float width, float height) { return constraints(width, height, maximumWidth, maximumHeight); }
    /** Zero denotes an unbounded maximum. */
    public UiConstrainedBox maxSize(float width, float height) { return constraints(minimumWidth, minimumHeight, width, height); }
    public UiConstrainedBox minWidth(float value) { return minSize(value, minimumHeight); }
    public UiConstrainedBox minHeight(float value) { return minSize(minimumWidth, value); }
    public UiConstrainedBox maxWidth(float value) { return maxSize(value, maximumHeight); }
    public UiConstrainedBox maxHeight(float value) { return maxSize(maximumWidth, value); }
    /** Fixes the outer width; zero clears the explicit width constraint. */
    public UiConstrainedBox width(float value) { return constraints(value, minimumHeight, value, maximumHeight); }
    /** Fixes the outer height; zero clears the explicit height constraint. */
    public UiConstrainedBox height(float value) { return constraints(minimumWidth, value, maximumWidth, value); }
    public UiConstrainedBox fill(boolean value) { return fill(value, value); }
    public UiConstrainedBox fill(boolean horizontal, boolean vertical) {
        if (fillX != horizontal || fillY != vertical) { fillX = horizontal; fillY = vertical; changed(); } return this;
    }
    public boolean isFillX() { return fillX; }
    public boolean isFillY() { return fillY; }
    public UiConstrainedBox align(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
        if (alignment != value) { alignment = value; changed(); } return this;
    }
    public int getAlignment() { return alignment; }
    public UiConstrainedBox pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiConstrainedBox pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    private UiConstrainedBox constraints(float minW, float minH, float maxW, float maxH) {
        nonnegative(minW, "Minimum width"); nonnegative(minH, "Minimum height"); nonnegative(maxW, "Maximum width"); nonnegative(maxH, "Maximum height");
        if (maxW > 0 && minW > maxW || maxH > 0 && minH > maxH) throw new IllegalArgumentException("Minimum must not exceed a bounded maximum");
        if (minimumWidth != minW || minimumHeight != minH || maximumWidth != maxW || maximumHeight != maxH) {
            minimumWidth = minW; minimumHeight = minH; maximumWidth = maxW; maximumHeight = maxH; changed();
        }
        return this;
    }
    @Override public void addActor(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        if (actor == getActor()) return; checkChild(actor);
        if (getActor() != null) throw new IllegalStateException("UiConstrainedBox has one child; use setActor to replace it");
        super.addActor(actor);
    }
    @Override public void addActorAt(int index, Actor actor) {
        if (index != 0) throw new IndexOutOfBoundsException("A single-child layout accepts only index zero"); addActor(actor);
    }
    @Override public void addActorBefore(Actor before, Actor actor) { throw new IllegalStateException("Use setActor to replace the single child"); }
    @Override public void addActorAfter(Actor after, Actor actor) { throw new IllegalStateException("Use setActor to replace the single child"); }
    private void checkChild(Actor actor) {
        if (actor == this || actor != null && isDescendantOf(actor)) throw new IllegalArgumentException("A layout cannot contain itself or an ancestor");
    }
    @Override public float getMaxWidth() { return maximumWidth; }
    @Override public float getMaxHeight() { return maximumHeight; }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        Item child = items.size == 0 || !items.first().visible ? null : items.first();
        if (child != null) readWidth(child);
        minWidth = limited(Math.max(minimumWidth, sum(child == null ? 0 : child.minimumWidth, px)), maximumWidth);
        prefWidth = limited(Math.max(minWidth, sum(child == null ? 0 : child.preferredWidth, px)), maximumWidth);
        if (child != null) {
            float areaWidth = allocation(hasAssignedWidth ? getWidth() : prefWidth, minWidth, maximumWidth);
            float available = Math.max(0, areaWidth - px);
            setWidth(child, childSize(available, child.preferredWidth, child.minimumWidth, child.maximumWidth, fillX)); readHeight(child);
        }
        minHeight = limited(Math.max(minimumHeight, sum(child == null ? 0 : child.minimumHeight, py)), maximumHeight);
        prefHeight = limited(Math.max(minHeight, sum(child == null ? 0 : child.preferredHeight, py)), maximumHeight);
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
        beginLayout(); measure(); if (items.size == 0 || !items.first().visible) return;
        Item child = items.first();
        float width = allocation(getWidth(), minWidth, maximumWidth), height = allocation(getHeight(), minHeight, maximumHeight);
        float innerWidth = Math.max(0, width - leftPadding() - rightPadding()), innerHeight = Math.max(0, height - topPadding() - bottomPadding());
        float childWidth = childSize(innerWidth, child.preferredWidth, child.minimumWidth, child.maximumWidth, fillX);
        float childHeight = childSize(innerHeight, child.preferredHeight, child.minimumHeight, child.maximumHeight, fillY);
        float pivotX = (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f;
        float pivotY = (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f;
        float x = (getWidth() - width) * pivotX + leftPadding() + (innerWidth - childWidth) * pivotX;
        float y = (getHeight() - height) * pivotY + bottomPadding() + (innerHeight - childHeight) * pivotY;
        bounds(child, x, y, childWidth, childHeight);
    }
    private static float childSize(float available, float preferred, float minimum, float maximum, boolean fill) {
        float upper = maximum > 0 ? Math.min(available, maximum) : available;
        return Math.max(Math.min(minimum, upper), Math.min(fill ? available : preferred, upper));
    }
    private static float allocation(float allocated, float minimum, float maximum) { return limited(Math.max(allocated, minimum), maximum); }
    private static float limited(float value, float maximum) { return maximum > 0 ? Math.min(value, maximum) : value; }
    private static float sum(float first, float second) { return (float)Math.min(Float.MAX_VALUE, (double)first + second); }
}
