package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.text.UiLineBreaker;

/** A themed inline message with an optional title and dismiss action. */
public final class UiAlert extends Widget implements UiCursorTarget {
    public enum Tone { INFO, SUCCESS, WARNING, DANGER }

    private static final float PADDING = 14f;
    private static final float TITLE_SIZE = UiTokens.FONT_BODY;
    private static final float BODY_SIZE = UiTokens.FONT_LABEL;

    private final UiContext ui;
    private String title;
    private String description;
    private Tone tone;
    private boolean dismissible;
    private Runnable dismissAction;
    private int dismissPointer = -1;
    private final Color fill = new Color();
    private String titleKey, descriptionKey, cachedDescription;
    private float cachedWidth = -1;
    private long cachedGeneration = -1;
    private String[] cachedLines;
    private float layoutWidth = Float.NaN;

    public UiAlert(UiContext ui, String description) {
        this(ui, null, description, Tone.INFO);
    }

    public UiAlert(UiContext ui, String title, String description) {
        this(ui, title, description, Tone.INFO);
    }

    public UiAlert(UiContext ui, String title, String description, Tone tone) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.title = clean(title);
        this.description = clean(description);
        this.tone = tone == null ? Tone.INFO : tone;
        setName(this.title.isEmpty() ? this.description : this.title + ". " + this.description);
        setTouchable(Touchable.disabled);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!dismissible || button != Input.Buttons.LEFT || dismissPointer != -1
                    || !insideDismissTarget(x, y)) return false;
                dismissPointer = pointer;
                return true;
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != dismissPointer) return;
                boolean activate = !event.isTouchFocusCancel() && insideDismissTarget(x, y);
                dismissPointer = -1;
                if (activate) dismiss();
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    private static String clean(String value) { return value == null ? "" : value; }

    public String getTitle() { syncLocalization(); return title; }
    public UiAlert setTitle(String value) {
        String next = clean(value);
        if (title.equals(next)) return this;
        title = next;
        updateAccessibleName();
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    public String getDescription() { syncLocalization(); return description; }
    public UiAlert setDescription(String value) {
        String next = clean(value);
        if (description.equals(next)) return this;
        description = next;
        updateAccessibleName();
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    /** Binds either caption to the live application catalog; null leaves it application-managed. */
    public UiAlert localize(String titleKey, String descriptionKey) {
        this.titleKey = titleKey;
        this.descriptionKey = descriptionKey;
        syncLocalization();
        return this;
    }

    private void syncLocalization() {
        if (titleKey != null) setTitle(ui.tr(titleKey));
        if (descriptionKey != null) setDescription(ui.tr(descriptionKey));
    }

    public Tone getTone() { return tone; }
    public UiAlert tone(Tone value) {
        tone = value == null ? Tone.INFO : value;
        ui.requestRendering();
        return this;
    }

    /** Adds a close affordance and calls {@code action} after it is activated. */
    public UiAlert dismissible(Runnable action) {
        dismissible = true;
        dismissAction = action;
        setTouchable(Touchable.enabled);
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    public UiAlert dismissible(boolean value) {
        dismissible = value;
        if (!value) dismissPointer = -1;
        setTouchable(value ? Touchable.enabled : Touchable.disabled);
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    public boolean isDismissible() { return dismissible; }

    private void dismiss() {
        if (dismissAction != null) dismissAction.run();
        else remove();
    }

    private boolean insideDismissTarget(float x, float y) {
        return isVisible() && dismissible && getTouchable() != Touchable.disabled
            && x >= getWidth() - 40f && x < getWidth() && y >= 0 && y < getHeight();
    }

    @Override public void setVisible(boolean visible) {
        if (!visible) dismissPointer = -1;
        super.setVisible(visible);
    }
    @Override protected void setStage(Stage stage) {
        if (stage != getStage()) dismissPointer = -1;
        super.setStage(stage);
    }

    private void updateAccessibleName() {
        setName(title.isEmpty() ? description : title + ". " + description);
    }

    private Color semanticColor() {
        switch (tone) {
            case SUCCESS: return ui.theme().success;
            case WARNING: return ui.theme().warning;
            case DANGER: return ui.theme().danger;
            default: return ui.theme().accent;
        }
    }

    private UiIcon icon() {
        switch (tone) {
            case SUCCESS: return UiIcon.CHECK;
            case WARNING: return UiIcon.WARNING;
            case DANGER: return UiIcon.CLOSE;
            default: return UiIcon.INFO;
        }
    }

    private float textWidth() {
        return Math.max(1, getWidth() - PADDING * 2 - 25f - (dismissible ? 28f : 0f));
    }

    private String[] descriptionLines(float width) {
        if (description.equals(cachedDescription) && cachedWidth == width
            && cachedGeneration == ui.fonts().generation()) return cachedLines;
        cachedLines = UiLineBreaker.wrap(ui, description, BODY_SIZE, width, false);
        cachedDescription = description;
        cachedWidth = width;
        cachedGeneration = ui.fonts().generation();
        return cachedLines;
    }

    private float bodyLineHeight() { return BODY_SIZE * ui.fonts().getScaleMultiplier() * 1.45f; }
    private float titleLineHeight() { return TITLE_SIZE * ui.fonts().getScaleMultiplier() * 1.45f; }

    @Override public float getPrefWidth() { return 360f; }

    @Override protected void sizeChanged() {
        super.sizeChanged();
        if (layoutWidth != getWidth()) {
            layoutWidth = getWidth();
            invalidateHierarchy();
        }
    }

    @Override public float getPrefHeight() {
        syncLocalization();
        float width = getWidth() > 0 ? getWidth() : getPrefWidth();
        float textWidth = Math.max(1f, width - PADDING * 2 - 25f - (dismissible ? 28f : 0f));
        int lines = descriptionLines(textWidth).length;
        float titleHeight = title.isEmpty() ? 0f : titleLineHeight() + 4f;
        return PADDING * 2 + titleHeight + Math.max(bodyLineHeight(), lines * bodyLineHeight());
    }

    @Override public void act(float delta) { syncLocalization(); super.act(delta); }

    @Override public Cursor.SystemCursor getCursor(Actor hoveredActor) {
        return dismissible && hoveredActor == this ? Cursor.SystemCursor.Hand : Cursor.SystemCursor.Arrow;
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        syncLocalization();
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        Color semantic = semanticColor();
        float tint = ui.theme().dark ? .19f : .075f;
        fill.set(ui.theme().surface).lerp(semantic, tint);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_SURFACE, fill, alpha);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_SURFACE,
            UiTokens.BORDER_WIDTH, semantic, alpha * .64f);

        float iconSize = 17f;
        float iconX = getX() + PADDING;
        float iconY = getY() + getHeight() - PADDING - iconSize;
        ui.renderer().icon(batch, icon(), iconX, iconY, iconSize, semantic, alpha);

        float contentX = iconX + 25f;
        float contentWidth = textWidth();
        float top = getY() + getHeight() - PADDING;
        if (!title.isEmpty()) {
            float baseline = ui.fonts().centeredMediumBaseline(top - titleLineHeight(), titleLineHeight(), TITLE_SIZE);
            ui.fonts().drawMedium(batch, WidgetSupport.ellipsisMedium(ui, title, TITLE_SIZE, contentWidth),
                contentX, baseline, TITLE_SIZE, ui.theme().text, alpha);
            top -= titleLineHeight() + 4f;
        }
        String[] lines = descriptionLines(contentWidth);
        float lineHeight = bodyLineHeight();
        float firstBaseline = ui.fonts().centeredBaseline(top - lineHeight, lineHeight, BODY_SIZE);
        for (String line : lines) {
            ui.fonts().draw(batch, line, contentX, firstBaseline, BODY_SIZE, ui.theme().muted, alpha);
            firstBaseline -= lineHeight;
        }

        if (dismissible) {
            float closeX = getX() + getWidth() - 29f;
            float closeY = getY() + getHeight() - PADDING - 14f;
            ui.renderer().icon(batch, UiIcon.CLOSE, closeX, closeY, 14f, ui.theme().muted, alpha);
        }
    }
}
