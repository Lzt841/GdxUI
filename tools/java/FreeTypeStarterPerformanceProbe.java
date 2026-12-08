package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.GlyphLayout.GlyphRun;
import com.badlogic.gdx.graphics.g2d.PixmapPacker;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiFontProvider.Face;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;

/** Measures the real starter pipeline without changing glyph coverage or sampling. */
public final class FreeTypeStarterPerformanceProbe extends ApplicationAdapter {
    private static final String OLD_SYMBOLS = " ?!.,:;+-*/=()[]{}<>_#%&@'\"\\|~^$\u20ac\u00a3\u00a5\u2026\u2014\u2013\u2022\u00d7\u00f7\u2190\u2191\u2192\u2193\u2713\u25cf\u25cb\u25a1\u2264\u2265\u221e";
    private static final String OLD_STARTER = FreeTypeFontGenerator.DEFAULT_CHARS + OLD_SYMBOLS;
    private static final String INCREMENTAL = "\u03a9\u0416\u0152\u017d\u0100\u03c0";
    private static final int WIDTH = 1200, HEIGHT = 1000;
    private static final int PAIRS = Math.max(2, Math.min(64, Integer.getInteger("gdxui.starter.pairs", 16)));
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder("face\tvariant\tcharacters\tpairs\tmedian_ms\tp95_ms\tmedian_allocated_bytes\tp95_allocated_bytes\n");
    private final StringBuilder samples = new StringBuilder("face\tpair\torder\tvariant\twall_ns\tallocated_bytes\n");
    private final StringBuilder checks = new StringBuilder();
    private final StringBuilder sampling = new StringBuilder("face\tstage\tsize_px\tposition\tscale_multiplier\tgeometry_equal\tdifferent_pixels\tmax_channel_delta\tpixels_above_1\tframebuffer_pixels\told_png\tnew_png\n");
    private SpriteBatch batch;
    private Object allocationBean;
    private Method allocationMethod;
    private boolean complete;

    private FreeTypeStarterPerformanceProbe(String output) { this.output = new FileHandle(output); }
    public static void main(String[] args) {
        if (args.length != 1) throw new IllegalArgumentException("Expected output directory");
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI FreeType starter performance/equivalence");
        config.setWindowedMode(WIDTH, HEIGHT); config.setInitialVisible(false); config.setDecorated(false);
        config.useVsync(false); config.setForegroundFPS(0); config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        FreeTypeStarterPerformanceProbe probe = new FreeTypeStarterPerformanceProbe(args[0]);
        new Lwjgl3Application(probe, config);
        if (!probe.complete) throw new AssertionError("FreeType starter probe did not complete");
    }

    @Override public void create() {
        output.mkdirs();
        try {
            new FreeTypeUiFontProvider().dispose(); // Match the provider's max texture size setup.
            batch = new SpriteBatch();
            OrthographicCamera camera = new OrthographicCamera(); camera.setToOrtho(false, WIDTH, HEIGHT);
            batch.setProjectionMatrix(camera.combined); initAllocations();
            for (Face face : new Face[]{Face.REGULAR, Face.MEDIUM, Face.MONO}) {
                String current = FreeTypeUiFontProvider.starterCharacters(face);
                if (face == Face.MONO)
                    check(sameCharacterSet(FreeTypeFontGenerator.DEFAULT_CHARS, current), "MONO starts with printable ASCII and loads other text incrementally");
                else check(sameCharacterSet(OLD_STARTER, current), face + " retains the full original starter set");
                verify(face, current);
                measure(face, current);
            }
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "No GL error after old/new generation and native drawing");
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            output.child("samples.tsv").writeString(samples.toString(), false, "UTF-8");
            output.child("sampling.tsv").writeString(sampling.toString(), false, "UTF-8");
            output.child("checks.txt").writeString(checks.toString() + "FREETYPE_STARTER_PERFORMANCE_OK\n", false, "UTF-8");
            output.child("environment.txt").writeString(
                "java=" + System.getProperty("java.version") + "\nos=" + System.getProperty("os.name")
                + "\ngl_vendor=" + Gdx.gl.glGetString(GL20.GL_VENDOR) + "\ngl_renderer=" + Gdx.gl.glGetString(GL20.GL_RENDERER)
                + "\ngl_version=" + Gdx.gl.glGetString(GL20.GL_VERSION)
                + "\nEach face is primed by its metrics/pixel comparison before timed AB/BA pairs."
                + "\nTimes include source loading, generator, parameter, CPU glyphs, atlas/initial upload, font and binding."
                + "\nAllocation is main Java thread ThreadMXBean only; native FreeType/GPU memory is excluded."
                + "\nDisposal, glFinish, pixel capture, metrics/kerning checks and formatting are outside generation timings."
                + "\nGPU uploads are submitted during generation; glFinish runs outside its timing."
                + "\nAll original and extended glyph metrics, all starter/extended pair kernings and native pixels are compared."
                + "\nUVs/pack order can differ and are deliberately not equated; original 32px framebuffer checks remain byte-exact."
                + "\nDaily 9/11/13/16/24px cases test integer/fractional positions and a 1.25 scale multiplier, before/after incremental delivery."
                + "\nDaily sampling requires exact GlyphLayout geometry; framebuffer differences are reported without a pixel tolerance pass/fail."
                + "\nInspect sampling.tsv and old/new PNG pairs for any sampling differences; successful completion is not a claim of all-pixel equality."
                + "\nThis is a warm alternating pipeline comparison, not whole-application cold startup.\n", false, "UTF-8");
            System.out.print(report); System.out.print(checks); System.out.println("FREETYPE_STARTER_PERFORMANCE_OK");
            complete = true;
        } catch (Throwable failure) {
            output.child("checks.txt").writeString(checks.toString() + "FAIL " + failure + '\n', false, "UTF-8");
            output.child("sampling.tsv").writeString(sampling.toString(), false, "UTF-8");
            throw failure;
        } finally { if (batch != null) batch.dispose(); Gdx.app.exit(); }
    }

    private void verify(Face face, String current) {
        OwnedFont old = null, optimized = null;
        try {
            old = build(face, OLD_STARTER, true); optimized = build(face, current, currentKerning(face));
            compareData(face, old, optimized, current);
            check(Arrays.equals(pixels(old.font, face + "-old-starter.png", current),
                pixels(optimized.font, face + "-new-starter.png", current)), face + " original starter native pixels are byte-identical");
            verifySampling(face, "starter", old.font, optimized.font, current);
            extend(old); extend(optimized);
            compareData(face, old, optimized, current + INCREMENTAL);
            check(Arrays.equals(pixels(old.font, face + "-old-incremental.png", current + INCREMENTAL),
                pixels(optimized.font, face + "-new-incremental.png", current + INCREMENTAL)), face + " incremental native pixels are byte-identical");
            verifySampling(face, "incremental", old.font, optimized.font, current + INCREMENTAL);
        } finally { if (old != null) old.dispose(); if (optimized != null) optimized.dispose(); }
    }

    private void compareData(Face face, OwnedFont old, OwnedFont optimized, String characters) {
        BitmapFont.BitmapFontData a = old.data, b = optimized.data;
        check(a.ascent == b.ascent && a.descent == b.descent && a.lineHeight == b.lineHeight && a.capHeight == b.capHeight
            && a.xHeight == b.xHeight && a.spaceXadvance == b.spaceXadvance && a.down == b.down,
            face + " face and line metrics match");
        boolean[] checked = new boolean[Character.MAX_VALUE + 1]; int count = 0; long pairs = 0;
        for (int i = 0; i < characters.length(); i++) {
            char c = characters.charAt(i); if (checked[c]) continue; checked[c] = true;
            BitmapFont.Glyph ga = cached(a, c), gb = cached(b, c);
            if (ga == null || gb == null) {
                if (ga != gb) throw new AssertionError(face + " glyph presence differs U+" + Integer.toHexString(c));
                continue;
            }
            if (ga.id != gb.id || ga.width != gb.width || ga.height != gb.height || ga.xadvance != gb.xadvance
                || ga.xoffset != gb.xoffset || ga.yoffset != gb.yoffset || ga.fixedWidth != gb.fixedWidth)
                throw new AssertionError(face + " glyph metrics differ U+" + Integer.toHexString(c));
            count++;
            for (int j = 0; j < characters.length(); j++) {
                char next = characters.charAt(j);
                if (ga.getKerning(next) != gb.getKerning(next))
                    throw new AssertionError(face + " pair kerning differs U+" + Integer.toHexString(c) + "/U+" + Integer.toHexString(next));
                pairs++;
            }
        }
        checks.append("PASS ").append(face).append(" compared cached metrics for ").append(count)
            .append(" glyphs and ").append(pairs).append(" original/extended kerning lookups\n");
    }

    private static BitmapFont.Glyph cached(BitmapFont.BitmapFontData data, char character) {
        BitmapFont.Glyph[] page = data.glyphs[character >>> 9];
        return page == null ? null : page[character & 0x1ff];
    }

    private void extend(OwnedFont owned) {
        for (int i = 0; i < INCREMENTAL.length(); i++) {
            char character = INCREMENTAL.charAt(i);
            if (owned.generator.hasGlyph(character)) owned.data.getGlyph(character);
        }
        // Mirrors provider.flush(), publishing all newly packed pages before drawing.
        owned.data.getGlyphs(new GlyphRun(), "?", 0, 1, null);
    }

    private byte[] pixels(BitmapFont font, String name, String characters) {
        return pixels(font, name, characters, .25f, .75f);
    }

    private byte[] pixels(BitmapFont font, String name, String characters, float offsetX, float offsetY) {
        ScreenUtils.clear(.08f, .1f, .13f, 1); batch.begin();
        try {
            font.setColor(Color.WHITE); int visible = 0;
            boolean[] drawn = new boolean[Character.MAX_VALUE + 1];
            for (int i = 0; i < characters.length(); i++) {
                char c = characters.charAt(i);
                if (drawn[c] || Character.isISOControl(c) || Character.isWhitespace(c)) continue;
                drawn[c] = true;
                if (cached(font.getData(), c) == null) continue;
                font.draw(batch, String.valueOf(c), 20 + offsetX + (visible % 20) * 58, 970 + offsetY - (visible / 20) * 48);
                visible++;
            }
            font.draw(batch, "AVATAR To Wa Te ffi 1234567890", 20 + offsetX, 250 + offsetY);
            font.draw(batch, "Clear typography: Aa Bb 00 @ [] () {}", 20 + offsetX, 202 + offsetY);
            font.draw(batch, "\u00e9\u00e8\u00e7\u00df\u00f1 \u20ac\u00a3\u00a5 \u2026\u2014\u2013\u2022\u00d7\u00f7\u2190\u2191\u2192\u2193\u2713", 20 + offsetX, 154 + offsetY);
        } finally { batch.end(); }
        Gdx.gl.glFinish();
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            PixmapIO.writePNG(output.child(name), pixmap, -1, true);
            ByteBuffer pixels = pixmap.getPixels().duplicate(); pixels.clear(); byte[] bytes = new byte[pixels.remaining()]; pixels.get(bytes);
            return bytes;
        } finally { pixmap.dispose(); }
    }

    private void verifySampling(Face face, String stage, BitmapFont old, BitmapFont optimized, String characters) {
        float oldX = old.getScaleX(), oldY = old.getScaleY();
        float newX = optimized.getScaleX(), newY = optimized.getScaleY();
        try {
            for (int size : new int[]{9, 11, 13, 16, 24}) for (int position = 0; position < 3; position++) {
                float multiplier = position == 2 ? 1.25f : 1f;
                float offsetX = position == 0 ? 0 : .25f, offsetY = position == 0 ? 0 : .75f;
                String positionName = position == 0 ? "integer" : "fractional";
                String stem = face + "-" + stage + "-" + size + "px-" + positionName + (position == 2 ? "-scale125" : "");
                old.getData().setScale(size / 32f * multiplier); optimized.getData().setScale(size / 32f * multiplier);
                // Verify each rendered glyph and the complete text shaping/advances. UVs can differ.
                compareLayout(old, optimized, characters);
                compareLayout(old, optimized, "AVATAR To Wa Te ffi 1234567890");
                compareLayout(old, optimized, "Clear typography: Aa Bb 00 @ [] () {}");
                String oldName = stem + "-old.png", newName = stem + "-new.png";
                byte[] a = pixels(old, oldName, characters, offsetX, offsetY);
                byte[] b = pixels(optimized, newName, characters, offsetX, offsetY);
                if (a.length != b.length) throw new AssertionError("Framebuffer size mismatch: " + stem);
                int different = 0, maximum = 0, aboveOne = 0;
                for (int i = 0; i < a.length; i += 4) {
                    int pixelDelta = 0;
                    for (int channel = 0; channel < 4; channel++)
                        pixelDelta = Math.max(pixelDelta, Math.abs((a[i + channel] & 255) - (b[i + channel] & 255)));
                    if (pixelDelta != 0) different++;
                    if (pixelDelta > 1) aboveOne++;
                    maximum = Math.max(maximum, pixelDelta);
                }
                sampling.append(face).append('\t').append(stage).append('\t').append(size).append('\t')
                    .append(positionName).append('\t').append(multiplier).append("\ttrue\t").append(different)
                    .append('\t').append(maximum).append('\t').append(aboveOne).append('\t').append(a.length / 4)
                    .append('\t').append(oldName).append('\t').append(newName).append('\n');
                if (different > 0) checks.append("OBSERVED ").append(stem).append(" different_pixels=").append(different)
                    .append(" max_channel_delta=").append(maximum).append(" pixels_above_1=").append(aboveOne)
                    .append("; exact geometry, pixel difference reported for visual review\n");
            }
            checks.append("PASS ").append(face).append(' ').append(stage)
                .append(" exact GlyphLayout geometry at 9/11/13/16/24px, integer/fractional positions and scale 1.25\n");
        } finally { old.getData().setScale(oldX, oldY); optimized.getData().setScale(newX, newY); }
    }

    private static void compareLayout(BitmapFont old, BitmapFont optimized, String text) {
        GlyphLayout a = new GlyphLayout(old, text), b = new GlyphLayout(optimized, text);
        if (a.width != b.width || a.height != b.height || a.runs.size != b.runs.size)
            throw new AssertionError("Old/new GlyphLayout bounds or run count differ at scale " + old.getScaleX());
        for (int i = 0; i < a.runs.size; i++) {
            GlyphRun ar = a.runs.get(i), br = b.runs.get(i);
            if (ar.x != br.x || ar.y != br.y || ar.width != br.width || ar.glyphs.size != br.glyphs.size
                || ar.xAdvances.size != br.xAdvances.size)
                throw new AssertionError("Old/new glyph run geometry differs at scale " + old.getScaleX());
            for (int j = 0; j < ar.glyphs.size; j++) if (ar.glyphs.get(j).id != br.glyphs.get(j).id)
                throw new AssertionError("Old/new glyph run identity differs at scale " + old.getScaleX());
            for (int j = 0; j < ar.xAdvances.size; j++) if (ar.xAdvances.get(j) != br.xAdvances.get(j))
                throw new AssertionError("Old/new glyph advance differs at scale " + old.getScaleX());
        }
    }

    private void measure(Face face, String current) {
        long[][] times = new long[2][PAIRS], allocations = new long[2][PAIRS];
        for (int pair = 0; pair < PAIRS; pair++) for (int order = 0; order < 2; order++) {
            int variant = (pair + order) & 1;
            Gdx.gl.glFinish(); long allocatedBefore = allocated(); long started = System.nanoTime();
            OwnedFont generated = build(face, variant == 0 ? OLD_STARTER : current, variant == 0 || currentKerning(face));
            long elapsed = System.nanoTime() - started, allocated = allocated() - allocatedBefore;
            times[variant][pair] = elapsed; allocations[variant][pair] = allocationMethod == null ? -1 : allocated;
            try { Gdx.gl.glFinish(); }
            finally { generated.dispose(); }
            samples.append(face).append('\t').append(pair).append('\t').append(order).append('\t')
                .append(variant == 0 ? "old" : "unique").append('\t').append(elapsed).append('\t')
                .append(allocations[variant][pair]).append('\n');
        }
        for (int variant = 0; variant < 2; variant++)
            report.append(face).append('\t').append(variant == 0 ? "old" : "unique").append('\t')
                .append(variant == 0 ? OLD_STARTER.length() : current.length()).append('\t').append(PAIRS).append('\t')
                .append(ms(percentile(times[variant], .5))).append('\t').append(ms(percentile(times[variant], .95))).append('\t')
                .append(percentile(allocations[variant], .5)).append('\t').append(percentile(allocations[variant], .95)).append('\n');
    }

    private static OwnedFont build(Face face, String characters, boolean kerning) {
        OwnedFont owned = new OwnedFont();
        try {
            String path = "gdxui/fonts/" + (face == Face.MEDIUM ? "inter-medium.ttf" : face == Face.MONO ? "jetbrains-mono.ttf" : "inter-regular.ttf");
            FileHandle file = Gdx.files.internal(path); if (!file.exists()) file = Gdx.files.classpath(path);
            owned.generator = new FreeTypeFontGenerator(file);
            FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
            owned.packer = FreeTypeUiFontProvider.createAtlasPacker(); parameter.packer = owned.packer;
            parameter.size = 32; parameter.incremental = true; parameter.characters = characters;
            FreeTypeUiFontProvider.configureAntialiasing(parameter); parameter.renderCount = 1; parameter.kerning = kerning;
            FreeTypeUiFontProvider.configureTextureSampling(parameter);
            owned.data = new UiFreeTypeFontData(); owned.font = owned.generator.generateFont(parameter, owned.data);
            owned.font.setUseIntegerPositions(false); owned.font.getData().markupEnabled = false;
            owned.data.bindRenderRegions(owned.font.getRegions());
            return owned;
        } catch (RuntimeException | Error failure) { owned.dispose(); throw failure; }
    }

    private static boolean currentKerning(Face face) { return face != Face.CJK && face != Face.MONO; }

    private static boolean sameCharacterSet(String a, String b) {
        boolean[] first = new boolean[Character.MAX_VALUE + 1], second = first.clone();
        for (int i = 0; i < a.length(); i++) first[a.charAt(i)] = true;
        for (int i = 0; i < b.length(); i++) second[b.charAt(i)] = true;
        return Arrays.equals(first, second);
    }
    private void check(boolean value, String description) { if (!value) throw new AssertionError(description); checks.append("PASS ").append(description).append('\n'); }
    private static long percentile(long[] source, double fraction) { long[] sorted = source.clone(); Arrays.sort(sorted); return sorted[(int)((sorted.length - 1) * fraction)]; }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0); }
    private void initAllocations() {
        try {
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean"); allocationBean = ManagementFactory.getThreadMXBean();
            if (!type.isInstance(allocationBean)) return;
            type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
            allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException unsupported) { allocationMethod = null; }
    }
    private long allocated() {
        if (allocationMethod == null) return 0;
        try { return ((Number)allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue(); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    private static final class OwnedFont {
        FreeTypeFontGenerator generator;
        UiFreeTypeFontData data;
        PixmapPacker packer;
        BitmapFont font;
        void dispose() {
            if (font != null) { font.setOwnsTexture(false); font.dispose(); }
            if (packer != null) for (PixmapPacker.Page page : packer.getPages()) {
                Texture texture = page.getTexture(); if (texture != null) texture.dispose();
            }
            if (data != null) data.dispose(); else if (packer != null) packer.dispose();
            if (generator != null) generator.dispose();
        }
    }
}
