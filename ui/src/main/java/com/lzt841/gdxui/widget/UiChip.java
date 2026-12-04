package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Consumer;

/** Small filter/tag chip with optional selection, status color, leading icon and dismiss action. */
public final class UiChip extends UiControl {
    public enum Tone { NEUTRAL, ACCENT, SUCCESS, WARNING, DANGER }
    private final String label;
    private final UiIcon icon;
    private Tone tone = Tone.NEUTRAL;
    private boolean selected, dismissible;
    private Consumer<Boolean> selection;
    private Runnable dismiss;
    private boolean dismissPress;
    private int dismissPointer = -1;

    public UiChip(UiContext ui, String label) { this(ui, label, null); }
    public UiChip(UiContext ui, String label, UiIcon icon) {
        super(ui);
        this.label = label == null ? "" : label;
        this.icon = icon;
        accessibleName(this.label);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || isDisabled() || !UiChip.this.dismissible
                    || dismissPointer != -1 || x < getWidth() - 30 || x >= getWidth() || y < 0 || y >= getHeight()) return false;
                dismissPointer = pointer;
                dismissPress = true;
                // Capture accessory taps independently so touch release reaches
                // this listener on platforms that only deliver touchUp to focus owners.
                return true;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != dismissPointer) return;
                if (dismissPress && !event.isTouchFocusCancel() && !isDisabled()
                    && x >= getWidth() - 30 && x < getWidth() && y >= 0 && y < getHeight() && dismiss != null) dismiss.run();
                dismissPress = false;
                dismissPointer = -1;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    public String getLabel() { return label; }
    public boolean isSelected() { return selected; }
    public UiChip selected(boolean value) { selected = value; ui.requestRendering(); return this; }
    public UiChip onSelectionChanged(Consumer<Boolean> listener) { selection = listener; return this; }
    public UiChip dismissible(Runnable callback) { dismissible = true; dismiss = callback; invalidateHierarchy(); return this; }
    public UiChip tone(Tone value) { tone = value == null ? Tone.NEUTRAL : value; ui.requestRendering(); return this; }

    @Override protected void activated() {
        if (dismissPress) return;
        if (selection != null) { selected = !selected; selection.accept(selected); ui.requestRendering(); }
    }
    @Override protected boolean shouldInvokeClickCallback() { return !dismissPress; }
    @Override protected void interactionCancelled() {
        dismissPress = false;
        dismissPointer = -1;
    }
    @Override public float getPrefWidth() {
        return ui.fonts().mediumWidth(label, 11) + (icon == null ? 0 : 21) + (dismissible ? 44 : 24);
    }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .45f : 1);
        Color accent = tone == Tone.SUCCESS ? ui.theme().success
            : tone == Tone.WARNING ? ui.theme().warning : tone == Tone.DANGER ? ui.theme().danger : ui.theme().accent;
        Color fill = stateColor(selected ? ui.theme().accentSoft : ui.theme().surfaceAlt,
            selected ? ui.theme().accentSoft : ui.theme().hover,
            selected ? ui.theme().accentSoft : ui.theme().control);
        Color foreground = tone == Tone.NEUTRAL ? ui.theme().muted : accent;
        float visualHeight = 30;
        float visualY = getY() + (getHeight() - visualHeight) * .5f;
        ui.renderer().roundRect(batch, getX(), visualY, getWidth(), visualHeight, 15, fill, alpha);
        ui.renderer().border(batch, getX(), visualY, getWidth(), visualHeight, 15, 1,
            selected ? ui.theme().accent : ui.theme().border, alpha);
        float x = getX() + 12;
        if (icon != null) { ui.renderer().icon(batch, icon, x, visualY + 7, 15, foreground, alpha); x += 21; }
        ui.fonts().drawMedium(batch, WidgetSupport.ellipsis(ui, label, 11,
                Math.max(0, getWidth() - (x - getX()) - (dismissible ? 31 : 12))),
            x, ui.fonts().centeredMediumBaseline(visualY, visualHeight, 11), 11, foreground, alpha);
        if (dismissible) ui.renderer().icon(batch, UiIcon.CLOSE, getX() + getWidth() - 20, visualY + 9, 12, ui.theme().muted, alpha);
        drawFocus(batch, alpha, 15);
    }
}
