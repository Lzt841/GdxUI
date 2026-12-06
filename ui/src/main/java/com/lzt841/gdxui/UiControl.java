package com.lzt841.gdxui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;

/** Shared pointer, keyboard, focus and disabled behavior for all interactive controls. */
public abstract class UiControl extends Widget {
    protected final UiContext ui;
    private final Color transitionColor = new Color(Color.WHITE);
    private final Color interactionColor = new Color(Color.WHITE);
    private boolean hovered;
    private boolean pressed;
    private boolean disabled;
    private boolean focusable = true;
    private int pressedPointer = -1;
    private int pressedKey = -1;
    private float hoverAmount;
    private float pressAmount;
    private float focusAmount;
    private Runnable click;
    private String accessibleName;

    protected UiControl(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTouchable(Touchable.enabled);
        addCaptureListener(new EventListener() {
            @Override public boolean handle(Event event) {
                if (!(event instanceof InputEvent)) return false;
                // A retained keyboard/touch focus may outlive a hidden plain
                // Group, or an actor can receive a delayed event from its old
                // Stage. Neither event may resume the old interaction.
                if (ascendantsVisible() && (event.getStage() == null || event.getStage() == getStage())) return false;
                cancelInteractionState();
                event.stop();
                return true;
            }
        });
        addListener(new InputListener() {
            @Override public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1 && !disabled) { hovered = true; ui.requestRendering(); }
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1) { hovered = false; ui.requestRendering(); }
            }
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (disabled || pressedPointer != -1 || pressedKey != -1 || button != Input.Buttons.LEFT) return false;
                if (focusable && getStage() != null) getStage().setKeyboardFocus(UiControl.this);
                pressed = true;
                pressedPointer = pointer;
                ui.requestRendering();
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer == pressedPointer) {
                    boolean next = containsPointer(x, y);
                    if (pressed != next) { pressed = next; ui.requestRendering(); }
                }
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != pressedPointer) return;
                boolean activate = pressed && !disabled && !event.isTouchFocusCancel()
                    && containsPointer(x, y);
                pressedPointer = -1;
                pressed = false;
                if (activate) activate();
                ui.requestRendering();
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (!disabled && pressedPointer == -1 && handlesActivationKey(keycode)) {
                    if (pressedKey == -1) { pressedKey = keycode; pressed = true; }
                    return true;
                }
                return false;
            }
            @Override public boolean keyUp(InputEvent event, int keycode) {
                if (pressedKey != keycode) return false;
                pressedKey = -1;
                pressed = false;
                if (!disabled) activate();
                ui.requestRendering();
                return true;
            }
        });
        addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (focused || actor != UiControl.this || pressedKey == -1) return;
                // Key-up is delivered to the new focus owner. Do not keep a
                // space/enter press armed after Tab, a popup, or window blur.
                pressedKey = -1;
                if (pressedPointer == -1) pressed = false;
                ui.requestRendering();
            }
        });
    }

    private void activate() {
        activated();
        if (click != null && shouldInvokeClickCallback()) click.run();
    }

    /** Override for a control's value changes; callbacks are called afterwards. */
    protected void activated() { }
    /** Allows a control with multiple pointer targets to suppress its main click callback for an accessory hit. */
    protected boolean shouldInvokeClickCallback() { return true; }
    /** Pointer activation may be further restricted by a control's visible region. */
    protected boolean containsPointer(float x, float y) {
        return x >= 0 && y >= 0 && x < getWidth() && y < getHeight();
    }
    protected boolean handlesActivationKey(int keycode) {
        return keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE;
    }

    /** Clears widget-specific pointer tracking after disabling, hiding or detaching. */
    protected void interactionCancelled() { }

    final void cancelInteractionState() {
        hovered = false;
        pressed = false;
        pressedKey = -1;
        pressedPointer = -1;
        interactionCancelled();
        ui.requestRendering();
    }

    @Override public void setVisible(boolean visible) {
        if (!visible) cancelInteractionState();
        super.setVisible(visible);
        if (!visible && isFocused()) getStage().setKeyboardFocus(null);
    }

    @Override protected void setStage(Stage stage) {
        if (stage != getStage()) cancelInteractionState();
        super.setStage(stage);
    }

    public UiControl onClick(Runnable callback) { click = callback; return this; }
    public boolean isHovered() { return hovered; }
    public boolean isPressed() { return pressed; }
    public boolean isDisabled() { return disabled; }
    public boolean isFocusable() { return focusable && !disabled; }
    public boolean isFocused() { return getStage() != null && getStage().getKeyboardFocus() == this; }
    public void setFocusable(boolean focusable) {
        this.focusable = focusable;
        if (!focusable && isFocused()) getStage().setKeyboardFocus(null);
    }
    public void setDisabled(boolean disabled) {
        if (this.disabled == disabled) return;
        this.disabled = disabled;
        if (disabled) {
            cancelInteractionState();
            if (isFocused()) getStage().setKeyboardFocus(null);
        }
        ui.requestRendering();
    }

    /** Application-readable accessible name. Screen reader platform bridges may use this value. */
    public UiControl accessibleName(String name) { accessibleName = name; return this; }
    public String getAccessibleName() { return accessibleName; }
    public Cursor.SystemCursor getCursor() { return disabled ? Cursor.SystemCursor.Arrow : Cursor.SystemCursor.Hand; }

    protected Color stateColor(Color normal, Color hover, Color down) {
        if (ui.isReducedMotion()) return pressed ? down : hovered ? hover : normal;
        transitionColor.set(normal).lerp(hover, hoverAmount);
        if (pressAmount > 0) transitionColor.lerp(down, pressAmount);
        return transitionColor;
    }

    /** Interpolates a control surface through idle, hover and active/focused states. */
    protected Color interactionColor(Color normal, Color hover, Color active) {
        if (ui.isReducedMotion()) return pressed || isFocused() ? active : hovered ? hover : normal;
        interactionColor.set(normal).lerp(hover, hoverAmount);
        return interactionColor.lerp(active, Math.max(pressAmount, focusAmount));
    }

    @Override public void act(float delta) {
        super.act(delta);
        float oldHover = hoverAmount, oldPress = pressAmount, oldFocus = focusAmount;
        hoverAmount = UiMotion.approach(hoverAmount, hovered && !disabled ? 1 : 0,
            delta, UiMotion.STANDARD, ui.isReducedMotion());
        pressAmount = UiMotion.approach(pressAmount, pressed && !disabled ? 1 : 0,
            delta, UiMotion.QUICK, ui.isReducedMotion());
        focusAmount = UiMotion.approach(focusAmount, isFocused() && !disabled ? 1 : 0,
            delta, UiMotion.STANDARD, ui.isReducedMotion());
        if (oldHover != hoverAmount || oldPress != pressAmount || oldFocus != focusAmount) ui.requestRendering();
    }

    protected void drawFocus(Batch batch, float alpha, float radius) {
        if (isFocused() && !disabled && (!(getStage() instanceof UiStage) || ((UiStage) getStage()).isKeyboardNavigation())) {
            ui.renderer().border(batch, getX() - 3, getY() - 3, getWidth() + 6, getHeight() + 6,
                radius + 3, 2, ui.theme().accent, alpha * 0.75f);
        }
    }

    @Override public float getPrefHeight() { return 36; }
    @Override public float getPrefWidth() { return 120; }
}
