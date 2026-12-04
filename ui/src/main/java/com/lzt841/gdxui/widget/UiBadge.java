package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;

/** A compact status label with theme aware semantic colors. */
public class UiBadge extends Widget {
    public enum Tone { NEUTRAL, ACCENT, SUCCESS, WARNING, DANGER }
    private final UiContext ui;
    private String text;
    private Tone tone;
    private String localizationKey;
    public UiBadge(UiContext ui, String text) { this(ui, text, Tone.NEUTRAL); }
    public UiBadge(UiContext ui, String text, Tone tone) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; this.text = text == null ? "" : text;
        this.tone = tone == null ? Tone.NEUTRAL : tone;
        setTouchable(Touchable.disabled); setSize(getPrefWidth(), getPrefHeight());
    }
    public String getText() { syncLocalization(); return text; }
    public void setText(String text) {
        String next = text == null ? "" : text;
        if (this.text.equals(next)) return;
        this.text = next; invalidateHierarchy(); ui.requestRendering();
    }
    public UiBadge localize(String key) { localizationKey = key; syncLocalization(); return this; }
    private void syncLocalization() { if (localizationKey != null) setText(ui.tr(localizationKey)); }
    public UiBadge tone(Tone tone) { this.tone = tone == null ? Tone.NEUTRAL : tone; ui.requestRendering(); return this; }
    @Override public float getPrefWidth() { syncLocalization(); return ui.fonts().mediumWidth(text, UiTokens.FONT_CAPTION) + UiTokens.SPACE_4; }
    @Override public float getPrefHeight() { return Math.max(22, UiTokens.FONT_CAPTION * ui.fonts().getScaleMultiplier() * 1.45f + 6); }
    @Override public void act(float delta) { syncLocalization(); super.act(delta); }
    @Override public void draw(Batch batch, float parentAlpha) {
        syncLocalization();
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        Color color = tone == Tone.ACCENT ? ui.theme().accent : tone == Tone.SUCCESS ? ui.theme().success : tone == Tone.WARNING ? ui.theme().warning : tone == Tone.DANGER ? ui.theme().danger : ui.theme().muted;
        float tint = tone == Tone.NEUTRAL ? (ui.theme().dark ? .22f : .11f) : (ui.theme().dark ? .20f : .10f);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 6, color, alpha * tint);
        if (tone == Tone.NEUTRAL) ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 6, UiTokens.BORDER_WIDTH, ui.theme().border, alpha);
        String visible = WidgetSupport.ellipsisMedium(ui, text, UiTokens.FONT_CAPTION, Math.max(0, getWidth() - 8));
        ui.fonts().drawMedium(batch, visible, getX() + (getWidth() - ui.fonts().mediumWidth(visible, UiTokens.FONT_CAPTION)) / 2,
            ui.fonts().centeredMediumBaseline(getY(), getHeight(), UiTokens.FONT_CAPTION), UiTokens.FONT_CAPTION, color, alpha);
    }
}
