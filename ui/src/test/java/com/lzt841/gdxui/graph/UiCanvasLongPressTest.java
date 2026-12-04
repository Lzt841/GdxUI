package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiLongPressTimer;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCanvasLongPressTest {
    @Test void cappedFrameDeltaStillOpensOneMenuAfterARealHold() {
        Clock clock = new Clock(); TestCanvas canvas = new TestCanvas(clock);
        down(canvas); clock.now = 600_000_000L; canvas.act(1f / 15);
        assertEquals(1, canvas.menus);
        canvas.act(1); up(canvas); assertEquals(1, canvas.menus);
    }

    @Test void deterministicStageTimeAndRestartAfterReleaseRemainSupported() {
        Clock clock = new Clock(); TestCanvas canvas = new TestCanvas(clock);
        down(canvas); canvas.act(.3f); up(canvas); canvas.act(.4f); assertEquals(0, canvas.menus);
        down(canvas); canvas.act(.3f); assertEquals(0, canvas.menus);
        canvas.act(.3f); assertEquals(1, canvas.menus);
    }

    @Test void movementBeyondSlopCannotRearmByReturningBeforeTheNextFrame() {
        Clock clock = new Clock(); TestCanvas canvas = new TestCanvas(clock);
        down(canvas); listener(canvas).touchDragged(new InputEvent(), 30, 20, 0);
        listener(canvas).touchDragged(new InputEvent(), 20, 20, 0);
        clock.now = 1_000_000_000L; canvas.act(.7f); assertEquals(0, canvas.menus);
        up(canvas); down(canvas); canvas.act(.6f); assertEquals(1, canvas.menus);
    }

    @Test void cancellationPinchAndHidingClearThePendingHold() {
        Clock clock = new Clock(); TestCanvas canvas = new TestCanvas(clock);
        down(canvas); canvas.act(.3f); canvas.cancelGesture(); clock.now = 1_000_000_000L; canvas.act(1);
        assertEquals(0, canvas.menus);
        down(canvas); listener(canvas).touchDown(new InputEvent(), 60, 20, 1, Input.Buttons.LEFT);
        listener(canvas).touchUp(new InputEvent(), 60, 20, 1, Input.Buttons.LEFT); canvas.act(1);
        assertEquals(0, canvas.menus);
        up(canvas); down(canvas); canvas.setVisible(false); canvas.setVisible(true); canvas.act(1);
        assertEquals(0, canvas.menus);
        down(canvas); canvas.act(.6f); assertEquals(1, canvas.menus);
    }

    private static void down(TestCanvas canvas) { assertTrue(listener(canvas).touchDown(new InputEvent(), 20, 20, 0, Input.Buttons.LEFT)); }
    private static void up(TestCanvas canvas) { listener(canvas).touchUp(new InputEvent(), 20, 20, 0, Input.Buttons.LEFT); }
    private static InputListener listener(TestCanvas canvas) { return (InputListener)canvas.getListeners().first(); }
    private static final class Clock implements LongSupplier {
        long now;
        @Override public long getAsLong() { return now; }
    }
    private static final class TestCanvas extends UiCanvas {
        int menus;
        TestCanvas(Clock clock) { super(NoGlUiContext.create(), new UiLongPressTimer(clock)); setSize(200, 200); }
        @Override protected boolean isTouchInput() { return true; }
        @Override protected boolean onCanvasContextMenu(float x, float y) { menus++; return true; }
    }
}
