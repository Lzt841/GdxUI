package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Consumer;

/** A stepped range slider; arrows, Page Up/Down and Home/End are supported. */
public class UiSlider extends UiControl implements UiGestureTarget {
    private final float min, max, step;
    private float value;
    private Consumer<Float> change;
    private int activePointer = -1;
    private float downX, downY;
    private boolean horizontalDrag;

    public UiSlider(UiContext ui, float min, float max, float step, float value) {
        super(ui);
        if (!(max > min) || !(step > 0) || Float.isInfinite(min) || Float.isInfinite(max) || Float.isInfinite(step))
            throw new IllegalArgumentException("Slider requires finite min < max and step > 0");
        this.min = min; this.max = max; this.step = step;
        this.value = snap(value);
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled() || button != Input.Buttons.LEFT || (activePointer != -1 && activePointer != pointer)) return false;
                activePointer = pointer;
                downX = x; downY = y; horizontalDrag = false;
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (isDisabled() || pointer != activePointer) return;
                float dx = x - downX, dy = y - downY;
                if (!horizontalDrag) {
                    if (dx * dx + dy * dy < 36f || Math.abs(dx) <= Math.abs(dy) * 1.12f) return;
                    horizontalDrag = true;
                }
                updateFromPointer(x);
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                if (!event.isTouchFocusCancel() && !horizontalDrag && !isDisabled() && containsPointer(x, y)) updateFromPointer(x);
                activePointer = -1;
                horizontalDrag = false;
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled()) return false;
                switch (keycode) {
                    case Input.Keys.LEFT: case Input.Keys.DOWN: setValue(value - step); return true;
                    case Input.Keys.RIGHT: case Input.Keys.UP: setValue(value + step); return true;
                    case Input.Keys.PAGE_DOWN: setValue(value - step * 10); return true;
                    case Input.Keys.PAGE_UP: setValue(value + step * 10); return true;
                    case Input.Keys.HOME: setValue(min); return true;
                    case Input.Keys.END: setValue(max); return true;
                    default: return false;
                }
            }
        });
    }
    private float snap(float proposed) {
        return snapValue(proposed, min, max, step);
    }
    static float snapValue(double proposed, float min, float max, float step) {
        if (Double.isNaN(proposed) || proposed <= min) return min;
        if (proposed >= max) return max;
        // Math.round(float) saturates at Integer.MAX_VALUE. Small steps and
        // wide ranges legitimately contain more steps, so keep the arithmetic
        // in double (including subtraction of opposite-sign float endpoints).
        double steps = Math.floor((proposed - min) / step + .5d);
        return (float)Math.max(min, Math.min(max, (double)min + steps * step));
    }
    static float progress(float value, float min, float max) {
        return (float)(((double)value - min) / ((double)max - min));
    }
    private void updateFromPointer(float x) {
        double fraction = MathUtils.clamp((x - 7) / Math.max(1, getWidth() - 14), 0, 1);
        setValue(snapValue(min + fraction * ((double)max - min), min, max, step));
    }
    public float getValue() { return value; }
    public float getMin() { return min; }
    public float getMax() { return max; }
    public void setValue(float value) {
        float next = snap(value);
        if (Float.compare(this.value, next) == 0) return;
        float previous = this.value; this.value = next;
        if (!WidgetSupport.changed(this)) { this.value = previous; return; }
        if (change != null) change.accept(next);
        ui.requestRendering();
    }
    public UiSlider onChange(Consumer<Float> listener) { change = listener; return this; }
    /**
     * A horizontal slider only claims a drag once horizontal intent is clear.
     * This lets a vertical page continue scrolling when a touch begins over a
     * slider, while track and thumb drags remain owned by the slider.
     */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        return !isDisabled() && button == Input.Buttons.LEFT && Math.abs(deltaX) >= 6f
            && Math.abs(deltaX) > Math.abs(deltaY) * 1.12f;
    }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void interactionCancelled() {
        activePointer = -1;
        horizontalDrag = false;
    }
    @Override protected void activated() { }
    @Override public float getPrefWidth() { return 180; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float x = getX() + 7, y = getY() + getHeight() / 2;
        float width = Math.max(1, getWidth() - 14), progress = progress(value, min, max);
        ui.renderer().roundRect(batch, x, y - 2, width, 4, 2,
            interactionColor(ui.theme().border, ui.theme().control, ui.theme().accentSoft), alpha);
        if (progress > 0) ui.renderer().roundRect(batch, x, y - 2, width * progress, 4, 2,
            stateColor(ui.theme().accent, ui.theme().accentHover, ui.theme().accentHover), alpha);
        float thumb = x + width * progress;
        ui.renderer().roundRect(batch, thumb - 7, y - 7, 14, 14, 7,
            interactionColor(Color.WHITE, ui.theme().surfaceAlt, ui.theme().accentSoft), alpha);
        ui.renderer().border(batch, thumb - 7, y - 7, 14, 14, 7, 2,
            interactionColor(ui.theme().accent, ui.theme().accentHover, ui.theme().accent), alpha);
        if (isFocused()) ui.renderer().border(batch, thumb - 10, y - 10, 20, 20, UiTokens.RADIUS_CARD, 2, ui.theme().accentSoft, alpha);
    }
}
