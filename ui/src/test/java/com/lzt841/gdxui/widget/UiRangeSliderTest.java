package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiRangeSliderTest {
    private static UiRangeSlider slider() { return new UiRangeSlider(NoGlUiContext.create(), 0, 100, 5, 20, 80); }

    @Test void rejectsInvalidBoundsAndStep() {
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), 1, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), Float.NaN, 1, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), 0, Float.POSITIVE_INFINITY, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), 0, 1, Float.NaN, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), 0, 1, Float.POSITIVE_INFINITY, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiRangeSlider(NoGlUiContext.create(), 0, 1, 0, 0, 1));
    }

    @Test void sortsSnapsAndClampsTheInterval() {
        UiRangeSlider slider = slider();
        slider.setValues(93, 13);
        assertEquals(15, slider.getLowerValue()); assertEquals(95, slider.getUpperValue());
        slider.setValues(-100, 1000);
        assertEquals(0, slider.getLowerValue()); assertEquals(100, slider.getUpperValue());
        slider.setValues(Float.NaN, Float.POSITIVE_INFINITY);
        assertEquals(0, slider.getLowerValue()); assertEquals(100, slider.getUpperValue());
    }

    @Test void endpointsMayMeetButNeverCross() {
        UiRangeSlider slider = slider();
        slider.setLowerValue(100); assertEquals(80, slider.getLowerValue());
        slider.setUpperValue(0); assertEquals(80, slider.getUpperValue());
        slider.setLowerValue(10); slider.setUpperValue(Float.NaN);
        assertEquals(10, slider.getLowerValue()); assertEquals(10, slider.getUpperValue());
    }

    @Test void atomicChangesAreCancellableAndCallbackSeesAcceptedValues() {
        UiRangeSlider slider = slider(); int[] callbacks = {0};
        slider.onChange((lower, upper) -> { callbacks[0]++; assertEquals(30, lower); assertEquals(70, upper); });
        ChangeListener reject = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } };
        slider.addListener(reject); slider.setValues(30, 70);
        assertEquals(20, slider.getLowerValue()); assertEquals(80, slider.getUpperValue()); assertEquals(0, callbacks[0]);
        slider.removeListener(reject); slider.setValues(30, 70); slider.setValues(30, 70);
        assertEquals(1, callbacks[0]);
    }

    @Test void spaceSwitchesTheThumbAndTabIsNotConsumed() {
        UiRangeSlider slider = slider();
        assertEquals(UiRangeSlider.Thumb.LOWER, slider.getActiveThumb());
        assertTrue(key(slider, Input.Keys.SPACE)); key(slider, Input.Keys.RIGHT);
        assertEquals(85, slider.getUpperValue()); assertEquals(20, slider.getLowerValue());
        assertTrue(key(slider, Input.Keys.SPACE)); key(slider, Input.Keys.RIGHT);
        assertEquals(25, slider.getLowerValue());
        assertFalse(key(slider, Input.Keys.TAB));
        assertThrows(IllegalArgumentException.class, () -> slider.setActiveThumb(null));
    }

    @Test void keyboardEndpointsAndPageKeysRespectTheOtherThumb() {
        UiRangeSlider slider = slider(); key(slider, Input.Keys.END);
        assertEquals(80, slider.getLowerValue()); key(slider, Input.Keys.RIGHT); assertEquals(80, slider.getLowerValue());
        key(slider, Input.Keys.HOME); assertEquals(0, slider.getLowerValue());
        key(slider, Input.Keys.PAGE_UP); assertEquals(50, slider.getLowerValue());
        slider.setActiveThumb(UiRangeSlider.Thumb.UPPER); key(slider, Input.Keys.HOME);
        assertEquals(50, slider.getUpperValue()); key(slider, Input.Keys.END); assertEquals(100, slider.getUpperValue());
        key(slider, Input.Keys.PAGE_DOWN); assertEquals(50, slider.getUpperValue());
    }

    @Test void keyboardDisabledDoesNotConsumeOrChangeValues() {
        UiRangeSlider slider = slider(); slider.setDisabled(true);
        assertFalse(key(slider, Input.Keys.RIGHT)); assertFalse(key(slider, Input.Keys.SPACE));
        assertEquals(20, slider.getLowerValue()); assertEquals(UiRangeSlider.Thumb.LOWER, slider.getActiveThumb());
    }

    @Test void tapChoosesTheNearestThumbWithoutChangingOnDown() {
        UiRangeSlider slider = slider(); slider.setSize(214, 40);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        listener.touchDown(event, 187, 20, 0, Input.Buttons.LEFT);
        assertEquals(UiRangeSlider.Thumb.UPPER, slider.getActiveThumb()); assertEquals(80, slider.getUpperValue());
        listener.touchUp(event, 187, 20, 0, Input.Buttons.LEFT);
        assertEquals(90, slider.getUpperValue());
    }

    @Test void horizontalDragClampsAtTheOtherThumbAndIgnoresAnotherPointer() {
        UiRangeSlider slider = slider(); slider.setSize(214, 40);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        assertTrue(listener.touchDown(event, 47, 20, 0, Input.Buttons.LEFT));
        assertFalse(listener.touchDown(event, 167, 20, 1, Input.Buttons.LEFT));
        listener.touchDragged(event, 207, 20, 1); assertEquals(20, slider.getLowerValue());
        listener.touchDragged(event, 300, 20, 0); assertEquals(80, slider.getLowerValue());
        listener.touchUp(event, 300, 20, 0, Input.Buttons.LEFT);
    }

    @Test void aVerticalScrollDoesNotChangeTheRangeEvenOnReleaseInside() {
        UiRangeSlider slider = slider(); slider.setSize(214, 80);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        listener.touchDown(event, 67, 20, 0, Input.Buttons.LEFT);
        listener.touchDragged(event, 68, 40, 0);
        listener.touchUp(event, 68, 40, 0, Input.Buttons.LEFT);
        assertEquals(20, slider.getLowerValue()); assertEquals(80, slider.getUpperValue());
    }

    @Test void disablingOrHidingCancelsTheTrackedPointer() {
        for (boolean hide : new boolean[] {false, true}) {
            UiRangeSlider slider = slider(); slider.setSize(214, 40);
            InputListener listener = pointer(slider); InputEvent event = new InputEvent();
            listener.touchDown(event, 47, 20, 0, Input.Buttons.LEFT);
            if (hide) { slider.setVisible(false); slider.setVisible(true); }
            else { slider.setDisabled(true); slider.setDisabled(false); }
            listener.touchDragged(event, 100, 20, 0); listener.touchUp(event, 100, 20, 0, Input.Buttons.LEFT);
            assertEquals(20, slider.getLowerValue());
            assertTrue(listener.touchDown(event, 47, 20, 0, Input.Buttons.LEFT));
        }
    }

    @Test void touchFocusCancellationDoesNotCommitATap() {
        UiRangeSlider slider = slider(); slider.setSize(214, 40);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        listener.touchDown(event, 67, 20, 0, Input.Buttons.LEFT);
        event.setStageX(Integer.MIN_VALUE); event.setStageY(Integer.MIN_VALUE);
        listener.touchUp(event, 67, 20, 0, Input.Buttons.LEFT);
        assertEquals(20, slider.getLowerValue());
    }

    @Test void coincidentThumbsCanSeparateInEitherDirection() {
        UiRangeSlider slider = slider(); slider.setSize(214, 40); slider.setValues(50, 50);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        listener.touchDown(event, 127, 20, 0, Input.Buttons.LEFT); listener.touchUp(event, 127, 20, 0, Input.Buttons.LEFT);
        assertEquals(50, slider.getLowerValue()); assertEquals(60, slider.getUpperValue());
        slider.setValues(50, 50);
        listener.touchDown(event, 87, 20, 0, Input.Buttons.LEFT); listener.touchUp(event, 87, 20, 0, Input.Buttons.LEFT);
        assertEquals(40, slider.getLowerValue()); assertEquals(50, slider.getUpperValue());
    }

    @Test void zeroWidthTrackDoesNotProduceNaNOrMoveEndpoints() {
        UiRangeSlider slider = slider(); slider.setSize(8, 20);
        InputListener listener = pointer(slider); InputEvent event = new InputEvent();
        listener.touchDown(event, 4, 10, 0, Input.Buttons.LEFT); listener.touchUp(event, 4, 10, 0, Input.Buttons.LEFT);
        assertEquals(20, slider.getLowerValue()); assertEquals(80, slider.getUpperValue()); assertEquals(0, slider.getMinWidth());
    }

    @Test void claimsOnlyDeliberateHorizontalGesturesWithinTheControl() {
        UiRangeSlider slider = slider();
        assertTrue(slider.capturesPointerGesture(20, 20, Input.Buttons.LEFT, 20, 1));
        assertFalse(slider.capturesPointerGesture(20, 20, Input.Buttons.LEFT, 1, 20));
        assertFalse(slider.capturesPointerGesture(20, 20, Input.Buttons.LEFT, 3, 1));
        assertFalse(slider.capturesPointerGesture(-1, 20, Input.Buttons.LEFT, 20, 1));
        assertFalse(slider.capturesPointerGesture(20, 20, Input.Buttons.RIGHT, 20, 1));
        slider.setDisabled(true); assertFalse(slider.capturesPointerGesture(20, 20, Input.Buttons.LEFT, 20, 1));
    }

    @Test void tinyStepsAndHugeFiniteDomainsKeepValidEndpoints() {
        UiRangeSlider tiny = new UiRangeSlider(NoGlUiContext.create(), 0, 1, 1e-10f, .25f, .75f);
        assertEquals(.25f, tiny.getLowerValue(), .000001f); assertEquals(.75f, tiny.getUpperValue(), .000001f);
        UiRangeSlider huge = new UiRangeSlider(NoGlUiContext.create(), -Float.MAX_VALUE, Float.MAX_VALUE, 1e20f, 0, Float.MAX_VALUE);
        assertTrue(Float.isFinite(huge.getLowerValue())); assertEquals(Float.MAX_VALUE, huge.getUpperValue());
        UiRangeSlider uneven = new UiRangeSlider(NoGlUiContext.create(), 0, 10, 3, 0, 10);
        assertEquals(10, uneven.getUpperValue()); uneven.setLowerValue(8.9f); assertEquals(9, uneven.getLowerValue());
    }

    private static boolean key(UiRangeSlider slider, int code) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(code);
        slider.fire(event); return event.isHandled();
    }
    private static InputListener pointer(UiRangeSlider slider) {
        for (int i = slider.getListeners().size - 1; i >= 0; i--)
            if (slider.getListeners().get(i) instanceof InputListener) return (InputListener)slider.getListeners().get(i);
        throw new AssertionError("Missing slider input listener");
    }
}
