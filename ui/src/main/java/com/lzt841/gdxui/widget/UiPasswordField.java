package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.lzt841.gdxui.UiContext;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * A permanently password-protected editor with a standard reveal button. Revealing
 * changes glyph visibility only: password clipboard and native-input protections
 * remain active. Blur outside this composite, hiding, detaching and disabling mask
 * the text again without changing its value, selection or undo history.
 */
public final class UiPasswordField extends WidgetGroup {
    private final UiContext ui;
    private final PasswordEditor field;
    private final UiButton revealButton;
    private Consumer<String> change;
    private Runnable submit;
    private boolean disabled, readOnly, changing, enterDown, measureDirty = true;
    private float prefWidth, prefHeight, buttonWidth, actualGap;
    private long fontGeneration = Long.MIN_VALUE, measurementCount, layoutCount;
    private float spacingScale = Float.NaN;
    private Locale locale;
    private String showText, hideText;

    public UiPasswordField(UiContext ui) { this(ui, ""); }
    public UiPasswordField(UiContext ui, String placeholder) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false); setTouchable(Touchable.childrenOnly);
        field = new PasswordEditor(placeholder);
        revealButton = new UiButton(ui, "", UiButton.Variant.GHOST).onClick(this::toggleReveal);
        addActor(field); addActor(revealButton);
        field.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode != Input.Keys.ENTER) return false;
                if (!enterDown) { enterDown = true; submit(); }
                event.stop(); return true;
            }
            @Override public boolean keyUp(InputEvent event, int keycode) {
                if (keycode != Input.Keys.ENTER) return false;
                enterDown = false; event.stop(); return true;
            }
        });
        addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (focused || !inside(actor)) return;
                if (actor == field) enterDown = false;
                if (!inside(event.getRelatedActor())) mask();
            }
        });
        syncMetrics(); refreshControls();
    }

    /** The real editor; password mode cannot be disabled through this accessor. */
    public UiTextField getField() { return field; }
    public UiButton getRevealButton() { return revealButton; }
    public String getText() { return field.getText(); }
    /** Programmatic value updates remain available while disabled or read-only. */
    public void setText(String value) { requireNotChanging(); field.setText(value); }
    public UiPasswordField text(String value) { setText(value); return this; }
    public UiPasswordField placeholder(String value) {
        requireNotChanging(); field.placeholder(value); field.accessibleName(value == null ? "" : value);
        ui.requestRendering(); return this;
    }
    public UiPasswordField onChange(Consumer<String> listener) { change = listener; return this; }
    public UiPasswordField onSubmit(Runnable listener) { submit = listener; return this; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireNotChanging(); if (disabled == value) return;
        disabled = value; enterDown = false;
        if (value) mask();
        refreshControls(); ui.requestRendering();
    }
    public boolean isReadOnly() { return readOnly; }
    /** Read-only passwords remain selectable and may be revealed, but cannot be edited or copied. */
    public UiPasswordField readOnly(boolean value) {
        requireNotChanging(); if (readOnly == value) return this;
        readOnly = value; enterDown = false; refreshControls(); ui.requestRendering(); return this;
    }
    public void setReadOnly(boolean value) { readOnly(value); }
    public boolean isRevealed() { return field.isPasswordVisible(); }
    public UiPasswordField revealed(boolean value) { setRevealed(value); return this; }
    /** Returns true only when visibility changes. Disabled or hidden fields cannot be revealed. */
    public boolean setRevealed(boolean value) {
        requireNotChanging();
        if (value && (disabled || !allVisible())) return false;
        if (isRevealed() == value) return false;
        field.applyVisibility(value); refreshCaption(); ui.requestRendering(); return true;
    }
    public boolean toggleReveal() { return setRevealed(!isRevealed()); }
    /** Explicit submission and native IME submission share the same callback path. */
    public boolean submit() {
        requireNotChanging();
        if (disabled || field.getComposingStart() >= 0) return false;
        if (field.submitObserver != null) field.submitObserver.run();
        if (submit != null) submit.run();
        return true;
    }

    private boolean inside(Actor actor) { return actor != null && (actor == this || actor.isDescendantOf(this)); }
    private boolean allVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false;
        return true;
    }
    private void mask() {
        // Lifecycle masking must remain available even while a value event is dispatching.
        if (field != null && field.isPasswordVisible()) {
            field.applyVisibility(false); refreshCaption(); ui.requestRendering();
        }
    }
    private boolean emitChange() {
        requireNotChanging(); boolean accepted;
        changing = true;
        try { accepted = WidgetSupport.changed(this); }
        finally { changing = false; }
        if (accepted) {
            String value = getText();
            if (field.changeObserver != null) field.changeObserver.accept(value);
            if (change != null) change.accept(value);
        }
        return accepted;
    }
    private void requireNotChanging() {
        if (changing) throw new IllegalStateException("Do not mutate a password field during ChangeEvent; use onChange after acceptance");
    }
    private void refreshControls() {
        field.setDisabled(disabled);
        if (field.isReadOnly() != readOnly) field.readOnly(readOnly);
        revealButton.setDisabled(disabled);
    }
    private void refreshCaption() {
        if (revealButton == null || showText == null) return;
        revealButton.setText(isRevealed() ? hideText : showText);
        revealButton.selected(isRevealed());
    }
    private void syncMetrics() {
        Locale nextLocale = ui.localization().getLocale();
        // Also allow applications to replace translations in the active locale.
        String nextShow = ui.tr("password.show"), nextHide = ui.tr("password.hide");
        if (locale == null || !locale.equals(nextLocale) || !nextShow.equals(showText) || !nextHide.equals(hideText)) {
            locale = nextLocale; showText = nextShow; hideText = nextHide; refreshCaption(); invalidateHierarchy();
        }
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale();
        if (generation != fontGeneration || spacing != spacingScale) {
            fontGeneration = generation; spacingScale = spacing; invalidateHierarchy();
        }
        if (!allVisible()) mask();
    }
    private void measure() {
        syncMetrics(); if (!measureDirty) return;
        prefHeight = Math.max(field.getPrefHeight(), Math.max(36, 13 * ui.fonts().getScaleMultiplier() + 18));
        // Reserve the larger caption, preventing the caret viewport from jumping on reveal.
        buttonWidth = Math.max(prefHeight, Math.max(ui.fonts().mediumWidth(showText, 13), ui.fonts().mediumWidth(hideText, 13)) + 28);
        actualGap = ui.metrics().gap(6); prefWidth = 220 + buttonWidth + actualGap;
        measureDirty = false; measurementCount++;
    }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override public void validate() { syncMetrics(); super.validate(); }
    @Override public void act(float delta) { syncMetrics(); super.act(delta); refreshControls(); }
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { measure(); return 60 + buttonWidth + actualGap; }
    @Override public float getMinHeight() { return getPrefHeight(); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidate(); }
    @Override public void setVisible(boolean value) { if (!value) { enterDown = false; mask(); } super.setVisible(value); }
    @Override protected void setStage(Stage stage) { if (stage != getStage()) { enterDown = false; mask(); } super.setStage(stage); }
    @Override public void layout() {
        measure(); layoutCount++;
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight());
        float gap = Math.min(actualGap, width / 4);
        float button = Math.min(buttonWidth, Math.max(0, width - gap));
        float editor = Math.max(0, width - gap - button);
        field.setBounds(0, 0, editor, height); revealButton.setBounds(editor + gap, 0, button, height);
        field.validate(); revealButton.validate();
    }

    private final class PasswordEditor extends UiTextField {
        Consumer<String> changeObserver;
        Runnable submitObserver;
        PasswordEditor(String placeholder) {
            super(UiPasswordField.this.ui, placeholder);
            super.password(true); super.keyboardType(Input.OnscreenKeyboardType.Password);
            super.onSubmit(() -> { if (!enterDown) UiPasswordField.this.submit(); });
        }
        @Override public UiTextField password(boolean value) {
            if (!value) throw new IllegalArgumentException("UiPasswordField always retains password protections");
            return super.password(true);
        }
        @Override public UiTextField passwordVisible(boolean value) { setRevealed(value); return this; }
        void applyVisibility(boolean value) { super.passwordVisible(value); }
        @Override public UiTextField onChange(Consumer<String> value) { changeObserver = value; return this; }
        @Override public UiTextField onSubmit(Runnable value) { submitObserver = value; return this; }
        @Override public void setText(String value) { requireNotChanging(); super.setText(value); }
        /** Password entry requires an adapter; the generic dialog fallback has no secure keyboard contract. */
        @Override public void requestNativeInput() {
            if (UiPasswordField.this.ui.textInputAdapter() == null || UiPasswordField.this.disabled || UiPasswordField.this.readOnly || isDisabled() || isReadOnly()
                || !isVisible() || !allVisible()) return;
            super.requestNativeInput();
        }
        @Override public boolean fire(Event event) {
            if (event instanceof ChangeListener.ChangeEvent) return !emitChange();
            return super.fire(event);
        }
    }
}
