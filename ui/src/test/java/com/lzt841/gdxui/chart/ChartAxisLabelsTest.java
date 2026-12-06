package com.lzt841.gdxui.chart;

import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChartAxisLabelsTest {
    @Test void stableFramesDoNotMeasureOrFormatTicksAgain() {
        int[] measurements = {0}, formats = {0}, categoryReads = {0};
        ChartAxisLabels labels = new ChartAxisLabels(text -> { measurements[0]++; return text.length() * 6; },
            value -> { formats[0]++; return Float.toString(value); },
            index -> { categoryReads[0]++; return "Category " + index; });
        ChartMath.Range range = new ChartMath.Range(-2, 8, 2);
        labels.numbers(range, 28, 1);
        labels.categories(10000, 320, 1, 1);
        int measured = measurements[0], formatted = formats[0], read = categoryReads[0];
        for (int frame = 0; frame < 1000; frame++) {
            labels.numbers(new ChartMath.Range(-2, 8, 2), 28, 1);
            labels.categories(10000, 320, 1, 1);
        }
        assertEquals(measured, measurements[0]);
        assertEquals(formatted, formats[0]);
        assertEquals(read, categoryReads[0]);
        assertEquals(2, labels.layoutCount());
        assertTrue(labels.categoryCount() <= 6);
    }

    @Test void animatedNumericRangeDoesNotInvalidateUnchangedCategories() {
        int[] reads = {0};
        ChartAxisLabels labels = new ChartAxisLabels(text -> text.length() * 6,
            Float::toString, index -> { reads[0]++; return "Item " + index; });
        labels.categories(12, 300, 3, 1);
        int before = reads[0];
        for (int frame = 0; frame < 60; frame++) {
            labels.numbers(new ChartMath.Range(0, 10 + frame, 2), 28, 1);
            labels.categories(12, 300, 3, 1);
        }
        assertEquals(before, reads[0]);
        assertEquals(61, labels.layoutCount());
    }

    @Test void resizeFontLocaleAndCategoryEditsInvalidateOnlyTheirOwnKeys() {
        ChartAxisLabels labels = new ChartAxisLabels(text -> text.length() * 6,
            Float::toString, index -> "Item " + index);
        ChartMath.Range range = new ChartMath.Range(0, 10, 2);
        labels.numbers(range, 28, 1); labels.categories(12, 300, 1, 1);
        assertEquals(2, labels.layoutCount());
        labels.categories(12, 300, 2, 1); assertEquals(3, labels.layoutCount());
        labels.categories(12, 160, 2, 1); assertEquals(4, labels.layoutCount());
        labels.categories(12, 160, 2, 2); assertEquals(5, labels.layoutCount());
        labels.numbers(range, 28, 2); assertEquals(6, labels.layoutCount());
        labels.numbers(range, 12, 2); assertEquals(7, labels.layoutCount());
        for (int i = 0; i < labels.categoryCount(); i++) {
            assertTrue(labels.categoryStart(i) >= 0);
            assertTrue(labels.categoryStart(i) + labels.categoryLabel(i).length() * 6 <= 160);
        }
    }

    @Test void cachedLabelsExactlyMatchExistingLayoutRules() {
        ChartView.TextMeasure measure = text -> text.codePointCount(0, text.length()) * 6;
        ChartAxisLabels labels = new ChartAxisLabels(measure, Float::toString, index -> "星期三 Wednesday " + index);
        labels.categories(7, 181, 1, 1);
        int[] ticks = ChartView.axisTickIndices(7, 181, 64);
        assertEquals(ticks.length, labels.categoryCount());
        for (int i = 0; i < ticks.length; i++) {
            ChartView.LabelSlot slot = ChartView.categoryLabelSlot(ticks, i, 7, 181, 8);
            String expected = ChartView.fitText("星期三 Wednesday " + ticks[i], slot.width, measure);
            assertEquals(expected, labels.categoryLabel(i));
            float width = measure.width(expected);
            assertEquals(ChartView.boundedStart(ChartMath.categoryCenter(ticks[i], 7, 181) - width * .5f,
                width, slot.start, slot.width), labels.categoryStart(i));
        }
    }

    @Test void stableScatterAxesReuseLabelsWithoutEvictingTheVerticalOrCategoryCaches() {
        int[] measurements = {0}, formats = {0};
        ChartAxisLabels labels = new ChartAxisLabels(text -> { measurements[0]++; return text.length() * 6; },
            value -> { formats[0]++; return Float.toString(value); }, index -> "Item " + index);
        ChartMath.Range x = new ChartMath.Range(-20, 40, 10), y = new ChartMath.Range(0, 10, 2);
        labels.numbers(y, 28, 1);
        labels.categories(12, 300, 1, 1);
        labels.horizontalNumbers(x, 300, 1);
        String first = labels.horizontalNumberLabel(0);
        int measured = measurements[0], formatted = formats[0];
        for (int frame = 0; frame < 1000; frame++) {
            labels.numbers(y, 28, 1);
            labels.categories(12, 300, 1, 1);
            labels.horizontalNumbers(x, 300, 1);
        }
        assertEquals(measured, measurements[0]);
        assertEquals(formatted, formats[0]);
        assertEquals(3, labels.layoutCount());
        assertSame(first, labels.horizontalNumberLabel(0));
    }

    @Test void scatterRangesFollowDataEditsVisibilityAndReplacement() {
        ChartAxisLabels labels = new ChartAxisLabels(text -> text.length() * 3,
            Float::toString, Integer::toString);
        ChartSeries first = new ChartSeries("A", new float[][] {{-10, 2}, {30, 4}});
        Array<ChartSeries> data = Array.with(first);
        labels.horizontalNumbers(ChartMath.dimensionRange(data, 0, false, 4), 400, 1);
        assertEquals("-10.0", labels.horizontalNumberLabel(0));
        assertEquals("30.0", labels.horizontalNumberLabel(labels.horizontalNumberCount() - 1));

        first.setValue(1, 0, 80);
        labels.horizontalNumbers(ChartMath.dimensionRange(data, 0, false, 4), 400, 1);
        assertEquals("100.0", labels.horizontalNumberLabel(labels.horizontalNumberCount() - 1));
        assertEquals(2, labels.layoutCount());

        ChartSeries second = new ChartSeries("B", new float[][] {{-20, 8}, {20, 9}});
        data.add(second);
        first.visible(false);
        labels.horizontalNumbers(ChartMath.dimensionRange(data, 0, false, 4), 400, 1);
        assertEquals("-20.0", labels.horizontalNumberLabel(0));
        assertEquals("20.0", labels.horizontalNumberLabel(labels.horizontalNumberCount() - 1));

        second.setRows(new float[][] {{100, 2}, {200, 4}});
        labels.horizontalNumbers(ChartMath.dimensionRange(data, 0, false, 4), 400, 1);
        assertEquals("100.0", labels.horizontalNumberLabel(0));
        assertEquals("200.0", labels.horizontalNumberLabel(labels.horizontalNumberCount() - 1));
        assertEquals(4, labels.layoutCount());
    }

    @Test void scatterResizeAndMetricContextInvalidateOnlyTheHorizontalAxis() {
        float[] characterWidth = {3};
        ChartAxisLabels labels = new ChartAxisLabels(text -> text.length() * characterWidth[0],
            Float::toString, Integer::toString);
        ChartMath.Range range = new ChartMath.Range(10000, 20000, 2500);
        labels.numbers(range, 28, 1);
        labels.horizontalNumbers(range, 400, 1);
        assertEquals(5, labels.horizontalNumberCount());
        assertEquals("10000.0", labels.horizontalNumberLabel(0));
        long before = labels.layoutCount();
        labels.horizontalNumbers(new ChartMath.Range(10000, 20000, 5000), 400, 1);
        assertEquals(before, labels.layoutCount(), "Horizontal ticks do not depend on the Y-axis step");

        // The caller's context changes with font scale, relevant glyph delivery,
        // or locale. New metrics must refit even when the range stays the same.
        characterWidth[0] = 8;
        labels.horizontalNumbers(range, 400, 2);
        assertTrue(labels.horizontalNumberLabel(0).endsWith("…"));
        assertTrue(labels.horizontalNumberWidth(0) <= 44);
        assertEquals(before + 1, labels.layoutCount());
        labels.numbers(range, 28, 1);
        assertEquals(before + 1, labels.layoutCount(), "Independent Y-axis cache is retained");

        labels.horizontalNumbers(range, 40, 2);
        assertEquals(1, labels.horizontalNumberCount());
        assertTrue(labels.horizontalNumberWidth(0) <= 34);
        labels.horizontalNumbers(range, 400, 2);
        assertEquals(5, labels.horizontalNumberCount());
        assertTrue(labels.horizontalNumberLabel(0).endsWith("…"));
        assertEquals(before + 3, labels.layoutCount());
    }

    @Test void cachedScatterLabelsPreserveFormerTickFittingAtNarrowAndWideWidths() {
        ChartView.TextMeasure measure = text -> text.codePointCount(0, text.length()) * 6;
        ChartAxisLabels labels = new ChartAxisLabels(measure, Float::toString, Integer::toString);
        for (float width : new float[] {1, 40, 67.9f, 68, 150, 272, 900}) {
            for (ChartMath.Range range : new ChartMath.Range[] {
                new ChartMath.Range(-2.5f, 8.5f, 1), new ChartMath.Range(-Float.MAX_VALUE, Float.MAX_VALUE, 1)
            }) {
                labels.horizontalNumbers(range, width, 1);
                int ticks = Math.min(5, Math.max(1, (int)(width / 68) + 1));
                assertEquals(ticks, labels.horizontalNumberCount());
                for (int i = 0; i < ticks; i++) {
                    float ratio = ticks == 1 ? .5f : i / (float)(ticks - 1);
                    float interval = ticks == 1 ? width : width / (ticks - 1);
                    float start = i == 0 ? 0 : ratio * width - interval * .5f;
                    float end = i == ticks - 1 ? width : ratio * width + interval * .5f;
                    String expected = ChartView.fitText(Float.toString(ChartAnimation.interpolate(range.min, range.max, ratio)),
                        Math.max(0, end - start - 6), measure);
                    assertEquals(expected, labels.horizontalNumberLabel(i));
                    assertEquals(measure.width(expected), labels.horizontalNumberWidth(i));
                }
            }
        }
    }
}
