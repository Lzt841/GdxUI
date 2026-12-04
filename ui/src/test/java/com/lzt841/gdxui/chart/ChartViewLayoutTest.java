package com.lzt841.gdxui.chart;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartViewLayoutTest {
    private static final ChartView.TextMeasure MONO = text -> text.codePointCount(0, text.length()) * 6f;
    private static final ChartView.TextMeasure MIXED = text -> {
        float width = 0;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            width += codePoint == '…' ? 4 : codePoint == ' ' ? 3 : codePoint > 127 || codePoint == 'W' ? 10 : 6;
            offset += Character.charCount(codePoint);
        }
        return width;
    };

    @Test void titleWrapsAtWordBoundariesAndTruncatesOnlyTheFinalLine() {
        assertArrayEquals(new String[] {"Network", "traffic by", "region"},
            ChartView.wrapText("Network traffic by region", 60, 3, MONO));
        String[] lines = ChartView.wrapText("Network traffic by region and environment", 60, 3, MONO);
        assertEquals(3, lines.length);
        assertEquals("Network", lines[0]);
        assertEquals("traffic by", lines[1]);
        assertTrue(lines[2].endsWith("…"));
        for (String line : lines) assertTrue(MONO.width(line) <= 60);
    }

    @Test void chineseTitlesAndExplicitLineBreaksStayWithinTheRequestedWidth() {
        String[] lines = ChartView.wrapText("用户活跃度\n按照工作日与终端类型进行分析", 40, 3, MIXED);
        assertEquals(3, lines.length);
        assertEquals("用户活跃", lines[0]);
        assertTrue(lines[2].endsWith("…"));
        for (String line : lines) assertTrue(MIXED.width(line) <= 40);
        assertArrayEquals(new String[] {"A", "B"}, ChartView.wrapText("A\r\nB", 30, 3, MONO));
    }

    @Test void fittingNeverCutsASurrogatePairOrEmitsAnOversizedEllipsis() {
        ChartView.TextMeasure codePoints = text -> text.codePointCount(0, text.length());
        assertEquals("A\uD83D\uDE00…", ChartView.fitText("A\uD83D\uDE00BC", 3, codePoints));
        assertEquals("", ChartView.fitText("Wide", 3, MIXED));
        assertEquals("A B", ChartView.fitText("A\nB", 100, MONO));
        String[] lines = ChartView.wrapText("A\uD83D\uDE00BC\uD83D\uDE00D", 3, 2, codePoints);
        for (String line : lines) {
            assertTrue(codePoints.width(line) <= 3);
            assertFalse(!line.isEmpty() && Character.isHighSurrogate(line.charAt(line.length() - 1)));
        }
    }

    @Test void narrowHeatmapTicksAreSparseAndRetainBothEndsWhenTwoLabelsFit() {
        assertArrayEquals(new int[] {0, 2, 4, 6}, ChartView.axisTickIndices(7, 280, 58));
        assertArrayEquals(new int[] {0, 6}, ChartView.axisTickIndices(7, 100, 58));
        assertArrayEquals(new int[] {3}, ChartView.axisTickIndices(7, 45, 58));
        assertArrayEquals(new int[0], ChartView.axisTickIndices(7, 0, 58));
        // Rounding evenly selected indices must not silently create a short
        // gap (the old 5-tick layout for 8 categories left a one-band gap).
        int[] ticks = ChartView.axisTickIndices(8, 300, 64);
        for (int i = 1; i < ticks.length; i++)
            assertTrue((ticks[i] - ticks[i - 1]) * 300f / 8 >= 64);
    }

    @Test void longCategoryLabelsOccupySeparateSlotsInsideThePlot() {
        float plotWidth = 181;
        int[] ticks = ChartView.axisTickIndices(7, plotWidth, 58);
        float previousEnd = 0;
        for (int i = 0; i < ticks.length; i++) {
            ChartView.LabelSlot slot = ChartView.categoryLabelSlot(ticks, i, 7, plotWidth, 8);
            String label = ChartView.fitText("星期三 Wednesday", slot.width, MIXED);
            float textWidth = MIXED.width(label);
            float start = ChartView.boundedStart(ChartMath.categoryCenter(ticks[i], 7, plotWidth) - textWidth * .5f,
                textWidth, slot.start, slot.width);
            assertTrue(start >= previousEnd);
            assertTrue(start + textWidth <= plotWidth);
            assertTrue(start >= slot.start);
            assertTrue(start + textWidth <= slot.start + slot.width + .0001f);
            previousEnd = start + textWidth;
        }
    }

    @Test void tooltipsClampAtEitherCardEdgeWithoutAnInvertedClampRange() {
        assertEquals(108, ChartView.boundedStart(300, 100, 8, 200));
        assertEquals(8, ChartView.boundedStart(-300, 100, 8, 200));
        assertEquals(8, ChartView.boundedStart(100, 240, 8, 200));
        assertEquals(8, ChartView.boundedStart(100, 0, 8, 0));
    }

    @Test void funnelLabelBudgetUsesTheNarrowestWidthUnderTheTextLine() {
        float budget = ChartView.funnelLabelWidth(100, 20, 30, 10, 8);
        assertEquals(30.666666f, budget, .0001f);
        assertEquals(budget, ChartView.funnelLabelWidth(20, 100, 30, 10, 8), .0001f);
        assertEquals(0, ChartView.funnelLabelWidth(12, 4, 30, 10, 8));
        String label = ChartView.fitText("Purchased 2.4k", budget, MIXED);
        assertTrue(MIXED.width(label) <= budget);
        assertTrue(MIXED.width(label) + 16 <= 46.66667f);
    }

    @Test void funnelExternalLabelBudgetRespectsMarkerAndCardEdges() {
        float roomy = ChartView.funnelSideLabelBudget(250, 382, 6, 5, 4);
        assertEquals(112, roomy, .0001f);
        String full = "Purchased 2.4k";
        assertTrue(MIXED.width(full) < roomy);
        assertEquals(full, ChartView.fitText(full, roomy, MIXED));

        float narrow = ChartView.funnelSideLabelBudget(350, 382, 6, 5, 4);
        assertEquals(12, narrow, .0001f);
        String fitted = ChartView.fitText(full, narrow, MIXED);
        assertTrue(MIXED.width(fitted) <= narrow);
        assertTrue(fitted.endsWith("…"));
        assertEquals(0, ChartView.funnelSideLabelBudget(380, 382, 6, 5, 4));
    }

    @Test void identicalFinancialSeriesOccupySeparateNonOverlappingCategorySlots() {
        for (float band : new float[] {8, 24, 100, 240}) {
            for (int count = 2; count <= 8; count++) {
                float previousRight = -band * .5f;
                for (int series = 0; series < count; series++) {
                    float center = ChartView.financialSeriesOffset(band, series, 1, count);
                    float width = ChartView.financialSeriesWidth(band, 1, count, 26);
                    assertTrue(center - width * .5f > previousRight);
                    assertTrue(center + width * .5f < band * .5f);
                    previousRight = center + width * .5f;
                }
            }
        }
    }

    @Test void financialLegendExitSmoothlyRecentersTheRemainingSeries() {
        float start = ChartView.financialSeriesOffset(100, 1, 1, 2);
        float middle = ChartView.financialSeriesOffset(100, .5f, 1, 1.5f);
        float settled = ChartView.financialSeriesOffset(100, 0, 1, 1);
        assertTrue(start > middle && middle > settled);
        assertEquals(0, settled);
        assertTrue(ChartView.financialSeriesWidth(100, .25f, 1.25f, 26)
            < ChartView.financialSeriesWidth(100, 1, 2, 26));
        assertEquals(0, ChartView.financialSeriesOffset(100, 0, 0, 0));
        assertEquals(0, ChartView.financialSeriesWidth(100, 0, 0, 26));
    }
}
