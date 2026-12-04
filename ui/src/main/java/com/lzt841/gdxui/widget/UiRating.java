package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiMotion;
import java.util.function.Consumer;

/** Star rating with half steps, pointer preview, keyboard editing and a read-only mode. */
public final class UiRating extends UiControl implements UiGestureTarget {
    private int stars = 5, pointer = -1;
    private float value, step = 1, preview = -1, downX, downY;
    private boolean readOnly, allowClear = true, moved, verticalGesture;
    private float paintedValue;
    private Consumer<Float> change;

    public UiRating(UiContext ui) {
        super(ui); setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int index, int button) {
                if (isDisabled() || readOnly || button != Input.Buttons.LEFT || pointer != -1) return false;
                pointer = index; downX = x; downY = y; moved = verticalGesture = false;
                preview = valueAt(x); ui.requestRendering(); return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int index) {
                if (index != pointer || isDisabled() || readOnly) return;
                float dx = x - downX, dy = y - downY;
                if (Math.abs(dx) > 8 || Math.abs(dy) > 8) {
                    moved = true;
                    if (Math.abs(dy) > Math.abs(dx)) verticalGesture = true;
                }
                preview = verticalGesture ? -1 : valueAt(x); ui.requestRendering();
            }
            @Override public void touchUp(InputEvent event, float x, float y, int index, int button) {
                if (index != pointer) return;
                pointer = -1;
                if (!event.isTouchFocusCancel() && !verticalGesture && !isDisabled() && !readOnly
                    && x >= 0 && x < getWidth() && y >= 0 && y < getHeight()) {
                    float next = valueAt(x);
                    setValue(allowClear && !moved && Math.abs(next - value) < .0001f ? 0 : next);
                }
                preview = -1; ui.requestRendering();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) { if (readOnly || isDisabled()) return false; preview = valueAt(x); ui.requestRendering(); return true; }
            @Override public void exit(InputEvent event, float x, float y, int index, Actor toActor) { if (index == -1 && pointer == -1) { preview = -1; ui.requestRendering(); } }
            @Override public boolean keyDown(InputEvent event, int key) {
                if (isDisabled() || readOnly) return false;
                if (key == Input.Keys.RIGHT || key == Input.Keys.UP) { setValue(value + step); return true; }
                if (key == Input.Keys.LEFT || key == Input.Keys.DOWN) { setValue(value - step); return true; }
                if (key == Input.Keys.HOME || key == Input.Keys.DEL) { if (allowClear) setValue(0); return true; }
                if (key == Input.Keys.END) { setValue(stars); return true; }
                return false;
            }
        });
    }
    public UiRating stars(int count) { if (count < 1 || count > 10) throw new IllegalArgumentException("Rating requires 1 to 10 stars"); stars = count; value = quantize(value, step, stars); invalidateHierarchy(); ui.requestRendering(); return this; }
    public UiRating halfSteps(boolean half) { step = half ? .5f : 1; value = quantize(value, step, stars); ui.requestRendering(); return this; }
    public UiRating value(float next) { setValue(next); return this; }
    public float getValue() { return value; }
    public float getPreviewValue() { return preview >= 0 ? preview : value; }
    public int getStarCount() { return stars; }
    public UiRating allowClear(boolean enabled) { allowClear = enabled; return this; }
    public UiRating readOnly(boolean enabled) { readOnly = enabled; interactionCancelled(); return this; }
    public boolean isReadOnly() { return readOnly; }
    public UiRating onChange(Consumer<Float> listener) { change = listener; return this; }
    public void setValue(float next) {
        if (!Float.isFinite(next)) throw new IllegalArgumentException("Rating must be finite");
        next = quantize(next, step, stars); if (next == value) return;
        float old = value; value = next;
        if (!WidgetSupport.changed(this)) { value = old; return; }
        if (change != null) change.accept(value);
        ui.requestRendering();
    }
    static float quantize(float value, float step, int maximum) { return MathUtils.clamp(Math.round(value / step) * step, 0, maximum); }
    private float valueAt(float x) { float raw = MathUtils.clamp(x / Math.max(1, getWidth()) * stars, 0, stars); return MathUtils.clamp((float)Math.ceil(raw / step) * step, step, stars); }
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float dx, float dy) { return !isDisabled() && !readOnly && pointer != -1 && !verticalGesture && Math.abs(dx) > Math.abs(dy); }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void interactionCancelled() { pointer = -1; preview = -1; moved = verticalGesture = false; }
    @Override public float getMinWidth() { return Math.min(220, stars * 32); }
    @Override public float getPrefWidth() { return stars * 44; }
    @Override public float getPrefHeight() { return Math.max(44, 28 * ui.fonts().getScaleMultiplier() + 12); }
    @Override public void act(float delta) { super.act(delta); float previous = paintedValue; paintedValue = UiMotion.approach(paintedValue, getPreviewValue(), delta, UiMotion.QUICK, ui.isReducedMotion()); if (paintedValue != previous) ui.requestRendering(); }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1), slot = getWidth() / stars;
        float size = Math.min(Math.min(slot - 8, getHeight() - 12), 28 * ui.fonts().getScaleMultiplier());
        if (size <= 0) return;
        float shown = ui.isReducedMotion() ? getPreviewValue() : paintedValue;
        for (int i = 0; i < stars; i++) {
            float x = getX() + slot * i + (slot - size) * .5f, y = getY() + (getHeight() - size) * .5f;
            ui.renderer().icon(batch, UiIcon.STAR, x, y, size, ui.theme().muted, alpha * .7f);
            float amount = MathUtils.clamp(shown - i, 0, 1);
            if (amount == 1) ui.renderer().icon(batch, UiIcon.STAR_FILLED, x, y, size, ui.theme().warning, alpha);
            else if (amount > 0) {
                batch.flush();
                if (clipBegin(x, y, size * amount, size)) { ui.renderer().icon(batch, UiIcon.STAR_FILLED, x, y, size, ui.theme().warning, alpha); batch.flush(); clipEnd(); }
            }
        }
        drawFocus(batch, alpha, 7);
    }
}
