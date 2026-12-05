package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;

/** A theme-aware metric with an application-formatted value, units and optional trend. */
public final class UiStatistic extends WidgetGroup {
    public enum Trend { NEUTRAL, UP, DOWN }
    private final UiContext ui;
    private final UiLabel label, number, trendLabel, descriptionLabel;
    private final UiLabel[] lines;
    private String value, prefix = "", suffix = "";
    private Trend trend = Trend.NEUTRAL;
    private float measuredHeight;

    public UiStatistic(UiContext ui, String label, String value) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.value = clean(value);
        setTransform(false); setTouchable(Touchable.disabled);
        this.label = new UiLabel(ui, label, UiTokens.FONT_BODY) {
            @Override public void draw(Batch batch, float parentAlpha) { color(ui.theme().muted); super.draw(batch, parentAlpha); }
        }.wrap(true);
        number = new UiLabel(ui, this.value, UiTokens.FONT_PAGE).medium().wrap(true);
        trendLabel = new UiLabel(ui, "", UiTokens.FONT_LABEL) {
            @Override public void draw(Batch batch, float parentAlpha) {
                color(trend == Trend.UP ? ui.theme().success : trend == Trend.DOWN ? ui.theme().danger : ui.theme().muted);
                super.draw(batch, parentAlpha);
            }
        }.wrap(true);
        descriptionLabel = new UiLabel(ui, "", UiTokens.FONT_LABEL) {
            @Override public void draw(Batch batch, float parentAlpha) { color(ui.theme().muted); super.draw(batch, parentAlpha); }
        }.wrap(true);
        lines = new UiLabel[] {this.label, number, trendLabel, descriptionLabel};
        addActor(this.label); addActor(number); addActor(trendLabel); addActor(descriptionLabel);
        trendLabel.setVisible(false); descriptionLabel.setVisible(false);
        setWidth(getPrefWidth());
        setHeight(getPrefHeight());
    }

    public String getLabel() { return label.getText(); }
    public UiStatistic label(String text) { label.setText(text); changed(); return this; }
    /** Keeps number formatting in application code, including locale, precision and grouping. */
    public UiStatistic value(String text) { value = clean(text); updateValue(); return this; }
    public String getValue() { return value; }
    public UiStatistic prefix(String text) { prefix = clean(text); updateValue(); return this; }
    public String getPrefix() { return prefix; }
    public UiStatistic suffix(String text) { suffix = clean(text); updateValue(); return this; }
    public String getSuffix() { return suffix; }
    public UiStatistic valueSize(float size) { number.size(size); changed(); return this; }
    public UiStatistic trend(String text, Trend direction) {
        trend = direction == null ? Trend.NEUTRAL : direction;
        trendLabel.setText(text); trendLabel.setVisible(!trendLabel.getText().isEmpty()); changed(); return this;
    }
    public Trend getTrend() { return trend; }
    public String getTrendText() { return trendLabel.getText(); }
    public UiStatistic description(String text) {
        descriptionLabel.setText(text); descriptionLabel.setVisible(!descriptionLabel.getText().isEmpty()); changed(); return this;
    }
    public String getDescription() { return descriptionLabel.getText(); }
    private void updateValue() { number.setText(prefix + value + suffix); changed(); }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private float measure(boolean place) {
        float gap = ui.metrics().gap(6), height = 0, top = getHeight();
        int count = 0;
        for (UiLabel child : lines) {
            if (!child.isVisible()) continue;
            child.setWidth(getWidth());
            float h = child.getPrefHeight();
            if (count++ > 0) { height += gap; top -= gap; }
            if (place) { child.setBounds(0, top - h, getWidth(), h); child.validate(); }
            top -= h; height += h;
        }
        return height;
    }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 240; }
    @Override public float getPrefHeight() { return measure(false); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() {
        float height = measure(true);
        if (Math.abs(height - measuredHeight) > .01f) {
            measuredHeight = height;
            if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy();
        }
    }
    private static String clean(String text) { return text == null ? "" : text; }
}
