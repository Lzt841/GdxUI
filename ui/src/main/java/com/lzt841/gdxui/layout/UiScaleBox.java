package com.lzt841.gdxui.layout;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.widget.UiPasswordField;
import com.lzt841.gdxui.widget.UiSearchField;

/**
 * Scales one retained actor through a private Scene2D transform group. Intended
 * for previews and design canvases; normal text forms should use native layout
 * sizes to avoid resampling bitmap text. Child resources remain caller-owned.
 */
public final class UiScaleBox extends WidgetGroup {
    public enum Mode { FIT, FILL, STRETCH, NONE }
    private final UiContext ui;
    private final Canvas canvas;
    private final Rectangle viewport = new Rectangle();
    private final Vector2 hitPoint = new Vector2();
    private Actor actor;
    private Mode mode = Mode.FIT;
    private int alignment = Align.center;
    private boolean allowUpscale = true, clip = true, fixedSize, measureDirty = true;
    private boolean measuring, placing, placementInvalidation, internal;
    private float designWidth, designHeight, contentWidth, contentHeight, preferredWidth, preferredHeight;
    private float authoredWidth, authoredHeight, assignedWidth, assignedHeight;
    private float padTop, padRight, padBottom, padLeft;
    private float spacingScale = Float.NaN, paddingScale = Float.NaN;
    private long fontGeneration = Long.MIN_VALUE, measurementCount, layoutCount;
    private boolean childVisible;
    private boolean lastEffectiveVisible = true, retiring;

    public UiScaleBox(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(true); setTouchable(Touchable.childrenOnly);
        canvas = new Canvas(); internal = true;
        try { super.addActor(canvas); } finally { internal = false; }
        addCaptureListener(event -> {
            if (!(event instanceof InputEvent) && !(event instanceof FocusListener.FocusEvent)) return false;
            if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
            if (!retiring && allVisible(event.getTarget()) && (event.getStage() == null || event.getStage() == getStage())) return false;
            event.cancel(); return true;
        });
    }
    public UiScaleBox(UiContext ui, Actor actor) { this(ui); setActor(actor); }
    public UiScaleBox actor(Actor value) { setActor(value); return this; }
    public Actor getActor() { syncState(); return actor; }
    /** Replaces the content while keeping the private transform container intact. */
    public void setActor(Actor value) {
        checkChild(value); syncState(); if (actor == value) return;
        if (actor != null) canvas.removeActor(actor);
        actor = value;
        if (value != null) {
            authoredWidth = assignedWidth = value.getWidth(); authoredHeight = assignedHeight = value.getHeight(); childVisible = value.isVisible();
            internal = true; try { canvas.addActor(value); } finally { internal = false; }
        }
        changed();
    }
    public UiScaleBox mode(Mode value) {
        if (value == null) throw new IllegalArgumentException("Scale mode is required");
        if (mode != value) { mode = value; placementChanged(); } return this;
    }
    public Mode getMode() { return mode; }
    /** Fixed unscaled design dimensions. Both dimensions must be finite and positive. */
    public UiScaleBox contentSize(float width, float height) {
        positive(width, "Content width"); positive(height, "Content height");
        if (!fixedSize || designWidth != width || designHeight != height) { fixedSize = true; designWidth = width; designHeight = height; changed(); } return this;
    }
    /** Uses Layout min/preferred/max dimensions, or the authored size of a plain Actor. */
    public UiScaleBox naturalSize() { if (fixedSize) { fixedSize = false; changed(); } return this; }
    public boolean isContentSizeFixed() { return fixedSize; }
    public UiScaleBox allowUpscale(boolean value) { if (allowUpscale != value) { allowUpscale = value; placementChanged(); } return this; }
    public boolean isUpscaleAllowed() { return allowUpscale; }
    public UiScaleBox clip(boolean value) { if (clip != value) { clip = value; ui.requestRendering(); } return this; }
    public boolean isClip() { return clip; }
    public UiScaleBox align(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0 || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
        if (alignment != value) { alignment = value; placementChanged(); } return this;
    }
    public int getAlignment() { return alignment; }
    public UiScaleBox pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left, scaled through the shared padding metrics. */
    public UiScaleBox pad(float top, float right, float bottom, float left) {
        nonnegative(top, "Padding"); nonnegative(right, "Padding"); nonnegative(bottom, "Padding"); nonnegative(left, "Padding");
        if (padTop != top || padRight != right || padBottom != bottom || padLeft != left) {
            padTop = top; padRight = right; padBottom = bottom; padLeft = left; changed();
        }
        return this;
    }
    public float getContentWidth() { measure(); return contentWidth; }
    public float getContentHeight() { measure(); return contentHeight; }
    public float getContentScaleX() { validate(); return canvas.getScaleX(); }
    public float getContentScaleY() { validate(); return canvas.getScaleY(); }
    /** Padded, unscaled viewport in this actor's local coordinates. */
    public Rectangle getViewportBounds(Rectangle out) {
        if (out == null) throw new IllegalArgumentException("Output rectangle is required"); validate(); return out.set(viewport);
    }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }

    private void checkChild(Actor value) {
        if (value == this || value == canvas || value != null && isDescendantOf(value)) throw new IllegalArgumentException("A scale box cannot contain itself, its internal container or an ancestor");
    }
    @Override public void addActor(Actor value) {
        if (internal) { super.addActor(value); return; }
        if (value == null) throw new IllegalArgumentException("Actor is required"); checkChild(value); syncState();
        if (actor == value) return;
        if (actor != null) throw new IllegalStateException("UiScaleBox has one content actor; use setActor to replace it");
        setActor(value);
    }
    @Override public void addActorAt(int index, Actor value) {
        if (internal) { super.addActorAt(index, value); return; }
        if (index != 0) throw new IndexOutOfBoundsException("A single-content scale box accepts only index zero"); addActor(value);
    }
    @Override public void addActorBefore(Actor before, Actor value) {
        checkChild(value); throw new IllegalStateException("Use setActor to replace the single content actor");
    }
    @Override public void addActorAfter(Actor after, Actor value) {
        checkChild(value); throw new IllegalStateException("Use setActor to replace the single content actor");
    }
    @Override public boolean removeActor(Actor value) { return removeActor(value, true); }
    @Override public boolean removeActor(Actor value, boolean unfocus) {
        if (internal) return super.removeActor(value, unfocus);
        if (value == canvas) throw new UnsupportedOperationException("The private scale container cannot be removed");
        if (value == null || value != actor) return false;
        return canvas.removeActor(value, unfocus);
    }
    @Override public Actor removeActorAt(int index, boolean unfocus) {
        if (internal) return super.removeActorAt(index, unfocus);
        if (index != 0 || getActor() == null) throw new IndexOutOfBoundsException("No content at index " + index);
        Actor previous = actor; removeActor(previous, unfocus); return previous;
    }
    @Override public void clearChildren() { clearChildren(true); }
    @Override public void clearChildren(boolean unfocus) {
        if (internal) { super.clearChildren(unfocus); return; }
        if (actor != null) canvas.removeActor(actor, unfocus);
    }
    private void syncState() {
        if (canvas == null || measuring) return;
        boolean dirty = false;
        if (actor != null && actor.getParent() != canvas) { actor = null; dirty = true; }
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale(), padding = ui.metrics().getPaddingScale();
        if (generation != fontGeneration || spacingScale != spacing || paddingScale != padding) {
            fontGeneration = generation; spacingScale = spacing; paddingScale = padding; dirty = true;
        }
        if (actor != null) {
            if (childVisible != actor.isVisible()) { childVisible = actor.isVisible(); dirty = true; }
            if (!placing && fixedSize && childVisible && (actor.getWidth() != contentWidth || actor.getHeight() != contentHeight)) placementChanged();
            if (!(actor instanceof Layout)) {
                if (actor.getWidth() != assignedWidth) { authoredWidth = assignedWidth = actor.getWidth(); if (!fixedSize) dirty = true; }
                if (actor.getHeight() != assignedHeight) { authoredHeight = assignedHeight = actor.getHeight(); if (!fixedSize) dirty = true; }
            }
        }
        boolean visible = allVisible(this) && (actor == null || actor.isVisible());
        if (lastEffectiveVisible != visible) { lastEffectiveVisible = visible; if (!visible) retireInput(); }
        if (dirty) changed();
    }
    private static boolean allVisible(Actor actor) {
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false; return true;
    }
    private static boolean inside(Actor child, Actor parent) { return child != null && (child == parent || child.isDescendantOf(parent)); }
    private void retireInput() {
        if (retiring || actor == null) return; retiring = true;
        try {
            Stage stage = getStage();
            if (stage != null) {
                cancelTouches(stage, actor);
                if (inside(stage.getKeyboardFocus(), actor)) stage.setKeyboardFocus(null);
                if (inside(stage.getScrollFocus(), actor)) stage.setScrollFocus(null);
            }
            resetControls(actor); closeNativeInput(actor);
        } finally { retiring = false; }
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        stage.cancelTouchFocus(actor); if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) cancelTouches(stage, child);
    }
    private void resetControls(Actor current) {
        if (current instanceof UiControl || current instanceof UiPasswordField || current instanceof UiSearchField) {
            boolean visible = current.isVisible(); try { current.setVisible(false); } finally { if (visible) current.setVisible(true); }
        }
        if (current instanceof Group) for (Actor child : ((Group)current).getChildren()) resetControls(child);
    }
    private void closeNativeInput(Actor current) {
        UiTextInputAdapter adapter = ui.textInputAdapter(); if (adapter == null) return;
        if (adapter.isOpenFor(current)) { adapter.close(false); return; }
        if (current instanceof Group) for (Actor child : ((Group)current).getChildren()) closeNativeInput(child);
    }
    @Override public void setVisible(boolean visible) {
        if (isVisible() == visible) return; super.setVisible(visible);
        if (ui != null) { lastEffectiveVisible = allVisible(this); if (!visible) retireInput(); ui.requestRendering(); }
    }
    @Override protected void setStage(Stage stage) {
        if (getStage() != stage && ui != null) retireInput(); super.setStage(stage);
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void placementChanged() {
        placementInvalidation = true;
        try { super.invalidate(); } finally { placementInvalidation = false; }
        ui.requestRendering();
    }
    private void childInvalidated() {
        if (measuring || placing || ui == null) return;
        if (!fixedSize) changed(); else { placementChanged(); }
    }
    @Override public void invalidate() {
        super.invalidate(); if (!placementInvalidation && !measuring && !placing) measureDirty = true;
    }
    @Override protected void sizeChanged() {
        placementInvalidation = true;
        try { super.sizeChanged(); } finally { placementInvalidation = false; }
    }
    private float left() { return ui.metrics().padding(padLeft); }
    private float right() { return ui.metrics().padding(padRight); }
    private float top() { return ui.metrics().padding(padTop); }
    private float bottom() { return ui.metrics().padding(padBottom); }
    private void measure() {
        syncState(); if (!measureDirty) return;
        measuring = true;
        try {
            contentWidth = contentHeight = 0;
            if (actor != null && childVisible) {
                if (fixedSize) { contentWidth = designWidth; contentHeight = designHeight; }
                else if (actor instanceof Layout) {
                    Layout layout = (Layout)actor;
                    contentWidth = limited(layout.getPrefWidth(), layout.getMinWidth(), layout.getMaxWidth());
                    actor.setWidth(contentWidth); assignedWidth = actor.getWidth(); layout.validate();
                    contentHeight = limited(layout.getPrefHeight(), layout.getMinHeight(), layout.getMaxHeight());
                } else { contentWidth = authoredWidth; contentHeight = authoredHeight; }
                size(contentWidth); size(contentHeight);
            }
            preferredWidth = sum(contentWidth, left(), right()); preferredHeight = sum(contentHeight, top(), bottom());
            measureDirty = false; measurementCount++;
        } finally { measuring = false; }
    }
    @Override public float getPrefWidth() { measure(); return preferredWidth; }
    @Override public float getPrefHeight() { measure(); return preferredHeight; }
    @Override public float getMinWidth() { syncState(); return sum(0, left(), right()); }
    @Override public float getMinHeight() { syncState(); return sum(0, top(), bottom()); }
    @Override public void validate() {
        syncState(); super.validate();
        if (actor instanceof Layout && childVisible) ((Layout)actor).validate();
    }
    @Override public void act(float delta) { syncState(); super.act(delta); }
    @Override public void layout() {
        placing = true;
        try {
            measure(); layoutCount++;
            float width = Math.max(0, getWidth()), height = Math.max(0, getHeight());
            float x = Math.min(width, left()), y = Math.min(height, bottom());
            float availableWidth = Math.max(0, width - x - right()), availableHeight = Math.max(0, height - y - top());
            viewport.set(x, y, availableWidth, availableHeight);
            float sx = 1, sy = 1;
            if (contentWidth <= 0 || contentHeight <= 0 || availableWidth <= 0 || availableHeight <= 0) sx = sy = 0;
            else if (mode != Mode.NONE) {
                sx = scale(availableWidth / (double)contentWidth); sy = scale(availableHeight / (double)contentHeight);
                if (mode == Mode.FIT) sx = sy = Math.min(sx, sy);
                else if (mode == Mode.FILL) sx = sy = Math.max(sx, sy);
                if (!allowUpscale) { sx = Math.min(1, sx); sy = Math.min(1, sy); }
            }
            float displayedWidth = scale(contentWidth * (double)sx), displayedHeight = scale(contentHeight * (double)sy);
            float px = (alignment & Align.left) != 0 ? 0 : (alignment & Align.right) != 0 ? 1 : .5f;
            float py = (alignment & Align.bottom) != 0 ? 0 : (alignment & Align.top) != 0 ? 1 : .5f;
            canvas.setBounds(x + (availableWidth - displayedWidth) * px, y + (availableHeight - displayedHeight) * py, contentWidth, contentHeight);
            canvas.setOrigin(0, 0); canvas.setScale(sx, sy);
            if (actor != null && childVisible) {
                actor.setBounds(0, 0, contentWidth, contentHeight); assignedWidth = actor.getWidth(); assignedHeight = actor.getHeight();
                if (actor instanceof Layout) ((Layout)actor).validate();
            }
        } finally { placing = false; }
    }
    @Override public Actor hit(float x, float y, boolean touchable) {
        if (touchable && getTouchable() == Touchable.disabled || !isVisible()) return null;
        validate();
        if (x < viewport.x || y < viewport.y || x >= viewport.x + viewport.width || y >= viewport.y + viewport.height
            || canvas.getScaleX() <= 0 || canvas.getScaleY() <= 0) return null;
        canvas.parentToLocalCoordinates(hitPoint.set(x, y)); return canvas.hit(hitPoint.x, hitPoint.y, touchable);
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate(); applyTransform(batch, computeTransform());
        try {
            if (!clip) drawChildren(batch, parentAlpha);
            else if (viewport.width > 0 && viewport.height > 0) {
                batch.flush();
                if (clipBegin(viewport.x, viewport.y, viewport.width, viewport.height)) {
                    try { drawChildren(batch, parentAlpha); }
                    finally { try { batch.flush(); } finally { clipEnd(); } }
                }
            }
        } finally { resetTransform(batch); }
    }
    private static float limited(float preferred, float minimum, float maximum) {
        size(preferred); size(minimum); size(maximum);
        float result = Math.max(preferred, minimum); return maximum > 0 ? Math.min(result, Math.max(minimum, maximum)) : result;
    }
    private static void size(float value) { if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Content layout dimensions must be finite and nonnegative"); }
    private static void positive(float value, String name) { if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be finite and positive"); }
    private static void nonnegative(float value, String name) { if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException(name + " must be finite and nonnegative"); }
    private static float scale(double value) { return (float)Math.min(Float.MAX_VALUE / 16d, Math.max(0, value)); }
    private static float sum(float first, float second, float third) { return (float)Math.min(Float.MAX_VALUE / 16d, (double)first + second + third); }
    private final class Canvas extends WidgetGroup {
        Canvas() { setTransform(true); setTouchable(Touchable.childrenOnly); }
        @Override public void invalidateHierarchy() { super.invalidate(); childInvalidated(); }
        @Override protected void childrenChanged() {
            super.childrenChanged();
            if (!internal && actor != null && actor.getParent() != this) { actor = null; changed(); }
        }
    }
}
