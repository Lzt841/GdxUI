package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;

/**
 * An action row that becomes a vertical action list when its natural row no
 * longer fits. The original actors and their order/focus are preserved. Any
 * actor is accepted; UiButton is the usual child. Allocations below reported
 * minimums may overflow rather than shrink a child below its minimum size.
 */
public final class UiButtonBar extends UiRetainedLayout {
    public enum Mode { AUTO, HORIZONTAL, VERTICAL }
    private Mode mode = Mode.AUTO;
    private boolean equalWidth, fillStacked = true, stacked, hasAssignedWidth;
    private int alignment = Align.topRight, visibleCount;
    private float gap = 8, measuredWidth = Float.NaN, largestPreferredWidth;
    private float usedRowWidth, rowHeight, rowMinimum, stackHeight, stackMinimum;

    public UiButtonBar(UiContext ui) { super(ui); }
    public UiButtonBar add(Actor actor) { addActor(actor); return this; }
    public UiButtonBar mode(Mode value) {
        if (value == null) throw new IllegalArgumentException("Mode is required");
        if (mode != value) { mode = value; changed(); } return this;
    }
    public Mode getMode() { return mode; }
    public boolean isStacked() { measure(); return stacked; }
    /** Equalizes horizontal cell widths; child maximums may leave space inside a cell. */
    public UiButtonBar equalWidth(boolean value) { if (equalWidth != value) { equalWidth = value; changed(); } return this; }
    public boolean isEqualWidth() { return equalWidth; }
    /** Whether vertical actions fill the available width (subject to each child's maximum). */
    public UiButtonBar fillStacked(boolean value) { if (fillStacked != value) { fillStacked = value; changed(); } return this; }
    public boolean isFillStacked() { return fillStacked; }
    public UiButtonBar align(int value) {
        validAlignment(value); if (alignment != value) { alignment = value; changed(); } return this;
    }
    public int getAlignment() { return alignment; }
    public UiButtonBar gap(float value) { nonnegative(value, "Gap"); if (gap != value) { gap = value; changed(); } return this; }
    public UiButtonBar pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiButtonBar pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    @Override public void addActor(Actor actor) { checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { checkChild(actor); super.addActorAfter(after, actor); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
    }
    private static void validAlignment(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float spacing = ui.metrics().gap(gap), px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalRow = 0, minimumRow = 0, largestMinimum = 0; largestPreferredWidth = 0; visibleCount = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            visibleCount++; readWidth(item); naturalRow += item.preferredWidth; minimumRow += item.minimumWidth;
            largestPreferredWidth = Math.max(largestPreferredWidth, item.preferredWidth); largestMinimum = Math.max(largestMinimum, item.minimumWidth);
        }
        float gaps = Math.max(0, visibleCount - 1) * spacing;
        if (equalWidth) { naturalRow = largestPreferredWidth * visibleCount; minimumRow = largestMinimum * visibleCount; }
        stacked = mode == Mode.VERTICAL || mode == Mode.AUTO && hasAssignedWidth && getWidth() + .001f < naturalRow + gaps + px;
        prefWidth = (mode == Mode.VERTICAL ? largestPreferredWidth : naturalRow + gaps) + px;
        minWidth = (mode == Mode.HORIZONTAL ? minimumRow + gaps : largestMinimum) + px;
        float available = hasAssignedWidth ? Math.max(0, getWidth() - px) : mode == Mode.VERTICAL ? largestPreferredWidth : naturalRow + gaps;
        float capacity = Math.max(0, naturalRow - minimumRow);
        float shrink = capacity == 0 ? 0 : Math.min(1, Math.max(0, (naturalRow + gaps - available) / capacity));
        float equalSlot = visibleCount == 0 ? 0 : Math.max(largestMinimum, Math.min(largestPreferredWidth, Math.max(0, available - gaps) / visibleCount));
        usedRowWidth = gaps; rowHeight = rowMinimum = 0; stackHeight = stackMinimum = gaps;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            if (stacked) {
                float desired = fillStacked ? available : Math.min(available, equalWidth ? largestPreferredWidth : item.preferredWidth);
                item.mainSize = clampSize(desired, item.minimumWidth, item.maximumWidth);
            } else {
                item.mainSize = equalWidth ? equalSlot : item.preferredWidth - (item.preferredWidth - item.minimumWidth) * shrink;
                usedRowWidth += item.mainSize;
            }
            setWidth(item, clampSize(item.mainSize, item.minimumWidth, item.maximumWidth)); readHeight(item);
            rowHeight = Math.max(rowHeight, item.preferredHeight); rowMinimum = Math.max(rowMinimum, item.minimumHeight);
            stackHeight += item.preferredHeight; stackMinimum += item.minimumHeight;
        }
        prefHeight = (stacked ? stackHeight : rowHeight) + py; minHeight = (stacked ? stackMinimum : rowMinimum) + py;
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
        beginLayout(); measure(); if (visibleCount == 0) return;
        float availableWidth = Math.max(0, getWidth() - leftPadding() - rightPadding());
        float availableHeight = Math.max(0, getHeight() - topPadding() - bottomPadding());
        float pivotX = (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f;
        float pivotY = (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f;
        float spacing = ui.metrics().gap(gap);
        if (stacked) {
            float capacity = stackHeight - stackMinimum;
            float shrink = capacity <= 0 ? 0 : Math.min(1, Math.max(0, (stackHeight - availableHeight) / capacity));
            float usedHeight = stackHeight - capacity * shrink;
            float y = bottomPadding() + (availableHeight - usedHeight) * pivotY + usedHeight;
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (!item.visible) continue;
                float height = clampSize(item.preferredHeight - (item.preferredHeight - item.minimumHeight) * shrink, item.minimumHeight, item.maximumHeight);
                float width = clampSize(item.mainSize, item.minimumWidth, item.maximumWidth);
                bounds(item, leftPadding() + (availableWidth - width) * pivotX, y - height, width, height); y -= height + spacing;
            }
        } else {
            float height = Math.max(rowMinimum, Math.min(availableHeight, rowHeight));
            float x = leftPadding() + (availableWidth - usedRowWidth) * pivotX;
            float y = bottomPadding() + (availableHeight - height) * pivotY;
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (!item.visible) continue;
                float width = clampSize(item.mainSize, item.minimumWidth, item.maximumWidth);
                float childHeight = clampSize(height, item.minimumHeight, item.maximumHeight);
                bounds(item, x + (item.mainSize - width) * pivotX, y + (height - childHeight) * pivotY, width, childHeight); x += item.mainSize + spacing;
            }
        }
    }
}
