package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.layout.UiWrapLayout;
import com.lzt841.gdxui.widget.UiButton;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiFontLayoutRefreshTest {
    @Test void generatedMetricsReflowAnExistingLayoutWithoutRepeatedAncestorInvalidations() throws Exception {
        UiFonts fonts = new UiFonts(new ChangingWidthProvider());
        GL20 previousGl = Gdx.gl;
        Gdx.gl = mockGl();
        try {
            TrackingGroup root = new TrackingGroup(), nested = new TrackingGroup();
            UiContext ui = context(fonts, root);
            UiWrapLayout wrap = new UiWrapLayout(ui).gap(8);
            UiButton first = new UiButton(ui, "中"), second = new UiButton(ui, "中");
            wrap.add(first).add(second); nested.addActor(wrap); root.addActor(nested);
            wrap.setSize(first.getPrefWidth() + second.getPrefWidth() + 7, 120);
            wrap.validate();
            assertEquals(2, wrap.getRowCount(), "Cold fallback metrics initially require two rows");
            assertFalse(wrap.needsLayout());
            root.invalidations = nested.invalidations = 0;

            assertEquals(1, ui.updateFonts());
            assertTrue(wrap.needsLayout(), "The generated glyph must invalidate the existing wrap layout");
            assertEquals(1, root.invalidations, "Each ancestor is invalidated once per font update");
            assertEquals(1, nested.invalidations);
            wrap.validate();
            assertEquals(1, wrap.getRowCount(), "The smaller generated metrics now fit on one row");
            assertEquals(first.getRight() + 8, second.getX(), .001f);

            root.invalidations = nested.invalidations = 0;
            assertEquals(0, ui.updateFonts());
            assertEquals(0, root.invalidations, "An idle font frame must leave the layout tree alone");
            assertEquals(0, nested.invalidations);
            assertFalse(wrap.needsLayout());
        } finally { Gdx.gl = previousGl; fonts.dispose(); }
    }

    @Test void aBudgetedGlyphBatchInvalidatesTheTreeOncePerUpdate() throws Exception {
        UiFonts fonts = new UiFonts(new ChangingWidthProvider());
        GL20 previousGl = Gdx.gl;
        Gdx.gl = mockGl();
        try {
            TrackingGroup root = new TrackingGroup(), nested = new TrackingGroup(); root.addActor(nested);
            UiContext ui = context(fonts, root); root.invalidations = nested.invalidations = 0;
            fonts.maxGlyphsPerUpdate = 2;
            fonts.requestGlyph('中'); fonts.requestGlyph('文'); fonts.requestGlyph('人');
            assertEquals(2, ui.updateFonts());
            assertEquals(1, root.invalidations); assertEquals(1, nested.invalidations);
            assertEquals(1, ui.updateFonts());
            assertEquals(2, root.invalidations); assertEquals(2, nested.invalidations);
            assertEquals(0, ui.updateFonts());
            assertEquals(2, root.invalidations); assertEquals(2, nested.invalidations);
        } finally { Gdx.gl = previousGl; fonts.dispose(); }
    }

    private static UiContext context(UiFonts fonts, Group root) throws Exception {
        UiContext ui = NoGlUiContext.create();
        set(UiContext.class, ui, "fonts", fonts);
        Class<?> type = Class.forName("sun.misc.Unsafe"); Field singleton = type.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        RootOnlyStage stage = (RootOnlyStage)type.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), RootOnlyStage.class);
        stage.testRoot = root; set(UiContext.class, ui, "stage", stage); return ui;
    }
    private static void set(Class<?> type, Object target, String name, Object value) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
    private static GL20 mockGl() { return (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class}, (proxy, method, args) -> null); }
    private static final class RootOnlyStage extends UiStage {
        private Group testRoot;
        private RootOnlyStage() { super(null); }
        @Override public Group getRoot() { return testRoot; }
    }
    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
    private static final class ChangingWidthProvider implements UiFontProvider {
        @Override public BitmapFont create(Face face, int rasterSize) {
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
            data.lineHeight = rasterSize; data.capHeight = 24; data.descent = -6; data.spaceXadvance = 16;
            glyph(data, '?', 32); glyph(data, ' ', 16);
            return new BitmapFont(data, Array.with(new TextureRegion()), false) { @Override protected void load(BitmapFontData ignored) { } };
        }
        @Override public boolean supports(Face face, int codePoint) { return face == Face.CJK ? codePoint >= 0x4E00 && codePoint < 0xA000 : codePoint >= 32 && codePoint < 127; }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) { glyph(font.getData(), codePoint, 20); return true; }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        private static void glyph(BitmapFont.BitmapFontData data, int codePoint, int width) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = codePoint; glyph.width = glyph.xadvance = width; glyph.height = 24; data.setGlyph(codePoint, glyph);
        }
    }
}
