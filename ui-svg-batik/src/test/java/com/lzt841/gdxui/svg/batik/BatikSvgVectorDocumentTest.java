package com.lzt841.gdxui.svg.batik;

import org.junit.jupiter.api.Test;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import static org.junit.jupiter.api.Assertions.*;

class BatikSvgVectorDocumentTest {
    @Test void invisibleTimelineSeeksCoalesceUntilSceneIsReadOrDrawn() {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='120'>"
            + "<rect x='20' width='30' height='30'><animate attributeName='x' from='20' to='120' dur='2s'/></rect></svg>");
        try {
            long initial = document.getRecordedLeafCount();
            document.setTime(1); document.setTime(.5f); document.setTime(.75f);
            assertEquals(.75f, document.getTime());
            assertEquals(57.5, document.getContentBounds().getMinX(), .2);
            assertEquals(initial + 1, document.getRecordedLeafCount());
        } finally { document.dispose(); }
    }

    @Test void animatedPaintInvalidatesOnlyTheChangedLeaf() throws Exception {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'>"
            + "<rect width='30' height='30' fill='#ff0000'><animate attributeName='fill' from='#ff0000' to='#0000ff' dur='2s'/></rect>"
            + "<rect x='40' width='30' height='30' fill='#00ff00'/></svg>");
        try {
            java.lang.reflect.Field field = BatikSvgVectorDocument.class.getDeclaredField("shapes"); field.setAccessible(true);
            @SuppressWarnings("unchecked") java.util.List<VectorShape> shapes = (java.util.List<VectorShape>)field.get(document);
            VectorShape stationary = shapes.get(1);
            float[] animatedGeometry = shapes.get(0).triangles(.2f);
            Object animatedMesh = shapes.get(0).meshKey();
            int original = shapes.get(0).paint.solid;
            document.setTime(1); document.getContentBounds();
            assertNotEquals(original, shapes.get(0).paint.solid);
            assertSame(animatedGeometry, shapes.get(0).triangles(.2f),
                "a fill change must retain both flattened geometry and its GPU cache identity");
            assertSame(animatedMesh, shapes.get(0).meshKey());
            assertSame(stationary, shapes.get(1));
        } finally { document.dispose(); }
    }

    @Test void opacityAnimationRetainsGeometryIncludingAfterFinerZoom() throws Exception {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='240'>"
            + "<circle cx='120' cy='120' r='100' opacity='.2'>"
            + "<animate attributeName='opacity' from='.2' to='1' dur='2s'/></circle></svg>");
        try {
            java.util.List<VectorShape> shapes = shapes(document);
            float[] geometry = shapes.get(0).triangles(.2f);
            float originalAlpha = shapes.get(0).alpha;
            for (int frame = 1; frame <= 60; frame++) {
                document.setTime(frame / 60f); document.getShapeCount();
                assertSame(geometry, shapes.get(0).triangles(.2f), "opacity frame " + frame);
            }
            assertTrue(shapes.get(0).alpha > originalAlpha);
            float[] finer = shapes.get(0).triangles(.02f);
            assertNotSame(geometry, finer);
            document.setTime(1.1f); document.getShapeCount();
            assertSame(finer, shapes.get(0).triangles(.02f));
        } finally { document.dispose(); }
    }

    @Test void transformAnimationUpdatesVerticesInAStableMeshSlot() throws Exception {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='120'>"
            + "<g><animateTransform attributeName='transform' type='translate' from='0 0' to='100 0' dur='2s'/>"
            + "<circle cx='20' cy='20' r='10'/></g></svg>");
        try {
            java.util.List<VectorShape> shapes = shapes(document);
            Object mesh = shapes.get(0).meshKey();
            float[] initialVertices = shapes.get(0).triangles(.2f);
            for (int frame = 1; frame <= 60; frame++) {
                document.setTime(frame / 60f); document.getShapeCount();
                assertSame(mesh, shapes.get(0).meshKey(), "transform frame " + frame);
                assertNotSame(initialVertices, shapes.get(0).triangles(.2f));
            }
            assertEquals(60, document.getContentBounds().getMinX(), .1);
        } finally { document.dispose(); }
    }

    @Test void changedCurvesWithTheSameBoundsCannotReuseOldGeometry() {
        Path2D first = new Path2D.Double();
        first.moveTo(0, 0); first.curveTo(0, 100, 100, 100, 100, 0); first.closePath();
        Path2D changed = new Path2D.Double();
        changed.moveTo(0, 0); changed.curveTo(100, 100, 0, 100, 100, 0); changed.closePath();
        VectorPaint paint = VectorPaint.of(java.awt.Color.RED, new java.awt.geom.AffineTransform());
        VectorShape previous = new VectorShape(first, paint, 1), current = new VectorShape(changed, paint, 1);
        assertEquals(previous.bounds, current.bounds);
        float[] geometry = previous.triangles(.2f);
        Object mesh = previous.meshKey();
        current.reuseGeometry(previous);
        assertNotSame(geometry, current.triangles(.2f));
        assertSame(mesh, current.meshKey(), "a deformation updates the existing GPU slot");
    }

    @Test void failedAnimatedRecordingCannotExposeAPartialSceneOnTheNextRead() {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='120' height='120'>"
            + "<rect width='10' height='10'/><g opacity='1'>"
            + "<animate attributeName='opacity' from='1' to='.5' dur='2s'/>"
            + "<rect x='20' width='30' height='30'/></g></svg>");
        try {
            document.setTime(1);
            assertThrows(UnsupportedOperationException.class, document::getShapeCount);
            assertThrows(UnsupportedOperationException.class, document::getShapeCount,
                "re-reading a failed timeline sample must not expose a partial scene");
            document.setTime(0);
            assertEquals(2, document.getShapeCount(), "a valid earlier frame remains recoverable");
        } finally { document.dispose(); }
    }

    @Test void animatedLeafRetainsAllStaticSceneRecordings() {
        StringBuilder svg = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='800' height='600'><g>");
        for (int i = 0; i < 400; i++) svg.append("<path d='M ").append(i).append(" 10 q 25 40 50 0' stroke='blue' fill='none'/>");
        svg.append("</g><rect x='20' y='80' width='30' height='30'><animate attributeName='x' from='20' to='120' dur='2s'/></rect></svg>");
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(svg.toString());
        try {
            long initial = document.getRecordedLeafCount();
            assertTrue(initial >= 401);
            for (int frame = 1; frame <= 60; frame++) {
                document.setTime(frame / 60f);
                document.getShapeCount();
            }
            assertTrue(document.getRecordedLeafCount() - initial <= 65,
                "only the moving leaf should be recorded; static paths retain tessellations");
            assertEquals(401, document.getShapeCount());
        } finally { document.dispose(); }
    }

    @Test void cachedDescendantsFollowAnimatedParentTransformAndClip() {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='120'>"
            + "<defs><clipPath id='c'><rect width='20' height='40'/></clipPath></defs>"
            + "<g clip-path='url(#c)'><animateTransform attributeName='transform' type='translate' from='0 0' to='100 0' dur='2s'/>"
            + "<rect width='40' height='40'/></g></svg>");
        try {
            assertEquals(20, document.getContentBounds().getMaxX(), .1);
            document.setTime(1);
            assertEquals(50, document.getContentBounds().getMinX(), .2);
            assertEquals(70, document.getContentBounds().getMaxX(), .2);
            document.setTime(.5f);
            assertEquals(25, document.getContentBounds().getMinX(), .2);
            assertEquals(45, document.getContentBounds().getMaxX(), .2);
        } finally { document.dispose(); }
    }

    @Test void zoomOutAndSmallZoomChangesReuseFlattenedGeometry() {
        VectorShape shape = new VectorShape(new java.awt.geom.Ellipse2D.Float(0, 0, 200, 200),
            VectorPaint.of(java.awt.Color.RED, new java.awt.geom.AffineTransform()), 1);
        float[] first = shape.triangles(.2f);
        assertSame(first, shape.triangles(.201f));
        assertSame(first, shape.triangles(1));
        assertNotSame(first, shape.triangles(.02f));
    }

    @Test void curvePrecisionUsesTheGreatestPixelStretchIncludingShear() {
        com.badlogic.gdx.math.Matrix4 transform = new com.badlogic.gdx.math.Matrix4();
        transform.setToScaling(1, 4, 1);
        assertEquals(4, VectorPathRenderer.pixelScale(transform, 2, 2), .0001);
        transform.setToRotation(0, 0, 1, 37).scale(1, 4, 1);
        assertEquals(4, VectorPathRenderer.pixelScale(transform, 2, 2), .0001);
        transform.idt(); transform.val[com.badlogic.gdx.math.Matrix4.M01] = 1;
        assertEquals((1 + Math.sqrt(5)) / 2, VectorPathRenderer.pixelScale(transform, 2, 2), .0001);
        transform.idt();
        assertEquals(200, VectorPathRenderer.pixelScale(transform, 100, 400), .0001,
            "framebuffer aspect and HiDPI dimensions apply to both axes");
    }

    @Test void parsesGradientStrokeAndClipWithoutRenderingABitmap() {
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='160'>"
            + "<defs><linearGradient id='g'><stop stop-color='#5b6cff'/><stop offset='1' stop-color='#21d4bd'/></linearGradient>"
            + "<clipPath id='c'><rect x='10' y='10' width='100' height='70'/></clipPath></defs>"
            + "<g transform='translate(20 10)' clip-path='url(#c)'><rect width='200' height='120' fill='url(#g)' stroke='#243042' stroke-width='3'/></g></svg>";
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(svg);
        try {
            assertEquals(240, document.getWidth());
            assertEquals(160, document.getHeight());
            assertTrue(document.getShapeCount() >= 1);
            Rectangle2D bounds = document.getContentBounds();
            assertEquals(30, bounds.getMinX(), .01);
            assertEquals(20, bounds.getMinY(), .01);
            assertEquals(130, bounds.getMaxX(), .01);
            assertEquals(90, bounds.getMaxY(), .01);
        } finally { document.dispose(); }
    }

    @Test void smilSeekingUpdatesVectorGeometryAndCanSeekBackwards() {
        BatikSvgVectorDocument document = new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='240' height='120'>"
            + "<rect x='20' y='20' width='30' height='30' fill='#7357e8'>"
            + "<animate attributeName='x' from='20' to='120' dur='2s' fill='freeze'/></rect></svg>");
        try {
            assertTrue(document.isAnimated());
            assertEquals(20, document.getContentBounds().getMinX(), .1);
            document.setTime(1);
            assertEquals(70, document.getContentBounds().getMinX(), .2);
            document.setTime(.5f);
            assertEquals(45, document.getContentBounds().getMinX(), .2);
            assertThrows(IllegalArgumentException.class, () -> document.setTime(Float.NaN));
        } finally { document.dispose(); }
    }

    @Test void stencilFanKeepsConcaveContoursAndHoleWinding() {
        Path2D path = new Path2D.Float(Path2D.WIND_NON_ZERO);
        path.moveTo(0, 0); path.lineTo(100, 0); path.lineTo(100, 100); path.lineTo(50, 60); path.lineTo(0, 100); path.closePath();
        // Opposite winding inner contour cuts out a hole.
        path.moveTo(20, 20); path.lineTo(20, 40); path.lineTo(40, 40); path.lineTo(40, 20); path.closePath();
        VectorShape shape = new VectorShape(path, VectorPaint.of(java.awt.Color.RED, new java.awt.geom.AffineTransform()), 1);
        float[] triangles = shape.triangles(.2f);
        assertNotEquals(0, windingAt(triangles, 10, 10));
        assertEquals(0, windingAt(triangles, 30, 30));
        assertEquals(0, windingAt(triangles, 50, 90));
        assertNotEquals(0, windingAt(triangles, 85, 75));
    }

    @Test void reportsUnsupportedMaskInsteadOfSilentlyRasterizingIt() {
        assertThrows(UnsupportedOperationException.class, () -> new BatikSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'><defs><mask id='m'><rect width='100' height='100' fill='white'/></mask></defs>"
            + "<rect width='100' height='100' mask='url(#m)'/></svg>"));
    }

    private static int windingAt(float[] vertices, float x, float y) {
        int winding = 0;
        for (int i = 0; i + 5 < vertices.length; i += 6) {
            float ax = vertices[i], ay = vertices[i + 1], bx = vertices[i + 2], by = vertices[i + 3], cx = vertices[i + 4], cy = vertices[i + 5];
            double area = cross(bx - ax, by - ay, cx - ax, cy - ay);
            if (Math.abs(area) < .0001) continue;
            double a = cross(bx - ax, by - ay, x - ax, y - ay);
            double b = cross(cx - bx, cy - by, x - bx, y - by);
            double c = cross(ax - cx, ay - cy, x - cx, y - cy);
            if (area > 0 && a >= 0 && b >= 0 && c >= 0) winding++;
            if (area < 0 && a <= 0 && b <= 0 && c <= 0) winding--;
        }
        return winding;
    }
    @SuppressWarnings("unchecked")
    private static java.util.List<VectorShape> shapes(BatikSvgVectorDocument document) throws Exception {
        java.lang.reflect.Field field = BatikSvgVectorDocument.class.getDeclaredField("shapes");
        field.setAccessible(true);
        return (java.util.List<VectorShape>)field.get(document);
    }
    private static double cross(float ax, float ay, float bx, float by) { return ax * (double)by - ay * (double)bx; }
}
