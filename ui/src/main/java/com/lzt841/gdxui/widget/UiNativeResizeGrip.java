package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiNativeWindowAdapter;

/** Self-rendered resize affordance for undecorated native windows. */
public final class UiNativeResizeGrip extends Widget implements UiCursorTarget {
    private final UiContext ui;
    private final UiNativeWindowAdapter window;
    private boolean dragging;
    private boolean hovered;
    private int activePointer = -1;

    public UiNativeResizeGrip(UiContext ui, UiNativeWindowAdapter window) {
        if (ui == null || window == null) throw new IllegalArgumentException("UI context and native adapter are required");
        this.ui = ui;
        this.window = window;
        setTouchable(Touchable.enabled);
        setSize(com.lzt841.gdxui.UiTokens.HEIGHT_TOUCH_TARGET,
            com.lzt841.gdxui.UiTokens.HEIGHT_TOUCH_TARGET);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || activePointer != -1 || !resizable()) return false;
                dragging = true;
                activePointer = pointer;
                hovered = true;
                window.beginResize(UiNativeWindowAdapter.RESIZE_RIGHT | UiNativeWindowAdapter.RESIZE_BOTTOM);
                ui.requestRendering();
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (!dragging || pointer != activePointer) return;
                if (!resizable()) { finishResize(); return; }
                window.resizeToPointer();
                ui.requestRendering();
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                finishResize();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                hovered = resizable();
                ui.requestRendering();
                return hovered;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1) {
                    hovered = false;
                    ui.requestRendering();
                }
            }
        });
    }

    private boolean resizable() { return window.isAvailable() && window.supportsEdgeResize() && !window.isMaximized(); }

    private void finishResize() {
        dragging = hovered = false;
        activePointer = -1;
        window.endResize();
        ui.requestRendering();
    }

    @Override public Actor hit(float x, float y, boolean touchable) {
        return resizable() ? super.hit(x, y, touchable) : null;
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (dragging && !resizable()) finishResize();
    }

    @Override public Cursor.SystemCursor getCursor(Actor hoveredActor) {
        return resizable() ? Cursor.SystemCursor.NWSEResize : Cursor.SystemCursor.Arrow;
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (!resizable()) return;
        float x = getX(), y = getY(), size = Math.min(getWidth(), getHeight());
        float alpha = hovered || dragging ? parentAlpha : parentAlpha * .7f;
        for (int i = 0; i < 3; i++) {
            float inset = 5 + i * 4;
            ui.renderer().line(batch, x + size - inset - 5, y + 2, x + size - 2, y + inset + 3,
                1.2f, hovered || dragging ? ui.theme().accent : ui.theme().subtle, alpha);
        }
    }
}
