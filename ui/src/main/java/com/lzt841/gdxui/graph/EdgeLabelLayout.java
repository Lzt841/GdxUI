package com.lzt841.gdxui.graph;

/** Pure geometry for placing horizontal labels beside cubic graph edges. */
final class EdgeLabelLayout {
    private static final float NODE_GAP = 7f;

    private EdgeLabelLayout() { }

    /** One connection's exact geometry key; the owner versions its shared obstacle coordinates. */
    static final class Cache {
        private final float[] key = new float[15];
        private long obstacleRevision;
        private int obstacleCount;
        private boolean initialized;
        private Placement placement;
        private long layoutCount;

        Placement place(long revision, float[] curve, float[] obstacles, int count,
                        float width, float height, float minX, float minY, float maxX, float maxY, float gap) {
            boolean matches = initialized && obstacleRevision == revision && obstacleCount == count
                && key[8] == width && key[9] == height && key[10] == minX && key[11] == minY
                && key[12] == maxX && key[13] == maxY && key[14] == gap;
            for (int i = 0; matches && i < 8; i++) matches = key[i] == curve[i];
            if (matches) return placement;
            System.arraycopy(curve, 0, key, 0, 8);
            key[8] = width; key[9] = height; key[10] = minX; key[11] = minY;
            key[12] = maxX; key[13] = maxY; key[14] = gap;
            obstacleRevision = revision; obstacleCount = count; initialized = true;
            placement = EdgeLabelLayout.place(curve[0], curve[1], curve[2], curve[3], curve[4], curve[5], curve[6], curve[7],
                obstacles, count, width, height, minX, minY, maxX, maxY, gap);
            layoutCount++;
            return placement;
        }

        long layoutCount() { return layoutCount; }
    }

    static Placement place(float sx, float sy, float c1x, float c1y, float c2x, float c2y,
                           float ex, float ey, float fromX, float fromY, float fromWidth, float fromHeight,
                           float toX, float toY, float toWidth, float toHeight,
                           float labelWidth, float labelHeight) {
        Placement placement = place(sx, sy, c1x, c1y, c2x, c2y, ex, ey,
            new float[] {fromX, fromY, fromWidth, fromHeight, toX, toY, toWidth, toHeight}, 2,
            labelWidth, labelHeight, -Float.MAX_VALUE * .25f, -Float.MAX_VALUE * .25f,
            Float.MAX_VALUE * .25f, Float.MAX_VALUE * .25f, NODE_GAP);
        // Older diagram renderers only consume the center and require a
        // placement even when their route is entirely hidden inside a node.
        if (placement != null) return placement;
        return new Placement((sx + ex) * .5f,
            Math.max(fromY + fromHeight, toY + toHeight) + NODE_GAP + Math.max(1, labelHeight) * .5f);
    }

    /** Places a chip inside a viewport while avoiding every node, not just the edge endpoints. */
    static Placement place(float sx, float sy, float c1x, float c1y, float c2x, float c2y, float ex, float ey,
                           float[] obstacles, int obstacleCount, float labelWidth, float labelHeight,
                           float minX, float minY, float maxX, float maxY, float gap) {
        float boxWidth = Math.max(1, labelWidth), boxHeight = Math.max(1, labelHeight);
        if (boxWidth > maxX - minX || boxHeight > maxY - minY) return null;
        float[] offsets = {0, boxHeight * .5f + gap, boxHeight * .5f + gap * 2.5f, boxHeight * .5f + gap * 5,
            boxHeight * .5f + gap * 8, boxHeight * .5f + gap * 13, boxHeight * .5f + gap * 20,
            boxHeight * .5f + gap * 30, boxHeight * .5f + gap * 42};
        float bestX = 0, bestY = 0;
        float bestScore = Float.POSITIVE_INFINITY;
        // Avoid the endpoint tangents, where the curve is still inside the
        // port/card transition. Sampling also works for reverse and vertical
        // edges without relying on their screen orientation.
        for (int sample = 0; sample <= 24; sample++) {
            float t = .26f + sample * .02f;
            float pointX = pointX(sx, c1x, c2x, ex, t);
            float pointY = pointY(sy, c1y, c2y, ey, t);
            float tangentX = tangentX(sx, c1x, c2x, ex, t);
            float tangentY = tangentY(sy, c1y, c2y, ey, t);
            float length = (float)Math.sqrt(tangentX * tangentX + tangentY * tangentY);
            if (length < .001f) {
                float beforeT = Math.max(0, t - .01f), afterT = Math.min(1, t + .01f);
                tangentX = pointX(sx, c1x, c2x, ex, afterT) - pointX(sx, c1x, c2x, ex, beforeT);
                tangentY = pointY(sy, c1y, c2y, ey, afterT) - pointY(sy, c1y, c2y, ey, beforeT);
                length = (float)Math.sqrt(tangentX * tangentX + tangentY * tangentY);
            }
            if (length < .001f) {
                tangentX = ex - sx;
                tangentY = ey - sy;
                length = Math.max(.001f, (float)Math.sqrt(tangentX * tangentX + tangentY * tangentY));
            }
            float normalX = -tangentY / length;
            float normalY = tangentX / length;
            for (int side = -1; side <= 1; side += 2) {
                for (float offset : offsets) {
                    float cx = Math.max(minX + boxWidth * .5f, Math.min(maxX - boxWidth * .5f, pointX + normalX * offset * side));
                    float cy = Math.max(minY + boxHeight * .5f, Math.min(maxY - boxHeight * .5f, pointY + normalY * offset * side));
                    if (overlapsAny(cx, cy, boxWidth, boxHeight, obstacles, obstacleCount, gap)) continue;
                    if (offset > 0 && crossesAny(pointX, pointY, cx, cy, obstacles, obstacleCount)) continue;
                    float score = (float)Math.hypot(cx - pointX, cy - pointY) + Math.abs(t - .5f) * gap * 5;
                    if (score < bestScore) {
                        bestScore = score;
                        bestX = cx; bestY = cy;
                    }
                }
            }
        }
        // There is always free space sufficiently far from finite node bounds;
        // this fallback handles unusually wide labels and tightly packed nodes.
        if (bestScore == Float.POSITIVE_INFINITY) {
            float pointX = pointX(sx, c1x, c2x, ex, .5f), pointY = pointY(sy, c1y, c2y, ey, .5f);
            float top = pointY, bottom = pointY, left = pointX, right = pointX;
            for (int i = 0; i < obstacleCount; i++) {
                int p = i * 4;
                left = Math.min(left, obstacles[p]); right = Math.max(right, obstacles[p] + obstacles[p + 2]);
                bottom = Math.min(bottom, obstacles[p + 1]); top = Math.max(top, obstacles[p + 1] + obstacles[p + 3]);
            }
            // The unbounded compatibility path can always leave the node union.
            float[] candidates = {pointX, top + gap + boxHeight * .5f, pointX, bottom - gap - boxHeight * .5f,
                left - gap - boxWidth * .5f, pointY, right + gap + boxWidth * .5f, pointY};
            for (int i = 0; i < candidates.length; i += 2) {
                float cx = candidates[i], cy = candidates[i + 1];
                if (cx - boxWidth * .5f < minX || cx + boxWidth * .5f > maxX
                    || cy - boxHeight * .5f < minY || cy + boxHeight * .5f > maxY) continue;
                if (!overlapsAny(cx, cy, boxWidth, boxHeight, obstacles, obstacleCount, gap)) {
                    Placement placement = anchored(cx, cy, boxWidth, boxHeight,
                        sx, sy, c1x, c1y, c2x, c2y, ex, ey, obstacles, obstacleCount);
                    if (placement != null) return placement;
                }
            }
            // A densely filled/very small viewport has no safe chip location.
            // Keep its label in the model/editor instead of painting over nodes.
            return null;
        }
        return anchored(bestX, bestY, boxWidth, boxHeight, sx, sy, c1x, c1y, c2x, c2y, ex, ey, obstacles, obstacleCount);
    }

    private static boolean overlapsAny(float cx, float cy, float width, float height,
                                       float[] obstacles, int count, float gap) {
        for (int i = 0; i < count; i++) {
            int p = i * 4;
            if (overlapsNode(cx, cy, width, height, obstacles[p], obstacles[p + 1], obstacles[p + 2], obstacles[p + 3], gap)) return true;
        }
        return false;
    }

    /** Finds the nearest point on the actual routed curve for a detached chip's leader. */
    private static Placement anchored(float cx, float cy, float width, float height,
                                      float sx, float sy, float c1x, float c1y, float c2x, float c2y, float ex, float ey,
                                      float[] obstacles, int obstacleCount) {
        float ax = sx, ay = sy, lx = sx, ly = sy, minimum = Float.POSITIVE_INFINITY;
        for (int i = 1; i <= 48; i++) {
            float t = i / 48f, px = pointX(sx, c1x, c2x, ex, t), py = pointY(sy, c1y, c2y, ey, t);
            float dx = px - lx, dy = py - ly, length = dx * dx + dy * dy;
            float u = length == 0 ? 0 : Math.max(0, Math.min(1, ((cx - lx) * dx + (cy - ly) * dy) / length));
            float nx = lx + dx * u, ny = ly + dy * u, distance = (cx - nx) * (cx - nx) + (cy - ny) * (cy - ny);
            if (distance < minimum && !crossesAny(nx, ny, cx, cy, obstacles, obstacleCount)) { minimum = distance; ax = nx; ay = ny; }
            lx = px; ly = py;
        }
        // A leader through a card would associate the chip with the wrong
        // object. A bounded renderer can omit the chip while retaining its
        // underlying editable edge instead.
        return minimum == Float.POSITIVE_INFINITY ? null : new Placement(cx, cy, ax, ay, width, height);
    }

    private static boolean crossesAny(float x1, float y1, float x2, float y2, float[] obstacles, int count) {
        for (int i = 0; i < count; i++) {
            int p = i * 4;
            if (crossesNode(x1, y1, x2, y2, obstacles[p], obstacles[p + 1], obstacles[p + 2], obstacles[p + 3])) return true;
        }
        return false;
    }

    /** Segment/box interior intersection; touching a node border alone is allowed. */
    static boolean crossesNode(float x1, float y1, float x2, float y2, float x, float y, float width, float height) {
        float minX = x + .01f, maxX = x + width - .01f, minY = y + .01f, maxY = y + height - .01f;
        float dx = x2 - x1, dy = y2 - y1, enter = 0, leave = 1;
        if (Math.abs(dx) < .00001f) { if (x1 < minX || x1 > maxX) return false; }
        else {
            float a = (minX - x1) / dx, b = (maxX - x1) / dx;
            enter = Math.max(enter, Math.min(a, b)); leave = Math.min(leave, Math.max(a, b));
        }
        if (Math.abs(dy) < .00001f) { if (y1 < minY || y1 > maxY) return false; }
        else {
            float a = (minY - y1) / dy, b = (maxY - y1) / dy;
            enter = Math.max(enter, Math.min(a, b)); leave = Math.min(leave, Math.max(a, b));
        }
        return enter < leave && leave > 0 && enter < 1;
    }

    static boolean overlapsNode(float centerX, float centerY, float width, float height,
                                float nodeX, float nodeY, float nodeWidth, float nodeHeight, float gap) {
        float left = centerX - width * .5f, right = centerX + width * .5f;
        float bottom = centerY - height * .5f, top = centerY + height * .5f;
        return right > nodeX - gap && left < nodeX + nodeWidth + gap
            && top > nodeY - gap && bottom < nodeY + nodeHeight + gap;
    }

    private static float pointX(float sx, float c1x, float c2x, float ex, float t) {
        float inv = 1 - t;
        float inv2 = inv * inv, t2 = t * t;
        return inv2 * inv * sx + 3 * inv2 * t * c1x + 3 * inv * t2 * c2x + t2 * t * ex;
    }

    private static float pointY(float sy, float c1y, float c2y, float ey, float t) {
        float inv = 1 - t;
        float inv2 = inv * inv, t2 = t * t;
        return inv2 * inv * sy + 3 * inv2 * t * c1y + 3 * inv * t2 * c2y + t2 * t * ey;
    }

    private static float tangentX(float sx, float c1x, float c2x, float ex, float t) {
        float inv = 1 - t;
        return 3 * inv * inv * (c1x - sx) + 6 * inv * t * (c2x - c1x) + 3 * t * t * (ex - c2x);
    }

    private static float tangentY(float sy, float c1y, float c2y, float ey, float t) {
        float inv = 1 - t;
        return 3 * inv * inv * (c1y - sy) + 6 * inv * t * (c2y - c1y) + 3 * t * t * (ey - c2y);
    }

    static final class Placement {
        final float centerX, centerY;
        final float anchorX, anchorY, leaderX, leaderY;
        final boolean detached;
        Placement(float centerX, float centerY) {
            this.centerX = centerX; this.centerY = centerY;
            anchorX = leaderX = centerX; anchorY = leaderY = centerY; detached = false;
        }
        Placement(float cx, float cy, float ax, float ay, float width, float height) {
            centerX = cx; centerY = cy; anchorX = ax; anchorY = ay;
            float dx = ax - cx, dy = ay - cy;
            detached = Math.abs(dx) > width * .5f + 1 || Math.abs(dy) > height * .5f + 1;
            float ratio = Math.min(Math.abs(dx) < .00001f ? Float.POSITIVE_INFINITY : width * .5f / Math.abs(dx),
                Math.abs(dy) < .00001f ? Float.POSITIVE_INFINITY : height * .5f / Math.abs(dy));
            leaderX = detached ? cx + dx * ratio : ax; leaderY = detached ? cy + dy * ratio : ay;
        }
    }
}
