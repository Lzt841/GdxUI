package com.lzt841.gdxui.chart;

import com.badlogic.gdx.utils.Array;
import java.util.IdentityHashMap;

/** Render-thread transition snapshots. Application-owned series are never modified. */
final class ChartAnimation {
    private final Array<State> states = new Array<State>();
    private final IdentityHashMap<ChartSeries, State> bySource = new IdentityHashMap<ChartSeries, State>();
    private final IdentityHashMap<ChartSeries, State> byDisplay = new IdentityHashMap<ChartSeries, State>();
    private final Array<ChartSeries> rendered = new Array<ChartSeries>();
    private ChartType type;
    private boolean active;
    private long syncId;

    Array<ChartSeries> series() { return rendered; }
    boolean isActive() { return active; }
    float opacity(ChartSeries display) {
        State state = byDisplay.get(display);
        return state == null ? (display.isVisible() ? 1 : 0) : state.opacity;
    }
    float sourceOpacity(ChartSeries source) {
        State state = bySource.get(source);
        return state == null ? (source.isVisible() ? 1 : 0) : state.opacity;
    }
    ChartSeries source(ChartSeries display) {
        State state = byDisplay.get(display);
        return state == null ? display : state.source;
    }

    void replay() { states.clear(); bySource.clear(); byDisplay.clear(); rendered.clear(); active = false; }

    boolean advance(Array<ChartSeries> source, ChartType nextType, float delta, float duration, boolean enabled) {
        if (type != nextType) { replay(); type = nextType; }
        long currentSync = ++syncId;
        boolean changed = false;
        for (int i = 0; i < source.size; i++) {
            ChartSeries item = source.get(i);
            State state = bySource.get(item);
            if (state == null) {
                state = new State(item, type);
                states.add(state); bySource.put(item, state); byDisplay.put(state.display, state);
                changed = true;
            } else if (state.revision != item.revision() || state.removed) {
                state.retarget(type, false);
                changed = true;
            }
            state.lastSeen = currentSync;
        }
        for (State state : states) if (state.lastSeen != currentSync && !state.removed) {
            state.retarget(type, true);
            changed = true;
        }
        active = false;
        rendered.clear();
        // Keep source ordering stable; fading removals are drawn last until their
        // exit completes. Their resources disappear at the end of that exit.
        for (int i = states.size - 1; i >= 0; i--) {
            State state = states.get(i);
            changed |= state.advance(delta, duration, enabled);
            if (state.removed && !state.active) {
                states.removeIndex(i); bySource.remove(state.source); byDisplay.remove(state.display);
            } else active |= state.active;
        }
        for (ChartSeries item : source) {
            State state = bySource.get(item);
            if (state != null) rendered.add(state.display);
        }
        for (State state : states) if (state.removed) rendered.add(state.display);
        return changed;
    }

    private static final class State {
        final ChartSeries source, display;
        float[][] from, target, current, finalRows;
        long revision, lastSeen;
        float elapsed, opacity, fromOpacity, targetOpacity;
        boolean active, removed;

        State(ChartSeries source, ChartType type) {
            this.source = source;
            finalRows = copy(source);
            current = baseline(finalRows, type);
            display = new ChartSeries(source.getName(), new float[0]);
            retarget(type, false);
        }

        void retarget(ChartType type, boolean remove) {
            removed = remove;
            revision = source.revision();
            finalRows = remove ? new float[0][] : copy(source);
            boolean visible = !remove && source.isVisible();
            float[][] desired = visible ? finalRows : baseline(remove ? current : finalRows, type);
            int rows = Math.max(current.length, desired.length);
            from = new float[rows][]; target = new float[rows][];
            float[][] next = new float[rows][];
            for (int r = 0; r < rows; r++) {
                int dimensions = Math.max(r < current.length ? current[r].length : 0,
                    r < desired.length ? desired[r].length : 0);
                from[r] = new float[dimensions]; target[r] = new float[dimensions]; next[r] = new float[dimensions];
                for (int d = 0; d < dimensions; d++) {
                    float end = at(desired, r, d);
                    float start = at(current, r, d);
                    if (!ChartMath.finite(start) && !ChartMath.finite(end)) {
                        from[r][d] = target[r][d] = next[r][d] = Float.NaN;
                        continue;
                    }
                    if (!ChartMath.finite(start)) start = initialValue(desired, type, r, d);
                    if (!ChartMath.finite(end)) end = initialValue(current, type, r, d);
                    // Heatmap coordinates and gauge bounds describe structure,
                    // not magnitudes; animating them creates phantom cells/ranges.
                    if (structural(type, d)) start = end;
                    from[r][d] = next[r][d] = start;
                    target[r][d] = end;
                }
            }
            current = next;
            fromOpacity = opacity; targetOpacity = visible ? 1 : 0;
            elapsed = 0; active = true;
            display.name(source.getName()).color(source.getColor());
            display.animationRows(current);
            display.visible(visible || opacity > 0);
        }

        boolean advance(float delta, float duration, boolean enabled) {
            if (!active) return false;
            // act already evaluated this timestamp. draw must still discover
            // model edits immediately, but need not interpolate every sample
            // again when no animation time has elapsed.
            if (enabled && duration > 0 && (!(delta > 0) || !ChartMath.finite(delta))) return false;
            if (!enabled || !(duration > 0)) elapsed = Math.max(0, duration);
            else if (delta > 0 && ChartMath.finite(delta)) elapsed += Math.min(delta, .25f);
            float progress = !enabled || !(duration > 0) ? 1 : Math.min(1, elapsed / duration);
            float inverse = 1 - progress;
            float eased = 1 - inverse * inverse * inverse;
            opacity = interpolate(fromOpacity, targetOpacity, eased);
            for (int r = 0; r < current.length; r++) for (int d = 0; d < current[r].length; d++)
                current[r][d] = interpolate(from[r][d], target[r][d], eased);
            if (progress >= 1) {
                opacity = targetOpacity;
                display.animationRows(finalRows);
                current = finalRows;
                display.visible(!removed && source.isVisible());
                active = false;
            } else display.visible(targetOpacity > 0 || opacity > 0);
            return true;
        }
    }

    static float interpolate(float start, float end, float progress) {
        // Double arithmetic avoids overflow when valid endpoints have opposite signs.
        return (float)((double)start + ((double)end - start) * progress);
    }

    private static float at(float[][] rows, int row, int dimension) {
        return row < rows.length && dimension < rows[row].length ? rows[row][dimension] : Float.NaN;
    }

    private static boolean structural(ChartType type, int dimension) {
        return type == ChartType.HEATMAP && dimension < 2 || type == ChartType.GAUGE && dimension > 0;
    }

    private static float initialValue(float[][] rows, ChartType type, int row, int dimension) {
        if (structural(type, dimension)) return at(rows, row, dimension);
        if (type == ChartType.LINE || type == ChartType.SCATTER) return at(rows, row, dimension);
        if (type == ChartType.CANDLESTICK) return at(rows, row, 0);
        if (type == ChartType.BOXPLOT) return at(rows, row, 2);
        if (type == ChartType.GAUGE && dimension == 0) {
            float min = at(rows, row, 1);
            return ChartMath.finite(min) ? min : 0;
        }
        return 0;
    }

    private static float[][] baseline(float[][] rows, ChartType type) {
        float[][] result = new float[rows.length][];
        for (int r = 0; r < rows.length; r++) {
            result[r] = new float[rows[r].length];
            for (int d = 0; d < rows[r].length; d++)
                result[r][d] = ChartMath.finite(rows[r][d]) ? initialValue(rows, type, r, d) : Float.NaN;
        }
        return result;
    }

    private static float[][] copy(ChartSeries source) {
        float[][] rows = new float[source.size()][];
        for (int r = 0; r < rows.length; r++) {
            rows[r] = new float[source.dimensions(r)];
            for (int d = 0; d < rows[r].length; d++) rows[r][d] = source.value(r, d);
        }
        return rows;
    }
}
