package com.lzt841.gdxui;

import com.badlogic.gdx.math.MathUtils;
import com.lzt841.gdxui.text.UiTextBoundary;

/** Shared geometry for custom text fields, text areas and document/code editors. */
public final class UiTextHandleStyle {
    public static final int START = 1, END = 2, INSERTION = 3;
    public static final float DIAMETER = 18, PRESSED_DIAMETER = 20, HIT_RADIUS = 24;

    private UiTextHandleStyle() { }

    public static float knobX(float markerX, int handle) {
        return markerX + (handle == START ? -DIAMETER * .5f : handle == END ? DIAMETER * .5f : 0);
    }

    public static float knobY(float markerY) { return markerY - DIAMETER * .5f; }

    /** Expanded target is biased below text, so ordinary taps on the line keep working. */
    public static boolean hit(float x, float y, float markerX, float markerY, int handle) {
        float dx = x - knobX(markerX, handle), dy = y - (markerY + 4 - HIT_RADIUS);
        return dx * dx + dy * dy <= HIT_RADIUS * HIT_RADIUS;
    }

    public static float distanceSquared(float x, float y, float markerX, float markerY, int handle) {
        float dx = x - knobX(markerX, handle), dy = y - knobY(markerY);
        return dx * dx + dy * dy;
    }

    /** Handle crossing keeps a nonempty complete grapheme on the active side. */
    public static int nonEmptyEndpoint(String text, int hit, int fixed, int side) {
        if (hit != fixed) return hit;
        int previous = UiTextBoundary.previous(text, fixed), next = UiTextBoundary.next(text, fixed);
        return side == START ? previous != fixed ? previous : next : next != fixed ? next : previous;
    }

    /** Stage units per second; edge selection advances even with a stationary finger. */
    public static float edgeVelocity(float position, float minimum, float maximum, float band, float speed) {
        if (maximum <= minimum || band <= 0) return 0;
        band = Math.min(band, (maximum - minimum) * .25f);
        float amount = position < minimum + band ? (position - minimum - band) / band
            : position > maximum - band ? (position - maximum + band) / band : 0;
        return MathUtils.clamp(amount, -2, 2) * speed * .5f;
    }
}
