package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.UiTokens;

/** A keyboard accessible action with four visual weights and an optional icon. */
public class UiButton extends UiControl {
    public enum Variant { PRIMARY, SECONDARY, GHOST, DANGER }
    private String text;
    private Variant variant;
    private UiIcon icon;
    private UiIcon trailingIcon;
    private Color indicator;
    private boolean leftAligned;
    private boolean selected;
    private String localizationKey;
    private float fontSize = UiTokens.FONT_BODY;
    private float contentPadding = 12;
    private final WidgetSupport.TextFit textFit = new WidgetSupport.TextFit();

    public UiButton(UiContext ui, String text) { this(ui, text, Variant.SECONDARY); }
    public UiButton(UiContext ui, String text, Variant variant) {
        super(ui);
        this.text = text == null ? "" : text;
        this.variant = variant;
        accessibleName(this.text);
        setSize(getPrefWidth(), getPrefHeight());
    }
    public UiButton icon(UiIcon icon) { this.icon = icon; invalidateHierarchy(); return this; }
    /** Adds a compact trailing affordance, commonly used by picker buttons. */
    public UiButton trailingIcon(UiIcon icon) { trailingIcon = icon; invalidateHierarchy(); return this; }
    /** Draws a color chip in place of the leading icon. */
    public UiButton indicator(Color color) {
        if (indicator == null ? color != null : color == null || !indicator.equals(color)) {
            indicator = color == null ? null : new Color(color);
            ui.requestRendering();
        }
        return this;
    }
    /** Aligns picker values with the leading icon instead of centering them. */
    public UiButton leftAligned(boolean value) { leftAligned = value; ui.requestRendering(); return this; }
    /** Marks an open picker or selected button without changing its semantic variant. */
    public UiButton selected(boolean value) { if (selected != value) { selected = value; ui.requestRendering(); } return this; }
    public UiButton variant(Variant variant) { this.variant = variant; return this; }
    /** Text size in logical units, before the shared font scale is applied. */
    public UiButton fontSize(float value) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException("Font size must be finite and positive");
        if (fontSize != value) { fontSize = value; invalidateHierarchy(); ui.requestRendering(); }
        return this;
    }
    public float getFontSize() { return fontSize; }
    /** Horizontal content inset, useful for compact controls such as calendar cells. */
    public UiButton contentPadding(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Content padding must be finite and nonnegative");
        if (contentPadding != value) { contentPadding = value; invalidateHierarchy(); ui.requestRendering(); }
        return this;
    }
    public float getContentPadding() { return contentPadding; }
    public String getText() { return text; }
    public void setText(String text) {
        String next = text == null ? "" : text;
        if (this.text.equals(next)) return;
        this.text = next;
        accessibleName(this.text);
        invalidateHierarchy();
        ui.requestRendering();
    }
    /** Binds the button caption to the application's live message catalog. */
    public UiButton localize(String key) {
        localizationKey = key;
        if (key != null) setText(ui.tr(key));
        return this;
    }
    public Variant getVariant() { return variant; }
    @Override public UiButton onClick(Runnable callback) { super.onClick(callback); return this; }
    @Override protected boolean containsPointer(float x, float y) {
        if (!super.containsPointer(x, y)) return false;
        if (getStage() == null) return true;
        // A captured pointer can leave a clipped popup while remaining inside this button's bounds.
        Vector2 point = localToStageCoordinates(new Vector2(x, y));
        Actor target = getStage().hit(point.x, point.y, true);
        return target == this || target != null && target.isDescendantOf(this);
    }
    @Override public float getPrefWidth() {
        refreshLocalizedText();
        boolean leading = icon != null || indicator != null;
        return Math.max(36, ui.fonts().mediumWidth(this, text, fontSize) + (leading && !text.isEmpty() ? 24 : leading ? 16 : 0)
            + contentPadding * 2 + (trailingIcon == null ? 4 : 20));
    }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL; }
    private void refreshLocalizedText() {
        if (localizationKey != null) {
            String localized = ui.tr(localizationKey);
            if (!localized.equals(text)) setText(localized);
        }
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        refreshLocalizedText();
        validate();
        UiTheme theme = ui.theme();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        boolean solid = variant == Variant.PRIMARY || variant == Variant.DANGER;
        Color background = variant == Variant.PRIMARY ? stateColor(theme.accent, theme.accentHover, theme.accentHover)
            : variant == Variant.DANGER ? theme.danger : stateColor(theme.control, theme.hover, theme.surfaceAlt);
        if (selected && !solid) background = theme.accentSoft;
        if (solid || variant == Variant.SECONDARY || isHovered() || isPressed()) {
            ui.renderer().roundRect(batch, x, y, width, height, UiTokens.RADIUS_CONTROL, background, alpha);
        }
        if (variant == Variant.SECONDARY)
            ui.renderer().border(batch, x, y, width, height, UiTokens.RADIUS_CONTROL, UiTokens.BORDER_WIDTH,
                selected ? theme.accent : theme.border, alpha);
        Color foreground = solid ? Color.WHITE : theme.text;
        boolean leading = indicator != null || icon != null;
        float leadingWidth = leading ? (text.isEmpty() ? 16 : 24) : 0;
        float contentLeft = x + contentPadding, contentRight = x + width - contentPadding - (trailingIcon == null ? 0 : 20);
        String shownText = textFit.fit(ui, text, fontSize, Math.max(0, contentRight - contentLeft - leadingWidth), true);
        if (leading && shownText.isEmpty()) leadingWidth = 16;
        float contentWidth = leadingWidth + ui.fonts().mediumWidth(null, shownText, fontSize);
        float textX = leftAligned ? contentLeft : contentLeft + (contentRight - contentLeft - contentWidth) * .5f;
        if (indicator != null) {
            ui.renderer().roundRect(batch, textX, y + (height - 16) * .5f, 16, 16, 4, indicator, alpha);
            ui.renderer().border(batch, textX, y + (height - 16) * .5f, 16, 16, 4, 1, theme.border, alpha);
        } else if (icon != null) {
            ui.renderer().icon(batch, icon, textX, y + (height - 16) * .5f, 16, foreground, alpha);
        }
        textX += leadingWidth;
        ui.fonts().drawMedium(batch, shownText, textX, ui.fonts().centeredMediumBaseline(y, height, fontSize), fontSize, foreground, alpha);
        if (trailingIcon != null)
            ui.renderer().icon(batch, trailingIcon, x + width - contentPadding - 14, y + (height - 14) * .5f, 14, theme.muted, alpha);
        drawFocus(batch, alpha, 7);
    }
}
