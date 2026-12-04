package com.lzt841.gdxui.svg;

/**
 * Platform adapter that turns SVG markup into a transparent PNG at the requested
 * pixel size. Implementations may use a native or Java renderer; decoding the
 * returned PNG and creating the GPU texture is handled by {@link SvgTextureCache}.
 */
public interface SvgRasterizer {
    /**
     * Rasterizes one SVG document. This method may do CPU work and does not need
     * an OpenGL context. The returned image must be PNG encoded and preserve alpha.
     *
     * @param svg complete SVG XML document
     * @param width target pixel width
     * @param height target pixel height
     * @return encoded PNG bytes
     */
    byte[] rasterize(String svg, int width, int height);
}
