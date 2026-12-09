package com.lzt841.gdxui.svg;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Disposable;

/** Scene2D host for a live GPU vector scene with play, pause and seek controls. */
public final class UiSvgVector extends Widget implements Disposable {
    private final SvgVectorDocument document;
    private final boolean ownsDocument;
    private final Color tint = new Color(Color.WHITE);
    private final Color combined = new Color(Color.WHITE);
    private boolean playing, disposed;
    private float speed = 1f;

    /** The caller retains ownership of the document. */
    public UiSvgVector(SvgVectorDocument document) { this(document, false); }

    public UiSvgVector(SvgVectorDocument document, boolean ownsDocument) {
        if (document == null) throw new IllegalArgumentException("A vector SVG document is required");
        this.document = document;
        this.ownsDocument = ownsDocument;
        playing = document.isAnimated();
        setTouchable(Touchable.disabled);
        setSize(document.getWidth(), document.getHeight());
    }

    public SvgVectorDocument getDocument() { return document; }
    public boolean isPlaying() { return playing; }
    public UiSvgVector play() { playing = true; requestRendering(); return this; }
    public UiSvgVector pause() { playing = false; return this; }
    public UiSvgVector seek(float seconds) { document.setTime(seconds); requestRendering(); return this; }
    public UiSvgVector speed(float speed) {
        if (Float.isNaN(speed) || Float.isInfinite(speed) || speed < 0)
            throw new IllegalArgumentException("Playback speed must be finite and non-negative");
        if (this.speed == speed) return this;
        this.speed = speed;
        if (speed > 0 && !disposed && playing && ascendantsVisible() && document.isAnimated()) requestRendering();
        return this;
    }
    public UiSvgVector tint(Color color) { tint.set(color == null ? Color.WHITE : color); requestRendering(); return this; }

    @Override public void act(float delta) {
        super.act(delta);
        // Scene2D still acts descendants of hidden groups. Keep application
        // Actions running, but do not let a hidden page's built-in animation
        // keep a noncontinuous renderer awake.
        if (disposed || !playing || speed == 0 || delta < 0 || !Float.isFinite(delta)
            || !ascendantsVisible() || !document.isAnimated()) return;
        if (delta > 0) {
            float previous = document.getTime(), next = previous + delta * speed;
            if (!Float.isFinite(next) || next == previous) return;
            document.setTime(next);
        }
        // The first frame after a backend resume can have a zero time step.
        // Schedule the next one even though the timeline has not advanced yet.
        requestRendering();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (disposed || getWidth() <= 0 || getHeight() <= 0) return;
        Color actor = getColor();
        combined.set(tint.r * actor.r, tint.g * actor.g, tint.b * actor.b, tint.a * actor.a);
        document.draw(batch, getX(), getY(), getWidth(), getHeight(), combined, parentAlpha);
    }

    @Override public float getPrefWidth() { return document.getWidth(); }
    @Override public float getPrefHeight() { return document.getHeight(); }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        if (ownsDocument) document.dispose();
    }

    private static void requestRendering() { if (Gdx.graphics != null) Gdx.graphics.requestRendering(); }
}
