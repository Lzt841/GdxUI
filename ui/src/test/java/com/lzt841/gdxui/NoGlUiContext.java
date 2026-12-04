package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import java.lang.reflect.Field;
import java.util.Locale;

/** Deterministic font measurements for model/layout tests without a GL context. */
public final class NoGlUiContext {
    private NoGlUiContext() { }
    public static UiContext create() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            UiContext ui = (UiContext)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), UiContext.class);
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData(); data.lineHeight = 32; data.capHeight = 24; data.spaceXadvance = 16; data.descent = -6;
            for (int c = 32; c < 127; c++) { BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = c; glyph.xadvance = glyph.width = 16; glyph.height = 24; data.setGlyph(c, glyph); }
            BitmapFont font = new BitmapFont(data, Array.with(new TextureRegion()), false) { @Override protected void load(BitmapFontData ignored) { } };
            set(ui, "fonts", new UiFonts(font, font, font, 32, false)); set(ui, "metrics", new UiMetrics(null));
            set(ui, "localization", new UiLocalization(Locale.ENGLISH)); set(ui, "theme", UiTheme.light());
            return ui;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void set(UiContext ui, String name, Object value) throws ReflectiveOperationException { Field field = UiContext.class.getDeclaredField(name); field.setAccessible(true); field.set(ui, value); }
}
