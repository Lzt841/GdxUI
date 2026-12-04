package com.lzt841.gdxui.svg.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import java.util.ArrayList;
import java.util.List;

/** Records AndroidSVG's direct Canvas calls, without native Picture replay. */
@SuppressWarnings("deprecation")
final class AndroidSvgCanvas extends Canvas {
    final List<AndroidVectorShape> shapes = new ArrayList<>();
    private final float width, height;
    private final ArrayList<State> stack = new ArrayList<>();
    private State state;
    private int sampledPaintPixels;

    AndroidSvgCanvas(float width, float height) {
        this.width = width; this.height = height;
        state = new State();
        state.clip.addRect(0, 0, width, height, Path.Direction.CW);
    }
    private static final class State {
        final Matrix matrix = new Matrix();
        final Path clip = new Path();
        State() { }
        State(State previous) { matrix.set(previous.matrix); clip.set(previous.clip); }
    }
    @Override public int getWidth() { return (int)Math.ceil(width); }
    @Override public int getHeight() { return (int)Math.ceil(height); }
    @Override public int save() { int count = getSaveCount(); stack.add(state); state = new State(state); return count; }
    @Override public int getSaveCount() { return stack.size() + 1; }
    @Override public void restore() {
        if (stack.isEmpty()) throw new IllegalStateException("Unbalanced SVG canvas restore");
        state = stack.remove(stack.size() - 1);
    }
    @Override public void restoreToCount(int count) {
        if (count < 1 || count > getSaveCount()) throw new IllegalArgumentException("Invalid SVG canvas save count");
        while (getSaveCount() > count) restore();
    }
    @Override public void translate(float x, float y) { state.matrix.preTranslate(x, y); }
    @Override public void scale(float x, float y) { state.matrix.preScale(x, y); }
    @Override public void rotate(float degrees) { state.matrix.preRotate(degrees); }
    @Override public void skew(float x, float y) { state.matrix.preSkew(x, y); }
    @Override public void concat(Matrix matrix) { if (matrix != null) state.matrix.preConcat(matrix); }
    @Override public void setMatrix(Matrix matrix) { if (matrix == null) state.matrix.reset(); else state.matrix.set(matrix); }
    @Override public void getMatrix(Matrix target) { target.set(state.matrix); }
    @Override public boolean getClipBounds(Rect target) {
        RectF box = new RectF(); state.clip.computeBounds(box, true);
        Matrix inverse = new Matrix();
        if (state.matrix.invert(inverse)) inverse.mapRect(box);
        box.roundOut(target); return !target.isEmpty();
    }
    @Override public boolean clipPath(Path path) { return clipPath(path, Region.Op.INTERSECT); }
    @Override public boolean clipPath(Path path, Region.Op op) {
        Path transformed = new Path(); path.transform(state.matrix, transformed);
        if (op != Region.Op.INTERSECT && op != Region.Op.DIFFERENCE)
            throw AndroidSvgVectorDocument.unsupported("expanding Canvas clip operation");
        if (!state.clip.op(transformed, op == Region.Op.INTERSECT ? Path.Op.INTERSECT : Path.Op.DIFFERENCE))
            throw new IllegalArgumentException("Cannot calculate SVG clip geometry");
        return !state.clip.isEmpty();
    }
    @Override public boolean clipRect(float l, float t, float r, float b) { return clipRect(l, t, r, b, Region.Op.INTERSECT); }
    @Override public boolean clipRect(int l, int t, int r, int b) { return clipRect((float)l, t, r, b); }
    @Override public boolean clipRect(float l, float t, float r, float b, Region.Op op) {
        Path path = new Path(); path.addRect(l, t, r, b, Path.Direction.CW); return clipPath(path, op);
    }
    @Override public boolean clipRect(RectF rect) { return clipRect(rect.left, rect.top, rect.right, rect.bottom); }
    @Override public boolean clipRect(Rect rect) { return clipRect(rect.left, rect.top, rect.right, rect.bottom); }
    @Override public boolean clipRect(RectF rect, Region.Op op) { return clipRect(rect.left, rect.top, rect.right, rect.bottom, op); }
    @Override public boolean clipRect(Rect rect, Region.Op op) { return clipRect(rect.left, rect.top, rect.right, rect.bottom, op); }

    @Override public void drawPath(Path path, Paint paint) {
        if (paint.getColorFilter() != null || paint.getXfermode() != null)
            throw AndroidSvgVectorDocument.unsupported("Canvas color filter or blend layer");
        if (path.isInverseFillType()) throw AndroidSvgVectorDocument.unsupported("inverse fill");
        Path fill = new Path();
        if (paint.getStyle() != Paint.Style.FILL || paint.getPathEffect() != null) {
            if (!paint.getFillPath(path, fill)) throw AndroidSvgVectorDocument.unsupported("zero-width hairline stroke");
        } else fill.set(path);
        fill.transform(state.matrix);
        if (!fill.op(state.clip, Path.Op.INTERSECT)) throw new IllegalArgumentException("Cannot clip SVG path");
        if (fill.isEmpty()) return;
        if (shapes.size() >= 4096) throw new IllegalArgumentException("SVG exceeds 4096 captured paths");
        AndroidVectorShape shape = new AndroidVectorShape(fill, paint, state.matrix);
        sampledPaintPixels += shape.sampledPixelCount();
        if (sampledPaintPixels > 8_000_000) throw new IllegalArgumentException("SVG exceeds the 32MB native paint-sample budget");
        shapes.add(shape);
    }
    @Override public void drawRect(float l, float t, float r, float b, Paint paint) {
        Path path = new Path(); path.addRect(l, t, r, b, Path.Direction.CW); drawPath(path, paint);
    }
    @Override public void drawRect(RectF rect, Paint paint) { drawRect(rect.left, rect.top, rect.right, rect.bottom, paint); }
    @Override public void drawRect(Rect rect, Paint paint) { drawRect(rect.left, rect.top, rect.right, rect.bottom, paint); }
    @Override public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
        Path path = new Path(); path.addRoundRect(rect, rx, ry, Path.Direction.CW); drawPath(path, paint);
    }
    @Override public void drawOval(RectF oval, Paint paint) {
        Path path = new Path(); path.addOval(oval, Path.Direction.CW); drawPath(path, paint);
    }
    @Override public void drawCircle(float x, float y, float radius, Paint paint) {
        Path path = new Path(); path.addCircle(x, y, radius, Path.Direction.CW); drawPath(path, paint);
    }
    @Override public void drawLine(float x0, float y0, float x1, float y1, Paint paint) {
        Path path = new Path(); path.moveTo(x0, y0); path.lineTo(x1, y1); drawPath(path, paint);
    }
    @Override public void drawText(String text, float x, float y, Paint paint) {
        drawText(text, 0, text.length(), x, y, paint);
    }
    @Override public void drawText(String text, int start, int end, float x, float y, Paint paint) {
        Path path = new Path(); paint.getTextPath(text, start, end, x, y, path); drawPath(path, paint);
    }
    @Override public void drawText(char[] text, int start, int count, float x, float y, Paint paint) {
        Path path = new Path(); paint.getTextPath(text, start, count, x, y, path); drawPath(path, paint);
    }
    @Override public void drawText(CharSequence text, int start, int end, float x, float y, Paint paint) {
        drawText(text.subSequence(start, end).toString(), x, y, paint);
    }
    @Override public void drawPaint(Paint paint) {
        Rect bounds = new Rect(); getClipBounds(bounds); drawRect(bounds, paint);
    }
    @Override public void drawColor(int color) { Paint paint = new Paint(); paint.setColor(color); drawPaint(paint); }
    @Override public void drawColor(int color, PorterDuff.Mode mode) {
        if (mode != PorterDuff.Mode.SRC_OVER) throw AndroidSvgVectorDocument.unsupported("Canvas color composite");
        drawColor(color);
    }
    @Override public int saveLayerAlpha(RectF bounds, int alpha, int flags) {
        if (alpha == 255) return save();
        throw AndroidSvgVectorDocument.unsupported("isolated opacity layers; use fill-opacity or stroke-opacity");
    }
    @Override public int saveLayerAlpha(RectF bounds, int alpha) { return saveLayerAlpha(bounds, alpha, ALL_SAVE_FLAG); }
    @Override public int saveLayerAlpha(float l, float t, float r, float b, int alpha, int flags) {
        return saveLayerAlpha(new RectF(l, t, r, b), alpha, flags);
    }
    @Override public int saveLayerAlpha(float l, float t, float r, float b, int alpha) {
        return saveLayerAlpha(new RectF(l, t, r, b), alpha, ALL_SAVE_FLAG);
    }
    @Override public int saveLayer(RectF bounds, Paint paint, int flags) {
        throw AndroidSvgVectorDocument.unsupported("isolated composite layers");
    }
    @Override public int saveLayer(RectF bounds, Paint paint) { return saveLayer(bounds, paint, ALL_SAVE_FLAG); }
    @Override public int saveLayer(float l, float t, float r, float b, Paint paint, int flags) {
        return saveLayer(new RectF(l, t, r, b), paint, flags);
    }
    @Override public int saveLayer(float l, float t, float r, float b, Paint paint) {
        return saveLayer(new RectF(l, t, r, b), paint, ALL_SAVE_FLAG);
    }
    @Override public void drawBitmap(Bitmap bitmap, float x, float y, Paint paint) {
        throw AndroidSvgVectorDocument.unsupported("bitmap images");
    }
}
