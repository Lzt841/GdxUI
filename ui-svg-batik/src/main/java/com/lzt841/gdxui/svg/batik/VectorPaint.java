package com.lzt841.gdxui.svg.batik;

import com.badlogic.gdx.math.Matrix3;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Paint;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.util.Arrays;

/** Solid paint or analytic GPU gradient coordinates with a reusable color-stop ramp. */
final class VectorPaint {
    int mode, cycle;
    float x0, y0, x1, y1, radius;
    int solid = 0xFFFFFFFF;
    final Matrix3 inverse = new Matrix3();
    Ramp ramp;

    static VectorPaint of(Paint source, AffineTransform world) {
        VectorPaint result = new VectorPaint();
        if (source instanceof Color) { result.solid = ((Color)source).getRGB(); return result; }
        AffineTransform paintTransform = new AffineTransform(world);
        if (source instanceof org.apache.batik.ext.awt.MultipleGradientPaint) {
            org.apache.batik.ext.awt.MultipleGradientPaint paint = (org.apache.batik.ext.awt.MultipleGradientPaint)source;
            paintTransform.concatenate(paint.getTransform());
            result.cycle = paint.getCycleMethod() == org.apache.batik.ext.awt.MultipleGradientPaint.REPEAT ? 1
                : paint.getCycleMethod() == org.apache.batik.ext.awt.MultipleGradientPaint.REFLECT ? 2 : 0;
            result.ramp = new Ramp(paint.getFractions(), paint.getColors(), paint.getColorSpace() == org.apache.batik.ext.awt.MultipleGradientPaint.LINEAR_RGB);
            if (paint instanceof org.apache.batik.ext.awt.LinearGradientPaint) {
                org.apache.batik.ext.awt.LinearGradientPaint linear = (org.apache.batik.ext.awt.LinearGradientPaint)paint;
                result.linear(linear.getStartPoint(), linear.getEndPoint());
            } else if (paint instanceof org.apache.batik.ext.awt.RadialGradientPaint) {
                org.apache.batik.ext.awt.RadialGradientPaint radial = (org.apache.batik.ext.awt.RadialGradientPaint)paint;
                result.radial(radial.getCenterPoint(), radial.getFocusPoint(), radial.getRadius());
            } else throw VectorGraphicsRecorder.unsupported(source.getClass().getSimpleName());
        } else if (source instanceof java.awt.MultipleGradientPaint) {
            java.awt.MultipleGradientPaint paint = (java.awt.MultipleGradientPaint)source;
            paintTransform.concatenate(paint.getTransform());
            result.cycle = paint.getCycleMethod() == java.awt.MultipleGradientPaint.CycleMethod.REPEAT ? 1
                : paint.getCycleMethod() == java.awt.MultipleGradientPaint.CycleMethod.REFLECT ? 2 : 0;
            result.ramp = new Ramp(paint.getFractions(), paint.getColors(), paint.getColorSpace() == java.awt.MultipleGradientPaint.ColorSpaceType.LINEAR_RGB);
            if (paint instanceof java.awt.LinearGradientPaint) {
                java.awt.LinearGradientPaint linear = (java.awt.LinearGradientPaint)paint;
                result.linear(linear.getStartPoint(), linear.getEndPoint());
            } else if (paint instanceof java.awt.RadialGradientPaint) {
                java.awt.RadialGradientPaint radial = (java.awt.RadialGradientPaint)paint;
                result.radial(radial.getCenterPoint(), radial.getFocusPoint(), radial.getRadius());
            } else throw VectorGraphicsRecorder.unsupported(source.getClass().getSimpleName());
        } else if (source instanceof GradientPaint) {
            GradientPaint paint = (GradientPaint)source;
            result.linear(paint.getPoint1(), paint.getPoint2());
            result.cycle = paint.isCyclic() ? 2 : 0;
            result.ramp = new Ramp(new float[] {0, 1}, new Color[] {paint.getColor1(), paint.getColor2()}, false);
        } else throw VectorGraphicsRecorder.unsupported("paint " + source.getClass().getSimpleName());
        try {
            double[] matrix = new double[6];
            paintTransform.createInverse().getMatrix(matrix);
            result.inverse.set(new float[] {(float)matrix[0], (float)matrix[1], 0,
                (float)matrix[2], (float)matrix[3], 0, (float)matrix[4], (float)matrix[5], 1});
        } catch (NoninvertibleTransformException exception) { result.mode = 0; result.solid = 0; }
        return result;
    }
    private void linear(Point2D start, Point2D end) {
        mode = 1; x0 = (float)start.getX(); y0 = (float)start.getY(); x1 = (float)end.getX(); y1 = (float)end.getY();
    }
    private void radial(Point2D center, Point2D focus, float radius) {
        mode = 2; x0 = (float)center.getX(); y0 = (float)center.getY(); x1 = (float)focus.getX(); y1 = (float)focus.getY(); this.radius = radius;
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length >= radius && length > 0) {
            x1 = x0 + (x1 - x0) * radius * .999f / (float)length;
            y1 = y0 + (y1 - y0) * radius * .999f / (float)length;
        }
    }

    static final class Ramp {
        final float[] fractions;
        final int[] colors;
        final boolean linearRgb;
        Ramp(float[] fractions, Color[] colors, boolean linearRgb) {
            this.fractions = fractions.clone(); this.colors = new int[colors.length]; this.linearRgb = linearRgb;
            for (int i = 0; i < colors.length; i++) this.colors[i] = colors[i].getRGB();
        }
        int sample(float t) {
            if (t <= fractions[0]) return rgba(colors[0]);
            int last = fractions.length - 1;
            if (t >= fractions[last]) return rgba(colors[last]);
            int i = 0; while (i + 1 < last && t > fractions[i + 1]) i++;
            float denominator = fractions[i + 1] - fractions[i];
            float f = denominator == 0 ? 1 : (t - fractions[i]) / denominator;
            int a = colors[i], b = colors[i + 1];
            int r = channel((a >> 16) & 255, (b >> 16) & 255, f, linearRgb);
            int g = channel((a >> 8) & 255, (b >> 8) & 255, f, linearRgb);
            int blue = channel(a & 255, b & 255, f, linearRgb);
            int alpha = channel((a >>> 24), (b >>> 24), f, false);
            return (r << 24) | (g << 16) | (blue << 8) | alpha;
        }
        private static int rgba(int argb) { return (argb << 8) | (argb >>> 24); }
        private static int channel(int a, int b, float f, boolean linear) {
            if (!linear) return Math.round(a + (b - a) * f);
            double ca = a / 255.0, cb = b / 255.0;
            ca = ca <= .04045 ? ca / 12.92 : Math.pow((ca + .055) / 1.055, 2.4);
            cb = cb <= .04045 ? cb / 12.92 : Math.pow((cb + .055) / 1.055, 2.4);
            double c = ca + (cb - ca) * f;
            c = c <= .0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1.0 / 2.4) - .055;
            return (int)Math.round(c * 255);
        }
        @Override public int hashCode() { return 31 * (31 * Arrays.hashCode(fractions) + Arrays.hashCode(colors)) + (linearRgb ? 1 : 0); }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Ramp)) return false;
            Ramp ramp = (Ramp)other;
            return linearRgb == ramp.linearRgb && Arrays.equals(fractions, ramp.fractions) && Arrays.equals(colors, ramp.colors);
        }
    }
}
