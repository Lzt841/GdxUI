package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiButtonBarRadialLayoutTest {
    private Files previousFiles;
    @BeforeEach void filesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void buttonBarDefaultsToNaturalRightAlignedRowAndTopAlignment() {
        Actor a = raw(60, 20), b = raw(100, 30); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).pad(5).add(a).add(b);
        assertEquals(UiButtonBar.Mode.AUTO, bar.getMode()); assertEquals(178, bar.getPrefWidth(), .001f); assertEquals(40, bar.getPrefHeight(), .001f);
        bar.setSize(300, 80); bar.validate(); assertFalse(bar.isStacked()); bounds(a, 127, 45, 60, 30); bounds(b, 195, 45, 100, 30);
    }
    @Test void buttonBarStacksImmediatelyBelowNaturalRowThresholdWithoutReparenting() {
        Actor a = raw(60, 20), b = raw(100, 30); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).pad(5).add(a).add(b);
        bar.setSize(178, 100); bar.validate(); assertFalse(bar.isStacked()); bar.setWidth(177); assertTrue(bar.isStacked()); assertEquals(68, bar.getPrefHeight(), .001f);
        bar.setHeight(bar.getPrefHeight()); bar.validate(); bounds(a, 5, 43, 167, 20); bounds(b, 5, 5, 167, 30); assertSame(bar, a.getParent()); assertSame(bar, b.getParent());
        bar.setWidth(178); bar.validate(); assertFalse(bar.isStacked());
    }
    @Test void buttonBarEqualCellsRespectMaximumChildWidthAndGroupAlignment() {
        Probe a = new Probe(0, 40, 50, 0, 20, 0), b = new Probe(0, 100, 0, 0, 20, 0);
        UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).gap(10).equalWidth(true).align(Align.center).add(a).add(b);
        assertEquals(210, bar.getPrefWidth(), .001f); bar.setSize(250, 60); bar.validate();
        bounds(a, 45, 20, 50, 20); bounds(b, 130, 20, 100, 20); assertTrue(bar.isEqualWidth());
        bar.align(Align.bottomLeft); bar.validate(); bounds(a, 0, 0, 50, 20); bounds(b, 110, 0, 100, 20);
    }
    @Test void buttonBarForcedHorizontalShrinksProportionallyBetweenPreferredAndMinimum() {
        Probe a = new Probe(40, 100, 0, 10, 20, 0), b = new Probe(20, 80, 0, 10, 30, 0);
        UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).mode(UiButtonBar.Mode.HORIZONTAL).align(Align.topLeft).add(a).add(b);
        assertEquals(68, bar.getMinWidth(), .001f); bar.setSize(108, 50); bar.validate(); assertFalse(bar.isStacked());
        bounds(a, 0, 20, 60, 30); bounds(b, 68, 20, 40, 30);
        bar.setWidth(10); bar.validate(); assertEquals(40, a.getWidth(), .001f); assertEquals(20, b.getWidth(), .001f); assertTrue(b.getRight() > bar.getWidth());
    }
    @Test void buttonBarForcedVerticalCanKeepNaturalWidthsAndUseBottomLeftAlignment() {
        Actor a = raw(40, 20), b = raw(80, 30); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).mode(UiButtonBar.Mode.VERTICAL).gap(10).fillStacked(false).align(Align.bottomLeft).add(a).add(b);
        assertEquals(80, bar.getPrefWidth(), .001f); assertEquals(60, bar.getPrefHeight(), .001f); bar.setSize(200, 100); bar.validate();
        bounds(a, 0, 40, 40, 20); bounds(b, 0, 0, 80, 30); assertFalse(bar.isFillStacked());
        bar.equalWidth(true); bar.validate(); assertEquals(80, a.getWidth(), .001f); assertEquals(80, b.getWidth(), .001f);
    }
    @Test void buttonBarStackedWidthIsAssignedBeforeWrappedHeightMeasurement() {
        Wrapped wrapped = new Wrapped(400, 20); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).add(wrapped).add(raw(40, 30));
        bar.setWidth(120); assertTrue(bar.isStacked()); assertEquals(118, bar.getPrefHeight(), .001f); bar.setHeight(118); bar.validate(); assertEquals(120, wrapped.getWidth(), .001f); assertEquals(80, wrapped.getHeight(), .001f);
        bar.setWidth(600); assertFalse(bar.isStacked()); assertEquals(30, bar.getPrefHeight(), .001f); bar.setHeight(30); bar.validate(); assertEquals(400, wrapped.getWidth(), .001f);
    }
    @Test void buttonBarHeightOnlyChangesKeepMeasurementsInBothOrientations() {
        Probe a = new Probe(0, 100, 0, 10, 30, 0); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).add(a).add(raw(80, 20));
        for (float width : new float[]{300, 100}) {
            bar.setSize(width, 120); bar.validate(); long measured = bar.getMeasurementCount(); int reads = a.reads;
            bar.setHeight(80); bar.validate(); assertEquals(measured, bar.getMeasurementCount()); assertEquals(reads, a.reads); stable(bar);
        }
    }
    @Test void buttonBarHiddenItemsAndNativeReordersKeepAuthoredNaturalSizes() {
        Actor a = raw(40, 20), b = raw(80, 30), c = raw(60, 20); UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).gap(10).align(Align.left).add(a).add(b).add(c);
        bar.setSize(300, 80); bar.validate(); assertEquals(200, bar.getPrefWidth(), .001f); b.setVisible(false); assertEquals(110, bar.getPrefWidth(), .001f);
        c.toBack(); bar.validate(); assertTrue(c.getX() < a.getX()); Group other = new Group(); other.addActor(c); assertEquals(40, bar.getPrefWidth(), .001f);
        b.setVisible(true); a.setSize(50, 25); assertEquals(140, bar.getPrefWidth(), .001f); bar.validate(); stable(bar);
    }
    @Test void buttonBarRetainsEditorFocusCaretAndDraftWhenChangingOrientation() {
        UiContext ui = NoGlUiContext.create(); UiTextField field = new UiTextField(ui).text("retained draft"); field.setSelection(7, 2);
        UiButtonBar bar = new UiButtonBar(ui).add(field).add(raw(100, 30)); TestStage stage = TestStage.create(); stage.addActor(bar); stage.keyboard = field;
        bar.setSize(500, 80); bar.validate(); assertFalse(bar.isStacked()); bar.setWidth(200); bar.setHeight(bar.getPrefHeight()); bar.validate();
        assertTrue(bar.isStacked()); assertSame(field, stage.getKeyboardFocus()); assertEquals("retained draft", field.getText()); assertEquals(7, field.model().getAnchor()); assertEquals(2, field.getCaretPosition());
    }
    @Test void buttonBarEmptyAndExplicitZeroSizesAreFiniteAndRespectPadding() {
        UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()).pad(1, 2, 3, 4); assertEquals(6, bar.getPrefWidth(), .001f); assertEquals(4, bar.getPrefHeight(), .001f);
        bar.setSize(0, 0); bar.validate(); stable(bar); Actor child = raw(40, 20); bar.add(child); bar.validate(); assertTrue(bar.isStacked()); assertEquals(0, child.getWidth(), .001f);
        assertTrue(Float.isFinite(child.getX())); assertTrue(Float.isFinite(child.getY())); bar.clearChildren(); bar.validate(); assertEquals(4, bar.getPrefHeight(), .001f);
    }
    @Test void buttonBarSpacingFontAndChildInvalidationsRefreshRetainedState() {
        UiContext ui = NoGlUiContext.create(); Probe a = new Probe(0, 40, 0, 0, 20, 0); UiButtonBar bar = new UiButtonBar(ui).gap(10).pad(5).add(a).add(raw(40, 20));
        bar.setSize(300, 80); bar.validate(); assertEquals(100, bar.getPrefWidth(), .001f); long before = bar.getMeasurementCount();
        ui.metrics().setSpacingScale(2); assertEquals(120, bar.getPrefWidth(), .001f); assertTrue(bar.getMeasurementCount() > before);
        ui.metrics().setPaddingScale(2); assertEquals(140, bar.getPrefWidth(), .001f); before = bar.getMeasurementCount();
        ui.fonts().setScaleMultiplier(1.6f); bar.validate(); assertTrue(bar.getMeasurementCount() > before); before = bar.getMeasurementCount(); a.invalidateHierarchy(); bar.validate(); assertTrue(bar.getMeasurementCount() > before); stable(bar);
    }
    @Test void buttonBarRejectsInvalidConfigurationAndCyclesAtomically() {
        UiButtonBar bar = new UiButtonBar(NoGlUiContext.create()); Actor child = raw(40, 20); bar.add(child);
        assertThrows(IllegalArgumentException.class, () -> bar.mode(null)); assertEquals(UiButtonBar.Mode.AUTO, bar.getMode());
        assertThrows(IllegalArgumentException.class, () -> bar.gap(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> bar.gap(-1)); assertThrows(IllegalArgumentException.class, () -> bar.pad(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> bar.align(Align.top | Align.bottom)); assertThrows(IllegalArgumentException.class, () -> bar.add(bar)); assertThrows(IllegalArgumentException.class, () -> bar.add(null));
        Group parent = new Group(); parent.addActor(bar); assertThrows(IllegalArgumentException.class, () -> bar.add(parent)); assertSame(bar, child.getParent());
    }

    @Test void radialFullCircleDistributesFourChildrenWithoutRepeatingFirstEndpoint() {
        UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).radius(40).startAngle(0).sweepAngle(360);
        Actor a = raw(20, 10), b = raw(20, 10), c = raw(20, 10), d = raw(20, 10); radial.add(a).add(b).add(c).add(d); radial.setSize(200, 100); radial.validate();
        bounds(a, 130, 45, 20, 10); bounds(b, 90, 85, 20, 10); bounds(c, 50, 45, 20, 10); bounds(d, 90, 5, 20, 10);
        assertEquals(0, radial.getChildAngle(a), .001f); assertEquals(270, radial.getChildAngle(d), .001f); assertEquals(40, radial.getActualRadius(), .001f);
    }
    @Test void radialPartialArcIncludesBothEndsAndUsesSignedSweep() {
        Actor a = raw(20, 10), b = raw(20, 10), c = raw(20, 10);
        UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).radius(40).startAngle(180).sweepAngle(-180).add(a).add(b).add(c);
        radial.setSize(200, 100); radial.validate(); assertEquals(180, radial.getChildAngle(a), .001f); assertEquals(90, radial.getChildAngle(b), .001f); assertEquals(0, radial.getChildAngle(c), .001f);
        bounds(a, 50, 45, 20, 10); bounds(b, 90, 85, 20, 10); bounds(c, 130, 45, 20, 10);
    }
    @Test void radialSingleItemUsesStartAngleAndZeroSweepIntentionallyOverlaps() {
        Actor a = raw(20, 10); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).radius(20).startAngle(90).add(a); radial.setSize(100, 100); radial.validate(); bounds(a, 40, 65, 20, 10);
        Actor b = raw(20, 10); radial.add(b).sweepAngle(0); radial.validate(); assertEquals(radial.getChildAngle(a), radial.getChildAngle(b), .001f); assertEquals(a.getX(), b.getX(), .001f); assertEquals(a.getY(), b.getY(), .001f);
    }
    @Test void radialAutomaticRadiusReservesPaddingAndLargestChildFootprint() {
        Actor a = raw(40, 20), b = raw(20, 10); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).pad(10).startAngle(0).add(a).add(b);
        radial.setSize(300, 200); radial.validate(); assertEquals(80, radial.getActualRadius(), .001f); bounds(a, 210, 90, 40, 20);
        for (Actor child : radial.getChildren()) { assertTrue(child.getX() >= 10); assertTrue(child.getRight() <= 290.001f); assertTrue(child.getY() >= 10); assertTrue(child.getTop() <= 190.001f); }
    }
    @Test void radialEdgeAnchorAlignmentUsesEnoughAutomaticRoomForChildren() {
        Actor child = raw(40, 20); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).pad(10).startAngle(0).align(Align.topLeft).add(child);
        radial.setSize(300, 200); radial.validate(); assertEquals(70, radial.getActualRadius(), .001f); bounds(child, 220, 80, 40, 20);
        radial.align(Align.bottomRight); radial.validate(); bounds(child, 180, 100, 40, 20); assertEquals(Align.bottomRight, radial.getAlignment());
    }
    @Test void radialChildNaturalAndMinimumSizesDeterminePreferredFootprint() {
        Probe child = new Probe(20, 100, 60, 10, 30, 20); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).radius(30).add(child);
        assertEquals(120, radial.getPrefWidth(), .001f); assertEquals(80, radial.getPrefHeight(), .001f); assertEquals(80, radial.getMinWidth(), .001f); assertEquals(70, radial.getMinHeight(), .001f);
        radial.setSize(200, 100); radial.validate(); assertEquals(60, child.getWidth(), .001f); assertEquals(20, child.getHeight(), .001f);
        radial.radius(0); assertEquals(20, radial.getMinWidth(), .001f); assertEquals(10, radial.getMinHeight(), .001f);
    }
    @Test void radialWrappingMeasuresAtWidthAssignedBeforeReadingHeight() {
        Wrapped child = new Wrapped(400, 20); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).add(child);
        radial.setWidth(100); assertEquals(176, radial.getPrefHeight(), .001f); radial.setHeight(radial.getPrefHeight()); radial.validate(); assertEquals(100, child.getWidth(), .001f); assertEquals(80, child.getHeight(), .001f);
        radial.setWidth(200); assertEquals(136, radial.getPrefHeight(), .001f);
    }
    @Test void radialHiddenChildrenDoNotOccupyAnglesAndNativeReordersRecomputeThem() {
        Actor a = raw(20, 10), b = raw(20, 10), c = raw(20, 10), d = raw(20, 10);
        UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).startAngle(0).sweepAngle(180).add(a).add(b).add(c).add(d); radial.setSize(200, 200); radial.validate();
        assertEquals(60, radial.getChildAngle(b), .001f); b.setVisible(false); assertTrue(Float.isNaN(radial.getChildAngle(b))); assertEquals(90, radial.getChildAngle(c), .001f);
        d.toBack(); assertEquals(0, radial.getChildAngle(d), .001f); assertEquals(90, radial.getChildAngle(a), .001f);
        Group other = new Group(); other.addActor(a); assertEquals(180, radial.getChildAngle(c), .001f); assertThrows(IllegalArgumentException.class, () -> radial.getChildAngle(a));
    }
    @Test void radialRawSizesDoNotBecomeItsAssignedGeometryAndCanBeAuthoredAgain() {
        Actor child = raw(40, 20); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).add(child); radial.setSize(20, 20); radial.validate(); assertEquals(20, child.getWidth(), .001f);
        assertEquals(136, radial.getPrefWidth(), .001f); child.setSize(60, 30); assertEquals(156, radial.getPrefWidth(), .001f); radial.setSize(200, 200); radial.validate(); assertEquals(60, child.getWidth(), .001f); stable(radial);
    }
    @Test void radialHeightOnlyResizeUpdatesRadiusAndPlacementWithoutRemeasuring() {
        Probe child = new Probe(0, 40, 0, 0, 20, 0); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).add(child); radial.setSize(300, 100); radial.validate();
        assertEquals(40, radial.getActualRadius(), .001f); long measured = radial.getMeasurementCount(); int reads = child.reads;
        radial.setHeight(200); radial.validate(); assertEquals(90, radial.getActualRadius(), .001f); assertEquals(measured, radial.getMeasurementCount()); assertEquals(reads, child.reads); stable(radial);
    }
    @Test void radialSpacingPaddingAndFontChangesInvalidateOnlyWhenNeeded() {
        UiContext ui = NoGlUiContext.create(); Probe child = new Probe(0, 40, 0, 0, 20, 0); UiRadialLayout radial = new UiRadialLayout(ui).radius(20).pad(5).add(child);
        radial.setSize(300, 200); radial.validate(); assertEquals(90, radial.getPrefWidth(), .001f); long measured = radial.getMeasurementCount();
        ui.metrics().setSpacingScale(2); assertEquals(140, radial.getPrefWidth(), .001f); radial.validate(); assertEquals(40, radial.getActualRadius(), .001f); assertTrue(radial.getMeasurementCount() > measured);
        ui.metrics().setPaddingScale(2); assertEquals(160, radial.getPrefWidth(), .001f); measured = radial.getMeasurementCount();
        ui.fonts().setScaleMultiplier(1.6f); radial.validate(); assertTrue(radial.getMeasurementCount() > measured); stable(radial);
    }
    @Test void radialEmptyZeroAndUndersizedAllocationsRemainFinite() {
        UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).pad(1, 2, 3, 4); assertEquals(6, radial.getPrefWidth(), .001f); assertEquals(4, radial.getPrefHeight(), .001f);
        radial.setSize(0, 0); radial.validate(); assertEquals(0, radial.getActualRadius(), .001f); stable(radial);
        Actor child = raw(40, 20); radial.add(child); radial.validate(); assertEquals(0, child.getWidth(), .001f); assertEquals(0, child.getHeight(), .001f); assertTrue(Float.isFinite(child.getX())); assertTrue(Float.isFinite(child.getY()));
        radial.radius(30); radial.validate(); assertEquals(30, radial.getActualRadius(), .001f); assertTrue(Float.isFinite(child.getX())); radial.clearChildren(); radial.validate(); assertEquals(0, radial.getActualRadius(), .001f);
    }
    @Test void radialAutoFitPreservesMinimumDimensionsWhenAllocationIsTooSmall() {
        Probe child = new Probe(50, 100, 0, 30, 60, 0); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).add(child); radial.setSize(20, 10); radial.validate();
        assertEquals(0, radial.getActualRadius(), .001f); assertEquals(50, child.getWidth(), .001f); assertEquals(30, child.getHeight(), .001f); assertEquals(-15, child.getX(), .001f); assertEquals(-10, child.getY(), .001f);
    }
    @Test void radialNormalizesStartAndRejectsInvalidValuesAndCycles() {
        UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).startAngle(-90).sweepAngle(-180).radius(10); assertEquals(270, radial.getStartAngle(), .001f); assertEquals(-180, radial.getSweepAngle(), .001f); assertEquals(10, radial.getRadius(), .001f);
        radial.startAngle(810); assertEquals(90, radial.getStartAngle(), .001f); radial.startAngle(Float.MAX_VALUE); assertTrue(radial.getStartAngle() >= 0 && radial.getStartAngle() < 360);
        assertThrows(IllegalArgumentException.class, () -> radial.radius(-1)); assertThrows(IllegalArgumentException.class, () -> radial.radius(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> radial.startAngle(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> radial.sweepAngle(361)); assertThrows(IllegalArgumentException.class, () -> radial.sweepAngle(Float.NEGATIVE_INFINITY)); assertThrows(IllegalArgumentException.class, () -> radial.align(Align.left | Align.right));
        assertThrows(IllegalArgumentException.class, () -> radial.add(radial)); assertThrows(IllegalArgumentException.class, () -> radial.add(null)); Group parent = new Group(); parent.addActor(radial); assertThrows(IllegalArgumentException.class, () -> radial.add(parent));
    }
    @Test void radialHitUsesTheRealUntransformedChildActor() {
        Actor child = raw(20, 10); UiRadialLayout radial = new UiRadialLayout(NoGlUiContext.create()).radius(20).startAngle(0).add(child); radial.setSize(100, 100); radial.validate();
        assertSame(child, radial.hit(child.getX() + 5, child.getY() + 5, true)); assertNull(radial.hit(0, 0, true)); child.setVisible(false); assertNull(radial.hit(70, 50, true));
    }

    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .002f); assertEquals(y, actor.getY(), .002f); assertEquals(width, actor.getWidth(), .002f); assertEquals(height, actor.getHeight(), .002f); }
    private static void stable(UiRetainedLayout layout) {
        layout.validate(); long measured = layout.getMeasurementCount(), placements = layout.getLayoutCount();
        for (int i = 0; i < 120; i++) { layout.act(1f / 60); layout.getPrefWidth(); layout.getPrefHeight(); layout.validate(); }
        assertEquals(measured, layout.getMeasurementCount()); assertEquals(placements, layout.getLayoutCount());
    }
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
    private static final class Root extends Group { void stage(Stage stage) { setStage(stage); } }
    private static final class TestStage extends Stage {
        Root root; Actor keyboard;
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
        @Override public Actor getScrollFocus() { return null; }
        @Override protected void actorRemoved(Actor actor) { }
    }
}
