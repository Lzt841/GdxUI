package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A vertical, responsive collection of labeled fields and their validation rules. */
public final class UiForm extends WidgetGroup {
    private final UiContext ui;
    private float gap = 16, labelWidth = 124, breakpoint = 420, measuredHeight;
    private boolean focusFirstError = true;

    public UiForm(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false); setTouchable(Touchable.childrenOnly);
    }

    public UiForm addItem(UiFormItem item) {
        if (item == null) throw new IllegalArgumentException("Form item is required");
        item.labelWidth(labelWidth).breakpoint(breakpoint);
        addActor(item); invalidateHierarchy(); return this;
    }
    public UiForm gap(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0)
            throw new IllegalArgumentException("Gap must be finite and nonnegative");
        gap = value; invalidateHierarchy(); return this;
    }
    public UiForm labelWidth(float width) {
        labelWidth = positive(width, "Label width");
        for (UiFormItem item : getItems()) item.labelWidth(width);
        invalidateHierarchy(); return this;
    }
    public UiForm breakpoint(float width) {
        breakpoint = positive(width, "Breakpoint");
        for (UiFormItem item : getItems()) item.breakpoint(width);
        invalidateHierarchy(); return this;
    }
    public UiForm focusFirstError(boolean enabled) { focusFirstError = enabled; return this; }
    /** A read-only snapshot; removing an actor also removes it from validation. */
    public List<UiFormItem> getItems() {
        List<UiFormItem> items = new ArrayList<UiFormItem>();
        for (Actor actor : getChildren()) if (actor instanceof UiFormItem) items.add((UiFormItem)actor);
        return Collections.unmodifiableList(items);
    }

    /**
     * Checks every visible, enabled field and focuses the first failing control.
     * This is distinct from Scene2D's {@code validate()}, which performs layout.
     */
    public boolean validateForm() {
        UiFormItem first = null;
        for (UiFormItem item : getItems()) {
            if (item.participatesInValidation() && !item.validateValue() && first == null) first = item;
        }
        if (focusFirstError && first != null && getStage() != null && first.getField() instanceof UiControl) {
            UiControl control = (UiControl)first.getField();
            if (control.isFocusable()) getStage().setKeyboardFocus(control);
        }
        return first == null;
    }

    /** Clears all validation messages without clearing values or changing rules. */
    public void resetValidation() { for (UiFormItem item : getItems()) item.resetValidation(); }

    private float measure(boolean place) {
        float top = getHeight(), total = 0, spacing = ui.metrics().gap(gap);
        boolean first = true;
        for (Actor actor : getChildren()) {
            if (!actor.isVisible()) continue;
            if (!first) { total += spacing; top -= spacing; }
            first = false;
            actor.setWidth(Math.max(0, getWidth()));
            float height = Math.max(0, actor instanceof Layout ? ((Layout)actor).getPrefHeight() : actor.getHeight());
            if (place) {
                actor.setBounds(0, top - height, Math.max(0, getWidth()), height);
                if (actor instanceof Layout) ((Layout)actor).validate();
            }
            top -= height; total += height;
        }
        return total;
    }
    @Override public void layout() {
        float height = measure(true);
        if (Math.abs(measuredHeight - height) > .01f) {
            measuredHeight = height;
            if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy();
        }
    }
    @Override public void setVisible(boolean visible) {
        if (isVisible() == visible) return;
        super.setVisible(visible);
        invalidateHierarchy();
        if (ui != null) ui.requestRendering();
    }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override protected void childrenChanged() { super.childrenChanged(); invalidateHierarchy(); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getPrefHeight() { return measure(false); }
    private static float positive(float value, String name) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0)
            throw new IllegalArgumentException(name + " must be finite and positive");
        return value;
    }
}
