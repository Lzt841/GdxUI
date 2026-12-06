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
import com.lzt841.gdxui.UiIcon;
import java.util.Locale;
import java.util.function.Consumer;

/** A real single-line editor with standard clear and search action buttons. */
public final class UiSearchField extends WidgetGroup {
    private final UiContext ui;
    private final SearchEditor field;
    private final UiButton clearButton, searchButton;
    private Consumer<String> change, search;
    private boolean disabled, readOnly, changing, enterDown, measureDirty = true;
    private float prefWidth, prefHeight, clearWidth, searchWidth, actualGap;
    private long fontGeneration = Long.MIN_VALUE, measurementCount, layoutCount;
    private float spacingScale = Float.NaN;
    private Locale locale;

    public UiSearchField(UiContext ui) { this(ui, ""); }
    public UiSearchField(UiContext ui, String placeholder) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly);
        field = new SearchEditor(placeholder);
        clearButton = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CLOSE).onClick(this::clearText);
        searchButton = new UiButton(ui, "", UiButton.Variant.PRIMARY).icon(UiIcon.SEARCH).onClick(this::search);
        addActor(field); addActor(clearButton); addActor(searchButton);
        field.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode != Input.Keys.ENTER) return false;
                if (!enterDown) { enterDown = true; search(); }
                event.stop(); return true;
            }
            @Override public boolean keyUp(InputEvent event, int keycode) {
                if (keycode != Input.Keys.ENTER) return false;
                enterDown = false; event.stop(); return true;
            }
        });
        field.addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (actor == field && !focused) enterDown = false;
            }
        });
        syncMetrics(); refreshControls();
    }

    public UiTextField getField() { return field; }
    public UiButton getClearButton() { return clearButton; }
    public UiButton getSearchButton() { return searchButton; }
    public String getText() { return field.getText(); }
    /** Programmatic updates remain available when interaction is disabled or read-only. */
    public void setText(String value) { requireNotChanging(); field.setText(value); }
    public UiSearchField text(String value) { setText(value); return this; }
    public UiSearchField placeholder(String value) {
        requireNotChanging(); field.placeholder(value); field.accessibleName(value == null ? "" : value); ui.requestRendering(); return this;
    }
    /** An empty caption keeps the default icon-only search action. */
    public UiSearchField searchText(String value) {
        requireNotChanging();
        String text = value == null ? "" : value;
        if (!searchButton.getText().equals(text)) { searchButton.setText(text); changed(); }
        return this;
    }
    public UiSearchField onChange(Consumer<String> listener) { change = listener; return this; }
    public UiSearchField onSearch(Consumer<String> listener) { search = listener; return this; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireNotChanging(); if (disabled == value) return;
        disabled = value; enterDown = false; refreshControls(); ui.requestRendering();
    }
    public boolean isReadOnly() { return readOnly; }
    /** Read-only text remains selectable and searchable; user clearing is disabled. */
    public UiSearchField readOnly(boolean value) {
        requireNotChanging(); if (readOnly == value) return this;
        readOnly = value; enterDown = false; refreshControls(); ui.requestRendering(); return this;
    }
    public void setReadOnly(boolean value) { readOnly(value); }

    /** Clears through the editor's full snapshot transaction, so a veto preserves undo and selection. */
    public boolean clearText() {
        requireNotChanging();
        if (disabled || readOnly || getText().isEmpty() || field.getComposingStart() >= 0) return false;
        field.setText("");
        boolean cleared = getText().isEmpty();
        if (cleared && getStage() != null) getStage().setKeyboardFocus(field);
        return cleared;
    }
    /** Searches the exact current value; no trimming or text mutation is implicit. */
    public boolean search() {
        requireNotChanging();
        if (disabled || field.getComposingStart() >= 0) return false;
        if (search != null) search.accept(getText());
        if (field.submitObserver != null) field.submitObserver.run();
        return true;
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
            refreshControls();
        }
        return accepted;
    }
    private void requireNotChanging() {
        if (changing) throw new IllegalStateException("Do not mutate search text during ChangeEvent; use onChange after acceptance");
    }
    private void refreshControls() {
        field.setDisabled(disabled); if (field.isReadOnly() != readOnly) field.readOnly(readOnly);
        clearButton.setDisabled(disabled || readOnly || getText().isEmpty()); searchButton.setDisabled(disabled);
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void syncMetrics() {
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale();
        Locale nextLocale = ui.localization().getLocale();
        if (locale == null || !locale.equals(nextLocale)) {
            locale = nextLocale;
            if (clearButton != null) clearButton.accessibleName(ui.tr("input.clear"));
            if (searchButton != null) searchButton.accessibleName(ui.tr("input.search"));
        }
        if (generation != fontGeneration || spacing != spacingScale) {
            fontGeneration = generation; spacingScale = spacing; invalidateHierarchy();
        }
    }
    private void measure() {
        syncMetrics(); if (!measureDirty) return;
        prefHeight = Math.max(field.getPrefHeight(), Math.max(36, 13 * ui.fonts().getScaleMultiplier() + 18));
        clearWidth = Math.max(prefHeight, clearButton.getPrefWidth());
        searchWidth = Math.max(prefHeight, searchButton.getPrefWidth());
        actualGap = ui.metrics().gap(6);
        prefWidth = 220 + clearWidth + searchWidth + actualGap * 2;
        measureDirty = false; measurementCount++;
    }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override public void act(float delta) { syncMetrics(); super.act(delta); refreshControls(); }
    @Override public void validate() { syncMetrics(); super.validate(); }
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { measure(); return 60 + clearWidth + searchWidth + actualGap * 2; }
    @Override public float getMinHeight() { return getPrefHeight(); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidate(); }
    @Override public void setVisible(boolean value) { if (!value) enterDown = false; super.setVisible(value); }
    @Override protected void setStage(Stage stage) { if (getStage() != stage) enterDown = false; super.setStage(stage); }
    @Override public void layout() {
        measure(); layoutCount++;
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight());
        float gap = Math.min(actualGap, width / 4), buttons = clearWidth + searchWidth;
        float scale = buttons == 0 ? 1 : Math.min(1, Math.max(0, width - gap * 2) / buttons);
        float clear = clearWidth * scale, search = searchWidth * scale, editor = Math.max(0, width - clear - search - gap * 2);
        field.setBounds(0, 0, editor, height);
        clearButton.setBounds(editor + gap, 0, clear, height);
        searchButton.setBounds(editor + gap * 2 + clear, 0, search, height);
        field.validate(); clearButton.validate(); searchButton.validate();
    }

    private final class SearchEditor extends UiTextField {
        Consumer<String> changeObserver;
        Runnable submitObserver;
        SearchEditor(String placeholder) {
            super(UiSearchField.this.ui, placeholder);
            super.onSubmit(() -> { if (!enterDown) UiSearchField.this.search(); });
        }
        @Override public UiTextField onChange(Consumer<String> value) { changeObserver = value; return this; }
        @Override public UiTextField onSubmit(Runnable value) { submitObserver = value; return this; }
        @Override public void setText(String value) {
            requireNotChanging(); super.setText(value);
        }
        @Override public boolean fire(Event event) {
            if (event instanceof ChangeListener.ChangeEvent) return !emitChange();
            return super.fire(event);
        }
    }
}
