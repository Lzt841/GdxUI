package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;

/**
 * Normalized rectangle anchors, signed edge offsets and an Align pivot for each native child.
 * Stretched axes may shrink to zero, overriding child minimum sizes; point axes retain their
 * natural preferred size and may overflow the parent. Positive child maximums always apply.
 */
public final class UiAnchorLayout extends UiRetainedLayout {
    private static final class Anchor {
        float left = .5f, bottom = .5f, right = .5f, top = .5f;
        float offsetLeft, offsetBottom, offsetRight, offsetTop;
        int alignment = Align.center;
    }
    private final ObjectMap<Actor, Anchor> anchors = new ObjectMap<Actor, Anchor>();
    private float measuredWidth = Float.NaN;
    private boolean hasAssignedWidth;

    public UiAnchorLayout(UiContext ui) { super(ui); }
    /** Adds a naturally sized child at the center point, with a centered pivot. */
    public UiAnchorLayout add(Actor actor) { addActor(actor); return this; }
    public UiAnchorLayout add(Actor actor, float left, float bottom, float right, float top) {
        validAnchors(left, bottom, right, top); addActor(actor); return anchors(actor, left, bottom, right, top);
    }
    /** Coordinates are normalized to the padded area; equal endpoints use natural sizing on that axis. */
    public UiAnchorLayout anchors(Actor actor, float left, float bottom, float right, float top) {
        validAnchors(left, bottom, right, top); item(actor); Anchor value = anchor(actor);
        if (value.left != left || value.bottom != bottom || value.right != right || value.top != top) {
            value.left = left; value.bottom = bottom; value.right = right; value.top = top; changed();
        }
        return this;
    }
    /** Signed endpoint offsets: positive moves right/up; negative right/top values inset those edges. */
    public UiAnchorLayout offsets(Actor actor, float left, float bottom, float right, float top) {
        finite(left); finite(bottom); finite(right); finite(top); item(actor); Anchor value = anchor(actor);
        if (value.offsetLeft != left || value.offsetBottom != bottom || value.offsetRight != right || value.offsetTop != top) {
            value.offsetLeft = left; value.offsetBottom = bottom; value.offsetRight = right; value.offsetTop = top; changed();
        }
        return this;
    }
    /** Translates all four endpoints equally, without changing their extent. */
    public UiAnchorLayout offset(Actor actor, float x, float y) { return offsets(actor, x, y, x, y); }
    public UiAnchorLayout align(Actor actor, int alignment) {
        validAlignment(alignment); item(actor); Anchor value = anchor(actor);
        if (value.alignment != alignment) { value.alignment = alignment; changed(); } return this;
    }
    public UiAnchorLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiAnchorLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    @Override public void addActor(Actor actor) { checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { checkChild(actor); super.addActorAfter(after, actor); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A layout cannot contain null, itself or an ancestor");
    }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (anchors != null) {
            ObjectMap.Keys<Actor> keys = anchors.keys();
            while (keys.hasNext) if (keys.next().getParent() != this) keys.remove();
        }
    }
    private Anchor anchor(Actor actor) {
        Anchor value = anchors.get(actor);
        if (value == null) { value = new Anchor(); anchors.put(actor, value); } return value;
    }
    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float naturalWidth = 0, minimumWidth = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Anchor a = anchor(item.actor); readWidth(item); item.preferredWidth = capped(item.preferredWidth, item.maximumWidth);
            float left = scaled(a.offsetLeft), right = scaled(a.offsetRight);
            naturalWidth = Math.max(naturalWidth, naturalExtent(item.preferredWidth, a.right - a.left, left, right));
            if (a.left == a.right) minimumWidth = Math.max(minimumWidth, item.preferredWidth);
        }
        prefWidth = safeSum(naturalWidth, px); minWidth = safeSum(minimumWidth, px);
        float width = Math.max(0, (hasAssignedWidth ? getWidth() : prefWidth) - px);
        float naturalHeight = 0, minimumHeight = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Anchor a = anchor(item.actor);
            float spanWidth = Math.max(0, safe((double)(a.right - a.left) * width + scaled(a.offsetRight) - scaled(a.offsetLeft)));
            float childWidth = a.left == a.right ? item.preferredWidth : capped(spanWidth, item.maximumWidth);
            item.mainSize = childWidth; setWidth(item, childWidth); readHeight(item);
            item.preferredHeight = capped(item.preferredHeight, item.maximumHeight);
            float bottom = scaled(a.offsetBottom), top = scaled(a.offsetTop);
            naturalHeight = Math.max(naturalHeight, naturalExtent(item.preferredHeight, a.top - a.bottom, bottom, top));
            if (a.bottom == a.top) minimumHeight = Math.max(minimumHeight, item.preferredHeight);
        }
        prefHeight = safeSum(naturalHeight, py); minHeight = safeSum(minimumHeight, py);
        measuredWidth = getWidth(); measured();
    }
    @Override protected void sizeChanged() {
        boolean dirty = measureDirty, widthChanged = measuredWidth != getWidth();
        super.sizeChanged(); if (!dirty && !widthChanged) measureDirty = false;
    }
    @Override public void setWidth(float value) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setWidth(value); if (first) invalidateHierarchy(); }
    @Override public void setSize(float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setSize(width, height); if (first) invalidateHierarchy(); }
    @Override public void setBounds(float x, float y, float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setBounds(x, y, width, height); if (first) invalidateHierarchy(); }
    @Override public void layout() {
        // A validate before the first assigned bounds still lays out the actual zero-width container.
        if (!hasAssignedWidth) { hasAssignedWidth = true; measureDirty = true; }
        beginLayout(); measure();
        float width = Math.max(0, getWidth() - leftPadding() - rightPadding());
        float height = Math.max(0, getHeight() - topPadding() - bottomPadding());
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Anchor a = anchor(item.actor); float pivotX = pivotX(a.alignment), pivotY = pivotY(a.alignment);
            float left = safe((double)a.left * width + scaled(a.offsetLeft));
            float right = safe((double)a.right * width + scaled(a.offsetRight));
            float bottom = safe((double)a.bottom * height + scaled(a.offsetBottom));
            float top = safe((double)a.top * height + scaled(a.offsetTop));
            // Reuse the width used to measure wrapped height, avoiding float-order differences at line breaks.
            float childWidth = item.mainSize;
            float childHeight = a.bottom == a.top ? item.preferredHeight : capped(Math.max(0, safe((double)top - bottom)), item.maximumHeight);
            float x = safe((double)leftPadding() + left + ((double)right - left - childWidth) * pivotX);
            float y = safe((double)bottomPadding() + bottom + ((double)top - bottom - childHeight) * pivotY);
            bounds(item, x, y, childWidth, childHeight);
        }
    }
    private float scaled(float value) { return safe((double)value * ui.metrics().getPaddingScale() * ui.metrics().getSpacingScale()); }
    private static float naturalExtent(float preferred, float span, float start, float end) {
        return Math.max(0, safe(span > 0 ? ((double)preferred - end + start) / span : preferred));
    }
    private static float capped(float value, float maximum) { return maximum > 0 ? Math.min(value, maximum) : value; }
    private static float safeSum(float a, float b) { return safe((double)a + b); }
    private static float safe(double value) { return (float)Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value)); }
    private static float pivotX(int alignment) { return (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f; }
    private static float pivotY(int alignment) { return (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f; }
    private static void validAnchors(float left, float bottom, float right, float top) {
        if (!Float.isFinite(left) || !Float.isFinite(bottom) || !Float.isFinite(right) || !Float.isFinite(top)
            || left < 0 || bottom < 0 || right > 1 || top > 1 || left > right || bottom > top)
            throw new IllegalArgumentException("Anchors must be ordered normalized coordinates: left, bottom, right, top");
    }
    private static void finite(float value) { if (!Float.isFinite(value)) throw new IllegalArgumentException("Offsets must be finite"); }
    private static void validAlignment(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
    }
}
