package com.lzt841.gdxui;

import com.badlogic.gdx.scenes.scene2d.Actor;

/** Creates window content with the UI resources belonging to its target window. */
public interface UiWindowContentFactory {
    Actor create(UiContext context);
}
