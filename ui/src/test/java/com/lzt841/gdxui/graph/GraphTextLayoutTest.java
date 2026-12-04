package com.lzt841.gdxui.graph;

import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GraphTextLayoutTest {
    private static float clusters(String text) { return UiTextBoundary.boundaries(text).length - 1; }

    @Test void retainedTextInvalidatesTextBoundsZoomAndIncrementalFontGeneration() {
        GraphTextLayout.Cache cache = new GraphTextLayout.Cache();
        int[] measured = {0};
        GraphTextLayout.Measure measure = text -> { measured[0]++; return clusters(text); };
        String first = cache.fit("中文👩🏽‍💻label", 5, 12, 1, 1, measure);
        int initial = measured[0];
        for (int frame = 0; frame < 120; frame++)
            assertSame(first, cache.fit("中文👩🏽‍💻label", 5, 12, 1, 1, measure));
        assertEquals(initial, measured[0]); assertEquals(1, cache.layoutCount());
        cache.fit("changed", 5, 12, 1, 1, measure);
        cache.fit("changed", 6, 12, 1, 1, measure);
        cache.fit("changed", 6, 13, 1, 1, measure);
        cache.fit("changed", 6, 13, 2, 1, measure);
        cache.fit("changed", 6, 13, 2, 2, measure);
        assertEquals(6, cache.layoutCount());
    }

    @Test void fittingDoesNotSplitCjkEmojiFamiliesOrCombiningAccents() {
        String family = "👨‍👩‍👧‍👦";
        assertEquals("中" + family + "…", GraphTextLayout.fit("中" + family + "文é", 3, GraphTextLayoutTest::clusters));
        assertEquals("é…", GraphTextLayout.fit("é中文", 2, GraphTextLayoutTest::clusters));
        assertEquals("🇨🇳…", GraphTextLayout.fit("🇨🇳中文", 2, GraphTextLayoutTest::clusters));
    }

    @Test void normalizesMultilineLabelsAndHidesTextWhenEvenTheEllipsisCannotFit() {
        assertEquals("多行 标签 text", GraphTextLayout.fit("多行\n标签\ttext", 100, GraphTextLayoutTest::clusters));
        assertEquals("", GraphTextLayout.fit("Text", .5f, GraphTextLayoutTest::clusters));
        assertEquals("", GraphTextLayout.fit(null, 100, GraphTextLayoutTest::clusters));
    }

    @Test void fittingLongLabelsUsesLogarithmicMeasurements() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 10000; i++) text.append('字');
        int[] measured = {0};
        String result = GraphTextLayout.fit(text.toString(), 40, value -> { measured[0]++; return clusters(value); });
        assertEquals(40, clusters(result));
        assertTrue(measured[0] <= 18, "Fitting must binary-search rather than remeasure every removed character");
    }
}
