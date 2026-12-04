package com.lzt841.gdxui.svg.batik;

import com.lzt841.gdxui.svg.SvgTextureCache;

/** Convenience cache that wires the desktop Batik rasterizer into GdxUI. */
public final class BatikSvgTextureCache extends SvgTextureCache {
    public BatikSvgTextureCache() {
        super(new BatikSvgRasterizer());
    }
}
