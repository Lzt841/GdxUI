package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiNativeWindowAdapter;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.widget.WidgetSupport;
import com.badlogic.gdx.graphics.Color;

/**
 * Flat, self-rendered title bar for an undecorated native desktop window.
 * Connect it to a backend adapter such as the optional {@code ui-lwjgl3} module.
 */
public final class UiNativeTitleBar extends Table {
    public static final float HEIGHT = 44f;

    private final UiContext ui;
    private final UiNativeWindowAdapter window;
    private String title;
    private boolean dragging;
    private long lastClick;
    private int pressedButton;
    private int hoveredButton;
    private int activePointer = -1;

    public UiNativeTitleBar(UiContext ui, String title, UiNativeWindowAdapter window) {
        if (ui == null || window == null) throw new IllegalArgumentException("UI context and native window adapter are required");
        if (!window.isAvailable()) throw new IllegalArgumentException("Native window adapter is not available on this backend");
        this.ui = ui;
        this.window = window;
        setTouchable(Touchable.enabled);
        setTransform(false);
        setName("native-window-titlebar");
        this.title = title == null ? "" : title;
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                activePointer = pointer;
                pressedButton = buttonAt(x, y);
                if (pressedButton != 0) return true;
                long now = TimeUtils.millis();
                if (lastClick != 0 && now - lastClick < 350) {
                    lastClick = 0;
                    UiNativeTitleBar.this.window.toggleMaximize();
                    return true;
                }
                lastClick = now;
                dragging = true;
                UiNativeTitleBar.this.window.beginDrag();
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                if (dragging) UiNativeTitleBar.this.window.drag();
                int next = buttonAt(x, y);
                if (hoveredButton != next) { hoveredButton = next; ui.requestRendering(); }
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                boolean canceled = event.isTouchFocusCancel();
                if (pressedButton != 0) {
                    int action = pressedButton;
                    pressedButton = 0;
                    if (!canceled && buttonAt(x, y) == action) performButton(action);
                }
                if (dragging) {
                    dragging = false;
                    UiNativeTitleBar.this.window.endDrag();
                }
                activePointer = -1;
            }

            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                int next = buttonAt(x, y);
                if (hoveredButton != next) { hoveredButton = next; ui.requestRendering(); }
                return false;
            }

            @Override public void exit(InputEvent event, float x, float y, int pointer, com.badlogic.gdx.scenes.scene2d.Actor toActor) {
                if (pointer == -1 && hoveredButton != 0) { hoveredButton = 0; ui.requestRendering(); }
            }
        });
    }

    public UiNativeTitleBar title(String value) {
        title = value == null ? "" : value;
        ui.requestRendering();
        return this;
    }

    private int buttonAt(float x, float y) { return titleButtonAt(x, y, getWidth(), getHeight()); }

    static int titleButtonAt(float x, float y, float width, float height) {
        if (x < 0 || y < 0 || x >= width || y >= height) return 0;
        if (x >= width - 44) return 3;
        if (x >= width - 88) return 2;
        if (x >= width - 132) return 1;
        return 0;
    }

    private void performButton(int button) {
        if (button == 1) window.minimize();
        else if (button == 2) window.toggleMaximize();
        else if (button == 3) window.close();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = parentAlpha * getColor().a;
        ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().surface, alpha);
        ui.renderer().line(batch, getX(), getY(), getX() + getWidth(), getY(), UiTokens.BORDER_WIDTH, ui.theme().border, alpha);
        boolean isMaximized = window.isMaximized();
        float titleWidth = Math.max(0, getWidth() - 156);
        String visibleTitle = WidgetSupport.ellipsisMedium(ui, title, 12, titleWidth);
        ui.fonts().drawMedium(batch, visibleTitle, getX() + 14,
            ui.fonts().centeredMediumBaseline(getY(), getHeight(), 12), 12, ui.theme().text, alpha);
        drawButton(batch, getWidth() - 132, 44, 1, UiIcon.MINUS, alpha);
        drawButton(batch, getWidth() - 88, 44, 2, isMaximized ? UiIcon.RESTORE : UiIcon.MAXIMIZE, alpha);
        drawButton(batch, getWidth() - 44, 44, 3, UiIcon.CLOSE, alpha);
    }

    private void drawButton(Batch batch, float x, float width, int id, UiIcon icon, float alpha) {
        if (hoveredButton == id || pressedButton == id) {
            ui.renderer().roundRect(batch, getX() + x + 2, getY() + 4, width - 4, HEIGHT - 8,
                5, id == 3 ? ui.theme().danger : ui.theme().hover, alpha);
        }
        ui.renderer().icon(batch, icon, getX() + x + (width - 16) * .5f,
            getY() + (HEIGHT - 16) * .5f, 16,
            hoveredButton == id && id == 3 ? Color.WHITE : ui.theme().muted, alpha);
    }

    @Override public float getMinWidth() { return 280; }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getMinHeight() { return HEIGHT; }
    @Override public float getPrefHeight() { return HEIGHT; }
}
