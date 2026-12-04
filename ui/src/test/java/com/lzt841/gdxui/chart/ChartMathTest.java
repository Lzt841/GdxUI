package com.lzt841.gdxui.chart;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartMathTest {
    @Test void niceRangeExpandsAndIncludesZeroWhenRequested() {
        ChartMath.Range range = ChartMath.range(2.3f, 7.1f, true, 4);
        assertTrue(range.min <= 0);
        assertTrue(range.max >= 7.1f);
        assertTrue(range.step > 0);
        assertEquals(0, range.normalize(range.min), .0001f);
        assertEquals(1, range.normalize(range.max), .0001f);
    }

    @Test void stackedRangeAccumulatesPositiveAndNegativeValuesSeparately() {
        ChartMath.Range range = ChartMath.stackedRange(Arrays.asList(
            new ChartSeries("a", 5, -3), new ChartSeries("b", 4, -7)), 0, 2);
        assertTrue(range.max >= 9);
        assertTrue(range.min <= -10);
    }

    @Test void seriesCopiesIncomingRowsAndTracksUpdates() {
        float[][] rows = {{1, 2}, {3, 4}};
        ChartSeries series = new ChartSeries("points", rows);
        rows[0][0] = 99;
        assertEquals(1, series.value(0, 0));
        long revision = series.revision();
        series.setValue(1, 1, 10);
        assertEquals(10, series.value(1, 1));
        assertTrue(series.revision() > revision);
    }

    @Test void scatterAxesUseIndependentTupleDimensions() {
        ChartSeries points = new ChartSeries("points", new float[][] {
            { 100, 2 }, { 200, 4 }, { 300, 8 }
        });
        ChartMath.Range x = ChartMath.dimensionRange(Arrays.asList(points), 0, false, 4);
        ChartMath.Range y = ChartMath.dimensionRange(Arrays.asList(points), 1, false, 4);
        assertTrue(x.max - x.min > 100);
        assertTrue(y.max - y.min < 10);
        assertEquals(0, x.normalize(100), .0001f);
        assertEquals(1, y.normalize(8), .0001f);
    }

    @Test void categoryBandsStayInsidePlotAndHitTestInTheSameBands() {
        float width = 420;
        assertEquals(30, ChartMath.categoryCenter(0, 7, width), .0001f);
        assertEquals(390, ChartMath.categoryCenter(6, 7, width), .0001f);
        assertEquals(0, ChartMath.categoryAt(0, 7, width));
        assertEquals(0, ChartMath.categoryAt(59.99f, 7, width));
        assertEquals(1, ChartMath.categoryAt(60, 7, width));
        assertEquals(6, ChartMath.categoryAt(width, 7, width));
        assertEquals(-1, ChartMath.categoryAt(10, 0, width));
    }

    @Test void pieSliceHitTestingMatchesClockwiseSectorsFromTwelveOclock() {
        ChartSeries slices = new ChartSeries("mix", 1, 2, 1);
        assertEquals(0, ChartMath.pieSliceAt(slices, 0));
        assertEquals(0, ChartMath.pieSliceAt(slices, 89.9f));
        assertEquals(1, ChartMath.pieSliceAt(slices, 90));
        assertEquals(1, ChartMath.pieSliceAt(slices, 269.9f));
        assertEquals(2, ChartMath.pieSliceAt(slices, 270));
        assertEquals(0, ChartMath.pieSliceAt(slices, 360));
        assertEquals(2, ChartMath.pieSliceAt(slices, -90));
    }

    @Test void pieSliceHitTestingSkipsEmptyAndNonPositiveSlices() {
        ChartSeries slices = new ChartSeries("mix", Float.NaN, -3, 5, 0);
        assertEquals(2, ChartMath.pieSliceAt(slices, 0));
        assertEquals(-1, ChartMath.pieSliceAt(new ChartSeries("empty"), 45));
        assertEquals(-1, ChartMath.pieSliceAt(new ChartSeries("invalid", Float.NaN, -1), 45));
        assertEquals(-1, ChartMath.pieSliceAt(slices, Float.NaN));
    }

    @Test void heatmapCellsRejectNonFiniteNegativeAndOverflowingCoordinates() {
        assertTrue(ChartMath.validHeatmapCell(0, 0, 5));
        assertTrue(ChartMath.validHeatmapCell(12, 8, -2));
        assertTrue(!ChartMath.validHeatmapCell(Float.NaN, 0, 1));
        assertTrue(!ChartMath.validHeatmapCell(0, Float.POSITIVE_INFINITY, 1));
        assertTrue(!ChartMath.validHeatmapCell(0, 0, Float.NaN));
        assertTrue(!ChartMath.validHeatmapCell(-1, 0, 1));
        assertTrue(!ChartMath.validHeatmapCell(0, -1, 1));
        assertTrue(!ChartMath.validHeatmapCell(Integer.MAX_VALUE, 0, 1));
    }

    @Test void finiteFloatExtremesKeepChartRangesAndMappingsFinite() {
        float maximum = Float.MAX_VALUE;
        ChartMath.Range wide = ChartMath.range(-maximum, maximum, false, 5);
        assertTrue(Float.isFinite(wide.min));
        assertTrue(Float.isFinite(wide.max));
        assertTrue(wide.min <= -maximum);
        assertTrue(wide.max >= maximum);
        assertEquals(0, wide.normalize(-maximum), .0001f);
        assertEquals(.5f, wide.normalize(0), .0001f);
        assertEquals(1, wide.normalize(maximum), .0001f);
        assertEquals(50, ChartMath.map(0, -maximum, maximum, 0, 100), .0001f);

        ChartMath.Range nearMaximum = ChartMath.range(maximum * .5f, maximum, false, 4);
        assertTrue(nearMaximum.min <= maximum * .5f);
        assertTrue(nearMaximum.max >= maximum);
        assertTrue(Float.isFinite(nearMaximum.normalize(maximum)));
    }

    @Test void largeStackAndPieValuesDoNotOverflowTheirGeometry() {
        float maximum = Float.MAX_VALUE;
        ChartMath.Range stacked = ChartMath.stackedRange(Arrays.asList(
            new ChartSeries("a", maximum, -maximum), new ChartSeries("b", maximum, -maximum)), 0, 2);
        assertTrue(Float.isFinite(stacked.min));
        assertTrue(Float.isFinite(stacked.max));
        assertTrue(stacked.min <= -maximum);
        assertTrue(stacked.max >= maximum);

        ChartSeries slices = new ChartSeries("mix", maximum, maximum);
        assertEquals(2d * maximum, ChartMath.positiveTotalDouble(slices), maximum * .00001d);
        assertEquals(0, ChartMath.pieSliceAt(slices, 90));
        assertEquals(1, ChartMath.pieSliceAt(slices, 270));
    }
}
