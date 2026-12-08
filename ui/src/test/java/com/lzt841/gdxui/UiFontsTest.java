package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UiFontsTest {
    @Test void providerReferenceSizePreservesDetailOnlyForDenseDisplays() {
        assertEquals(32f, UiFonts.providerReferenceSize(0f));
        assertEquals(32f, UiFonts.providerReferenceSize(1f));
        assertEquals(48f, UiFonts.providerReferenceSize(1.5f));
        assertEquals(64f, UiFonts.providerReferenceSize(2f));
        assertEquals(64f, UiFonts.providerReferenceSize(4f));
        assertEquals(32f, UiFonts.providerReferenceSize(Float.NaN));
        assertEquals(32f, UiFonts.providerReferenceSize(Float.POSITIVE_INFINITY));
    }

    @Test void cachedLookupUsesTheActualBitmapFontPageSize() {
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
        int[] codePoints = { '?', 0x100, 0x1FF, 0x200, 0x201, 0x4E2D, 0x6587, 0xFFFD };
        for (int codePoint : codePoints) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph();
            glyph.id = codePoint;
            data.setGlyph(codePoint, glyph);
            assertSame(glyph, UiFonts.cachedGlyph(data, codePoint));
        }
        assertNull(UiFonts.cachedGlyph(data, 0x4E2E));
        assertNull(UiFonts.cachedGlyph(data, -1));
        assertNull(UiFonts.cachedGlyph(data, 0x10000));
    }

    @Test void cachedLookupNeverInvokesAnIncrementalFontsGetGlyph() {
        LazyData data = new LazyData();
        BitmapFont.Glyph glyph = new BitmapFont.Glyph();
        glyph.id = 0x4E2D;
        data.setGlyph(glyph.id, glyph);
        assertSame(glyph, UiFonts.cachedGlyph(data, glyph.id));
        assertNull(UiFonts.cachedGlyph(data, 0x6587));
        assertEquals(0, data.lazyRequests);
    }

    @Test void cjkRequestsAreDeduplicatedAndStopAfterGeneration() {
        UiFonts fonts = new UiFonts(new StubProvider());
        GL20 previousGl = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            for (int i = 0; i < 10; i++) fonts.requestGlyph(0x4E2D);
            assertEquals(1, fonts.pendingGlyphCount());
            assertEquals(1, fonts.update());
            assertEquals(0, fonts.pendingGlyphCount());
            assertTrue(fonts.hasGlyph(0x4E2D));
            assertEquals(1, fonts.generation());
            for (int i = 0; i < 10; i++) fonts.requestGlyph(0x4E2D);
            assertEquals(0, fonts.pendingGlyphCount());
            assertEquals(0, fonts.update());
            assertEquals(1, fonts.generation());
        } finally {
            Gdx.gl = previousGl;
            fonts.dispose();
        }
    }

    @Test void cjkFaceIsCreatedOnlyWhenTextNeedsIt() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        try {
            assertEquals(32, fonts.regular().getData().lineHeight,
                "incremental providers should use the UI-sized reference raster");
            assertFalse(fonts.regular().usesIntegerPositions(),
                "fractional font quads preserve their raster dimensions");
            assertEquals(0, provider.cjkCreations);
            fonts.width("?", 13);
            assertEquals(0, provider.cjkCreations);

            fonts.width("中", 13);
            assertEquals(1, provider.cjkCreations);
            assertEquals(32, provider.lastCjkRasterSize);
            assertEquals(1, fonts.pendingGlyphCount());
        } finally { fonts.dispose(); }
    }

    @Test void secondaryLatinFacesAreLoadedOnFirstUse() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        try {
            assertEquals(1, provider.regularCreations);
            assertEquals(0, provider.mediumCreations);
            assertEquals(0, provider.monoCreations);
            fonts.medium();
            assertEquals(1, provider.mediumCreations);
            fonts.monoWidth("code", 13);
            assertEquals(1, provider.monoCreations);
            // Repeated access must retain the same face and avoid another
            // provider/JNI setup or texture allocation.
            assertSame(fonts.medium(), fonts.medium());
            assertSame(fonts.mono(), fonts.mono());
            assertEquals(1, provider.mediumCreations);
            assertEquals(1, provider.monoCreations);
        } finally { fonts.dispose(); }
    }

    @Test void requestedMonoFaceIsCreatedOnTheNextRenderThreadUpdate() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        GL20 previousGl = Gdx.gl;
        try {
            assertFalse(fonts.isMonoFontReady());
            fonts.requestMonoFont(); fonts.requestMonoFont();
            assertFalse(fonts.isMonoFontReady());
            assertEquals(0, provider.monoCreations, "A deferred request must not generate a face during the current draw");

            Gdx.gl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
                (proxy, method, args) -> null);
            assertEquals(0, fonts.update(), "Face setup is not a delivered glyph/page count");
            assertTrue(fonts.isMonoFontReady());
            assertEquals(1, provider.monoCreations);
            fonts.requestMonoFont(); assertEquals(0, fonts.update());
            assertEquals(1, provider.monoCreations, "Repeated requests retain the created face");
        } finally { Gdx.gl = previousGl; fonts.dispose(); }
    }

    @Test void disposedCollectionsCannotCreateDeferredFacesOrEditorFonts() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        fonts.dispose();
        assertThrows(IllegalStateException.class, fonts::medium);
        assertThrows(IllegalStateException.class, fonts::mono);
        assertThrows(IllegalStateException.class, () -> fonts.createMono(13));
        assertEquals(0, provider.mediumCreations);
        assertEquals(0, provider.monoCreations);
    }

    @Test void emptyMeasurementsAndInvisibleDrawsDoNotCreateDeferredFaces() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        try {
            for (String value : new String[]{null, "", "?"}) {
                for (float size : new float[]{0, -1, 13}) {
                    if (value != null && !value.isEmpty() && size > 0) continue;
                    assertEquals(0, fonts.mediumWidth(value, size));
                    assertEquals(0, fonts.monoWidth(value, size));
                    assertEquals(0, fonts.mediumAdvance(value, size));
                    assertEquals(0, fonts.monoAdvance(value, size));
                    assertEquals(0, fonts.mediumWidth(null, value, size));
                    assertEquals(0, fonts.monoWidth(null, value, size));
                    assertEquals(0, fonts.mediumAdvance(null, value, size));
                    assertEquals(0, fonts.monoAdvance(null, value, size));
                    assertEquals(2, fonts.mediumCaretAdvances(value, new int[]{0, 1}, size).length);
                    assertEquals(2, fonts.monoCaretAdvances(value, new int[]{0, 1}, size).length);
                    fonts.drawMedium(null, value, 0, 0, size, null, 1);
                    fonts.drawMono(null, value, 0, 0, size, null, 1);
                }
            }
            fonts.drawMedium(null, "?", 0, 0, 13, null, 0);
            fonts.drawMono(null, "?", 0, 0, 13, null, -1);
            fonts.requestMonoText(null); fonts.requestMonoText("");
            fonts.mediumCaretAdvances("?", null, 13);
            fonts.monoCaretAdvances("?", new int[0], 13);
            assertEquals(30, fonts.centeredMediumBaseline(20, 20, 0));
            assertEquals(30, fonts.centeredMonoBaseline(20, 20, 0));
            assertEquals(0, provider.mediumCreations);
            assertEquals(0, provider.monoCreations);
            assertEquals(0, fonts.pendingGlyphCount());
        } finally { fonts.dispose(); }
    }

    @Test void failedPortablePageRemainsQueuedAndDeduplicatedForRetry() throws Exception {
        StubProvider provider = new StubProvider();
        BitmapFont font = provider.create(UiFontProvider.Face.REGULAR, 32);
        UiFonts fonts = new UiFonts(font, font, font, 32, false);
        Files previousFiles = Gdx.files;
        GL20 previousGl = Gdx.gl;
        final int[] reads = {0};
        FileHandle unreadable = new FileHandle("temporary-cjk-read-failure.fnt") {
            @Override public boolean exists() { return true; }
            @Override public InputStream read() { reads[0]++; throw new IllegalStateException("temporary read failure"); }
        };
        Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> unreadable);
        Gdx.gl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
            (proxy, method, args) -> null);
        try {
            ((IntIntMap)field(fonts, "pageForCodePoint")).put(0x4E2D, 0);
            fonts.requestGlyph(0x4E2D);
            assertEquals(1, fonts.pendingPageCount());
            assertThrows(RuntimeException.class, fonts::update);
            assertEquals(1, fonts.pendingPageCount(), "A failed page must retain its queued request");
            fonts.requestGlyph(0x4E2D);
            assertEquals(1, fonts.pendingPageCount(), "The retained request must still deduplicate repeats");
            assertThrows(RuntimeException.class, fonts::update);
            assertEquals(2, reads[0], "The next update must retry instead of silently losing the page");
            assertEquals(1, fonts.pendingPageCount());
            assertEquals(0, fonts.generation());
            assertEquals(0, fonts.loadedPageCount());
        } finally {
            Gdx.files = previousFiles; Gdx.gl = previousGl;
            fonts.dispose(); font.dispose();
        }
    }

    @Test void newEditorFontDoesNotRescanPreviouslyCreatedEditorFonts() {
        StubProvider provider = new StubProvider(); UiFonts fonts = new UiFonts(provider);
        try {
            fonts.width("中", 13);
            // Sentinel pages exercise the CJK-copy traversal without a native
            // Texture. The page guard must still reject these invalid pages.
            for (int codePoint = 0x4E00; codePoint < 0x4E00 + 50; codePoint++) {
                StubProvider.addGlyph(provider.cjkFont.getData(), codePoint);
                provider.cjkFont.getData().getGlyph((char)codePoint).page = -1;
            }
            BitmapFont existing = fonts.createMono(13);
            int before = provider.dataAccesses.get(existing)[0];
            BitmapFont added = fonts.createMono(17);
            assertEquals(before, provider.dataAccesses.get(existing)[0],
                "Creating another editor must not revisit each CJK glyph in every existing editor font");
            assertTrue(provider.dataAccesses.get(added)[0] >= 50,
                "The new editor still visits the existing CJK coverage once");
        } finally { fonts.dispose(); }
    }

    @Test void generationRespectsTheFrameBudget() {
        UiFonts fonts = new UiFonts(new StubProvider());
        GL20 previousGl = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.maxGlyphsPerUpdate = 2;
            for (int codePoint = 0x4E00; codePoint < 0x4E05; codePoint++) fonts.requestGlyph(codePoint);
            assertEquals(2, fonts.update());
            assertEquals(3, fonts.pendingGlyphCount());
            assertEquals(2, fonts.update());
            assertEquals(1, fonts.pendingGlyphCount());
            assertEquals(1, fonts.update());
            assertEquals(0, fonts.pendingGlyphCount());
        } finally {
            Gdx.gl = previousGl;
            fonts.dispose();
        }
    }

    @Test void newlinesFormatControlsAndEmojiDoNotInitializeTheCjkSource() {
        StubProvider provider = new StubProvider(); UiFonts fonts = new UiFonts(provider);
        try {
            fonts.width("中", 0); fonts.mediumWidth("中", -1); fonts.advance("中", 0);
            fonts.width("?\n?\r\n?", 13);
            fonts.width("?\u200D?\uFE0F", 13);
            fonts.width("? 😀", 13);
            assertEquals(0, provider.cjkCreations);
            assertEquals(0, fonts.pendingGlyphCount());
            fonts.width("? 中", 13);
            assertEquals(1, provider.cjkCreations);
            assertEquals(1, fonts.pendingGlyphCount());
        } finally { fonts.dispose(); }
    }

    @Test void multilineWidthIsTheWidestLine() {
        UiFonts fonts = new UiFonts(new StubProvider());
        try {
            assertEquals(128f, fonts.width("??\n?", 64), .001f);
            assertEquals(128f, fonts.width("?\r\n??", 64), .001f);
            assertEquals(64f, fonts.width("?\n\n?", 64), .001f);
        } finally { fonts.dispose(); }
    }

    @Test void advanceIncludesWhitespaceAndFinalGlyphSideBearings() {
        UiFonts fonts = new UiFonts(new StubProvider());
        try {
            fonts.regular().getData().getGlyph('?').width = 50;
            assertEquals(50f, fonts.width("?", 32), .001f);
            assertEquals(16f, fonts.advance(" ", 32), .001f);
            assertEquals(32f, fonts.advance("?", 32), .001f);
            assertEquals(80f, fonts.advance("? ?", 32), .001f);
            assertEquals(48f, fonts.advance("? ", 32), .001f);
            assertEquals(64f, fonts.advance("?\n??", 32), .001f);
            assertEquals(fonts.advance("? ", 32) + fonts.advance("?", 32),
                fonts.advance("? ?", 32), .001f);
        } finally { fonts.dispose(); }
    }

    @Test void caretAdvancesMatchContinuousKerningRatherThanSummedCharacterWidths() {
        UiFonts fonts = new UiFonts(new StubProvider());
        try {
            BitmapFont.Glyph a = new BitmapFont.Glyph(); a.id = 'A'; a.xadvance = 64; a.width = 58;
            BitmapFont.Glyph v = new BitmapFont.Glyph(); v.id = 'V'; v.xadvance = 64; v.width = 58;
            a.setKerning('V', -12);
            fonts.regular().getData().setGlyph('A', a);
            fonts.regular().getData().setGlyph('V', v);
            float[] caret = fonts.caretAdvances("AVA", new int[] {0, 1, 2, 3}, 32);
            assertEquals(64f, caret[1], .001f);
            assertEquals(116f, caret[2], .001f);
            assertEquals(fonts.advance("AVA", 32), caret[3], .001f);
            assertEquals(180f, caret[3], .001f);
        } finally { fonts.dispose(); }
    }

    @Test void pendingCjkCaretsUseTheSameStandalonePlaceholderRunsAsTextLayout() {
        StubProvider provider = new StubProvider();
        UiFonts fonts = new UiFonts(provider);
        GL20 previousGl = Gdx.gl;
        Gdx.gl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.requestGlyph('中');
            fonts.requestGlyph('文');
            // Make the CJK '?' distinctly narrower than the one-em placeholder.
            provider.cjkFont.getData().getGlyph('?').xadvance = 5;
            provider.cjkFont.getData().missingGlyph.setKerning('中', -3);
            String text = "?中?文?";
            for (float multiplier : new float[]{1, 1.6f, 2}) {
                fonts.setScaleMultiplier(multiplier);
                assertRegularCaretPrefixes(fonts, text, 13.37f);
            }
            fonts.maxGlyphsPerUpdate = 1;
            assertEquals(1, fonts.update());
            assertRegularCaretPrefixes(fonts, text, 13.37f);
            assertEquals(1, fonts.update());
            assertRegularCaretPrefixes(fonts, text, 13.37f);
        } finally { Gdx.gl = previousGl; fonts.dispose(); }
    }

    @Test void unsupportedCharactersDoNotUseAnotherFacesMissingGlyphAdvanceOrKerning() {
        UiFonts fonts = new UiFonts(new StubProvider());
        try {
            fonts.medium().getData().getGlyph('?').xadvance = 23;
            fonts.mono().getData().getGlyph('?').xadvance = 19;
            for (BitmapFont font : new BitmapFont[]{fonts.regular(), fonts.medium(), fonts.mono()}) {
                font.getData().getGlyph('?').setKerning('\u0378', -7);
                font.getData().getGlyph('?').setKerning('?', -9);
            }
            for (float multiplier : new float[]{1, 1.6f, 2}) {
                fonts.setScaleMultiplier(multiplier);
                assertAllCaretPrefixes(fonts, "?\u0378?\u0378??", 13.37f);
            }
        } finally { fonts.dispose(); }
    }

    private static void assertAllCaretPrefixes(UiFonts fonts, String text, float size) {
        int[] boundaries = UiTextBoundary.boundaries(text);
        float[][] carets = {fonts.caretAdvances(text, boundaries, size),
            fonts.mediumCaretAdvances(text, boundaries, size), fonts.monoCaretAdvances(text, boundaries, size)};
        for (int boundary = 0; boundary < boundaries.length; boundary++) {
            String prefix = text.substring(0, boundaries[boundary]);
            assertEquals(fonts.advance(prefix, size), carets[0][boundary], .0001f, "regular at " + boundaries[boundary]);
            assertEquals(fonts.mediumAdvance(prefix, size), carets[1][boundary], .0001f, "medium at " + boundaries[boundary]);
            assertEquals(fonts.monoAdvance(prefix, size), carets[2][boundary], .0001f, "mono at " + boundaries[boundary]);
        }
    }

    private static void assertRegularCaretPrefixes(UiFonts fonts, String text, float size) {
        int[] boundaries = UiTextBoundary.boundaries(text);
        float[] carets = fonts.caretAdvances(text, boundaries, size);
        for (int boundary = 0; boundary < boundaries.length; boundary++) {
            String prefix = text.substring(0, boundaries[boundary]);
            assertEquals(fonts.advance(prefix, size), carets[boundary], .0001f,
                "regular at " + boundaries[boundary]);
        }
    }

    @Test void centeredDrawOriginPlacesTheGlyphQuadAtTheBoxCenter() {
        UiFonts fonts = new UiFonts(new StubProvider());
        try {
            BitmapFont.BitmapFontData data = fonts.regular().getData();
            BitmapFont.Glyph cap = new BitmapFont.Glyph();
            cap.id = 'H'; cap.height = 46; cap.yoffset = -46; cap.xadvance = 42;
            data.setGlyph('H', cap);
            data.ascent = 12;
            for (float fontScale : new float[] {1, .5f, 2}) {
                data.setScale(fontScale);
                float drawY = fonts.centeredBaseline(20, 40, 16);
                float targetScale = 16f / 32;
                float quadCenter = drawY + data.ascent / data.scaleY * targetScale
                    + (cap.yoffset + cap.height * .5f) * targetScale;
                assertEquals(40f, quadCenter, .001f);
            }
        } finally { fonts.dispose(); }
    }

    private static final class StubProvider implements UiFontProvider {
        int cjkCreations;
        int regularCreations;
        int mediumCreations;
        int monoCreations;
        int lastCjkRasterSize;
        BitmapFont cjkFont;
        final ObjectMap<BitmapFont, int[]> dataAccesses = new ObjectMap<BitmapFont, int[]>();
        @Override public BitmapFont create(Face face, int rasterSize) {
            if (face == Face.CJK) { cjkCreations++; lastCjkRasterSize = rasterSize; }
            else if (face == Face.REGULAR) regularCreations++;
            else if (face == Face.MEDIUM) mediumCreations++;
            else if (face == Face.MONO) monoCreations++;
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
            data.lineHeight = rasterSize;
            addGlyph(data, '?');
            BitmapFont.Glyph space = new BitmapFont.Glyph();
            space.id = ' '; space.xadvance = rasterSize / 2;
            data.setGlyph(' ', space);
            final int[] accesses = {0};
            BitmapFont font = new BitmapFont(data, Array.with(new TextureRegion()), false) {
                @Override protected void load(BitmapFontData ignored) { }
                @Override public BitmapFontData getData() { accesses[0]++; return super.getData(); }
            };
            dataAccesses.put(font, accesses);
            if (face == Face.CJK) cjkFont = font;
            return font;
        }
        @Override public boolean supports(Face face, int codePoint) {
            return face == Face.CJK ? codePoint >= 0x4E00 && codePoint < 0xA000
                : codePoint >= 0x20 && codePoint <= 0x7E;
        }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) {
            addGlyph(font.getData(), codePoint);
            return true;
        }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        private static void addGlyph(BitmapFont.BitmapFontData data, int codePoint) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph();
            glyph.id = codePoint;
            glyph.xadvance = glyph.width = (int)data.lineHeight;
            glyph.height = (int)data.lineHeight;
            data.setGlyph(codePoint, glyph);
        }
    }

    private static final class LazyData extends BitmapFont.BitmapFontData {
        int lazyRequests;
        @Override public BitmapFont.Glyph getGlyph(char character) {
            lazyRequests++;
            return super.getGlyph(character);
        }
    }

    private static Object field(Object value, String name) throws Exception {
        Field field = UiFonts.class.getDeclaredField(name);
        field.setAccessible(true); return field.get(value);
    }
}
