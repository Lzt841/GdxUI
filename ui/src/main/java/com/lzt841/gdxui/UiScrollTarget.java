package com.lzt841.gdxui;

import com.badlogic.gdx.scenes.scene2d.Actor;

/** Composite widgets can route wheel events to an inner editor before an enclosing scroll pane. */
public interface UiScrollTarget {
    Actor getScrollTarget();
}
