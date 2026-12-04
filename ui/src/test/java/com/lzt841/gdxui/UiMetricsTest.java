package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiMetricsTest {
    @Test void boundsAndIndependentPaddingAndMarginHelpersAreConsistent() {
        UiMetrics metrics = new UiMetrics(null);
        metrics.setUiScale(1.5f);
        metrics.setFontScale(1.25f);
        metrics.setSpacingScale(1.75f);
        metrics.setPaddingScale(0.8f);
        metrics.setMarginScale(1.2f);
        assertEquals(1.5f, metrics.getUiScale());
        assertEquals(1.25f, metrics.getFontScale());
        assertEquals(22.4f, metrics.padding(16), 0.001f);
        assertEquals(33.6f, metrics.margin(16), 0.001f);
        assertEquals(14f, metrics.gap(8));
        metrics.setUiScale(20);
        assertEquals(2.5f, metrics.getUiScale());
    }

    @Test void metricChangesNotifyTheOwningContextToRefreshLayouts() {
        final int[] changes = {0};
        UiMetrics metrics = new UiMetrics(new UiMetrics.Listener() {
            @Override public void uiScaleChanged(float scale) { changes[0]++; }
            @Override public void fontScaleChanged(float scale) { changes[0]++; }
            @Override public void spacingChanged() { changes[0]++; }
        });
        metrics.setPaddingScale(1.25f);
        metrics.setMarginScale(1.25f);
        metrics.setSpacingScale(1.25f);
        assertEquals(3, changes[0]);
    }
}
