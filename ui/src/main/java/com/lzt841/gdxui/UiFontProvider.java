package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;

/** Optional platform font rasterizer used by {@link UiFonts}. */
public interface UiFontProvider {
    enum Face { REGULAR, MEDIUM, MONO, CJK }

    /**
     * Creates a font with a small starter glyph set and a lazy glyph cache.
     * Atlas regions grow by appending pages; existing pages, glyph metrics and UVs
     * stay valid for the font's lifetime so retained drawing geometry can be reused.
     * Replace the UiFonts collection when replacing a source or repacking old pages.
     */
    BitmapFont create(Face face, int rasterSize);

    /**
     * Creates the CJK fallback for this collection's regular font. A provider may pack their
     * glyphs into the same texture pages. Font metrics and glyph tables remain independent;
     * disposing either font must leave the other usable. The default delegates to the
     * provider's existing {@code create(Face.CJK, rasterSize)} implementation.
     */
    default BitmapFont createFallback(BitmapFont regular, int rasterSize) {
        return create(Face.CJK, rasterSize);
    }

    /** Whether the selected source face contains this Unicode code point. */
    boolean supports(Face face, int codePoint);

    /** Rasterizes one missing code point. Existing glyphs must remain unchanged. */
    boolean generateGlyph(BitmapFont font, int codePoint);

    /** Uploads glyphs added since the last flush. Called once per font per frame. */
    void flush(BitmapFont font);

    /** Releases a font and the platform rasterizer that owns it. */
    void dispose(BitmapFont font);
}
