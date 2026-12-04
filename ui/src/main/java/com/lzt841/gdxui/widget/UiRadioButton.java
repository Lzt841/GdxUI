package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A radio choice. Pass the same Group to choices that are mutually exclusive. */
public class UiRadioButton extends UiControl {
    public static final class Group {
        private final List<UiRadioButton> members = new ArrayList<UiRadioButton>();
        private UiRadioButton selected;
        public UiRadioButton getSelected() { return selected; }
        public String getSelectedText() { return selected == null ? null : selected.text; }
    }
    private final String text;
    private final Group group;
    private boolean checked;
    private float checkedProgress;
    private final Color checkColor = new Color(Color.WHITE);
    private Consumer<Boolean> change;
    public UiRadioButton(UiContext ui, String text, Group group) {
        this(ui, text, group, false);
    }
    /** Creates a radio choice with an initial selected state. */
    public UiRadioButton(UiContext ui, String text, Group group, boolean checked) {
        super(ui); this.text = text == null ? "" : text; this.group = group; this.checked = checked;
        checkedProgress = checked ? 1 : 0;
        accessibleName(this.text);
        if (group != null) {
            group.members.add(this);
            // Keep the group's selected pointer consistent with the initial
            // checked state. Without this, arrow navigation and the next
            // selection can leave two radios visually checked.
            if (checked) {
                if (group.selected != null) {
                    group.selected.checked = false;
                }
                group.selected = this;
            }
        }
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled() || UiRadioButton.this.group == null) return false;
                int direction = keycode == Input.Keys.RIGHT || keycode == Input.Keys.DOWN ? 1 : keycode == Input.Keys.LEFT || keycode == Input.Keys.UP ? -1 : 0;
                if (direction == 0) return false;
                List<UiRadioButton> members = UiRadioButton.this.group.members;
                int current = members.indexOf(UiRadioButton.this);
                for (int offset = 1; offset <= members.size(); offset++) {
                    UiRadioButton next = members.get((current + direction * offset + members.size()) % members.size());
                    if (next.isFocusable() && next.isVisible() && next.getStage() == getStage()) {
                        next.setChecked(true);
                        if (getStage() != null) getStage().setKeyboardFocus(next);
                        break;
                    }
                }
                return true;
            }
        });
    }
    public UiRadioButton(UiContext ui, String text) { this(ui, text, null, false); }
    public UiRadioButton(UiContext ui, String text, boolean checked) { this(ui, text, null, checked); }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean value) {
        if (checked == value) return;
        checked = value;
        if (!WidgetSupport.changed(this)) { checked = !value; return; }
        UiRadioButton previous = group == null ? null : group.selected;
        if (value && previous != null && previous != this) {
            previous.checked = false;
            if (!WidgetSupport.changed(previous)) {
                previous.checked = true; checked = false; return;
            }
        }
        if (group != null) {
            if (value) {
                group.selected = this;
                if (previous != null && previous != this) {
                    if (previous.change != null) previous.change.accept(false);
                }
            } else if (group.selected == this) group.selected = null;
        }
        if (change != null) change.accept(value);
        ui.requestRendering();
    }
    public UiRadioButton onChange(Consumer<Boolean> listener) { change = listener; return this; }
    @Override protected void activated() { setChecked(true); super.activated(); }
    @Override public float getPrefWidth() { return 28 + ui.fonts().width(text, 13); }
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
            .lerp(ui.theme().accentSoft, checkedProgress);
        ui.renderer().roundRect(batch, x, y, 17, 17, 8.5f, checkColor, alpha);
        checkColor.set(ui.theme().border).lerp(ui.theme().accent, checkedProgress);
        ui.renderer().border(batch, x, y, 17, 17, 8.5f, 1, checkColor, alpha);
        if (checkedProgress > .01f) {
            float diameter = 7 * checkedProgress;
            ui.renderer().roundRect(batch, x + (17 - diameter) * .5f, y + (17 - diameter) * .5f,
                diameter, diameter, diameter * .5f, ui.theme().accent, alpha * checkedProgress);
        }
        ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, text, 13, getWidth() - 27), x + 27,
            ui.fonts().centeredBaseline(getY(), getHeight(), 13), 13, ui.theme().text, alpha);
        drawFocus(batch, alpha, 5);
    }
}
