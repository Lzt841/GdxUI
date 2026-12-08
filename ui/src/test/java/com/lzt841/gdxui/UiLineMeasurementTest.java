package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout.GlyphRun;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.text.UiLineBreaker;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Sequential candidates must retain the exact advance arithmetic of substring measurement. */
class UiLineMeasurementTest {
    private static final String[] PARAGRAPHS = {
        "AVATAR To WA? VA", "Toffice  ijj, A.VA ", " A   V ", "A\u0301V\u00e9To", "AVAVAVAVAVAVAVAVAVAVAVAV"
    };

    @Test void providerCandidatesMatchEverySubstringBitForBitAcrossRasterSizesAndScales() {
        for (int raster : new int[]{32, 48, 64}) {
            try (Fixture f = Fixture.provider(raster, '\0')) { assertCandidateMatrix(f.fonts, raster); }
        }
    }

    @Test void customBitmapCandidatesMatchEverySubstringBitForBitAcrossRasterSizesAndScales() {
        for (int raster : new int[]{32, 48, 64}) {
            try (Fixture f = Fixture.bitmap(raster)) { assertCandidateMatrix(f.fonts, raster); }
        }
    }

    @Test void monospaceCandidatesMatchTheEditorAdvanceOracle() {
        for (boolean provider : new boolean[]{false, true}) {
            try (Fixture f = provider ? Fixture.provider(48, '\0') : Fixture.bitmap(48)) {
                f.fonts.setScaleMultiplier(1.6f);
                String paragraph = "AVATAR To ijj 123";
                UiFonts.LineMeasurement measurement = f.fonts.monoLineMeasurement(null, paragraph, 13.37f);
                assertNotNull(measurement);
                for (int start = 0; start <= paragraph.length(); start++) {
                    for (int end = start; end <= paragraph.length(); end++) {
                        float expected = f.fonts.monoAdvance(paragraph.substring(start, end), 13.37f);
                        assertAdvanceBits(expected, measurement.advance(start, end), "mono range " + start + ":" + end);
                    }
                }
            }
        }
    }

    @Test void emptyRangesResetKerningAndInvalidBoundsDoNotCorruptTheNextCandidate() {
        for (boolean provider : new boolean[]{false, true}) {
            try (Fixture f = provider ? Fixture.provider(48, '\0') : Fixture.bitmap(48)) {
                String text = "AVATAR To";
                UiFonts.LineMeasurement measurement = f.fonts.lineMeasurement(null, text, 13.37f, false);
                assertNotNull(measurement);
                assertAdvanceBits(f.fonts.advance(text, 13.37f), measurement.advance(0, text.length()), "whole");
                assertAdvanceBits(0, measurement.advance(3, 3), "empty interior");
                assertAdvanceBits(f.fonts.advance("T", 13.37f), measurement.advance(3, 4), "after empty interior");
                assertAdvanceBits(0, measurement.advance(text.length(), text.length()), "empty terminal");
                assertThrows(IndexOutOfBoundsException.class, () -> measurement.advance(-1, 1));
                assertThrows(IndexOutOfBoundsException.class, () -> measurement.advance(0, -1));
                assertThrows(IndexOutOfBoundsException.class, () -> measurement.advance(4, 3));
                assertThrows(IndexOutOfBoundsException.class, () -> measurement.advance(0, text.length() + 1));
                assertThrows(IndexOutOfBoundsException.class, () -> measurement.advance(text.length() + 1, text.length() + 1));
                assertAdvanceBits(f.fonts.advance("VA", 13.37f), measurement.advance(1, 3), "after rejected ranges");
            }
        }
    }

    @Test void helperRejectsEmptyTextInvalidSizesAndDisposedFontsWithoutLoadingAnotherFace() {
        try (Fixture f = Fixture.provider(32, '\0')) {
            for (String text : new String[]{null, ""})
                assertNull(f.fonts.lineMeasurement(null, text, 16, true));
            for (float size : new float[]{0, -1, Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY})
                assertNull(f.fonts.lineMeasurement(null, "AV", size, true));
            assertEquals(1, f.provider.faces.size, "Rejected measurements must not create medium/CJK faces");
            f.fonts.dispose();
            assertNull(f.fonts.lineMeasurement(null, "AV", 16, true));
            assertEquals(1, f.provider.faces.size);
        }
    }

    @Test void emojiControlsSurrogatesAndMissingGlyphsNeverUseTheHelperEvenIfControlsAreResident() {
        for (boolean provider : new boolean[]{false, true}) {
            try (Fixture f = provider ? Fixture.provider(32, '\0') : Fixture.bitmap(32)) {
                BitmapFont[] faces = {f.fonts.regular(), f.fonts.medium()};
                for (BitmapFont face : faces) {
                    for (char control : new char[]{'\0', '\t', '\n', '\r', '\u200d', '\u200e', '\ufe0f'})
                        addGlyph(face.getData(), control, 18, 32);
                }
                for (boolean medium : new boolean[]{false, true}) {
                    for (String text : new String[]{"A\ud83d\ude00V", "A1\ufe0f\u20e3V", "A\ud800V", "A\udc00V",
                        "A\0V", "A\tV", "A\nV", "A\rV", "A\u200dV", "A\u200eV", "A\ufe0fV", "A\u0378V"})
                        assertNull(f.fonts.lineMeasurement(null, text, 16, medium), "Unsupported paragraph " + printable(text));
                }
                assertEquals(0, f.fonts.pendingGlyphCount());
                assertEquals(0, f.fonts.emoji().pendingUploadCount(), "Eligibility checks must not request emoji resources");
            }
        }
    }

    @Test void dynamicCjkFallbackNeverUsesTheSingleFaceHelperBeforeOrAfterDelivery() {
        try (Fixture f = Fixture.provider(32, '\0')) {
            String text = "AV\u4e2d\u6587To";
            assertNull(f.fonts.lineMeasurement(null, text, 16, false));
            f.fonts.advance(new TrackingGroup(), text, 16);
            assertEquals(2, f.fonts.pendingGlyphCount());
            f.update();
            assertNull(f.fonts.lineMeasurement(null, text, 16, false));
            // Even an externally copied glyph must not bypass provider face selection.
            addGlyph(f.fonts.regular().getData(), '\u4e2d', 25, 32);
            assertNull(f.fonts.lineMeasurement(null, "A\u4e2dV", 16, false));
        }
    }

    @Test void thousandsOfProviderCandidatesDoNotBuildDynamicPrefixesOrCallGlyphLayout() {
        try (Fixture f = Fixture.provider(64, '\0')) {
            assertCandidateWorkIsBounded(f, false);
            assertCandidateWorkIsBounded(f, true);
            assertEquals(0, f.provider.generated);
        }
    }

    @Test void thousandsOfCustomBitmapCandidatesDoNotCallGlyphLayout() {
        try (Fixture f = Fixture.bitmap(48)) {
            assertCandidateWorkIsBounded(f, false);
            assertCandidateWorkIsBounded(f, true);
        }
    }

    @Test void missingGlyphFallbackPreservesOwnerDependencyAndCanUseTheHelperAfterDelivery() throws Exception {
        for (boolean medium : new boolean[]{false, true}) {
            try (Fixture f = Fixture.provider(32, 'Z')) {
                UiContext ui = NoGlUiContext.create(); replaceFonts(ui, f.fonts);
                TrackingGroup root = new TrackingGroup(), owner = new TrackingGroup(), unrelated = new TrackingGroup();
                root.addActor(owner); root.addActor(unrelated);
                String text = "AZAZ AZAZ AZAZ";
                assertNull(f.fonts.lineMeasurement(owner, text, 16, medium));
                String[] before = UiLineBreaker.wrap(ui, text, 16, 40, medium, owner);
                assertEquals(1, f.fonts.pendingGlyphCount());
                root.invalidations = owner.invalidations = unrelated.invalidations = 0;
                assertEquals(1, f.update());
                assertFalse(f.fonts.invalidateMeasuredLayouts(root), "Owner-scoped fallback must not invalidate the whole tree");
                assertEquals(1, owner.invalidations); assertEquals(1, root.invalidations);
                assertEquals(0, unrelated.invalidations);
                String[] after = UiLineBreaker.wrap(ui, text, 16, 40, medium, owner);
                assertFalse(Arrays.equals(before, after), "Delivered metrics must change the existing paragraph's line breaks");
                UiFonts.LineMeasurement measurement = f.fonts.lineMeasurement(owner, text, 16, medium);
                assertNotNull(measurement);
                for (int end = 0; end <= text.length(); end++)
                    assertAdvanceBits(advance(f.fonts, text.substring(0, end), 16, medium), measurement.advance(0, end), "delivered prefix " + end);
            }
        }
    }

    private static void assertCandidateMatrix(UiFonts fonts, int raster) {
        for (float multiplier : new float[]{1, 1.6f, 2}) {
            fonts.setScaleMultiplier(multiplier);
            for (float size : new float[]{13.37f, 16, 24}) {
                for (boolean medium : new boolean[]{false, true}) {
                    for (String paragraph : PARAGRAPHS) {
                        UiFonts.LineMeasurement measurement = fonts.lineMeasurement(null, paragraph, size, medium);
                        assertNotNull(measurement);
                        for (int start = 0; start <= paragraph.length(); start++) {
                            for (int end = start; end <= paragraph.length(); end++)
                                assertCandidate(fonts, measurement, paragraph, start, end, size, medium, raster, multiplier);
                            for (int end = paragraph.length(); end >= start; end--)
                                assertCandidate(fonts, measurement, paragraph, start, end, size, medium, raster, multiplier);
                        }
                        // Vary starts after growing a previous candidate, exercising kerning reset.
                        for (int start = paragraph.length(); start >= 0; start--)
                            assertCandidate(fonts, measurement, paragraph, start, paragraph.length(), size, medium, raster, multiplier);
                    }
                }
            }
        }
    }

    private static void assertCandidate(UiFonts fonts, UiFonts.LineMeasurement measurement, String paragraph,
                                       int start, int end, float size, boolean medium, int raster, float multiplier) {
        float expected = advance(fonts, paragraph.substring(start, end), size, medium);
        float actual = measurement.advance(start, end);
        if (Float.floatToIntBits(expected) != Float.floatToIntBits(actual))
            fail("Advance bits differ for raster=" + raster + " scale=" + multiplier + " size=" + size
                + " medium=" + medium + " range=" + start + ":" + end + " paragraph=" + paragraph
                + " expected=" + expected + " actual=" + actual);
    }

    private static void assertCandidateWorkIsBounded(Fixture f, boolean medium) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 64; i++) builder.append("AV To ");
        String paragraph = builder.toString();
        f.fonts.setScaleMultiplier(1.6f);
        UiFonts.LineMeasurement measurement = f.fonts.lineMeasurement(null, paragraph, 13.37f, medium);
        assertNotNull(measurement);
        int layouts = f.layouts(), probes = f.provider == null ? 0 : f.provider.probes;
        long builds = f.fonts.getDynamicTextBuildCount();
        float result = 0;
        for (int pass = 0; pass < 20; pass++) {
            for (int end = 0; end <= paragraph.length(); end++) result = measurement.advance(0, end);
        }
        assertTrue(result > 0);
        assertEquals(layouts, f.layouts(), "Sequential candidates must not call BitmapFontData.getGlyphs");
        assertEquals(builds, f.fonts.getDynamicTextBuildCount(), "Candidate prefixes must not create DynamicText runs");
        if (f.provider != null) assertEquals(probes, f.provider.probes, "Advance candidates must not repeat provider coverage probes");
    }

    private static float advance(UiFonts fonts, String text, float size, boolean medium) {
        return medium ? fonts.mediumAdvance((Layout)null, text, size) : fonts.advance((Layout)null, text, size);
    }

    private static void assertAdvanceBits(float expected, float actual, String context) {
        assertEquals(Float.floatToIntBits(expected), Float.floatToIntBits(actual), context);
    }

    private static void replaceFonts(UiContext ui, UiFonts fonts) throws Exception {
        ui.fonts().dispose();
        Field field = UiContext.class.getDeclaredField("fonts"); field.setAccessible(true); field.set(ui, fonts);
    }

    private static String printable(String value) { return value.replace("\0", "\\0").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t"); }

    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }

    private static final class CountingData extends BitmapFont.BitmapFontData {
        int layouts;
        @Override public void getGlyphs(GlyphRun run, CharSequence text, int start, int end, BitmapFont.Glyph last) {
            layouts++; super.getGlyphs(run, text, start, end, last);
        }
    }

    private static CountingData data(int raster, boolean medium, char missing) {
        CountingData data = new CountingData();
        data.lineHeight = raster; data.capHeight = raster * .75f; data.spaceXadvance = raster / 2f; data.descent = -raster / 5f;
        for (char character = 32; character < 127; character++) {
            if (character == missing) continue;
            addGlyph(data, character, 7 + character * 7 % 29 + (raster - 32) / 3 + (medium ? 3 : 0), raster);
        }
        addGlyph(data, '\u00e9', raster / 2 + 3, raster); addGlyph(data, '\u0301', 0, raster);
        data.getGlyph('A').setKerning('V', medium ? -11 : -7);
        data.getGlyph('V').setKerning('A', medium ? 5 : 3);
        data.getGlyph('T').setKerning('o', -4);
        data.getGlyph('o').setKerning('T', 5);
        data.getGlyph(' ').setKerning('V', -2);
        data.getGlyph('?').setKerning('A', 4);
        data.getGlyph('i').setKerning('j', -6);
        data.getGlyph('A').setKerning('\u0301', -3);
        data.getGlyph('\u0301').setKerning('V', 2);
        data.missingGlyph = data.getGlyph('?');
        return data;
    }

    private static void addGlyph(BitmapFont.BitmapFontData data, char character, int advance, int raster) {
        BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = character;
        glyph.xadvance = advance; glyph.width = Math.max(0, advance + character % 5 - 2);
        glyph.height = Math.max(1, raster - 7); glyph.xoffset = character % 3 - 1; glyph.yoffset = -glyph.height;
        data.setGlyph(character, glyph);
    }

    private static BitmapFont font(CountingData data) {
        return new BitmapFont(data, Array.with(new TextureRegion()), false) {
            @Override protected void load(BitmapFontData ignored) { }
        };
    }

    private static final class CountingProvider implements UiFontProvider {
        final Array<CountingData> faces = new Array<CountingData>();
        final char missing;
        int probes, generated;
        CountingProvider(char missing) { this.missing = missing; }
        @Override public BitmapFont create(Face face, int rasterSize) {
            CountingData data = data(rasterSize, face == Face.MEDIUM, face == Face.CJK ? '\0' : missing);
            faces.add(data); return font(data);
        }
        @Override public boolean supports(Face face, int codePoint) {
            probes++;
            return face == Face.CJK ? codePoint >= 0x4e00 && codePoint < 0xa000
                : codePoint >= 32 && codePoint < 127 || codePoint == '\u00e9' || codePoint == '\u0301';
        }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) {
            generated++;
            int raster = Math.round(font.getData().lineHeight);
            addGlyph(font.getData(), (char)codePoint, codePoint == missing ? raster + 16 : raster - 3, raster);
            return true;
        }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
    }

    private static final class Fixture implements AutoCloseable {
        final UiFonts fonts;
        final CountingProvider provider;
        final Array<CountingData> bitmapData;
        private Fixture(UiFonts fonts, CountingProvider provider, Array<CountingData> bitmapData) {
            this.fonts = fonts; this.provider = provider; this.bitmapData = bitmapData;
        }
        static Fixture provider(int raster, char missing) {
            Graphics previous = Gdx.graphics;
            try {
                Gdx.graphics = (Graphics)Proxy.newProxyInstance(Graphics.class.getClassLoader(), new Class<?>[]{Graphics.class},
                    (instance, method, args) -> {
                        if (method.getName().equals("getDensity")) return raster / 32f;
                        return defaultValue(method.getReturnType());
                    });
                CountingProvider provider = new CountingProvider(missing);
                UiFonts fonts = new UiFonts(provider);
                assertEquals(raster, fonts.regular().getData().lineHeight);
                return new Fixture(fonts, provider, null);
            } finally { Gdx.graphics = previous; }
        }
        static Fixture bitmap(int raster) {
            CountingData regular = data(raster, false, '\0'), medium = data(raster, true, '\0'), mono = data(raster, false, '\0');
            UiFonts fonts = new UiFonts(font(regular), font(medium), font(mono), raster, false);
            return new Fixture(fonts, null, Array.with(regular, medium, mono));
        }
        int layouts() {
            int count = 0;
            for (CountingData data : provider == null ? bitmapData : provider.faces) count += data.layouts;
            return count;
        }
        int update() {
            GL20 previous = Gdx.gl;
            try {
                Gdx.gl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
                    (instance, method, args) -> defaultValue(method.getReturnType()));
                return fonts.update();
            } finally { Gdx.gl = previous; }
        }
        @Override public void close() { fonts.dispose(); }
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false; if (type == int.class) return 0;
        if (type == long.class) return 0L; if (type == float.class) return 0f;
        if (type == double.class) return 0d; return null;
    }
}
