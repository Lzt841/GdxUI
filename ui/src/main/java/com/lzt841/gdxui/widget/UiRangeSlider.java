package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiTokens;
import java.util.function.BiConsumer;

/**
 * A stepped, two-thumb interval input. Space switches the active thumb; arrows,
 * Page Up/Down and Home/End adjust it. Tab remains available for focus traversal.
 * Both endpoints may coincide, but a thumb never moves past the other thumb.
 */
public final class UiRangeSlider extends UiControl implements UiGestureTarget {
    public enum Thumb { LOWER, UPPER }

    private final float min, max, step;
    private float lowerValue, upperValue;
    private Thumb activeThumb = Thumb.LOWER;
    private BiConsumer<Float, Float> change;
    private int activePointer = -1;
    private float downX, downY;
    private boolean horizontalDrag, verticalDrag;

    public UiRangeSlider(UiContext ui, float min, float max, float step, float lower, float upper) {
        super(ui);
        if (!(max > min) || !(step > 0) || Float.isInfinite(min)
            || Float.isInfinite(max) || Float.isInfinite(step))
            throw new IllegalArgumentException("Range slider requires finite min < max and step > 0");
        this.min = min;
        this.max = max;
        this.step = step;
        float first = snap(lower), second = snap(upper);
        lowerValue = Math.min(first, second);
        upperValue = Math.max(first, second);
        accessibleName("Range slider");
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled() || button != Input.Buttons.LEFT || activePointer != -1 || !containsPointer(x, y)) return false;
                activePointer = pointer;
                downX = x;
                downY = y;
                horizontalDrag = verticalDrag = false;
                setActiveThumb(nearestThumb(x));
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (isDisabled() || pointer != activePointer || verticalDrag) return;
                if (!horizontalDrag) {
                    float dx = x - downX, dy = y - downY;
                    if (dx * dx + dy * dy < 36f) return;
                    if (Math.abs(dy) > Math.abs(dx) * 1.12f) { verticalDrag = true; return; }
                    if (Math.abs(dx) <= Math.abs(dy) * 1.12f) return;
                    horizontalDrag = true;
                }
                updateFromPointer(x);
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                if (!event.isTouchFocusCancel() && !isDisabled() && !verticalDrag
                    && !horizontalDrag && containsPointer(x, y)) updateFromPointer(x);
                activePointer = -1;
                horizontalDrag = verticalDrag = false;
            }

            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled() || activePointer != -1) return false;
                double value = activeThumb == Thumb.LOWER ? lowerValue : upperValue;
                switch (keycode) {
                    case Input.Keys.SPACE:
                        setActiveThumb(activeThumb == Thumb.LOWER ? Thumb.UPPER : Thumb.LOWER);
                        return true;
                    case Input.Keys.LEFT: case Input.Keys.DOWN: updateActive(value - step); return true;
                    case Input.Keys.RIGHT: case Input.Keys.UP: updateActive(value + step); return true;
                    case Input.Keys.PAGE_DOWN: updateActive(value - (double)step * 10); return true;
                    case Input.Keys.PAGE_UP: updateActive(value + (double)step * 10); return true;
                    case Input.Keys.HOME: updateActive(activeThumb == Thumb.LOWER ? min : lowerValue); return true;
                    case Input.Keys.END: updateActive(activeThumb == Thumb.UPPER ? max : upperValue); return true;
                    default: return false;
                }
            }
        });
    }

    private float snap(double value) { return UiSlider.snapValue(value, min, max, step); }
    private float inset() { return Math.min(7, Math.max(0, getWidth()) * .5f); }
    private float trackWidth() { return Math.max(0, getWidth() - inset() * 2); }
    private float position(float value) { return inset() + trackWidth() * UiSlider.progress(value, min, max); }

    private Thumb nearestThumb(float x) {
        float lower = position(lowerValue), upper = position(upperValue);
        float lowerDistance = Math.abs(x - lower), upperDistance = Math.abs(x - upper);
        if (lowerDistance < upperDistance) return Thumb.LOWER;
        if (upperDistance < lowerDistance) return Thumb.UPPER;
        // At coincident endpoints, tapping either side can separate the pair;
        // tapping their exact position preserves the explicit keyboard choice.
        if (x < lower) return Thumb.LOWER;
        if (x > upper) return Thumb.UPPER;
        return activeThumb;
    }

    private void updateFromPointer(float x) {
        float width = trackWidth();
        if (width <= 0) return;
        double fraction = Math.max(0, Math.min(1, (x - inset()) / width));
        updateActive(min + fraction * ((double)max - min));
    }

    private void updateActive(double value) {
        float snapped = snap(value);
        if (activeThumb == Thumb.LOWER) apply(Math.min(snapped, upperValue), upperValue);
        else apply(lowerValue, Math.max(snapped, lowerValue));
    }

    private void apply(float lower, float upper) {
        if (Float.compare(lowerValue, lower) == 0 && Float.compare(upperValue, upper) == 0) return;
        float oldLower = lowerValue, oldUpper = upperValue;
        lowerValue = lower;
        upperValue = upper;
        if (!WidgetSupport.changed(this)) {
            lowerValue = oldLower;
            upperValue = oldUpper;
        } else if (change != null) change.accept(lowerValue, upperValue);
        ui.requestRendering();
    }

    public float getMin() { return min; }
    public float getMax() { return max; }
    public float getStep() { return step; }
    public float getLowerValue() { return lowerValue; }
    public float getUpperValue() { return upperValue; }
    public Thumb getActiveThumb() { return activeThumb; }

    /** Changes the interval atomically; reversed endpoints are sorted after snapping. */
    public void setValues(float lower, float upper) {
        float first = snap(lower), second = snap(upper);
        apply(Math.min(first, second), Math.max(first, second));
    }

    /** Changes the lower endpoint, stopping at the upper endpoint. NaN maps to min. */
    public void setLowerValue(float value) { apply(Math.min(snap(value), upperValue), upperValue); }
    /** Changes the upper endpoint, stopping at the lower endpoint. NaN maps to min. */
    public void setUpperValue(float value) { apply(lowerValue, Math.max(snap(value), lowerValue)); }

    public void setActiveThumb(Thumb thumb) {
        if (thumb == null) throw new IllegalArgumentException("Active thumb is required");
        if (activeThumb != thumb) { activeThumb = thumb; ui.requestRendering(); }
    }

    /** Called once for each accepted interval change, after its cancellable ChangeEvent. */
    public UiRangeSlider onChange(BiConsumer<Float, Float> listener) { change = listener; return this; }

    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        return !isDisabled() && !verticalDrag && button == Input.Buttons.LEFT
            && containsPointer(localX, localY) && Math.abs(deltaX) >= 6f
            && Math.abs(deltaX) > Math.abs(deltaY) * 1.12f;
    }

    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void interactionCancelled() {
        activePointer = -1;
        horizontalDrag = verticalDrag = false;
    }
    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() { return 220; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float y = getY() + getHeight() * .5f;
        float thickness = Math.min(4, getHeight());
        float lower = getX() + position(lowerValue), upper = getX() + position(upperValue);
        ui.renderer().roundRect(batch, getX() + inset(), y - thickness * .5f, trackWidth(), thickness, thickness * .5f,
            interactionColor(ui.theme().border, ui.theme().control, ui.theme().accentSoft), alpha);
        if (upper > lower) ui.renderer().roundRect(batch, lower, y - thickness * .5f, upper - lower, thickness, thickness * .5f,
            stateColor(ui.theme().accent, ui.theme().accentHover, ui.theme().accentHover), alpha);
        float radius = Math.min(7, Math.min(getWidth(), getHeight()) * .5f);
        // Draw the active thumb last so its ring remains visible when collapsed.
        drawThumb(batch, activeThumb == Thumb.LOWER ? upper : lower, y, radius, alpha, false);
        drawThumb(batch, activeThumb == Thumb.LOWER ? lower : upper, y, radius, alpha, true);
    }

    private void drawThumb(Batch batch, float x, float y, float radius, float alpha, boolean active) {
        ui.renderer().roundRect(batch, x - radius, y - radius, radius * 2, radius * 2, radius,
            interactionColor(Color.WHITE, ui.theme().surfaceAlt, ui.theme().accentSoft), alpha);
        ui.renderer().border(batch, x - radius, y - radius, radius * 2, radius * 2, radius, Math.min(2, radius),
            interactionColor(ui.theme().accent, ui.theme().accentHover, ui.theme().accent), alpha);
        if (active && isFocused() && !isDisabled()) ui.renderer().border(batch,
            x - radius - 3, y - radius - 3, radius * 2 + 6, radius * 2 + 6,
            radius + 3, 2, ui.theme().accentSoft, alpha);
    }
}
