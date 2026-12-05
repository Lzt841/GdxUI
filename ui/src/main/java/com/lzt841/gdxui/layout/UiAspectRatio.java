package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;

/** Centers one child inside the available padded area while retaining a width / height ratio. */
public final class UiAspectRatio extends UiRetainedLayout {
    private float ratio;

    public UiAspectRatio(UiContext ui, float ratio) { super(ui); this.ratio = positive(ratio, "Aspect ratio"); }
    public UiAspectRatio(UiContext ui, Actor actor, float ratio) { this(ui, ratio); setActor(actor); }
    public UiAspectRatio ratio(float value) {
        positive(value, "Aspect ratio"); if (ratio != value) { ratio = value; changed(); } return this;
    }
    public float getRatio() { return ratio; }
    public UiAspectRatio pad(float value) { return pad(value, value, value, value); }
    public UiAspectRatio pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }
    public Actor getActor() { return getChildren().size == 0 ? null : getChildren().first(); }
    /** Replaces the child, or clears it when null. */
    public void setActor(Actor actor) {
        if (actor == getActor()) return;
        checkChild(actor);
        clearChildren();
        if (actor != null) super.addActor(actor);
        changed();
    }
    public UiAspectRatio actor(Actor actor) { setActor(actor); return this; }
    @Override public void addActor(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        if (actor == getActor()) return;
        checkChild(actor);
        if (getActor() != null) throw new IllegalStateException("UiAspectRatio has one child; use setActor to replace it");
        super.addActor(actor);
    }
    @Override public void addActorAt(int index, Actor actor) {
        if (index != 0) throw new IndexOutOfBoundsException("A single-child layout accepts only index zero");
        addActor(actor);
    }
    @Override public void addActorBefore(Actor before, Actor actor) { throw new IllegalStateException("Use setActor to replace the single child"); }
    @Override public void addActorAfter(Actor after, Actor actor) { throw new IllegalStateException("Use setActor to replace the single child"); }
    private void checkChild(Actor actor) {
        if (actor == this || actor != null && isDescendantOf(actor)) throw new IllegalArgumentException("A layout cannot contain itself or an ancestor");
    }

    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        prefWidth = minWidth = px; prefHeight = minHeight = py;
        if (items.size > 0 && items.first().visible) {
            Item item = items.first(); readWidth(item); readHeight(item);
            double naturalWidth = Math.max(item.preferredWidth, item.preferredHeight * (double)ratio);
            double naturalMinimum = Math.max(item.minimumWidth, item.minimumHeight * (double)ratio);
            minWidth = finite(naturalMinimum + px); minHeight = finite(naturalMinimum / ratio + py);
            prefWidth = finite(naturalWidth + px);
            double heightWidth = getWidth() > 0 ? Math.max(0, getWidth() - px) : naturalWidth;
            prefHeight = Math.max(minHeight, finite(heightWidth / ratio + py));
        }
        measured();
    }

    @Override public void layout() {
        beginLayout(); measure(); if (items.size == 0 || !items.first().visible) return;
        Item item = items.first();
        float left = leftPadding(), bottom = bottomPadding();
        double availableWidth = Math.max(0, getWidth() - left - rightPadding());
        double availableHeight = Math.max(0, getHeight() - bottom - topPadding());
        double limitWidth = item.maximumWidth > 0 ? Math.min(availableWidth, Math.max(item.minimumWidth, item.maximumWidth)) : availableWidth;
        double limitHeight = item.maximumHeight > 0 ? Math.min(availableHeight, Math.max(item.minimumHeight, item.maximumHeight)) : availableHeight;
        float width = (float)Math.min(limitWidth, limitHeight * ratio);
        float height = (float)(width / (double)ratio);
        bounds(item, left + (float)(availableWidth - width) * .5f, bottom + (float)(availableHeight - height) * .5f, width, height);
    }
    private static float finite(double value) { return (float)Math.min(Float.MAX_VALUE, Math.max(0, value)); }
}
