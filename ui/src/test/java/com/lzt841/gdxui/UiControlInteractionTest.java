package com.lzt841.gdxui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiControlInteractionTest {
    @Test void focusLossCancelsAnArmedKeyboardActivation() {
        Control control = new Control();
        key(control, InputEvent.Type.keyDown, Input.Keys.SPACE);
        assertTrue(control.isPressed());

        FocusListener.FocusEvent blur = new FocusListener.FocusEvent();
        blur.setType(FocusListener.FocusEvent.Type.keyboard);
        blur.setFocused(false);
        control.fire(blur);
        assertFalse(control.isPressed());
        key(control, InputEvent.Type.keyUp, Input.Keys.SPACE);
        assertEquals(0, control.activations);

        key(control, InputEvent.Type.keyDown, Input.Keys.ENTER);
        key(control, InputEvent.Type.keyUp, Input.Keys.ENTER);
        assertEquals(1, control.activations);
    }

    @Test void repeatedKeyDownOnlyActivatesOnceOnRelease() {
        Control control = new Control();
        key(control, InputEvent.Type.keyDown, Input.Keys.SPACE);
        key(control, InputEvent.Type.keyDown, Input.Keys.SPACE);
        key(control, InputEvent.Type.keyUp, Input.Keys.SPACE);
        key(control, InputEvent.Type.keyUp, Input.Keys.SPACE);
        assertEquals(1, control.activations);
        assertFalse(control.isPressed());
    }

    @Test void hidingCancelsPressAndCallsTheWidgetCancellationHook() {
        Control control = new Control();
        key(control, InputEvent.Type.keyDown, Input.Keys.SPACE);
        control.setVisible(false);
        assertFalse(control.isPressed());
        assertEquals(1, control.cancellations);
        control.setVisible(true);
        key(control, InputEvent.Type.keyUp, Input.Keys.SPACE);
        assertEquals(0, control.activations);
    }

    @Test void disablingDuringAPointerPressCannotActivateAfterReenable() {
        Control control = new Control();
        InputListener listener = (InputListener)control.getListeners().first();
        InputEvent event = new InputEvent();
        assertTrue(listener.touchDown(event, 12, 12, 0, Input.Buttons.LEFT));
        assertTrue(control.isPressed());
        control.setDisabled(true);
        control.setDisabled(false);
        listener.touchUp(event, 12, 12, 0, Input.Buttons.LEFT);
        assertEquals(0, control.activations);
        assertFalse(control.isPressed());
        assertEquals(1, control.cancellations);
    }

    @Test void simultaneousPointerAndKeyboardCannotActivateTwice() {
        Control control = new Control();
        InputListener listener = (InputListener)control.getListeners().first();
        InputEvent event = new InputEvent();
        assertTrue(listener.touchDown(event, 12, 12, 0, Input.Buttons.LEFT));
        key(control, InputEvent.Type.keyDown, Input.Keys.SPACE);
        listener.touchUp(event, 12, 12, 0, Input.Buttons.LEFT);
        key(control, InputEvent.Type.keyUp, Input.Keys.SPACE);
        assertEquals(1, control.activations);
    }

    private static void key(Actor actor, InputEvent.Type type, int code) {
        InputEvent event = new InputEvent();
        event.setType(type);
        event.setKeyCode(code);
        actor.fire(event);
    }

    private static final class Control extends UiControl {
        int activations, cancellations;
        Control() { super(context()); setSize(120, 36); }
        @Override protected void activated() { activations++; }
        @Override protected void interactionCancelled() { cancellations++; }
    }

    private static UiContext context() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field singleton = unsafe.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            return (UiContext)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), UiContext.class);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
