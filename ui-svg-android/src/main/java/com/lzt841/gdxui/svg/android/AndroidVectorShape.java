package com.lzt841.gdxui.svg.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Build;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.utils.FloatArray;
import java.nio.ByteOrder;

/** One immutable, clipped fill or expanded stroke, plus its cached path mesh. */
final class AndroidVectorShape {
    final Path path;
    final RectF bounds = new RectF();
    final int color;
    final boolean evenOdd;
    private final int paintWidth, paintHeight;
    private int[] paintPixels;
    private Texture paintTexture;
    private Pixmap paintBacking;
    private float flatness = Float.POSITIVE_INFINITY;
    private float[] triangles;
    long paintUploads;

    AndroidVectorShape(Path path, Paint paint, Matrix matrix) {
        this.path = path;
        path.computeBounds(bounds, true);
        evenOdd = path.getFillType() == Path.FillType.EVEN_ODD;
        color = paint.getColor();
        if (paint.getShader() == null) { paintWidth = paintHeight = 0; return; }
        // Only the fill field is sampled; its silhouette always remains GPU
        // geometry. Shader evaluation uses the actual native paint/matrix,
        // retaining gradient stops, focal points, tile modes and local matrices.
        float scale = Math.min(2f, 512f / Math.max(bounds.width(), bounds.height()));
        paintWidth = Math.max(2, (int)Math.ceil(bounds.width() * scale));
        paintHeight = Math.max(2, (int)Math.ceil(bounds.height() * scale));
        Bitmap pixels = Bitmap.createBitmap(paintWidth, paintHeight, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(pixels);
            canvas.scale(paintWidth / bounds.width(), paintHeight / bounds.height());
            canvas.translate(-bounds.left, -bounds.top);
            canvas.concat(matrix);
            Paint fill = new Paint(paint);
            fill.setStyle(Paint.Style.FILL); fill.setPathEffect(null);
            canvas.drawPaint(fill);
            paintPixels = new int[paintWidth * paintHeight];
            pixels.getPixels(paintPixels, 0, paintWidth, 0, 0, paintWidth, paintHeight);
            for (int i = 0; i < paintPixels.length; i++) {
                int argb = paintPixels[i];
                paintPixels[i] = (argb << 8) | (argb >>> 24);
            }
        } finally { pixels.recycle(); }
    }

    boolean hasPaintTexture() { return paintWidth > 0; }
    int sampledPixelCount() { return paintWidth * paintHeight; }
    Texture paintTexture() {
        if (paintTexture != null) return paintTexture;
        Pixmap pixels = new Pixmap(paintWidth, paintHeight, Pixmap.Format.RGBA8888);
        try {
            // A bulk native-buffer copy avoids one Pixmap JNI drawPixel call
            // per sample (up to 262144 calls for a single large gradient).
            pixels.getPixels().duplicate().order(ByteOrder.BIG_ENDIAN).asIntBuffer().put(paintPixels);
            // Android can recreate EGL while retaining the Java scene. A
            // managed backing allows libGDX to upload this fill again without
            // reparsing the SVG or relying on an invalid native GL handle.
            paintTexture = new Texture(new PixmapTextureData(pixels, Pixmap.Format.RGBA8888, false, false, true));
            paintTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            paintTexture.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            paintBacking = pixels;
            paintPixels = null;
            paintUploads++;
        } catch (RuntimeException | Error failure) {
            if (paintTexture != null) { paintTexture.dispose(); paintTexture = null; }
            pixels.dispose(); throw failure;
        }
        return paintTexture;
    }

    float[] triangles(float tolerance) {
        tolerance = Math.max(.0001f, tolerance);
        if (triangles != null && tolerance >= flatness) return triangles;
        tolerance = (float)Math.pow(1.25, Math.floor(Math.log(tolerance) / Math.log(1.25)));
        if (triangles != null && tolerance >= flatness) return triangles;
        FloatArray result = new FloatArray(), contour = new FloatArray();
        if (Build.VERSION.SDK_INT >= 26) {
            float[] approximation = Api26.approximate(path, tolerance);
            float previousFraction = -1;
            for (int i = 0; i < approximation.length; i += 3) {
                float fraction = approximation[i];
                if (fraction == previousFraction) { fan(contour, result); contour.clear(); }
                contour.add(approximation[i + 1], approximation[i + 2]);
                previousFraction = fraction;
            }
            fan(contour, result);
        } else {
            // API21-25 have no public path-verb iterator/approximate API.
            // Arc-length sampling is bounded by the same physical tolerance
            // and cached, rather than remeasuring curves every rendered frame.
            PathMeasure measure = new PathMeasure(path, true);
            float[] point = new float[2];
            do {
                float length = measure.getLength();
                int steps = Math.max(2, (int)Math.ceil(length / tolerance));
                if (steps > 131072) throw new IllegalArgumentException("SVG path exceeds the tessellation budget");
                contour.clear();
                for (int i = 0; i <= steps; i++) if (measure.getPosTan(length * i / steps, point, null))
                    contour.add(point[0], point[1]);
                fan(contour, result);
            } while (measure.nextContour());
        }
        if (result.size > 4_000_000) throw new IllegalArgumentException("SVG path mesh exceeds the vertex budget");
        flatness = tolerance; triangles = result.toArray(); return triangles;
    }
    private static void fan(FloatArray points, FloatArray target) {
        for (int i = 2; i + 3 < points.size; i += 2) {
            target.add(points.get(0), points.get(1));
            target.add(points.get(i), points.get(i + 1));
            target.add(points.get(i + 2), points.get(i + 3));
        }
    }
    @android.annotation.TargetApi(26)
    private static final class Api26 {
        static float[] approximate(Path path, float error) { return path.approximate(error); }
    }
    void dispose() {
        if (paintTexture != null) { paintTexture.dispose(); paintTexture = null; }
        if (paintBacking != null) { paintBacking.dispose(); paintBacking = null; }
        paintPixels = null; triangles = null;
    }
}
