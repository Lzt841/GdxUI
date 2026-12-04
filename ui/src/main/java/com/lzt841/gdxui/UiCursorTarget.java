package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.scenes.scene2d.Actor;

/** Composite actors with an inner text surface can provide a native desktop cursor. */
public interface UiCursorTarget {
    Cursor.SystemCursor getCursor(Actor hovered);
}
