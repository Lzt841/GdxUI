package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import static org.junit.jupiter.api.Assertions.*;

class UiScrollPaneTouchTest {
    @Test void directDragTracksEveryPixelEvenWhenSmoothWheelScrollingIsEnabled() throws Exception {
        UiScrollPane pane = pane(context(), 300, 800, 300, 200);
        touch(pane, InputEvent.Type.touchDown, 80, 70);
        touch(pane, InputEvent.Type.touchDragged, 80, 74); // Below the tap threshold.
        assertEquals(0, pane.getScrollY());
        touch(pane, InputEvent.Type.touchDragged, 80, 100);
        assertEquals(30, pane.getScrollY(), .001f);
        assertEquals(pane.getScrollY(), pane.getVisualScrollY(), .001f, "The finger must not wait for wheel easing");
        assertEquals(-570, pane.getActor().getY(), .001f);
        touch(pane, InputEvent.Type.touchDragged, 80, 117);
        assertEquals(47, pane.getVisualScrollY(), .001f);
    }

    @Test void nestedBoundaryHandoffTracksTheFingerWithoutCountingTheMovedAncestorTwice() throws Exception {
        UiContext ui = context(); Group content = new Group(); content.setSize(300, 900);
        UiScrollPane inner = pane(ui, 260, 600, 260, 160); inner.setPosition(10, 640); content.addActor(inner);
        UiScrollPane outer = new UiScrollPane(ui, content); outer.setSize(300, 340); outer.validate();
        inner.setScrollY(inner.getMaxY() - 10); inner.updateVisualScroll();
        Vector2 down = inner.localToStageCoordinates(new Vector2(80, 60));
        touchStage(inner, InputEvent.Type.touchDown, down.x, down.y);
        touchStage(inner, InputEvent.Type.touchDragged, down.x, down.y + 40);
        assertEquals(inner.getMaxY(), inner.getVisualScrollY(), .001f);
        assertEquals(30, outer.getVisualScrollY(), .001f);
        touchStage(inner, InputEvent.Type.touchDragged, down.x, down.y + 60);
        assertEquals(50, outer.getVisualScrollY(), .001f, "Ancestor displacement must not enter the next pointer delta");
    }

    @Test void pressingMovingContentStopsItsInertiaImmediately() throws Exception {
        UiScrollPane pane = pane(context(), 300, 1200, 300, 200);
        pane.fling(1, 0, 600); pane.act(.03f);
        float position = pane.getVisualScrollY(); assertTrue(position > 0);
        touch(pane, InputEvent.Type.touchDown, 70, 70);
        assertFalse(pane.isFlinging()); pane.act(.1f);
        assertEquals(position, pane.getScrollY(), .001f); assertEquals(position, pane.getVisualScrollY(), .001f);
    }

    @Test void scrollbarThumbAlsoTracksWithoutASecondVisualInterpolation() throws Exception {
        UiScrollPane pane = pane(context(), 300, 800, 300, 200);
        pane.setScrollY(100); pane.updateVisualScroll();
        touch(pane, InputEvent.Type.touchDown, 297, 100);
        touch(pane, InputEvent.Type.touchDragged, 297, 80);
        assertTrue(pane.getScrollY() > 100);
        assertEquals(pane.getScrollY(), pane.getVisualScrollY(), .001f);
    }

    @Test void kineticTravelIsStableAcrossFrameRatesAndContinuesIntoAnAncestor() throws Exception {
        float[] distances = new float[3]; int sample = 0;
        for (int fps : new int[]{30, 60, 120}) {
            UiScrollPane pane = pane(context(), 300, 1400, 300, 200);
            pane.fling(1, 0, 900);
            for (int i = 0; i < fps / 2; i++) pane.act(1f / fps);
            distances[sample++] = pane.getVisualScrollY();
        }
        assertEquals(distances[0], distances[1], .1f); assertEquals(distances[0], distances[2], .1f);
        UiContext ui = context(); Group content = new Group(); content.setSize(300, 900);
        UiScrollPane inner = pane(ui, 260, 600, 260, 160); content.addActor(inner);
        UiScrollPane outer = new UiScrollPane(ui, content); outer.setSize(300, 340); outer.validate();
        inner.setScrollY(inner.getMaxY() - 2); inner.updateVisualScroll(); inner.fling(1, 0, 600);
        for (int i = 0; i < 10; i++) inner.act(1f / 60);
        assertTrue(outer.getVisualScrollY() > 50, "A fling crossing a nested edge continues into the available parent");
    }

    private static UiScrollPane pane(UiContext ui, float cw, float ch, float w, float h) {
        Actor content = new Actor(); content.setSize(cw, ch);
        UiScrollPane pane = new UiScrollPane(ui, content); pane.setSize(w, h); pane.validate(); return pane;
    }
    private static void touch(Actor actor, InputEvent.Type type, float x, float y) {
        Vector2 stage = actor.localToStageCoordinates(new Vector2(x, y)); touchStage(actor, type, stage.x, stage.y);
    }
    private static void touchStage(Actor actor, InputEvent.Type type, float x, float y) {
        InputEvent event = new InputEvent(); event.setType(type); event.setTouchFocus(false);
        event.setStageX(x); event.setStageY(y); event.setPointer(0); event.setButton(Input.Buttons.LEFT); actor.fire(event);
    }
    private static UiContext context() throws Exception {
        Class<?> type = Class.forName("sun.misc.Unsafe"); Field singleton = type.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        return (UiContext)type.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), UiContext.class);
    }
}
