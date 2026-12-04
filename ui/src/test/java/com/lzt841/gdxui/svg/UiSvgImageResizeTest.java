package com.lzt841.gdxui.svg;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.*;

class UiSvgImageResizeTest {
    private static final String SVG = "<svg/>";
    private static Batch batch() {
        return (Batch)Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[]{Batch.class},
            (proxy, method, args) -> method.getName().equals("getPackedColor") ? 0f : null);
    }
    @Test void resizeDrawsReusePreviousRasterUntilDimensionsSettle() {
        Cache cache = new Cache(); UiSvgImage image = new UiSvgImage(cache, SVG); Batch batch = batch();
        image.setSize(100, 100); image.draw(batch, 1);
        assertEquals(1, cache.calls);
        for (int i = 1; i <= 20; i++) {
            image.setSize(100 + i, 100 + i); image.act(.016f); image.draw(batch, 1);
        }
        assertEquals(1, cache.calls, "intermediate layout sizes must not rasterize");
        image.act(.1f); image.draw(batch, 1);
        assertEquals(2, cache.calls); assertEquals(240, cache.width); assertEquals(240, cache.height);
        image.draw(batch, 1); assertEquals(2, cache.calls);
    }
    @Test void clearingCacheBypassesResizeDebounceAndSourceUpdatesOnDraw() {
        Cache cache = new Cache(); UiSvgImage image = new UiSvgImage(cache, SVG); Batch batch = batch();
        image.setSize(100, 100); image.draw(batch, 1);
        image.setSize(110, 110); cache.clear(); image.draw(batch, 1);
        assertEquals(2, cache.calls);
        image.setSvg("<svg width='200'/>"); image.draw(batch, 1); assertEquals(3, cache.calls);
        assertThrows(IllegalArgumentException.class, () -> image.setPixelsPerUnit(Float.NaN));
    }
    private static final class Cache extends SvgTextureCache {
        int calls, width, height;
        Cache() { super((svg, width, height) -> new byte[0]); }
        @Override public TextureRegion get(String svg, int width, int height) {
            calls++; this.width = width; this.height = height; return new TextureRegion();
        }
    }
}
