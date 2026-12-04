package com.lzt841.gdxui.svg;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SvgTextureCacheTest {
    @Test void clearAdvancesGenerationEvenWhenCacheIsEmpty() {
        SvgTextureCache cache = new SvgTextureCache((svg, width, height) -> new byte[0]);
        long initial = cache.generation();
        cache.clear();
        assertEquals(initial + 1, cache.generation());
    }
}
