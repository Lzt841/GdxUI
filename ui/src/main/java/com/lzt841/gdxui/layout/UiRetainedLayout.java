package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;

/** Shared state tracking for layouts whose measurements survive unchanged frames. */
abstract class UiRetainedLayout extends WidgetGroup {
    protected final UiContext ui;
    protected final Array<Item> items = new Array<Item>();
    private final ObjectMap<Actor, Item> itemByActor = new ObjectMap<Actor, Item>();
    protected boolean measureDirty = true;
    protected float prefWidth, prefHeight, minWidth, minHeight;
    protected float padTop, padRight, padBottom, padLeft;
    private long fontGeneration = Long.MIN_VALUE;
    private float spacingScale = Float.NaN, paddingScale = Float.NaN;
    private float measuredAtWidth = Float.NaN;
    private long measurementCount, layoutCount;

    protected UiRetainedLayout(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false); setTouchable(Touchable.childrenOnly);
    }

    protected static final class Item {
        final Actor actor;
        boolean visible;
        float authoredWidth, authoredHeight, assignedWidth, assignedHeight;
        float minimumWidth, minimumHeight, preferredWidth, preferredHeight, maximumWidth, maximumHeight;
        float grow, mainSize;
        int alignment = com.badlogic.gdx.utils.Align.center;
        boolean fill = true;
        float top, right, bottom, left;
        Item(Actor actor) {
            this.actor = actor; visible = actor.isVisible();
            authoredWidth = assignedWidth = actor.getWidth(); authoredHeight = assignedHeight = actor.getHeight();
        }
    }

    protected final Item item(Actor actor) {
        Item item = itemByActor.get(actor);
        if (item == null || actor.getParent() != this) throw new IllegalArgumentException("Actor is not a child of this layout");
        return item;
    }

    private void rebuildItems() {
        // Mutation-only bookkeeping; retain configuration when actors reorder.
        for (int i = items.size - 1; i >= 0; i--) {
            Item item = items.get(i);
            if (item.actor.getParent() != this) itemByActor.remove(item.actor);
        }
        items.clear();
        for (int i = 0; i < getChildren().size; i++) {
            Actor actor = getChildren().get(i);
            Item item = itemByActor.get(actor);
            if (item == null) { item = new Item(actor); itemByActor.put(actor, item); }
            items.add(item);
        }
    }

    protected final void syncState() {
        boolean changed = false;
        if (items.size != getChildren().size) { rebuildItems(); changed = true; }
        else for (int i = 0; i < items.size; i++) if (items.get(i).actor != getChildren().get(i)) {
            rebuildItems(); changed = true; break;
        }
        long generation = ui.fonts().typographyGeneration();
        float spacing = ui.metrics().getSpacingScale(), padding = ui.metrics().getPaddingScale();
        if (generation != fontGeneration || spacing != spacingScale || padding != paddingScale) {
            fontGeneration = generation; spacingScale = spacing; paddingScale = padding; changed = true;
        }
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); Actor actor = item.actor;
            if (item.visible != actor.isVisible()) { item.visible = actor.isVisible(); changed = true; }
            if (!(actor instanceof Layout)) {
                // Layout writes must not become a raw Actor's new natural size.
                if (actor.getWidth() != item.assignedWidth) {
                    item.authoredWidth = item.assignedWidth = actor.getWidth(); changed = true;
                }
                if (actor.getHeight() != item.assignedHeight) {
                    item.authoredHeight = item.assignedHeight = actor.getHeight(); changed = true;
                }
            }
        }
        if (changed) invalidateHierarchy();
    }

    protected abstract void measure();
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { measure(); return minWidth; }
    @Override public float getMinHeight() { measure(); return minHeight; }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (items != null) {
            // Group notifies once per append. Rebuilding the entire index on
            // each notification makes populating a grid quadratic.
            Array<Actor> children = getChildren();
            if (children.size == items.size + 1 && !itemByActor.containsKey(children.peek())) {
                Actor child = children.peek();
                Item item = new Item(child);
                itemByActor.put(child, item);
                items.add(item);
            } else {
                rebuildItems();
            }
        }
        if (ui != null) ui.requestRendering();
    }
    @Override protected void sizeChanged() {
        super.sizeChanged();
        if (measuredAtWidth != getWidth()) invalidateHierarchy();
    }
    @Override public void validate() { syncState(); super.validate(); }
    @Override public void act(float delta) { syncState(); super.act(delta); }
    @Override public Actor hit(float x, float y, boolean touchable) { validate(); return super.hit(x, y, touchable); }

    protected final void changed() { invalidateHierarchy(); ui.requestRendering(); }
    /** Number of completed child-measurement passes, for retained-layout diagnostics. */
    public final long getMeasurementCount() { return measurementCount; }
    /** Number of layout placement passes, independent of act/draw frame count. */
    public final long getLayoutCount() { return layoutCount; }
    protected final void beginLayout() { layoutCount++; }
    protected final void measured() { measureDirty = false; measuredAtWidth = getWidth(); measurementCount++; }
    protected final void padding(float top, float right, float bottom, float left) {
        nonnegative(top, "Padding"); nonnegative(right, "Padding"); nonnegative(bottom, "Padding"); nonnegative(left, "Padding");
        if (padTop == top && padRight == right && padBottom == bottom && padLeft == left) return;
        padTop = top; padRight = right; padBottom = bottom; padLeft = left; changed();
    }
    protected final float topPadding() { return ui.metrics().padding(padTop); }
    protected final float rightPadding() { return ui.metrics().padding(padRight); }
    protected final float bottomPadding() { return ui.metrics().padding(padBottom); }
    protected final float leftPadding() { return ui.metrics().padding(padLeft); }
    protected static float nonnegative(float value, String name) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException(name + " must be finite and nonnegative");
        return value;
    }
    protected static float positive(float value, String name) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be finite and positive");
        return value;
    }
    protected static float clampSize(float value, float minimum, float maximum) {
        float result = Math.max(minimum, value);
        return maximum > 0 ? Math.min(result, Math.max(minimum, maximum)) : result;
    }
    protected static void readWidth(Item item) {
        if (item.actor instanceof Layout) {
            Layout layout = (Layout)item.actor;
            item.minimumWidth = Math.max(0, layout.getMinWidth());
            item.maximumWidth = Math.max(0, layout.getMaxWidth());
            item.preferredWidth = clampSize(Math.max(0, layout.getPrefWidth()), item.minimumWidth, item.maximumWidth);
        } else {
            item.minimumWidth = item.maximumWidth = 0; item.preferredWidth = Math.max(0, item.authoredWidth);
        }
    }
    protected static void readHeight(Item item) {
        if (item.actor instanceof Layout) {
            Layout layout = (Layout)item.actor;
            item.minimumHeight = Math.max(0, layout.getMinHeight());
            item.maximumHeight = Math.max(0, layout.getMaxHeight());
            item.preferredHeight = clampSize(Math.max(0, layout.getPrefHeight()), item.minimumHeight, item.maximumHeight);
        } else {
            item.minimumHeight = item.maximumHeight = 0; item.preferredHeight = Math.max(0, item.authoredHeight);
        }
    }
    protected static void setWidth(Item item, float width) {
        item.actor.setWidth(width); item.assignedWidth = item.actor.getWidth();
    }
    protected static void bounds(Item item, float x, float y, float width, float height) {
        item.actor.setBounds(x, y, width, height);
        item.assignedWidth = item.actor.getWidth(); item.assignedHeight = item.actor.getHeight();
        if (item.actor instanceof Layout) ((Layout)item.actor).validate();
    }
}
