package com.lzt841.gdxui.chart;

/** Retains fitted Cartesian tick labels independently of per-frame chart geometry. */
final class ChartAxisLabels {
    interface NumberText { String text(float value); }
    interface CategoryText { String text(int index); }

    private final ChartView.TextMeasure measure;
    private final NumberText numbers;
    private final CategoryText categories;
    private float minimum = Float.NaN, maximum = Float.NaN, step = Float.NaN, numberWidth = Float.NaN;
    private float categoryWidth = Float.NaN;
    private int categoryCount = -1;
    private long numberContext = Long.MIN_VALUE, categoryContext = Long.MIN_VALUE;
    private long categoryRevision = Long.MIN_VALUE, layoutCount;
    private String[] numberLabels = new String[0], categoryLabels = new String[0];
    private float[] numberWidths = new float[0], categoryStarts = new float[0];
    private int[] ticks = new int[0];

    ChartAxisLabels(ChartView.TextMeasure measure, NumberText numbers, CategoryText categories) {
        this.measure = measure;
        this.numbers = numbers;
        this.categories = categories;
    }

    void numbers(ChartMath.Range range, float width, long context) {
        if (range.min == minimum && range.max == maximum && range.step == step
            && width == numberWidth && context == numberContext) return;
        minimum = range.min; maximum = range.max; step = range.step;
        numberWidth = width; numberContext = context;
        int intervals = (int)Math.max(1, Math.min(20, Math.round(((double)range.max - range.min) / range.step)));
        if (numberLabels.length != intervals + 1) {
            numberLabels = new String[intervals + 1];
            numberWidths = new float[intervals + 1];
        }
        for (int i = 0; i <= intervals; i++) {
            String label = ChartView.fitText(numbers.text(ChartAnimation.interpolate(range.min, range.max,
                i / (float)intervals)), width, measure);
            numberLabels[i] = label;
            numberWidths[i] = measure.width(label);
        }
        layoutCount++;
    }

    void categories(int count, float width, long revision, long context) {
        if (count == categoryCount && width == categoryWidth && revision == categoryRevision
            && context == categoryContext) return;
        categoryCount = count; categoryWidth = width; categoryRevision = revision; categoryContext = context;
        ticks = ChartView.axisTickIndices(count, width, 64);
        categoryLabels = new String[ticks.length];
        categoryStarts = new float[ticks.length];
        for (int i = 0; i < ticks.length; i++) {
            ChartView.LabelSlot slot = ChartView.categoryLabelSlot(ticks, i, count, width, 8);
            String label = ChartView.fitText(categories.text(ticks[i]), slot.width, measure);
            float labelWidth = measure.width(label);
            categoryLabels[i] = label;
            categoryStarts[i] = ChartView.boundedStart(ChartMath.categoryCenter(ticks[i], count, width)
                - labelWidth * .5f, labelWidth, slot.start, slot.width);
        }
        layoutCount++;
    }

    int numberCount() { return numberLabels.length; }
    String numberLabel(int index) { return numberLabels[index]; }
    float numberWidth(int index) { return numberWidths[index]; }
    int categoryCount() { return categoryLabels.length; }
    String categoryLabel(int index) { return categoryLabels[index]; }
    float categoryStart(int index) { return categoryStarts[index]; }
    long layoutCount() { return layoutCount; }
}
