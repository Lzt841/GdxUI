package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;

/**
 * Self-rendered in-app window. Add windows to a {@link UiDesktop} for stacking,
 * dragging, resizing, collapsing and maximizing within the application surface.
 */
public final class UiWindow extends WidgetGroup {
    public static final float TITLE_BAR_HEIGHT = 44f;
    public static final float MIN_WIDTH = 280f;
    public static final float MIN_HEIGHT = 180f;
    private static final float BUTTON_WIDTH = 44f;
    private static final float RESIZE_GRIP = 44f;

    private final UiContext ui;
    private final UiDesktop desktop;
    private Actor content;
    private String title;
    private Runnable closeAction;
    private boolean active, minimized, maximized, dragging, resizing;
    private int activePointer = -1;
    private float oldX, oldY, oldWidth, oldHeight;
    private float lastPointerX, lastPointerY;
    private float restoreHeight;
    private float minimumWidth = MIN_WIDTH, minimumHeight = MIN_HEIGHT;
    private long lastTitleClick;
    private int hoveredButton;
    private int actionDown;

    UiWindow(UiContext ui, UiDesktop desktop, String title, Actor content) {
        this.ui = ui;
        this.desktop = desktop;
        this.title = title == null ? "Window" : title;
        setTouchable(Touchable.enabled);
        setTransform(true);
        setName("ui-window");
        if (content != null) setContent(content);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                UiWindow.this.desktop.activate(UiWindow.this);
                Actor target = event.getTarget();
                if (content != null && (target == content || target.isDescendantOf(content))) return false;
                activePointer = pointer;
                int hit = buttonAt(x, y);
                if (hit != 0) { actionDown = hit; return true; }
                if (y >= getHeight() - TITLE_BAR_HEIGHT) {
                    long now = com.badlogic.gdx.utils.TimeUtils.millis();
                    if (lastTitleClick != 0 && now - lastTitleClick < 350) {
                        lastTitleClick = 0;
                        toggleMaximize();
                        return true;
                    }
                    lastTitleClick = now;
                    if (maximized) restore();
                    dragging = true;
                    lastPointerX = event.getStageX(); lastPointerY = event.getStageY();
                    return true;
                }
                if (!minimized && x >= getWidth() - RESIZE_GRIP && y <= RESIZE_GRIP) {
                    resizing = true;
                    lastPointerX = event.getStageX(); lastPointerY = event.getStageY();
                    return true;
                }
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                float dx = event.getStageX() - lastPointerX;
                float dy = event.getStageY() - lastPointerY;
                if (dragging) {
                    moveWindowBy(dx, dy);
                    lastPointerX = event.getStageX(); lastPointerY = event.getStageY();
                } else if (resizing) {
                    resizeBy(dx, -dy);
                    lastPointerX = event.getStageX(); lastPointerY = event.getStageY();
                }
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                boolean canceled = event.isTouchFocusCancel();
                if (actionDown != 0) {
                    int action = actionDown;
                    actionDown = 0;
                    if (!canceled && buttonAt(x, y) == action) performButton(action);
                }
                dragging = false;
                resizing = false;
                activePointer = -1;
            }

            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                int next = buttonAt(x, y);
                if (next != hoveredButton) { hoveredButton = next; ui.requestRendering(); }
                return false;
            }

            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1 && hoveredButton != 0) { hoveredButton = 0; ui.requestRendering(); }
            }
        });
    }

    public UiDesktop getDesktop() { return desktop; }
    public String getTitle() { return title; }
    public UiWindow title(String title) { this.title = title == null ? "" : title; ui.requestRendering(); return this; }
    public Actor getContent() { return content; }
    public UiWindow onClose(Runnable action) { closeAction = action; return this; }
    /** Sets the smallest usable in-app window size. */
    public UiWindow minimumSize(float width, float height) {
        minimumWidth = Math.max(220, width);
        minimumHeight = Math.max(TITLE_BAR_HEIGHT + 36, height);
        setSize(Math.max(getWidth(), minimumWidth), Math.max(getHeight(), minimumHeight));
        return this;
    }
    public boolean isActive() { return active; }
    public boolean isMinimized() { return minimized; }
    public boolean isMaximized() { return maximized; }

    public UiWindow setContent(Actor actor) {
        if (content != null) content.remove();
        content = actor;
        if (content != null) addActor(content);
        layoutContent();
        return this;
    }

    public void close() {
        if (closeAction != null) closeAction.run();
        remove();
    }

    @Override public boolean remove() {
        if (getParent() == desktop) desktop.forget(this);
        return super.remove();
    }

    public void minimize() {
        if (minimized) return;
        if (maximized) restore();
        restoreHeight = getHeight();
        minimized = true;
        setHeight(TITLE_BAR_HEIGHT);
        ui.requestRendering();
    }

    public void restoreMinimized() {
        if (!minimized) return;
        minimized = false;
        setHeight(restoreHeight > TITLE_BAR_HEIGHT ? restoreHeight : minimumHeight);
        ui.requestRendering();
    }

    public void toggleMinimized() { if (minimized) restoreMinimized(); else minimize(); }

    public void toggleMaximize() { if (maximized) restore(); else maximize(); }

    public void maximize() {
        if (maximized) return;
        if (minimized) { minimized = false; setHeight(restoreHeight > TITLE_BAR_HEIGHT ? restoreHeight : minimumHeight); }
        oldX = getX(); oldY = getY(); oldWidth = getWidth(); oldHeight = getHeight();
        maximized = true;
        setBounds(0, 0, desktop.getWidth(), desktop.getHeight());
        ui.requestRendering();
    }

    public void restore() {
        if (!maximized) return;
        maximized = false;
        setBounds(oldX, oldY, Math.max(minimumWidth, oldWidth), Math.max(minimumHeight, oldHeight));
        ui.requestRendering();
    }

    void setActive(boolean active) { this.active = active; ui.requestRendering(); }

    void desktopResized() {
        if (maximized) setBounds(0, 0, desktop.getWidth(), desktop.getHeight());
        else clampPosition();
    }

    @Override public void setBounds(float x, float y, float width, float height) {
        width = Math.max(minimumWidth, width);
        height = Math.max(minimumHeight, height);
        if (getX() == x && getY() == y && getWidth() == width && getHeight() == height) return;
        super.setBounds(x, y, width, height);
    }

    @Override protected void sizeChanged() {
        super.sizeChanged();
        layoutContent();
    }

    private void moveWindowBy(float dx, float dy) {
        setPosition(getX() + dx, getY() + dy);
        clampPosition();
        ui.requestRendering();
    }

    private void resizeBy(float dx, float dy) {
        float width = MathUtils.clamp(getWidth() + dx, minimumWidth, Math.max(minimumWidth, desktop.getWidth() - getX()));
        float height = MathUtils.clamp(getHeight() + dy, minimumHeight, Math.max(minimumHeight, desktop.getHeight() - getY()));
        setSize(width, height);
        ui.requestRendering();
    }

    private void clampPosition() {
        float maxX = Math.max(0, desktop.getWidth() - Math.min(80, getWidth()));
        float maxY = Math.max(0, desktop.getHeight() - TITLE_BAR_HEIGHT);
        setPosition(MathUtils.clamp(getX(), 0, maxX), MathUtils.clamp(getY(), 0, maxY));
    }

    private void layoutContent() {
        layoutContent(content, getWidth(), getHeight(), minimized);
    }

    static void layoutContent(Actor content, float width, float height, boolean minimized) {
        if (content == null) return;
        // Table.fillParent sizes itself to the window, which would let the
        // client view cover the title bar and frame. The window owns the
        // content bounds, so lay out the supplied root within the client area.
        if (content instanceof Table) ((Table)content).setFillParent(false);
        content.setBounds(8, 8, Math.max(0, width - 16), minimized ? 0
            : Math.max(0, height - TITLE_BAR_HEIGHT - 16));
    }

    private int buttonAt(float x, float y) {
        return UiNativeTitleBar.titleButtonAt(x, y - (getHeight() - TITLE_BAR_HEIGHT), getWidth(), TITLE_BAR_HEIGHT);
    }

    private void performButton(int button) {
        if (button == 1) toggleMinimized();
        else if (button == 2) toggleMaximize();
        else if (button == 3) close();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = parentAlpha * getColor().a;
        Color surface = ui.theme().surface;
        ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 8, alpha * .55f);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 8, surface, alpha);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 8, 1,
            active ? ui.theme().accent : ui.theme().border, alpha);
        ui.renderer().roundRect(batch, getX() + 1, getY() + getHeight() - TITLE_BAR_HEIGHT - 1,
            Math.max(0, getWidth() - 2), TITLE_BAR_HEIGHT, 7, ui.theme().surfaceAlt, alpha);
        ui.renderer().rect(batch, getX() + 1, getY() + getHeight() - TITLE_BAR_HEIGHT - 1,
            Math.max(0, getWidth() - 2), 8, ui.theme().surfaceAlt, alpha);
        ui.renderer().line(batch, getX() + 1, getY() + getHeight() - TITLE_BAR_HEIGHT,
            getX() + getWidth() - 1, getY() + getHeight() - TITLE_BAR_HEIGHT, 1, ui.theme().border, alpha);
        ui.fonts().drawMedium(batch, WidgetSupport.ellipsisMedium(ui, title, 12, getWidth() - BUTTON_WIDTH * 3 - 28),
            getX() + 14, ui.fonts().centeredMediumBaseline(getY() + getHeight() - TITLE_BAR_HEIGHT, TITLE_BAR_HEIGHT, 12),
            12, ui.theme().text, alpha);
        drawButton(batch, getWidth() - BUTTON_WIDTH * 3, 1, minimized ? UiIcon.PLUS : UiIcon.MINUS, alpha);
        drawButton(batch, getWidth() - BUTTON_WIDTH * 2, 2, maximized ? UiIcon.RESTORE : UiIcon.MAXIMIZE, alpha);
        drawButton(batch, getWidth() - BUTTON_WIDTH, 3, UiIcon.CLOSE, alpha);
        if (active) ui.renderer().line(batch, getX() + getWidth() - RESIZE_GRIP, getY() + 2,
            getX() + getWidth() - 2, getY() + RESIZE_GRIP, 1, ui.theme().subtle, alpha * .6f);
        if (!minimized && content != null) {
            // Child actors can draw beyond their own bounds (for example, a
            // fill-parent Table or an overflowing custom widget). Clip them to
            // the client area so the self-drawn title bar and frame stay visible
            // at every window size.
            applyTransform(batch, computeTransform());
            try {
                batch.flush();
                if (clipBegin(8, 8, Math.max(0, getWidth() - 16),
                    Math.max(0, getHeight() - TITLE_BAR_HEIGHT - 16))) {
                    try {
                        drawChildren(batch, parentAlpha);
                    } finally {
                        batch.flush();
                        clipEnd();
                    }
                }
            } finally {
                resetTransform(batch);
            }
        }
    }

    private void drawButton(Batch batch, float x, int id, UiIcon icon, float alpha) {
        float y = getY() + getHeight() - TITLE_BAR_HEIGHT;
        if (hoveredButton == id) ui.renderer().roundRect(batch, getX() + x + 2, y + 4,
            BUTTON_WIDTH - 4, TITLE_BAR_HEIGHT - 8, 5,
            id == 3 ? ui.theme().danger : ui.theme().hover, alpha);
        ui.renderer().icon(batch, icon, getX() + x + (BUTTON_WIDTH - 16) * .5f,
            y + (TITLE_BAR_HEIGHT - 16) * .5f, 16,
            hoveredButton == id && id == 3 ? Color.WHITE : ui.theme().muted, alpha);
    }
}
