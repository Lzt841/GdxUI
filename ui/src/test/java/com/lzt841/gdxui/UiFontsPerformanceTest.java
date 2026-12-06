package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class UiFontsPerformanceTest {
    @Test void stableDynamicTextReusesGeometryAndGlyphLayout() {
        Provider provider = new Provider();
        UiFonts fonts = new UiFonts(provider);
        RecordingBatch recording = new RecordingBatch();
        try {
            fonts.draw(recording.batch, "Stable text", 12.25f, 51.5f, 15, Color.WHITE, 1);
            long builds = fonts.getTextGeometryBuildCount();
            int lookups = ((CountingData) fonts.regular().getData()).lookups;
            for (int frame = 0; frame < 120; frame++)
                fonts.draw(recording.batch, "Stable text", 12.25f, 51.5f, 15, Color.WHITE, 1);
            assertEquals(1, builds);
            assertEquals(builds, fonts.getTextGeometryBuildCount());
            assertEquals(lookups, ((CountingData) fonts.regular().getData()).lookups,
                "stable frames must not rebuild GlyphLayout or invoke incremental getGlyph");
        } finally { fonts.dispose(); }
    }

    @Test void repeatedCaptionsReturnToExactlyTheSameVerticesAfterFarOffscreenCoordinates() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            float x = 61.375f, y = 102.3125f;
            fonts.draw(recording.batch, "09:00 repeated timeline entry", x, y, 13.37f, Color.WHITE, 1);
            float[] original = recording.vertices.clone();
            for (int frame = 0; frame < 8; frame++) {
                for (float far : new float[] {70000.2f, -70000.3f, 1000000.25f, -1000000.5f})
                    fonts.draw(recording.batch, "09:00 repeated timeline entry", far, -far, 13.37f, Color.WHITE, 1);
                fonts.draw(recording.batch, "09:00 repeated timeline entry", x, y, 13.37f, Color.WHITE, 1);
                assertArrayEquals(original, recording.vertices, 0,
                    "glyph positions must derive from an immutable origin, without accumulated float drift");
            }
            assertEquals(1, fonts.getTextGeometryBuildCount());
        } finally { fonts.dispose(); }
    }

    @Test void cachedGeometryMatchesBitmapFontDrawingAtNewPositionsColorsAndSizes() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch actual = new RecordingBatch(), reference = new RecordingBatch();
        try {
            BitmapFont font = fonts.regular();
            for (int frame = 0; frame < 12; frame++) {
                float size = frame < 6 ? 13 : 19;
                float x = frame * 3.125f, y = 81 - frame * 1.5f;
                Color color = frame % 2 == 0 ? Color.WHITE : Color.CORAL;
                float alpha = frame % 3 == 0 ? .37f : 1;
                fonts.draw(actual.batch, "AV label", x, y, size, color, alpha);
                float oldX = font.getScaleX(), oldY = font.getScaleY();
                Color old = new Color(font.getColor());
                font.getData().setScale(size / 32);
                font.setColor(color.r, color.g, color.b, color.a * alpha);
                font.draw(reference.batch, "AV label", x, y);
                font.getData().setScale(oldX, oldY);
                font.setColor(old);
                assertArrayEquals(reference.vertices, actual.vertices, .0001f,
                    "retention must preserve the original glyph quads and packed colors");
            }
            assertEquals(2, fonts.getTextGeometryBuildCount());
        } finally { fonts.dispose(); }
    }

    @Test void portableFontsAlsoRetainTheirTextGeometry() {
        Provider provider = new Provider();
        BitmapFont regular = provider.create(UiFontProvider.Face.REGULAR, 32);
        BitmapFont medium = provider.create(UiFontProvider.Face.MEDIUM, 32);
        BitmapFont mono = provider.create(UiFontProvider.Face.MONO, 32);
        UiFonts fonts = new UiFonts(regular, medium, mono, 32, true);
        RecordingBatch recording = new RecordingBatch();
        try {
            for (int frame = 0; frame < 30; frame++)
                fonts.draw(recording.batch, "Portable text", frame, 80, 14, Color.WHITE, 1);
            assertEquals(1, fonts.getTextGeometryBuildCount());
        } finally { fonts.dispose(); }
    }

    @Test void theSameCaptionAtSeveralSizesDoesNotThrashTheCache() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            for (int frame = 0; frame < 40; frame++) {
                fonts.draw(recording.batch, "Shared caption", 0, 40, 13, Color.WHITE, 1);
                fonts.draw(recording.batch, "Shared caption", 0, 80, 19, Color.WHITE, 1);
            }
            assertEquals(2, fonts.getTextGeometryBuildCount());
            assertEquals(2 * "Shared caption".length(), fonts.getCachedTextCharacterCount());
        } finally { fonts.dispose(); }
    }

    @Test void changingTypographyScaleInvalidatesGeometryAndRetainsTheNewSize() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            fonts.draw(recording.batch, "Scale", 0, 40, 16, Color.WHITE, 1);
            float firstWidth = recording.vertices[15] - recording.vertices[0];
            fonts.setScaleMultiplier(1.5f);
            fonts.draw(recording.batch, "Scale", 0, 40, 16, Color.WHITE, 1);
            assertEquals(firstWidth * 1.5f, recording.vertices[15] - recording.vertices[0], .001f);
            fonts.draw(recording.batch, "Scale", 0, 40, 16, Color.WHITE, 1);
            assertEquals(2, fonts.getTextGeometryBuildCount());
        } finally { fonts.dispose(); }
    }

    @Test void eachFaceRetainsItsOwnGeometryAndDisposalClearsAllBudgets() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        for (int frame = 0; frame < 20; frame++) {
            fonts.draw(recording.batch, "Text", 0, 40, 16, Color.WHITE, 1);
            fonts.drawMedium(recording.batch, "Text", 0, 80, 16, Color.WHITE, 1);
            fonts.drawMono(recording.batch, "Text", 0, 120, 16, Color.WHITE, 1);
        }
        assertEquals(3, fonts.getTextGeometryBuildCount());
        assertEquals(12, fonts.getCachedTextCharacterCount());
        fonts.dispose();
        assertEquals(0, fonts.getCachedTextCharacterCount());
    }

    @Test void deliveredCjkRunsAndAdvanceReuseTheSameFallbackFace() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.width("AV中AV", 16);
            assertEquals(1, fonts.update());
            float expected = fonts.advance("AV", 16) * 2 + 9;
            assertEquals(expected, fonts.advance("AV中AV", 16), .001f);
            fonts.draw(recording.batch, "AV中AV", 0, 60, 16, Color.WHITE, 1);
            long builds = fonts.getTextGeometryBuildCount();
            for (int frame = 0; frame < 30; frame++) {
                assertEquals(expected, fonts.advance("AV中AV", 16), .001f);
                fonts.draw(recording.batch, "AV中AV", frame, 60, 16, Color.WHITE, 1);
            }
            assertEquals(2, builds, "the repeated Latin segment and the CJK segment each need one geometry");
            assertEquals(builds, fonts.getTextGeometryBuildCount());
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void unrelatedGlyphDeliveryPreservesRetainedTextGeometryAndMetrics() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.draw(recording.batch, "Text", 0, 40, 16, Color.WHITE, 1);
            long metrics = fonts.getDynamicTextBuildCount();
            long revision = fonts.textGeneration("Text");
            fonts.requestGlyph(0x4E2D);
            assertEquals(1, fonts.update());
            fonts.draw(recording.batch, "Text", 0, 40, 16, Color.WHITE, 1);
            assertEquals(1, fonts.getTextGeometryBuildCount());
            assertEquals(metrics, fonts.getDynamicTextBuildCount());
            assertEquals(revision, fonts.textGeneration("Text"));
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void deliveredGlyphRefreshesOnlyCaptionsThatUseIt() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.maxGlyphsPerUpdate = 1;
            fonts.draw(recording.batch, "中", 0, 40, 16, Color.WHITE, 1);
            fonts.draw(recording.batch, "文", 0, 40, 16, Color.WHITE, 1);
            long firstRevision = fonts.textGeneration("中"), secondRevision = fonts.textGeneration("文");
            assertEquals(1, fonts.update());
            assertTrue(fonts.textGeneration("中") > firstRevision);
            assertEquals(secondRevision, fonts.textGeneration("文"));
            fonts.draw(recording.batch, "文", 0, 40, 16, Color.WHITE, 1);
            long builds = fonts.getTextGeometryBuildCount();
            fonts.draw(recording.batch, "中", 0, 40, 16, Color.WHITE, 1);
            assertEquals(builds + 1, fonts.getTextGeometryBuildCount(), "A delivered glyph replaces its fallback quad");
            assertEquals(1, fonts.update());
            long chineseRevision = fonts.textGeneration("中");
            fonts.draw(recording.batch, "文", 0, 40, 16, Color.WHITE, 1);
            builds = fonts.getTextGeometryBuildCount();
            fonts.draw(recording.batch, "中", 0, 40, 16, Color.WHITE, 1);
            assertEquals(builds, fonts.getTextGeometryBuildCount());
            assertEquals(chineseRevision, fonts.textGeneration("中"));
            assertTrue(fonts.textGeneration("文") > secondRevision);
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void scaleChangesEveryCaptionRevisionAndEvictedRevisionsStayCorrect() {
        UiFonts fonts = new UiFonts(new Provider());
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            long initial = fonts.textGeneration("中");
            fonts.requestGlyph('中'); fonts.update();
            long delivered = fonts.textGeneration("中");
            assertTrue(delivered > initial);
            for (int i = 0; i < 600; i++) fonts.textGeneration("Caption " + i);
            assertEquals(delivered, fonts.textGeneration("中"), "Eviction must not lose a glyph's last revision");
            fonts.setScaleMultiplier(1.5f);
            assertTrue(fonts.textGeneration("中") > delivered);
            assertEquals(fonts.textGeneration("English"), fonts.typographyGeneration());
            assertEquals(fonts.generation(), fonts.textGeneration(new String(new char[2048])));
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void retainedGeometryHasABoundedCharacterBudget() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            for (int entry = 0; entry < 600; entry++) {
                fonts.draw(recording.batch, "Cache entry " + entry + " with enough glyphs to exercise eviction",
                    0, 40, 16, Color.WHITE, 1);
                assertTrue(fonts.getCachedTextCharacterCount() <= 32768);
                assertTrue(fonts.getCachedTextEntryCount() <= 512);
            }
            assertTrue(fonts.getCachedTextCharacterCount() > 0);
        } finally { fonts.dispose(); }
    }

    @Test void twoHundredVisibleCaptionsRetainGeometryAndMetricsAcrossStableFrames() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        String[] captions = new String[200];
        for (int i = 0; i < captions.length; i++) captions[i] = "Visible table cell " + i;
        try {
            for (String caption : captions) fonts.draw(recording.batch, caption, 0, 40, 14, Color.WHITE, 1);
            long geometries = fonts.getTextGeometryBuildCount();
            long metrics = fonts.getDynamicTextBuildCount();
            for (int frame = 0; frame < 12; frame++) for (String caption : captions)
                fonts.draw(recording.batch, caption, frame, 40, 14, Color.WHITE, 1);
            assertEquals(200, geometries);
            assertEquals(geometries, fonts.getTextGeometryBuildCount(),
                "a viewport of 200 captions must not overflow a 128-entry cache every frame");
            assertEquals(metrics, fonts.getDynamicTextBuildCount());
            assertTrue(fonts.getCachedTextCharacterCount() <= 32768);
        } finally { fonts.dispose(); }
    }

    @Test void lruEvictionPreservesRecentlyUsedGeometryAndMetricsRatherThanClearingEverything() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        String[] captions = new String[612];
        for (int i = 0; i < captions.length; i++) captions[i] = "Caption " + i;
        try {
            for (int i = 0; i < 512; i++) fonts.draw(recording.batch, captions[i], 0, 40, 14, Color.WHITE, 1);
            for (int i = 0; i < 100; i++) fonts.draw(recording.batch, captions[i], 0, 40, 14, Color.WHITE, 1);
            for (int i = 512; i < captions.length; i++)
                fonts.draw(recording.batch, captions[i], 0, 40, 14, Color.WHITE, 1);
            long geometries = fonts.getTextGeometryBuildCount(), metrics = fonts.getDynamicTextBuildCount();
            for (int i = 0; i < 100; i++) fonts.draw(recording.batch, captions[i], 0, 40, 14, Color.WHITE, 1);
            assertEquals(geometries, fonts.getTextGeometryBuildCount());
            assertEquals(metrics, fonts.getDynamicTextBuildCount());
            fonts.draw(recording.batch, captions[100], 0, 40, 14, Color.WHITE, 1);
            assertEquals(geometries + 1, fonts.getTextGeometryBuildCount(), "the actual least-used entry must expire");
            assertEquals(metrics + 1, fonts.getDynamicTextBuildCount());
            assertEquals(512, fonts.getCachedTextEntryCount());
        } finally { fonts.dispose(); }
    }

    @Test void severalTextSizesEvictOnlyAnOldVariant() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            fonts.draw(recording.batch, "Unrelated hot label", 0, 40, 14, Color.WHITE, 1);
            for (int size = 10; size < 18; size++)
                fonts.draw(recording.batch, "Resized label", 0, 80, size, Color.WHITE, 1);
            long builds = fonts.getTextGeometryBuildCount();
            fonts.draw(recording.batch, "Unrelated hot label", 0, 40, 14, Color.WHITE, 1);
            assertEquals(builds, fonts.getTextGeometryBuildCount(), "resizing one label must not evict unrelated text");
            assertTrue(fonts.getCachedTextCharacterCount() <= 32768);
        } finally { fonts.dispose(); }
    }

    @Test void mixedEmojiCaptionsRetainSegmentationAndAdvancesAcrossDrawingAndMeasurement() throws Exception {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        cacheEmoji(fonts.emoji(), "😀");
        String text = "AV 😀 AV\nA😀V";
        try {
            assertEquals(58, fonts.width(text, 16), .001f);
            fonts.draw(recording.batch, text, 0, 80, 16, Color.WHITE, 1);
            long geometry = fonts.getTextGeometryBuildCount(), mixed = fonts.getMixedTextBuildCount(),
                dynamic = fonts.getDynamicTextBuildCount();
            for (int frame = 0; frame < 40; frame++) {
                fonts.draw(recording.batch, text, frame, 80, 16, Color.CORAL, .7f);
                assertEquals(58, fonts.width(text, 16), .001f);
                assertEquals(58, fonts.advance(text, 16), .001f);
            }
            assertEquals(1, mixed);
            assertEquals(mixed, fonts.getMixedTextBuildCount(), "stable mixed drawing must not rebuild substring runs");
            assertEquals(dynamic, fonts.getDynamicTextBuildCount());
            assertEquals(geometry, fonts.getTextGeometryBuildCount());
            fonts.setScaleMultiplier(1.5f);
            assertEquals(87, fonts.advance(text, 16), .001f);
            assertEquals(mixed + 1, fonts.getMixedTextBuildCount());
        } finally { fonts.dispose(); }
    }

    @SuppressWarnings("unchecked")
    private static void cacheEmoji(UiEmojiRenderer renderer, String cluster) throws Exception {
        // Supply only a CPU-side region: parsing/drawing tests do not need a GL context or asset upload.
        Class<?> type = Class.forName("com.lzt841.gdxui.UiEmojiRenderer$Entry");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object entry = constructor.newInstance();
        java.lang.reflect.Field region = type.getDeclaredField("region"); region.setAccessible(true);
        region.set(entry, new TextureRegion());
        java.lang.reflect.Field entries = UiEmojiRenderer.class.getDeclaredField("entries"); entries.setAccessible(true);
        ((java.util.Map<String, Object>) entries.get(renderer)).put(cluster, entry);
    }

    @Test void documentSizedStringsDoNotEnterTheRetainedGeometryCache() {
        UiFonts fonts = new UiFonts(new Provider());
        RecordingBatch recording = new RecordingBatch();
        try {
            char[] characters = new char[1500]; Arrays.fill(characters, 'A');
            fonts.draw(recording.batch, new String(characters), 0, 40, 16, Color.WHITE, 1);
            assertEquals(0, fonts.getCachedTextCharacterCount());
        } finally { fonts.dispose(); }
    }

    @Test void failedGlyphRequestsStillRespectThePerFrameWorkBudget() {
        Provider provider = new Provider(); provider.failGeneration = true;
        UiFonts fonts = new UiFonts(provider);
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            fonts.maxGlyphsPerUpdate = 2;
            for (int point = 0x4E00; point < 0x4E05; point++) fonts.requestGlyph(point);
            assertEquals(0, fonts.update());
            assertEquals(2, provider.attempts);
            assertEquals(3, fonts.pendingGlyphCount());
            assertEquals(0, fonts.generation());
            assertEquals(0, fonts.update());
            assertEquals(4, provider.attempts);
            assertEquals(1, fonts.pendingGlyphCount());
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void failedUploadsRetryTheWholeBatchBeforePublishingItsRevision() {
        Provider provider = new Provider(); provider.failFlushOnce = true;
        UiFonts fonts = new UiFonts(provider);
        GL20 previous = Gdx.gl;
        Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class},
            (proxy, method, args) -> null);
        try {
            float fallback = fonts.width("中", 16);
            long revision = fonts.textGeneration("中");
            assertThrows(IllegalStateException.class, fonts::update);
            assertEquals(1, fonts.pendingGlyphCount(), "CPU glyph presence must not retire a failed upload");
            assertEquals(revision, fonts.textGeneration("中"));
            assertEquals(fallback, fonts.width("中", 16));
            assertEquals(1, fonts.update());
            assertEquals(0, fonts.pendingGlyphCount());
            assertTrue(fonts.textGeneration("中") > revision);
            assertEquals(1, provider.attempts, "Retrying an upload does not rasterize the glyph twice");
            assertNotEquals(fallback, fonts.width("中", 16));
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    private static final class RecordingBatch {
        float[] vertices;
        final Batch batch = (Batch) Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[] {Batch.class},
            (proxy, method, args) -> {
                if (method.getName().equals("draw") && args != null && args.length == 4 && args[1] instanceof float[])
                    vertices = Arrays.copyOfRange((float[]) args[1], (Integer) args[2], (Integer) args[2] + (Integer) args[3]);
                if (method.getName().equals("getColor")) return Color.WHITE;
                return null;
            });
    }

    private static final class CountingData extends BitmapFont.BitmapFontData {
        int lookups;
        @Override public BitmapFont.Glyph getGlyph(char character) { lookups++; return super.getGlyph(character); }
    }

    private static final class Provider implements UiFontProvider {
        boolean failGeneration;
        boolean failFlushOnce;
        int attempts;
        @Override public BitmapFont create(Face face, int rasterSize) {
            CountingData data = new CountingData();
            data.lineHeight = rasterSize; data.capHeight = 24; data.ascent = 4;
            for (int point = 32; point < 127; point++) addGlyph(data, point);
            data.getGlyph('A').setKerning('V', -2);
            return new BitmapFont(data, Array.with(new TextureRegion()), false) {
                @Override protected void load(BitmapFontData ignored) { }
            };
        }
        @Override public boolean supports(Face face, int codePoint) {
            return face == Face.CJK ? codePoint >= 0x4E00 && codePoint < 0xA000
                : codePoint >= 32 && codePoint < 127;
        }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) {
            attempts++;
            if (failGeneration) return false;
            addGlyph(font.getData(), codePoint); return true;
        }
        @Override public void flush(BitmapFont font) {
            if (failFlushOnce) { failFlushOnce = false; throw new IllegalStateException("upload failed"); }
        }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        private static void addGlyph(BitmapFont.BitmapFontData data, int point) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph();
            glyph.id = point; glyph.xadvance = point == ' ' ? 8 : 18;
            glyph.width = point == ' ' ? 0 : 16; glyph.height = 24; glyph.yoffset = -24;
            data.setGlyph(point, glyph);
        }
    }
}
