package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * A wrapping collection of removable tags followed by a real single-line editor.
 * Enter commits the draft; Backspace on an empty draft removes the last tag.
 * Membership changes emit a cancellable Scene2D ChangeEvent; draft edits remain
 * local to {@link #getField()} and do not masquerade as membership changes.
 */
public final class UiTagInput extends WidgetGroup {
    private final UiContext ui;
    private final UiTextField field;
    private final List<TagButton> buttons = new ArrayList<TagButton>();
    private List<String> tags = Collections.emptyList();
    private Consumer<List<String>> change;
    private boolean disabled, readOnly, error, changing;
    private int maxTags, rows;
    private float gap = 6, padding = 6, inputMinWidth = 120;
    private float prefWidth, prefHeight, measuredWidth = Float.NaN;
    private float inputX, inputTop, inputWidth, inputHeight;
    private boolean measurementDirty = true;
    private long generation = Long.MIN_VALUE, measurementCount, layoutCount;
    private float spacingScale = Float.NaN, paddingScale = Float.NaN;

    public UiTagInput(UiContext ui) { this(ui, ""); }
    public UiTagInput(UiContext ui, String placeholder) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false);
        setTouchable(Touchable.childrenOnly);
        field = new UiTextField(ui, placeholder).drawChrome(false);
        field.onSubmit(this::submitDraft);
        field.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (disabled || readOnly) return false;
                if (keycode == Input.Keys.BACKSPACE && field.getText().isEmpty()
                    && field.getComposingStart() < 0 && !tags.isEmpty()) {
                    removeTag(tags.get(tags.size() - 1));
                    event.stop();
                    return true;
                }
                return false;
            }
        });
        field.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (actor == field) event.stop();
            }
        });
        addActor(field);
    }

    /** Returns an immutable snapshot which remains unchanged after later edits. */
    public List<String> getTags() { return tags; }
    public UiTagInput tags(String... values) {
        if (values == null) throw new IllegalArgumentException("Tags are required");
        setTags(Arrays.asList(values)); return this;
    }
    /** Trims tags, ignores blanks, and keeps only the first of identical case-sensitive values. */
    public boolean setTags(Collection<String> values) {
        requireNotChanging();
        if (values == null) throw new IllegalArgumentException("Tags are required");
        LinkedHashSet<String> unique = new LinkedHashSet<String>();
        for (String value : values) {
            String clean = clean(value);
            if (!clean.isEmpty()) unique.add(clean);
        }
        if (maxTags > 0 && unique.size() > maxTags)
            throw new IllegalArgumentException("Tag count exceeds maxTags");
        return commit(new ArrayList<String>(unique), false);
    }
    /** Programmatic membership changes work even when user interaction is disabled. */
    public boolean addTag(String value) {
        requireNotChanging(); String clean = clean(value);
        if (clean.isEmpty() || tags.contains(clean) || maxTags > 0 && tags.size() >= maxTags) return false;
        List<String> next = new ArrayList<String>(tags); next.add(clean); return commit(next, false);
    }
    public boolean removeTag(String value) {
        requireNotChanging(); String clean = clean(value);
        if (!tags.contains(clean)) return false;
        List<String> next = new ArrayList<String>(tags); next.remove(clean); return commit(next, false);
    }
    public boolean clearTags() { requireNotChanging(); return commit(Collections.<String>emptyList(), false); }
    /** Commits a valid nonduplicate draft and clears it atomically with the accepted tag change. */
    public boolean submitDraft() {
        requireNotChanging();
        if (disabled || readOnly || field.getComposingStart() >= 0) return false;
        String value = clean(field.getText());
        if (value.isEmpty() || tags.contains(value) || maxTags > 0 && tags.size() >= maxTags) return false;
        List<String> next = new ArrayList<String>(tags); next.add(value); return commit(next, true);
    }
    private boolean commit(List<String> next, boolean clearDraft) {
        if (tags.equals(next)) return false;
        List<String> previous = tags;
        TextEditModel.Snapshot draft = field.model().checkpoint();
        boolean accepted = false;
        changing = true;
        try {
            tags = Collections.unmodifiableList(new ArrayList<String>(next));
            if (clearDraft) {
                // One membership transaction owns this clear. A separate field event
                // could otherwise veto the clear while accepting the new tag.
                field.model().setText(""); field.setSelection(0, 0);
            }
            accepted = WidgetSupport.changed(this);
        } finally {
            if (!accepted) {
                tags = previous;
                field.model().restore(draft);
                field.setSelection(field.model().getAnchor(), field.model().getCaret());
            }
            changing = false;
        }
        if (accepted) {
            syncButtons();
            if (change != null) change.accept(tags);
        }
        return accepted;
    }
    private void syncButtons() {
        for (int i = buttons.size() - 1; i >= 0; i--) {
            TagButton button = buttons.get(i);
            if (!tags.contains(button.value)) {
                if (getStage() != null && getStage().getKeyboardFocus() == button)
                    getStage().setKeyboardFocus(field);
                button.remove(); buttons.remove(i);
            }
        }
        for (int i = 0; i < tags.size(); i++) {
            String value = tags.get(i); TagButton found = null;
            for (int j = i; j < buttons.size(); j++) if (buttons.get(j).value.equals(value)) {
                found = buttons.remove(j); break;
            }
            if (found == null) { found = new TagButton(value); addActor(found); }
            buttons.add(i, found); found.setZIndex(i);
        }
        field.toFront();
        refreshControls(); changed();
    }
    private final class TagButton extends UiButton {
        final String value;
        float placedX, placedTop, placedWidth, placedHeight;
        TagButton(String value) {
            super(UiTagInput.this.ui, value, Variant.SECONDARY); this.value = value;
            trailingIcon(UiIcon.CLOSE);
            accessibleName(value);
            onClick(() -> { if (!disabled && !readOnly) removeTag(value); });
        }
        @Override public float getPrefHeight() { return Math.max(super.getPrefHeight(), 13 * ui.fonts().getScaleMultiplier() + 18); }
    }

    public UiTagInput onChange(Consumer<List<String>> listener) { change = listener; return this; }
    /** The live editor is never detached when membership changes, preserving its IME session. */
    public UiTextField getField() { return field; }
    public String getDraft() { return field.getText(); }
    public void setDraft(String value) { requireNotChanging(); field.setText(value); }
    public UiTagInput draft(String value) { setDraft(value); return this; }
    public UiTagInput placeholder(String value) { field.placeholder(value); ui.requestRendering(); return this; }
    public UiButton getTagButton(String value) {
        for (int i = 0; i < buttons.size(); i++) if (buttons.get(i).value.equals(value)) return buttons.get(i);
        return null;
    }
    /** Zero means unlimited; reducing the limit below the current count is rejected atomically. */
    public UiTagInput maxTags(int value) {
        requireNotChanging();
        if (value < 0 || value > 0 && value < tags.size()) throw new IllegalArgumentException("Invalid tag limit");
        maxTags = value; return this;
    }
    public int getMaxTags() { return maxTags; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireNotChanging(); if (disabled == value) return;
        disabled = value; refreshControls(); ui.requestRendering();
    }
    public boolean isReadOnly() { return readOnly; }
    public UiTagInput readOnly(boolean value) {
        requireNotChanging(); if (readOnly != value) { readOnly = value; refreshControls(); ui.requestRendering(); } return this;
    }
    private void refreshControls() {
        field.setDisabled(disabled); field.readOnly(readOnly);
        for (int i = 0; i < buttons.size(); i++) buttons.get(i).setDisabled(disabled || readOnly);
    }
    public UiTagInput error(boolean value) { if (error != value) { error = value; ui.requestRendering(); } return this; }
    public boolean hasError() { return error; }
    public UiTagInput gap(float value) { nonnegative(value); if (gap != value) { gap = value; changed(); } return this; }
    public UiTagInput pad(float value) { nonnegative(value); if (padding != value) { padding = value; changed(); } return this; }
    public UiTagInput inputMinWidth(float value) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException("Input width must be finite and positive");
        if (inputMinWidth != value) { inputMinWidth = value; changed(); } return this;
    }
    public int getRowCount() { measure(); return rows; }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }
    private void requireNotChanging() {
        if (changing) throw new IllegalStateException("Do not mutate tags inside ChangeEvent; use onChange after acceptance");
    }
    private static String clean(String value) {
        if (value == null) throw new IllegalArgumentException("A tag must not be null");
        String clean = value.trim();
        for (int i = 0; i < clean.length(); i++)
            if (Character.isISOControl(clean.charAt(i))) throw new IllegalArgumentException("Tags must be single-line text");
        return clean;
    }
    private static void nonnegative(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Spacing must be finite and nonnegative");
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void syncMetrics() {
        long next = ui.fonts().generation();
        float spacing = ui.metrics().getSpacingScale(), pad = ui.metrics().getPaddingScale();
        if (next != generation || spacing != spacingScale || pad != paddingScale) {
            generation = next; spacingScale = spacing; paddingScale = pad; invalidateHierarchy();
        }
    }
    private void measure() {
        syncMetrics(); if (!measurementDirty) return;
        float pad = ui.metrics().padding(padding), space = ui.metrics().gap(gap);
        float available = Math.max(0, (getWidth() > 0 ? getWidth() : 280) - pad * 2);
        float used = 0, rowHeight = 0, top = pad, natural = 0;
        int rowStart = 0;
        rows = 1;
        for (int i = 0; i < buttons.size(); i++) {
            TagButton button = buttons.get(i);
            float width = Math.min(available, button.getPrefWidth()), height = button.getPrefHeight();
            natural += (i == 0 ? 0 : space) + button.getPrefWidth();
            if (i > rowStart && used + space + width > available + .001f) {
                finishRow(rowStart, i, top, rowHeight);
                top += rowHeight + space; rowStart = i; used = rowHeight = 0; rows++;
            }
            button.placedX = pad + used + (i == rowStart ? 0 : space);
            button.placedWidth = width; button.placedHeight = height;
            used += (i == rowStart ? 0 : space) + width; rowHeight = Math.max(rowHeight, height);
        }
        inputHeight = field.getPrefHeight();
        float inputMinimum = Math.min(available, inputMinWidth);
        if (buttons.size() > rowStart && used + space + inputMinimum > available + .001f) {
            finishRow(rowStart, buttons.size(), top, rowHeight);
            top += rowHeight + space; rowStart = buttons.size(); used = rowHeight = 0; rows++;
        }
        inputX = pad + used + (buttons.size() == rowStart ? 0 : space);
        inputWidth = Math.max(0, available - (inputX - pad));
        rowHeight = Math.max(rowHeight, inputHeight);
        finishRow(rowStart, buttons.size(), top, rowHeight);
        inputTop = top + (rowHeight - inputHeight) * .5f;
        prefHeight = top + rowHeight + pad;
        prefWidth = Math.max(220, Math.min(560, natural + (buttons.isEmpty() ? 0 : space) + inputMinWidth + pad * 2));
        measurementDirty = false; measuredWidth = getWidth(); measurementCount++;
    }
    private void finishRow(int from, int to, float top, float height) {
        for (int i = from; i < to; i++) {
            TagButton button = buttons.get(i);
            button.placedTop = top + (height - button.placedHeight) * .5f;
        }
    }
    @Override public void invalidate() { super.invalidate(); measurementDirty = true; }
    @Override protected void sizeChanged() { super.sizeChanged(); if (measuredWidth != getWidth()) invalidateHierarchy(); }
    @Override public void act(float delta) { syncMetrics(); super.act(delta); }
    @Override public void validate() { syncMetrics(); super.validate(); }
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { return 0; }
    /** All wrapped tag rows and the editor remain usable at the advertised minimum. */
    @Override public float getMinHeight() { return getPrefHeight(); }
    @Override public void layout() {
        measure(); layoutCount++;
        for (int i = 0; i < buttons.size(); i++) {
            TagButton button = buttons.get(i);
            button.setBounds(button.placedX, getHeight() - button.placedTop - button.placedHeight, button.placedWidth, button.placedHeight);
            button.validate();
        }
        field.setBounds(inputX, getHeight() - inputTop - inputHeight, inputWidth, inputHeight); field.validate();
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (disabled ? .6f : 1);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_CONTROL, ui.theme().control, alpha);
        boolean focused = getStage() != null && getStage().getKeyboardFocus() != null
            && getStage().getKeyboardFocus().isDescendantOf(this);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_CONTROL, 1,
            error ? ui.theme().danger : focused ? ui.theme().accent : ui.theme().border, alpha);
        super.draw(batch, parentAlpha);
    }
}
