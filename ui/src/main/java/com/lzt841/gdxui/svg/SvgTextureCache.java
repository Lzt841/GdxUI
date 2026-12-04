package com.lzt841.gdxui.svg;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;

import java.util.HashMap;
import java.util.Map;

/**
 * GL-thread texture cache for rasterized SVG documents. Identical markup and
 * target dimensions share one texture, so scene actors can reuse vector assets
 * without parsing or uploading them every frame.
 */
public class SvgTextureCache implements Disposable {
    private final SvgRasterizer rasterizer;
    private final Map<Key, TextureRegion> regions = new HashMap<Key, TextureRegion>();
    private final Map<Key, Texture> textures = new HashMap<Key, Texture>();
    private boolean disposed;
    private long generation;

    public SvgTextureCache(SvgRasterizer rasterizer) {
        if (rasterizer == null) throw new IllegalArgumentException("An SVG rasterizer is required");
        this.rasterizer = rasterizer;
    }

    /** Rasterizes and caches SVG markup at the given output pixel dimensions. Call on the GL thread. */
    public TextureRegion get(String svg, int width, int height) {
        if (disposed) throw new IllegalStateException("SVG cache is disposed");
        if (svg == null || svg.trim().length() == 0) throw new IllegalArgumentException("SVG markup is empty");
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("SVG target size must be positive");
        Key key = new Key(svg, width, height);
        TextureRegion existing = regions.get(key);
        if (existing != null) return existing;

        byte[] png = rasterizer.rasterize(svg, width, height);
        if (png == null || png.length == 0) throw new IllegalStateException("SVG rasterizer returned no PNG data");
        Pixmap pixmap = new Pixmap(png, 0, png.length);
        try {
            Texture texture = new Texture(pixmap, false);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            TextureRegion region = new TextureRegion(texture);
            textures.put(key, texture);
            regions.put(key, region);
            return region;
        } finally {
            pixmap.dispose();
        }
    }

    /** Loads a UTF-8 SVG file and caches its raster at the requested pixel size. */
    public TextureRegion get(FileHandle file, int width, int height) {
        if (file == null || !file.exists()) throw new IllegalArgumentException("SVG file does not exist");
        return get(file.readString("UTF-8"), width, height);
    }

    public int cachedTextureCount() { return textures.size(); }

    /** Changes whenever {@link #clear()} invalidates regions previously returned by this cache. */
    public long generation() { return generation; }

    /** Releases all cached GPU textures. The cache may be reused after clearing. */
    public void clear() {
        for (Texture texture : textures.values()) texture.dispose();
        textures.clear();
        regions.clear();
        generation++;
    }

    @Override public void dispose() {
        if (disposed) return;
        clear();
        disposed = true;
    }

    private static final class Key {
        final String svg;
        final int width, height;
        Key(String svg, int width, int height) { this.svg = svg; this.width = width; this.height = height; }
        @Override public int hashCode() {
            int result = svg.hashCode();
            result = 31 * result + width;
            return 31 * result + height;
        }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Key)) return false;
            Key key = (Key) other;
            return width == key.width && height == key.height && svg.equals(key.svg);
        }
    }
}
