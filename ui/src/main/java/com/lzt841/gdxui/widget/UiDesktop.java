package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;

/** A lightweight in-app desktop that owns multiple draggable, resizable child windows. */
public final class UiDesktop extends WidgetGroup {
    private final UiContext ui;
    private final Array<UiWindow> windows = new Array<UiWindow>();
    private UiWindow activeWindow;

    public UiDesktop(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UI context is required");
        this.ui = ui;
        setTouchable(Touchable.childrenOnly);
        setName("ui-desktop");
    }

    /** Creates and adds one in-app window. Coordinates are in the desktop's local space. */
    public UiWindow openWindow(String title, Actor content, float x, float y, float width, float height) {
        UiWindow window = new UiWindow(ui, this, title, content);
        window.setBounds(x, y, Math.max(UiWindow.MIN_WIDTH, width), Math.max(UiWindow.MIN_HEIGHT, height));
        addWindow(window);
        return window;
    }

    public UiDesktop addWindow(UiWindow window) {
        if (window == null) throw new IllegalArgumentException("Window is required");
        if (window.getDesktop() != this) throw new IllegalArgumentException("Window belongs to another UiDesktop");
        if (window.getParent() != null && window.getParent() != this) window.remove();
        if (!windows.contains(window, true)) windows.add(window);
        addActor(window);
        activate(window);
        return this;
    }

    public int getWindowCount() { return windows.size; }
    public Array<UiWindow> getWindows() { return new Array<UiWindow>(windows); }
    public UiWindow getActiveWindow() { return activeWindow; }

    void activate(UiWindow window) {
        if (window == null || window.getParent() != this) return;
        if (activeWindow != null && activeWindow != window) activeWindow.setActive(false);
        activeWindow = window;
        window.setActive(true);
        window.toFront();
        ui.requestRendering();
    }

    void forget(UiWindow window) {
        windows.removeValue(window, true);
        if (activeWindow == window) {
            window.setActive(false);
            activeWindow = null;
            Array<Actor> children = getChildren();
            for (int i = children.size - 1; i >= 0; i--) {
                Actor child = children.get(i);
                if (child instanceof UiWindow && child != window && windows.contains((UiWindow)child, true)) {
                    activeWindow = (UiWindow)child;
                    break;
                }
            }
            if (activeWindow != null) activeWindow.setActive(true);
        }
        ui.requestRendering();
    }

    @Override public void setBounds(float x, float y, float width, float height) {
        super.setBounds(x, y, width, height);
        for (UiWindow window : windows) window.desktopResized();
    }
}
