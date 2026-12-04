package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.PixmapPacker;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntMap;

/**
 * Batched, antialiased UI primitives. Rounded rectangles use continuous
 * tessellated outlines with a one-pixel coverage fringe, so the straight and arc
 * edges share one contour without texture slices or shader switches. The renderer
 * must be created and disposed on the GL thread.
 */
public final class UiRenderer implements Disposable {
    private final Texture pixel;
    private final TextureRegion white;
    private final PixmapPacker atlas;
    private final float whiteU, whiteV;
    private final IntMap<Mask> fills = new IntMap<Mask>();
    private final IntMap<Mask> shadows = new IntMap<Mask>();
    private UiRoundedGeometry.Cache roundedCache = new UiRoundedGeometry.Cache();
    private float[] roundedVertices = new float[1024];
    private float[] contourA = new float[256];
    private float[] contourB = new float[256];
    private static final Color SHADOW = new Color(.06f, .08f, .14f, 1f);
    private static final float CORNER_AA = .75f;
    private static final float[] CORNER_START_ANGLES = {180, 270, 0, 90};
    private final float[] starX = new float[10], starY = new float[10];

    public UiRenderer() {
        // White geometry, line caps and ambient shadows share managed atlas
        // pages. Switching from an icon stroke to its surface no longer forces
        // an unrelated texture bind/Batch flush for every segment.
        atlas = new PixmapPacker(512, 512, Pixmap.Format.RGBA8888, 2, false);
        atlas.setPackToTexture(true);
        Pixmap image = new Pixmap(4, 4, Pixmap.Format.RGBA8888);
        image.setColor(Color.WHITE);
        image.fill();
        PixmapPacker.PixmapPackerRectangle region = atlas.pack("white", image);
        image.dispose();
        atlas.updatePageTextures(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear, false);
        pixel = atlas.getPage("white").getTexture();
        white = new TextureRegion(pixel, (int)region.getX() + 1, (int)region.getY() + 1, 2, 2);
        whiteU = (white.getU() + white.getU2()) * .5f;
        whiteV = (white.getV() + white.getV2()) * .5f;
    }

    public TextureRegion white() { return white; }

    public void rect(Batch batch, float x, float y, float width, float height, Color color, float alpha) {
        if (width <= 0 || height <= 0 || alpha <= 0) return;
        float saved = batch.getPackedColor();
        batch.setColor(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
        batch.draw(white, x, y, width, height);
        batch.setPackedColor(saved);
    }

    public void roundRect(Batch batch, float x, float y, float width, float height,
                          float radius, Color color, float alpha) {
        if (width <= 0 || height <= 0 || alpha <= 0) return;
        radius = Math.max(0, Math.min(radius, Math.min(width, height) * .5f));
        if (radius < .5f) { rect(batch, x, y, width, height, color, alpha); return; }
        drawRounded(batch, x, y, width, height, radius, 0, false, color, alpha);
    }

    /** Draws an actual transparent outline, preserving the content underneath. */
    public void border(Batch batch, float x, float y, float width, float height,
                       float radius, float thickness, Color color, float alpha) {
        if (width <= 0 || height <= 0 || alpha <= 0 || thickness <= 0) return;
        radius = Math.max(0, Math.min(radius, Math.min(width, height) * .5f));
        thickness = Math.min(thickness, Math.min(width, height) * .5f);
        drawRounded(batch, x, y, width, height, radius, thickness, true, color, alpha);
    }

    /** A low-opacity, soft ambient shadow with a small downward offset. */
    public void shadow(Batch batch, float x, float y, float width, float height, float radius, float alpha) {
        if (width <= 0 || height <= 0 || alpha <= 0) return;
        radius = Math.max(0, Math.min(radius, Math.min(width, height) * .5f));
        int key = Math.max(0, Math.round(radius));
        Mask mask = shadows.get(key);
        if (mask == null) { mask = makeMask(key, 0, true); shadows.put(key, mask); }
        drawMask(batch, mask, x - 9, y - 12, width + 18, height + 18, SHADOW, alpha * .13f);
    }

    public void line(Batch batch, float x1, float y1, float x2, float y2,
                     float thickness, Color color, float alpha) {
        if (thickness <= 0 || alpha <= 0) return;
        float dx = x2 - x1, dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < .001f) { roundRect(batch, x1 - thickness * .5f, y1 - thickness * .5f,
            thickness, thickness, thickness * .5f, color, alpha); return; }
        int key = Math.max(1, Math.round(thickness));
        Mask mask = fills.get(key);
        if (mask == null) { mask = makeMask(key * .5f, 0, false); fills.put(key, mask); }
        float saved = batch.getPackedColor();
        batch.setColor(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
        mask.patch.draw(batch, x1 - thickness * .5f, y1 - thickness * .5f,
            thickness * .5f, thickness * .5f, length + thickness, thickness,
            1, 1, MathUtils.atan2(dy, dx) * MathUtils.radiansToDegrees);
        batch.setPackedColor(saved);
    }

    /** A directional text-selection knob. The pointed corner stays attached to the text endpoint. */
    public void textHandle(Batch batch, float tipX, float tipY, float diameter, int side, Color color, float alpha) {
        if (diameter <= 0 || alpha <= 0) return;
        float radius = diameter * .5f;
        if (side == 0) {
            roundRect(batch, tipX - radius, tipY - diameter, diameter, diameter, radius, color, alpha);
            return;
        }
        int steps = Math.max(24, cornerSteps(radius) * 3);
        ensureContourCapacity(steps);
        float cx = tipX + (side < 0 ? -radius : radius), cy = tipY - radius;
        contourA[0] = tipX; contourA[1] = tipY;
        for (int i = 0; i <= steps; i++) {
            float angle = (90 + (side < 0 ? 270 : -270) * i / (float)steps) * MathUtils.degreesToRadians;
            contourA[(i + 1) * 2] = cx + MathUtils.cos(angle) * radius;
            contourA[(i + 1) * 2 + 1] = cy + MathUtils.sin(angle) * radius;
        }
        int points = steps + 2;
        // A single filled contour and an outward coverage fringe avoid seams
        // between a circle and its pointed attachment, including while fading.
        for (int i = 0; i < points; i++) {
            int p = i * 2, before = ((i + points - 1) % points) * 2, after = ((i + 1) % points) * 2;
            float ax = contourA[p] - contourA[before], ay = contourA[p + 1] - contourA[before + 1];
            float bx = contourA[after] - contourA[p], by = contourA[after + 1] - contourA[p + 1];
            float al = Math.max(.001f, (float)Math.sqrt(ax * ax + ay * ay));
            float bl = Math.max(.001f, (float)Math.sqrt(bx * bx + by * by));
            float direction = side < 0 ? 1 : -1;
            float nx = direction * (ay / al + by / bl), ny = -direction * (ax / al + bx / bl);
            float normal = Math.max(.001f, (float)Math.sqrt(nx * nx + ny * ny));
            nx /= normal; ny /= normal;
            float projection = Math.max(.45f, nx * direction * by / bl - ny * direction * bx / bl);
            contourB[p] = contourA[p] + nx * CORNER_AA / projection;
            contourB[p + 1] = contourA[p + 1] + ny * CORNER_AA / projection;
        }
        ensureRoundedCapacity(points * 40);
        float packed = Color.toFloatBits(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
        float clear = Color.toFloatBits(color.r, color.g, color.b, 0);
        int count = 0;
        for (int i = 0; i < points; i++) {
            int p = i * 2, n = ((i + 1) % points) * 2;
            count = putVertex(roundedVertices, count, cx, cy, packed);
            count = putVertex(roundedVertices, count, contourA[p], contourA[p + 1], packed);
            count = putVertex(roundedVertices, count, contourA[n], contourA[n + 1], packed);
            count = putVertex(roundedVertices, count, contourA[n], contourA[n + 1], packed);
            count = putVertex(roundedVertices, count, contourA[p], contourA[p + 1], packed);
            count = putVertex(roundedVertices, count, contourB[p], contourB[p + 1], clear);
            count = putVertex(roundedVertices, count, contourB[n], contourB[n + 1], clear);
            count = putVertex(roundedVertices, count, contourA[n], contourA[n + 1], packed);
        }
        batch.draw(pixel, roundedVertices, 0, count);
    }

    private void drawMask(Batch batch, Mask mask, float x, float y, float width,
                          float height, Color color, float alpha) {
        // NinePatch corners must never consume more than half of the target
        // dimension. Full-pill controls (for example, a 22px-high switch track
        // with radius 11) otherwise give the center slice a negative size and
        // distort the join at the top/bottom edges. Keep the rounded source
        // corners proportional while fitting them to this particular actor.
        float cornerX = fitCornerSize(mask.cornerSize, width);
        float cornerY = fitCornerSize(mask.cornerSize, height);
        mask.patch.setLeftWidth(cornerX);
        mask.patch.setRightWidth(cornerX);
        mask.patch.setTopHeight(cornerY);
        mask.patch.setBottomHeight(cornerY);
        float saved = batch.getPackedColor();
        batch.setColor(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
        mask.patch.draw(batch, x, y, width, height);
        batch.setPackedColor(saved);
    }

    /** Reuses exact shape geometry across position, color and opacity changes. */
    private void drawRounded(Batch batch, float x, float y, float width, float height,
                             float radius, float thickness, boolean border,
                             Color color, float alpha) {
        if (roundedCache == null) roundedCache = new UiRoundedGeometry.Cache();
        float[] geometry = roundedCache.get(width, height, radius, thickness, border).vertices;
        ensureRoundedCapacity(geometry.length / 3 * 5);
        float packed = Color.toFloatBits(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
        float clear = Color.toFloatBits(color.r, color.g, color.b, 0);
        int count = 0;
        for (int i = 0; i < geometry.length; i += 3) {
            count = putVertex(roundedVertices, count, x + geometry[i], y + geometry[i + 1],
                geometry[i + 2] == 0 ? clear : packed);
        }
        batch.draw(pixel, roundedVertices, 0, count);
    }

    /** Diagnostic counters; no GL queries or timing overhead are added to drawing. */
    public long getGeometryBuildCount() { return roundedCache == null ? 0 : roundedCache.getBuilds(); }
    public int getCachedGeometryBytes() { return roundedCache == null ? 0 : roundedCache.getBytes(); }

    static int cornerSteps(float radius) {
        return Math.max(8, Math.min(48, (int)Math.ceil(Math.max(1, radius) * .65f)));
    }

    static int buildContour(float[] points, float x, float y, float width,
                            float height, float radius, int steps) {
        radius = MathUtils.clamp(radius, 0, Math.min(width, height) * .5f);
        int count = 0;
        for (int corner = 0; corner < 4; corner++) {
            float cx = (corner == 0 || corner == 3) ? x + radius : x + width - radius;
            float cy = corner < 2 ? y + radius : y + height - radius;
            for (int i = 0; i <= steps; i++) {
                float angle = (CORNER_START_ANGLES[corner] + 90f * i / steps) * MathUtils.degreesToRadians;
                points[count++] = cx + MathUtils.cos(angle) * radius;
                points[count++] = cy + MathUtils.sin(angle) * radius;
            }
        }
        return count / 2;
    }

    private int putVertex(float[] vertices, int count, float x, float y, float color) {
        vertices[count++] = x;
        vertices[count++] = y;
        vertices[count++] = color;
        vertices[count++] = whiteU;
        vertices[count++] = whiteV;
        return count;
    }

    private void ensureRoundedCapacity(int required) {
        if (roundedVertices.length >= required) return;
        int capacity = roundedVertices.length;
        while (capacity < required) capacity *= 2;
        roundedVertices = new float[capacity];
    }

    private void ensureContourCapacity(int steps) {
        // Four corners, including both tangent endpoints, with x/y per
        // point. At 48 steps a contour needs 392 floats, not the initial 256.
        int required = (steps + 1) * 4 * 2;
        if (contourA.length < required) contourA = new float[Math.max(required, contourA.length * 2)];
        if (contourB.length < required) contourB = new float[Math.max(required, contourB.length * 2)];
    }

    static float fitCornerSize(float cornerSize, float targetSize) {
        return Math.min(Math.max(0, cornerSize), Math.max(0, targetSize) * .5f);
    }

    private Mask makeMask(float radius, float thickness, boolean shadow) {
        // Supersample rounded masks before linear filtering. Four samples per
        // logical pixel remove the visible stair-stepping on small controls and
        // remain inexpensive because masks are cached by radius/thickness.
        final int scale = 4;
        float padding = shadow ? 9 : 0;
        float corner = Math.max(1, Math.max(radius, thickness) + padding);
        int split = Math.max(1, (int) Math.ceil(corner * scale));
        int dimension = split * 2 + 2;
        float logicalSize = dimension / (float) scale;
        float half = logicalSize * .5f - padding;
        Pixmap image = new Pixmap(dimension, dimension, Pixmap.Format.RGBA8888);
        image.setBlending(Pixmap.Blending.None);
        java.nio.ByteBuffer pixels = image.getPixels().order(java.nio.ByteOrder.BIG_ENDIAN);
        for (int yy = 0; yy < dimension; yy++) {
            for (int xx = 0; xx < dimension; xx++) {
                float qx = Math.abs((xx + .5f) / scale - logicalSize * .5f) - half + radius;
                float qy = Math.abs((yy + .5f) / scale - logicalSize * .5f) - half + radius;
                float outer = (float) Math.sqrt(Math.max(qx, 0) * Math.max(qx, 0)
                    + Math.max(qy, 0) * Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - radius;
                float coverage;
                if (shadow) {
                    float distance = Math.max(0, outer);
                    coverage = (float) Math.exp(-distance * distance / 14f);
                    if (distance > 8.5f) coverage = 0;
                } else {
                    // Coverage spans a logical output pixel. A 1/scale-wide
                    // transition only looks smooth at atlas size; when the
                    // 4x texture shrinks it aliases the same hard edge again.
                    coverage = MathUtils.clamp(.5f - outer, 0, 1);
                    if (thickness > 0) coverage *= MathUtils.clamp(.5f + outer + thickness, 0, 1);
                }
                pixels.putInt((yy * dimension + xx) * 4, 0xFFFFFF00 | Math.round(coverage * 255));
            }
        }
        // Extrude one pixel explicitly so linear sampling can never reach a
        // neighboring mask, while packToTexture can upload just the new region.
        Pixmap padded = new Pixmap(dimension + 2, dimension + 2, Pixmap.Format.RGBA8888);
        padded.setBlending(Pixmap.Blending.None);
        padded.drawPixmap(image, 1, 1);
        padded.drawPixmap(image, 0, 0, 1, dimension, 0, 1, 1, dimension);
        padded.drawPixmap(image, dimension - 1, 0, 1, dimension, dimension + 1, 1, 1, dimension);
        padded.drawPixmap(image, 0, 0, dimension, 1, 1, 0, dimension, 1);
        padded.drawPixmap(image, 0, dimension - 1, dimension, 1, 1, dimension + 1, dimension, 1);
        padded.drawPixel(0, 0, image.getPixel(0, 0));
        padded.drawPixel(dimension + 1, 0, image.getPixel(dimension - 1, 0));
        padded.drawPixel(0, dimension + 1, image.getPixel(0, dimension - 1));
        padded.drawPixel(dimension + 1, dimension + 1, image.getPixel(dimension - 1, dimension - 1));
        String name = (shadow ? "shadow-" : "line-") + (shadow ? Math.round(radius) : Math.round(radius * 2));
        // Very large application-defined strokes/shadows should not grow atlas
        // page dimensions, and remain a separately managed texture.
        if (padded.getWidth() + 4 > atlas.getPageWidth()) {
            Texture texture = new Texture(new com.badlogic.gdx.graphics.glutils.PixmapTextureData(
                image, image.getFormat(), false, false, true));
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            padded.dispose();
            return mask(texture, new TextureRegion(texture), split, true, image);
        }
        PixmapPacker.PixmapPackerRectangle packed = atlas.pack(name, padded);
        padded.dispose();
        image.dispose();
        atlas.updatePageTextures(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear, false);
        Texture texture = atlas.getPage(name).getTexture();
        return mask(texture, new TextureRegion(texture, (int)packed.getX() + 1, (int)packed.getY() + 1, dimension, dimension), split, false, null);
    }

    private Mask mask(Texture texture, TextureRegion region, int split, boolean owned, Pixmap retained) {
        NinePatch patch = new NinePatch(region, split, split, split, split);
        float logicalCorner = split / 4f;
        patch.setLeftWidth(logicalCorner);
        patch.setRightWidth(logicalCorner);
        patch.setTopHeight(logicalCorner);
        patch.setBottomHeight(logicalCorner);
        patch.setMiddleWidth(1);
        patch.setMiddleHeight(1);
        return new Mask(texture, patch, logicalCorner, owned, retained);
    }

    public void icon(Batch batch, UiIcon icon, float x, float y, float size, Color color, float alpha) {
        if (icon == null || size <= 0 || alpha <= 0) return;
        float stroke = Math.max(1.25f, size / 13.5f);
        switch (icon) {
            case PLUS: seg(batch,x,y,size,5,12,19,12,stroke,color,alpha); seg(batch,x,y,size,12,5,12,19,stroke,color,alpha); break;
            case MINUS: seg(batch,x,y,size,5,12,19,12,stroke,color,alpha); break;
            case CHECK: seg(batch,x,y,size,5,12,10,17,stroke,color,alpha); seg(batch,x,y,size,10,17,20,7,stroke,color,alpha); break;
            case CLOSE: seg(batch,x,y,size,6,6,18,18,stroke,color,alpha); seg(batch,x,y,size,6,18,18,6,stroke,color,alpha); break;
            case MAXIMIZE: box(batch,x,y,size,5,5,14,14,stroke,color,alpha); break;
            case RESTORE:
                seg(batch,x,y,size,8,6,19,6,stroke,color,alpha); seg(batch,x,y,size,19,6,19,17,stroke,color,alpha);
                seg(batch,x,y,size,19,17,16,17,stroke,color,alpha); seg(batch,x,y,size,16,17,16,20,stroke,color,alpha);
                seg(batch,x,y,size,16,20,5,20,stroke,color,alpha); seg(batch,x,y,size,5,20,5,9,stroke,color,alpha);
                seg(batch,x,y,size,5,9,8,9,stroke,color,alpha); seg(batch,x,y,size,8,9,8,6,stroke,color,alpha); break;
            case STAR: case STAR_FILLED: star(batch, x, y, size, stroke, color, alpha, icon == UiIcon.STAR_FILLED); break;
            case EDIT:
                seg(batch,x,y,size,4,20,18,6,stroke*1.25f,color,alpha);
                seg(batch,x,y,size,18,6,21,9,stroke*1.25f,color,alpha);
                seg(batch,x,y,size,21,9,7,23,stroke*1.25f,color,alpha);
                seg(batch,x,y,size,4,20,3,22,stroke*1.25f,color,alpha);
                seg(batch,x,y,size,3,22,7,23,stroke*1.25f,color,alpha); break;
            case CHEVRON_DOWN: seg(batch,x,y,size,6,9,12,15,stroke,color,alpha); seg(batch,x,y,size,12,15,18,9,stroke,color,alpha); break;
            case CHEVRON_RIGHT: seg(batch,x,y,size,9,6,15,12,stroke,color,alpha); seg(batch,x,y,size,15,12,9,18,stroke,color,alpha); break;
            case CHEVRON_LEFT: seg(batch,x,y,size,15,6,9,12,stroke,color,alpha); seg(batch,x,y,size,9,12,15,18,stroke,color,alpha); break;
            case SEARCH: circle(batch,x,y,size,10.5f,10.5f,6.5f,stroke,color,alpha); seg(batch,x,y,size,15.5f,15.5f,21,21,stroke,color,alpha); break;
            case GRID: case COMPONENTS:
                box(batch,x,y,size,4,4,6,6,stroke,color,alpha); box(batch,x,y,size,14,4,6,6,stroke,color,alpha);
                box(batch,x,y,size,4,14,6,6,stroke,color,alpha); box(batch,x,y,size,14,14,6,6,stroke,color,alpha); break;
            case CODE:
                seg(batch,x,y,size,8,6,2,12,stroke,color,alpha); seg(batch,x,y,size,2,12,8,18,stroke,color,alpha);
                seg(batch,x,y,size,16,6,22,12,stroke,color,alpha); seg(batch,x,y,size,22,12,16,18,stroke,color,alpha);
                seg(batch,x,y,size,14,4,10,20,stroke,color,alpha); break;
            case TYPE:
                seg(batch,x,y,size,4,5,20,5,stroke,color,alpha); seg(batch,x,y,size,12,5,12,20,stroke,color,alpha);
                seg(batch,x,y,size,8,20,16,20,stroke,color,alpha); break;
            case LAYOUT:
                box(batch,x,y,size,3,4,18,16,stroke,color,alpha); seg(batch,x,y,size,3,9,21,9,stroke,color,alpha);
                seg(batch,x,y,size,9,9,9,20,stroke,color,alpha); break;
            case COPY:
                box(batch,x,y,size,8,8,12,13,stroke,color,alpha); seg(batch,x,y,size,4,16,4,3,stroke,color,alpha);
                seg(batch,x,y,size,4,3,16,3,stroke,color,alpha); break;
            case ARROW_RIGHT:
                seg(batch,x,y,size,4,12,20,12,stroke,color,alpha); seg(batch,x,y,size,14,6,20,12,stroke,color,alpha);
                seg(batch,x,y,size,20,12,14,18,stroke,color,alpha); break;
            case EXTERNAL:
                seg(batch,x,y,size,13,4,20,4,stroke,color,alpha); seg(batch,x,y,size,20,4,20,11,stroke,color,alpha);
                seg(batch,x,y,size,20,4,10,14,stroke,color,alpha); seg(batch,x,y,size,9,5,4,5,stroke,color,alpha);
                seg(batch,x,y,size,4,5,4,20,stroke,color,alpha); seg(batch,x,y,size,4,20,19,20,stroke,color,alpha);
                seg(batch,x,y,size,19,20,19,15,stroke,color,alpha); break;
            case INFO:
                circle(batch,x,y,size,12,12,9,stroke,color,alpha); seg(batch,x,y,size,12,11,12,17,stroke,color,alpha);
                dot(batch,x,y,size,12,7,1,color,alpha); break;
            case WARNING:
                seg(batch,x,y,size,12,3,22,20,stroke,color,alpha); seg(batch,x,y,size,22,20,2,20,stroke,color,alpha);
                seg(batch,x,y,size,2,20,12,3,stroke,color,alpha); seg(batch,x,y,size,12,9,12,14,stroke,color,alpha);
                dot(batch,x,y,size,12,17,1,color,alpha); break;
            case FOLDER:
                seg(batch,x,y,size,3,7,3,20,stroke,color,alpha); seg(batch,x,y,size,3,20,21,20,stroke,color,alpha);
                seg(batch,x,y,size,21,20,21,7,stroke,color,alpha); seg(batch,x,y,size,21,7,11,7,stroke,color,alpha);
                seg(batch,x,y,size,11,7,9,4,stroke,color,alpha); seg(batch,x,y,size,9,4,3,4,stroke,color,alpha);
                seg(batch,x,y,size,3,4,3,7,stroke,color,alpha); break;
            case FILE:
                seg(batch,x,y,size,5,3,14,3,stroke,color,alpha); seg(batch,x,y,size,14,3,20,9,stroke,color,alpha);
                seg(batch,x,y,size,20,9,20,21,stroke,color,alpha); seg(batch,x,y,size,20,21,5,21,stroke,color,alpha);
                seg(batch,x,y,size,5,21,5,3,stroke,color,alpha); seg(batch,x,y,size,14,3,14,9,stroke,color,alpha);
                seg(batch,x,y,size,14,9,20,9,stroke,color,alpha); break;
            case MORE:
                dot(batch,x,y,size,5,12,1.5f,color,alpha); dot(batch,x,y,size,12,12,1.5f,color,alpha);
                dot(batch,x,y,size,19,12,1.5f,color,alpha); break;
            case SUN:
                circle(batch,x,y,size,12,12,4,stroke,color,alpha);
                for (int i=0;i<8;i++) { float a=i*MathUtils.PI/4; seg(batch,x,y,size,12+MathUtils.cos(a)*8,12+MathUtils.sin(a)*8,12+MathUtils.cos(a)*10,12+MathUtils.sin(a)*10,stroke,color,alpha); } break;
            case MOON:
                arc(batch,x,y,size,12,12,9,40,320,stroke,color,alpha);
                arc(batch,x,y,size,16.5f,8.2f,7.5f,70,251,stroke,color,alpha); break;
            case SETTINGS:
                for (int i=0;i<8;i++) { float a=i*MathUtils.PI/4; seg(batch,x,y,size,12+MathUtils.cos(a)*7,12+MathUtils.sin(a)*7,12+MathUtils.cos(a)*10,12+MathUtils.sin(a)*10,stroke*2,color,alpha); }
                circle(batch,x,y,size,12,12,7,stroke,color,alpha); circle(batch,x,y,size,12,12,2.5f,stroke,color,alpha); break;
            case SLIDERS:
                seg(batch,x,y,size,5,3,5,21,stroke,color,alpha); seg(batch,x,y,size,12,3,12,21,stroke,color,alpha);
                seg(batch,x,y,size,19,3,19,21,stroke,color,alpha);
                seg(batch,x,y,size,3,8,7,8,stroke*2,color,alpha); seg(batch,x,y,size,10,16,14,16,stroke*2,color,alpha);
                seg(batch,x,y,size,17,9,21,9,stroke*2,color,alpha); break;
            case PLAY:
                seg(batch,x,y,size,7,4,20,12,stroke,color,alpha); seg(batch,x,y,size,20,12,7,20,stroke,color,alpha);
                seg(batch,x,y,size,7,20,7,4,stroke,color,alpha); break;
            case TERMINAL:
                box(batch,x,y,size,2,4,20,16,stroke,color,alpha); seg(batch,x,y,size,6,8,10,12,stroke,color,alpha);
                seg(batch,x,y,size,10,12,6,16,stroke,color,alpha); seg(batch,x,y,size,13,16,18,16,stroke,color,alpha); break;
            case REFRESH:
                arc(batch,x,y,size,12,12,8,40,330,stroke,color,alpha); seg(batch,x,y,size,19,4,19,10,stroke,color,alpha);
                seg(batch,x,y,size,19,10,13,10,stroke,color,alpha); break;
            case BELL:
                arc(batch,x,y,size,12,10,6,180,360,stroke,color,alpha); seg(batch,x,y,size,6,10,6,16,stroke,color,alpha);
                seg(batch,x,y,size,18,10,18,16,stroke,color,alpha); seg(batch,x,y,size,4,18,20,18,stroke,color,alpha);
                seg(batch,x,y,size,6,16,4,18,stroke,color,alpha); seg(batch,x,y,size,18,16,20,18,stroke,color,alpha);
                arc(batch,x,y,size,12,19,2,0,180,stroke,color,alpha); break;
            case PALETTE:
                circle(batch,x,y,size,12,12,9,stroke,color,alpha);
                dot(batch,x,y,size,8,8,1.3f,color,alpha); dot(batch,x,y,size,14,7,1.3f,color,alpha);
                dot(batch,x,y,size,17,12,1.3f,color,alpha); dot(batch,x,y,size,8,15,1.3f,color,alpha); break;
            case COMMAND:
                box(batch,x,y,size,7,7,10,10,stroke,color,alpha);
                circle(batch,x,y,size,5,5,2.5f,stroke,color,alpha); circle(batch,x,y,size,19,5,2.5f,stroke,color,alpha);
                circle(batch,x,y,size,5,19,2.5f,stroke,color,alpha); circle(batch,x,y,size,19,19,2.5f,stroke,color,alpha); break;
            case GITHUB:
                circle(batch,x,y,size,12,12,9,stroke,color,alpha); arc(batch,x,y,size,12,11,5,180,360,stroke,color,alpha);
                seg(batch,x,y,size,7,11,7,6,stroke,color,alpha); seg(batch,x,y,size,7,6,10,8,stroke,color,alpha);
                seg(batch,x,y,size,17,11,17,6,stroke,color,alpha); seg(batch,x,y,size,17,6,14,8,stroke,color,alpha);
                seg(batch,x,y,size,10,16,10,21,stroke,color,alpha); seg(batch,x,y,size,14,16,14,21,stroke,color,alpha); break;
            default: break;
        }
    }

    private void seg(Batch batch,float x,float y,float size,float x1,float y1,float x2,float y2,float stroke,Color c,float a) {
        float s=size/24;
        line(batch,x+x1*s,y+(24-y1)*s,x+x2*s,y+(24-y2)*s,stroke,c,a);
    }
    private void box(Batch batch,float x,float y,float size,float bx,float by,float w,float h,float stroke,Color c,float a) {
        float s=size/24;
        border(batch,x+bx*s,y+(24-by-h)*s,w*s,h*s,1.5f,stroke,c,a);
    }
    private void dot(Batch batch,float x,float y,float size,float cx,float cy,float radius,Color c,float a) {
        float s=size/24;
        roundRect(batch,x+(cx-radius)*s,y+(24-cy-radius)*s,radius*2*s,radius*2*s,radius*s,c,a);
    }
    private void circle(Batch batch,float x,float y,float size,float cx,float cy,float radius,float stroke,Color c,float a) {
        arc(batch,x,y,size,cx,cy,radius,0,360,stroke,c,a);
    }
    private void arc(Batch batch,float x,float y,float size,float cx,float cy,float radius,float start,float end,float stroke,Color c,float a) {
        int count=Math.max(4,Math.round((end-start)/15));
        float lastX=cx+MathUtils.cosDeg(start)*radius, lastY=cy+MathUtils.sinDeg(start)*radius;
        for(int i=1;i<=count;i++) {
            float angle=start+(end-start)*i/count;
            float nextX=cx+MathUtils.cosDeg(angle)*radius, nextY=cy+MathUtils.sinDeg(angle)*radius;
            seg(batch,x,y,size,lastX,lastY,nextX,nextY,stroke,c,a);
            lastX=nextX; lastY=nextY;
        }
    }

    private void star(Batch batch, float x, float y, float size, float stroke, Color color, float alpha, boolean filled) {
        float scale = size / 24f;
        float[] px = starX, py = starY;
        for (int i = 0; i < 10; i++) {
            float radius = (i & 1) == 0 ? 9.3f : 4.1f;
            float angle = -90f + i * 36f;
            px[i] = x + (12 + MathUtils.cosDeg(angle) * radius) * scale;
            py[i] = y + (12 + MathUtils.sinDeg(angle) * radius) * scale;
        }
        if (filled) {
            ensureRoundedCapacity(10 * 20);
            int count = 0;
            float packed = Color.toFloatBits(color.r, color.g, color.b, color.a * MathUtils.clamp(alpha, 0, 1));
            float cx = x + 12 * scale, cy = y + 12 * scale;
            for (int i = 0; i < 10; i++) {
                int next = (i + 1) % 10;
                count = putVertex(roundedVertices, count, cx, cy, packed);
                count = putVertex(roundedVertices, count, px[i], py[i], packed);
                count = putVertex(roundedVertices, count, px[next], py[next], packed);
                count = putVertex(roundedVertices, count, px[next], py[next], packed);
            }
            batch.draw(pixel, roundedVertices, 0, count);
        } else {
            for (int i = 0; i < 10; i++) {
                int next = (i + 1) % 10;
                line(batch, px[i], py[i], px[next], py[next], stroke, color, alpha);
            }
        }
    }

    @Override public void dispose() {
        for (Mask mask : fills.values()) mask.dispose();
        for (Mask mask : shadows.values()) mask.dispose();
        for (PixmapPacker.Page page : atlas.getPages()) if (page.getTexture() != null) page.getTexture().dispose();
        atlas.dispose();
        fills.clear(); shadows.clear();
        roundedCache.clear();
    }

    private static final class Mask {
        final Texture texture;
        final NinePatch patch;
        final float cornerSize;
        final boolean owned;
        final Pixmap retained;
        Mask(Texture texture, NinePatch patch, float cornerSize, boolean owned, Pixmap retained) {
            this.texture=texture;
            this.patch=patch;
            this.cornerSize=cornerSize;
            this.owned=owned;
            this.retained=retained;
        }
        void dispose() { if (owned) { texture.dispose(); if (retained != null) retained.dispose(); } }
    }
}
