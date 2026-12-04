package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiRoundedGeometryTest {
    @Test void warmShapesReuseGeometryAndFractionalSizeChangesRemainExact() {
        UiRoundedGeometry.Cache cache = new UiRoundedGeometry.Cache();
        UiRoundedGeometry shape = cache.get(120.25f, 40, 8, 0, false);
        for (int i = 0; i < 1000; i++) assertSame(shape, cache.get(120.25f, 40, 8, 0, false));
        assertEquals(1, cache.getBuilds());
        assertNotSame(shape, cache.get(120.26f, 40, 8, 0, false), "Do not round logical dimensions to cache keys");
        assertNotSame(shape, cache.get(120.25f, 40, 8, 1, true));
    }

    @Test void animatedSizesCannotGrowTheCacheBeyondItsMemoryAndEntryBudgets() {
        UiRoundedGeometry.Cache cache = new UiRoundedGeometry.Cache(32 * 1024, 4);
        for (int i = 0; i < 500; i++) {
            cache.get(50 + i * .1f, 36, 8, 1, true);
            assertTrue(cache.getBytes() <= 32 * 1024); assertTrue(cache.getSize() <= 4);
        }
        UiRoundedGeometry current = cache.get(99.9f, 36, 8, 1, true);
        assertSame(current, cache.get(99.9f, 36, 8, 1, true));
        cache.clear(); assertEquals(0, cache.getBytes()); assertEquals(0, cache.getSize());
    }

    @Test void packedFanPreservesTheOriginalContourAreaAndCoverage() {
        for (float radius : new float[]{1, 8, 22, 80, 200}) {
            float w = 900, h = 400, edge = .75f;
            int steps = UiRenderer.cornerSteps(Math.max(0, radius - edge));
            float[] contour = new float[(steps + 1) * 8];
            int points = UiRenderer.buildContour(contour, edge, edge, w - 2 * edge, h - 2 * edge, radius - edge, steps);
            double expected = 0;
            for (int i = 0; i < points; i++) {
                int p = i * 2, n = ((i + 1) % points) * 2;
                expected += contour[p] * (double)contour[n + 1] - contour[n] * (double)contour[p + 1];
            }
            float[] vertices = new UiRoundedGeometry.Cache().get(w, h, radius, 0, false).vertices;
            double area = 0;
            int fanQuads = 0;
            for (int offset = 0; offset < vertices.length; offset += 12) {
                boolean opaque = true;
                for (int j = 2; j < 12; j += 3) { assertTrue(vertices[offset + j] == 0 || vertices[offset + j] == 1); opaque &= vertices[offset + j] == 1; }
                if (!opaque) continue;
                fanQuads++;
                area += triangle(vertices, offset, offset + 3, offset + 6);
                area += triangle(vertices, offset + 6, offset + 9, offset);
            }
            assertEquals(points / 2, fanQuads, "Pack pairs of triangles without reducing curve subdivisions");
            assertEquals(expected * .5, area, .1);
        }
    }

    private static double triangle(float[] v, int a, int b, int c) {
        return ((v[b] - v[a]) * (double)(v[c + 1] - v[a + 1]) - (v[b + 1] - v[a + 1]) * (double)(v[c] - v[a])) * .5;
    }
}
