package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;

/** Centered empty-state content with an optional action. */
public final class UiEmpty extends Table {
    private static final float CONTENT_WIDTH = 320;
    private final UiContext ui;
    private final Illustration illustration;
    private final UiLabel heading;
    private final UiLabel description;
    private UiButton action;
    private Cell<UiButton> actionCell;

    public UiEmpty(UiContext ui) { this(ui, ui.tr("empty.heading"), ui.tr("empty.description")); localize("empty.heading", "empty.description"); }

    public UiEmpty(UiContext ui, String heading, String description) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false);
        defaults().center();

        illustration = new Illustration(ui);
        this.heading = new UiLabel(ui, heading == null ? "" : heading, UiTokens.FONT_SECTION).medium().wrap(true);
        this.description = new MutedLabel(ui, description == null ? "" : description);

        add(illustration).size(64, 64).padBottom(UiTokens.SPACE_4);
        row();
        add(this.heading).growX().minWidth(0).padBottom(UiTokens.SPACE_2);
        row();
        add(this.description).growX().minWidth(0);
        setTouchable(Touchable.childrenOnly);
        setSize(getPrefWidth(), getPrefHeight());
    }

    public String getHeading() { return heading.getText(); }
    public UiEmpty setHeading(String value) { heading.setText(value); invalidateHierarchy(); return this; }
    public String getDescription() { return description.getText(); }
    public UiEmpty setDescription(String value) { description.setText(value); invalidateHierarchy(); return this; }
    public UiEmpty localize(String headingKey, String descriptionKey) {
        heading.localize(headingKey); description.localize(descriptionKey); invalidateHierarchy(); return this;
    }

    /** Selects the small themed symbol shown above the copy. */
    public UiEmpty icon(UiIcon icon) { illustration.setIcon(icon); return this; }

    /** Adds or replaces the optional action button. Pass a null label to remove it. */
    public UiEmpty action(String label, Runnable callback) {
        if (label == null || label.isEmpty()) {
            if (actionCell != null) actionCell.setActor((UiButton)null).padTop(0);
            action = null;
        } else if (action == null) {
            action = new UiButton(ui, label, UiButton.Variant.SECONDARY);
            action.onClick(callback);
            if (actionCell == null) { row(); actionCell = add(action); }
            else actionCell.setActor(action);
            actionCell.padTop(UiTokens.SPACE_4);
        } else {
            action.setText(label);
            action.onClick(callback);
        }
        invalidateHierarchy();
        return this;
    }

    @Override public float getPrefWidth() { return CONTENT_WIDTH + UiTokens.SPACE_6 * 2; }

    private static final class MutedLabel extends UiLabel {
        MutedLabel(UiContext ui, String text) {
            super(ui, text, UiTokens.FONT_BODY);
            wrap(true);
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            color(ui.theme().muted);
            super.draw(batch, parentAlpha);
        }
    }

    private static final class Illustration extends Widget {
        private final UiContext ui;
        private UiIcon icon = UiIcon.SEARCH;

        Illustration(UiContext ui) {
            this.ui = ui;
            setTouchable(Touchable.disabled);
        }

        void setIcon(UiIcon icon) {
            this.icon = icon == null ? UiIcon.SEARCH : icon;
            ui.requestRendering();
        }

        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = WidgetSupport.alpha(this, parentAlpha);
            float size = Math.min(getWidth(), getHeight());
            float x = getX() + (getWidth() - size) * .5f;
            float y = getY() + (getHeight() - size) * .5f;
            Color accent = ui.theme().accent;
            ui.renderer().roundRect(batch, x, y, size, size, size * .5f, ui.theme().accentSoft, alpha);
            ui.renderer().border(batch, x, y, size, size, size * .5f, UiTokens.BORDER_WIDTH,
                ui.theme().border, alpha);
            ui.renderer().icon(batch, icon, x + size * .31f, y + size * .31f,
                size * .38f, accent, alpha);
        }
    }
}
