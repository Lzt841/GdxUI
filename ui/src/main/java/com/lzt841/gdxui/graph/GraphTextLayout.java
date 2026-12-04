package com.lzt841.gdxui.graph;

import com.lzt841.gdxui.text.UiTextBoundary;

/** Grapheme-safe single-line fitting for bounded diagram shapes. */
final class GraphTextLayout {
    interface Measure { float width(String text); }
    private GraphTextLayout() { }

    /** Per-label fit, invalidated by text, geometry, zoom, font scale or incremental glyph metrics. */
    static final class Cache {
        private String source, result;
        private float width, size, zoom;
        private long generation, layoutCount;
        String fit(String text, float available, float textSize, float scale, long fontGeneration, Measure measure) {
            text = text == null ? "" : text;
            if (text.equals(source) && width == available && size == textSize && zoom == scale && generation == fontGeneration)
                return result;
            source = text; width = available; size = textSize; zoom = scale; generation = fontGeneration;
            result = GraphTextLayout.fit(text, available, measure); layoutCount++;
            return result;
        }
        long layoutCount() { return layoutCount; }
    }

    static String fit(String source, float width, Measure measure) {
        if (source == null || source.isEmpty() || !(width > 0)) return "";
        String text = source.indexOf('\n') < 0 && source.indexOf('\r') < 0 && source.indexOf('\t') < 0 ? source
            : source.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
        if (measure.width(text) <= width) return text;
        String suffix = "…";
        if (measure.width(suffix) > width) return "";
        int[] boundaries = UiTextBoundary.boundaries(text);
        int low = 0, high = boundaries.length - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (measure.width(text.substring(0, boundaries[mid]) + suffix) <= width) low = mid;
            else high = mid - 1;
        }
        return text.substring(0, boundaries[low]) + suffix;
    }
}
