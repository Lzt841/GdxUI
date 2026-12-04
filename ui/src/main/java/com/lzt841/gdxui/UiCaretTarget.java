package com.lzt841.gdxui;

import com.badlogic.gdx.math.Rectangle;

/** A custom text editor that can report its insertion caret in stage coordinates. */
public interface UiCaretTarget {
    /** Returns the current caret bounds in stage coordinates. */
    Rectangle getCaretBounds();
}
