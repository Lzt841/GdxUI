package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;

/** A single horizontal or vertical flex line with weighted growth and minimum-size-aware shrinkage. */
public final class UiFlexLayout extends UiRetainedLayout {
    public enum Direction { HORIZONTAL, VERTICAL }
    public enum Align { START, CENTER, END, STRETCH }
    private Direction direction = Direction.HORIZONTAL;
    private Align align = Align.STRETCH;
    private float gap = 8;
    private int visibleCount;

    public UiFlexLayout(UiContext ui) { super(ui); }
    public UiFlexLayout(UiContext ui, Direction direction) { this(ui); direction(direction); }
    public UiFlexLayout direction(Direction value) {
        if (value == null) throw new IllegalArgumentException("Direction is required");
        if (direction != value) { direction = value; changed(); }
        return this;
    }
    public Direction getDirection() { return direction; }
    public UiFlexLayout horizontal() { return direction(Direction.HORIZONTAL); }
    public UiFlexLayout vertical() { return direction(Direction.VERTICAL); }
    /** Cross-axis START means top in a horizontal line and left in a vertical line. */
    public UiFlexLayout align(Align value) {
        if (value == null) throw new IllegalArgumentException("Alignment is required");
        if (align != value) { align = value; changed(); }
        return this;
    }
    public Align getAlignment() { return align; }
    public UiFlexLayout gap(float value) {
        nonnegative(value, "Gap"); if (gap != value) { gap = value; changed(); } return this;
    }
    public UiFlexLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding follows top, right, bottom, left order and uses the shared spacing metrics. */
    public UiFlexLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    public UiFlexLayout add(Actor actor) { return add(actor, 0); }
    public UiFlexLayout add(Actor actor, float grow) {
        nonnegative(grow, "Grow weight");
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        addActor(actor); return grow(actor, grow);
    }
    /** Shares only surplus main-axis space. Maximum child sizes return their unused share to peers. */
    public UiFlexLayout grow(Actor actor, float value) {
        nonnegative(value, "Grow weight"); Item item = item(actor);
        if (item.grow != value) { item.grow = value; changed(); } return this;
    }
    public float getGrow(Actor actor) { return item(actor).grow; }

    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        boolean horizontal = direction == Direction.HORIZONTAL;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float mainPreferred = 0, mainMinimum = 0, crossPreferred = 0, crossMinimum = 0;
        float availableCross = Math.max(0, getWidth() - px);
        visibleCount = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            visibleCount++; readWidth(item);
            if (!horizontal) {
                crossPreferred = Math.max(crossPreferred, item.preferredWidth);
                crossMinimum = Math.max(crossMinimum, item.minimumWidth);
                float width = getWidth() <= 0 ? item.preferredWidth : crossSize(availableCross, item.preferredWidth, item.minimumWidth, item.maximumWidth);
                measureHeightAtWidth(item, width);
            }
            mainPreferred += horizontal ? item.preferredWidth : item.preferredHeight;
            mainMinimum += horizontal ? item.minimumWidth : item.minimumHeight;
        }
        float gaps = Math.max(0, visibleCount - 1) * ui.metrics().gap(gap);
        float mainPadding = horizontal ? px : py;
        float available = Math.max(0, (horizontal ? getWidth() : getHeight()) - mainPadding - gaps);
        if ((horizontal ? getWidth() : getHeight()) <= 0) available = mainPreferred;
        distribute(available, mainPreferred, mainMinimum, horizontal);
        if (horizontal) for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            measureHeightAtWidth(item, item.mainSize);
            crossPreferred = Math.max(crossPreferred, item.preferredHeight);
            crossMinimum = Math.max(crossMinimum, item.minimumHeight);
        }
        prefWidth = (horizontal ? mainPreferred + gaps : crossPreferred) + px;
        minWidth = (horizontal ? mainMinimum + gaps : crossMinimum) + px;
        prefHeight = (horizontal ? crossPreferred : mainPreferred + gaps) + py;
        minHeight = (horizontal ? crossMinimum : mainMinimum + gaps) + py;
        measured();
    }

    private void measureHeightAtWidth(Item item, float width) {
        setWidth(item, width);
        // Tables and panels propagate their assigned width to wrapping descendants
        // during validation. Their old preferred height is otherwise one pass late.
        if (item.actor instanceof Layout) ((Layout)item.actor).validate();
        readHeight(item);
    }

    private float crossSize(float available, float preferred, float minimum, float maximum) {
        return clampSize(align == Align.STRETCH ? available : Math.min(available, preferred), minimum, maximum);
    }

    private void distribute(float available, float preferred, float minimum, boolean horizontal) {
        if (available <= preferred) {
            float capacity = preferred - minimum;
            float shrink = capacity <= 0 ? 0 : Math.min(1, Math.max(0, (preferred - available) / capacity));
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (!item.visible) continue;
                float pref = horizontal ? item.preferredWidth : item.preferredHeight;
                float min = horizontal ? item.minimumWidth : item.minimumHeight;
                item.mainSize = Math.max(min, pref - (pref - min) * shrink);
            }
            return;
        }
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (item.visible) item.mainSize = horizontal ? item.preferredWidth : item.preferredHeight;
        }
        float remaining = available - preferred;
        for (int pass = 0; pass <= visibleCount && remaining > .001f; pass++) {
            // Normalize weights before summing so even finite, very large weights cannot overflow.
            float maximumWeight = 0;
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (canGrow(item, horizontal)) maximumWeight = Math.max(maximumWeight, item.grow);
            }
            if (maximumWeight == 0) break;
            float totalWeight = 0;
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (canGrow(item, horizontal)) totalWeight += item.grow / maximumWeight;
            }
            float consumed = 0;
            for (int i = 0; i < items.size; i++) {
                Item item = items.get(i); if (!canGrow(item, horizontal)) continue;
                float maximum = horizontal ? item.maximumWidth : item.maximumHeight;
                float addition = remaining * (item.grow / maximumWeight) / totalWeight;
                if (maximum > 0) addition = Math.min(addition, Math.max(0, Math.max(horizontal ? item.minimumWidth : item.minimumHeight, maximum) - item.mainSize));
                item.mainSize += addition; consumed += addition;
            }
            if (consumed <= .0001f) break;
            remaining = Math.max(0, remaining - consumed);
        }
    }
    private static boolean canGrow(Item item, boolean horizontal) {
        if (!item.visible || item.grow <= 0) return false;
        float maximum = horizontal ? item.maximumWidth : item.maximumHeight;
        return maximum <= 0 || item.mainSize < Math.max(horizontal ? item.minimumWidth : item.minimumHeight, maximum) - .0001f;
    }

    @Override public void layout() {
        beginLayout(); measure(); boolean horizontal = direction == Direction.HORIZONTAL;
        float spacing = ui.metrics().gap(gap), left = leftPadding(), top = getHeight() - topPadding();
        float availableCross = Math.max(0, horizontal ? getHeight() - topPadding() - bottomPadding() : getWidth() - left - rightPadding());
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            float cross = horizontal ? crossSize(availableCross, item.preferredHeight, item.minimumHeight, item.maximumHeight)
                : crossSize(availableCross, item.preferredWidth, item.minimumWidth, item.maximumWidth);
            float unused = Math.max(0, availableCross - cross);
            float offset = align == Align.CENTER ? unused * .5f : align == Align.END ? unused : 0;
            if (horizontal) { bounds(item, left, top - offset - cross, item.mainSize, cross); left += item.mainSize + spacing; }
            else { bounds(item, left + offset, top - item.mainSize, cross, item.mainSize); top -= item.mainSize + spacing; }
        }
    }
}
