package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;

/** Optional platform font rasterizer used by {@link UiFonts}. */
public interface UiFontProvider {
    enum Face { REGULAR, MEDIUM, MONO, CJK }

    /** Creates a font with a small starter glyph set and a lazy glyph cache. */
    BitmapFont create(Face face, int rasterSize);

    /** Whether the selected source face contains this Unicode code point. */
    boolean supports(Face face, int codePoint);

    /** Rasterizes one missing code point and uploads any changed atlas page. */
    boolean generateGlyph(BitmapFont font, int codePoint);

    /** Uploads glyphs added since the last flush. Called once per font per frame. */
    void flush(BitmapFont font);

    /** Releases a font and the platform rasterizer that owns it. */
    void dispose(BitmapFont font);
}
