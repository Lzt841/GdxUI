package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.layout.UiFlexLayout;
import com.lzt841.gdxui.layout.UiWrapLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Mutation-only bookkeeping shared by the two keyed choice groups. */
abstract class UiChoiceGroupSupport extends WidgetGroup {
    protected final UiContext ui;
    protected final LinkedHashMap<String, UiControl> controls = new LinkedHashMap<String, UiControl>();
    protected final Map<String, Boolean> disabledOptions = new LinkedHashMap<String, Boolean>();
    private final UiWrapLayout wrapping;
    private final UiFlexLayout column;
    private WidgetGroup content;
    protected boolean syncing, updating;
    private boolean disabled, readOnly, vertical;
    private float horizontalGap = 16, verticalGap = 4;
    private long fontGeneration = Long.MIN_VALUE;
    private float spacingScale = Float.NaN;
    private boolean[] visibilityStates = new boolean[0];

    UiChoiceGroupSupport(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false); setTouchable(Touchable.childrenOnly);
        wrapping = new UiWrapLayout(ui).gap(horizontalGap, verticalGap);
        column = new UiFlexLayout(ui).vertical().gap(verticalGap);
        content = wrapping; addActor(content);
        // Children are presentation controls. The group emits one atomic change
        // event after every affected control and the keyed value are consistent.
        addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent && event.getTarget() != this) {
                event.stop();
                return true;
            }
            return false;
        });
    }

    protected final void checkKey(String key) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("A nonempty option key is required");
    }
    protected final void requireKey(String key) {
        if (!controls.containsKey(key)) throw new IllegalArgumentException("Unknown option: " + key);
    }
    protected final void addControl(String key, UiControl control) {
        requireMutable();
        checkKey(key);
        if (controls.containsKey(key)) throw new IllegalArgumentException("Duplicate option key: " + key);
        controls.put(key, control); disabledOptions.put(key, false);
        addToContent(control); refreshEnabled(key); changed();
    }
    protected final void replaceControl(String key, UiControl control) {
        requireMutable();
        requireKey(key);
        UiControl old = controls.put(key, control);
        boolean focused = old.isFocused(); old.remove();
        // Rebuild only on an explicit label mutation, preserving option order.
        rebuildContent(); refreshEnabled(key);
        if (focused && control.isFocusable() && getStage() != null) getStage().setKeyboardFocus(control);
        changed();
    }
    protected final void removeControl(String key) {
        requireMutable();
        UiControl old = controls.remove(key);
        if (old != null) { disabledOptions.remove(key); old.remove(); changed(); }
    }
    protected final void clearControls() {
        requireMutable();
        controls.clear(); disabledOptions.clear(); content.clearChildren(); changed();
    }
    protected final UiControl control(String key) { requireKey(key); return controls.get(key); }
    public final int getOptionCount() { return controls.size(); }
    public final List<String> getOptionKeys() { return Collections.unmodifiableList(new ArrayList<String>(controls.keySet())); }
    public final boolean isDisabled() { return disabled; }
    public final boolean isReadOnly() { return readOnly; }
    public final boolean isVertical() { return vertical; }
    public final void setDisabled(boolean value) {
        if (disabled == value) return;
        requireMutable();
        disabled = value; for (String key : controls.keySet()) refreshEnabled(key); ui.requestRendering();
    }
    public final void setReadOnly(boolean value) {
        if (readOnly == value) return;
        requireMutable();
        readOnly = value;
        for (UiControl control : controls.values()) control.setFocusable(!readOnly);
        if (readOnly && getStage() != null) getStage().unfocus(this);
        ui.requestRendering();
    }
    protected final void optionDisabledValue(String key, boolean value) {
        requireKey(key);
        if (disabledOptions.get(key) == value) return;
        requireMutable();
        disabledOptions.put(key, value); refreshEnabled(key); ui.requestRendering();
    }
    public final boolean isOptionDisabled(String key) { requireKey(key); return disabledOptions.get(key); }
    protected final boolean userCanChange(String key) { return !readOnly && !disabled && !disabledOptions.get(key); }
    private void refreshEnabled(String key) {
        UiControl control = controls.get(key);
        control.setDisabled(disabled || disabledOptions.get(key)); control.setFocusable(!readOnly);
    }
    protected final void orientation(boolean value) {
        if (vertical == value) return;
        requireMutable();
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        vertical = value; content.remove(); content = vertical ? column : wrapping; addActor(content);
        rebuildContent(); changed();
        if (focus != null && focus.getStage() == getStage() && getStage() != null) getStage().setKeyboardFocus(focus);
    }
    protected final void gaps(float horizontal, float vertical) {
        if (!Float.isFinite(horizontal) || horizontal < 0 || !Float.isFinite(vertical) || vertical < 0)
            throw new IllegalArgumentException("Gaps must be finite and nonnegative");
        if (horizontalGap == horizontal && verticalGap == vertical) return;
        requireMutable();
        horizontalGap = horizontal; verticalGap = vertical;
        wrapping.gap(horizontal, vertical); column.gap(vertical); changed();
    }
    private void addToContent(UiControl control) { if (vertical) column.add(control); else wrapping.add(control); }
    private void rebuildContent() {
        // Clearing may unfocus existing controls; retain an existing focus when
        // switching only the layout direction.
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        content.clearChildren();
        for (UiControl control : controls.values()) addToContent(control);
        if (focus != null && focus.getStage() == getStage() && getStage() != null) getStage().setKeyboardFocus(focus);
    }
    protected final void changed() { invalidateHierarchy(); ui.requestRendering(); }
    protected final void requireMutable() {
        if (updating) throw new IllegalStateException("Do not mutate choices during their ChangeEvent");
    }
    private void syncMetrics() {
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale();
        boolean visibilityChanged = visibilityStates.length != content.getChildren().size;
        if (visibilityChanged) visibilityStates = new boolean[content.getChildren().size];
        for (int i = 0; i < visibilityStates.length; i++) {
            boolean visible = content.getChildren().get(i).isVisible();
            if (visibilityStates[i] != visible) { visibilityStates[i] = visible; visibilityChanged = true; }
        }
        if (generation != fontGeneration || spacingScale != spacing || visibilityChanged) {
            fontGeneration = generation; spacingScale = spacing; invalidateHierarchy();
        }
    }
    @Override public void act(float delta) { syncMetrics(); super.act(delta); }
    @Override public void validate() { syncMetrics(); super.validate(); }
    @Override public float getMinWidth() { return 0; }
    /** Preserve the measured touch-target rows at the currently assigned width. */
    @Override public float getMinHeight() { return getPrefHeight(); }
    @Override public float getPrefWidth() { syncMetrics(); return ((Layout)content).getPrefWidth(); }
    @Override public float getPrefHeight() { syncMetrics(); content.setWidth(Math.max(0, getWidth())); return ((Layout)content).getPrefHeight(); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() { content.setBounds(0, 0, getWidth(), getHeight()); ((Layout)content).validate(); }
}
