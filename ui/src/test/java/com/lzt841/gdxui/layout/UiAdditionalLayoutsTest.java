package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiAdditionalLayoutsTest {
    @Test void borderPreservesFourEdgesAndAssignsRemainingSpaceToCenter() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create()).gap(10).pad(5);
        Probe top = probe(100, 30), bottom = probe(100, 20), left = probe(60, 80), right = probe(40, 80), center = probe(120, 90);
        border.top(top).bottom(bottom).left(left).right(right).center(center); border.setSize(400, 300); border.validate();
        assertBounds(top, 5, 265, 390, 30); assertBounds(bottom, 5, 5, 390, 20);
        assertBounds(left, 5, 35, 60, 220); assertBounds(right, 355, 35, 40, 220); assertBounds(center, 75, 35, 270, 220);
        assertEquals(250, border.getPrefWidth(), .001f); assertEquals(170, border.getPrefHeight(), .001f);
    }
    @Test void borderTopAndBottomRemainAnchoredWithoutAMiddle() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create()).gap(10).pad(5);
        Actor top = actor(100, 30), bottom = actor(100, 20);
        border.top(top).bottom(bottom); border.setSize(300, 200); border.validate();
        assertBounds(top, 5, 165, 290, 30); assertBounds(bottom, 5, 5, 290, 20);
        assertEquals(70, border.getPrefHeight(), .001f);
        bottom.setVisible(false); assertEquals(40, border.getPrefHeight(), .001f); border.validate(); assertEquals(165, top.getY(), .001f);
    }
    @Test void borderShrinksEdgePreferencesAfterReservingCenterMinimums() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create()).gap(0);
        Probe left = new Probe(30, 100, 0, 10, 20, 0), right = new Probe(20, 100, 0, 10, 20, 0);
        Probe top = new Probe(0, 50, 0, 10, 60, 0), center = new Probe(50, 200, 0, 40, 100, 0);
        border.left(left).right(right).top(top).center(center); border.setSize(200, 80); border.validate();
        assertEquals(50, center.getWidth(), .001f); assertEquals(150, left.getWidth() + right.getWidth(), .001f);
        assertEquals(40, top.getHeight(), .001f); assertEquals(40, center.getHeight(), .001f);
        assertEquals(100, border.getMinWidth(), .001f); assertEquals(50, border.getMinHeight(), .001f);
        border.setSize(20, 20); border.validate();
        assertEquals(30, left.getWidth(), .001f); assertEquals(20, right.getWidth(), .001f); assertEquals(50, center.getWidth(), .001f);
        assertTrue(center.getX() >= left.getRight()); assertTrue(right.getX() >= center.getRight());
    }
    @Test void borderMeasuresWrappingAtAssignedWidthsAndRespectsMaximums() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create()).gap(0);
        Wrapped top = new Wrapped(400, 20); Probe center = new Probe(0, 80, 100, 0, 30, 40);
        border.top(top).center(center); border.setWidth(200);
        assertEquals(70, border.getPrefHeight(), .001f); border.setHeight(150); border.validate();
        assertBounds(center, 50, 35, 100, 40); assertEquals(40, top.getHeight(), .001f);
        border.setWidth(400); assertEquals(50, border.getPrefHeight(), .001f);
    }
    @Test void borderReplacementMovesAndNativeRemovalMaintainSingleRegions() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create()); Actor one = actor(50, 20), two = actor(60, 30);
        border.top(one).center(two).bottom(one);
        assertNull(border.get(UiBorderLayout.Region.TOP)); assertSame(one, border.get(UiBorderLayout.Region.BOTTOM)); assertEquals(2, border.getChildren().size);
        border.bottom(two); assertNull(one.getParent()); assertNull(border.get(UiBorderLayout.Region.CENTER)); assertSame(two, border.get(UiBorderLayout.Region.BOTTOM));
        two.remove(); assertNull(border.get(UiBorderLayout.Region.BOTTOM));
        border.addActor(one); assertSame(one, border.get(UiBorderLayout.Region.CENTER));
        assertThrows(IllegalStateException.class, () -> border.addActor(two));
        border.center(null); assertNull(one.getParent()); border.clearChildren(); assertEquals(0, border.getPrefWidth(), .001f);
    }
    @Test void borderRetainsStableMeasurementsRawActorAuthoredSizeAndInput() {
        UiContext ui = NoGlUiContext.create(); UiBorderLayout border = new UiBorderLayout(ui).gap(0);
        Actor top = actor(90, 30), center = actor(100, 40); border.top(top).center(center); border.setSize(300, 200); border.validate();
        stable(border); assertEquals(100, border.getPrefWidth(), .001f);
        assertSame(top, border.hit(150, 185, true)); assertSame(center, border.hit(150, 40, true));
        top.setTouchable(Touchable.disabled); assertNull(border.hit(150, 185, true));
        top.setSize(120, 35); assertEquals(120, border.getPrefWidth(), .001f); assertEquals(75, border.getPrefHeight(), .001f);
        border.pad(5); ui.metrics().setSpacingScale(2); assertEquals(140, border.getPrefWidth(), .001f);
    }
    @Test void borderRejectsInvalidSettingsAndCycles() {
        UiBorderLayout border = new UiBorderLayout(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> border.set(null, null));
        assertThrows(IllegalArgumentException.class, () -> border.get(null));
        assertThrows(IllegalArgumentException.class, () -> border.center(border));
        assertThrows(IllegalArgumentException.class, () -> border.gap(-1));
        assertThrows(IllegalArgumentException.class, () -> border.pad(Float.NaN));
        com.badlogic.gdx.scenes.scene2d.Group group = new com.badlogic.gdx.scenes.scene2d.Group(); group.addActor(border);
        assertThrows(IllegalArgumentException.class, () -> border.center(group));
    }
    @Test void gridPacksSpansWithoutOverlappingRows() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 3).gap(10).pad(5);
        Actor a = actor(100, 20), b = actor(100, 40), c = actor(100, 30), d = actor(100, 50);
        grid.add(a, 2).add(b).add(c, 2).add(d, 2); grid.setSize(330, 200); grid.validate();
        assertEquals(3, grid.getRowCount()); assertEquals(0, grid.getColumn(a)); assertEquals(2, grid.getColumn(b));
        assertEquals(1, grid.getRow(c)); assertEquals(2, grid.getRow(d));
        assertEquals(210, a.getWidth(), .001f); assertEquals(40, a.getHeight(), .001f);
        assertEquals(5, a.getX(), .001f); assertEquals(225, b.getX(), .001f); assertEquals(155, a.getY(), .001f);
        assertEquals(150, grid.getPrefHeight(), .001f); assertEquals(330, grid.getPrefWidth(), .001f);
    }
    @Test void gridSpanReconfigurationAndColumnReductionRepackAtWidth() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 3).gap(0);
        Actor a = actor(100, 20), b = actor(100, 30), c = actor(100, 40);
        grid.add(a, 4).add(b).add(c); grid.setSize(300, 200); grid.validate();
        assertEquals(4, grid.getColumnSpan(a)); assertEquals(300, a.getWidth(), .001f); assertEquals(2, grid.getRowCount());
        grid.span(a, 1); grid.validate(); assertEquals(1, grid.getRowCount());
        grid.columns(1); grid.validate(); assertEquals(3, grid.getRowCount()); assertEquals(300, b.getWidth(), .001f);
    }
    @Test void gridMeasuresWrappedRowHeightAtSpannedWidth() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 3).gap(0);
        Wrapped wrapped = new Wrapped(400, 20); Probe other = probe(40, 20);
        grid.add(wrapped, 2).add(other); grid.setWidth(300);
        assertEquals(40, grid.getPrefHeight(), .001f); grid.setHeight(100); grid.validate();
        assertEquals(40, wrapped.getHeight(), .001f); assertEquals(40, other.getHeight(), .001f);
        grid.setWidth(600); assertEquals(20, grid.getPrefHeight(), .001f);
    }
    @Test void gridHonorsChildMinimumAndMaximumSizes() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 2).gap(10);
        Probe a = new Probe(100, 120, 140, 20, 40, 50), b = new Probe(30, 80, 100, 10, 70, 0);
        grid.add(a).add(b); grid.setSize(400, 150); grid.validate();
        assertEquals(140, a.getWidth(), .001f); assertEquals(50, a.getHeight(), .001f); assertEquals(100, b.getWidth(), .001f);
        assertEquals(210, grid.getMinWidth(), .001f); assertEquals(20, grid.getMinHeight(), .001f);
        grid.setWidth(50); grid.validate(); assertEquals(100, a.getWidth(), .001f); assertEquals(100, b.getWidth(), .001f);
    }
    @Test void gridVisibilityNativeOrderAndRawSizesRemainConsistent() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 2).gap(0);
        Actor a = actor(40, 20), b = actor(50, 30), c = actor(60, 40);
        grid.add(a, 2).add(b).addActor(c); grid.setSize(300, 200); grid.validate();
        stable(grid); assertEquals(120, grid.getPrefWidth(), .001f);
        a.setVisible(false); assertEquals(-1, grid.getRow(a)); assertEquals(1, grid.getRowCount());
        c.toBack(); assertEquals(0, grid.getColumn(c)); assertEquals(1, grid.getColumn(b));
        c.remove(); assertThrows(IllegalArgumentException.class, () -> grid.getColumn(c));
        b.setSize(90, 45); assertEquals(180, grid.getPrefWidth(), .001f); assertEquals(45, grid.getPrefHeight(), .001f);
        grid.clearChildren(); assertEquals(0, grid.getRowCount()); assertEquals(0, grid.getPrefWidth(), .001f);
    }
    @Test void gridSpacingScalesAndInvalidConfigurationFailsBeforeMutation() {
        UiContext ui = NoGlUiContext.create(); UiGridLayout grid = new UiGridLayout(ui).gap(10).pad(5);
        grid.add(actor(50, 20)).add(actor(50, 20)); assertEquals(120, grid.getPrefWidth(), .001f);
        ui.metrics().setSpacingScale(2); assertEquals(140, grid.getPrefWidth(), .001f);
        assertThrows(IllegalArgumentException.class, () -> grid.columns(0));
        assertThrows(IllegalArgumentException.class, () -> grid.add(new Actor(), 0)); assertEquals(2, grid.getChildren().size);
        assertThrows(IllegalArgumentException.class, () -> grid.span(new Actor(), 2));
        assertThrows(IllegalArgumentException.class, () -> grid.gap(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> grid.add(grid));
    }
    @Test void gridShrinksRowsToTheirMinimumAndUsesProportionalCapacityAtIntermediateHeights() {
        UiGridLayout grid = new UiGridLayout(NoGlUiContext.create(), 2).gap(8).pad(5);
        Probe a = new Probe(0, 80, 0, 10, 100, 80), b = new Probe(0, 80, 0, 20, 40, 30), c = new Probe(0, 100, 0, 10, 100, 0);
        grid.add(a).add(b).add(c, 2); grid.setWidth(300); assertEquals(48, grid.getMinHeight(), .001f);
        grid.setHeight(grid.getMinHeight()); grid.validate();
        assertEquals(20, a.getHeight(), .001f); assertEquals(20, b.getHeight(), .001f); assertEquals(10, c.getHeight(), .001f);
        assertEquals(5, c.getY(), .001f); assertEquals(8, a.getY() - c.getTop(), .001f);
        long measurements = grid.getMeasurementCount();
        grid.setHeight(123); grid.validate();
        assertEquals(50, a.getHeight(), .001f); assertEquals(30, b.getHeight(), .001f); assertEquals(55, c.getHeight(), .001f);
        assertEquals(5, c.getY(), .001f); assertEquals(8, a.getY() - c.getTop(), .001f);
        assertEquals(measurements, grid.getMeasurementCount(), "Height redistribution must retain child width measurements");
        grid.setHeight(300); grid.validate();
        assertEquals(80, a.getHeight(), .001f); assertEquals(30, b.getHeight(), .001f); assertEquals(100, c.getHeight(), .001f);
        assertEquals(8, a.getY() - c.getTop(), .001f); assertEquals(198, grid.getPrefHeight(), .001f);
        assertEquals(measurements, grid.getMeasurementCount()); stable(grid);
    }
    @Test void masonryAssignsShortestColumnsWithDeterministicLeftmostTies() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).minColumnWidth(90).maxColumns(3).gap(10).pad(5);
        Actor a = actor(80, 100), b = actor(80, 40), c = actor(80, 60), d = actor(80, 30), e = actor(80, 20);
        masonry.add(a).add(b).add(c).add(d).add(e); masonry.setSize(300, 200); masonry.validate();
        assertEquals(3, masonry.getColumnCount()); assertEquals(0, masonry.getColumn(a)); assertEquals(1, masonry.getColumn(b));
        assertEquals(2, masonry.getColumn(c)); assertEquals(1, masonry.getColumn(d)); assertEquals(2, masonry.getColumn(e));
        assertEquals(90, a.getWidth(), .001f); assertEquals(105, d.getX(), .001f); assertEquals(115, d.getY(), .001f);
        assertEquals(110, masonry.getPrefHeight(), .001f);
    }
    @Test void masonryReflowsToOneColumnAndPreservesInsertionOrderOnNarrowWidths() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).minColumnWidth(140).maxColumns(4).gap(10);
        Actor a = actor(80, 20), b = actor(80, 30), c = actor(80, 40); masonry.add(a).add(b).add(c); masonry.setSize(400, 200); masonry.validate();
        assertEquals(2, masonry.getColumnCount()); masonry.setWidth(100); masonry.validate(); assertEquals(1, masonry.getColumnCount());
        assertEquals(110, masonry.getPrefHeight(), .001f); assertTrue(a.getY() > b.getY()); assertTrue(b.getY() > c.getY());
        assertEquals(100, c.getWidth(), .001f); masonry.maxColumns(1); masonry.setWidth(500); assertEquals(1, masonry.getColumnCount());
    }
    @Test void masonryMeasuresWrappingAtColumnWidthAndAdaptsToChildMinimum() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).minColumnWidth(80).maxColumns(3).gap(10);
        Wrapped wrapped = new Wrapped(400, 20); Probe minimum = new Probe(180, 180, 0, 0, 30, 0);
        masonry.add(wrapped).add(minimum); masonry.setWidth(300); assertEquals(1, masonry.getColumnCount()); assertEquals(80, masonry.getPrefHeight(), .001f);
        masonry.setWidth(400); assertEquals(2, masonry.getColumnCount()); assertEquals(60, masonry.getPrefHeight(), .001f);
        masonry.setWidth(100); masonry.setHeight(masonry.getPrefHeight()); masonry.validate(); assertEquals(180, wrapped.getWidth(), .001f);
    }
    @Test void masonryVisibilityRemovalReorderAndEmptyStateRecomputeCorrectly() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).minColumnWidth(80).maxColumns(2).gap(10).pad(5);
        Actor a = actor(80, 50), b = actor(80, 20), c = actor(80, 30); masonry.add(a).add(b).add(c); masonry.setWidth(200);
        assertEquals(1, masonry.getColumn(c)); b.setVisible(false); assertEquals(-1, masonry.getColumn(b)); assertEquals(1, masonry.getColumn(c));
        c.toBack(); assertEquals(0, masonry.getColumn(c)); a.remove(); assertEquals(1, masonry.getColumnCount());
        c.remove(); assertEquals(1, masonry.getColumnCount()); assertEquals(10, masonry.getPrefWidth(), .001f); assertEquals(10, masonry.getPrefHeight(), .001f);
    }
    @Test void masonryRetainsMeasurementsRawSizesAndHonorsPositiveMaximum() {
        UiContext ui = NoGlUiContext.create(); UiMasonryLayout masonry = new UiMasonryLayout(ui).minColumnWidth(80).maxColumns(2).gap(10);
        Probe capped = new Probe(0, 80, 100, 0, 30, 40); Actor raw = actor(80, 20); masonry.add(capped).add(raw); masonry.setSize(400, 200); masonry.validate();
        assertEquals(100, capped.getWidth(), .001f); assertEquals(195, raw.getWidth(), .001f); stable(masonry);
        assertEquals(170, masonry.getPrefWidth(), .001f); raw.setSize(120, 35); assertEquals(250, masonry.getPrefWidth(), .001f);
        masonry.pad(5); ui.metrics().setSpacingScale(2); assertTrue(masonry.getPrefWidth() > 250);
    }
    @Test void masonryRejectsInvalidConfigurationAndAllLayoutsRequireContext() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> masonry.minColumnWidth(0));
        assertThrows(IllegalArgumentException.class, () -> masonry.maxColumns(0));
        assertThrows(IllegalArgumentException.class, () -> masonry.gap(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> masonry.add(masonry));
        assertThrows(IllegalArgumentException.class, () -> new UiBorderLayout(null));
        assertThrows(IllegalArgumentException.class, () -> new UiGridLayout(null));
        assertThrows(IllegalArgumentException.class, () -> new UiMasonryLayout(null));
    }
    @Test void masonryShrinksOneColumnToExactMinimumAndIntermediateHeightsWithFixedGaps() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).maxColumns(1).gap(6).pad(5);
        Probe a = new Probe(0, 80, 0, 10, 100, 0), b = new Probe(0, 80, 0, 10, 100, 0);
        masonry.add(a).add(b); masonry.setWidth(240); assertEquals(36, masonry.getMinHeight(), .001f);
        masonry.setHeight(masonry.getMinHeight()); masonry.validate();
        assertEquals(10, a.getHeight(), .001f); assertEquals(10, b.getHeight(), .001f); assertEquals(5, b.getY(), .001f);
        assertEquals(6, a.getY() - b.getTop(), .001f); long measurements = masonry.getMeasurementCount();
        masonry.setHeight(126); masonry.validate();
        assertEquals(55, a.getHeight(), .001f); assertEquals(55, b.getHeight(), .001f); assertEquals(5, b.getY(), .001f);
        assertEquals(6, a.getY() - b.getTop(), .001f); assertEquals(measurements, masonry.getMeasurementCount());
        masonry.setHeight(300); masonry.validate();
        assertEquals(100, a.getHeight(), .001f); assertEquals(100, b.getHeight(), .001f); assertEquals(6, a.getY() - b.getTop(), .001f);
        assertEquals(216, masonry.getPrefHeight(), .001f); assertEquals(measurements, masonry.getMeasurementCount()); stable(masonry);
    }
    @Test void masonryRedistributesEachColumnIndependentlyAndRespectsPositiveMaximums() {
        UiMasonryLayout masonry = new UiMasonryLayout(NoGlUiContext.create()).minColumnWidth(80).maxColumns(2).gap(10).pad(5);
        Probe a = new Probe(0, 80, 0, 10, 100, 80), b = new Probe(0, 80, 0, 20, 70, 0), c = new Probe(0, 80, 0, 10, 60, 0), d = new Probe(0, 80, 0, 15, 40, 0);
        masonry.add(a).add(b).add(c).add(d); masonry.setWidth(300); masonry.setHeight(100); masonry.validate();
        assertEquals(0, masonry.getColumn(a)); assertEquals(1, masonry.getColumn(b)); assertEquals(1, masonry.getColumn(c)); assertEquals(0, masonry.getColumn(d));
        assertEquals(80 - 70 * 40f / 95, a.getHeight(), .001f); assertEquals(40 - 25 * 40f / 95, d.getHeight(), .001f);
        assertEquals(45, b.getHeight(), .001f); assertEquals(35, c.getHeight(), .001f);
        assertEquals(10, a.getY() - d.getTop(), .001f); assertEquals(10, b.getY() - c.getTop(), .001f);
        assertEquals(5, c.getY(), .001f); assertEquals(5, d.getY(), .001f);
        masonry.setHeight(masonry.getMinHeight()); masonry.validate();
        assertTrue(a.getHeight() >= 10 && d.getHeight() >= 15 && b.getHeight() >= 20 && c.getHeight() >= 10);
        assertTrue(c.getY() >= 4.999f && d.getY() >= 4.999f);
        masonry.setHeight(300); masonry.validate(); assertEquals(80, a.getHeight(), .001f); assertEquals(70, b.getHeight(), .001f);
    }
    private static void stable(UiRetainedLayout layout) {
        layout.validate(); long measurements = layout.getMeasurementCount(), placements = layout.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { layout.act(1f / 60); layout.getPrefWidth(); layout.getPrefHeight(); layout.validate(); }
        assertEquals(measurements, layout.getMeasurementCount()); assertEquals(placements, layout.getLayoutCount());
    }
    private static Actor actor(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static Probe probe(float width, float height) { return new Probe(0, width, 0, 0, height, 0); }
    private static void assertBounds(Actor actor, float x, float y, float width, float height) {
        assertEquals(x, actor.getX(), .001f); assertEquals(y, actor.getY(), .001f); assertEquals(width, actor.getWidth(), .001f); assertEquals(height, actor.getHeight(), .001f);
    }
    private static class Probe extends Widget {
        final float minW, prefW, maxW, minH, prefH, maxH;
        Probe(float minW, float prefW, float maxW, float minH, float prefH, float maxH) { this.minW = minW; this.prefW = prefW; this.maxW = maxW; this.minH = minH; this.prefH = prefH; this.maxH = maxH; }
        @Override public float getMinWidth() { return minW; }
        @Override public float getPrefWidth() { return prefW; }
        @Override public float getMaxWidth() { return maxW; }
        @Override public float getMinHeight() { return minH; }
        @Override public float getPrefHeight() { return prefH; }
        @Override public float getMaxHeight() { return maxH; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height) { super(0, width, 0, 0, height, 0); }
        @Override public float getPrefHeight() { return Math.max(1, (float)Math.ceil(prefW / Math.max(1, getWidth()))) * prefH; }
    }
}
