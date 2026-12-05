package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.layout.UiWrapLayout;

/** A full result state with semantic symbol, wrapping copy and ordinary Scene2D actions. */
public final class UiResult extends WidgetGroup {
    public enum Status { INFO, SUCCESS, WARNING, ERROR }
    private final UiContext ui;
    private final Symbol symbol;
    private final UiLabel title, description;
    private final UiWrapLayout actions;
    private Status status;
    private float measuredHeight;

    public UiResult(UiContext ui, Status status, String title, String description) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; this.status = status == null ? Status.INFO : status;
        setTransform(false); setTouchable(Touchable.childrenOnly);
        symbol = new Symbol();
        this.title = new UiLabel(ui, title, UiTokens.FONT_TITLE).medium().wrap(true);
        this.description = new UiLabel(ui, description, UiTokens.FONT_BODY) {
            @Override public void draw(Batch batch, float parentAlpha) { color(ui.theme().muted); super.draw(batch, parentAlpha); }
        }.wrap(true);
        actions = new UiWrapLayout(ui).align(UiWrapLayout.Align.CENTER).gap(8);
        addActor(symbol); addActor(this.title); addActor(this.description); addActor(actions);
        setWidth(getPrefWidth());
        setHeight(getPrefHeight());
    }

    public UiResult status(Status value) { status = value == null ? Status.INFO : value; changed(); return this; }
    public Status getStatus() { return status; }
    public UiResult title(String text) { title.setText(text); changed(); return this; }
    public String getTitle() { return title.getText(); }
    public UiResult description(String text) { description.setText(text); changed(); return this; }
    public String getDescription() { return description.getText(); }
    /** Adds a normal UiButton or any other Actor; oversized actions wrap on narrow displays. */
    public UiResult addActionItem(Actor actor) { actions.add(actor); changed(); return this; }
    /** Clears result action actors; Actor.clearActions() remains available for animations. */
    public UiResult clearActionItems() { actions.clearChildren(); changed(); return this; }
    public UiWrapLayout actions() { return actions; }
    public UiResult localize(String titleKey, String descriptionKey) {
        title.localize(titleKey); description.localize(descriptionKey); changed(); return this;
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }

    private float textWidth(UiLabel label, boolean medium, float size, float available) {
        float natural = 0;
        for (String line : label.getText().replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            float ink = medium ? ui.fonts().mediumWidth(line, size) : ui.fonts().width(line, size);
            float advance = medium ? ui.fonts().mediumAdvance(line, size) : ui.fonts().advance(line, size);
            // Wrapping measures pen advance. Ink bounds can be narrower than
            // the last glyph's side bearing and would wrap an otherwise fitting title.
            natural = Math.max(natural, Math.max(ink, advance));
        }
        return Math.min(available, Math.max(1, (float)Math.ceil(natural)));
    }
    private float measure(boolean place) {
        float available = Math.max(0, getWidth()), contentWidth = Math.min(480, available);
        float largeGap = ui.metrics().gap(16), smallGap = ui.metrics().gap(8);
        float iconSize = Math.min(64, available);
        title.setWidth(textWidth(title, true, UiTokens.FONT_TITLE, contentWidth));
        description.setWidth(textWidth(description, false, UiTokens.FONT_BODY, contentWidth));
        actions.setWidth(contentWidth);
        float titleHeight = title.getText().isEmpty() ? 0 : title.getPrefHeight();
        float descriptionHeight = description.getText().isEmpty() ? 0 : description.getPrefHeight();
        float actionHeight = actions.getChildren().size == 0 ? 0 : actions.getPrefHeight();
        float height = iconSize + (titleHeight > 0 ? largeGap + titleHeight : 0)
            + (descriptionHeight > 0 ? smallGap + descriptionHeight : 0) + (actionHeight > 0 ? largeGap + actionHeight : 0);
        if (place) {
            float top = getHeight();
            symbol.setBounds((available - iconSize) * .5f, top - iconSize, iconSize, iconSize); top -= iconSize;
            if (titleHeight > 0) top -= largeGap;
            title.setBounds((available - title.getWidth()) * .5f, top - titleHeight, title.getWidth(), titleHeight); top -= titleHeight;
            if (descriptionHeight > 0) top -= smallGap;
            description.setBounds((available - description.getWidth()) * .5f, top - descriptionHeight, description.getWidth(), descriptionHeight); top -= descriptionHeight;
            if (actionHeight > 0) top -= largeGap;
            actions.setBounds((available - contentWidth) * .5f, top - actionHeight, contentWidth, actionHeight);
            title.validate(); description.validate(); actions.validate();
        }
        return height;
    }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getPrefHeight() { return measure(false); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() {
        float height = measure(true);
        if (Math.abs(height - measuredHeight) > .01f) {
            measuredHeight = height;
            if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy();
        }
    }

    private final class Symbol extends Widget {
        private final Color fill = new Color();
        Symbol() { setTouchable(Touchable.disabled); }
        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = WidgetSupport.alpha(this, parentAlpha);
            Color semantic = status == Status.SUCCESS ? ui.theme().success : status == Status.WARNING ? ui.theme().warning
                : status == Status.ERROR ? ui.theme().danger : ui.theme().accent;
            UiIcon icon = status == Status.SUCCESS ? UiIcon.CHECK : status == Status.WARNING ? UiIcon.WARNING
                : status == Status.ERROR ? UiIcon.CLOSE : UiIcon.INFO;
            fill.set(ui.theme().surface).lerp(semantic, ui.theme().dark ? .2f : .1f);
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), getWidth() * .5f, fill, alpha);
            ui.renderer().icon(batch, icon, getX() + getWidth() * .25f, getY() + getHeight() * .25f,
                getWidth() * .5f, semantic, alpha);
        }
    }
}
