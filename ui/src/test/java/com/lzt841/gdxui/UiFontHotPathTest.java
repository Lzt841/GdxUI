package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout.GlyphRun;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextArea;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Counts native coverage probes and font layout calls instead of timing noisy CI frames. */
class UiFontHotPathTest {
    @Test void warmTextMeasurementAvoidsRepeatedCoverageProbesAndGlyphLayouts() {
        CountingProvider provider = new CountingProvider(); UiFonts fonts = new UiFonts(provider);
        try {
            String text = "Stable toolbar title"; int[] boundaries = UiTextBoundary.boundaries(text);
            float expected = fonts.width(text, 13); fonts.advance(text, 13); fonts.caretAdvances(text, boundaries, 13);
            int probes = provider.probes, layouts = provider.layouts();
            for (int i = 0; i < 1000; i++) {
                assertEquals(expected, fonts.width(text, 13)); fonts.advance(text, 13); fonts.caretAdvances(text, boundaries, 13);
            }
            assertEquals(probes, provider.probes, "A static caption must not repeat source-face/JNI probes");
            assertEquals(layouts, provider.layouts(), "A cached width must not rebuild GlyphLayout");
            System.out.println("FONT_HOT_PATH iterations=1000 additionalCoverageProbes=" + (provider.probes - probes)
                + " additionalGlyphLayouts=" + (provider.layouts() - layouts));
        } finally { fonts.dispose(); }
    }

    @Test void dynamicRunsInvalidateAfterGlyphDeliveryAndScaleChanges() {
        CountingProvider provider = new CountingProvider(); UiFonts fonts = new UiFonts(provider); GL20 previous = Gdx.gl;
        Gdx.gl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class}, (proxy, method, args) -> null);
        try {
            assertEquals(13, fonts.width("中", 13), .001f);
            assertEquals(1, fonts.update());
            assertEquals(8.125f, fonts.width("中", 13), .001f);
            int layouts = provider.layouts(), probes = provider.probes;
            fonts.setScaleMultiplier(2);
            assertEquals(16.25f, fonts.width("中", 13), .001f);
            assertTrue(provider.layouts() > layouts, "A generation change refreshes cached metrics");
            assertEquals(probes, provider.probes, "Source coverage does not change with scale/glyph delivery");
            assertEquals(0, fonts.pendingGlyphCount());
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void textCachesBoundEntryCountCharactersAndSkipDocumentSizedStrings() throws Exception {
        CountingProvider provider = new CountingProvider(); UiFonts fonts = new UiFonts(provider);
        try {
            for (int i = 0; i < 1200; i++) fonts.width("Item " + i + " " + repeat('a', 180), 13);
            for (int i = 0; i < 600; i++) fonts.width("Mixed " + i + " 😀 " + repeat('a', 100), 13);
            Object cache = ((ObjectMap<Object, Object>)field(fonts, "textCaches")).get(fonts.regular());
            String[] names = {"dynamic", "emoji", "requested", "mixed"};
            int[] counts = new int[names.length];
            for (int index = 0; index < names.length; index++) {
                Object lru = field(cache, names[index]);
                ObjectMap<?, ?> entries = (ObjectMap<?, ?>)field(lru, "entries");
                counts[index] = entries.size;
                assertTrue(entries.size > 0 && entries.size <= 512, names[index] + " must obey the 512-entry LRU budget");
                assertTrue((Integer)field(lru, "characters") <= 32768, names[index] + " must obey the character budget");
            }
            fonts.width(repeat('a', 2048), 13);
            for (int index = 0; index < names.length; index++)
                assertEquals(counts[index], ((ObjectMap<?, ?>)field(field(cache, names[index]), "entries")).size,
                    "document-sized text must not enter " + names[index]);
            fonts.dispose(); assertEquals(0, ((ObjectMap<?, ?>)field(fonts, "textCaches")).size);
        } finally { fonts.dispose(); }
    }

    @Test void idleUpdatesDoNotAllocateBatchScratchOrRequireGl() throws Exception {
        UiFonts fonts = new UiFonts(new CountingProvider()); GL20 previous = Gdx.gl; Gdx.gl = null;
        try {
            Object touched = field(fonts, "touchedFonts"), generated = field(fonts, "generatedCjkCodePoints");
            for (int i = 0; i < 1000; i++) assertEquals(0, fonts.update());
            assertSame(touched, field(fonts, "touchedFonts")); assertSame(generated, field(fonts, "generatedCjkCodePoints"));
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void labelsAndLargeTextAreasReuseSettledMeasurements() throws Exception {
        CountingProvider provider = new CountingProvider(); UiFonts fonts = new UiFonts(provider);
        try {
            UiContext ui = NoGlUiContext.create(); set(ui, "fonts", fonts);
            UiLabel label = new UiLabel(ui, "File Browser", 13);
            float original = label.getPrefWidth(); int layouts = provider.layouts();
            for (int i = 0; i < 1000; i++) assertEquals(original, label.getPrefWidth());
            assertEquals(layouts, provider.layouts()); label.setText("A"); assertTrue(label.getPrefWidth() < original);
            StringBuilder document = new StringBuilder(); for (int i = 0; i < 2000; i++) { if (i > 0) document.append('\n'); document.append("Line ").append(i).append(" content"); }
            UiTextArea area = new UiTextArea(ui).lineNumbers(true).text(document.toString()); area.setSize(300, 200);
            Method lines = method(area, "visualLines"), maxX = method(area, "maxScrollX"), number = method(area, "numberWidth"), visualIndex = method(area, "visualIndexForCaret", int.class);
            Object cachedLines = lines.invoke(area); layouts = provider.layouts(); int probes = provider.probes;
            for (int i = 0; i < 1000; i++) {
                assertSame(cachedLines, lines.invoke(area)); maxX.invoke(area); number.invoke(area);
                assertEquals(1999, visualIndex.invoke(area, document.length()));
            }
            assertEquals(layouts, provider.layouts()); assertEquals(probes, provider.probes);
        } finally { fonts.dispose(); }
    }

    private static Object field(Object target, String name) throws Exception { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
    private static void set(Object target, String name, Object value) throws Exception { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
    private static Method method(Object target, String name, Class<?>... types) throws Exception { Method method = target.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method; }
    private static String repeat(char value, int count) { StringBuilder out = new StringBuilder(count); for (int i = 0; i < count; i++) out.append(value); return out.toString(); }
    private static final class CountingData extends BitmapFont.BitmapFontData {
        int layouts;
        @Override public void getGlyphs(GlyphRun run, CharSequence text, int start, int end, BitmapFont.Glyph last) { layouts++; super.getGlyphs(run, text, start, end, last); }
    }
    private static final class CountingProvider implements UiFontProvider {
        final Array<CountingData> data = new Array<CountingData>(); int probes;
        @Override public BitmapFont create(Face face, int rasterSize) {
            CountingData fontData = new CountingData(); fontData.lineHeight = 32; fontData.capHeight = 24; fontData.spaceXadvance = 16; fontData.descent = -6;
            if (face == Face.CJK) glyph(fontData, '?', 32);
            else for (int c = 32; c < 127; c++) glyph(fontData, c, 16);
            data.add(fontData);
            return new BitmapFont(fontData, Array.with(new TextureRegion()), false) { @Override protected void load(BitmapFontData ignored) { } };
        }
        @Override public boolean supports(Face face, int codePoint) { probes++; return face == Face.CJK ? codePoint >= 0x4E00 && codePoint < 0xA000 : codePoint >= 32 && codePoint < 127; }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) { glyph(font.getData(), codePoint, 20); return true; }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        int layouts() { int count = 0; for (CountingData fontData : data) count += fontData.layouts; return count; }
        private static void glyph(BitmapFont.BitmapFontData data, int codePoint, int width) { BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = codePoint; glyph.width = glyph.xadvance = width; glyph.height = 24; data.setGlyph(codePoint, glyph); }
    }
}
