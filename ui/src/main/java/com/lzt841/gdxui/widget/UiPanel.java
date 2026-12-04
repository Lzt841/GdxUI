package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;

/** A custom drawn surface that retains Scene2D's familiar Table layout API. */
public class UiPanel extends Table {
    private final UiContext ui;
    private float radius = UiTokens.RADIUS_CARD;
    private boolean bordered = true;
    private Color background;
    private float padTop = UiTokens.SPACE_4, padLeft = UiTokens.SPACE_4;
    private float padBottom = UiTokens.SPACE_4, padRight = UiTokens.SPACE_4;
    public UiPanel(UiContext ui) { this.ui = ui; setTransform(false); applyPadding(); }

    /** Keeps caller-provided padding as a base value so shared metrics can rescale it live. */
    @Override public UiPanel pad(float pad) { return pad(pad, pad, pad, pad); }
    @Override public UiPanel pad(float top, float left, float bottom, float right) {
        padTop = top; padLeft = left; padBottom = bottom; padRight = right;
        applyPadding();
        return this;
    }
    @Override public UiPanel padTop(float padTop) { this.padTop = padTop; applyPadding(); return this; }
    @Override public UiPanel padLeft(float padLeft) { this.padLeft = padLeft; applyPadding(); return this; }
    @Override public UiPanel padBottom(float padBottom) { this.padBottom = padBottom; applyPadding(); return this; }
    @Override public UiPanel padRight(float padRight) { this.padRight = padRight; applyPadding(); return this; }

    /** Called by the owning context when shared padding metrics change. */
    public void refreshMetrics() { applyPadding(); }

    private void applyPadding() {
        super.pad(ui.metrics().padding(padTop), ui.metrics().padding(padLeft),
            ui.metrics().padding(padBottom), ui.metrics().padding(padRight));
    }
    public UiPanel radius(float radius) {
        if (Float.isNaN(radius) || Float.isInfinite(radius)) throw new IllegalArgumentException("Radius must be finite");
        this.radius = Math.max(0, radius); ui.requestRendering(); return this;
    }
    public UiPanel bordered(boolean bordered) { this.bordered = bordered; ui.requestRendering(); return this; }
    public UiPanel background(Color color) { this.background = color; ui.requestRendering(); return this; }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), radius, background == null ? ui.theme().surface : background, alpha);
        if (bordered) ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), radius, 1, ui.theme().border, alpha);
        super.draw(batch, parentAlpha);
    }
}
