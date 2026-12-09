import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.HdpiMode;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFontProvider;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.FreeTypeUiFontProvider;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.IdentityHashMap;

/**
 * Real FreeType and desktop GL checks with simulated graphics densities. These
 * exercise the source-raster decision and Stage projection, not a physical
 * Android display, monitor transition, compositor or subjective font clarity.
 * Pending glyphs are included so the probe cannot equate a stable atlas with
 * correct caret positioning during incremental delivery.
 */
public final class HighDpiFontQaLauncher extends ApplicationAdapter {
    private static final int WIDTH = 1000, HEIGHT = 520;
    private static final String LATIN = "AVATAR To Wa 0123456789";
    private static final String MIXED = "AV\u4e2dTo\u6587AV";
    private static final String UNSUPPORTED = "AV\u0378To\u0378AV";
    private static final int GROWTH_GLYPHS = 1200;
    private static final UiFontProvider.Face[] FACES = {
        UiFontProvider.Face.REGULAR, UiFontProvider.Face.MEDIUM, UiFontProvider.Face.MONO};
    private final FileHandle output;
    private final StringBuilder checks = new StringBuilder();
    private final StringBuilder metrics = new StringBuilder("density\traster_px\tphase\tface\tsize\tfont_scale\ttext\twidth\tadvance\tcaret_end\toracle_advance\tmax_caret_error\tbaseline\tcap_center\n");
    private final StringBuilder resources = new StringBuilder("density\traster_px\tphase\tfont_count\tunique_texture_pages\trgba_bytes\tgenerated_glyphs\tcreate_ns\tgenerate_ns\tflush_ns\n");
    private SpriteBatch batch;
    private UiContext ui;
    private UiStage stage;
    private TrackingProvider provider;
    private int failures;
    private boolean complete;

    private HighDpiFontQaLauncher(String directory) { output = new FileHandle(directory); }

    public static void main(String[] args) {
        if (args.length != 1) throw new IllegalArgumentException("Expected output directory");
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI density / FreeType / caret QA");
        config.setWindowedMode(WIDTH, HEIGHT); config.setInitialVisible(false); config.setDecorated(false);
        config.setHdpiMode(HdpiMode.Pixels); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 0);
        HighDpiFontQaLauncher probe = new HighDpiFontQaLauncher(args[0]);
        new Lwjgl3Application(probe, config);
        if (!probe.complete || probe.failures != 0)
            throw new AssertionError("High DPI font QA failures=" + probe.failures + "; inspect " + args[0]);
    }

    @Override public void create() {
        output.mkdirs();
        try {
            batch = new SpriteBatch();
            environment();
            for (float density : new float[] {1f, 1.5f, 2f}) runDensity(density);
            checkSharedAtlasLifetime();
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "No GL error after all density cases");
            complete = true;
        } catch (Throwable failure) {
            checks.append("ERROR ").append(failure).append('\n');
            throw failure instanceof RuntimeException ? (RuntimeException) failure : new RuntimeException(failure);
        } finally {
            close();
            if (batch != null) batch.dispose();
            output.child("checks.txt").writeString(checks.toString() + "FAILURES=" + failures + '\n', false, "UTF-8");
            output.child("metrics.tsv").writeString(metrics.toString(), false, "UTF-8");
            output.child("resources.tsv").writeString(resources.toString(), false, "UTF-8");
            System.out.print(checks); System.out.print(resources); Gdx.app.exit();
        }
    }

    private void checkSharedAtlasLifetime() {
        FreeTypeUiFontProvider ft = new FreeTypeUiFontProvider();
        try {
            BitmapFont first = ft.create(UiFontProvider.Face.REGULAR, 32);
            BitmapFont firstFallback = ft.createFallback(first, 32);
            BitmapFont second = ft.create(UiFontProvider.Face.REGULAR, 32);
            BitmapFont secondFallback = ft.createFallback(second, 32);
            int a = first.getRegion().getTexture().getTextureObjectHandle();
            int b = second.getRegion().getTexture().getTextureObjectHandle();
            int c = firstFallback.getRegion().getTexture().getTextureObjectHandle();
            int d = secondFallback.getRegion().getTexture().getTextureObjectHandle();
            check(a != b && a != d && b != c && c != d, "Separate collections own separate textures");
            if (System.getProperty("gdxui.qa.expectedFont") == null)
                check(a == c && b == d, "Each regular font shares its first page with its own CJK fallback");
            ft.dispose(first);
            check(Gdx.gl.glIsTexture(c) && ft.generateGlyph(firstFallback, '中'), "Fallback survives regular disposal");
            ft.flush(firstFallback);
            ft.dispose(secondFallback);
            check(Gdx.gl.glIsTexture(b) && ft.generateGlyph(second, 'Ā'), "Regular survives fallback disposal");
            ft.flush(second);
            ft.dispose(firstFallback);
            check(!Gdx.gl.glIsTexture(a) && !Gdx.gl.glIsTexture(c) && Gdx.gl.glIsTexture(b),
                "Last sibling releases only its collection's textures");
            ft.dispose(second);
            check(!Gdx.gl.glIsTexture(b) && !Gdx.gl.glIsTexture(d), "Last regular owner releases its textures");
        } finally { ft.dispose(); }
    }

    private void runDensity(final float density) {
        Graphics graphics = Gdx.graphics;
        provider = new TrackingProvider();
        UiFonts fonts;
        try {
            // Override only the sampled density, forwarding every other backend
            // function. Restore immediately so real GL execution is untouched.
            Gdx.graphics = (Graphics) Proxy.newProxyInstance(Graphics.class.getClassLoader(),
                new Class<?>[] {Graphics.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getDensity")) return density;
                    try { return method.invoke(graphics, arguments); }
                    catch (InvocationTargetException failure) { throw failure.getCause(); }
                });
            fonts = new UiFonts(provider);
        } finally { Gdx.graphics = graphics; }
        try {
            ui = new UiContext(UiTheme.light(), fonts); ui.setTextInputAdapter(null); ui.setReducedMotion(true);
            stage = new UiStage(ui, new ScreenViewport(), batch); stage.setPixelDensity(density);
            stage.getViewport().update(WIDTH, HEIGHT, true);
            fonts.medium(); fonts.mono();
            check(provider.raster == Math.min(64, Math.round(32 * density)), "density=" + density + " uses expected source raster");
            resourceRow(density, "latin-starters");
            for (UiFontProvider.Face face : FACES) observe(density, "latin", face, LATIN, 13, 1);
            for (UiFontProvider.Face face : FACES) observe(density, "unsupported", face, UNSUPPORTED, 13, 1);
            // All faces request before any update, preserving the first missing
            // CJK state for each caret and native/cached pixel comparison.
            for (UiFontProvider.Face face : FACES) measureWidth(face, MIXED, 13);
            for (UiFontProvider.Face face : FACES) observe(density, "pending", face, MIXED, 13, 1);
            comparePixels(density, "pending", 1);
            fieldCaret(density, "pending");
            settle(); resourceRow(density, "mixed-delivered");
            for (float scale : new float[] {1, 1.6f, 2}) {
                fonts.setScaleMultiplier(scale);
                for (float size : new float[] {13, 16, 24}) for (UiFontProvider.Face face : FACES)
                    observe(density, "delivered", face, MIXED, size, scale);
                comparePixels(density, "delivered", scale);
            }
            fonts.setScaleMultiplier(1); fieldCaret(density, "delivered");
            editorMetrics(density);
            byte[] before = paint(density, false, "before-growth.png");
            long builds = fonts.getTextGeometryBuildCount();
            for (int point = 0x4e00; point < 0x4e00 + GROWTH_GLYPHS; point++) fonts.requestGlyph(point);
            settle(); resourceRow(density, "cjk-growth-1200");
            byte[] after = paint(density, false, "after-growth.png");
            check(Arrays.equals(before, after), "density=" + density + " unrelated page growth preserves cached caption pixels");
            check(builds == fonts.getTextGeometryBuildCount(), "density=" + density + " unrelated page growth preserves caption geometry");
            comparePixels(density, "after-growth", 1);
            // The CJK face created new pages while its regular sibling still had only the
            // original regions. Now interleave a new Latin glyph and a glyph on a later page.
            char lastCjk = (char)(0x4e00 + GROWTH_GLYPHS - 1);
            String late = "Ā" + lastCjk + "Ā";
            for (UiFontProvider.Face face : FACES) measureWidth(face, late, 13);
            settle();
            BitmapFont.Glyph lateCjk = glyph(provider.fonts.get(UiFontProvider.Face.CJK), lastCjk);
            check(glyph(base(UiFontProvider.Face.REGULAR), 'Ā') != null && lateCjk != null && lateCjk.page > 0,
                "density=" + density + " late Latin and later-page CJK sample glyphs are resident");
            for (UiFontProvider.Face face : FACES) observe(density, "late-pages", face, late, 13, 1);
            comparePixels(density, "late-pages", 1, late);
        } finally { close(); }
    }

    private void observe(float density, String phase, UiFontProvider.Face face, String text, float size, float scale) {
        float width = measureWidth(face, text, size), advance = advance(face, text, size);
        int[] boundaries = UiTextBoundary.boundaries(text);
        float[] carets = carets(face, text, boundaries, size);
        float[] expected = expectedCarets(face, text, boundaries, size);
        float maximum = 0;
        for (int i = 0; i < expected.length; i++) maximum = Math.max(maximum, Math.abs(carets[i] - expected[i]));
        BitmapFont base = base(face);
        BitmapFont.Glyph cap = glyph(base, 'H');
        float baseline = baseline(face, 30, 40, size);
        float center = baseline + (base.getData().ascent / base.getScaleY() + cap.yoffset + cap.height * .5f)
            * size * scale / provider.raster;
        check(Math.abs(center - 50) < .001f, density + "/" + phase + "/" + face + "/" + size + "/" + scale + " capital center remains in line box");
        check(maximum < .002f, density + "/" + phase + "/" + face + "/" + size + "/" + scale + " caret matches source-glyph pen positions; max_error=" + maximum);
        check(Math.abs(advance - expected[expected.length - 1]) < .002f,
            density + "/" + phase + "/" + face + " renderer advance agrees with oracle");
        metrics.append(density).append('\t').append(provider.raster).append('\t').append(phase).append('\t')
            .append(face).append('\t').append(size).append('\t').append(scale).append('\t').append(text).append('\t')
            .append(width).append('\t').append(advance).append('\t').append(carets[carets.length - 1]).append('\t')
            .append(expected[expected.length - 1]).append('\t').append(maximum).append('\t').append(baseline).append('\t').append(center).append('\n');
    }

    private void fieldCaret(float density, String phase) {
        UiTextField field = new UiTextField(ui).text(MIXED); field.setBounds(5, 5, 1000, 44); stage.addActor(field);
        try {
            int[] boundaries = UiTextBoundary.boundaries(MIXED);
            float[] expected = expectedCarets(UiFontProvider.Face.REGULAR, MIXED, boundaries, 13);
            field.setCaretPosition(0, false); float origin = field.getCaretBounds().x;
            float maxError = 0;
            for (int i = 0; i < boundaries.length; i++) {
                field.setCaretPosition(boundaries[i], false);
                Rectangle caret = field.getCaretBounds();
                maxError = Math.max(maxError, Math.abs(caret.x - origin - expected[i]));
            }
            check(maxError < .002f, "density=" + density + "/" + phase + " UiTextField caret rectangle follows rendered pen; max_error=" + maxError);
        } finally { field.remove(); }
    }

    private void editorMetrics(float density) {
        BitmapFont source = provider.fonts.get(UiFontProvider.Face.CJK);
        BitmapFont editor = ui.fonts().createMono(17);
        try {
            for (char point : new char[] {'\u4e2d', '\u6587'}) {
                BitmapFont.Glyph original = glyph(source, point), mirrored = glyph(editor, point);
                check(mirrored != null && editor.getRegions().get(mirrored.page) == source.getRegions().get(original.page),
                    "density=" + density + " editor CJK borrows the loaded source region");
                check(original.width == mirrored.width && original.height == mirrored.height
                    && original.xadvance == mirrored.xadvance && original.yoffset == mirrored.yoffset,
                    "density=" + density + " editor preserves CJK glyph metrics without a 32px-only adjustment");
                float factor = 17f / provider.raster;
                float sourceBottom = (source.getData().ascent / source.getScaleY() + original.yoffset) * factor;
                float editorBottom = editor.getData().ascent + mirrored.yoffset * factor;
                checks.append("OBSERVED density=").append(density).append(" editor/source CJK draw-origin bottom delta=")
                    .append(editorBottom - sourceBottom).append(" glyph=U+").append(Integer.toHexString(point))
                    .append("; raw editor uses its own Latin ascent\n");
            }
        } finally { ui.fonts().releaseFont(editor); }
    }

    private float[] expectedCarets(UiFontProvider.Face face, String text, int[] boundaries, float size) {
        float[] result = new float[boundaries.length];
        BitmapFont lastFont = null; BitmapFont.Glyph last = null;
        float pen = 0, factor = size * ui.fonts().getScaleMultiplier() / provider.raster;
        for (int i = 1; i < boundaries.length; i++) {
            for (int offset = boundaries[i - 1]; offset < boundaries[i]; offset++) {
                char point = text.charAt(offset); BitmapFont font = selected(face, point);
                BitmapFont.Glyph current = glyph(font, point);
                if (current == null) {
                    // Dynamic drawing reserves a full em for pending CJK, while
                    // rendering its source face's question mark inside that slot.
                    pen += font == provider.fonts.get(UiFontProvider.Face.CJK) ? provider.raster * factor
                        : base(UiFontProvider.Face.REGULAR).getData().getGlyph('?').xadvance * factor;
                    last = null; lastFont = null; continue;
                }
                if (last != null && lastFont == font) pen += last.getKerning(point) * factor;
                pen += current.xadvance * factor; last = current; lastFont = font;
            }
            result[i] = pen;
        }
        return result;
    }

    private void comparePixels(float density, String phase, float scale, String... labels) {
        byte[] cached = paint(density, false, phase + "-scale" + scale + "-cached.png", labels);
        byte[] nativePixels = paint(density, true, phase + "-scale" + scale + "-native.png", labels);
        int difference = 0;
        for (int i = 0; i < cached.length; i += 4)
            if (cached[i] != nativePixels[i] || cached[i + 1] != nativePixels[i + 1] || cached[i + 2] != nativePixels[i + 2]) difference++;
        check(difference == 0, "density=" + density + "/" + phase + "/scale=" + scale + " cached pixels equal native FreeType draw; differing_pixels=" + difference);
    }

    private byte[] paint(float density, boolean nativeReference, String name, String... labels) {
        if (labels.length == 0) labels = new String[] {MIXED, UNSUPPORTED};
        stage.getViewport().apply(); stage.getCamera().update(); batch.setProjectionMatrix(stage.getCamera().combined);
        ScreenUtils.clear(0, 0, 0, 1); batch.begin();
        try {
            int row = 0;
            for (UiFontProvider.Face face : FACES) {
                for (String text : labels) {
                    float y = stage.getHeight() - 30 - row++ * 34;
                    if (nativeReference) nativeDraw(face, text, 10.25f, y, 13);
                    else draw(face, text, 10.25f, y, 13);
                }
            }
        } finally { batch.end(); }
        Gdx.gl.glFinish();
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            PixmapIO.writePNG(output.child("density-" + density).child(name), image, -1, true);
            ByteBuffer buffer = image.getPixels().duplicate(); buffer.clear();
            byte[] result = new byte[buffer.remaining()]; buffer.get(result); return result;
        } finally { image.dispose(); }
    }

    private void nativeDraw(UiFontProvider.Face face, String text, float x, float y, float size) {
        float factor = size * ui.fonts().getScaleMultiplier() / provider.raster, pen = x;
        for (int offset = 0; offset < text.length();) {
            BitmapFont font = selected(face, text.charAt(offset)); int start = offset;
            boolean missing = glyph(font, text.charAt(offset)) == null;
            offset++;
            if (!missing) while (offset < text.length() && selected(face, text.charAt(offset)) == font && glyph(font, text.charAt(offset)) != null) offset++;
            String run = missing ? "?" : text.substring(start, offset);
            float sx = font.getScaleX(), sy = font.getScaleY();
            try { font.getData().setScale(factor); font.setColor(Color.WHITE); font.draw(batch, run, pen, y); }
            finally { font.getData().setScale(sx, sy); }
            if (missing) pen += (font == provider.fonts.get(UiFontProvider.Face.CJK)
                ? provider.raster : glyph(base(UiFontProvider.Face.REGULAR), '?').xadvance) * factor;
            else {
                BitmapFont.Glyph previous = null;
                for (int i = start; i < offset; i++) {
                    BitmapFont.Glyph current = glyph(font, text.charAt(i));
                    if (previous != null) pen += previous.getKerning(text.charAt(i)) * factor;
                    pen += current.xadvance * factor; previous = current;
                }
            }
        }
    }

    private BitmapFont selected(UiFontProvider.Face face, char point) {
        BitmapFont cjk = provider.fonts.get(UiFontProvider.Face.CJK);
        return provider.delegate.supports(face, point) || cjk == null || !provider.delegate.supports(UiFontProvider.Face.CJK, point)
            ? base(face) : cjk;
    }
    private BitmapFont base(UiFontProvider.Face face) { return provider.fonts.get(face); }
    private static BitmapFont.Glyph glyph(BitmapFont font, char point) {
        if (font == null) return null; BitmapFont.Glyph[] row = font.getData().glyphs[point >>> 9];
        return row == null ? null : row[point & 511];
    }
    private float measureWidth(UiFontProvider.Face face, String value, float size) {
        if (face == UiFontProvider.Face.MEDIUM) return ui.fonts().mediumWidth(null, value, size);
        if (face == UiFontProvider.Face.MONO) return ui.fonts().monoWidth(null, value, size);
        return ui.fonts().width(null, value, size);
    }
    private float advance(UiFontProvider.Face face, String value, float size) {
        if (face == UiFontProvider.Face.MEDIUM) return ui.fonts().mediumAdvance(null, value, size);
        if (face == UiFontProvider.Face.MONO) return ui.fonts().monoAdvance(null, value, size);
        return ui.fonts().advance(null, value, size);
    }
    private float[] carets(UiFontProvider.Face face, String value, int[] boundaries, float size) {
        if (face == UiFontProvider.Face.MEDIUM) return ui.fonts().mediumCaretAdvances(value, boundaries, size);
        if (face == UiFontProvider.Face.MONO) return ui.fonts().monoCaretAdvances(value, boundaries, size);
        return ui.fonts().caretAdvances(value, boundaries, size);
    }
    private float baseline(UiFontProvider.Face face, float y, float height, float size) {
        if (face == UiFontProvider.Face.MEDIUM) return ui.fonts().centeredMediumBaseline(y, height, size);
        if (face == UiFontProvider.Face.MONO) return ui.fonts().centeredMonoBaseline(y, height, size);
        return ui.fonts().centeredBaseline(y, height, size);
    }
    private void draw(UiFontProvider.Face face, String text, float x, float y, float size) {
        if (face == UiFontProvider.Face.MEDIUM) ui.fonts().drawMedium(batch, text, x, y, size, Color.WHITE, 1);
        else if (face == UiFontProvider.Face.MONO) ui.fonts().drawMono(batch, text, x, y, size, Color.WHITE, 1);
        else ui.fonts().draw(batch, text, x, y, size, Color.WHITE, 1);
    }
    private void settle() {
        for (int i = 0; i < 1000; i++) {
            if (ui.fonts().pendingGlyphCount() == 0) return;
            ui.updateFonts();
        }
        throw new AssertionError("Incremental glyphs did not settle");
    }
    private void resourceRow(float density, String phase) {
        IdentityHashMap<Texture, Boolean> unique = new IdentityHashMap<Texture, Boolean>();
        long bytes = 0;
        for (BitmapFont font : provider.fonts.values()) for (com.badlogic.gdx.graphics.g2d.TextureRegion region : font.getRegions()) {
            Texture texture = region.getTexture(); if (texture == null || unique.put(texture, Boolean.TRUE) != null) continue;
            bytes += 4L * texture.getWidth() * texture.getHeight();
        }
        resources.append(density).append('\t').append(provider.raster).append('\t').append(phase).append('\t')
            .append(provider.fonts.size()).append('\t').append(unique.size()).append('\t').append(bytes).append('\t')
            .append(provider.generated).append('\t').append(provider.createNanos).append('\t').append(provider.generateNanos).append('\t').append(provider.flushNanos).append('\n');
    }
    private void check(boolean condition, String message) {
        checks.append(condition ? "PASS " : "FAIL ").append(message).append('\n');
        if (!condition) failures++;
    }
    private void close() {
        if (stage != null) { stage.dispose(); stage = null; }
        if (ui != null) { ui.dispose(); ui = null; }
        if (provider != null) { provider.delegate.dispose(); provider = null; }
    }
    private void environment() {
        output.child("environment.txt").writeString("java=" + System.getProperty("java.version")
            + "\nos=" + System.getProperty("os.name") + "\nactual_density=" + Gdx.graphics.getDensity()
            + "\nwindow=" + Gdx.graphics.getWidth() + "x" + Gdx.graphics.getHeight()
            + "\nbackbuffer=" + Gdx.graphics.getBackBufferWidth() + "x" + Gdx.graphics.getBackBufferHeight()
            + "\ngl_renderer=" + Gdx.gl.glGetString(GL20.GL_RENDERER)
            + "\n" + PerformanceBaseline.sourcesFor(System.getProperty("gdxui.qa.expectedFont"), FreeTypeUiFontProvider.class)
            + "\nSimulated density is sampled by UiFonts construction; Stage projection uses the same density."
            + "\nNot a physical-device, compositor, cross-monitor or subjective-clarity acceptance test."
            + "\nResource RGBA bytes count unique atlas texture pages, excluding CPU Pixmaps/native FreeType allocations."
            + "\nCreation/generation/flush times are cumulative diagnostics in density order 1/1.5/2; no cold-cache or performance ratio claim.\n", false, "UTF-8");
    }
    private static final class TrackingProvider implements UiFontProvider {
        final FreeTypeUiFontProvider delegate = new FreeTypeUiFontProvider();
        final EnumMap<Face, BitmapFont> fonts = new EnumMap<Face, BitmapFont>(Face.class);
        int raster, generated; long createNanos, generateNanos, flushNanos;
        @Override public BitmapFont create(Face face, int size) {
            return track(face, size, null);
        }
        @Override public BitmapFont createFallback(BitmapFont regular, int size) {
            return track(Face.CJK, size, regular);
        }
        private BitmapFont track(Face face, int size, BitmapFont regular) {
            raster = size; long start = System.nanoTime();
            try {
                BitmapFont font = regular == null ? delegate.create(face, size) : delegate.createFallback(regular, size);
                if (!fonts.containsKey(face)) fonts.put(face, font);
                return font;
            }
            finally { createNanos += System.nanoTime() - start; }
        }
        @Override public boolean supports(Face face, int point) { return delegate.supports(face, point); }
        @Override public boolean generateGlyph(BitmapFont font, int point) {
            long start = System.nanoTime();
            try { boolean result = delegate.generateGlyph(font, point); if (result) generated++; return result; }
            finally { generateNanos += System.nanoTime() - start; }
        }
        @Override public void flush(BitmapFont font) {
            long start = System.nanoTime(); try { delegate.flush(font); }
            finally { flushNanos += System.nanoTime() - start; }
        }
        @Override public void dispose(BitmapFont font) { delegate.dispose(font); }
    }
}
