package com.lzt841.gdxui.chart;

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
}
