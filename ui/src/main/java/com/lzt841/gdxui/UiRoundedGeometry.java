package com.lzt841.gdxui;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import com.badlogic.gdx.utils.FloatArray;

/** Color/position-independent rounded geometry; bounded, render-thread-only cache. */
final class UiRoundedGeometry {
    private static final float EDGE = .75f;
    // x, y, coverage for every vertex; groups of four retain Batch's quad indices.
    final float[] vertices;

    private UiRoundedGeometry(float[] vertices) { this.vertices = vertices; }

    static final class Cache {
        private final int byteBudget, entryLimit;
        private final LinkedHashMap<Key, UiRoundedGeometry> entries =
            new LinkedHashMap<Key, UiRoundedGeometry>(32, .75f, true);
        private final Key lookup = new Key();
        private final Builder builder = new Builder();
        private int bytes;
        private long builds;

        Cache() { this(1024 * 1024, 192); }
        Cache(int byteBudget, int entryLimit) { this.byteBudget = byteBudget; this.entryLimit = entryLimit; }

        UiRoundedGeometry get(float width, float height, float radius, float thickness, boolean border) {
            lookup.set(width, height, radius, thickness, border);
            UiRoundedGeometry geometry = entries.get(lookup);
            if (geometry != null) return geometry;
            builds++;
            geometry = builder.build(width, height, radius, thickness, border);
            int size = geometry.vertices.length * 4;
            if (size <= byteBudget && entryLimit > 0) {
                while (!entries.isEmpty() && (entries.size() >= entryLimit || bytes + size > byteBudget)) {
                    Iterator<Map.Entry<Key, UiRoundedGeometry>> iterator = entries.entrySet().iterator();
                    bytes -= iterator.next().getValue().vertices.length * 4;
                    iterator.remove();
                }
                Key key = new Key(); key.set(width, height, radius, thickness, border);
                entries.put(key, geometry); bytes += size;
            }
            return geometry;
        }

        int getBytes() { return bytes; }
        int getSize() { return entries.size(); }
        long getBuilds() { return builds; }
        void clear() { entries.clear(); bytes = 0; }
    }

    private static final class Key {
        int width, height, radius, thickness;
        boolean border;
        void set(float width, float height, float radius, float thickness, boolean border) {
            this.width = Float.floatToIntBits(width); this.height = Float.floatToIntBits(height);
            this.radius = Float.floatToIntBits(radius); this.thickness = Float.floatToIntBits(thickness);
            this.border = border;
        }
        @Override public int hashCode() {
            int hash = width * 31 + height;
            return ((hash * 31 + radius) * 31 + thickness) * 31 + (border ? 1 : 0);
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Key)) return false;
            Key key = (Key)other;
            return width == key.width && height == key.height && radius == key.radius
                && thickness == key.thickness && border == key.border;
        }
    }

    private static final class Builder {
        private final FloatArray output = new FloatArray(2048);
        private float[] a = new float[392], b = new float[392];

        UiRoundedGeometry build(float width, float height, float radius, float thickness, boolean border) {
            output.clear();
            float edge = Math.min(EDGE, Math.min(width, height) * .24f);
            if (!border || thickness >= Math.min(width, height) * .5f) {
                strip(-edge, -edge, width + 2 * edge, height + 2 * edge, radius + edge,
                    edge, edge, width - 2 * edge, height - 2 * edge, Math.max(0, radius - edge), 0, 1);
                fan(edge, edge, width - 2 * edge, height - 2 * edge, Math.max(0, radius - edge));
            } else {
                edge = Math.min(edge, thickness * .5f);
                float full = Math.max(edge, thickness - edge), fade = thickness + edge;
                strip(-edge, -edge, width + 2 * edge, height + 2 * edge, radius + edge,
                    edge, edge, width - 2 * edge, height - 2 * edge, Math.max(0, radius - edge), 0, 1);
                strip(edge, edge, width - 2 * edge, height - 2 * edge, Math.max(0, radius - edge),
                    full, full, width - 2 * full, height - 2 * full, Math.max(0, radius - full), 1, 1);
                strip(full, full, width - 2 * full, height - 2 * full, Math.max(0, radius - full),
                    fade, fade, width - 2 * fade, height - 2 * fade, Math.max(0, radius - fade), 1, 0);
            }
            return new UiRoundedGeometry(output.toArray());
        }

        private void vertex(float x, float y, float coverage) { output.add(x, y, coverage); }

        private void fan(float x, float y, float width, float height, float radius) {
            int points = UiRenderer.buildContour(a, x, y, width, height, radius, UiRenderer.cornerSteps(radius));
            float cx = x + width * .5f, cy = y + height * .5f;
            // Two adjacent triangles form one quad with exactly the same
            // diagonal and winding, halving the former degenerate fan quads.
            for (int i = 0; i < points; i += 2) {
                int first = i * 2, second = ((i + 1) % points) * 2, third = ((i + 2) % points) * 2;
                vertex(cx, cy, 1); vertex(a[first], a[first + 1], 1);
                vertex(a[second], a[second + 1], 1); vertex(a[third], a[third + 1], 1);
            }
        }

        private void strip(float ax, float ay, float aw, float ah, float ar,
                           float bx, float by, float bw, float bh, float br, float alphaA, float alphaB) {
            if (aw <= 0 || ah <= 0 || bw <= 0 || bh <= 0) return;
            int steps = UiRenderer.cornerSteps(Math.max(ar, br));
            int points = UiRenderer.buildContour(a, ax, ay, aw, ah, ar, steps);
            UiRenderer.buildContour(b, bx, by, bw, bh, br, steps);
            for (int i = 0; i < points; i++) {
                int p = i * 2, n = ((i + 1) % points) * 2;
                vertex(a[p], a[p + 1], alphaA); vertex(b[p], b[p + 1], alphaB);
                vertex(b[n], b[n + 1], alphaB); vertex(a[n], a[n + 1], alphaA);
            }
        }
    }
}
