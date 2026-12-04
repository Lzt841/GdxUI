package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class UiRendererGeometryTest {
    @Test void largeZoomedRoundedShapesGrowBothContourBuffersBeforeDrawing() throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        Object unsafe = singleton.get(null);
        UiRenderer renderer = (UiRenderer)unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, UiRenderer.class);
        for (String name : new String[]{"contourA", "contourB", "roundedVertices"}) {
            java.lang.reflect.Field field = UiRenderer.class.getDeclaredField(name);
            field.setAccessible(true); field.set(renderer, new float[name.equals("roundedVertices") ? 1024 : 256]);
        }
        final int[] draws = {0};
        com.badlogic.gdx.graphics.g2d.Batch batch = (com.badlogic.gdx.graphics.g2d.Batch)java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[]{com.badlogic.gdx.graphics.g2d.Batch.class}, (proxy, method, args) -> {
                if (method.getName().equals("draw") && args.length == 4 && args[1] instanceof float[]) {
                    float[] vertices = (float[])args[1]; int count = (Integer)args[3];
                    assertTrue(count > 0 && count <= vertices.length); draws[0]++;
                }
                return null;
            });
        renderer.roundRect(batch, 0, 0, 900, 400, 200, com.badlogic.gdx.graphics.Color.WHITE, 1);
        renderer.border(batch, 0, 0, 900, 400, 200, 3, com.badlogic.gdx.graphics.Color.WHITE, 1);
        assertEquals(2, draws[0], "Each complete shape is submitted once, including all AA fringes");
        assertEquals(2, renderer.getGeometryBuildCount());
        renderer.roundRect(batch, 9, 17, 900, 400, 200, com.badlogic.gdx.graphics.Color.RED, .4f);
        renderer.border(batch, 9, 17, 900, 400, 200, 3, com.badlogic.gdx.graphics.Color.BLUE, .6f);
        assertEquals(2, renderer.getGeometryBuildCount(), "Moving/fading/recoloring must reuse exact geometry");
        assertContourTangents(0, 0, 900, 400, 200, new float[][] {
            {0, 200}, {200, 0}, {700, 0}, {900, 200}, {900, 200}, {700, 400}, {200, 400}, {0, 200}
        });
    }

    @Test void fullRadiusCornersFitPillAndCircularControlsWithoutNegativeCenterSlices() {
        assertEquals(11, UiRenderer.fitCornerSize(11.25f, 22));
        assertEquals(17, UiRenderer.fitCornerSize(17.25f, 34));
        assertTrue(UiRenderer.fitCornerSize(11.25f, 22) * 2 <= 22);
        assertTrue(UiRenderer.fitCornerSize(17.25f, 34) * 2 <= 34);
    }

    @Test void ordinaryCornersRemainUnchangedAndInvalidSizesClampSafely() {
        assertEquals(8.25f, UiRenderer.fitCornerSize(8.25f, 124));
        assertEquals(0, UiRenderer.fitCornerSize(8, -1));
        assertEquals(0, UiRenderer.fitCornerSize(-2, 44));
    }

    @Test void roundedContourIncludesEveryTangentAndStraightEdgeForRectanglesAndPills() {
        assertContourTangents(3, 5, 100, 44, 8,
            new float[][] {
                {3, 13}, {11, 5}, {95, 5}, {103, 13},
                {103, 41}, {95, 49}, {11, 49}, {3, 41}
            });

        assertContourTangents(0, 0, 124, 44, 22,
            new float[][] {
                {0, 22}, {22, 0}, {102, 0}, {124, 22},
                {124, 22}, {102, 44}, {22, 44}, {0, 22}
            });
    }

    private static void assertContourTangents(float x, float y, float width, float height,
                                              float radius, float[][] expected) {
        int steps = UiRenderer.cornerSteps(radius);
        float[] points = new float[(steps + 1) * 4 * 2];
        int count = UiRenderer.buildContour(points, x, y, width, height, radius, steps);
        assertEquals((steps + 1) * 4, count);
        for (int corner = 0; corner < 4; corner++) {
            int start = corner * (steps + 1) * 2;
            int end = (corner * (steps + 1) + steps) * 2;
            assertArrayEquals(expected[corner * 2], new float[] {points[start], points[start + 1]}, .0001f);
            assertArrayEquals(expected[corner * 2 + 1], new float[] {points[end], points[end + 1]}, .0001f);
        }

        // The arc endpoints must connect directly to the next corner tangent.
        for (int corner = 0; corner < 4; corner++) {
            int end = (corner * (steps + 1) + steps) * 2;
            int nextStart = ((corner + 1) % 4) * (steps + 1) * 2;
            float dx = Math.abs(points[end] - points[nextStart]);
            float dy = Math.abs(points[end + 1] - points[nextStart + 1]);
            assertTrue(dx < .0001f || dy < .0001f,
                "Rounded corners must meet at horizontal or vertical tangent edges");
        }
    }
}
