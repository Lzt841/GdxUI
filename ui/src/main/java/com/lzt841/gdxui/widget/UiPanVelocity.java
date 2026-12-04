package com.lzt841.gdxui.widget;

/** Recent pointer history, independent of render rate and platform input sampling rate. */
final class UiPanVelocity {
    private static final long WINDOW_NANOS = 120_000_000L;
    private static final long IDLE_NANOS = 90_000_000L;
    private final long[] times = new long[32];
    private final float[] xs = new float[32], ys = new float[32];
    private int count;
    private float x, y;
    private long lastMovement;

    void reset(long now) {
        count = 1; x = y = 0; times[0] = lastMovement = now; xs[0] = ys[0] = 0;
    }

    void add(float dx, float dy, long now) {
        if (count == 0) reset(now);
        now = Math.max(now, times[count - 1]);
        x += dx; y += dy;
        if (dx != 0 || dy != 0) lastMovement = now;
        if (now == times[count - 1]) { xs[count - 1] = x; ys[count - 1] = y; return; }
        while (count > 1 && (count == times.length || times[1] < now - WINDOW_NANOS)) {
            System.arraycopy(times, 1, times, 0, count - 1);
            System.arraycopy(xs, 1, xs, 0, count - 1);
            System.arraycopy(ys, 1, ys, 0, count - 1);
            count--;
        }
        times[count] = now; xs[count] = x; ys[count] = y; count++;
    }

    float velocity(boolean horizontal, long now) {
        if (count < 2 || now - lastMovement >= IDLE_NANOS) return 0;
        int first = 0;
        while (first < count - 1 && times[first] < now - WINDOW_NANOS) first++;
        if (times[count - 1] - times[first] < 8_000_000L) return 0;
        // Least-squares over a short history rejects a noisy final sample.
        double sumT = 0, sumP = 0, sumTT = 0, sumTP = 0;
        int samples = count - first;
        for (int i = first; i < count; i++) {
            double t = (times[i] - times[first]) * 1e-9;
            double p = horizontal ? xs[i] : ys[i];
            sumT += t; sumP += p; sumTT += t * t; sumTP += t * p;
        }
        double denominator = samples * sumTT - sumT * sumT;
        float result = denominator <= 1e-12 ? 0 : (float)((samples * sumTP - sumT * sumP) / denominator);
        return Math.abs(result) < 40 ? 0 : Math.max(-6000, Math.min(6000, result));
    }
}
