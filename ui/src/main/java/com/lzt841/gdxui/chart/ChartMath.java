package com.lzt841.gdxui.chart;

/** Stable numeric helpers shared by chart layouts. Does not require an OpenGL context. */
public final class ChartMath {
    private ChartMath() { }

    public static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }

    /** Heatmap tuples store zero-based column, row and value; malformed cells are ignored. */
    public static boolean validHeatmapCell(float column, float row, float value) {
        return finite(column) && finite(row) && finite(value) && column >= 0 && row >= 0
            && column < Integer.MAX_VALUE && row < Integer.MAX_VALUE;
    }

    public static float map(float value, float low, float high, float start, float extent) {
        if (!finite(value) || !finite(low) || !finite(high) || high <= low) return start;
        // Do the subtraction in double precision. Two perfectly valid float
        // endpoints can have a span larger than Float.MAX_VALUE, which used
        // to turn otherwise ordinary chart coordinates into NaN/Infinity.
        double ratio = ((double)value - low) / ((double)high - low);
        return (float)(start + ratio * extent);
    }

    /** Center of a category's equally sized band, leaving half a band at each plot edge. */
    public static float categoryCenter(int index, int count, float width) {
        if (count <= 0 || width <= 0) return 0;
        if (index < 0 || index >= count) throw new IndexOutOfBoundsException("Category index out of range");
        return (index + .5f) * width / count;
    }

    /** Nearest category band for a plot-local coordinate. Values outside are clamped. */
    public static int categoryAt(float localX, int count, float width) {
        if (count <= 0 || width <= 0 || !finite(localX)) return -1;
        return Math.max(0, Math.min(count - 1, (int)Math.floor(localX / width * count)));
    }

    public static Range range(float min, float max, boolean includeZero, int targetTicks) {
        if (!finite(min) || !finite(max)) { min = 0; max = 1; }
        if (min > max) { float swap = min; min = max; max = swap; }
        if (includeZero) { min = Math.min(0, min); max = Math.max(0, max); }
        double low = min, high = max;
        if (min == max) {
            double padding = min == 0 ? 1 : Math.max(.001, Math.abs((double)min) * .1);
            low -= padding; high += padding;
        }
        double step = nice((high - low) / Math.max(2, targetTicks));
        low = Math.floor(low / step) * step;
        high = Math.ceil(high / step) * step;

        // The public chart data and Range API use floats, so keep rounded
        // endpoints representable while ensuring rounding never excludes a
        // supplied value. A span may exceed float range even though each
        // endpoint is valid; Range.normalize handles that span in double.
        float rangeMin = toFiniteFloat(low);
        float rangeMax = toFiniteFloat(high);
        if (rangeMin > min) rangeMin = Math.nextAfter(rangeMin, Double.NEGATIVE_INFINITY);
        if (rangeMax < max) rangeMax = Math.nextAfter(rangeMax, Double.POSITIVE_INFINITY);
        if (!(rangeMax > rangeMin)) {
            rangeMin = min == -Float.MAX_VALUE ? min : Math.nextAfter(min, Double.NEGATIVE_INFINITY);
            rangeMax = max == Float.MAX_VALUE ? max : Math.nextAfter(max, Double.POSITIVE_INFINITY);
        }
        float floatStep = toFiniteFloat(step);
        if (rangeMax <= rangeMin || !(floatStep > 0)) return new Range(0, 1, .2f);
        return new Range(rangeMin, rangeMax, floatStep);
    }

    private static float toFiniteFloat(double value) {
        if (Double.isNaN(value)) return 0;
        if (value >= Float.MAX_VALUE) return Float.MAX_VALUE;
        if (value <= -Float.MAX_VALUE) return -Float.MAX_VALUE;
        float result = (float)value;
        // Very small positive tick steps can underflow when converted. Keep
        // the returned step useful to render code that divides by it.
        return result == 0 && value > 0 ? Float.MIN_VALUE : result;
    }

    /** Calculates a numeric axis range from one tuple dimension of visible series. */
    public static Range dimensionRange(Iterable<ChartSeries> series, int dimension,
                                       boolean includeZero, int targetTicks) {
        if (dimension < 0) throw new IllegalArgumentException("Dimension must be non-negative");
        float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        for (ChartSeries item : series) {
            if (!item.isVisible()) continue;
            for (int i = 0; i < item.size(); i++) {
                float value = item.value(i, dimension);
                if (finite(value)) { min = Math.min(min, value); max = Math.max(max, value); }
            }
        }
        return range(min, max, includeZero, targetTicks);
    }

    private static double nice(double raw) {
        if (Double.isNaN(raw) || Double.isInfinite(raw) || raw <= 0) return 1;
        double power = Math.pow(10, Math.floor(Math.log10(raw)));
        double fraction = raw / power;
        double factor = fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 5 ? 5 : 10;
        return factor * power;
    }

    public static float positiveTotal(ChartSeries series) {
        double sum = positiveTotalDouble(series);
        return sum >= Float.MAX_VALUE ? Float.MAX_VALUE : (float)sum;
    }

    /** Sum of positive values without overflowing the float chart-data domain. */
    public static double positiveTotalDouble(ChartSeries series) {
        double sum = 0;
        for (int i = 0; i < series.size(); i++) {
            float value = series.value(i);
            if (finite(value) && value > 0) sum += value;
        }
        return sum;
    }

    /**
     * Finds the pie slice at a clockwise angle measured from twelve o'clock.
     * The angle convention matches ChartView's sector drawing (90 degrees in
     * the usual Cartesian convention is the top of the chart).
     */
    public static int pieSliceAt(ChartSeries series, float clockwiseDegreesFromTop) {
        if (series == null || !finite(clockwiseDegreesFromTop)) return -1;
        double total = positiveTotalDouble(series);
        if (Double.isNaN(total) || Double.isInfinite(total) || total <= 0) return -1;
        float angle = clockwiseDegreesFromTop % 360f;
        if (angle < 0) angle += 360f;
        float cursor = 0;
        for (int i = 0; i < series.size(); i++) {
            float value = series.value(i);
            if (!finite(value) || value <= 0) continue;
            float end = cursor + (float)(value / total * 360d);
            if (angle >= cursor && (angle < end || end >= 360f && angle <= 360f)) return i;
            cursor = end;
        }
        return -1;
    }

    /** A stacked chart accumulates negative and positive values independently. */
    public static Range stackedRange(Iterable<ChartSeries> series, int from, int to) {
        double min = 0, max = 0;
        for (int i = from; i < to; i++) {
            double positive = 0, negative = 0;
            for (ChartSeries item : series) {
                if (!item.isVisible() || i >= item.size()) continue;
                float value = item.value(i);
                if (!finite(value)) continue;
                if (value >= 0) positive += value; else negative += value;
            }
            min = Math.min(min, negative); max = Math.max(max, positive);
        }
        return range(toFiniteFloat(min), toFiniteFloat(max), true, 5);
    }

    public static final class Range {
        public final float min, max, step;
        public Range(float min, float max, float step) { this.min = min; this.max = max; this.step = step; }
        public float normalize(float value) {
            return max <= min ? 0 : (float)(((double)value - min) / ((double)max - min));
        }
    }
}
