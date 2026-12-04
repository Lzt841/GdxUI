package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A compact, theme-aware progress indicator for multi-step tasks. */
public final class UiSteps extends Widget {
    private final UiContext ui;
    private final List<String> steps = new ArrayList<String>();
    private int current;
    private boolean error;

    public UiSteps(UiContext ui, String... labels) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        if (labels != null) steps.addAll(Arrays.asList(labels));
        for (int i = 0; i < steps.size(); i++) if (steps.get(i) == null) steps.set(i, "");
        setTouchable(Touchable.disabled);
        setSize(getPrefWidth(), getPrefHeight());
    }

    /** Zero-based active step. Earlier steps are complete and later steps are waiting. */
    public UiSteps current(int index) {
        current = steps.isEmpty() ? 0 : Math.max(0, Math.min(index, steps.size() - 1));
        ui.requestRendering();
        return this;
    }
    public int getCurrent() { return current; }
    /** Marks the active step as failed. */
    public UiSteps error(boolean value) { error = value; ui.requestRendering(); return this; }
    public boolean isError() { return error; }
    public int getStepCount() { return steps.size(); }

    @Override public float getPrefWidth() { return 360; }
    @Override public float getPrefHeight() { return Math.max(62, markerRadius() * 2 + labelHeight() + 16); }
    private float markerRadius() { return Math.max(10, UiTokens.FONT_CAPTION * ui.fonts().getScaleMultiplier() * .55f + 3); }
    private float labelHeight() { return Math.max(18, UiTokens.FONT_CAPTION * ui.fonts().getScaleMultiplier() * 1.45f); }
    static float markerCenter(int index, int count, float width) { return count <= 0 ? 0 : width * (index + .5f) / count; }

    @Override public void draw(Batch batch, float parentAlpha) {
        int count = steps.size();
        if (count == 0 || getWidth() <= 0 || getHeight() <= 0) return;
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        float cellWidth = getWidth() / count;
        float markerRadius = Math.min(markerRadius(), Math.max(0, cellWidth * .5f - 2));
        float markerY = getY() + getHeight() - markerRadius - 2;
        for (int i = 0; i < count; i++) {
            float cx = getX() + markerCenter(i, count, getWidth());
            if (i < count - 1 && cellWidth > markerRadius * 2) {
                float nextX = getX() + markerCenter(i + 1, count, getWidth());
                Color lineColor = i < current ? ui.theme().accent : ui.theme().border;
                ui.renderer().line(batch, cx + markerRadius, markerY, nextX - markerRadius, markerY, 2, lineColor, alpha);
            }
            boolean complete = i < current;
            boolean active = i == current;
            Color semantic = error && active ? ui.theme().danger : ui.theme().accent;
            if (complete) {
                ui.renderer().roundRect(batch, cx - markerRadius, markerY - markerRadius,
                    markerRadius * 2, markerRadius * 2, markerRadius, ui.theme().accent, alpha);
                float checkSize = Math.min(14, markerRadius * 1.4f);
                ui.renderer().icon(batch, UiIcon.CHECK, cx - checkSize * .5f, markerY - checkSize * .5f, checkSize, ui.theme().surface, alpha);
            } else if (active) {
                ui.renderer().roundRect(batch, cx - markerRadius, markerY - markerRadius,
                    markerRadius * 2, markerRadius * 2, markerRadius, ui.theme().surface, alpha);
                ui.renderer().border(batch, cx - markerRadius, markerY - markerRadius,
                    markerRadius * 2, markerRadius * 2, markerRadius, 2, semantic, alpha);
                String number = String.valueOf(i + 1);
                if (ui.fonts().mediumWidth(number, UiTokens.FONT_CAPTION) <= markerRadius * 2 - 4) ui.fonts().drawMedium(batch, number, cx - ui.fonts().mediumWidth(number, UiTokens.FONT_CAPTION) / 2,
                    ui.fonts().centeredMediumBaseline(markerY - markerRadius, markerRadius * 2, UiTokens.FONT_CAPTION),
                    UiTokens.FONT_CAPTION, semantic, alpha);
            } else {
                ui.renderer().roundRect(batch, cx - markerRadius, markerY - markerRadius,
                    markerRadius * 2, markerRadius * 2, markerRadius, ui.theme().surfaceAlt, alpha);
                ui.renderer().border(batch, cx - markerRadius, markerY - markerRadius,
                    markerRadius * 2, markerRadius * 2, markerRadius, 1, ui.theme().border, alpha);
                String number = String.valueOf(i + 1);
                if (ui.fonts().width(number, UiTokens.FONT_CAPTION) <= markerRadius * 2 - 4) ui.fonts().draw(batch, number, cx - ui.fonts().width(number, UiTokens.FONT_CAPTION) / 2,
                    ui.fonts().centeredBaseline(markerY - markerRadius, markerRadius * 2, UiTokens.FONT_CAPTION),
                    UiTokens.FONT_CAPTION, ui.theme().muted, alpha);
            }
            float labelWidth = Math.max(0, cellWidth - 8);
            String label = WidgetSupport.ellipsisMedium(ui, steps.get(i), UiTokens.FONT_CAPTION, labelWidth);
            float labelX = cx - ui.fonts().mediumWidth(label, UiTokens.FONT_CAPTION) / 2;
            float labelY = getY() + 8;
            ui.fonts().drawMedium(batch, label, labelX, ui.fonts().centeredMediumBaseline(labelY, labelHeight(), UiTokens.FONT_CAPTION),
                UiTokens.FONT_CAPTION, active ? semantic : complete ? ui.theme().text : ui.theme().muted, alpha);
        }
    }
}
