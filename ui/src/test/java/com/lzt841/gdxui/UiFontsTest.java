package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiFontsTest {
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
        int lastCjkRasterSize;
        @Override public BitmapFont create(Face face, int rasterSize) {
            if (face == Face.CJK) { cjkCreations++; lastCjkRasterSize = rasterSize; }
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
            data.lineHeight = rasterSize;
            addGlyph(data, '?');
            BitmapFont.Glyph space = new BitmapFont.Glyph();
            space.id = ' '; space.xadvance = rasterSize / 2;
            data.setGlyph(' ', space);
            return new BitmapFont(data, Array.with(new TextureRegion()), false) {
                @Override protected void load(BitmapFontData ignored) { }
            };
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
}
