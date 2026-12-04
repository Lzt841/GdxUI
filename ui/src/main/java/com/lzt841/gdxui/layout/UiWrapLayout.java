package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.lzt841.gdxui.UiContext;

/** Natural-width wrapping rows for actions, chips and mixed-size controls. */
public final class UiWrapLayout extends WidgetGroup {
    public enum Align { START, CENTER, END, SPACE_BETWEEN }
    private final UiContext ui;
    private final Array<Actor> items = new Array<Actor>();
    private final ObjectFloatMap<Actor> authoredWidths = new ObjectFloatMap<Actor>();
    private float horizontalGap = 8, verticalGap = 8, padding, measuredHeight;
    private Align align = Align.START;
    private int rows;

    public UiWrapLayout(UiContext ui) { if (ui == null) throw new IllegalArgumentException("UiContext is required"); this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly); }
    public UiWrapLayout add(Actor actor) { if (actor == null) throw new IllegalArgumentException("Actor is required"); if (!(actor instanceof Layout)) authoredWidths.put(actor, actor.getWidth()); addActor(actor); return this; }
    public UiWrapLayout gap(float value) { return gap(value, value); }
    public UiWrapLayout gap(float horizontal, float vertical) { horizontalGap = spacing(horizontal); verticalGap = spacing(vertical); invalidateHierarchy(); return this; }
    public UiWrapLayout pad(float value) { padding = spacing(value); invalidateHierarchy(); return this; }
    public UiWrapLayout align(Align value) { align = value == null ? Align.START : value; invalidate(); return this; }
    public Align getAlignment() { return align; }
    public int getRowCount() { measure(false); return rows; }
    @Override public boolean removeActor(Actor actor, boolean unfocus) { boolean removed = super.removeActor(actor, unfocus); if (removed) authoredWidths.remove(actor, 0); return removed; }
    @Override public void clearChildren(boolean unfocus) { super.clearChildren(unfocus); authoredWidths.clear(); }

    private float naturalWidth(Actor actor) { if (!(actor instanceof Layout) && !authoredWidths.containsKey(actor)) authoredWidths.put(actor, actor.getWidth()); return Math.max(0, actor instanceof Layout ? ((Layout)actor).getPrefWidth() : authoredWidths.get(actor, 0)); }
    private float row(int start, int end, float used, float rowHeight, float top, float available, float pad, float gap) {
        float extra = Math.max(0, available - used);
        float x = pad + (align == Align.CENTER ? extra * .5f : align == Align.END ? extra : 0);
        float spread = align == Align.SPACE_BETWEEN && end - start > 1 ? extra / (end - start - 1) : 0;
        for (int i = start; i < end; i++) {
            Actor child = items.get(i);
            float height = child instanceof Layout ? Math.max(0, ((Layout)child).getPrefHeight()) : child.getHeight();
            child.setBounds(x, top - rowHeight + (rowHeight - height) * .5f, child.getWidth(), height);
            if (child instanceof Layout) ((Layout)child).validate();
            x += child.getWidth() + gap + spread;
        }
        return rowHeight;
    }
    private float measure(boolean place) {
        items.clear(); for (Actor child : getChildren()) if (child.isVisible()) items.add(child);
        float pad = ui.metrics().padding(padding), gap = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float available = Math.max(0, getWidth() - pad * 2), used = 0, rowHeight = 0, total = pad * 2, top = getHeight() - pad;
        int start = 0; rows = 0;
        for (int i = 0; i < items.size; i++) {
            Actor child = items.get(i); float width = Math.min(available, naturalWidth(child));
            child.setWidth(width);
            if (i > start && used + gap + width > available + .001f) {
                if (place) row(start, i, used, rowHeight, top, available, pad, gap);
                total += rowHeight + (rows++ == 0 ? 0 : gy); top -= rowHeight + gy;
                start = i; used = rowHeight = 0;
            }
            float height = Math.max(0, child instanceof Layout ? ((Layout)child).getPrefHeight() : child.getHeight());
            used += (i == start ? 0 : gap) + width; rowHeight = Math.max(rowHeight, height);
        }
        if (items.size > 0) {
            if (place) row(start, items.size, used, rowHeight, top, available, pad, gap);
            total += rowHeight + (rows++ == 0 ? 0 : gy);
        }
        return total;
    }
    @Override public void layout() { float height = measure(true); if (Math.abs(height - measuredHeight) > .01f) { measuredHeight = height; if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy(); } }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { float width = 0; int count = 0; for (Actor actor : getChildren()) if (actor.isVisible()) { width += naturalWidth(actor); count++; } return width + Math.max(0, count - 1) * ui.metrics().gap(horizontalGap) + ui.metrics().padding(padding) * 2; }
    @Override public float getPrefHeight() { return measure(false); }
    private static float spacing(float value) { if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Spacing must be finite and nonnegative"); return value; }
}
