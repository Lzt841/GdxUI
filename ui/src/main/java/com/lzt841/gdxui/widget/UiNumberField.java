package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import java.util.function.Consumer;

/** A compact numeric editor with integrated steppers and bounded, precise changes. */
public class UiNumberField extends WidgetGroup implements Layout {
    private final UiContext ui;
    private final UiTextField editor;
    private final UiButton decrement, increment;
    private float min, max, step, value;
    private float repeatElapsed;
    private int repeatDirection;
    private boolean repeated;
    private boolean compactSteppers;
    private Consumer<Float> change;

    public UiNumberField(UiContext ui, float min, float max, float step, float value) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        range(min, max, step);
        this.value = clampValue(value);
        setTouchable(Touchable.childrenOnly);

        editor = new UiTextField(ui, ui.tr("input.number"))
            .text(format(this.value)).drawChrome(false)
            .keyboardType(Input.OnscreenKeyboardType.NumberPad).autocorrect(false)
            // Keep the editable text in the center lane, with a stepper on
            // each side. The filter also applies to paste and native IME
            // updates through UiTextField's whole-document edit guard.
            .inputFilter(UiNumberField::isNumericText);
        decrement = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.MINUS);
        increment = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.PLUS);
        decrement.onClick(() -> { if (!repeated) stepBy(-1); repeated = false; });
        increment.onClick(() -> { if (!repeated) stepBy(1); repeated = false; });
        addActor(editor);
        addActor(decrement);
        addActor(increment);

        editor.onChange(text -> {
            try {
                if (text == null || text.trim().isEmpty() || "-".equals(text.trim()) || ".".equals(text.trim())) {
                    editor.error(false);
                    return;
                }
                float parsed = Float.parseFloat(text.trim());
                if (!Float.isFinite(parsed) || parsed < UiNumberField.this.min || parsed > UiNumberField.this.max) {
                    editor.error(true);
                    return;
                }
                editor.error(false);
                commit(parsed);
            } catch (NumberFormatException invalid) {
                editor.error(!text.isEmpty());
            }
        });
        editor.onSubmit(this::normalize);
        editor.addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor, boolean focused) {
                if (!focused && actor == editor) normalize();
            }
        });
        editor.addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (editor.isDisabled()) return false;
                if (keycode == Input.Keys.UP || keycode == Input.Keys.PAGE_UP) { stepBy(keycode == Input.Keys.PAGE_UP ? 10 : 1); return true; }
                if (keycode == Input.Keys.DOWN || keycode == Input.Keys.PAGE_DOWN) { stepBy(keycode == Input.Keys.PAGE_DOWN ? -10 : -1); return true; }
                return false;
            }
        });
        updateButtons();
        setSize(getPrefWidth(), getPrefHeight());
    }

    private void range(float minimum, float maximum, float increment) {
        if (!Float.isFinite(minimum) || !Float.isFinite(maximum) || maximum < minimum
            || !Float.isFinite(increment) || increment <= 0)
            throw new IllegalArgumentException("Number field requires finite min <= max and step > 0");
        min = minimum; max = maximum; step = increment;
    }

    private float clampValue(float proposed) {
        if (!Float.isFinite(proposed)) return min;
        return MathUtils.clamp(proposed, min, max);
    }

    static String format(float value) {
        if (value == (long)value) return Long.toString((long)value);
        // Widening a float to double first exposes its binary approximation
        // (0.1f becomes 0.10000000149...). Use its shortest decimal instead.
        return new java.math.BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    /** Accept complete numeric text plus the transient states used while typing. */
    private static boolean isNumericText(String text) {
        if (text == null || text.isEmpty() || "-".equals(text) || ".".equals(text) || "-.".equals(text)) return true;
        int start = text.charAt(0) == '-' ? 1 : 0;
        if (start == text.length()) return true;
        boolean dot = false, digit = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') { digit = true; continue; }
            if (c == '.' && !dot) { dot = true; continue; }
            return false;
        }
        return digit || dot;
    }

    private void normalize() {
        editor.setText(format(value));
        editor.error(false);
        updateButtons();
    }

    private void commit(float proposed) {
        float next = clampValue(proposed);
        if (Float.compare(value, next) == 0) { updateButtons(); return; }
        float previous = value;
        value = next;
        if (!WidgetSupport.changed(this)) value = previous;
        else if (change != null) change.accept(value);
        updateButtons();
    }

    private void stepBy(int count) {
        if (editor.isDisabled() || editor.isReadOnly() || count == 0) return;
        commit(steppedValue(value, min, max, step, count));
        normalize();
    }

    static float steppedValue(float value, float min, float max, float step, int count) {
        if (count == 0) return value;
        double index = ((double)value - min) / step;
        double tolerance = Math.min(.001d, Math.ulp((float)index) * 2d);
        // Typed values may fall between step ticks. Always take the next tick
        // in the requested direction instead of skipping it by rounding first.
        double base = count > 0 ? Math.floor(index + tolerance) : Math.ceil(index - tolerance);
        double next = (double)min + (base + count) * step;
        return (float)Math.max(min, Math.min(max, next));
    }

    private void updateButtons() {
        boolean locked = editor.isDisabled() || editor.isReadOnly();
        boolean decrementDisabled = value <= min || locked, incrementDisabled = value >= max || locked;
        if (decrement.isDisabled() != decrementDisabled) decrement.setDisabled(decrementDisabled);
        if (increment.isDisabled() != incrementDisabled) increment.setDisabled(incrementDisabled);
    }

    @Override public void layout() {
        float width = getWidth(), height = getHeight();
        float side = stepperSide(height, compactSteppers);
        float y = Math.max(0, (height - side) * .5f);
        editor.setBounds(0, 0, width, height);
        decrement.setBounds(3, y, side, side);
        increment.setBounds(Math.max(0, width - side - 3), y, side, side);
        float inset = textInset(width, height, compactSteppers);
        editor.leadingInset(inset).trailingInset(inset);
        editor.centeredText(true);
    }

    static float editorTextLaneWidth(float width, float height, boolean compactSteppers) {
        return Math.max(0, width - 24 - 2 * textInset(width, height, compactSteppers));
    }

    private static float stepperSide(float height, boolean compactSteppers) {
        return compactSteppers ? Math.min(20, Math.max(18, height - 6)) : Math.min(34, Math.max(28, height - 6));
    }

    private static float textInset(float width, float height, boolean compactSteppers) {
        float side = stepperSide(height, compactSteppers);
        return Math.min(Math.max(0, width * .5f - 8), side + (compactSteppers ? 4 : 10));
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        applyTransform(batch, computeTransform());
        float alpha = parentAlpha * getColor().a;
        ui.renderer().roundRect(batch, 0, 0, getWidth(), getHeight(), 7,
            editor.isReadOnly() ? ui.theme().surfaceAlt : ui.theme().control, alpha);
        drawChildren(batch, parentAlpha);
        batch.flush();
        ui.renderer().border(batch, 0, 0, getWidth(), getHeight(), 7, 1,
            editor.hasError() ? ui.theme().danger : editor.isFocused() ? ui.theme().accent
                : isDisabled() ? ui.theme().border : ui.theme().border, alpha);
        resetTransform(batch);
    }

    @Override public void act(float delta) {
        super.act(delta);
        // editor() remains public; mirror its read-only state even when an
        // application changes it directly rather than using this wrapper.
        updateButtons();
        int direction = decrement.isPressed() ? -1 : increment.isPressed() ? 1 : 0;
        if (direction != repeatDirection) {
            repeatDirection = direction;
            repeatElapsed = 0;
            if (direction != 0) repeated = false;
        }
        if (repeatDirection == 0 || isDisabled()) return;
        repeatElapsed += Math.max(0, delta);
        float delay = repeated ? .075f : .45f;
        if (repeatElapsed >= delay) {
            repeated = true;
            repeatElapsed = 0;
            stepBy(repeatDirection);
        }
    }

    public UiTextField editor() { return editor; }
    public UiButton decrementButton() { return decrement; }
    public UiButton incrementButton() { return increment; }
    public float getValue() { return value; }
    public float getMinimum() { return min; }
    public float getMaximum() { return max; }
    public float getStep() { return step; }
    public UiNumberField setValue(float proposed) { commit(proposed); normalize(); return this; }
    /** Uses smaller steppers for narrow numeric fields while preserving an editable text lane. */
    public UiNumberField compactSteppers(boolean compact) {
        if (compactSteppers != compact) {
            compactSteppers = compact;
            invalidateHierarchy();
            invalidate();
        }
        return this;
    }
    public UiNumberField setRange(float minimum, float maximum) {
        range(minimum, maximum, step);
        value = clampValue(value); normalize(); return this;
    }
    public UiNumberField setStep(float increment) { range(min, max, increment); return this; }
    public UiNumberField onChange(Consumer<Float> listener) { change = listener; return this; }
    public UiNumberField readOnly(boolean readOnly) { editor.readOnly(readOnly); updateButtons(); ui.requestRendering(); return this; }
    public boolean isReadOnly() { return editor.isReadOnly(); }
    public void setDisabled(boolean disabled) { editor.setDisabled(disabled); decrement.setDisabled(disabled || value <= min); increment.setDisabled(disabled || value >= max); }
    public boolean isDisabled() { return editor.isDisabled(); }
    @Override public float getPrefWidth() { return 180; }
    @Override public float getPrefHeight() { return 40; }
}
