package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Consumer;

/** Animated switch with keyboard support and a change callback. */
public class UiSwitch extends UiControl {
    private boolean checked;
    private float position;
    private final Color trackColor = new Color(Color.WHITE);
    private Consumer<Boolean> change;
    public UiSwitch(UiContext ui) { this(ui, false); }
    public UiSwitch(UiContext ui, boolean checked) {
        super(ui);
        this.checked = checked;
        position = checked ? 1 : 0;
        setSize(getPrefWidth(), getPrefHeight());
    }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean value) {
        if (checked == value) return;
        checked = value;
        if (!WidgetSupport.changed(this)) { checked = !value; return; }
        if (change != null) change.accept(value);
        ui.requestRendering();
    }
    public UiSwitch onChange(Consumer<Boolean> listener) { change = listener; return this; }
    @Override protected void activated() { setChecked(!checked); super.activated(); }
    @Override public float getPrefWidth() { return 48; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }
    @Override public void act(float delta) {
        super.act(delta);
        float target = checked ? 1 : 0;
        float previous = position;
        position = UiMotion.approach(position, target, delta, UiMotion.STANDARD, ui.isReducedMotion());
        if (position != previous) ui.requestRendering();
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float x = getX() + (getWidth() - 38) * .5f, y = getY() + (getHeight() - 22) / 2;
        trackColor.set(stateColor(ui.theme().border, ui.theme().hover, ui.theme().accent))
            .lerp(ui.theme().accent, position);
        ui.renderer().roundRect(batch, x, y, 38, 22, 11, trackColor, alpha);
        ui.renderer().roundRect(batch, x + 3 + 16 * position, y + 3, 16, 16, 8, Color.WHITE, alpha);
        drawFocus(batch, alpha, UiTokens.RADIUS_CONTROL + 5);
    }
}
