package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.PixmapPacker;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiFreeTypeFontDataTest {
    @Test void fontAtlasKeepsSmallLinearFilterPaddingWithoutBorderDuplication() {
        PixmapPacker packer = FreeTypeUiFontProvider.createAtlasPacker();
        try {
            assertEquals(1024, packer.getPageWidth());
            assertEquals(2, packer.getPadding());
            assertFalse(packer.getDuplicateBorder());
        } finally { packer.dispose(); }
    }

    @Test void fontSamplingUsesLinearFilteringWithoutMipmaps() {
        FreeTypeFontGenerator.FreeTypeFontParameter parameter =
            new FreeTypeFontGenerator.FreeTypeFontParameter();
        FreeTypeUiFontProvider.configureTextureSampling(parameter);

        assertFalse(parameter.genMipMaps);
        assertEquals(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, parameter.minFilter);
        assertEquals(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, parameter.magFilter);
    }

    @Test void fontRasterizationFavorsOutlineFidelityAndGrayscaleEdges() {
        FreeTypeFontGenerator.FreeTypeFontParameter parameter =
            new FreeTypeFontGenerator.FreeTypeFontParameter();
        FreeTypeUiFontProvider.configureAntialiasing(parameter);

        assertEquals(FreeTypeFontGenerator.Hinting.AutoSlight, parameter.hinting);
        assertEquals(0.8f, parameter.gamma, 0.0001f);
    }

    @Test void laterPackerPagesDoNotOverwriteBorrowedFallbackPages() {
        UiFreeTypeFontData data = new UiFreeTypeFontData();
        TextureRegion first = new TextureRegion();
        TextureRegion borrowedCjk = new TextureRegion();
        TextureRegion second = new TextureRegion();
        Array<TextureRegion> renderRegions = Array.with(first);
        data.regions = renderRegions;
        data.bindRenderRegions(renderRegions);

        renderRegions.add(borrowedCjk);
        assertEquals(1, data.regions.size);
        data.regions.add(second);
        BitmapFont.Glyph newlyPacked = new BitmapFont.Glyph();
        newlyPacked.id = 0x3A9;
        newlyPacked.page = 1;
        data.mapNewGlyph(newlyPacked);

        assertEquals(2, newlyPacked.page);
        assertSame(borrowedCjk, renderRegions.get(1));
        assertSame(second, renderRegions.get(2));
        assertSame(second, data.regions.get(1));
        assertEquals(2, data.regions.size);
    }

    @Test void cachedBorrowedGlyphKeepsItsRenderPage() {
        UiFreeTypeFontData data = new UiFreeTypeFontData();
        Array<TextureRegion> renderRegions = Array.with(new TextureRegion());
        data.regions = renderRegions;
        data.bindRenderRegions(renderRegions);
        renderRegions.add(new TextureRegion());
        BitmapFont.Glyph borrowed = new BitmapFont.Glyph();
        borrowed.id = 0x4E2D;
        borrowed.page = 1;
        data.setGlyph(borrowed.id, borrowed);

        assertSame(borrowed, data.getGlyph((char) borrowed.id));
        assertEquals(1, borrowed.page);
        assertEquals(1, data.regions.size);
    }

    @Test void multipleGlyphsOnTheSameNewPageReuseOneRenderRegion() {
        UiFreeTypeFontData data = new UiFreeTypeFontData();
        Array<TextureRegion> renderRegions = Array.with(new TextureRegion());
        data.regions = renderRegions;
        data.bindRenderRegions(renderRegions);
        renderRegions.add(new TextureRegion());
        data.regions.add(new TextureRegion());
        for (int i = 0; i < 3; i++) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph();
            glyph.page = 1;
            data.mapNewGlyph(glyph);
            assertEquals(2, glyph.page);
        }
        assertEquals(3, renderRegions.size);
    }

}
