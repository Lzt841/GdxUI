package com.lzt841.gdxui;

import com.badlogic.gdx.math.Vector2;

/**
 * Marks a control that can own a pointer drag instead of an enclosing scroll
 * pane.  The decision is made after the drag crosses the scroll pane's gesture
 * threshold, allowing taps to keep their normal Scene2D touch focus.
 */
public interface UiGestureTarget {
    /**
     * @param localX down position in this actor's local coordinates
     * @param localY down position in this actor's local coordinates
     * @param button pointer button that started the gesture
     */
    boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY);

    /**
     * Returns the part of the current pointer frame that this control did not
     * already consume. A control that waits for the parent to own a gesture can
     * keep the default implementation; scrolling controls can subtract the
     * movement they consumed before the parent receives the same frame.
     * Deltas and the result are in this actor's local coordinates.
     */
    default void getUnconsumedPointerGestureDelta(float localX, float localY, int button,
                                                   float deltaX, float deltaY, Vector2 out) {
        out.set(deltaX, deltaY);
    }
}
