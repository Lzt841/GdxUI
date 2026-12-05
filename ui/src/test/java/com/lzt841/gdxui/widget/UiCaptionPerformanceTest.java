package com.lzt841.gdxui.widget;

import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCaptionPerformanceTest {
    @Test void clippedCaptionsRetainTheirActualResultUntilInputsChange() {
        UiContext ui = NoGlUiContext.create();
        WidgetSupport.TextFit cache = new WidgetSupport.TextFit();
        String caption = "A long action caption that cannot fit";
        String first = cache.fit(ui, caption, 14, 80, true);
        assertTrue(first.endsWith("..."));
        for (int i = 0; i < 240; i++) assertSame(first, cache.fit(ui, caption, 14, 80, true));
        assertEquals(1, cache.buildCount());
        assertEquals(WidgetSupport.ellipsisMedium(ui, caption, 14, 120), cache.fit(ui, caption, 14, 120, true));
        assertEquals(2, cache.buildCount());
        ui.fonts().setScaleMultiplier(1.5f);
        assertEquals(WidgetSupport.ellipsisMedium(ui, caption, 14, 120), cache.fit(ui, caption, 14, 120, true));
        assertEquals(3, cache.buildCount());
        cache.fit(ui, caption, 14, 120, false);
        cache.fit(ui, "Other caption", 14, 120, false);
        cache.fit(ui, "Other caption", 18, 120, false);
        assertEquals(6, cache.buildCount());
    }

    @Test void emptyAndVeryNarrowCaptionsMatchUncachedBehavior() {
        UiContext ui = NoGlUiContext.create();
        WidgetSupport.TextFit cache = new WidgetSupport.TextFit();
        for (String text : new String[]{null, "", "A", "\ud83d\udc69\u200d\ud83d\udcbb caption"}) {
            for (float width : new float[]{0, 1, 24, 70, 400}) {
                assertEquals(WidgetSupport.ellipsis(ui, text, 14, width), cache.fit(ui, text, 14, width, false));
                assertEquals(WidgetSupport.ellipsisMedium(ui, text, 14, width), cache.fit(ui, text, 14, width, true));
            }
        }
    }

    @Test void largeSelectMeasuresAllOptionsOnlyOncePerFontGeneration() {
        UiContext ui = NoGlUiContext.create();
        String[] items = new String[2000];
        for (int i = 0; i < items.length; i++) items[i] = "Option " + i;
        items[1999] = "The longest option is deliberately at the end of a large collection";
        UiSelect select = new UiSelect(ui, items);
        float original = select.getPrefWidth();
        long builds = select.preferredWidthBuildCount();
        for (int i = 0; i < 240; i++) assertEquals(original, select.getPrefWidth());
        assertEquals(builds, select.preferredWidthBuildCount());
        select.setSelected(items[1999]);
        assertEquals(original, select.getPrefWidth());
        assertEquals(builds, select.preferredWidthBuildCount());
        ui.fonts().setScaleMultiplier(1.5f);
        assertTrue(select.getPrefWidth() > original);
        assertEquals(builds + 1, select.preferredWidthBuildCount());
    }
}
