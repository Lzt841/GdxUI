package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiMotion;

/** A determinate progress indicator. Value is clamped to [0, 1]. */
public class UiProgressBar extends Widget {
    private final UiContext ui;
    private float value;
    private float displayedValue;
    private Color fill;
    public UiProgressBar(UiContext ui) { this(ui, 0); }
    public UiProgressBar(UiContext ui, float value) {
        this.ui = ui;
        this.value = clamp(value);
        displayedValue = this.value;
        setTouchable(Touchable.disabled);
        setSize(200, 6);
    }
    public float getValue() { return value; }
    public void setValue(float value) { this.value = clamp(value); ui.requestRendering(); }
    /** Disables value tweening for progress reported at a high frequency. */
    public UiProgressBar animated(boolean animated) {
        this.animated = animated;
        if (!animated) displayedValue = value;
        ui.requestRendering();
        return this;
    }
    private boolean animated = true;
    private static float clamp(float value) { return Float.isNaN(value) ? 0 : Math.max(0, Math.min(1, value)); }
    public UiProgressBar color(Color color) { fill = color; ui.requestRendering(); return this; }
    @Override public float getPrefWidth() { return 200; }
    @Override public float getPrefHeight() { return 6; }
    @Override public void act(float delta) {
        super.act(delta);
        float next = animated
            ? UiMotion.approach(displayedValue, value, delta, UiMotion.EMPHASIZED, ui.isReducedMotion())
            : value;
        if (next != displayedValue) {
            displayedValue = next;
            ui.requestRendering();
        }
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha), height = getHeight();
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), height, height / 2, ui.theme().surfaceAlt, alpha);
        if (displayedValue > 0) ui.renderer().roundRect(batch, getX(), getY(), getWidth() * displayedValue, height, height / 2, fill == null ? ui.theme().accent : fill, alpha);
    }
}
