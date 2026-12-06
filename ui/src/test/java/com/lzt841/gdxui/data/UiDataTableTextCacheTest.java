package com.lzt841.gdxui.data;

import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Group;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDataTableTextCacheTest {
    @Test void stableVisibleCellsRetainPreparedStringsUntilTheirGeometryChanges() {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = new UiDataTable(ui, "Column");
        table.setRows(new String[][]{{"A very long cell whose visible part needs clipping"}});
        table.setWidth(100);
        String[] initial = table.clippedRow(0);
        assertTrue(initial[0].endsWith("..."));
        for (int frame = 0; frame < 120; frame++) assertSame(initial, table.clippedRow(0));
        table.setWidth(160);
        String[] wider = table.clippedRow(0);
        assertNotSame(initial, wider);
        assertTrue(wider[0].length() > initial[0].length());
        ui.fonts().setScaleMultiplier(2);
        String[] larger = table.clippedRow(0);
        assertNotSame(wider, larger);
        assertTrue(larger[0].length() < wider[0].length());
    }

    @Test void cachedCellsFollowSortedRowsAndReplacedData() {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Name");
        table.setRows(new String[][]{{"Zulu"}, {"Alpha"}}); table.setWidth(300);
        assertEquals("Zulu", table.clippedRow(0)[0]);
        assertEquals("Alpha", table.clippedRow(1)[0]);
        table.sort(0, true);
        assertEquals("Alpha", table.clippedRow(0)[0]);
        assertEquals("Zulu", table.clippedRow(1)[0]);
        table.setRows(new String[][]{{"Replacement"}});
        assertEquals("Replacement", table.clippedRow(0)[0]);
    }

    @Test void changingColumnWeightsInvalidatesPreparedCells() {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Left", "Right");
        table.setRows(new String[][]{{"A long left cell", "A long right cell"}}); table.setWidth(220);
        String[] equal = table.clippedRow(0);
        table.weights(3, 1);
        String[] changed = table.clippedRow(0);
        assertNotSame(equal, changed);
        assertTrue(changed[0].length() > equal[0].length());
        assertTrue(changed[1].length() < equal[1].length());
    }

    @Test void scrollingThroughALargeDatasetKeepsOnlyABoundedWindow() {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Name");
        String[][] rows = new String[10000][];
        for (int i = 0; i < rows.length; i++) rows[i] = new String[]{"Entry " + i};
        table.setRows(rows); table.setWidth(300);
        String[] first = table.clippedRow(0);
        for (int i = 1; i < rows.length; i++) assertEquals(rows[i][0], table.clippedRow(i)[0]);
        assertNotSame(first, table.clippedRow(0), "Scrolling must evict old cells rather than retain the whole dataset");
        String[] current = table.clippedRow(9998);
        for (int frame = 0; frame < 120; frame++) {
            assertSame(current, table.clippedRow(9998));
            assertEquals("Entry 9999", table.clippedRow(9999)[0]);
        }
    }

    @Test void wideTableKeepsEveryVisibleRowInsteadOfThrashingEightSlots() {
        String[] columns = new String[256];
        java.util.Arrays.fill(columns, "Column");
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), columns);
        String[][] rows = new String[1000][columns.length];
        for (int row = 0; row < rows.length; row++) java.util.Arrays.fill(rows[row], "Row " + row);
        table.setRows(rows); table.setWidth(25600);
        table.prepareVisibleRowCache(100, 121);
        String[][] initial = new String[21][];
        for (int i = 0; i < initial.length; i++) initial[i] = table.clippedRow(100 + i);
        for (int frame = 0; frame < 120; frame++) {
            table.prepareVisibleRowCache(100, 121);
            for (int i = 0; i < initial.length; i++) assertSame(initial[i], table.clippedRow(100 + i));
        }
        table.prepareVisibleRowCache(200, 221);
        for (int i = 200; i < 221; i++) assertEquals("Row " + i, table.clippedRow(i)[0]);
        assertNotSame(initial[0], table.clippedRow(100), "A different viewport should evict old prepared rows");
    }

    @Test void viewportCacheContractsAfterATallViewportIsReduced() throws Exception {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Name");
        table.prepareVisibleRowCache(0, 1000);
        java.lang.reflect.Field cache = UiDataTable.class.getDeclaredField("clippedRows"); cache.setAccessible(true);
        assertEquals(1000, ((Object[])cache.get(table)).length);
        table.prepareVisibleRowCache(500, 520);
        assertEquals(128, ((Object[])cache.get(table)).length);
    }

    @Test void horizontalViewportPreparesOnlyIntersectingColumnsIncludingPartialEdges() {
        UiDataTable table = numberedColumns(10);
        table.prepareVisibleColumnCache(250, 550);
        assertArrayEquals(new String[]{"C2", "C3", "C4", "C5"}, table.clippedRow(0));
        table.prepareVisibleColumnCache(200, 400);
        assertArrayEquals(new String[]{"C2", "C3"}, table.clippedRow(0), "Exact boundaries exclude adjacent cells");
        table.prepareVisibleColumnCache(-200, 100);
        assertArrayEquals(new String[]{"C0"}, table.clippedRow(0));
        table.prepareVisibleColumnCache(900, 1200);
        assertArrayEquals(new String[]{"C9"}, table.clippedRow(0));
    }

    @Test void horizontalMovementReusesTheSameCellWindowUntilAColumnBoundaryIsCrossed() {
        UiDataTable table = numberedColumns(10);
        table.prepareVisibleColumnCache(210, 390);
        String[] values = table.clippedRow(0);
        for (int frame = 0; frame < 120; frame++) {
            table.setX(-210 - frame * .01f);
            table.prepareVisibleColumnCache(210 + frame * .01f, 390 + frame * .01f);
            assertSame(values, table.clippedRow(0));
        }
        table.prepareVisibleColumnCache(310, 490);
        assertArrayEquals(new String[]{"C3", "C4"}, table.clippedRow(0));
        assertNotSame(values, table.clippedRow(0));
    }

    @Test void weightedColumnsResizeAndInvalidateThePreparedWindow() {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Left", "Right");
        table.setRows(new String[][]{{"Left", "Right"}}); table.setWidth(400); table.weights(3, 1);
        table.prepareVisibleColumnCache(290, 310);
        assertArrayEquals(new String[]{"Left", "Right"}, table.clippedRow(0));
        table.prepareVisibleColumnCache(320, 350);
        assertArrayEquals(new String[]{"Right"}, table.clippedRow(0));
        table.setWidth(800); table.prepareVisibleColumnCache(320, 350);
        assertArrayEquals(new String[]{"Left"}, table.clippedRow(0));
        table.weights(1, 3); table.prepareVisibleColumnCache(320, 350);
        assertArrayEquals(new String[]{"Right"}, table.clippedRow(0));
    }

    @Test void fullyClippedHorizontalWindowsDoNotPrepareAnyCells() {
        UiDataTable table = numberedColumns(10);
        table.prepareVisibleColumnCache(1200, 1500); assertEquals(0, table.clippedRow(0).length);
        table.prepareVisibleColumnCache(-200, -100); assertEquals(0, table.clippedRow(0).length);
        table.prepareVisibleColumnCache(200, 200); assertEquals(0, table.clippedRow(0).length);
        table.prepareVisibleColumnCache(0, 1000); assertEquals(10, table.clippedRow(0).length);
    }

    @Test void wideTablesBoundPreparedCellsByBothViewportAxes() {
        UiDataTable table = numberedColumns(256);
        table.prepareVisibleRowCache(100, 121); table.prepareVisibleColumnCache(12010, 12390);
        String[][] cached = new String[21][];
        for (int row = 0; row < cached.length; row++) {
            cached[row] = table.clippedRow(100 + row);
            assertArrayEquals(new String[]{"C120", "C121", "C122", "C123"}, cached[row]);
        }
        for (int frame = 0; frame < 120; frame++) for (int row = 0; row < cached.length; row++)
            assertSame(cached[row], table.clippedRow(100 + row));
        table.prepareVisibleColumnCache(24010, 24390);
        for (int row = 100; row < 121; row++)
            assertArrayEquals(new String[]{"C240", "C241", "C242", "C243"}, table.clippedRow(row));
    }

    @Test void visibleColumnsStillFollowSortedAndReplacedRows() {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "Sort", "Hidden", "Visible");
        table.setWidth(900); table.setRows(new String[][]{{"Zulu", "Hidden", "Zulu value"}, {"Alpha", "Hidden", "Alpha value"}});
        table.prepareVisibleColumnCache(610, 890);
        assertArrayEquals(new String[]{"Zulu value"}, table.clippedRow(0));
        table.sort(0, true); assertArrayEquals(new String[]{"Alpha value"}, table.clippedRow(0));
        table.setRows(new String[][]{{"Beta", "New hidden", "Replacement"}});
        assertArrayEquals(new String[]{"Replacement"}, table.clippedRow(0));
    }

    @Test void columnHitTestingKeepsOriginalWeightedBoundarySemantics() throws Exception {
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), "A", "B", "C");
        table.setWidth(600); table.weights(1, 2, 3);
        java.lang.reflect.Method columnAt = UiDataTable.class.getDeclaredMethod("columnAt", float.class);
        columnAt.setAccessible(true);
        assertEquals(-1, columnAt.invoke(table, -1f));
        assertEquals(0, columnAt.invoke(table, 99.9f));
        assertEquals(1, columnAt.invoke(table, 100f));
        assertEquals(1, columnAt.invoke(table, 299.9f));
        assertEquals(2, columnAt.invoke(table, 300f));
        assertEquals(-1, columnAt.invoke(table, 600f));
    }

    @Test void viewportCullingIgnoresScaleOnGroupsWhoseDrawingDisablesTransforms() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = numberedColumns(10); table.setHeight(table.getPrefHeight());
        Group group = new Group(); group.setTransform(false); group.setScale(2, 3); group.setRotation(20);
        group.setSize(table.getWidth(), table.getHeight()); group.addActor(table);
        UiScrollPane pane = new UiScrollPane(ui, group); pane.setScrollingDisabled(false, false);
        pane.setSize(400, 300); pane.validate();
        Rectangle area = visibleArea(table);
        assertEquals(0, area.x, .001f); assertEquals(400, area.width, .001f);
        assertEquals(300, area.height, .001f);
        table.prepareVisibleColumnCache(area.x, area.x + area.width);
        assertArrayEquals(new String[]{"C0", "C1", "C2", "C3"}, table.clippedRow(0));
    }

    @Test void viewportCullingIncludesRealScaledGroupsAndEveryAncestorPane() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = numberedColumns(10); table.setHeight(table.getPrefHeight());
        Group group = new Group(); group.setScale(2, 1); group.setSize(table.getWidth(), table.getHeight()); group.addActor(table);
        UiScrollPane inner = new UiScrollPane(ui, group); inner.setScrollingDisabled(false, false);
        inner.setSize(400, 300); inner.validate();
        assertEquals(200, visibleArea(table).width, .001f);
        Group host = new Group(); host.setTransform(false); host.setSize(700, 500); host.addActor(inner);
        UiScrollPane outer = new UiScrollPane(ui, host); outer.setScrollingDisabled(false, false);
        outer.setSize(150, 500); outer.validate();
        assertEquals(75, visibleArea(table).width, .001f, "Outer pane must further limit the visible columns");
    }

    @Test void leafScaleDoesNotChangeItsParentCoordinatePaintingViewport() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = numberedColumns(10); table.setSize(1000, table.getPrefHeight()); table.setScale(2, 2);
        Group group = new Group(); group.setTransform(false); group.setSize(1000, table.getHeight()); group.addActor(table);
        UiScrollPane pane = new UiScrollPane(ui, group); pane.setScrollingDisabled(false, false);
        pane.setSize(400, 300); pane.validate();
        assertEquals(400, visibleArea(table).width, .001f);
    }

    @Test void revealingASelectedRowPreservesHorizontalScroll() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = numberedColumns(10); table.setSize(1000, table.getPrefHeight());
        Group group = new Group(); group.setTransform(false); group.setSize(1000, table.getHeight()); group.addActor(table);
        UiScrollPane pane = new UiScrollPane(ui, group); pane.setScrollingDisabled(false, false);
        pane.setSize(400, 300); pane.validate(); pane.setScrollX(350); pane.setScrollY(100); pane.updateVisualScroll();
        java.lang.reflect.Method select = UiDataTable.class.getDeclaredMethod("select", int.class); select.setAccessible(true);
        select.invoke(table, 50);
        assertEquals(50, table.getSelectedIndex()); assertEquals(350, pane.getScrollX(), .001f);
        assertTrue(pane.getScrollY() > 100, "Selection must still reveal the row vertically");
    }

    @Test void selectedRowRevealIgnoresUndrawnGroupAndLeafTransforms() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(100, 600);
        table.setOrigin(80, 30); table.setScale(2, 3); table.setRotation(25);
        Group content = new Group(); content.setTransform(false); content.setSize(1200, 2000);
        content.setOrigin(45, 70); content.setScale(3, 2); content.setRotation(-15); content.addActor(table);
        UiScrollPane pane = revealPane(ui, content, 400, 300);
        pane.setScrollX(250); pane.updateVisualScroll();

        selectRow(table, 10);
        // Twenty 44px rows plus a 44px header put row 10 at table y=396..440.
        // Its painted content bounds are 996..1040 despite the stored transforms.
        assertEquals(704, pane.getScrollY(), .001f);
        assertEquals(250, pane.getScrollX(), .001f);
        selectRow(table, 0);
        assertEquals(520, pane.getScrollY(), .001f, "Revealing upward must align the actual row top");
        assertEquals(250, pane.getScrollX(), .001f);
    }

    @Test void selectedRowRevealUsesScaledRowHeightAndTransformOrigin() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(10, 20);
        Group scaled = new Group(); scaled.setBounds(100, 200, 1000, 2000);
        scaled.setOrigin(70, 100); scaled.setScale(1.3f, 2); scaled.addActor(table);
        Group content = new Group(); content.setTransform(false); content.setSize(1400, 3000); content.addActor(scaled);
        UiScrollPane pane = revealPane(ui, content, 400, 300);
        pane.setScrollX(250); pane.updateVisualScroll();

        selectRow(table, 10);
        // Group y = 200 + 100 + (localY - 100) * 2, so the row spans 932..1020.
        assertEquals(1768, pane.getScrollY(), .001f);
        selectRow(table, 0);
        assertEquals(1100, pane.getScrollY(), .001f, "An 88px row must fit entirely when revealing upward");
        assertEquals(250, pane.getScrollX(), .001f);
    }

    @Test void selectedRowRevealUsesEveryCornerOfARotatedRow() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(30, 20);
        Group rotated = new Group(); rotated.setBounds(1000, 100, 1000, 1000);
        rotated.setOrigin(20, 50); rotated.setScale(1.5f, 2); rotated.setRotation(90); rotated.addActor(table);
        Group content = new Group(); content.setTransform(false); content.setSize(2000, 1600); content.addActor(rotated);
        UiScrollPane pane = revealPane(ui, content, 400, 500);
        pane.setScrollX(200); pane.setScrollY(pane.getMaxY()); pane.updateVisualScroll();

        selectRow(table, 10);
        // At 90 degrees, the 300px row width produces y=165..615 after scaling.
        assertEquals(985, pane.getScrollY(), .001f);
        assertEquals(200, pane.getScrollX(), .001f);
    }

    @Test void selectedRowRevealIncludesTheDirectContentDrawingTransform() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(0, 300);
        Group content = new Group(); content.setSize(1200, 2000); content.setOrigin(40, 100);
        content.setScale(1.2f, 1.5f); content.addActor(table);
        UiScrollPane pane = revealPane(ui, content, 400, 300);
        pane.setScrollX(250); pane.updateVisualScroll();

        selectRow(table, 10);
        // The content itself scales the row to y=994..1060 before scrolling.
        assertEquals(706, pane.getScrollY(), .001f);
        assertEquals(250, pane.getScrollX(), .001f);
    }

    @Test void selectedRowRevealUpdatesInnerPaneBeforeRevealingItsTransformedPositionInOuterPane() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(100, 600);
        Group innerContent = new Group(); innerContent.setTransform(false); innerContent.setSize(1200, 2000);
        innerContent.addActor(table);
        UiScrollPane inner = revealPane(ui, innerContent, 400, 300);
        inner.setPosition(100, 500); inner.setOrigin(0, 50); inner.setScale(1, 1.5f); inner.setTransform(false);
        Group outerContent = new Group(); outerContent.setTransform(false); outerContent.setSize(1500, 2000);
        outerContent.addActor(inner);
        UiScrollPane outer = revealPane(ui, outerContent, 500, 300);
        inner.setScrollX(250); inner.updateVisualScroll();
        outer.setScrollX(150); outer.setScrollY(outer.getMaxY()); outer.updateVisualScroll();

        selectRow(table, 10);
        assertEquals(704, inner.getScrollY(), .001f);
        // The inner row is first at 0..44, then its pane draws it at 475..541.
        // UiScrollPane keeps its transform enabled despite the false request.
        assertEquals(1459, outer.getScrollY(), .001f);
        assertEquals(250, inner.getScrollX(), .001f);
        assertEquals(150, outer.getScrollX(), .001f);
    }

    @Test void selectedRowRevealSeparatesPendingScrollFromCurrentVisualPosition() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiDataTable table = revealTable(ui); table.setPosition(100, 600);
        Group content = new Group(); content.setTransform(false); content.setSize(1200, 2000); content.addActor(table);
        UiScrollPane pane = revealPane(ui, content, 400, 300);
        pane.setScrollX(250); pane.setScrollY(900);
        assertEquals(0, pane.getVisualScrollY(), .001f, "Smooth scroll has not advanced yet");

        selectRow(table, 10);
        assertEquals(900, pane.getScrollY(), .001f, "The row already fits at the requested scroll position");
        assertEquals(900, pane.getVisualScrollY(), .001f);
        assertEquals(250, pane.getScrollX(), .001f);
    }

    private static UiDataTable revealTable(UiContext ui) {
        UiDataTable table = new UiDataTable(ui, "Column");
        String[][] rows = new String[20][1];
        for (int row = 0; row < rows.length; row++) rows[row][0] = "Row " + row;
        table.setRows(rows); table.setSize(300, table.getPrefHeight());
        return table;
    }

    private static UiScrollPane revealPane(UiContext ui, Group content, float width, float height) {
        UiScrollPane pane = new UiScrollPane(ui, content); pane.setScrollingDisabled(false, false);
        pane.setSize(width, height); pane.validate();
        return pane;
    }

    private static void selectRow(UiDataTable table, int row) throws Exception {
        java.lang.reflect.Method select = UiDataTable.class.getDeclaredMethod("select", int.class);
        select.setAccessible(true); select.invoke(table, row);
    }

    private static Rectangle visibleArea(UiDataTable table) throws Exception {
        java.lang.reflect.Method find = UiDataTable.class.getDeclaredMethod("findVisibleArea"); find.setAccessible(true); find.invoke(table);
        java.lang.reflect.Field area = UiDataTable.class.getDeclaredField("visibleArea"); area.setAccessible(true);
        return new Rectangle((Rectangle)area.get(table));
    }

    private static UiDataTable numberedColumns(int count) {
        String[] columns = new String[count];
        for (int column = 0; column < count; column++) columns[column] = "C" + column;
        UiDataTable table = new UiDataTable(NoGlUiContext.create(), columns);
        String[][] rows = new String[1000][];
        java.util.Arrays.fill(rows, columns);
        table.setRows(rows); table.setWidth(count * 100);
        return table;
    }
}
