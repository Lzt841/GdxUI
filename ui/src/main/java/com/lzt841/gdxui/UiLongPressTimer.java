package com.lzt841.gdxui;

import com.badlogic.gdx.utils.TimeUtils;
import java.util.function.LongSupplier;

/** Tracks a pointer hold independently of an application's capped animation delta. */
public final class UiLongPressTimer {
    private final LongSupplier nanoClock;
    private boolean running;
    private long startedAt;
    private double deltaSeconds, realSeconds;

    public UiLongPressTimer() { this(TimeUtils::nanoTime); }

    /** Supplies monotonic nanoseconds; useful for deterministic interaction tests. */
    public UiLongPressTimer(LongSupplier nanoClock) {
        if (nanoClock == null) throw new IllegalArgumentException("A monotonic clock is required");
        this.nanoClock = nanoClock;
    }

    public void start() {
        startedAt = nanoClock.getAsLong();
        deltaSeconds = realSeconds = 0;
        running = true;
    }

    public void reset() {
        running = false;
        deltaSeconds = realSeconds = 0;
    }

    /**
     * Uses the greater of real elapsed time and simulated Stage time. Invalid
     * deltas and clock rollback samples cannot advance the hold.
     */
    public boolean hasElapsed(float delta, float delaySeconds) {
        if (!running || !Float.isFinite(delaySeconds) || delaySeconds < 0) return false;
        if (Float.isFinite(delta) && delta > 0) deltaSeconds += delta;
        long elapsedNanos = nanoClock.getAsLong() - startedAt;
        if (elapsedNanos >= 0) realSeconds = Math.max(realSeconds, elapsedNanos / 1_000_000_000d);
        return Math.max(realSeconds, deltaSeconds) >= delaySeconds;
    }
}
