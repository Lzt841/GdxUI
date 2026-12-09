package com.lzt841.gdxui.svg;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;

/**
 * Scene2D image backed by a cached SVG raster. It rerasterizes only when the SVG,
 * output size, pixel density, or cache generation changes; regular draws are one
 * batched texture draw. This widget renders a texture, not live GPU vector geometry.
 * The shared {@link SvgTextureCache} must be disposed by its owner.
 */
public final class UiSvgImage extends Widget {
    private final SvgTextureCache cache;
    private final Color tint = new Color(Color.WHITE);
    private String svg;
    private TextureRegion region;
    private float pixelsPerUnit = 2f;
    private int rasterWidth = -1, rasterHeight = -1;
    private long rasterGeneration = -1;
    private float resizeElapsed;
    private static final float RESIZE_QUIET_SECONDS = .08f;

    public UiSvgImage(SvgTextureCache cache, String svg) {
        if (cache == null) throw new IllegalArgumentException("An SVG texture cache is required");
        this.cache = cache;
        setTouchable(Touchable.disabled);
        setSvg(svg);
    }

    public UiSvgImage(SvgTextureCache cache, FileHandle file) {
        this(cache, file == null ? null : file.readString("UTF-8"));
    }

    public void setSvg(String svg) {
        if (svg == null || svg.trim().length() == 0) throw new IllegalArgumentException("SVG markup is empty");
        if (svg.equals(this.svg)) return;
        this.svg = svg;
        rasterWidth = rasterHeight = -1;
        region = null;
        requestRendering();
        invalidateHierarchy();
    }

    public String getSvg() { return svg; }

    /** Sets the source to the UTF-8 contents of a libGDX file handle. */
    public void setSvg(FileHandle file) {
        if (file == null || !file.exists()) throw new IllegalArgumentException("SVG file does not exist");
        setSvg(file.readString("UTF-8"));
    }

    /** Supersampling density used for the cached texture. Defaults to 2 raster pixels per stage unit. */
    public void setPixelsPerUnit(float pixelsPerUnit) {
        if (pixelsPerUnit <= 0 || Float.isNaN(pixelsPerUnit) || Float.isInfinite(pixelsPerUnit))
            throw new IllegalArgumentException("Pixel density must be finite and positive");
        if (this.pixelsPerUnit == pixelsPerUnit) return;
        this.pixelsPerUnit = pixelsPerUnit;
        rasterWidth = rasterHeight = -1;
        resizeElapsed = RESIZE_QUIET_SECONDS;
        requestRendering();
    }

    public float getPixelsPerUnit() { return pixelsPerUnit; }

    /** Copies the tint so caller color instances remain independently mutable. */
    public UiSvgImage setTint(Color tint) {
        Color next = tint == null ? Color.WHITE : tint;
        if (next != this.tint && this.tint.r == next.r && this.tint.g == next.g
            && this.tint.b == next.b && this.tint.a == next.a) return this;
        this.tint.set(next);
        requestRendering();
        return this;
    }

    /** Mutable tint. Pass it to setTint after editing it directly to request a redraw. */
    public Color getTint() { return tint; }
    public TextureRegion getTextureRegion() { return region; }

    @Override protected void sizeChanged() {
        // Layout and native-window resize can publish several intermediate
        // sizes per frame. Reuse the last raster while dragging and rasterize
        // only the settled dimensions, rather than blocking each layout pass.
        resizeElapsed = 0;
        requestRendering();
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (resizeElapsed < RESIZE_QUIET_SECONDS) {
            resizeElapsed += Math.max(0, delta);
            requestRendering();
        }
    }

    private void refreshRegion() {
        float width = getWidth(), height = getHeight();
        if (svg == null || width <= 0 || height <= 0) { region = null; return; }
        int requestedWidth = Math.max(1, (int) Math.ceil(width * pixelsPerUnit));
        int requestedHeight = Math.max(1, (int) Math.ceil(height * pixelsPerUnit));
        long generation = cache.generation();
        if (requestedWidth == rasterWidth && requestedHeight == rasterHeight && region != null
            && rasterGeneration == generation) return;
        // A cleared cache must be reacquired immediately: its old textures
        // are already disposed, so the debounce cannot display that region.
        if (region != null && rasterGeneration == generation && resizeElapsed < RESIZE_QUIET_SECONDS) return;
        region = cache.get(svg, requestedWidth, requestedHeight);
        rasterWidth = requestedWidth;
        rasterHeight = requestedHeight;
        rasterGeneration = generation;
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (!isVisible() || svg == null || getWidth() <= 0 || getHeight() <= 0) return;
        refreshRegion();
        if (region == null) return;
        Color actor = getColor();
        float oldColor = batch.getPackedColor();
        batch.setColor(actor.r * tint.r, actor.g * tint.g, actor.b * tint.b,
            actor.a * tint.a * parentAlpha);
        batch.draw(region, getX(), getY(), getWidth(), getHeight());
        batch.setPackedColor(oldColor);
    }

    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }

    private static void requestRendering() { if (Gdx.graphics != null) Gdx.graphics.requestRendering(); }
}
