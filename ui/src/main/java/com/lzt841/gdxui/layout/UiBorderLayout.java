package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;

/** Five-region application layout. Edge regions reserve their natural size before the center grows. */
public final class UiBorderLayout extends UiRetainedLayout {
    public enum Region { TOP, RIGHT, BOTTOM, LEFT, CENTER }
    private final Actor[] regions = new Actor[Region.values().length];
    private Region adding;
    private float horizontalGap = 8, verticalGap = 8;

    public UiBorderLayout(UiContext ui) { super(ui); }
    public UiBorderLayout top(Actor actor) { return set(Region.TOP, actor); }
    public UiBorderLayout right(Actor actor) { return set(Region.RIGHT, actor); }
    public UiBorderLayout bottom(Actor actor) { return set(Region.BOTTOM, actor); }
    public UiBorderLayout left(Actor actor) { return set(Region.LEFT, actor); }
    public UiBorderLayout center(Actor actor) { return set(Region.CENTER, actor); }
    public Actor get(Region region) {
        if (region == null) throw new IllegalArgumentException("Region is required");
        Actor actor = regions[region.ordinal()];
        return actor != null && actor.getParent() == this ? actor : null;
    }
    /** Replaces one region; null clears it. Moving an existing child clears its old region. */
    public UiBorderLayout set(Region region, Actor actor) {
        if (region == null) throw new IllegalArgumentException("Region is required");
        if (actor == this || actor != null && isDescendantOf(actor)) throw new IllegalArgumentException("A layout cannot contain itself or an ancestor");
        Actor previous = get(region);
        if (previous == actor) return this;
        if (previous != null) previous.remove();
        if (actor != null) {
            for (int i = 0; i < regions.length; i++) if (regions[i] == actor) regions[i] = null;
            regions[region.ordinal()] = actor;
            adding = region;
            try { super.addActor(actor); } finally { adding = null; }
        }
        changed(); return this;
    }
    public UiBorderLayout gap(float value) { return gap(value, value); }
    public UiBorderLayout gap(float horizontal, float vertical) {
        nonnegative(horizontal, "Gap"); nonnegative(vertical, "Gap");
        if (horizontalGap != horizontal || verticalGap != vertical) { horizontalGap = horizontal; verticalGap = vertical; changed(); }
        return this;
    }
    public UiBorderLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiBorderLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }

    private void nativeAddition(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid child is required");
        if (adding != null) return;
        for (Actor existing : regions) if (existing == actor && actor.getParent() == this) return;
        Actor center = get(Region.CENTER);
        if (center != null) throw new IllegalStateException("Native additions use CENTER; use set(region, actor) to replace a region");
        regions[Region.CENTER.ordinal()] = actor;
    }
    @Override public void addActor(Actor actor) { nativeAddition(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { nativeAddition(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { nativeAddition(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { nativeAddition(actor); super.addActorAfter(after, actor); }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (regions != null) for (int i = 0; i < regions.length; i++)
            if (regions[i] != null && regions[i].getParent() != this) regions[i] = null;
    }
    private Item visible(Region region) { Actor actor = get(region); return actor == null || !actor.isVisible() ? null : item(actor); }
    private int middleCount() { return (visible(Region.LEFT) == null ? 0 : 1) + (visible(Region.CENTER) == null ? 0 : 1) + (visible(Region.RIGHT) == null ? 0 : 1); }
    private static float prefW(Item item) { return item == null ? 0 : item.preferredWidth; }
    private static float minW(Item item) { return item == null ? 0 : item.minimumWidth; }
    private static float prefH(Item item) { return item == null ? 0 : item.preferredHeight; }
    private static float minH(Item item) { return item == null ? 0 : item.minimumHeight; }
    private static float shrink(float preferred, float minimum, float totalPreferred, float totalMinimum, float available) {
        float capacity = totalPreferred - totalMinimum;
        return capacity <= 0 ? minimum : preferred - (preferred - minimum) * Math.min(1, Math.max(0, (totalPreferred - available) / capacity));
    }
    private void middleWidths(float available, Item left, Item center, Item right) {
        float edgesPref = prefW(left) + prefW(right), edgesMin = minW(left) + minW(right);
        float edgesAvailable = Math.max(0, available - minW(center));
        if (left != null) left.mainSize = shrink(left.preferredWidth, left.minimumWidth, edgesPref, edgesMin, edgesAvailable);
        if (right != null) right.mainSize = shrink(right.preferredWidth, right.minimumWidth, edgesPref, edgesMin, edgesAvailable);
        if (center != null) center.mainSize = clampSize(Math.max(0, available - (left == null ? 0 : left.mainSize) - (right == null ? 0 : right.mainSize)), center.minimumWidth, center.maximumWidth);
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        Item top = visible(Region.TOP), bottom = visible(Region.BOTTOM), left = visible(Region.LEFT), center = visible(Region.CENTER), right = visible(Region.RIGHT);
        for (int i = 0; i < items.size; i++) if (items.get(i).visible) readWidth(items.get(i));
        int middleCount = middleCount();
        float gx = Math.max(0, middleCount - 1) * ui.metrics().gap(horizontalGap);
        int verticalCount = (top == null ? 0 : 1) + (bottom == null ? 0 : 1) + (middleCount == 0 ? 0 : 1);
        float gy = Math.max(0, verticalCount - 1) * ui.metrics().gap(verticalGap);
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalMiddle = prefW(left) + prefW(center) + prefW(right) + gx;
        prefWidth = Math.max(naturalMiddle, Math.max(prefW(top), prefW(bottom))) + px;
        minWidth = Math.max(minW(left) + minW(center) + minW(right) + gx, Math.max(minW(top), minW(bottom))) + px;
        float width = Math.max(0, (getWidth() > 0 ? getWidth() : prefWidth) - px);
        middleWidths(Math.max(0, width - gx), left, center, right);
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            float childWidth = item == top || item == bottom ? clampSize(width, item.minimumWidth, item.maximumWidth) : item.mainSize;
            setWidth(item, childWidth); readHeight(item);
        }
        prefHeight = prefH(top) + prefH(bottom) + Math.max(prefH(left), Math.max(prefH(center), prefH(right))) + gy + py;
        minHeight = minH(top) + minH(bottom) + Math.max(minH(left), Math.max(minH(center), minH(right))) + gy + py;
        measured();
    }
    @Override public void layout() {
        beginLayout(); measure();
        Item top = visible(Region.TOP), bottom = visible(Region.BOTTOM), left = visible(Region.LEFT), center = visible(Region.CENTER), right = visible(Region.RIGHT);
        int middleCount = middleCount();
        float gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float x = leftPadding(), y = bottomPadding(), width = Math.max(0, getWidth() - x - rightPadding());
        int verticalCount = (top == null ? 0 : 1) + (bottom == null ? 0 : 1) + (middleCount == 0 ? 0 : 1);
        float available = Math.max(0, getHeight() - topPadding() - y - Math.max(0, verticalCount - 1) * gy);
        float edgePref = prefH(top) + prefH(bottom), edgeMin = minH(top) + minH(bottom);
        float middleMin = Math.max(minH(left), Math.max(minH(center), minH(right)));
        float topHeight = top == null ? 0 : shrink(top.preferredHeight, top.minimumHeight, edgePref, edgeMin, Math.max(0, available - middleMin));
        float bottomHeight = bottom == null ? 0 : shrink(bottom.preferredHeight, bottom.minimumHeight, edgePref, edgeMin, Math.max(0, available - middleMin));
        float middleHeight = middleCount == 0 ? 0 : Math.max(middleMin, available - topHeight - bottomHeight);
        if (bottom != null) { place(bottom, x, y, width, bottomHeight); y += bottomHeight + (middleCount > 0 || top != null ? gy : 0); }
        float middleY = y;
        if (middleCount > 0) {
            float middleWidth = Math.max(0, width - Math.max(0, middleCount - 1) * gx);
            middleWidths(middleWidth, left, center, right);
            float rightWidth = right == null ? 0 : right.mainSize;
            if (left != null) { place(left, x, middleY, left.mainSize, middleHeight); x += left.mainSize + (center != null || right != null ? gx : 0); }
            float rightX = Math.max(x + (center == null ? 0 : center.minimumWidth + gx), leftPadding() + width - rightWidth);
            if (right != null) place(right, rightX, middleY, rightWidth, middleHeight);
            if (center != null) {
                float cellWidth = Math.max(center.minimumWidth, (right == null ? leftPadding() + width : rightX - gx) - x);
                place(center, x, middleY, cellWidth, middleHeight);
            }
            y += middleHeight + (top == null ? 0 : gy);
        }
        if (top != null) place(top, leftPadding(), Math.max(y, getHeight() - topPadding() - topHeight), width, topHeight);
    }
    private static void place(Item item, float x, float y, float availableWidth, float availableHeight) {
        float width = clampSize(availableWidth, item.minimumWidth, item.maximumWidth), height = clampSize(availableHeight, item.minimumHeight, item.maximumHeight);
        bounds(item, x + Math.max(0, availableWidth - width) * .5f, y + Math.max(0, availableHeight - height) * .5f, width, height);
    }
}
