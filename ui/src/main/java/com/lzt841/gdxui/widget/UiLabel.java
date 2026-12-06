package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.text.UiLineBreaker;

/** A typography widget. Colors default to the current theme and update live. */
public class UiLabel extends Widget {
    protected final UiContext ui;
    private String text;
    private float fontSize;
    private Color textColor;
    private boolean medium;
    private boolean wrap;
    private String localizationKey;
    private String cachedText;
    private float cachedWidth = -1, cachedSize = -1;
    private long cachedFontGeneration = -1;
    private String[] cachedLines;
    private boolean cachedMedium, cachedWrap;
    private float layoutWidth = Float.NaN;
    private String[] paintSource, paintLines;
    private float paintWidth = Float.NaN;
    private long paintGeneration = -1;
    private boolean paintMedium;
    private String preferredWidthText;
    private float preferredWidthSize, preferredWidth;
    private long preferredWidthGeneration = Long.MIN_VALUE;
    private boolean preferredWidthMedium;

    public UiLabel(UiContext ui, String text) { this(ui, text, 14); }
    public UiLabel(UiContext ui, String text, float fontSize) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        checkSize(fontSize);
        this.ui = ui;
        this.text = text == null ? "" : text;
        this.fontSize = fontSize;
        setTouchable(Touchable.disabled);
        setSize(getPrefWidth(), getPrefHeight());
    }
    public String getText() { syncLocalization(); return text; }
    public void setText(String text) {
        String next = text == null ? "" : text;
        if (this.text.equals(next)) return;
        this.text = next;
        invalidateHierarchy();
        ui.requestRendering();
    }
    public UiLabel text(String text) { setText(text); return this; }
    /** Binds this caption to the application's live message catalog. */
    public UiLabel localize(String key) {
        localizationKey = key;
        if (key != null) setText(ui.tr(key));
        return this;
    }
    public UiLabel color(Color color) {
        if (this.textColor != color) { this.textColor = color; ui.requestRendering(); }
        return this;
    }
    public UiLabel medium() { medium = true; invalidateHierarchy(); ui.requestRendering(); return this; }
    public UiLabel size(float size) {
        checkSize(size);
        fontSize = size; invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public UiLabel wrap(boolean wrap) { this.wrap = wrap; cachedText = null; invalidateHierarchy(); ui.requestRendering(); return this; }
    private static void checkSize(float size) {
        if (Float.isNaN(size) || Float.isInfinite(size) || size <= 0)
            throw new IllegalArgumentException("Font size must be finite and positive");
    }
    private void syncLocalization() {
        if (localizationKey != null) setText(ui.tr(localizationKey));
    }
    private float lineHeight() { return fontSize * ui.fonts().getScaleMultiplier() * 1.45f; }
    private String[] lines() {
        syncLocalization();
        float width = getWidth() > 0 ? getWidth() : 280;
        if (text.equals(cachedText) && cachedWidth == width && cachedSize == fontSize
            && cachedMedium == medium && cachedWrap == wrap
            && cachedFontGeneration == ui.fonts().textGeneration(text)) return cachedLines;
        String[] broken = wrap ? UiLineBreaker.wrap(ui, text, fontSize, width, medium, this)
            : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        cachedText = text; cachedWidth = width; cachedSize = fontSize;
        cachedMedium = medium; cachedWrap = wrap;
        cachedFontGeneration = ui.fonts().textGeneration(text);
        cachedLines = broken; return cachedLines;
    }
    @Override public float getPrefWidth() {
        syncLocalization();
        if (wrap) return 280;
        long generation = ui.fonts().textGeneration(text);
        if (text.equals(preferredWidthText) && preferredWidthSize == fontSize
            && preferredWidthMedium == medium && preferredWidthGeneration == generation) return preferredWidth;
        float width = 0;
        for (String line : lines()) width = Math.max(width, medium
            ? ui.fonts().mediumWidth(this, line, fontSize) : ui.fonts().width(this, line, fontSize));
        preferredWidthText = text; preferredWidthSize = fontSize; preferredWidthMedium = medium;
        preferredWidthGeneration = generation; preferredWidth = width;
        return width;
    }
    @Override public float getPrefHeight() { return lines().length * lineHeight(); }
    @Override protected void sizeChanged() {
        super.sizeChanged();
        if (layoutWidth != getWidth()) {
            layoutWidth = getWidth();
            if (wrap) invalidateHierarchy();
        }
    }
    @Override public void act(float delta) { syncLocalization(); super.act(delta); }
    private String[] visibleLines() {
        String[] source = lines();
        long generation = ui.fonts().textGeneration(text);
        if (paintSource == source && paintWidth == getWidth() && paintGeneration == generation
            && paintMedium == medium) return paintLines;
        paintLines = new String[source.length];
        for (int i = 0; i < source.length; i++) paintLines[i] = medium
            ? WidgetSupport.ellipsisMedium(ui, source[i], fontSize, getWidth())
            : WidgetSupport.ellipsis(ui, source[i], fontSize, getWidth());
        paintSource = source; paintWidth = getWidth(); paintGeneration = generation; paintMedium = medium;
        return paintLines;
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        syncLocalization();
        validate();
        Color color = textColor == null ? ui.theme().text : textColor;
        String[] visibleLines = visibleLines();
        float lineHeight = lineHeight();
        float blockHeight = visibleLines.length * lineHeight;
        float firstBoxBottom = getY() + getHeight() - Math.max(0, (getHeight() - blockHeight) / 2) - lineHeight;
        float top = medium ? ui.fonts().centeredMediumBaseline(firstBoxBottom, lineHeight, fontSize)
            : ui.fonts().centeredBaseline(firstBoxBottom, lineHeight, fontSize);
        for (String line : visibleLines) {
            if (medium) ui.fonts().drawMedium(batch, line, getX(), top, fontSize, color, WidgetSupport.alpha(this, parentAlpha));
            else ui.fonts().draw(batch, line, getX(), top, fontSize, color, WidgetSupport.alpha(this, parentAlpha));
            top -= lineHeight;
        }
    }
}
