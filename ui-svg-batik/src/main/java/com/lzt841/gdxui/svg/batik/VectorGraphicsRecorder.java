package com.lzt841.gdxui.svg.batik;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.*;
import java.awt.image.*;
import java.awt.image.renderable.RenderableImage;
import java.text.AttributedCharacterIterator;
import java.util.List;
import java.util.Map;

/** Captures Java2D path operations; the tiny delegate stores state, never SVG pixels. */
final class VectorGraphicsRecorder extends Graphics2D {
    private static final BufferedImage STATE_SURFACE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
    final Graphics2D state;
    private final List<VectorShape> shapes;
    private final float ancestorAlpha;

    VectorGraphicsRecorder(List<VectorShape> shapes, float ancestorAlpha) {
        this(STATE_SURFACE.createGraphics(), shapes, ancestorAlpha);
    }
    private VectorGraphicsRecorder(Graphics2D state, List<VectorShape> shapes, float ancestorAlpha) {
        this.state = state;
        this.shapes = shapes;
        this.ancestorAlpha = ancestorAlpha;
    }
    @Override public void fill(Shape shape) {
        if (shape == null) return;
        Composite composite = state.getComposite();
        if (!(composite instanceof AlphaComposite) || ((AlphaComposite)composite).getRule() != AlphaComposite.SRC_OVER)
            throw unsupported("compositing rule");
        float alpha = ancestorAlpha * ((AlphaComposite)composite).getAlpha();
        if (alpha <= 0) return;
        Shape result = state.getTransform().createTransformedShape(shape);
        Shape clip = state.getClip();
        if (clip != null) {
            Area area = new Area(result);
            area.intersect(new Area(state.getTransform().createTransformedShape(clip)));
            result = area;
        }
        if (result.getBounds2D().isEmpty()) return;
        shapes.add(new VectorShape(result, VectorPaint.of(state.getPaint(), state.getTransform()), alpha));
    }
    @Override public void draw(Shape shape) { fill(state.getStroke().createStrokedShape(shape)); }
    @Override public void drawGlyphVector(GlyphVector glyphs, float x, float y) { fill(glyphs.getOutline(x, y)); }
    @Override public void drawString(String value, float x, float y) {
        drawGlyphVector(getFont().createGlyphVector(getFontRenderContext(), value), x, y);
    }
    @Override public void drawString(String value, int x, int y) { drawString(value, (float)x, (float)y); }
    @Override public void drawString(AttributedCharacterIterator text, int x, int y) { drawString(text, (float)x, (float)y); }
    @Override public void drawString(AttributedCharacterIterator text, float x, float y) {
        new java.awt.font.TextLayout(text, getFontRenderContext()).draw(this, x, y);
    }
    @Override public Graphics create() { return new VectorGraphicsRecorder((Graphics2D)state.create(), shapes, ancestorAlpha); }
    @Override public void dispose() { state.dispose(); }
    static UnsupportedOperationException unsupported(String feature) {
        return new UnsupportedOperationException("SVG GPU vector backend does not support " + feature
            + "; use UiSvgImage with BatikSvgRasterizer for this document");
    }
    @Override public boolean drawImage(Image image, AffineTransform transform, ImageObserver observer) { throw unsupported("embedded raster images"); }
    @Override public void drawImage(BufferedImage image, BufferedImageOp op, int x, int y) { throw unsupported("raster filters"); }
    @Override public void drawRenderedImage(RenderedImage image, AffineTransform transform) { throw unsupported("raster images or filters"); }
    @Override public void drawRenderableImage(RenderableImage image, AffineTransform transform) { throw unsupported("raster images or filters"); }
    @Override public boolean drawImage(Image img, int x, int y, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public boolean drawImage(Image img, int x, int y, int w, int h, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public boolean drawImage(Image img, int x, int y, Color bg, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public boolean drawImage(Image img, int x, int y, int w, int h, Color bg, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, Color bg, ImageObserver observer) { throw unsupported("raster images"); }
    @Override public void copyArea(int x, int y, int w, int h, int dx, int dy) { throw unsupported("copyArea"); }
    @Override public void clearRect(int x, int y, int w, int h) { throw unsupported("clearRect"); }
    @Override public void setXORMode(Color color) { throw unsupported("XOR compositing"); }
    @Override public boolean hit(Rectangle r, Shape s, boolean stroke) { return state.hit(r, s, stroke); }
    @Override public GraphicsConfiguration getDeviceConfiguration() { return state.getDeviceConfiguration(); }
    @Override public void setComposite(Composite c) { state.setComposite(c); }
    @Override public Composite getComposite() { return state.getComposite(); }
    @Override public void setPaint(Paint p) { state.setPaint(p); }
    @Override public Paint getPaint() { return state.getPaint(); }
    @Override public void setStroke(Stroke stroke) { state.setStroke(stroke); }
    @Override public Stroke getStroke() { return state.getStroke(); }
    @Override public void setRenderingHint(RenderingHints.Key k, Object v) { state.setRenderingHint(k, v); }
    @Override public Object getRenderingHint(RenderingHints.Key k) { return state.getRenderingHint(k); }
    @Override public void setRenderingHints(Map<?, ?> hints) { state.setRenderingHints(hints); }
    @Override public void addRenderingHints(Map<?, ?> hints) { state.addRenderingHints(hints); }
    @Override public RenderingHints getRenderingHints() { return state.getRenderingHints(); }
    @Override public void translate(int x, int y) { state.translate(x, y); }
    @Override public void translate(double x, double y) { state.translate(x, y); }
    @Override public void rotate(double a) { state.rotate(a); }
    @Override public void rotate(double a, double x, double y) { state.rotate(a, x, y); }
    @Override public void scale(double x, double y) { state.scale(x, y); }
    @Override public void shear(double x, double y) { state.shear(x, y); }
    @Override public void transform(AffineTransform transform) { state.transform(transform); }
    @Override public void setTransform(AffineTransform transform) { state.setTransform(transform); }
    @Override public AffineTransform getTransform() { return state.getTransform(); }
    @Override public void setBackground(Color color) { state.setBackground(color); }
    @Override public Color getBackground() { return state.getBackground(); }
    @Override public void clip(Shape shape) { state.clip(shape); }
    @Override public FontRenderContext getFontRenderContext() { return state.getFontRenderContext(); }
    @Override public Color getColor() { return state.getColor(); }
    @Override public void setColor(Color color) { state.setColor(color); }
    @Override public void setPaintMode() { state.setPaintMode(); }
    @Override public Font getFont() { return state.getFont(); }
    @Override public void setFont(Font font) { state.setFont(font); }
    @Override public FontMetrics getFontMetrics(Font font) { return state.getFontMetrics(font); }
    @Override public Rectangle getClipBounds() { return state.getClipBounds(); }
    @Override public Shape getClip() { return state.getClip(); }
    @Override public void setClip(Shape shape) { state.setClip(shape); }
    @Override public void setClip(int x, int y, int w, int h) { state.setClip(x, y, w, h); }
    @Override public void clipRect(int x, int y, int w, int h) { state.clipRect(x, y, w, h); }
    @Override public void drawLine(int x1, int y1, int x2, int y2) { draw(new Line2D.Float(x1, y1, x2, y2)); }
    @Override public void fillRect(int x, int y, int w, int h) { fill(new Rectangle(x, y, w, h)); }
    @Override public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) { draw(new RoundRectangle2D.Float(x, y, w, h, aw, ah)); }
    @Override public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { fill(new RoundRectangle2D.Float(x, y, w, h, aw, ah)); }
    @Override public void drawOval(int x, int y, int w, int h) { draw(new Ellipse2D.Float(x, y, w, h)); }
    @Override public void fillOval(int x, int y, int w, int h) { fill(new Ellipse2D.Float(x, y, w, h)); }
    @Override public void drawArc(int x, int y, int w, int h, int start, int arc) { draw(new Arc2D.Float(x, y, w, h, start, arc, Arc2D.OPEN)); }
    @Override public void fillArc(int x, int y, int w, int h, int start, int arc) { fill(new Arc2D.Float(x, y, w, h, start, arc, Arc2D.PIE)); }
    @Override public void drawPolyline(int[] x, int[] y, int n) { Path2D path = polygon(x, y, n, false); draw(path); }
    @Override public void drawPolygon(int[] x, int[] y, int n) { draw(polygon(x, y, n, true)); }
    @Override public void fillPolygon(int[] x, int[] y, int n) { fill(polygon(x, y, n, true)); }
    private static Path2D polygon(int[] x, int[] y, int n, boolean close) {
        Path2D path = new Path2D.Float();
        if (n > 0) { path.moveTo(x[0], y[0]); for (int i = 1; i < n; i++) path.lineTo(x[i], y[i]); if (close) path.closePath(); }
        return path;
    }
}
