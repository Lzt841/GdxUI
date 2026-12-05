package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A labeled field with optional help, required validation and a custom validator.
 * Wide items place the label beside their field; narrow items stack it above.
 * Validation starts explicitly and then follows accepted Scene2D change events.
 */
public final class UiFormItem extends WidgetGroup {
    private final UiContext ui;
    private final Actor field;
    private final UiLabel label;
    private final UiLabel requiredLabel;
    private final UiLabel message;
    private Supplier<String> value;
    private Function<String, String> validator;
    private String help = "", error = "", requiredMessage = "This field is required";
    private String validatedValue;
    private boolean required, validationAttempted, validateOnChange = true;
    private float labelWidth = 124, breakpoint = 420;
    private float measuredHeight;

    public UiFormItem(UiContext ui, String label, Actor field) {
        if (ui == null || field == null) throw new IllegalArgumentException("Context and field are required");
        this.ui = ui;
        this.field = field;
        this.label = new UiLabel(ui, label, UiTokens.FONT_BODY).medium().wrap(true);
        requiredLabel = new UiLabel(ui, "*", UiTokens.FONT_BODY) {
            @Override public void draw(Batch batch, float parentAlpha) {
                color(ui.theme().danger); super.draw(batch, parentAlpha);
            }
        };
        message = new UiLabel(ui, "", UiTokens.FONT_LABEL) {
            @Override public void draw(Batch batch, float parentAlpha) {
                color(hasError() ? ui.theme().danger : ui.theme().muted);
                super.draw(batch, parentAlpha);
            }
        }.wrap(true);
        requiredLabel.setVisible(false);
        message.setVisible(false);
        setTransform(false);
        setTouchable(Touchable.childrenOnly);
        addActor(this.label); addActor(requiredLabel); addActor(field); addActor(message);
        if (field instanceof UiTextField) value = () -> ((UiTextField)field).getText();
        else if (field instanceof UiTextArea) value = () -> ((UiTextArea)field).getText();
        else if (field instanceof UiSelect) value = () -> ((UiSelect)field).getSelected();
        addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (validateOnChange && validationAttempted && (actor == field || actor.isDescendantOf(field))) {
                    // Change listeners run before the value setter knows whether
                    // a later listener vetoes it. Recheck during act instead.
                    pendingValidation = true;
                    ui.requestRendering();
                }
            }
        });
    }

    private boolean pendingValidation;

    public Actor getField() { return field; }
    public String getLabel() { return label.getText(); }
    public UiFormItem label(String text) { label.localize(null); label.setText(text); invalidateHierarchy(); return this; }
    /** Binds the label to the same live localization catalog used by UiLabel. */
    public UiFormItem localizeLabel(String key) { label.localize(key); invalidateHierarchy(); return this; }
    /** Supplies the text validated by required/custom rules for any custom field actor. */
    public UiFormItem value(Supplier<String> supplier) {
        if (supplier == null) throw new IllegalArgumentException("Value supplier is required");
        value = supplier; validatedValue = null; return this;
    }
    public UiFormItem required(boolean value) {
        required = value; requiredLabel.setVisible(value); invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public boolean isRequired() { return required; }
    public UiFormItem requiredMessage(String message) {
        if (message == null || message.trim().isEmpty()) throw new IllegalArgumentException("Required message must not be blank");
        requiredMessage = message; return this;
    }
    /** Returns null/empty for success, or a displayable error message for failure. */
    public UiFormItem validator(Function<String, String> validator) { this.validator = validator; return this; }
    public UiFormItem help(String text) { help = text == null ? "" : text; syncMessage(); return this; }
    public String getHelp() { return help; }
    public String getError() { return error; }
    public boolean hasError() { return !error.isEmpty(); }
    public boolean hasValidated() { return validationAttempted; }
    public String getMessage() { return hasError() ? error : help; }
    public UiFormItem validateOnChange(boolean enabled) { validateOnChange = enabled; pendingValidation = false; return this; }
    public UiFormItem labelWidth(float width) { labelWidth = positive(width, "Label width"); invalidateHierarchy(); return this; }
    public UiFormItem breakpoint(float width) { breakpoint = positive(width, "Breakpoint"); invalidateHierarchy(); return this; }
    public boolean isStacked() { return getWidth() < breakpoint || getWidth() < labelColumn() + ui.metrics().gap(12) + 120; }

    /** Validates the current value without modifying it or accepting rejected changes. */
    public boolean validateValue() {
        if (value == null && (required || validator != null))
            throw new IllegalStateException("Custom form fields need a value(Supplier<String>) before validation");
        pendingValidation = false;
        validationAttempted = true;
        String current = currentValue();
        String failure = required && current.trim().isEmpty() ? requiredMessage
            : validator == null ? null : validator.apply(current);
        validatedValue = current;
        showError(failure);
        return !hasError();
    }

    /** Clears feedback only; the field value and configured rules are retained. */
    public void resetValidation() {
        validationAttempted = false; pendingValidation = false; validatedValue = null; showError(null);
    }

    /** Supplies server-side feedback while preserving the current field value. */
    public UiFormItem error(String text) {
        validationAttempted = true; pendingValidation = false;
        validatedValue = currentValue();
        showError(text); return this;
    }

    private void showError(String text) {
        error = text == null ? "" : text;
        if (field instanceof UiTextField) ((UiTextField)field).error(hasError());
        syncMessage();
    }

    private void syncMessage() {
        String text = getMessage();
        boolean visible = !text.isEmpty();
        boolean textChanged = !text.equals(message.getText());
        boolean visibilityChanged = message.isVisible() != visible;
        if (textChanged) message.setText(text);
        if (visibilityChanged) message.setVisible(visible);
        // UiLabel already invalidates its ancestors when its text changes.
        // Validation that leaves the displayed feedback unchanged needs no
        // layout pass, even when it follows every accepted text edit.
        if (visibilityChanged && !textChanged) invalidateHierarchy();
        ui.requestRendering();
    }

    private String currentValue() {
        String current = value == null ? "" : value.get();
        return current == null ? "" : current;
    }

    boolean participatesInValidation() {
        return isVisible() && field.isVisible() && (!(field instanceof UiControl) || !((UiControl)field).isDisabled());
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (pendingValidation) {
            pendingValidation = false;
            // A bubbled event may have been vetoed after our listener ran.
            // Only revalidate when the committed value actually differs from
            // the value associated with the existing feedback. This also keeps
            // server errors intact after a rejected edit.
            if (validateOnChange && validationAttempted && participatesInValidation()
                && value != null && !currentValue().equals(validatedValue)) validateValue();
        }
    }

    private float labelColumn() { return labelWidth * ui.fonts().getScaleMultiplier(); }
    private boolean hasLabel() { return required || !label.getText().isEmpty(); }
    private float measure(boolean place) {
        float width = Math.max(0, getWidth());
        boolean stacked = isStacked();
        float horizontalGap = ui.metrics().gap(12), verticalGap = ui.metrics().gap(6);
        float captionWidth = hasLabel() ? (stacked ? width : Math.min(width, labelColumn())) : 0;
        float fieldX = !stacked && hasLabel() ? Math.min(width, captionWidth + horizontalGap) : 0;
        float fieldWidth = Math.max(0, width - fieldX);
        float starWidth = required ? Math.min(captionWidth, requiredLabel.getPrefWidth()) : 0;
        float starGap = required && !label.getText().isEmpty() ? Math.min(Math.max(0, captionWidth - starWidth), ui.metrics().gap(4)) : 0;
        label.setWidth(Math.max(0, captionWidth - starWidth - starGap));
        float captionHeight = hasLabel() ? Math.max(label.getText().isEmpty() ? 0 : label.getPrefHeight(), required ? requiredLabel.getPrefHeight() : 0) : 0;
        field.setWidth(fieldWidth);
        float fieldHeight = field instanceof Layout ? ((Layout)field).getPrefHeight() : field.getHeight();
        fieldHeight = Math.max(0, fieldHeight);
        message.setWidth(fieldWidth);
        float messageHeight = message.isVisible() ? message.getPrefHeight() : 0;
        float bodyHeight = stacked && hasLabel() ? captionHeight + verticalGap + fieldHeight : Math.max(captionHeight, fieldHeight);
        float total = bodyHeight + (message.isVisible() ? verticalGap + messageHeight : 0);
        if (place) {
            float top = getHeight();
            float captionTop = stacked ? top : top - Math.max(0, (Math.min(fieldHeight, 36) - captionHeight) * .5f);
            requiredLabel.setBounds(0, captionTop - captionHeight, starWidth, captionHeight);
            label.setBounds(starWidth + starGap, captionTop - captionHeight, label.getWidth(), captionHeight);
            float fieldTop = stacked && hasLabel() ? top - captionHeight - verticalGap : top;
            field.setBounds(fieldX, fieldTop - fieldHeight, fieldWidth, fieldHeight);
            message.setBounds(fieldX, top - total, fieldWidth, messageHeight);
            label.validate(); requiredLabel.validate(); message.validate();
            if (field instanceof Layout) ((Layout)field).validate();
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
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getPrefHeight() { return measure(false); }
    private static float positive(float value, String name) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0)
            throw new IllegalArgumentException(name + " must be finite and positive");
        return value;
    }
}
