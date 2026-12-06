package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiResponsiveUniformLayoutTest {
    private Files previousFiles;
    @BeforeEach void filesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void uniformGridGrowsBothAxesWithIdenticalCellDimensions() {
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 2).gap(10).pad(5);
        Actor a = raw(40, 20), b = raw(70, 40), c = raw(30, 10); grid.add(a).add(b).add(c);
        assertEquals(160, grid.getPrefWidth(), .001f); assertEquals(100, grid.getPrefHeight(), .001f);
        grid.setSize(220, 160); grid.validate();
        bounds(a, 5, 85, 100, 70); bounds(b, 115, 85, 100, 70); bounds(c, 5, 5, 100, 70);
        assertEquals(2, grid.getRowCount()); assertEquals(0, grid.getRow(a)); assertEquals(1, grid.getColumn(b)); assertEquals(1, grid.getRow(c));
    }
    @Test void uniformGridUsesLargestMinimumInEveryCellAndAllowsDocumentedOverflow() {
        Probe a = new Probe(80, 100, 0, 30, 40, 0), b = new Probe(20, 60, 0, 10, 20, 0);
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 2).gap(10).pad(5).add(a).add(b).add(raw(20, 10));
        assertEquals(180, grid.getMinWidth(), .001f); assertEquals(80, grid.getMinHeight(), .001f);
        grid.setSize(100, 50); grid.validate();
        bounds(a, 5, 15, 80, 30); bounds(b, 95, 15, 80, 30); bounds(grid.getChildren().get(2), 5, -25, 80, 30);
    }
    @Test void uniformGridHonorsChildMaximumsAndAlignmentWithinEqualCells() {
        Probe child = new Probe(0, 40, 50, 0, 20, 30);
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 1).gap(0).add(child);
        grid.setSize(100, 80); grid.validate(); bounds(child, 25, 25, 50, 30);
        grid.align(Align.topRight); grid.validate(); bounds(child, 50, 50, 50, 30);
        grid.fill(false).align(Align.bottomLeft); grid.validate(); bounds(child, 0, 0, 40, 20);
        grid.fill(true, false).align(Align.right); grid.validate(); bounds(child, 50, 30, 50, 20);
        assertTrue(grid.isFillX()); assertFalse(grid.isFillY()); assertEquals(Align.right, grid.getAlignment());
    }
    @Test void uniformGridExcludesHiddenChildrenAndTracksReordersAndReparenting() {
        Actor a = raw(50, 20), b = raw(60, 30), c = raw(70, 40);
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 2).gap(0).add(a).add(b).add(c);
        b.setVisible(false); grid.setSize(200, 100); grid.validate();
        assertEquals(1, grid.getRowCount()); assertEquals(-1, grid.getRow(b)); assertEquals(1, grid.getColumn(c));
        c.toBack(); grid.validate(); assertEquals(0, grid.getColumn(c)); assertEquals(1, grid.getColumn(a));
        Group other = new Group(); other.addActor(c); assertEquals(0, grid.getColumn(a)); assertThrows(IllegalArgumentException.class, () -> grid.getRow(c));
        b.setVisible(true); grid.columns(1); grid.validate(); assertEquals(2, grid.getRowCount()); assertEquals(1, grid.getRow(b));
        grid.clearChildren(); assertEquals(0, grid.getPrefWidth(), .001f); assertEquals(0, grid.getPrefHeight(), .001f);
    }
    @Test void uniformGridKeepsRawNaturalSizesAcrossItsOwnPlacement() {
        Actor raw = raw(40, 20); UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 2).gap(0).add(raw);
        grid.setSize(300, 100); grid.validate(); assertEquals(80, grid.getPrefWidth(), .001f); assertEquals(20, grid.getPrefHeight(), .001f);
        raw.setSize(70, 30); assertEquals(140, grid.getPrefWidth(), .001f); assertEquals(30, grid.getPrefHeight(), .001f);
        grid.validate(); stable(grid);
    }
    @Test void uniformGridAssignsWidthBeforeWrappedHeightAndHandlesExplicitZero() {
        Wrapped child = new Wrapped(400, 20); UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 2).gap(0).add(child).add(raw(40, 10));
        assertEquals(20, grid.getPrefHeight(), .001f);
        grid.setWidth(200); assertEquals(80, grid.getPrefHeight(), .001f); grid.setHeight(120); grid.validate(); assertEquals(100, child.getWidth(), .001f);
        grid.setWidth(400); assertEquals(40, grid.getPrefHeight(), .001f);
        grid.setSize(0, 100); assertEquals(8000, grid.getPrefHeight(), .001f); grid.validate(); assertEquals(0, child.getWidth(), .001f);
    }
    @Test void uniformHeightOnlyResizeRetainsMeasurementsWhileRowsGrow() {
        Probe child = new Probe(0, 50, 0, 0, 30, 0);
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 1).gap(0).add(child).add(raw(10, 20)); grid.setSize(200, 100); grid.validate();
        long measured = grid.getMeasurementCount(); int reads = child.reads;
        grid.setHeight(200); grid.validate(); assertEquals(100, child.getHeight(), .001f);
        assertEquals(measured, grid.getMeasurementCount()); assertEquals(reads, child.reads); stable(grid);
    }
    @Test void uniformGridReactsToSpacingPaddingFontGenerationAndChildInvalidation() {
        UiContext ui = NoGlUiContext.create(); Probe child = new Probe(0, 40, 0, 0, 20, 0);
        UiUniformGrid grid = new UiUniformGrid(ui, 2).gap(10).pad(5).add(child).add(raw(50, 30));
        assertEquals(120, grid.getPrefWidth(), .001f); ui.metrics().setSpacingScale(2); assertEquals(140, grid.getPrefWidth(), .001f);
        ui.metrics().setPaddingScale(2); assertEquals(160, grid.getPrefWidth(), .001f);
        grid.setSize(300, 200); grid.validate(); long measured = grid.getMeasurementCount(); ui.fonts().setScaleMultiplier(1.5f); grid.validate(); assertTrue(grid.getMeasurementCount() > measured);
        measured = grid.getMeasurementCount(); child.invalidateHierarchy(); grid.validate(); assertTrue(grid.getMeasurementCount() > measured); stable(grid);
    }
    @Test void uniformGridEmptyPaddingDoesNotReserveEmptyColumnsOrRows() {
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create(), 4).gap(12).pad(1, 2, 3, 4);
        assertEquals(6, grid.getPrefWidth(), .001f); assertEquals(4, grid.getPrefHeight(), .001f); assertEquals(0, grid.getRowCount());
        grid.setSize(0, 0); grid.validate(); stable(grid);
    }
    @Test void uniformGridRejectsInvalidSettingsAndCyclesAtomically() {
        UiUniformGrid grid = new UiUniformGrid(NoGlUiContext.create()); Actor child = raw(20, 10); grid.add(child);
        assertThrows(IllegalArgumentException.class, () -> grid.columns(0)); assertEquals(2, grid.getColumnCount());
        assertThrows(IllegalArgumentException.class, () -> grid.gap(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> grid.gap(3, -1));
        assertThrows(IllegalArgumentException.class, () -> grid.pad(Float.POSITIVE_INFINITY)); assertThrows(IllegalArgumentException.class, () -> grid.align(Align.left | Align.right));
        assertThrows(IllegalArgumentException.class, () -> grid.add(grid)); Group parent = new Group(); parent.addActor(grid);
        assertThrows(IllegalArgumentException.class, () -> grid.add(parent)); assertThrows(IllegalArgumentException.class, () -> grid.add(null)); assertSame(grid, child.getParent());
    }

    @Test void responsiveChoosesLargestFittingBreakpointRegardlessOfInsertionOrder() {
        UiResponsiveLayout layout = new UiResponsiveLayout(NoGlUiContext.create()).add("wide", 600, raw(80, 30)).add("small", 100, raw(40, 20)).add("medium", 300, raw(60, 25));
        assertEquals("small", layout.getActiveKey());
        for (float width : new float[]{0, 99, 100, 299, 300, 599, 600, 1000}) {
            layout.setSize(width, 100); layout.validate(); assertEquals(width < 300 ? "small" : width < 600 ? "medium" : "wide", layout.getActiveKey());
        }
        assertEquals(Arrays.asList("wide", "small", "medium"), layout.getKeys()); assertEquals(300, layout.getBreakpoint("medium"), .001f);
    }
    @Test void responsiveUsesOuterLogicalWidthIndependentOfPaddingAndFontScale() {
        UiContext ui = NoGlUiContext.create(); UiResponsiveLayout layout = new UiResponsiveLayout(ui).pad(20).add("small", new Actor()).add("wide", 300, new Actor());
        layout.setSize(300, 200); layout.validate(); assertEquals("wide", layout.getActiveKey()); assertEquals(260, layout.getActivePage().getWidth(), .001f);
        ui.metrics().setSpacingScale(2); ui.fonts().setScaleMultiplier(2); layout.validate(); assertEquals("wide", layout.getActiveKey()); assertEquals(220, layout.getActivePage().getWidth(), .001f);
    }
    @Test void responsiveReusesItsRealPageAndPreservesDraftsAcrossResize() {
        UiContext ui = NoGlUiContext.create(); UiTextField narrow = new UiTextField(ui).text("narrow draft"), wide = new UiTextField(ui).text("wide draft");
        UiResponsiveLayout layout = new UiResponsiveLayout(ui).add("small", narrow).add("wide", 300, wide);
        layout.setSize(250, 80); layout.validate(); assertSame(narrow, layout.getActivePage());
        layout.setWidth(600); layout.validate(); assertSame(wide, layout.getActivePage()); assertEquals("wide draft", wide.getText());
        layout.setWidth(250); layout.validate(); assertSame(narrow, layout.getActivePage()); assertEquals("narrow draft", narrow.getText());
        assertTrue(narrow.isVisible()); assertTrue(wide.isVisible()); assertFalse(wide.getParent().isVisible());
    }
    @Test void responsiveOnlyMeasuresActsDrawsAndHitsTheActivePage() {
        Counting narrow = new Counting(), wide = new Counting(); UiResponsiveLayout layout = new UiResponsiveLayout(NoGlUiContext.create()).add("small", narrow).add("wide", 300, wide);
        layout.setSize(200, 100); layout.validate(); layout.act(1); layout.draw(null, 1);
        assertEquals(1, narrow.acts); assertEquals(1, narrow.draws); assertEquals(0, wide.reads); assertEquals(0, wide.acts); assertEquals(0, wide.draws);
        assertSame(narrow, layout.hit(30, 20, true)); layout.setWidth(400); layout.validate(); layout.act(1); layout.draw(null, 1);
        assertEquals(1, narrow.acts); assertEquals(1, wide.acts); assertSame(wide, layout.hit(30, 20, true)); stable(layout);
    }
    @Test void responsiveCancellationHasOneCorrectlyTargetedEventAndNoPerFrameRetry() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); int[] events = {0}, callbacks = {0}; layout.onChange(key -> callbacks[0]++);
        Group parent = new Group(); parent.addActor(layout);
        ChangeListener veto = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertSame(layout, event.getTarget()); events[0]++; event.cancel(); } };
        parent.addCaptureListener(veto); layout.setWidth(400); layout.validate(); assertEquals("small", layout.getActiveKey()); assertEquals(1, events[0]); assertEquals(0, callbacks[0]);
        stable(layout); assertEquals(1, events[0]); assertFalse(layout.refresh()); assertEquals(2, events[0]);
        parent.removeCaptureListener(veto); assertTrue(layout.refresh()); assertEquals("wide", layout.getActiveKey()); assertEquals(1, callbacks[0]); stable(layout);
    }
    @Test void responsiveChangeListenerExceptionRollsBackAndDoesNotRetryUntilAsked() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); int[] calls = {0};
        ChangeListener failure = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (calls[0]++ == 0) throw new IllegalStateException("listener"); } };
        layout.addListener(failure); layout.setWidth(400); assertThrows(RuntimeException.class, layout::validate); assertEquals("small", layout.getActiveKey());
        layout.validate(); assertEquals(1, calls[0]); layout.removeListener(failure); assertTrue(layout.refresh()); assertEquals("wide", layout.getActiveKey());
    }
    @Test void responsiveHonorsOutgoingFocusVetoThenExplicitRefreshCanSwitch() {
        UiResponsiveLayout layout = responsive(); Actor small = layout.getPage("small"), wide = layout.getPage("wide");
        TestStage stage = TestStage.create(); stage.addActor(layout); layout.setSize(200, 100); layout.validate(); assertTrue(stage.setKeyboardFocus(small));
        FocusListener veto = new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } };
        small.addListener(veto); layout.setWidth(400); layout.validate(); assertEquals("small", layout.getActiveKey()); assertSame(small, stage.getKeyboardFocus());
        assertFalse(stage.setKeyboardFocus(wide)); small.removeListener(veto); layout.validate(); assertEquals("small", layout.getActiveKey());
        assertTrue(layout.refresh()); assertNull(stage.getKeyboardFocus()); assertEquals("wide", layout.getActiveKey()); assertFalse(stage.setKeyboardFocus(small)); assertTrue(stage.setKeyboardFocus(wide));
    }
    @Test void responsiveCancelledFocusRedirectRestoresOriginalKeyboardAndScrollFocus() {
        UiResponsiveLayout layout = responsive(); Actor small = layout.getPage("small"), wide = layout.getPage("wide");
        TestStage stage = TestStage.create(); stage.addActor(layout); layout.setSize(200, 100); layout.validate(); stage.setKeyboardFocus(small); stage.setScrollFocus(small);
        layout.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertTrue(stage.setKeyboardFocus(wide)); assertTrue(stage.setScrollFocus(wide)); event.cancel(); } });
        layout.setWidth(400); layout.validate(); assertSame(small, stage.getKeyboardFocus()); assertSame(small, stage.getScrollFocus()); assertEquals("small", layout.getActiveKey());
    }
    @Test void responsiveBlocksDirectInputIntoInactivePagesAfterResize() {
        Actor small = new Actor(), wide = new Actor(); int[] keys = {0}; small.addListener(new InputListener() { @Override public boolean keyDown(InputEvent event, int code) { keys[0]++; return true; } });
        UiResponsiveLayout layout = new UiResponsiveLayout(NoGlUiContext.create()).add("small", small).add("wide", 300, wide);
        layout.setSize(200, 100); layout.validate(); key(small); assertEquals(1, keys[0]); layout.setWidth(400); layout.validate(); key(small); assertEquals(1, keys[0]);
        layout.setWidth(200); layout.validate(); key(small); assertEquals(2, keys[0]);
    }
    @Test void responsiveWidthAndConfigurationChangesRetryRejectedSelectionButHeightDoesNot() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); int[] events = {0};
        layout.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { events[0]++; event.cancel(); } });
        layout.setWidth(400); layout.validate(); assertEquals(1, events[0]); layout.setHeight(200); layout.validate(); assertEquals(1, events[0]);
        layout.setWidth(500); layout.validate(); assertEquals(2, events[0]); layout.breakpoint("wide", 350); layout.validate(); assertEquals(3, events[0]);
    }
    @Test void responsiveExternalReparentPrunesBreakpointAndSelectsTheRemainingPage() {
        UiResponsiveLayout layout = responsive(); layout.setSize(400, 100); layout.validate(); Actor wide = layout.getActivePage();
        Group other = new Group(); other.addActor(wide); assertEquals("small", layout.getActiveKey()); assertSame(other, wide.getParent()); assertEquals(Collections.singletonList("small"), layout.getKeys());
        assertThrows(IllegalArgumentException.class, () -> layout.getBreakpoint("wide")); layout.getPage("small").remove(); assertNull(layout.getActivePage());
    }
    @Test void responsiveRemovingActivePageSelectsCorrectRemainingBreakpointInOneTransaction() {
        UiResponsiveLayout layout = new UiResponsiveLayout(NoGlUiContext.create()).add("large", 800, raw(10, 10)).add("small", new Actor()).add("middle", 300, raw(10, 10));
        layout.setSize(500, 100); layout.validate(); int[] events = {0}; layout.onChange(key -> events[0]++);
        assertTrue(layout.removePage("middle")); assertEquals("small", layout.getActiveKey()); assertEquals(1, events[0]);
        assertTrue(layout.clearPages()); assertNull(layout.getActiveKey()); assertEquals(2, events[0]); assertFalse(layout.clearPages());
    }
    @Test void responsiveRejectedRemovalAndClearLeavePagesAndBreakpointsUnchanged() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); ChangeListener veto = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } };
        layout.addListener(veto); assertFalse(layout.removePage("small")); assertFalse(layout.clearPages()); assertEquals(2, layout.getKeys().size()); assertEquals(0, layout.getBreakpoint("small"), .001f);
        layout.removeListener(veto); assertTrue(layout.removePage("small")); assertEquals("wide", layout.getActiveKey()); assertTrue(layout.removePage("wide")); assertNull(layout.getActiveKey());
    }
    @Test void responsiveManualSelectionLastsUntilWidthOrConfigurationChange() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); assertTrue(layout.show("wide")); layout.validate(); assertEquals("wide", layout.getActiveKey()); stable(layout);
        assertTrue(layout.refresh()); assertEquals("small", layout.getActiveKey()); assertTrue(layout.show(null)); layout.validate(); assertNull(layout.getActiveKey()); assertTrue(layout.refresh());
    }
    @Test void responsiveRejectsInvalidAndReentrantConfigurationWithoutPartialMutation() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate();
        assertThrows(IllegalArgumentException.class, () -> layout.add("duplicate", 300, new Actor())); assertThrows(IllegalArgumentException.class, () -> layout.add("invalid", Float.NaN, new Actor()));
        assertThrows(IllegalArgumentException.class, () -> layout.breakpoint("wide", -1)); assertThrows(IllegalArgumentException.class, () -> layout.breakpoint("wide", 0)); assertThrows(IllegalArgumentException.class, () -> layout.breakpoint("missing", 20));
        int[] attempts = {0}; layout.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (attempts[0]++ == 0) layout.breakpoint("wide", 600); } });
        layout.setWidth(400); assertThrows(RuntimeException.class, layout::validate); assertEquals(300, layout.getBreakpoint("wide"), .001f); assertEquals("small", layout.getActiveKey()); assertTrue(layout.refresh());
    }
    @Test void responsiveAcceptedCallbackCanChangeBreakpointsAndAddPages() {
        UiResponsiveLayout layout = responsive(); layout.setSize(200, 100); layout.validate(); int[] calls = {0};
        layout.onChange(key -> {
            calls[0]++;
            if ("wide".equals(key)) { layout.breakpoint("wide", 350); layout.add("largest", 900, raw(90, 40)); }
        });
        layout.setWidth(400); layout.validate(); assertEquals("wide", layout.getActiveKey()); assertEquals(350, layout.getBreakpoint("wide"), .001f); assertEquals(1, calls[0]);
        layout.setWidth(1000); layout.validate(); assertEquals("largest", layout.getActiveKey()); assertEquals(2, calls[0]); stable(layout);
    }

    private static UiResponsiveLayout responsive() { return new UiResponsiveLayout(NoGlUiContext.create()).add("small", raw(40, 20)).add("wide", 300, raw(80, 30)); }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void stable(UiRetainedLayout layout) {
        layout.validate(); long measures = layout.getMeasurementCount(), placements = layout.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { layout.act(1f / 60); layout.getPrefWidth(); layout.getPrefHeight(); layout.validate(); }
        assertEquals(measures, layout.getMeasurementCount()); assertEquals(placements, layout.getLayoutCount());
    }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .001f); assertEquals(y, actor.getY(), .001f); assertEquals(width, actor.getWidth(), .001f); assertEquals(height, actor.getHeight(), .001f); }
    private static void key(Actor actor) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(Input.Keys.A); actor.fire(event); }
    private static class Probe extends Widget {
        final float minW, prefW, maxW, minH, prefH, maxH; int reads;
        Probe(float minW, float prefW, float maxW, float minH, float prefH, float maxH) { this.minW = minW; this.prefW = prefW; this.maxW = maxW; this.minH = minH; this.prefH = prefH; this.maxH = maxH; }
        @Override public float getMinWidth() { reads++; return minW; }
        @Override public float getPrefWidth() { reads++; return prefW; }
        @Override public float getMaxWidth() { reads++; return maxW; }
        @Override public float getMinHeight() { reads++; return minH; }
        @Override public float getPrefHeight() { reads++; return prefH; }
        @Override public float getMaxHeight() { reads++; return maxH; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height) { super(0, width, 0, 0, height, 0); }
        @Override public float getPrefHeight() { reads++; return Math.max(1, (float)Math.ceil(prefW / Math.max(1, getWidth()))) * prefH; }
    }
    private static final class Counting extends Probe {
        int acts, draws;
        Counting() { super(0, 100, 0, 0, 40, 0); }
        @Override public void act(float delta) { acts++; }
        @Override public void draw(Batch batch, float alpha) { draws++; }
    }
    private static final class Root extends Group { void stage(Stage value) { setStage(value); } }
    private static final class TestStage extends Stage {
        Root root; Actor keyboard, scroll;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
                stage.root = new Root(); stage.root.stage(stage); return stage;
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (focus(keyboard, actor, FocusListener.FocusEvent.Type.keyboard)) { keyboard = actor; return true; } return false; }
        @Override public boolean setScrollFocus(Actor actor) { if (focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) { scroll = actor; return true; } return false; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override protected void actorRemoved(Actor actor) { }
        private boolean focus(Actor previous, Actor next, FocusListener.FocusEvent.Type type) {
            if (previous == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (previous != null && previous.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(previous); if (next.fire(event)) return false; }
            return true;
        }
    }
}
