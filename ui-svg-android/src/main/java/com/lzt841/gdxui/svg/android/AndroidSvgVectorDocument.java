package com.lzt841.gdxui.svg.android;

import android.graphics.RectF;
import android.util.Xml;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.caverock.androidsvg.SVG;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import org.xmlpull.v1.XmlPullParser;
import java.io.StringReader;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Static AndroidSVG document drawn as cached OpenGL path geometry.
 *
 * <p>AndroidSVG resolves SVG/CSS/viewBox/text/gradients/clips into Canvas calls.
 * A recording Canvas captures vector paths; OpenGL stencil winding draws their
 * silhouettes without a document bitmap. Native shader paints are sampled into
 * small fill textures. This preserves vector edges while supporting Android's
 * gradient transforms, focal points and stop interpolation.</p>
 *
 * <p>This is a static backend: SMIL, script, bitmap images, filters, masks,
 * textPath and isolated opacity layers are rejected explicitly. It requires an
 * 8-bit stencil buffer; request MSAA in the host for smooth edges. Construct,
 * draw and dispose on the application's render thread.</p>
 */
public final class AndroidSvgVectorDocument implements SvgVectorDocument {
    private static final Pattern URL = Pattern.compile("(?i)url\\(\\s*(['\"]?)(.*?)\\1\\s*\\)");
    private static final Pattern UNSUPPORTED_CSS = Pattern.compile("(?i)(?:^|[;{])\\s*(?:filter|mask)\\s*:");
    private final float width, height;
    private final List<AndroidVectorShape> shapes;
    private AndroidVectorRenderer renderer;
    private boolean disposed;
    private float time;

    public AndroidSvgVectorDocument(String source) {
        if (source == null || source.trim().isEmpty()) throw new IllegalArgumentException("SVG source is required");
        validate(source);
        try {
            SVG document = SVG.getFromString(source);
            float w = document.getDocumentWidth(), h = document.getDocumentHeight();
            RectF box = document.getDocumentViewBox();
            if (!(w > 0) && box != null) w = box.width();
            if (!(h > 0) && box != null) h = box.height();
            if (!(w > 0) || !(h > 0) || !finite(w) || !finite(h))
                throw new IllegalArgumentException("SVG needs finite positive dimensions or a viewBox");
            width = w; height = h;
            AndroidSvgCanvas canvas = new AndroidSvgCanvas(width, height);
            document.renderToCanvas(canvas, new RectF(0, 0, width, height));
            shapes = canvas.shapes;
        } catch (IllegalArgumentException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalArgumentException("Cannot record Android SVG: " + failure.getMessage(), failure);
        }
    }

    private static boolean finite(float number) { return !Float.isNaN(number) && !Float.isInfinite(number); }
    private static void validate(String source) {
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new StringReader(source));
            int styleDepth = -1;
            for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.nextToken()) {
                if (event == XmlPullParser.DOCDECL) throw unsupported("DOCTYPE/external entities");
                if (event == XmlPullParser.TEXT && styleDepth >= 0 && parser.getText() != null) validateCss(parser.getText());
                if (event == XmlPullParser.END_TAG && parser.getDepth() == styleDepth) styleDepth = -1;
                if (event != XmlPullParser.START_TAG) continue;
                String name = parser.getName();
                if (name.equals("style")) styleDepth = parser.getDepth();
                if (name.equals("animate") || name.equals("animateTransform") || name.equals("animateMotion") || name.equals("set"))
                    throw unsupported("SMIL animation (use a static asset with this backend)");
                if (name.equals("image") || name.equals("script") || name.equals("foreignObject") || name.equals("filter")
                    || name.equals("mask") || name.equals("textPath")) throw unsupported(name);
                for (int i = 0; i < parser.getAttributeCount(); i++) {
                    String attribute = parser.getAttributeName(i), value = parser.getAttributeValue(i).trim();
                    if (attribute.equals("style") || attribute.equals("fill") || attribute.equals("stroke")
                        || attribute.equals("clip-path")) validateCss(value);
                    if (attribute.equals("href") && !value.startsWith("#")) throw unsupported("external resource: " + value);
                    if (attribute.equals("filter") && !value.equals("none")) throw unsupported("filter");
                    if (attribute.equals("mask") && !value.equals("none")) throw unsupported("mask");
                }
            }
        } catch (IllegalArgumentException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalArgumentException("Invalid SVG XML", failure); }
    }

    private static void validateCss(String value) {
        if (value.toLowerCase(Locale.ROOT).contains("@import")) throw unsupported("external CSS");
        if (UNSUPPORTED_CSS.matcher(value).find()) throw unsupported("filter/mask CSS");
        Matcher urls = URL.matcher(value);
        while (urls.find()) if (!urls.group(2).trim().startsWith("#")) throw unsupported("external paint resource");
    }

    static IllegalArgumentException unsupported(String feature) {
        return new IllegalArgumentException("Android GPU SVG does not support " + feature);
    }
    @Override public float getWidth() { return width; }
    @Override public float getHeight() { return height; }
    @Override public boolean isAnimated() { return false; }
    @Override public float getTime() { return time; }
    @Override public void setTime(float seconds) {
        if (!finite(seconds) || seconds < 0) throw new IllegalArgumentException("SVG time must be finite and non-negative");
        time = seconds;
    }
    @Override public void draw(Batch batch, float x, float y, float width, float height, Color tint, float alpha) {
        if (disposed || width <= 0 || height <= 0 || alpha <= 0 || tint.a <= 0 || shapes.isEmpty()) return;
        if (renderer == null) renderer = new AndroidVectorRenderer();
        renderer.draw(batch, shapes, this.width, this.height, x, y, width, height, tint, alpha);
    }
    /** Number of captured fills/strokes; useful when validating native-backend assets. */
    public int getPathCount() { return shapes.size(); }
    /** Cumulative diagnostics, without an allocation or a synchronous GL query. */
    public long getDrawCallCount() { return renderer == null ? 0 : renderer.drawCalls; }
    public long getGeometryUploadCount() { return renderer == null ? 0 : renderer.geometryUploads; }
    public long getMeshAllocationCount() { return renderer == null ? 0 : renderer.meshAllocations; }
    public long getCoverUploadCount() { return renderer == null ? 0 : renderer.coverUploads; }
    public long getPaintUploadCount() {
        long count = 0;
        for (int i = 0; i < shapes.size(); i++) count += shapes.get(i).paintUploads;
        return count;
    }
    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        if (renderer != null) renderer.dispose();
        for (AndroidVectorShape shape : shapes) shape.dispose();
        shapes.clear();
    }
}
