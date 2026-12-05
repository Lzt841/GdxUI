package com.lzt841.gdxui.data;

import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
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
}
