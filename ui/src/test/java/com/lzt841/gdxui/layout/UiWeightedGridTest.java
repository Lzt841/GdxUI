package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiWeightedGridTest {
    private Files previousFiles;
    @BeforeEach void files() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void weightsShareExtraSpaceAfterNaturalSizesOnBothAxes() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2).gap(10).pad(5)
            .columnWeight(1, 3).rowWeight(1, 2);
        Actor top = raw(40, 20), bottom = raw(80, 30); grid.add(top, 0, 0).add(bottom, 1, 1);
        assertEquals(140, grid.getPrefWidth(), .001f); assertEquals(70, grid.getPrefHeight(), .001f);
        grid.setSize(300, 160); grid.validate();
        bounds(top, 5, 105, 80, 50); bounds(bottom, 95, 5, 200, 90);
        assertEquals(80, grid.getColumnWidth(0), .001f); assertEquals(90, grid.getRowHeight(1), .001f);
    }
    @Test void zeroWeightTrackRemainsNaturalAndAllZeroWeightsKeepTopLeftFootprint() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 1).gap(10).columnWeight(0, 0).rowWeight(0, 0);
        Actor a = raw(40, 20), b = raw(80, 30); grid.add(a, 0, 0).add(b, 1, 0); grid.setSize(300, 100); grid.validate();
        bounds(a, 0, 70, 40, 30); bounds(b, 50, 70, 250, 30);
        grid.columnWeight(1, 0); grid.validate(); bounds(b, 50, 70, 80, 30); stable(grid);
    }
    @Test void tracksShrinkByAvailableCapacityAndNeverLoseChildMinimums() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 1).gap(10);
        Probe a = new Probe(40, 100, 0, 10, 30, 0), b = new Probe(20, 80, 0, 10, 30, 0);
        grid.add(a, 0, 0).add(b, 1, 0); grid.setSize(110, 30); grid.validate();
        bounds(a, 0, 0, 60, 30); bounds(b, 70, 0, 40, 30); assertEquals(70, grid.getMinWidth(), .001f);
        grid.setSize(10, 5); grid.validate(); assertEquals(40, a.getWidth(), .001f); assertEquals(20, b.getWidth(), .001f);
        assertEquals(10, a.getHeight(), .001f); assertTrue(b.getRight() > grid.getWidth()); assertTrue(a.getY() < 0);
    }
    @Test void spansIncludeInternalGapsAndSatisfyNaturalConstraintsInBothDirections() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 3, 2).gap(10);
        Actor heading = raw(200, 30), tall = raw(40, 100), a = raw(50, 40), b = raw(60, 40);
        grid.add(heading, 0, 0, 2, 1).add(tall, 2, 0, 1, 2).add(a, 0, 1).add(b, 1, 1);
        assertEquals(250, grid.getPrefWidth(), .001f); assertEquals(100, grid.getPrefHeight(), .001f);
        grid.setSize(grid.getPrefWidth(), grid.getPrefHeight()); grid.validate();
        assertEquals(200, heading.getWidth(), .001f); assertEquals(100, tall.getHeight(), .001f);
        assertEquals(heading.getRight() + 10, tall.getX(), .001f); assertEquals(a.getTop() + 10, heading.getY(), .001f);
        assertEquals(2, grid.getColumnSpan(heading)); assertEquals(2, grid.getRowSpan(tall));
    }
    @Test void weightedSpanDeficitsCanUseZeroTracksWhenEveryWeightIsZero() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 1).gap(10).columnWeight(0, 0).columnWeight(1, 0);
        Actor spanning = raw(110, 30); grid.add(spanning, 0, 0, 2, 1); grid.setSize(300, 30); grid.validate();
        assertEquals(50, grid.getColumnWidth(0), .001f); assertEquals(50, grid.getColumnWidth(1), .001f); assertEquals(110, spanning.getWidth(), .001f);
    }
    @Test void wrappedHeightUsesAssignedSpanWidthBeforeMeasuringAndRetainsHeightOnlyCache() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 1).gap(10);
        Wrapped wrapped = new Wrapped(400, 20); grid.add(wrapped, 0, 0, 2, 1); grid.setWidth(100);
        assertEquals(80, grid.getPrefHeight(), .001f); grid.setHeight(80); grid.validate(); assertEquals(100, wrapped.getWidth(), .001f);
        long measurements = grid.getMeasurementCount(); int reads = wrapped.reads;
        grid.setHeight(200); grid.validate(); assertEquals(measurements, grid.getMeasurementCount()); assertEquals(reads, wrapped.reads);
        grid.setWidth(200); assertEquals(40, grid.getPrefHeight(), .001f); stable(grid);
    }
    @Test void explicitZeroAssignedWidthWrapsRatherThanUsingPreferredWidth() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 1, 1).gap(0); Wrapped wrapped = new Wrapped(100, 20);
        grid.add(wrapped); assertEquals(20, grid.getPrefHeight(), .001f); grid.setWidth(0); assertEquals(2000, grid.getPrefHeight(), .001f);
        assertEquals(0, wrapped.getWidth(), .001f); grid.setHeight(0); grid.validate(); assertTrue(Float.isFinite(wrapped.getY()));
    }
    @Test void childMaximumAndFillFalseRespectCellAlignment() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 1, 1).pad(10);
        Probe child = new Probe(10, 50, 70, 10, 30, 40); grid.add(child).align(child, Align.topRight);
        grid.setSize(200, 100); grid.validate(); bounds(child, 120, 50, 70, 40);
        grid.fill(child, false); grid.validate(); bounds(child, 140, 60, 50, 30);
        grid.align(child, Align.bottomLeft); grid.validate(); bounds(child, 10, 10, 50, 30);
        assertFalse(grid.isFillX(child)); assertFalse(grid.isFillY(child));
    }
    @Test void hiddenCellStaysReservedButStopsContributingSize() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 1).gap(10); Actor a = raw(200, 30), b = raw(40, 20);
        grid.add(a, 0, 0).add(b, 1, 0); assertEquals(250, grid.getPrefWidth(), .001f); a.setVisible(false);
        assertEquals(50, grid.getPrefWidth(), .001f); assertThrows(IllegalArgumentException.class, () -> grid.add(raw(10, 10), 0, 0));
        assertThrows(IllegalStateException.class, () -> grid.add(raw(10, 10))); assertEquals(0, grid.getColumn(a)); a.setVisible(true); assertEquals(250, grid.getPrefWidth(), .001f);
    }
    @Test void overlapsAndOutOfBoundsChangesAreRejectedBeforeReparenting() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2); Actor a = raw(40, 20), b = raw(60, 30); Group source = new Group(); source.addActor(b);
        grid.add(a, 0, 0, 2, 1);
        assertThrows(IllegalArgumentException.class, () -> grid.add(b, 1, 0)); assertSame(source, b.getParent());
        assertThrows(IllegalArgumentException.class, () -> grid.add(b, Integer.MAX_VALUE, 0, Integer.MAX_VALUE, 1)); assertSame(source, b.getParent());
        grid.add(b, 0, 1); assertThrows(IllegalArgumentException.class, () -> grid.cell(b, 0, 0, 1, 1)); assertEquals(1, grid.getRow(b));
        assertThrows(IllegalArgumentException.class, () -> grid.tracks(1, 2)); assertEquals(2, grid.getColumnCount());
    }
    @Test void explicitCellMoveRetainsDraftSelectionAndActorIdentity() {
        UiContext ui = NoGlUiContext.create(); UiTextField editor = new UiTextField(ui).text("retained draft"); editor.setSelection(2, 7);
        UiWeightedGrid grid = new UiWeightedGrid(ui, 2, 2).add(editor, 0, 0); grid.setSize(400, 150); grid.validate();
        grid.cell(editor, 1, 0, 1, 2).columnWeight(1, 3); grid.validate();
        assertSame(grid, editor.getParent()); assertEquals("retained draft", editor.getText()); assertEquals(2, editor.model().getAnchor()); assertEquals(7, editor.getCaretPosition());
    }
    @Test void nativeAdditionReorderReparentAndClearKeepValidCellBookkeeping() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2); Actor a = raw(40, 20), b = raw(50, 30), c = raw(30, 20);
        grid.addActor(a); grid.addActorAt(0, b); grid.addActorAfter(a, c);
        assertEquals(0, grid.getColumn(a)); assertEquals(1, grid.getColumn(b)); assertEquals(1, grid.getRow(c));
        c.toBack(); grid.setSize(200, 100); grid.validate(); assertEquals(1, grid.getRow(c));
        new Group().addActor(b); grid.add(raw(10, 10)); assertEquals(3, grid.getChildren().size);
        grid.clearChildren(); grid.tracks(1, 1).add(b); assertEquals(0, grid.getColumn(b)); assertEquals(0, grid.getRow(b)); stable(grid);
    }
    @Test void readdingExistingActorUpdatesCellWithoutLosingAlignment() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2); Actor a = raw(40, 20); grid.add(a, 0, 0).fill(a, false).align(a, Align.bottomRight);
        grid.add(a, 1, 1); grid.setSize(200, 100); grid.validate(); assertEquals(1, grid.getColumn(a)); assertEquals(1, grid.getRow(a));
        assertEquals(Align.bottomRight, grid.getAlignment(a)); assertFalse(grid.isFillX(a)); assertEquals(1, grid.getChildren().size);
    }
    @Test void trackResizingPreservesSurvivingConfigurationAndDefaultsNewWeights() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2).columnWeight(0, 3).rowWeight(1, 0).columnMinWidth(0, 20).rowMinHeight(1, 40);
        grid.tracks(3, 3); assertEquals(3, grid.getColumnWeight(0)); assertEquals(1, grid.getColumnWeight(2)); assertEquals(0, grid.getRowWeight(1)); assertEquals(1, grid.getRowWeight(2));
        assertEquals(20, grid.getColumnMinWidth(0)); assertEquals(40, grid.getRowMinHeight(1)); grid.tracks(1, 1); assertEquals(3, grid.getColumnWeight(0));
    }
    @Test void spacingPaddingFontAndChildContentInvalidationsRefreshMeasurements() {
        UiContext ui = NoGlUiContext.create(); Probe child = new Probe(0, 40, 0, 0, 20, 0);
        UiWeightedGrid grid = new UiWeightedGrid(ui, 2, 1).gap(10).pad(5).columnMinWidth(1, 20).add(child, 0, 0);
        grid.setSize(300, 100); grid.validate(); assertEquals(80, grid.getPrefWidth(), .001f); long before = grid.getMeasurementCount();
        ui.metrics().setSpacingScale(2); assertEquals(120, grid.getPrefWidth(), .001f); assertTrue(grid.getMeasurementCount() > before);
        ui.metrics().setPaddingScale(2); assertEquals(140, grid.getPrefWidth(), .001f); before = grid.getMeasurementCount();
        ui.fonts().setScaleMultiplier(1.6f); grid.validate(); assertTrue(grid.getMeasurementCount() > before); before = grid.getMeasurementCount();
        child.invalidateHierarchy(); grid.validate(); assertTrue(grid.getMeasurementCount() > before); stable(grid);
    }
    @Test void emptyTracksStillReserveConfiguredGapsAndMinimums() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 2, 2).gap(10, 20).pad(1, 2, 3, 4).columnMinWidth(1, 30).rowMinHeight(0, 40);
        assertEquals(46, grid.getPrefWidth(), .001f); assertEquals(64, grid.getPrefHeight(), .001f);
        grid.setSize(0, 0); grid.validate(); assertEquals(30, grid.getColumnWidth(1), .001f); assertEquals(40, grid.getRowHeight(0), .001f); stable(grid);
    }
    @Test void invalidConfigurationAndActorCyclesDoNotMutateGrid() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create()); Actor child = raw(40, 20); grid.add(child);
        assertThrows(IllegalArgumentException.class, () -> grid.tracks(0, 2)); assertThrows(IllegalArgumentException.class, () -> grid.tracks(257, 2));
        assertThrows(IllegalArgumentException.class, () -> grid.columnWeight(0, -1)); assertThrows(IllegalArgumentException.class, () -> grid.rowWeight(0, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> grid.columnMinWidth(0, Float.POSITIVE_INFINITY)); assertThrows(IllegalArgumentException.class, () -> grid.pad(-1));
        assertThrows(IllegalArgumentException.class, () -> grid.gap(Float.NaN)); assertThrows(IndexOutOfBoundsException.class, () -> grid.rowWeight(2, 1));
        assertThrows(IllegalArgumentException.class, () -> grid.align(child, Align.left | Align.right)); assertThrows(IllegalArgumentException.class, () -> grid.add(grid));
        Group parent = new Group(); parent.addActor(grid); assertThrows(IllegalArgumentException.class, () -> grid.add(parent)); assertThrows(IllegalArgumentException.class, () -> grid.add(null));
        assertSame(grid, child.getParent()); assertEquals(1, grid.getColumnWeight(0));
    }
    @Test void stableFramesDoNotReadChildDimensionsOrRepeatLayout() {
        UiWeightedGrid grid = new UiWeightedGrid(NoGlUiContext.create(), 3, 2); Probe probe = new Probe(0, 80, 0, 0, 20, 0);
        grid.add(probe, 0, 0, 2, 2).add(raw(40, 20), 2, 0); grid.setSize(400, 160); grid.validate(); int reads = probe.reads; stable(grid); assertEquals(reads, probe.reads);
    }

    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .002f); assertEquals(y, actor.getY(), .002f); assertEquals(width, actor.getWidth(), .002f); assertEquals(height, actor.getHeight(), .002f); }
    private static void stable(UiWeightedGrid grid) {
        grid.validate(); long measured = grid.getMeasurementCount(), placed = grid.getLayoutCount();
        for (int i = 0; i < 120; i++) { grid.act(1f / 60); grid.getPrefWidth(); grid.getPrefHeight(); grid.validate(); }
        assertEquals(measured, grid.getMeasurementCount()); assertEquals(placed, grid.getLayoutCount());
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
}
