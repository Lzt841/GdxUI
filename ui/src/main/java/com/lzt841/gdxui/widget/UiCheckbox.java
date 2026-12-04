package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Consumer;

/** A labeled check box. Space and Enter toggle it; change events can cancel changes. */
public class UiCheckbox extends UiControl {
    private final String text;
    private boolean checked;
    private float checkedProgress;
    private final Color checkColor = new Color(Color.WHITE);
    private Consumer<Boolean> change;
    public UiCheckbox(UiContext ui, String text) { this(ui, text, false); }
    public UiCheckbox(UiContext ui, String text, boolean checked) {
        super(ui); this.text = text == null ? "" : text; this.checked = checked; checkedProgress = checked ? 1 : 0;
        accessibleName(this.text);
        setSize(getPrefWidth(), getPrefHeight());
    }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean value) {
        if (checked == value) return;
        boolean previous = checked; checked = value;
        if (!WidgetSupport.changed(this)) { checked = previous; return; }
        if (change != null) change.accept(value);
        ui.requestRendering();
    }
    public UiCheckbox onChange(Consumer<Boolean> listener) { change = listener; return this; }
    @Override protected void activated() { setChecked(!checked); super.activated(); }
    @Override public float getPrefWidth() { return 28 + ui.fonts().width(text, UiTokens.FONT_BODY); }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }
    @Override public void act(float delta) {
        super.act(delta);
        float next = UiMotion.approach(checkedProgress, checked ? 1 : 0, delta,
            UiMotion.QUICK, ui.isReducedMotion());
        if (next != checkedProgress) { checkedProgress = next; ui.requestRendering(); }
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float x = getX(), y = getY() + (getHeight() - 17) / 2;
        checkColor.set(stateColor(ui.theme().control, ui.theme().hover, ui.theme().surfaceAlt))
            .lerp(ui.theme().accent, checkedProgress);
        ui.renderer().roundRect(batch, x, y, 17, 17, 4, checkColor, alpha);
        checkColor.set(ui.theme().border).lerp(ui.theme().accent, checkedProgress);
        ui.renderer().border(batch, x, y, 17, 17, 4, 1, checkColor, alpha);
        if (checkedProgress > .01f) ui.renderer().icon(batch, UiIcon.CHECK, x + 2, y + 2, 13, Color.WHITE, alpha * checkedProgress);
        ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, text, UiTokens.FONT_BODY, getWidth() - 27), x + 27,
            ui.fonts().centeredBaseline(getY(), getHeight(), UiTokens.FONT_BODY), UiTokens.FONT_BODY, ui.theme().text, alpha);
        drawFocus(batch, alpha, 5);
    }
}
