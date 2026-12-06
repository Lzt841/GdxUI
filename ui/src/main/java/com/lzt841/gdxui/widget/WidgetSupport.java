package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.text.UiTextBoundary;

final class WidgetSupport {
    private WidgetSupport() { }

    /** One retained caption per owner; no global retention or lookup allocations. */
    static final class TextFit {
        private String source, result;
        private float size, width;
        private boolean medium;
        private long generation = Long.MIN_VALUE, buildCount;

        String fit(UiContext ui, String text, float size, float width, boolean medium) {
            long current = ui.fonts().textGeneration(text);
            if (generation == current && this.size == size && this.width == width && this.medium == medium
                && (source == text || source != null && source.equals(text))) return result;
            result = ellipsis(ui, text, size, width, medium);
            source = text; this.size = size; this.width = width; this.medium = medium; generation = current;
            buildCount++;
            return result;
        }

        long buildCount() { return buildCount; }
    }

    static float alpha(Actor actor, float parentAlpha) {
        return parentAlpha * actor.getColor().a;
    }

    static String ellipsis(UiContext ui, String text, float size, float width) {
        return ellipsis(ui, text, size, width, false);
    }

    static String ellipsisMedium(UiContext ui, String text, float size, float width) {
        return ellipsis(ui, text, size, width, true);
    }

    private static String ellipsis(UiContext ui, String text, float size, float width, boolean medium) {
        if (width <= 0 || text == null || text.isEmpty()) return "";
        if (textWidth(ui, text, size, medium) <= width) return text;
        String suffix = "...";
        if (textWidth(ui, suffix, size, medium) > width) return "";
        // Compute graphemes once. Repeated previous(text, end) rescans a long
        // label on every removed character, turning narrow cells into a hot path.
        int[] boundaries = UiTextBoundary.boundaries(text);
        int low = 0, high = boundaries.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (textWidth(ui, text.substring(0, boundaries[middle]) + suffix, size, medium) <= width) low = middle;
            else high = middle - 1;
        }
        return text.substring(0, boundaries[low]) + suffix;
    }

    private static float textWidth(UiContext ui, String text, float size, boolean medium) {
        return medium ? ui.fonts().mediumWidth(null, text, size) : ui.fonts().width(null, text, size);
    }

    static boolean changed(Actor actor) {
        return !actor.fire(new ChangeListener.ChangeEvent());
    }
}
