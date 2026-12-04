package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;

/** A theme-aware loading placeholder for text, avatars and content surfaces. */
public final class UiSkeleton extends Widget {
    public enum Shape { RECTANGLE, CIRCLE, TEXT }

    private final UiContext ui;
    private final Color animatedColor = new Color();
    private Shape shape;
    private float radius = UiTokens.RADIUS_CONTROL;
    private float phase;
    private boolean animated = true;

    public UiSkeleton(UiContext ui) { this(ui, Shape.RECTANGLE); }

    public UiSkeleton(UiContext ui, Shape shape) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.shape = shape == null ? Shape.RECTANGLE : shape;
        setTouchable(Touchable.disabled);
        setSize(getPrefWidth(), getPrefHeight());
    }

    public Shape getShape() { return shape; }

    public UiSkeleton shape(Shape shape) {
        this.shape = shape == null ? Shape.RECTANGLE : shape;
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    /** Changes the rectangle's corner radius. */
    public UiSkeleton radius(float radius) {
        if (Float.isNaN(radius) || Float.isInfinite(radius)) throw new IllegalArgumentException("Radius must be finite");
        this.radius = Math.max(0, radius);
        ui.requestRendering();
        return this;
    }

    /** Enables the subtle theme-colored pulse. Reduced-motion mode keeps it still. */
    public UiSkeleton animated(boolean animated) {
        this.animated = animated;
        ui.requestRendering();
        return this;
    }

    public boolean isAnimated() { return animated; }

    @Override public float getPrefWidth() {
        return shape == Shape.CIRCLE ? 40 : shape == Shape.TEXT ? 200 : 180;
    }

    @Override public float getPrefHeight() {
        return shape == Shape.CIRCLE ? 40 : shape == Shape.TEXT ? 44 : 18;
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (!animated || ui.isReducedMotion() || getStage() == null) return;
        for (com.badlogic.gdx.scenes.scene2d.Actor actor = this; actor != null; actor = actor.getParent())
            if (!actor.isVisible()) return;
        phase = (phase + Math.max(0, delta) * 1.5f) % MathUtils.PI2;
        ui.requestRendering();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        Color base = ui.theme().surfaceAlt;
        Color fill = base;
        if (animated && !ui.isReducedMotion()) {
            float pulse = .18f + .16f * (MathUtils.sin(phase) * .5f + .5f);
            fill = animatedColor.set(base).lerp(ui.theme().hover, pulse);
        }

        if (shape == Shape.CIRCLE) {
            float size = Math.min(getWidth(), getHeight());
            float x = getX() + (getWidth() - size) * .5f;
            float y = getY() + (getHeight() - size) * .5f;
            ui.renderer().roundRect(batch, x, y, size, size, size * .5f, fill, alpha);
        } else if (shape == Shape.TEXT) {
            drawTextLines(batch, fill, alpha);
        } else {
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(),
                Math.min(radius, Math.min(getWidth(), getHeight()) * .5f), fill, alpha);
        }
    }

    private void drawTextLines(Batch batch, Color fill, float alpha) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float lineHeight = Math.min(9, Math.max(4, getHeight() / 5.4f));
        float gap = Math.min(7, Math.max(3, (getHeight() - lineHeight * 3) / 2));
        float step = lineHeight + gap;
        int count = Math.max(1, Math.min(5, (int) ((getHeight() + gap) / step)));
        for (int i = 0; i < count; i++) {
            float width = i == count - 1 ? getWidth() * .67f : getWidth();
            float y = getY() + getHeight() - lineHeight - i * step;
            ui.renderer().roundRect(batch, getX(), y, width, lineHeight,
                lineHeight * .5f, fill, alpha);
        }
    }
}
