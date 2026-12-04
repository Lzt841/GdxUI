package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;

/** A one logical pixel divider. */
public class UiSeparator extends Widget {
    private final UiContext ui;
    public UiSeparator(UiContext ui) { this.ui = ui; setTouchable(Touchable.disabled); }
    @Override public float getPrefWidth() { return 1; }
    @Override public float getPrefHeight() { return 1; }
    @Override public void draw(Batch batch, float parentAlpha) { ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().border, WidgetSupport.alpha(this, parentAlpha)); }
}
