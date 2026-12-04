package com.lzt841.gdxui.svg.android;

import android.graphics.Paint;
import android.graphics.Region;
import android.test.InstrumentationTestCase;
import com.caverock.androidsvg.SVG;

/** Real Android Path/Canvas/shader recording; no GL context or mocked geometry. */
@SuppressWarnings("deprecation")
public final class AndroidSvgVectorTest extends InstrumentationTestCase {
    private AndroidSvgCanvas record(String content) throws Exception {
        SVG document = SVG.getFromString("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'>"
            + content + "</svg>");
        AndroidSvgCanvas canvas = new AndroidSvgCanvas(100, 100);
        document.renderToCanvas(canvas); return canvas;
    }
    public void testConcaveHoleAndClippingRemainVectorGeometry() throws Exception {
        AndroidSvgCanvas canvas = record("<defs><clipPath id='c'><rect x='0' y='0' width='65' height='100'/></clipPath></defs>"
            + "<path clip-path='url(#c)' fill-rule='evenodd' d='M5 5H95V95H5Z M30 30V70H70V30Z'/>");
        assertEquals(1, canvas.shapes.size());
        AndroidVectorShape shape = canvas.shapes.get(0);
        Region filled = new Region(); filled.setPath(shape.path, new Region(0, 0, 100, 100));
        assertTrue(filled.contains(10, 10)); assertFalse(filled.contains(50, 50)); assertFalse(filled.contains(80, 10));
        assertTrue(shape.triangles(.2f).length > 0);
        assertSame(shape.triangles(.2f), shape.triangles(.3f));
    }
    public void testStrokesAndNativeGradientAreRecorded() throws Exception {
        AndroidSvgCanvas canvas = record("<defs><linearGradient id='g'><stop stop-color='#f00'/><stop offset='1' stop-color='#00f'/></linearGradient></defs>"
            + "<path d='M10 50H90' fill='none' stroke='url(#g)' stroke-width='10' stroke-linecap='round'/>");
        assertEquals(1, canvas.shapes.size());
        AndroidVectorShape shape = canvas.shapes.get(0);
        assertTrue(shape.hasPaintTexture());
        assertTrue(shape.bounds.left < 10); assertTrue(shape.bounds.right > 90);
        assertEquals(10f, shape.bounds.height(), .1f);
    }
    public void testTextBecomesOutlinesAndNestedTransformsAreRestored() throws Exception {
        AndroidSvgCanvas canvas = record("<g transform='translate(10 20)'><rect x='0' y='0' width='10' height='10'/></g>"
            + "<rect x='60' y='0' width='10' height='10'/><text x='10' y='80' font-size='20'>SVG</text>");
        assertEquals(3, canvas.shapes.size());
        assertEquals(10f, canvas.shapes.get(0).bounds.left, .01f);
        assertEquals(20f, canvas.shapes.get(0).bounds.top, .01f);
        assertEquals(60f, canvas.shapes.get(1).bounds.left, .01f);
        assertTrue(canvas.shapes.get(2).bounds.width() > 10);
    }
    public void testViewBoxAndArcsWorkAtSmallAndLargeScales() throws Exception {
        AndroidSvgCanvas canvas = record("<circle cx='50' cy='50' r='30' fill='#2585ba'/>");
        AndroidVectorShape shape = canvas.shapes.get(0);
        float[] first = shape.triangles(.5f), finer = shape.triangles(.05f);
        assertTrue(finer.length >= first.length); assertTrue(finer.length > 30);
        assertSame(finer, shape.triangles(.3f));
    }
    public void testUnsupportedFeaturesAreReportedInsteadOfSilentlyRasterized() {
        String[] features = {"<animate attributeName='x'/>", "<image href='x.png'/>", "<filter id='f'/>", "<mask id='m'/>"};
        for (String feature : features) {
            try {
                new AndroidSvgVectorDocument("<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'>" + feature + "</svg>");
                fail("Expected unsupported feature: " + feature);
            } catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("does not support")); }
        }
    }
    public void testDocumentCanBeRecordedWithoutAGlContext() {
        AndroidSvgVectorDocument document = new AndroidSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60'><circle cx='40' cy='30' r='20'/></svg>");
        try {
            assertEquals(80f, document.getWidth(), .001f); assertEquals(60f, document.getHeight(), .001f);
            assertEquals(1, document.getPathCount()); assertFalse(document.isAnimated());
        } finally { document.dispose(); }
    }
    public void testNestedCanvasRestoreRestoresTransformAndClipTogether() {
        AndroidSvgCanvas canvas = new AndroidSvgCanvas(100, 100);
        int saved = canvas.save();
        canvas.translate(10, 20);
        canvas.clipRect(0, 0, 5, 5);
        canvas.save(); canvas.translate(3, 4);
        canvas.restoreToCount(saved);
        assertEquals(1, canvas.getSaveCount());
        canvas.drawRect(50, 50, 60, 60, new Paint());
        assertEquals(1, canvas.shapes.size());
        assertEquals(50f, canvas.shapes.get(0).bounds.left, .001f);
        assertEquals(50f, canvas.shapes.get(0).bounds.top, .001f);
        try { canvas.restoreToCount(0); fail("Invalid restore must be reported"); }
        catch (IllegalArgumentException expected) { assertEquals(1, canvas.getSaveCount()); }
    }
}
