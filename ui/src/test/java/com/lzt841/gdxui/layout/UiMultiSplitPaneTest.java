package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiScrollPane;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiMultiSplitPaneTest {
    private Files previousFiles;
    @BeforeEach void filesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void horizontalPanesShareSurplusAboveMinimumByWeightAndKeepGaps() {
        Actor a = raw(30, 20), b = raw(40, 30), c = raw(50, 40);
        UiMultiSplitPane split = split().dividerSize(10).pad(5).add(a, 1).add(b, 2).add(c, 1).minimum(a, 20).minimum(b, 20).minimum(c, 20);
        split.setSize(310, 100); split.validate(); bounds(a, 5, 5, 75, 90); bounds(b, 90, 5, 130, 90); bounds(c, 230, 5, 75, 90);
        assertEquals(3, split.getVisiblePaneCount()); assertEquals(2, split.getDividerCount()); assertEquals(85, split.getDividerPosition(0), .001f); assertEquals(225, split.getDividerPosition(1), .001f);
        assertEquals(2, split.getWeight(b), .001f); assertEquals(20, split.getMinimum(a), .001f);
    }
    @Test void verticalPanesFollowTopToBottomOrderAndUseLogicalYDividerPosition() {
        Actor a = raw(40, 30), b = raw(60, 20), c = raw(30, 10);
        UiMultiSplitPane split = split().orientation(UiMultiSplitPane.Orientation.VERTICAL).dividerSize(10).pad(5).add(a).add(b).add(c);
        split.setSize(200, 330); split.validate(); bounds(a, 5, 225, 190, 100); bounds(b, 5, 115, 190, 100); bounds(c, 5, 5, 190, 100);
        assertEquals(220, split.getDividerPosition(0), .001f); assertEquals(110, split.getDividerPosition(1), .001f);
        assertTrue(split.moveDivider(0, 20)); assertEquals(120, split.getPaneSize(a), .001f); assertEquals(80, split.getPaneSize(b), .001f); assertEquals(100, split.getPaneSize(c), .001f); assertEquals(200, split.getDividerPosition(0), .001f);
    }
    @Test void boundedMaximumRedistributesUnusedWeightWithoutViolatingOtherMinimums() {
        Probe a = new Probe(20, 40, 50, 0, 20, 0), b = new Probe(20, 40, 0, 0, 20, 0), c = new Probe(20, 40, 0, 0, 20, 0);
        UiMultiSplitPane split = split().dividerSize(10).add(a, 5).add(b, 1).add(c, 1); split.setSize(320, 60); split.validate();
        assertEquals(50, split.getPaneSize(a), .001f); assertEquals(125, split.getPaneSize(b), .001f); assertEquals(125, split.getPaneSize(c), .001f);
        assertFalse(split.moveDivider(0, 20)); assertTrue(split.moveDivider(0, -20)); assertEquals(30, a.getWidth(), .001f); assertEquals(145, b.getWidth(), .001f); assertEquals(125, c.getWidth(), .001f);
    }
    @Test void allBoundedPanesLeaveTrailingSpaceAndExplicitMinimumWinsConflictingMaximum() {
        Probe a = new Probe(0, 40, 50, 0, 20, 0), b = new Probe(0, 40, 60, 0, 20, 0);
        UiMultiSplitPane split = split().dividerSize(10).add(a).add(b).minimum(a, 70); split.setSize(300, 60); split.validate();
        assertEquals(70, a.getWidth(), .001f); assertEquals(60, b.getWidth(), .001f); assertEquals(140, b.getRight(), .001f);
    }
    @Test void zeroWeightsShareSurplusAndIndividualZeroWeightRetainsOnlyMinimum() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a, 0).add(b, 0).minimum(a, 20).minimum(b, 40);
        split.setSize(200, 60); split.validate(); assertEquals(90, a.getWidth(), .001f); assertEquals(110, b.getWidth(), .001f);
        split.weight(b, 1); split.validate(); assertEquals(20, a.getWidth(), .001f); assertEquals(180, b.getWidth(), .001f);
    }
    @Test void explicitMoveTouchesOnlyAdjacentActualAllocationsAndRetainsThemAcrossValidation() {
        Actor a = raw(40, 20), b = raw(40, 20), c = raw(40, 20); UiMultiSplitPane split = split().dividerSize(10).add(a).add(b).add(c);
        split.setSize(320, 60); split.validate(); assertTrue(split.moveDivider(1, 30));
        assertEquals(100, a.getWidth(), .001f); assertEquals(130, b.getWidth(), .001f); assertEquals(70, c.getWidth(), .001f); stable(split);
        split.setWidth(620); split.validate(); assertEquals(200, a.getWidth(), .001f); assertEquals(260, b.getWidth(), .001f); assertEquals(140, c.getWidth(), .001f);
    }
    @Test void adjacentMinimumsClampBothMoveDirectionsAndNoopDoesNotEmit() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a).add(b).minimum(a, 30).minimum(b, 50);
        split.setSize(200, 60); split.validate(); AtomicInteger events = new AtomicInteger(); split.onChange(value -> events.incrementAndGet());
        assertTrue(split.moveDivider(0, -1000)); assertEquals(30, a.getWidth(), .001f); assertEquals(170, b.getWidth(), .001f);
        assertFalse(split.moveDivider(0, -1)); assertTrue(split.moveDivider(0, 1000)); assertEquals(150, a.getWidth(), .001f); assertEquals(50, b.getWidth(), .001f); assertEquals(2, events.get());
    }
    @Test void cancellationRestoresWeightsSizesAndSuppressesAcceptedCallback() {
        Actor a = raw(40, 20), b = raw(40, 20), c = raw(40, 20); UiMultiSplitPane split = split().dividerSize(10).add(a, 1).add(b, 2).add(c, 1);
        split.setSize(320, 60); split.validate(); AtomicInteger callbacks = new AtomicInteger(), events = new AtomicInteger(); split.onChange(value -> callbacks.incrementAndGet());
        split.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertSame(split, event.getTarget()); events.incrementAndGet(); assertEquals(95, split.getPaneSize(a), .001f); event.cancel(); } });
        assertFalse(split.moveDivider(0, 20)); assertEquals(75, a.getWidth(), .001f); assertEquals(150, b.getWidth(), .001f); assertEquals(75, c.getWidth(), .001f);
        assertEquals(1, split.getWeight(a), .001f); assertEquals(2, split.getWeight(b), .001f); assertEquals(1, events.get()); assertEquals(0, callbacks.get()); stable(split);
    }
    @Test void throwingOrReentrantPreviewRestoresAllocationAndReleasesGuard() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a).add(b); split.setSize(200, 60); split.validate(); AtomicInteger calls = new AtomicInteger();
        split.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (calls.getAndIncrement() == 0) split.weight(a, 4); } });
        assertThrows(RuntimeException.class, () -> split.moveDivider(0, 20)); assertEquals(1, split.getWeight(a), .001f); assertEquals(100, split.getPaneSize(a), .001f);
        assertTrue(split.moveDivider(0, 20)); assertEquals(120, a.getWidth(), .001f); assertEquals(80, b.getWidth(), .001f);
    }
    @Test void acceptedCallbackMayChangeConfigurationAfterTheCancellableTransaction() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a).add(b); split.setSize(200, 60); split.validate();
        split.onChange(value -> value.minimum(a, 30)); assertTrue(split.moveDivider(0, 20)); assertEquals(30, split.getMinimum(a), .001f); split.validate(); stable(split);
    }
    @Test void pointerDragUsesActualGapAndNeverStealsPaneContentHits() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(8).add(a).add(b); split.setSize(208, 100); split.validate();
        assertSame(a, split.hit(99, 40, true)); assertSame(split, split.hit(104, 40, true)); assertSame(b, split.hit(109, 40, true));
        pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDragged, 124, 41, 0, Input.Buttons.LEFT);
        assertTrue(split.isDragging()); assertEquals(120, split.getPaneSize(a), .001f); assertEquals(80, split.getPaneSize(b), .001f);
        pointer(split, InputEvent.Type.touchUp, 124, 41, 0, Input.Buttons.LEFT); assertFalse(split.isDragging());
    }
    @Test void orthogonalGestureYieldsAndMainAxisConfirmedGestureRemainsOwned() {
        UiMultiSplitPane split = split().dividerSize(8).add(raw(40, 20)).add(raw(40, 20)); split.setSize(208, 100); split.validate();
        assertTrue(split.capturesPointerGesture(104, 40, Input.Buttons.LEFT, 12, 2)); assertFalse(split.capturesPointerGesture(104, 40, Input.Buttons.LEFT, 2, 12));
        assertFalse(split.capturesPointerGesture(40, 40, Input.Buttons.LEFT, 12, 2)); assertFalse(split.capturesPointerGesture(104, 40, Input.Buttons.RIGHT, 12, 2));
        pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDragged, 105, 60, 0, Input.Buttons.LEFT); assertFalse(split.isDragging());
        assertEquals(100, split.getPaneSize(split.getChildren().first()), .001f);
        pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDragged, 124, 41, 0, Input.Buttons.LEFT);
        assertTrue(split.capturesPointerGesture(-100, -100, Input.Buttons.LEFT, 0, 100)); pointer(split, InputEvent.Type.touchUp, 124, 41, 0, Input.Buttons.LEFT);
    }
    @Test void verticalDragOwnsOnlyVerticalAxisAndDownwardMotionEnlargesUpperPane() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().orientation(UiMultiSplitPane.Orientation.VERTICAL).dividerSize(8).add(a).add(b); split.setSize(200, 208); split.validate();
        assertTrue(split.capturesPointerGesture(40, 104, Input.Buttons.LEFT, 2, 12)); assertFalse(split.capturesPointerGesture(40, 104, Input.Buttons.LEFT, 12, 2));
        pointer(split, InputEvent.Type.touchDown, 40, 104, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDragged, 41, 84, 0, Input.Buttons.LEFT);
        assertTrue(split.isDragging()); assertEquals(120, split.getPaneSize(a), .001f); assertEquals(80, split.getPaneSize(b), .001f);
    }
    @Test void keyboardDirectionFollowsRuntimeOrientationChanges() {
        Actor first = raw(40, 20), second = raw(40, 20);
        UiMultiSplitPane split = split().dividerSize(8).add(first).add(second);
        split.orientation(UiMultiSplitPane.Orientation.VERTICAL); split.setSize(200, 208); split.validate(); split.selectDivider(0);
        key(split, Input.Keys.DOWN); assertEquals(110, split.getPaneSize(first), .001f);
        key(split, Input.Keys.RIGHT); assertEquals(110, split.getPaneSize(first), .001f);
        split.orientation(UiMultiSplitPane.Orientation.HORIZONTAL); split.setSize(208, 100); split.validate();
        float previous = split.getPaneSize(first); key(split, Input.Keys.RIGHT); assertEquals(previous + 10, split.getPaneSize(first), .001f);
    }
    @Test void dividerCoexistsWithEnclosingScrollPaneWithoutExtendingHitBand() {
        UiMultiSplitPane split = split().dividerSize(8).add(raw(40, 400)).add(raw(40, 400)); UiScrollPane scroll = new UiScrollPane(NoGlUiContext.create(), split); scroll.setSize(208, 100); scroll.validate();
        split.setSize(208, 400); split.validate(); float divider = split.getDividerPosition(0);
        assertTrue(split.capturesPointerGesture(divider, 80, Input.Buttons.LEFT, 20, 1)); assertFalse(split.capturesPointerGesture(divider, 80, Input.Buttons.LEFT, 1, 20));
        assertNotSame(split, split.hit(divider - 5, 80, true)); assertNotSame(split, split.hit(divider + 5, 80, true));
    }
    @Test void hiddenRemovedResizedOrDisabledDragCannotKeepChangingAnOldDivider() {
        for (int scenario = 0; scenario < 5; scenario++) {
            UiMultiSplitPane split = split().dividerSize(8).add(raw(40, 20)).add(raw(40, 20)); split.setSize(208, 100); split.validate();
            pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDragged, 124, 40, 0, Input.Buttons.LEFT); assertTrue(split.isDragging());
            if (scenario == 0) split.setVisible(false); else if (scenario == 1) split.getChildren().first().remove(); else if (scenario == 2) split.setSize(300, 100);
            else if (scenario == 3) split.setDisabled(true); else { Group parent = new Group(); parent.addActor(split); split.remove(); }
            assertFalse(split.isDragging()); pointer(split, InputEvent.Type.touchDragged, 180, 40, 0, Input.Buttons.LEFT); assertFalse(split.isDragging());
        }
    }
    @Test void secondContactAndWrongButtonsNeverReplaceTheActiveDividerPointer() {
        Actor a = raw(40, 20); UiMultiSplitPane split = split().dividerSize(8).add(a).add(raw(40, 20)); split.setSize(208, 100); split.validate();
        pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.RIGHT); pointer(split, InputEvent.Type.touchDragged, 150, 40, 0, Input.Buttons.RIGHT); assertEquals(100, a.getWidth(), .001f);
        pointer(split, InputEvent.Type.touchDown, 104, 40, 0, Input.Buttons.LEFT); pointer(split, InputEvent.Type.touchDown, 104, 40, 1, Input.Buttons.LEFT);
        pointer(split, InputEvent.Type.touchDragged, 150, 40, 1, Input.Buttons.LEFT); assertEquals(100, a.getWidth(), .001f);
        pointer(split, InputEvent.Type.touchDragged, 124, 40, 0, Input.Buttons.LEFT); assertEquals(120, split.getPaneSize(a), .001f);
    }
    @Test void keyboardSelectsNeighborDividersAndResizesOnlyAlongOrientationAxis() {
        Actor a = raw(40, 20), b = raw(40, 20), c = raw(40, 20); UiMultiSplitPane split = split().dividerSize(10).keyboardStep(10).add(a).add(b).add(c);
        split.setSize(320, 60); split.validate(); assertTrue(split.selectDivider(0)); key(split, Input.Keys.RIGHT); assertEquals(110, a.getWidth(), .001f); assertEquals(90, b.getWidth(), .001f);
        key(split, Input.Keys.PAGE_DOWN); assertEquals(1, split.getSelectedDivider()); key(split, Input.Keys.LEFT); assertEquals(80, b.getWidth(), .001f); assertEquals(110, c.getWidth(), .001f);
        key(split, Input.Keys.UP); assertEquals(80, b.getWidth(), .001f); key(split, Input.Keys.HOME); assertEquals(0, b.getWidth(), .001f); key(split, Input.Keys.END); assertEquals(190, b.getWidth(), .001f);
        key(split, Input.Keys.PAGE_UP); assertEquals(0, split.getSelectedDivider());
    }
    @Test void descendantKeyboardInputDoesNotResizeAnAncestorSplitPane() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a).add(b); split.setSize(200, 60); split.validate(); split.selectDivider(0);
        key(a, Input.Keys.RIGHT); assertEquals(100, a.getWidth(), .001f); assertEquals(100, b.getWidth(), .001f);
    }
    @Test void nativeHideReorderAndReparentPreserveOnlyRemainingPaneConfigurations() {
        Actor a = raw(40, 20), b = raw(40, 20), c = raw(40, 20); UiMultiSplitPane split = split().dividerSize(0).add(a, 1).add(b, 2).add(c, 1);
        split.setSize(400, 100); split.validate(); b.setVisible(false); split.validate(); assertEquals(2, split.getVisiblePaneCount()); assertEquals(200, a.getWidth(), .001f); assertEquals(0, split.getPaneSize(b), .001f);
        c.toBack(); split.validate(); assertEquals(0, c.getX(), .001f); assertEquals(2, split.getWeight(b), .001f);
        Group other = new Group(); other.addActor(c); assertThrows(IllegalArgumentException.class, () -> split.getWeight(c)); b.setVisible(true); split.validate(); assertEquals(1, split.getDividerCount());
        split.add(c); split.validate(); assertEquals(1, split.getWeight(c), .001f); assertEquals(2, split.getWeight(b), .001f);
    }
    @Test void minimumOverflowAndZeroOneEmptyPanesHavePredictableFiniteGeometry() {
        Actor a = raw(40, 20), b = raw(40, 20); UiMultiSplitPane split = split().dividerSize(10).pad(5).add(a).add(b).minimum(a, 70).minimum(b, 90); split.setSize(100, 40); split.validate();
        assertEquals(180, split.getMinWidth(), .001f); assertEquals(70, a.getWidth(), .001f); assertEquals(90, b.getWidth(), .001f); assertTrue(b.getRight() > split.getWidth());
        b.remove(); split.validate(); assertEquals(0, split.getDividerCount()); split.clearChildren(); assertEquals(10, split.getPrefWidth(), .001f); assertEquals(10, split.getPrefHeight(), .001f);
        split.setSize(0, 0); split.validate(); assertEquals(0, split.getVisiblePaneCount()); split.add(raw(40, 20)); split.validate(); assertEquals(0, split.getPaneSize(split.getChildren().first()), .001f);
    }
    @Test void widthDependentChildrenAreMeasuredAtFinalHorizontalAndVerticalWidths() {
        Wrapped a = new Wrapped(400, 20), b = new Wrapped(200, 20); UiMultiSplitPane split = split().dividerSize(0).add(a).add(b);
        split.setWidth(200); assertEquals(80, split.getPrefHeight(), .001f); split.setHeight(80); split.validate(); assertEquals(100, a.getWidth(), .001f);
        split.orientation(UiMultiSplitPane.Orientation.VERTICAL); assertEquals(60, split.getPrefHeight(), .001f); split.setHeight(120); split.validate(); assertEquals(200, a.getWidth(), .001f); assertEquals(200, b.getWidth(), .001f);
    }
    @Test void stableFramesAndHeightOnlyChangesReuseMainWidthMeasurementsInBothOrientations() {
        for (UiMultiSplitPane.Orientation orientation : UiMultiSplitPane.Orientation.values()) {
            Probe child = new Probe(0, 40, 0, 0, 20, 0); UiMultiSplitPane split = split().orientation(orientation).add(child).add(raw(60, 30)); split.setSize(300, 200); split.validate();
            long measured = split.getMeasurementCount(); int reads = child.reads; split.setHeight(300); split.validate(); assertEquals(measured, split.getMeasurementCount()); assertEquals(reads, child.reads); stable(split);
        }
    }
    @Test void fontSpacingPaddingAndContentChangesInvalidateTheRetainedMeasurements() {
        UiContext ui = NoGlUiContext.create(); Probe a = new Probe(0, 40, 0, 0, 20, 0); UiMultiSplitPane split = new UiMultiSplitPane(ui).dividerSize(10).pad(5).add(a).add(raw(40, 20)).minimum(a, 20); split.setSize(300, 100); split.validate();
        assertEquals(100, split.getPrefWidth(), .001f); ui.metrics().setSpacingScale(2); assertEquals(120, split.getPrefWidth(), .001f); assertEquals(80, split.getMinWidth(), .001f);
        ui.metrics().setPaddingScale(2); assertEquals(140, split.getPrefWidth(), .001f); long before = split.getMeasurementCount(); ui.fonts().setScaleMultiplier(1.6f); split.validate(); assertTrue(split.getMeasurementCount() > before);
        before = split.getMeasurementCount(); a.invalidateHierarchy(); split.validate(); assertTrue(split.getMeasurementCount() > before); stable(split);
    }
    @Test void cursorTracksOnlyActualDividerHoverAndOrientation() {
        UiMultiSplitPane split = split().dividerSize(8).add(raw(40, 20)).add(raw(40, 20)); split.setSize(208, 100); split.validate();
        pointer(split, InputEvent.Type.mouseMoved, 104, 40, -1, Input.Buttons.LEFT); assertEquals(Cursor.SystemCursor.HorizontalResize, split.getCursor(split)); assertEquals(Cursor.SystemCursor.Arrow, split.getCursor(split.getChildren().first()));
        split.orientation(UiMultiSplitPane.Orientation.VERTICAL); split.setSize(200, 208); split.validate(); pointer(split, InputEvent.Type.mouseMoved, 40, 104, -1, Input.Buttons.LEFT); assertEquals(Cursor.SystemCursor.VerticalResize, split.getCursor(split));
        split.setDisabled(true); assertEquals(Cursor.SystemCursor.Arrow, split.getCursor(split));
    }
    @Test void invalidConfigurationAndCyclesFailBeforeMutatingThePaneTree() {
        UiMultiSplitPane split = split(); Actor a = raw(40, 20); split.add(a);
        assertThrows(IllegalArgumentException.class, () -> split.orientation(null)); assertThrows(IllegalArgumentException.class, () -> split.add(new Actor(), Float.NaN)); assertEquals(1, split.getChildren().size);
        assertThrows(IllegalArgumentException.class, () -> split.weight(a, -1)); assertThrows(IllegalArgumentException.class, () -> split.minimum(a, Float.POSITIVE_INFINITY)); assertThrows(IllegalArgumentException.class, () -> split.dividerSize(-1));
        assertThrows(IllegalArgumentException.class, () -> split.keyboardStep(0)); assertThrows(IllegalArgumentException.class, () -> split.pad(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> split.moveDivider(0, Float.NaN));
        assertThrows(IndexOutOfBoundsException.class, () -> split.selectDivider(0)); assertThrows(IndexOutOfBoundsException.class, () -> split.moveDivider(0, 10));
        assertThrows(IllegalArgumentException.class, () -> split.add(split)); Group parent = new Group(); parent.addActor(split); assertThrows(IllegalArgumentException.class, () -> split.add(parent)); assertSame(split, a.getParent());
    }

    private static UiMultiSplitPane split() { return new UiMultiSplitPane(NoGlUiContext.create()); }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .002f); assertEquals(y, actor.getY(), .002f); assertEquals(width, actor.getWidth(), .002f); assertEquals(height, actor.getHeight(), .002f); }
    private static void stable(UiMultiSplitPane split) {
        split.validate(); long measured = split.getMeasurementCount(), layouts = split.getLayoutCount();
        for (int i = 0; i < 120; i++) { split.act(1f / 60); split.getPrefWidth(); split.getPrefHeight(); split.validate(); }
        assertEquals(measured, split.getMeasurementCount()); assertEquals(layouts, split.getLayoutCount());
    }
    private static void key(Actor actor, int code) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(code); actor.fire(event); }
    private static void pointer(Actor actor, InputEvent.Type type, float x, float y, int pointer, int button) {
        InputEvent event = new InputEvent(); event.setType(type); event.setStageX(x); event.setStageY(y); event.setPointer(pointer); event.setButton(button); event.setTouchFocus(false); actor.fire(event);
    }
    private static class Probe extends Widget {
        final float minW, prefW, maxW, minH, prefH, maxH; int reads;
        Probe(float minW, float prefW, float maxW, float minH, float prefH, float maxH) { this.minW = minW; this.prefW = prefW; this.maxW = maxW; this.minH = minH; this.prefH = prefH; this.maxH = maxH; }
        @Override public float getMinWidth() { reads++; return minW; } @Override public float getPrefWidth() { reads++; return prefW; } @Override public float getMaxWidth() { reads++; return maxW; }
        @Override public float getMinHeight() { reads++; return minH; } @Override public float getPrefHeight() { reads++; return prefH; } @Override public float getMaxHeight() { reads++; return maxH; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height) { super(0, width, 0, 0, height, 0); }
        @Override public float getPrefHeight() { reads++; return Math.max(1, (float)Math.ceil(prefW / Math.max(1, getWidth()))) * prefH; }
    }
}
