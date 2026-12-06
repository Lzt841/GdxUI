package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;

/**
 * Places visible children evenly on a circle or arc without transforming them.
 * Zero degrees points right and positive angles rotate counterclockwise. Full
 * circles exclude the repeated endpoint; partial arcs include both endpoints.
 * A single child uses the start angle. Radius zero fits the padded area.
 */
public final class UiRadialLayout extends UiRetainedLayout {
    private float radius, startAngle = 90, sweepAngle = -360, measuredWidth = Float.NaN, actualRadius;
    private int alignment = Align.center, visibleCount;
    private boolean hasAssignedWidth;

    public UiRadialLayout(UiContext ui) { super(ui); }
    public UiRadialLayout add(Actor actor) { addActor(actor); return this; }
    /** Zero selects automatic fitting. Positive radii use the shared spacing multiplier. */
    public UiRadialLayout radius(float value) { nonnegative(value, "Radius"); if (radius != value) { radius = value; changed(); } return this; }
    public float getRadius() { return radius; }
    public float getActualRadius() { validate(); return actualRadius; }
    /** Angles are normalized to [0, 360). */
    public UiRadialLayout startAngle(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Start angle must be finite");
        value %= 360; if (value < 0) value += 360;
        if (startAngle != value) { startAngle = value; changed(); } return this;
    }
    public float getStartAngle() { return startAngle; }
    /** Signed sweep in [-360, 360]. A zero sweep intentionally places children at one point. */
    public UiRadialLayout sweepAngle(float value) {
        if (!Float.isFinite(value) || value < -360 || value > 360) throw new IllegalArgumentException("Sweep angle must be within [-360, 360]");
        if (sweepAngle != value) { sweepAngle = value; changed(); } return this;
    }
    public float getSweepAngle() { return sweepAngle; }
    /** Align.left anchors a child's left edge at its circle point; center is the default. */
    public UiRadialLayout align(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
        if (alignment != value) { alignment = value; changed(); } return this;
    }
    public int getAlignment() { return alignment; }
    public UiRadialLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiRadialLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    /** Returns the current insertion-order angle, or NaN for a hidden child. */
    public float getChildAngle(Actor actor) {
        measure(); item(actor); if (!actor.isVisible()) return Float.NaN;
        int index = 0;
        for (int i = 0; i < items.size; i++) if (items.get(i).visible) { if (items.get(i).actor == actor) return angle(index); index++; }
        return Float.NaN;
    }
    @Override public void addActor(Actor actor) { checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { checkChild(actor); super.addActorAfter(after, actor); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
    }
    private float extentX() { return (alignment & (Align.left | Align.right)) == 0 ? .5f : 1; }
    private float extentY() { return (alignment & (Align.top | Align.bottom)) == 0 ? .5f : 1; }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalWidth = 0, naturalHeight = 0, minimumWidth = 0, minimumHeight = 0; visibleCount = 0;
        float availableWidth = Math.max(0, getWidth() - px) / (2 * extentX());
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            visibleCount++; readWidth(item); naturalWidth = Math.max(naturalWidth, item.preferredWidth); minimumWidth = Math.max(minimumWidth, item.minimumWidth);
            float width = hasAssignedWidth ? Math.min(availableWidth, item.preferredWidth) : item.preferredWidth;
            setWidth(item, clampSize(width, item.minimumWidth, item.maximumWidth)); readHeight(item);
            naturalHeight = Math.max(naturalHeight, item.preferredHeight); minimumHeight = Math.max(minimumHeight, item.minimumHeight);
        }
        float naturalRadius = visibleCount == 0 ? 0 : ui.metrics().gap(radius > 0 ? radius : 48);
        float minimumRadius = visibleCount == 0 || radius == 0 ? 0 : ui.metrics().gap(radius);
        prefWidth = naturalRadius * 2 + naturalWidth * extentX() * 2 + px;
        prefHeight = naturalRadius * 2 + naturalHeight * extentY() * 2 + py;
        minWidth = minimumRadius * 2 + minimumWidth * extentX() * 2 + px;
        minHeight = minimumRadius * 2 + minimumHeight * extentY() * 2 + py;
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
        beginLayout(); measure(); actualRadius = 0; if (visibleCount == 0) return;
        float availableWidth = Math.max(0, getWidth() - leftPadding() - rightPadding());
        float availableHeight = Math.max(0, getHeight() - topPadding() - bottomPadding());
        float maxX = 0, maxY = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            item.mainSize = clampSize(Math.min(availableHeight / (2 * extentY()), item.preferredHeight), item.minimumHeight, item.maximumHeight);
            maxX = Math.max(maxX, item.actor.getWidth() * extentX()); maxY = Math.max(maxY, item.mainSize * extentY());
        }
        actualRadius = radius > 0 ? ui.metrics().gap(radius) : Math.max(0, Math.min(availableWidth * .5f - maxX, availableHeight * .5f - maxY));
        float centerX = leftPadding() + availableWidth * .5f, centerY = bottomPadding() + availableHeight * .5f;
        float pivotX = (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f;
        float pivotY = (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f;
        int index = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            double radians = Math.toRadians(angle(index++)); float width = item.actor.getWidth(), height = item.mainSize;
            bounds(item, centerX + (float)Math.cos(radians) * actualRadius - width * pivotX,
                centerY + (float)Math.sin(radians) * actualRadius - height * pivotY, width, height);
        }
    }
    private float angle(int index) {
        int intervals = Math.abs(sweepAngle) == 360 ? visibleCount : Math.max(1, visibleCount - 1);
        return startAngle + (visibleCount <= 1 ? 0 : sweepAngle * index / intervals);
    }
}
