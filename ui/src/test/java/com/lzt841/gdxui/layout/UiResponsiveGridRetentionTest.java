package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiResponsiveGridRetentionTest {
    @Test void appendingManyChildrenDoesNotRevisitExistingChildren() {
        class CountingActor extends Actor {
            int parentReads;
            @Override public Group getParent() { parentReads++; return super.getParent(); }
        }
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(100).maxColumns(2).gap(0);
        CountingActor first = new CountingActor();
        first.setHeight(12);
        grid.add(first);
        first.parentReads = 0;
        for (int i = 0; i < 1000; i++) grid.add(actor(10, 8));
        assertEquals(0, first.parentReads, "Appending must not rescan previously indexed children");

        Actor inserted = actor(10, 30);
        grid.addActorAt(0, inserted);
        sizeToContent(grid, 200);
        assertEquals(501, grid.getRowCount());
        assertEquals(inserted.getY(), first.getY(), .001f);
        assertEquals(100, first.getX(), .001f, "An insertion in the middle of the cached order must still regroup rows");
    }

    @Test void naturalWidthQueriesDoNotWrapChildrenAtAnUnassignedWidth() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).maxColumns(2).gap(10);
        CountingWrapped child = new CountingWrapped(280, 20); child.setWidth(80); grid.add(child);
        assertEquals(140, grid.getPrefWidth(), .001f); assertEquals(0, grid.getMinWidth(), .001f);
        assertEquals(0, child.reads); assertEquals(80, child.getWidth(), .001f); assertEquals(0, grid.getMeasurementCount());
        grid.setWidth(140); assertEquals(40, grid.getPrefHeight(), .001f); assertEquals(40, grid.getMinHeight(), .001f);
    }

    @Test void zeroWidthHeightQueryRecoversWhenTheParentAssignsItsFinalWidth() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).maxColumns(2).gap(10);
        CountingWrapped child = new CountingWrapped(280, 20); grid.add(child);
        assertEquals(5600, grid.getPrefHeight(), .001f); assertEquals(0, child.getWidth(), .001f);
        sizeToContent(grid, 280);
        assertEquals(20, grid.getPrefHeight(), .001f); assertEquals(20, grid.getMinHeight(), .001f);
        assertEquals(280, child.getWidth(), .001f); assertEquals(20, child.getHeight(), .001f);
    }

    @Test void stableQueriesAndFramesDoNotReadChildHeightsOrPlaceRowsAgain() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).maxColumns(2).gap(10);
        CountingWrapped first = new CountingWrapped(280, 20), second = new CountingWrapped(280, 30), third = new CountingWrapped(280, 40);
        grid.add(first).add(second).add(third); sizeToContent(grid, 290);
        long measurements = grid.getMeasurementCount(), placements = grid.getLayoutCount();
        int reads = first.reads + second.reads + third.reads;
        for (int frame = 0; frame < 120; frame++) {
            grid.act(1f / 60); grid.getPrefWidth(); grid.getPrefHeight();
            assertEquals(2, grid.getColumnCount()); assertEquals(2, grid.getRowCount()); grid.validate();
        }
        assertEquals(reads, first.reads + second.reads + third.reads);
        assertEquals(measurements, grid.getMeasurementCount()); assertEquals(placements, grid.getLayoutCount());
    }

    @Test void heightOnlyResizeReanchorsRowsWithoutMeasuringChildren() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).maxColumns(2).gap(10).pad(5);
        CountingWrapped first = new CountingWrapped(280, 20), second = new CountingWrapped(280, 30);
        grid.add(first).add(second); sizeToContent(grid, 300);
        long measurements = grid.getMeasurementCount(), placements = grid.getLayoutCount(); int reads = first.reads + second.reads;
        float y = first.getY(); grid.setHeight(grid.getHeight() + 100); grid.validate();
        assertEquals(y + 100, first.getY(), .001f);
        assertEquals(measurements, grid.getMeasurementCount()); assertEquals(placements + 1, grid.getLayoutCount());
        assertEquals(reads, first.reads + second.reads);
    }

    @Test void widthChangesReflowColumnsAndWrappingBeforeFirstHeightQuery() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).maxColumns(2).gap(10);
        CountingWrapped first = new CountingWrapped(280, 20), second = new CountingWrapped(280, 30);
        grid.add(first).add(second); sizeToContent(grid, 290);
        assertEquals(60, grid.getPrefHeight(), .001f); long measurements = grid.getMeasurementCount();
        grid.setWidth(100);
        assertEquals(1, grid.getColumnCount()); assertEquals(2, grid.getRowCount());
        assertEquals(160, grid.getPrefHeight(), .001f); assertEquals(measurements + 1, grid.getMeasurementCount());
        assertEquals(100, first.getWidth(), .001f); assertEquals(100, second.getWidth(), .001f);
        grid.setHeight(grid.getPrefHeight()); grid.validate(); assertEquals(0, second.getY(), .001f);
    }

    @Test void rawActorNaturalHeightSurvivesTallerRowAllocationAndResponsiveRegrouping() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(100).maxColumns(2).gap(0);
        Actor shortItem = actor(50, 20), tallItem = actor(50, 60);
        grid.add(shortItem).add(tallItem); sizeToContent(grid, 200);
        assertEquals(60, shortItem.getHeight(), .001f);
        grid.setWidth(100);
        assertEquals(80, grid.getPrefHeight(), .001f, "Row-assigned height must not become a raw actor's natural height");
        grid.setHeight(grid.getPrefHeight()); grid.validate(); assertEquals(20, shortItem.getHeight(), .001f);
        shortItem.setHeight(35);
        assertEquals(95, grid.getPrefHeight(), .001f, "Application-authored raw actor size changes still invalidate measurement");
        tallItem.setVisible(false); assertEquals(35, grid.getPrefHeight(), .001f);
        tallItem.setVisible(true); assertEquals(95, grid.getPrefHeight(), .001f);
    }

    @Test void childContentAndOrderingInvalidateCachedRows() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(100).maxColumns(2).gap(0);
        CountingWrapped first = new CountingWrapped(50, 10), second = new CountingWrapped(50, 20), third = new CountingWrapped(50, 40);
        grid.add(first).add(second).add(third); sizeToContent(grid, 200);
        assertEquals(60, grid.getPrefHeight(), .001f);
        first.toFront(); assertEquals(50, grid.getPrefHeight(), .001f);
        first.lineHeight = 30; first.invalidateHierarchy(); assertEquals(70, grid.getPrefHeight(), .001f);
        third.setVisible(false); assertEquals(30, grid.getPrefHeight(), .001f);
        second.remove(); assertEquals(30, grid.getPrefHeight(), .001f);
        grid.clearChildren(); assertEquals(0, grid.getPrefHeight(), .001f); assertEquals(0, grid.getRowCount());
    }

    @Test void typographyAndMetricsInvalidateMeasurementsAndPlacement() {
        UiContext ui = NoGlUiContext.create();
        UiResponsiveGrid grid = new UiResponsiveGrid(ui).minColumnWidth(100).maxColumns(2).gap(10).pad(5);
        CountingWrapped first = new CountingWrapped(50, 20), second = new CountingWrapped(50, 30);
        grid.add(first).add(second); sizeToContent(grid, 250);
        assertEquals(40, grid.getPrefHeight(), .001f); long measurements = grid.getMeasurementCount();
        ui.metrics().setSpacingScale(2); assertEquals(50, grid.getPrefHeight(), .001f);
        assertEquals(measurements + 1, grid.getMeasurementCount()); measurements = grid.getMeasurementCount();
        ui.metrics().setPaddingScale(2); assertEquals(110, grid.getPrefHeight(), .001f);
        assertEquals(1, grid.getColumnCount()); measurements = grid.getMeasurementCount();
        ui.fonts().setScaleMultiplier(1.5f); grid.validate(); assertTrue(grid.getMeasurementCount() > measurements);
    }

    @Test void equivalentSettingsDoNotDiscardMeasurementsAndInvalidSettingsAreAtomic() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(100).maxColumns(2).gap(10).pad(5);
        CountingWrapped item = new CountingWrapped(50, 20); grid.add(item); sizeToContent(grid, 230);
        long measurements = grid.getMeasurementCount(), placements = grid.getLayoutCount(); int reads = item.reads;
        grid.minColumnWidth(100).maxColumns(2).gap(10).pad(5); grid.validate();
        assertEquals(measurements, grid.getMeasurementCount()); assertEquals(placements, grid.getLayoutCount()); assertEquals(reads, item.reads);
        assertThrows(IllegalArgumentException.class, () -> grid.gap(50, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> grid.minColumnWidth(0));
        assertThrows(IllegalArgumentException.class, () -> grid.maxColumns(0));
        assertThrows(IllegalArgumentException.class, () -> grid.pad(-1));
        assertEquals(30, grid.getPrefHeight(), .001f); assertEquals(measurements, grid.getMeasurementCount());
    }

    private static void sizeToContent(UiResponsiveGrid grid, float width) {
        grid.setWidth(width); grid.setHeight(grid.getPrefHeight()); grid.validate();
    }
    private static Actor actor(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static final class CountingWrapped extends Widget {
        final float naturalWidth; float lineHeight; int reads;
        CountingWrapped(float width, float height) { naturalWidth = width; lineHeight = height; }
        @Override public float getPrefWidth() { return naturalWidth; }
        @Override public float getPrefHeight() {
            reads++; return Math.max(1, (float)Math.ceil(naturalWidth / Math.max(1, getWidth()))) * lineHeight;
        }
    }
}
