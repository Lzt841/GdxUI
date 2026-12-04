package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.utils.Array;

/** Keeps FreeType's packer pages independent from borrowed fallback-font pages. */
final class UiFreeTypeFontData extends FreeTypeFontGenerator.FreeTypeBitmapFontData {
    private Array<TextureRegion> renderRegions;

    void bindRenderRegions(Array<TextureRegion> renderRegions) {
        this.renderRegions = renderRegions;
        // FreeType's packer appends by regions.size. Letting an editor append CJK
        // pages to that same array would occupy future packer page indices.
        regions = new Array<TextureRegion>(regions);
    }

    @Override public BitmapFont.Glyph getGlyph(char character) {
        BitmapFont.Glyph[] page = ((BitmapFont.BitmapFontData) this).glyphs[character >>> 9];
        boolean wasCached = page != null && page[character & 0x1FF] != null;
        BitmapFont.Glyph glyph = super.getGlyph(character);
        if (!wasCached && glyph != null && glyph != missingGlyph) mapNewGlyph(glyph);
        return glyph;
    }

    /** Called only once for each newly generated, packer-indexed glyph. */
    void mapNewGlyph(BitmapFont.Glyph glyph) {
        if (renderRegions == null || glyph.page < 0 || glyph.page >= regions.size) return;
        TextureRegion region = regions.get(glyph.page);
        int renderPage = renderRegions.indexOf(region, true);
        if (renderPage < 0) {
            renderPage = renderRegions.size;
            renderRegions.add(region);
        }
        glyph.page = renderPage;
    }
}
