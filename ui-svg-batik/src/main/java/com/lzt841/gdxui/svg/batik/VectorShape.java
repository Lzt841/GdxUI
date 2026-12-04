package com.lzt841.gdxui.svg.batik;

import com.badlogic.gdx.utils.FloatArray;
import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;

/** Document-space path with scale-sensitive, cached fan geometry for stencil filling. */
final class VectorShape {
    final Shape shape;
    final VectorPaint paint;
    final float alpha;
    final Rectangle2D bounds;
    final int winding;
    private float previousFlatness = -1;
    private float[] triangles;
    private Object meshKey;

    VectorShape(Shape shape, VectorPaint paint, float alpha) {
        this.shape = shape;
        this.paint = paint;
        this.alpha = alpha;
        bounds = shape.getBounds2D();
        winding = shape.getPathIterator(null).getWindingRule();
    }

    /** Keep a leaf's GPU slot; keep tessellation only when its path is identical. */
    void reuseGeometry(VectorShape previous) {
        if (previous == null) return;
        meshKey = previous.meshKey;
        if (previous.triangles == null || winding != previous.winding
            || !bounds.equals(previous.bounds) || !samePath(shape, previous.shape)) return;
        previousFlatness = previous.previousFlatness;
        triangles = previous.triangles;
    }

    Object meshKey() {
        if (meshKey == null) meshKey = new Object();
        return meshKey;
    }

    private static boolean samePath(Shape first, Shape second) {
        PathIterator a = first.getPathIterator(null), b = second.getPathIterator(null);
        double[] firstPoint = new double[6], secondPoint = new double[6];
        while (!a.isDone() && !b.isDone()) {
            int kind = a.currentSegment(firstPoint);
            if (kind != b.currentSegment(secondPoint)) return false;
            int coordinates = kind == PathIterator.SEG_CUBICTO ? 6 : kind == PathIterator.SEG_QUADTO ? 4
                : kind == PathIterator.SEG_CLOSE ? 0 : 2;
            for (int i = 0; i < coordinates; i++) if (firstPoint[i] != secondPoint[i]) return false;
            a.next(); b.next();
        }
        return a.isDone() && b.isDone();
    }

    float[] triangles(float flatness) {
        // Bucket tolerances downwards so smooth zoom never retessellates on
        // every fractional frame. Finer cached geometry remains valid when
        // zooming out; it must not be discarded for a coarser tolerance.
        flatness = (float)Math.pow(1.25, Math.floor(Math.log(Math.max(.0001f, flatness)) / Math.log(1.25)));
        if (triangles != null && flatness >= previousFlatness) return triangles;
        FloatArray result = new FloatArray();
        FloatArray contour = new FloatArray();
        double[] point = new double[6];
        PathIterator path = shape.getPathIterator(null, Math.max(.0001, flatness));
        while (!path.isDone()) {
            int kind = path.currentSegment(point);
            if (kind == PathIterator.SEG_MOVETO) {
                appendFan(contour, result); contour.clear();
                contour.add((float)point[0], (float)point[1]);
            } else if (kind == PathIterator.SEG_LINETO) contour.add((float)point[0], (float)point[1]);
            else if (kind == PathIterator.SEG_CLOSE) { appendFan(contour, result); contour.clear(); }
            path.next();
        }
        appendFan(contour, result);
        previousFlatness = flatness;
        triangles = result.toArray();
        return triangles;
    }

    private static void appendFan(FloatArray contour, FloatArray result) {
        for (int i = 2; i + 3 < contour.size; i += 2) {
            result.add(contour.get(0), contour.get(1));
            result.add(contour.get(i), contour.get(i + 1));
            result.add(contour.get(i + 2), contour.get(i + 3));
        }
    }
}
