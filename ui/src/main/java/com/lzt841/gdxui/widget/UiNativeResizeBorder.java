package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiNativeWindowAdapter;

/** Transparent edge-only hit surface for an undecorated system window. */
public final class UiNativeResizeBorder extends Actor implements UiCursorTarget {
    private final UiContext ui;
    private final UiNativeWindowAdapter window;
    private float edgeSize = 8;
    private int activePointer = -1, activeEdges, hoveredEdges;
    private final com.badlogic.gdx.math.Vector2 pointer = new com.badlogic.gdx.math.Vector2();

    public UiNativeResizeBorder(UiContext ui, UiNativeWindowAdapter window) {
        if (ui == null || window == null) throw new IllegalArgumentException("UI context and native adapter are required");
        this.ui = ui;
        this.window = window;
        setTouchable(Touchable.enabled);
        setName("native-window-resize-border");
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return beginResize(x, y, pointer, button);
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                dragResize(pointer);
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer == activePointer) finishResize();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                hoveredEdges = enabled() ? edgesAt(x, y, getWidth(), getHeight(), edgeSize) : 0;
                return hoveredEdges != 0;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1) hoveredEdges = 0;
            }
        });
    }

    /**
     * Installs an early input hook on the stage root so popups or content actors
     * that overlap the transparent edge surface cannot steal a native resize.
     */
    public UiNativeResizeBorder captureInputOn(Group root) {
        if (root == null) throw new IllegalArgumentException("Input root is required");
        root.addCaptureListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointerIndex, int button) {
                pointer.set(event.getStageX(), event.getStageY());
                stageToLocalCoordinates(pointer);
                if (!beginResize(pointer.x, pointer.y, pointerIndex, button)) return false;
                event.stop();
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointerIndex) {
                dragResize(pointerIndex);
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointerIndex, int button) {
                if (pointerIndex == activePointer) finishResize();
            }
        });
        return this;
    }

    /** Logical hit width; applications may enlarge this for touch-oriented desktop shells. */
    public UiNativeResizeBorder edgeSize(float size) {
        if (!Float.isFinite(size) || size <= 0) throw new IllegalArgumentException("Edge size must be finite and positive");
        edgeSize = size;
        return this;
    }

    @Override public Actor hit(float x, float y, boolean touchable) {
        if (!isVisible() || touchable && getTouchable() != Touchable.enabled || !enabled()) return null;
        syncBoundsToStage();
        return edgesAt(x, y, getWidth(), getHeight(), edgeSize) == 0 ? null : this;
    }

    private void syncBoundsToStage() {
        if (getStage() == null) return;
        pointer.set(0, 0);
        if (getParent() != null) getParent().stageToLocalCoordinates(pointer);
        setBounds(pointer.x, pointer.y, getStage().getWidth(), getStage().getHeight());
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (activePointer != -1 && !enabled()) finishResize();
    }

    @Override public Cursor.SystemCursor getCursor(Actor hovered) {
        return enabled() ? cursorFor(activePointer == -1 ? hoveredEdges : activeEdges) : Cursor.SystemCursor.Arrow;
    }

    private boolean enabled() { return window.isAvailable() && window.supportsEdgeResize() && !window.isMaximized(); }

    private boolean beginResize(float x, float y, int pointer, int button) {
        syncBoundsToStage();
        if (button != Input.Buttons.LEFT || activePointer != -1 || !enabled() || !isVisible()) return false;
        int edges = edgesAt(x, y, getWidth(), getHeight(), edgeSize);
        if (edges == 0) return false;
        activePointer = pointer;
        activeEdges = hoveredEdges = edges;
        window.beginResize(edges);
        ui.requestRendering();
        return true;
    }

    private void dragResize(int pointer) {
        if (pointer != activePointer) return;
        if (!enabled()) { finishResize(); return; }
        window.resizeToPointer();
        ui.requestRendering();
    }

    private void finishResize() {
        activePointer = -1;
        activeEdges = 0;
        window.endResize();
        ui.requestRendering();
    }

    static int edgesAt(float x, float y, float width, float height, float inset) {
        if (!Float.isFinite(inset) || inset <= 0 || width <= 0 || height <= 0
            || x < 0 || y < 0 || x >= width || y >= height) return 0;
        int edges;
        // A touch-sized inset can be wider than half of a compact window. In
        // that case the left/right (or bottom/top) bands overlap; choose the
        // nearest edge instead of returning both bits, which native adapters
        // correctly reject as an invalid resize direction.
        if (inset * 2 >= width) edges = x < width * .5f
            ? UiNativeWindowAdapter.RESIZE_LEFT : UiNativeWindowAdapter.RESIZE_RIGHT;
        else edges = x < inset ? UiNativeWindowAdapter.RESIZE_LEFT
            : x >= width - inset ? UiNativeWindowAdapter.RESIZE_RIGHT : 0;
        if (inset * 2 >= height) edges |= y < height * .5f
            ? UiNativeWindowAdapter.RESIZE_BOTTOM : UiNativeWindowAdapter.RESIZE_TOP;
        else edges |= y < inset ? UiNativeWindowAdapter.RESIZE_BOTTOM
            : y >= height - inset ? UiNativeWindowAdapter.RESIZE_TOP : 0;
        return edges;
    }

    static Cursor.SystemCursor cursorFor(int edges) {
        boolean left = (edges & UiNativeWindowAdapter.RESIZE_LEFT) != 0;
        boolean right = (edges & UiNativeWindowAdapter.RESIZE_RIGHT) != 0;
        boolean top = (edges & UiNativeWindowAdapter.RESIZE_TOP) != 0;
        boolean bottom = (edges & UiNativeWindowAdapter.RESIZE_BOTTOM) != 0;
        if ((left && top) || (right && bottom)) return Cursor.SystemCursor.NWSEResize;
        if ((right && top) || (left && bottom)) return Cursor.SystemCursor.NESWResize;
        if (left || right) return Cursor.SystemCursor.HorizontalResize;
        if (top || bottom) return Cursor.SystemCursor.VerticalResize;
        return Cursor.SystemCursor.Arrow;
    }
}
