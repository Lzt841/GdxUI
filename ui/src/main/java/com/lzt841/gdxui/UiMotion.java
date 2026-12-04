package com.lzt841.gdxui;

/** Shared time-based easing for short UI state transitions. */
public final class UiMotion {
    public static final float QUICK = .12f;
    public static final float STANDARD = .18f;
    public static final float EMPHASIZED = .24f;

    private UiMotion() { }

    /**
     * Exponentially approaches a target with frame-rate-independent timing.
     * The duration is the approximate time to settle within two percent.
     */
    public static float approach(float value, float target, float delta,
                                 float duration, boolean reducedMotion) {
        if (reducedMotion || value == target) return target;
        if (!(delta > 0) || Float.isNaN(delta)) return value;
        if (!(duration > 0) || Float.isNaN(duration) || Float.isInfinite(duration)) return target;
        float boundedDelta = Math.min(delta, .25f);
        float factor = 1f - (float)Math.exp(-4f * boundedDelta / duration);
        float next = value + (target - value) * factor;
        return Math.abs(target - next) < .001f ? target : next;
    }
}
