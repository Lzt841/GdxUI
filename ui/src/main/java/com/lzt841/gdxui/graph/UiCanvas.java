package com.lzt841.gdxui.graph;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ScissorStack;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiLongPressTimer;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.widget.UiScrollPane;

/**
 * A lightweight, zoomable and pannable drawing surface. Its content is drawn
 * in world coordinates, while input callbacks receive the same coordinates.
 * Left-drag on empty space pans; a subclass can consume pointer input to draw
 * or manipulate objects. Mouse-wheel zoom is centered at the pointer.
 */
public class UiCanvas extends Widget implements UiScrollTarget, UiGestureTarget, UiCursorTarget {
    protected final UiContext ui;
    private final CanvasGraphics graphics = new CanvasGraphics();
    private final Rectangle clipArea = new Rectangle();
    private final Rectangle scissor = new Rectangle();
    private float panX = 24f, panY = 24f, zoom = 1f;
    private float minZoom = .15f, maxZoom = 5f;
    private boolean gridVisible = true;
    private boolean viewportCullingEnabled = true;
    private float gridStep = 32f, gridOpacity = .48f;
    private Color gridColor;
    private boolean canvasGesture;
    private boolean panning;
    private int activePointer = -1;
    private int secondPointer = -1;
    private float lastX, lastY;
    private float gestureDownX, gestureDownY;
    private float secondX, secondY, pinchDistance, pinchZoom, pinchWorldX, pinchWorldY;
    private int gestureButton;
    private boolean wheelZoomRequiresModifier = true;
    private boolean directPanGesture, longPressHandled;
    private boolean cancellingGesture;
    private final UiLongPressTimer longPressTimer;

    public UiCanvas(UiContext ui) {
        this(ui, new UiLongPressTimer());
    }

    UiCanvas(UiContext ui, UiLongPressTimer longPressTimer) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.longPressTimer = longPressTimer;
        setTouchable(Touchable.enabled);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button == Input.Buttons.RIGHT) {
                    if (getStage() != null) getStage().setKeyboardFocus(UiCanvas.this);
                    return onCanvasContextMenu(worldX(x), worldY(y));
                }
                if (button != Input.Buttons.LEFT && button != Input.Buttons.MIDDLE) return false;
                if (activePointer != -1) {
                    if (pointer == activePointer) return false;
                    if (secondPointer != -1) return false;
                    onCanvasGestureCancelled();
                    canvasGesture = false;
                    secondPointer = pointer;
                    secondX = x; secondY = y;
                    float midX = (lastX + secondX) * .5f, midY = (lastY + secondY) * .5f;
                    pinchDistance = distance(lastX, lastY, secondX, secondY);
                    pinchZoom = zoom;
                    pinchWorldX = worldX(midX); pinchWorldY = worldY(midY);
                    panning = true;
                    directPanGesture = true;
                    longPressTimer.reset();
                    return true;
                }
                activePointer = pointer;
                lastX = x;
                lastY = y;
                gestureDownX = x;
                gestureDownY = y;
                gestureButton = button;
                directPanGesture = button == Input.Buttons.MIDDLE || spaceDown();
                longPressTimer.start(); longPressHandled = false;
                if (getStage() != null) getStage().setKeyboardFocus(UiCanvas.this);
                // Space/middle-button navigation must bypass node/port hit tests.
                canvasGesture = !directPanGesture && onCanvasPointerDown(worldX(x), worldY(y), pointer, button);
                panning = !canvasGesture;
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer && pointer != secondPointer) return;
                float previousX = lastX, previousY = lastY;
                if (pointer == secondPointer) { secondX = x; secondY = y; }
                else { lastX = x; lastY = y; }
                if (Math.abs(lastX - gestureDownX) + Math.abs(lastY - gestureDownY) > 8) {
                    longPressHandled = true;
                    longPressTimer.reset();
                }
                if (secondPointer != -1) {
                    float midX = (lastX + secondX) * .5f, midY = (lastY + secondY) * .5f;
                    float currentDistance = distance(lastX, lastY, secondX, secondY);
                    zoom = MathUtils.clamp(pinchZoom * currentDistance / Math.max(1, pinchDistance), minZoom, maxZoom);
                    panX = midX - pinchWorldX * zoom;
                    panY = midY - pinchWorldY * zoom;
                    viewportChanged();
                    return;
                }
                if (canvasGesture) onCanvasPointerDragged(worldX(x), worldY(y), pointer);
                else if (panning) {
                    if (!directPanGesture && gestureButton == Input.Buttons.LEFT && shouldYieldEmptyPan(x - gestureDownX, y - gestureDownY))
                        return;
                    panX += x - previousX;
                    panY += y - previousY;
                    viewportChanged();
                }
                ui.requestRendering();
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (event.isTouchFocusCancel()) {
                    cancelGesture(false);
                    return;
                }
                if (pointer == secondPointer) { secondPointer = -1; longPressTimer.reset(); ui.requestRendering(); return; }
                if (pointer != activePointer) return;
                longPressTimer.reset();
                if (secondPointer != -1) {
                    activePointer = secondPointer;
                    lastX = secondX; lastY = secondY;
                    secondPointer = -1;
                    canvasGesture = false;
                    panning = true;
                    return;
                }
                if (canvasGesture) onCanvasPointerUp(worldX(x), worldY(y), pointer, button);
                activePointer = -1;
                canvasGesture = false;
                panning = false;
                directPanGesture = false;
                ui.requestRendering();
            }

            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                onCanvasPointerMoved(worldX(x), worldY(y));
                return true;
            }

            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (wheelZoomRequiresModifier && !isZoomModifierDown()) return false;
                zoomAt(x, y, zoom * (float) Math.pow(1.12f, -amountY));
                return true;
            }

            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.SPACE) return true;
                if (keycode == Input.Keys.PLUS || keycode == Input.Keys.EQUALS || keycode == Input.Keys.NUMPAD_ADD) {
                    zoomAt(getWidth() * .5f, getHeight() * .5f, zoom * 1.2f);
                    return true;
                }
                if (keycode == Input.Keys.MINUS || keycode == Input.Keys.NUMPAD_SUBTRACT) {
                    zoomAt(getWidth() * .5f, getHeight() * .5f, zoom / 1.2f);
                    return true;
                }
                if (keycode == Input.Keys.NUM_0) { resetView(); return true; }
                return false;
            }

            @Override public void exit(InputEvent event, float x, float y, int pointer, com.badlogic.gdx.scenes.scene2d.Actor toActor) {
                if (pointer < 0) onCanvasPointerExit();
            }
        });
    }

    /** Draws the canvas content. Coordinates passed to CanvasGraphics are world coordinates. */
    protected void drawContent(CanvasGraphics g, Batch batch, float alpha) { }

    /** Return true to capture the gesture for drawing or manipulating canvas content. */
    protected boolean onCanvasPointerDown(float worldX, float worldY, int pointer, int button) { return false; }
    protected void onCanvasPointerDragged(float worldX, float worldY, int pointer) { }
    protected void onCanvasPointerUp(float worldX, float worldY, int pointer, int button) { }
    protected void onCanvasPointerMoved(float worldX, float worldY) { }
    protected void onCanvasPointerExit() { }
    /** Right-click and touch long-press share a world-coordinate context menu entry point. */
    protected boolean onCanvasContextMenu(float worldX, float worldY) { return false; }
    /** Cancels content editing when a second touch takes over as a pinch gesture. */
    protected void onCanvasGestureCancelled() { }
    protected void viewportChanged() { invalidate(); ui.requestRendering(); }

    /**
     * Cancels an unfinished pointer edit and releases its Scene2D capture.
     * Graph subclasses restore their pre-gesture snapshot through the existing
     * cancellation callback, so hidden or detached editors keep valid history.
     */
    public void cancelGesture() {
        cancelGesture(true);
    }

    private void cancelGesture(boolean releaseFocus) {
        if (cancellingGesture) return;
        cancellingGesture = true;
        try {
            boolean hadGesture = activePointer != -1 || secondPointer != -1 || canvasGesture || panning;
            activePointer = secondPointer = -1;
            canvasGesture = panning = directPanGesture = false;
            longPressHandled = true;
            longPressTimer.reset();
            if (hadGesture) onCanvasGestureCancelled();
            onCanvasPointerExit();
            if (releaseFocus && getStage() != null) getStage().cancelTouchFocus(this);
            ui.requestRendering();
        } finally { cancellingGesture = false; }
    }

    @Override public void setVisible(boolean visible) {
        if (!visible) cancelGesture();
        super.setVisible(visible);
    }

    @Override public void setTouchable(Touchable touchable) {
        if (touchable == Touchable.disabled) cancelGesture();
        super.setTouchable(touchable);
    }

    @Override protected void setStage(Stage stage) {
        if (getStage() != null && getStage() != stage) cancelGesture();
        super.setStage(stage);
    }

    @Override public boolean remove() { cancelGesture(); return super.remove(); }

    private boolean isHierarchyVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent())
            if (!actor.isVisible() || actor.getTouchable() == Touchable.disabled) return false;
        return true;
    }

    /** True for a Space+drag or middle-button drag, fixed for the lifetime of that gesture. */
    protected final boolean isDirectPanGesture() { return directPanGesture; }
    @Override public Cursor.SystemCursor getCursor(Actor hovered) {
        return spaceDown() || panning ? Cursor.SystemCursor.Hand : Cursor.SystemCursor.Arrow;
    }
    protected boolean isTouchInput() {
        return Gdx.app != null && (Gdx.app.getType() == Application.ApplicationType.Android
            || Gdx.app.getType() == Application.ApplicationType.iOS);
    }
    private static boolean spaceDown() { return Gdx.input != null && Gdx.input.isKeyPressed(Input.Keys.SPACE); }

    @Override public void act(float delta) {
        super.act(delta);
        if (!isHierarchyVisible()) {
            if (activePointer != -1 || secondPointer != -1 || canvasGesture || panning) cancelGesture();
            return;
        }
        if (activePointer == -1 || secondPointer != -1 || directPanGesture || longPressHandled || !isTouchInput()) return;
        if (Math.abs(lastX - gestureDownX) + Math.abs(lastY - gestureDownY) > 8) { longPressHandled = true; longPressTimer.reset(); return; }
        if (!longPressTimer.hasElapsed(delta, .55f)) { ui.requestRendering(); return; }
        longPressTimer.reset();
        longPressHandled = true;
        onCanvasGestureCancelled();
        canvasGesture = panning = false;
        activePointer = -1;
        onCanvasContextMenu(worldX(lastX), worldY(lastY));
    }

    public UiCanvas gridVisible(boolean visible) { gridVisible = visible; ui.requestRendering(); return this; }
    public boolean isGridVisible() { return gridVisible; }
    /** Sets the logical world spacing of the background grid. */
    public UiCanvas gridStep(float value) {
        if (!(value > 0) || Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException("Grid step must be finite and positive");
        gridStep = value; ui.requestRendering(); return this;
    }
    public float getGridStep() { return gridStep; }
    /** Sets the grid tint; null restores the active theme border color. */
    public UiCanvas gridColor(Color value) { gridColor = value == null ? null : new Color(value); ui.requestRendering(); return this; }
    public Color getGridColor() { return gridColor == null ? new Color(ui.theme().border) : new Color(gridColor); }
    /** Sets background grid opacity in the inclusive interval from zero to one. */
    public UiCanvas gridOpacity(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) throw new IllegalArgumentException("Grid opacity must be finite");
        gridOpacity = MathUtils.clamp(value, 0, 1); ui.requestRendering(); return this;
    }
    public float getGridOpacity() { return gridOpacity; }
    @Override public com.badlogic.gdx.scenes.scene2d.Actor getScrollTarget() { return this; }
    /**
     * Editing gestures always stay with the canvas. For an empty-space pan,
     * directional intent is shared with scroll parents: a parent that can
     * consume the dominant axis gets a vertical/horizontal swipe, while the
     * canvas keeps the drag at the parent's edge and when no parent can move.
     */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (!isHierarchyVisible()) return false;
        if (button == Input.Buttons.MIDDLE || directPanGesture) return true;
        if (button != Input.Buttons.LEFT) return false;
        // A pinch is an explicit canvas gesture even when one finger moves
        // mostly along a scrollable ancestor's axis.
        if (secondPointer != -1) return true;
        if (canvasGesture) return true;
        return !shouldYieldEmptyPan(deltaX, deltaY);
    }
    private boolean shouldYieldEmptyPan(float deltaX, float deltaY) {
        if (Math.abs(deltaX) + Math.abs(deltaY) < 6f) return false;
        if (Math.abs(deltaY) > Math.abs(deltaX) * 1.12f) return ancestorCanScrollY(deltaY);
        if (Math.abs(deltaX) > Math.abs(deltaY) * 1.12f) return ancestorCanScrollX(deltaX);
        return false;
    }
    private boolean ancestorCanScrollX(float delta) {
        for (com.badlogic.gdx.scenes.scene2d.Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (!(parent instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane) parent;
            if (pane.isScrollX() && (delta > 0 ? !pane.isRightEdge() : !pane.isLeftEdge())) return true;
        }
        return false;
    }
    private boolean ancestorCanScrollY(float delta) {
        for (com.badlogic.gdx.scenes.scene2d.Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (!(parent instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane) parent;
            if (pane.isScrollY() && (delta > 0 ? !pane.isBottomEdge() : !pane.isTopEdge())) return true;
        }
        return false;
    }
    public float getZoom() { return zoom; }

    /** Skips graph primitives whose conservative bounds cannot reach the canvas clip. */
    public UiCanvas setViewportCullingEnabled(boolean enabled) {
        if (viewportCullingEnabled != enabled) { viewportCullingEnabled = enabled; ui.requestRendering(); }
        return this;
    }

    public boolean isViewportCullingEnabled() { return viewportCullingEnabled; }

    /** World-space bounds, expanded for strokes/ports; does not mutate model or hit-test data. */
    protected boolean isWorldBoundsVisible(float x, float y, float width, float height, float margin) {
        if (!viewportCullingEnabled) return true;
        return x + width + margin >= worldX(0) && x - margin <= worldX(getWidth())
            && y + height + margin >= worldY(0) && y - margin <= worldY(getHeight());
    }

    /** A cubic is contained in its four control points' convex hull. */
    protected boolean isWorldCurveVisible(float sx, float sy, float c1x, float c1y,
                                          float c2x, float c2y, float ex, float ey, float margin) {
        float minX = Math.min(Math.min(sx, c1x), Math.min(c2x, ex));
        float minY = Math.min(Math.min(sy, c1y), Math.min(c2y, ey));
        float maxX = Math.max(Math.max(sx, c1x), Math.max(c2x, ex));
        float maxY = Math.max(Math.max(sy, c1y), Math.max(c2y, ey));
        return isWorldBoundsVisible(minX, minY, maxX - minX, maxY - minY, margin);
    }
    public float getPanX() { return panX; }
    public float getPanY() { return panY; }
    public UiCanvas setZoom(float value) { zoomAt(getWidth() * .5f, getHeight() * .5f, value); return this; }
    public UiCanvas setPan(float x, float y) { panX = x; panY = y; viewportChanged(); return this; }
    /** Desktop wheel zoom uses Ctrl/Command by default so an enclosing pane can scroll normally. */
    public UiCanvas wheelZoomRequiresModifier(boolean value) { wheelZoomRequiresModifier = value; return this; }
    public boolean isWheelZoomRequiresModifier() { return wheelZoomRequiresModifier; }
    private static boolean isZoomModifierDown() {
        if (Gdx.input == null) return false;
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
            || Gdx.input.isKeyPressed(Input.Keys.SYM);
    }

    /** Changes zoom while keeping the world point under the local pointer fixed. */
    public void zoomAt(float localX, float localY, float value) {
        float next = MathUtils.clamp(value, minZoom, maxZoom);
        if (Math.abs(next - zoom) < .0001f) return;
        float[] transform = zoomTransform(panX, panY, zoom, localX, localY, next);
        zoom = next;
        panX = transform[0];
        panY = transform[1];
        viewportChanged();
    }

    /** Pure zoom-anchor transform, exposed package-private for regression tests. */
    static float[] zoomTransform(float oldPanX, float oldPanY, float oldZoom,
                                 float anchorX, float anchorY, float nextZoom) {
        if (!(oldZoom > 0) || !(nextZoom > 0)) throw new IllegalArgumentException("Zoom must be positive");
        float worldX = (anchorX - oldPanX) / oldZoom;
        float worldY = (anchorY - oldPanY) / oldZoom;
        return new float[] {anchorX - worldX * nextZoom, anchorY - worldY * nextZoom};
    }

    public float worldX(float localX) { return (localX - panX) / zoom; }
    public float worldY(float localY) { return (localY - panY) / zoom; }
    public Vector2 worldToLocal(float worldX, float worldY, Vector2 out) {
        return out.set(panX + worldX * zoom, panY + worldY * zoom);
    }

    private static float distance(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1, dy = y2 - y1;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** Reframes a world-space rectangle into the visible canvas. */
    public void frame(float x, float y, float width, float height, float margin) {
        if (width <= 0 || height <= 0 || getWidth() <= 0 || getHeight() <= 0) return;
        float availableWidth = Math.max(1, getWidth() - margin * 2);
        float availableHeight = Math.max(1, getHeight() - margin * 2);
        zoom = MathUtils.clamp(Math.min(availableWidth / width, availableHeight / height), minZoom, Math.min(maxZoom, 2.4f));
        panX = (getWidth() - width * zoom) * .5f - x * zoom;
        panY = (getHeight() - height * zoom) * .5f - y * zoom;
        viewportChanged();
    }

    /** Sets the zoom interval used by the wheel, pinch and keyboard controls. */
    public UiCanvas zoomRange(float minimum, float maximum) {
        if (minimum <= 0 || maximum < minimum || Float.isInfinite(minimum) || Float.isInfinite(maximum)
            || Float.isNaN(minimum) || Float.isNaN(maximum))
            throw new IllegalArgumentException("Zoom range must be finite, positive and ordered");
        minZoom = minimum; maxZoom = maximum;
        zoom = MathUtils.clamp(zoom, minZoom, maxZoom);
        viewportChanged();
        return this;
    }

    /** Zooms around the visible center. */
    public void zoomIn() { zoomAt(getWidth() * .5f, getHeight() * .5f, zoom * 1.2f); }
    public void zoomOut() { zoomAt(getWidth() * .5f, getHeight() * .5f, zoom / 1.2f); }

    /** Restores the default origin and zoom, useful for an explicit Reset view action. */
    public void resetView() {
        zoom = MathUtils.clamp(1f, minZoom, maxZoom);
        panX = 24; panY = 24;
        viewportChanged();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = MathUtils.clamp(parentAlpha * getColor().a, 0, 1);
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        ui.renderer().roundRect(batch, x, y, width, height, 9, ui.theme().surfaceAlt, alpha);
        if (getStage() == null || width <= 0 || height <= 0) return;

        clipArea.set(x, y, width, height);
        // The Stage may occupy a subviewport or render into a smaller FBO.
        // Project against its actual viewport instead of the whole surface.
        getStage().getViewport().calculateScissors(batch.getTransformMatrix(), clipArea, scissor);
        batch.flush();
        if (!ScissorStack.pushScissors(scissor)) {
            ui.renderer().border(batch, x, y, width, height, 9, 1, ui.theme().border, alpha);
            return;
        }
        try {
            graphics.batch = batch;
            graphics.alpha = alpha;
            if (gridVisible) drawGrid(batch, alpha);
            drawContent(graphics, batch, alpha);
        } finally {
            batch.flush();
            ScissorStack.popScissors();
        }
        ui.renderer().border(batch, x, y, width, height, 9, 1, ui.theme().border, alpha);
    }

    private void drawGrid(Batch batch, float alpha) {
        float worldLeft = worldX(0), worldBottom = worldY(0);
        float worldRight = worldX(getWidth()), worldTop = worldY(getHeight());
        float step = gridStep;
        while (step * zoom < 20) step *= 2;
        while (step * zoom > 58) step *= .5f;
        Color color = gridColor == null ? ui.theme().border : gridColor;
        int columns = Math.min(240, (int) Math.ceil((worldRight - worldLeft) / step) + 2);
        float startX = (float) Math.floor(worldLeft / step) * step;
        for (int i = 0; i < columns; i++) {
            float wx = startX + i * step;
            float sx = getX() + panX + wx * zoom;
            ui.renderer().line(batch, sx, getY(), sx, getY() + getHeight(), 1, color, alpha * gridOpacity);
        }
        int rows = Math.min(180, (int) Math.ceil((worldTop - worldBottom) / step) + 2);
        float startY = (float) Math.floor(worldBottom / step) * step;
        for (int i = 0; i < rows; i++) {
            float wy = startY + i * step;
            float sy = getY() + panY + wy * zoom;
            ui.renderer().line(batch, getX(), sy, getX() + getWidth(), sy, 1, color, alpha * gridOpacity);
        }
    }

    @Override public float getPrefWidth() { return 520; }
    @Override public float getPrefHeight() { return 360; }
    @Override public float getMinWidth() { return 180; }
    @Override public float getMinHeight() { return 140; }

    /** Immediate-mode drawing helpers that apply the canvas world transform. */
    public final class CanvasGraphics {
        // SpriteBatch's indexed quad stream always consumes four vertices.
        // Repeat the last corner to encode a triangle as a degenerate quad.
        private final float[] triangleVertices = new float[20];
        private Batch batch;
        private float alpha;
        private CanvasGraphics() { }

        public float screenX(float worldX) { return getX() + panX + worldX * zoom; }
        public float screenY(float worldY) { return getY() + panY + worldY * zoom; }
        public float scale(float worldSize) { return worldSize * zoom; }

        public void line(float x1, float y1, float x2, float y2, float thickness, Color color, float opacity) {
            ui.renderer().line(batch, screenX(x1), screenY(y1), screenX(x2), screenY(y2),
                Math.max(.75f, scale(thickness)), color, alpha * opacity);
        }

        public void rect(float x, float y, float width, float height, Color color, float opacity) {
            ui.renderer().rect(batch, screenX(x), screenY(y), scale(width), scale(height), color, alpha * opacity);
        }

        public void roundRect(float x, float y, float width, float height, float radius, Color color, float opacity) {
            ui.renderer().roundRect(batch, screenX(x), screenY(y), scale(width), scale(height),
                scale(radius), color, alpha * opacity);
        }

        public void border(float x, float y, float width, float height, float radius, float thickness, Color color, float opacity) {
            ui.renderer().border(batch, screenX(x), screenY(y), scale(width), scale(height),
                scale(radius), scale(thickness), color, alpha * opacity);
        }

        /** Draws a filled triangle in canvas coordinates without switching the batch shader. */
        public void triangle(float x1, float y1, float x2, float y2, float x3, float y3, Color color, float opacity) {
            com.badlogic.gdx.graphics.g2d.TextureRegion white = ui.renderer().white();
            float packed = Color.toFloatBits(color.r, color.g, color.b, color.a * alpha * opacity);
            float u = white.getU(), v = white.getV();
            vertex(0, screenX(x1), screenY(y1), packed, u, v);
            vertex(5, screenX(x2), screenY(y2), packed, u, v);
            vertex(10, screenX(x3), screenY(y3), packed, u, v);
            vertex(15, screenX(x3), screenY(y3), packed, u, v);
            batch.draw(white.getTexture(), triangleVertices, 0, triangleVertices.length);
        }

        private void vertex(int offset, float x, float y, float packed, float u, float v) {
            triangleVertices[offset] = x; triangleVertices[offset + 1] = y; triangleVertices[offset + 2] = packed;
            triangleVertices[offset + 3] = u; triangleVertices[offset + 4] = v;
        }

        /** Text uses the font baseline in world coordinates. */
        public void text(String value, float x, float baselineY, float size, Color color, float opacity) {
            ui.fonts().draw(batch, value, screenX(x), screenY(baselineY), Math.max(7, scale(size)), color, alpha * opacity);
        }

        public void textMedium(String value, float x, float baselineY, float size, Color color, float opacity) {
            ui.fonts().drawMedium(batch, value, screenX(x), screenY(baselineY), Math.max(7, scale(size)), color, alpha * opacity);
        }

        public float textWidth(String value, float size) { return ui.fonts().width(null, value, Math.max(7, scale(size))) / zoom; }
        public float textMediumWidth(String value, float size) { return ui.fonts().mediumWidth(null, value, Math.max(7, scale(size))) / zoom; }
        /** Effective world text size after the minimum readable screen size has been applied. */
        public float textSize(float size) { return Math.max(7, scale(size)) / zoom; }
        /** Baseline centered in a world-space line box using the active font's real metrics. */
        public float centeredTextBaseline(float y, float height, float size, boolean medium) {
            float screenBaseline = medium ? ui.fonts().centeredMediumBaseline(0, scale(height), Math.max(7, scale(size)))
                : ui.fonts().centeredBaseline(0, scale(height), Math.max(7, scale(size)));
            return y + screenBaseline / zoom;
        }
    }
}
