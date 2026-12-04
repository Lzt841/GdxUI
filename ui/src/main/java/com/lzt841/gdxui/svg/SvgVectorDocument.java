package com.lzt841.gdxui.svg;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.utils.Disposable;

/**
 * A parsed vector scene and its animation timeline. Implementations draw path
 * geometry at the current view scale; they do not cache a bitmap of the SVG.
 * Documents and their GL resources belong to the application that creates them.
 */
public interface SvgVectorDocument extends Disposable {
    float getWidth();
    float getHeight();
    boolean isAnimated();
    float getTime();

    /** Updates the document timeline in seconds, on the rendering thread. */
    void setTime(float seconds);

    /**
     * Draws with a contain fit inside the supplied bounds. The batch must be
     * drawing. A backend may flush it while drawing its own geometry, and must
     * restore GL state used by subsequent Scene2D actors.
     */
    void draw(Batch batch, float x, float y, float width, float height, Color tint, float alpha);
}
