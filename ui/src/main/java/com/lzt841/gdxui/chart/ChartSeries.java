package com.lzt841.gdxui.chart;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.Gdx;

/** Revisioned chart data. A row is a tuple; its meaning is defined by the chart type. */
public final class ChartSeries {
    private String name;
    private float[][] rows;
    private Color color;
    private boolean visible = true;
    private long revision;

    public ChartSeries(String name, float... values) {
        this.name = name == null ? "" : name;
        setValues(values);
    }

    public ChartSeries(String name, float[][] rows) {
        this.name = name == null ? "" : name;
        setRows(rows);
    }

    public String getName() { return name; }
    public ChartSeries name(String name) { this.name = name == null ? "" : name; changed(); return this; }
    public boolean isVisible() { return visible; }
    public ChartSeries visible(boolean visible) { if (this.visible != visible) { this.visible = visible; changed(); } return this; }
    public Color getColor() { return color; }
    public ChartSeries color(Color color) { this.color = color == null ? null : new Color(color); changed(); return this; }
    public int size() { return rows.length; }
    public int dimensions(int index) { return rows[index].length; }
    public float value(int index) { return rows[index].length == 0 ? Float.NaN : rows[index][0]; }
    public float value(int index, int dimension) {
        return dimension < 0 || dimension >= rows[index].length ? Float.NaN : rows[index][dimension];
    }
    public long revision() { return revision; }

    /** Internal, allocation-free publication of animation-owned frame data. */
    void animationRows(float[][] rows) { this.rows = rows; }

    public ChartSeries setValues(float... values) {
        rows = new float[values == null ? 0 : values.length][];
        for (int i = 0; i < rows.length; i++) rows[i] = new float[] { values[i] };
        changed();
        return this;
    }

    public ChartSeries setRows(float[][] values) {
        rows = new float[values == null ? 0 : values.length][];
        for (int i = 0; i < rows.length; i++) rows[i] = values[i] == null ? new float[0] : values[i].clone();
        changed();
        return this;
    }

    /** Updates one value without rebuilding application data structures. Call from the render thread. */
    public ChartSeries setValue(int index, int dimension, float value) {
        rows[index][dimension] = value;
        changed();
        return this;
    }

    private void changed() {
        revision++;
        if (Gdx.graphics != null) Gdx.graphics.requestRendering();
    }
}
