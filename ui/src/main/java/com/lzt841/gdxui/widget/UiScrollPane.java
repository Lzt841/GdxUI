package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiTokens;

/**
 * Fully custom scrolling surface. It intentionally does not extend libGDX's
 * ScrollPane: content clipping, scrollbars and gesture arbitration are drawn by
 * GdxUI and nested panes exchange only their unconsumed delta.
 */
public class UiScrollPane extends WidgetGroup implements UiScrollTarget {
    private final UiContext ui;
    private Actor actor;
    private float amountX, amountY, visualAmountX, visualAmountY, maxX, maxY;
    private boolean disableX, disableY, forceX, forceY;
    private boolean scrollX, scrollY;
    private boolean flickScroll = true, smoothScrolling = true, fadeScrollBars = true;
    private boolean scrollbarsOnTop = true, variableSizeKnobs = true, scrollBarTouch = true;
    private boolean fadeVisible;
    private float fadeTimer;
    private float velocityX, velocityY, flingTimer;
    private float flingTime = 1.1f;
    private float viewportX, viewportY, viewportWidth, viewportHeight;
    private float vBarX, vBarY, vBarWidth, vBarHeight, vKnobY, vKnobHeight;
    private float hBarX, hBarY, hBarWidth, hBarHeight, hKnobX, hKnobWidth;
    private boolean layoutDirty = true;
    private boolean dragging, scrollbarDragging;
    /** Keep observing a child-owned gesture so a child can hand it back at an edge. */
    private boolean gestureYielded;
    /** 0 until the gesture has enough movement to decide which axis owns it. */
    private int gestureAxis;
    private int activePointer = -1;
    private int scrollbarAxis;
    private Actor gestureTargetActor;
    private UiGestureTarget gestureTarget;
    private float gestureTargetX, gestureTargetY;
    private int gestureButton;
    private float downX, downY, lastX, lastY;
    private float downStageX, downStageY, lastStageX, lastStageY;
    private float touchSlop = 6;
    private final UiPanVelocity panVelocity = new UiPanVelocity();
    private final InputListener inputListener;
    private final Vector2 temp = new Vector2();
    private final Vector2 remainder = new Vector2();
    private final UiViewportCuller culler = new UiViewportCuller();
    private final Rectangle drawViewport = new Rectangle();
    private boolean cullingEnabled = true;

    public UiScrollPane(final UiContext ui, Actor content) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTouchable(Touchable.enabled);
        setActor(content);
        inputListener = new InputListener() {
            @Override public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (getStage() != null) getStage().setScrollFocus(UiScrollPane.this);
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                validate();
                if (!canConsumeX() && !canConsumeY()) return false;
                // Preserve independent trackpad axes so an inner vertical list
                // can pass horizontal motion to a surrounding horizontal pane.
                // A single-axis wheel event still maps to the only available
                // local axis when no ancestor can consume its original axis.
                float[] wheel = routeWheelDeltas(amountX, amountY, canConsumeX(), canConsumeY(),
                    hasAncestorScrollableX(), hasAncestorScrollableY());
                float dx = wheelStepX() * wheel[0];
                float dy = wheelStepY() * wheel[1];
                applyChain(dx, dy);
                showBars();
                event.cancel();
                return true;
            }
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT && button != Input.Buttons.MIDDLE) return false;
                // Never let a second contact replace the pointer that owns a
                // live pan. A zoomable child (for example UiCanvas) must be
                // able to receive its second finger without the pane turning
                // that pinch into a new scroll gesture.
                if (!canAcceptPointerDown(activePointer, pointer)) return false;
                // A nested pane is the only pane that should initially own a
                // touch.  The inner pane still forwards unconsumed movement
                // to its ancestors at an edge, so the outer pane does not
                // need to compete for the same pointer focus.
                if (hasScrollableNestedTarget(event.getTarget())) return false;
                validate();
                interruptMotionChain();
                if (scrollBarTouch && hitScrollbar(x, y)) {
                    scrollbarDragging = true;
                    activePointer = pointer;
                    scrollbarAxis = hitScrollbarAxis(x, y);
                    lastX = x; lastY = y;
                    showBars();
                    return true;
                }
                if (!flickScroll || (!canConsumeX() && !canConsumeY())) return false;
                activePointer = pointer;
                downX = lastX = x; downY = lastY = y;
                downStageX = lastStageX = event.getStageX(); downStageY = lastStageY = event.getStageY();
                gestureButton = button;
                findGestureTarget(event.getTarget(), event.getStageX(), event.getStageY());
                panVelocity.reset(inputTime());
                dragging = false;
                gestureYielded = false;
                gestureAxis = 0;
                if (getStage() != null) getStage().setScrollFocus(UiScrollPane.this);
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                float dx = x - lastX, dy = y - lastY;
                lastX = x; lastY = y;
                if (scrollbarDragging) {
                    if (scrollbarAxis == 1 && vBarHeight > vKnobHeight)
                        // The vertical scrollbar is laid out from the bottom
                        // of the Scene2D coordinate system, while its knob
                        // moves downward as the content scroll position moves
                        // upward.  Invert pointer motion so dragging the knob
                        // toward the top advances the document.
                        setScrollPercentY(getScrollPercentY() + scrollbarPercentDelta(dy, vBarHeight - vKnobHeight, true));
                    else if (scrollbarAxis == 2 && hBarWidth > hKnobWidth)
                        setScrollPercentX(getScrollPercentX() + scrollbarPercentDelta(dx, hBarWidth - hKnobWidth, false));
                    updateVisualScroll(); showBars(); ui.requestRendering();
                    return;
                }
                // Ancestor handoff can move this pane while the pointer is
                // down. Compare two stage points in the SAME current local
                // transform instead of counting ancestor motion as a finger move.
                float previousStageX = lastStageX, previousStageY = lastStageY;
                stageToLocalCoordinates(temp.set(previousStageX, previousStageY));
                dx = x - temp.x; dy = y - temp.y;
                lastStageX = event.getStageX(); lastStageY = event.getStageY();
                if (!dragging) {
                    stageToLocalCoordinates(temp.set(downStageX, downStageY));
                    float tx = x - temp.x, ty = y - temp.y;
                    Vector2 targetNow = gestureTargetActor == null ? null
                        : gestureTargetActor.stageToLocalCoordinates(temp.set(event.getStageX(), event.getStageY()));
                    float targetX = targetNow == null ? 0 : targetNow.x, targetY = targetNow == null ? 0 : targetNow.y;
                    if (targetNow != null) gestureTargetActor.stageToLocalCoordinates(temp.set(downStageX, downStageY));
                    float targetDx = targetNow == null ? tx : targetX - temp.x;
                    float targetDy = targetNow == null ? ty : targetY - temp.y;
                    if (targetNow != null) gestureTargetActor.stageToLocalCoordinates(temp.set(previousStageX, previousStageY));
                    float targetFrameDx = targetNow == null ? dx : targetX - temp.x;
                    float targetFrameDy = targetNow == null ? dy : targetY - temp.y;
                    if (tx * tx + ty * ty < touchSlop * touchSlop) return;
                    if (shouldYieldGestureToChild(gestureTarget, gestureTargetX, gestureTargetY, gestureButton, targetDx, targetDy)) {
                        // Keep this observer's touch focus while the child owns
                        // the gesture. A nested editor/canvas can later return
                        // false at its own edge, letting this pane take over
                        // mid-drag without scrolling both surfaces together.
                        gestureYielded = true;
                        return;
                    }
                    if (gestureTarget != null && targetNow != null) {
                        // The child receives this same Scene2D drag before the
                        // pane. If it reached its scroll boundary in this frame,
                        // transfer only the leftover pointer movement.
                        gestureTarget.getUnconsumedPointerGestureDelta(gestureTargetX, gestureTargetY,
                            gestureButton, targetFrameDx, targetFrameDy, temp);
                        Vector2 converted = convertRemainder(gestureTargetActor, UiScrollPane.this,
                            temp.x, temp.y, remainder);
                        dx = converted.x;
                        dy = converted.y;
                        if (Math.abs(dx) <= .01f && Math.abs(dy) <= .01f) {
                            // Let the child keep focus when it consumed the
                            // entire frame, even if that frame lands exactly on
                            // its edge. A later outward movement can hand off.
                            gestureYielded = true;
                            return;
                        }
                        boolean ancestorCanConsume = canRouteGestureRemainder(dx, dy,
                            hasScrollableAxisInChain(true), hasScrollableAxisInChain(false));
                        if (!ancestorCanConsume) {
                            // Keep the child focused when there is no matching
                            // scroll axis in this pane chain (for example a
                            // horizontal editor drag over a vertical-only list).
                            gestureYielded = true;
                            return;
                        }
                    } else if (!gestureYielded) {
                        // Recover the movement accumulated while distinguishing
                        // a tap from a drag. It must not become a permanent lag.
                        dx = tx; dy = ty;
                    }
                    dragging = true;
                    gestureYielded = false;
                    if (gestureAxis == 0) {
                        gestureAxis = resolveGestureAxis(hasScrollableAxisInChain(true), hasScrollableAxisInChain(false), tx, ty);
                    }
                    // Once this pane owns the pan, cancel descendant listeners
                    // (including an editor/canvas that was yielding) so their
                    // own content cannot move in parallel.
                    if (getStage() != null) getStage().cancelTouchFocusExcept(inputListener, UiScrollPane.this);
                }
                // Lock to the dominant axis for the lifetime of this gesture.
                // This prevents a diagonal drag in an inner list from making
                // both the inner and outer lists move at once.
                applyChain(gestureAxis == 1 ? -dx : 0, gestureAxis == 2 ? dy : 0, true);
                panVelocity.add(dx, dy, inputTime());
                showBars();
                ui.requestRendering();
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                if (event.isTouchFocusCancel()) {
                    // Scene2D sends touchUp(cancel=true) when another actor
                    // takes the gesture or the pane is removed.  Cancellation
                    // must not turn the final drag sample into an accidental
                    // fling.
                    velocityX = velocityY = 0;
                    flingTimer = 0;
                    activePointer = -1;
                    dragging = scrollbarDragging = false;
                    gestureYielded = false;
                    gestureAxis = 0;
                    clearGestureTarget();
                    showBars();
                    return;
                }
                if (dragging && !scrollbarDragging) {
                    long now = inputTime(); panVelocity.add(0, 0, now);
                    velocityX = gestureAxis == 1 ? -panVelocity.velocity(true, now) : 0;
                    velocityY = gestureAxis == 2 ? panVelocity.velocity(false, now) : 0;
                    flingTimer = flingTime;
                }
                activePointer = -1;
                dragging = false;
                scrollbarDragging = false;
                gestureYielded = false;
                clearGestureTarget();
                showBars();
            }
        };
        addListener(inputListener);
        setScrollingDisabled(true, false);
        setOverscroll(false, false);
        setSmoothScrolling(true);
        setFadeScrollBars(true);
        setScrollBarPositions(false, true);
        setScrollbarsOnTop(true);
    }

    public Actor getActor() { return actor; }
    public Actor getWidget() { return actor; }
    public void setActor(Actor value) {
        if (value == this) throw new IllegalArgumentException("actor cannot be the scroll pane");
        if (actor != null) super.removeActor(actor);
        actor = value;
        if (actor != null) super.addActor(actor);
        invalidateHierarchy();
    }
    public void setWidget(Actor value) { setActor(value); }
    @Override public void addActor(Actor value) { setActor(value); }
    @Override public void addActorAt(int index, Actor value) { setActor(value); }
    @Override public boolean removeActor(Actor value) { if (actor == value) { setActor(null); return true; } return super.removeActor(value); }
    public boolean removeActor(Actor value, boolean unfocus) { return removeActor(value); }
    public Actor removeActorAt(int index, boolean unfocus) { Actor old = actor; setActor(null); return old; }

    public void setScrollingDisabled(boolean x, boolean y) {
        if (disableX == x && disableY == y) return;
        disableX = x; disableY = y; layoutDirty = true; invalidate();
    }
    public boolean isScrollingDisabledX() { return disableX; }
    public boolean isScrollingDisabledY() { return disableY; }
    public void setForceScroll(boolean x, boolean y) {
        if (forceX == x && forceY == y) return;
        forceX = x; forceY = y; layoutDirty = true; invalidate();
    }
    public boolean isForceScrollX() { return forceX; }
    public boolean isForceScrollY() { return forceY; }
    public boolean isScrollX() { validate(); return scrollX; }
    public boolean isScrollY() { validate(); return scrollY; }
    public boolean isLeftEdge() { return !isScrollX() || amountX <= 0.01f; }
    public boolean isRightEdge() { return !isScrollX() || amountX >= maxX - .01f; }
    public boolean isTopEdge() { return !isScrollY() || amountY <= .01f; }
    public boolean isBottomEdge() { return !isScrollY() || amountY >= maxY - .01f; }
    public boolean isDragging() { return dragging || scrollbarDragging; }
    public boolean isPanning() { return dragging; }
    public boolean isFlinging() { return flingTimer > 0 && (velocityX != 0 || velocityY != 0); }

    public void setScrollX(float pixels) {
        validate();
        float next = MathUtils.clamp(pixels, 0, maxX);
        if (next == amountX) return;
        amountX = next;
        if (!smoothScrolling) { visualAmountX = amountX; updateActorPosition(); }
        ui.requestRendering();
    }
    public float getScrollX() { return amountX; }
    public void setScrollY(float pixels) {
        validate();
        float next = MathUtils.clamp(pixels, 0, maxY);
        if (next == amountY) return;
        amountY = next;
        if (!smoothScrolling) { visualAmountY = amountY; updateActorPosition(); }
        ui.requestRendering();
    }
    public float getScrollY() { return amountY; }
    public void updateVisualScroll() { visualAmountX = amountX; visualAmountY = amountY; updateActorPosition(); }
    public float getVisualScrollX() { return scrollX ? visualAmountX : 0; }
    public float getVisualScrollY() { return scrollY ? visualAmountY : 0; }
    public float getVisualScrollPercentX() { return maxX == 0 ? 0 : MathUtils.clamp(visualAmountX / maxX, 0, 1); }
    public float getVisualScrollPercentY() { return maxY == 0 ? 0 : MathUtils.clamp(visualAmountY / maxY, 0, 1); }
    public float getScrollPercentX() { validate(); return maxX == 0 ? 0 : MathUtils.clamp(amountX / maxX, 0, 1); }
    public float getScrollPercentY() { validate(); return maxY == 0 ? 0 : MathUtils.clamp(amountY / maxY, 0, 1); }
    public void setScrollPercentX(float value) { validate(); setScrollX(maxX * MathUtils.clamp(value, 0, 1)); }
    public void setScrollPercentY(float value) { validate(); setScrollY(maxY * MathUtils.clamp(value, 0, 1)); }
    public float getMaxX() { validate(); return maxX; }
    public float getMaxY() { validate(); return maxY; }
    public float getScrollWidth() { validate(); return viewportWidth; }
    public float getScrollHeight() { validate(); return viewportHeight; }
    public float getScrollBarWidth() { return scrollY ? 8 : 0; }
    public float getScrollBarHeight() { return scrollX ? 8 : 0; }
    public float getVelocityX() { return velocityX; }
    public float getVelocityY() { return velocityY; }
    public void setVelocityX(float value) { velocityX = value; }
    public void setVelocityY(float value) { velocityY = value; }
    public void fling(float time, float vx, float vy) { flingTime = Math.max(.05f, time); flingTimer = flingTime; velocityX = vx; velocityY = vy; }

    public void scrollTo(float x, float y, float width, float height) { scrollTo(x, y, width, height, false, false); }
    public void scrollTo(float x, float y, float width, float height, boolean centerHorizontal, boolean centerVertical) {
        validate();
        if (centerHorizontal) setScrollX(x + (width - viewportWidth) * .5f);
        else if (x < amountX) setScrollX(x);
        else if (x + width > amountX + viewportWidth) setScrollX(x + width - viewportWidth);
        setScrollY(revealScrollY(amountY, maxY, viewportHeight, y, height, centerVertical));
    }
    /** Converts bottom-origin actor coordinates to top-origin scroll distance. */
    static float revealScrollY(float scroll, float max, float viewport, float y, float height, boolean center) {
        float contentHeight = max + viewport;
        float top = contentHeight - y - height;
        float bottom = contentHeight - y;
        if (center) scroll = top + (height - viewport) * .5f;
        else if (top < scroll) scroll = top;
        else if (bottom > scroll + viewport) scroll = bottom - viewport;
        return MathUtils.clamp(scroll, 0, max);
    }

    public void setFlickScroll(boolean value) { flickScroll = value; }
    public boolean getFlickScroll() { return flickScroll; }
    public void setFlickScrollTapSquareSize(float pixels) {
        if (!Float.isFinite(pixels) || pixels < 0) throw new IllegalArgumentException("touch slop must be finite and nonnegative");
        touchSlop = pixels;
    }
    public void setOverscroll(boolean x, boolean y) { }
    public void setupOverscroll(float distance, float speedMin, float speedMax) { }
    public float getOverscrollDistance() { return 0; }
    public void setFlingTime(float seconds) { flingTime = Math.max(.05f, seconds); }
    public void setClamp(boolean ignored) { }
    public void setScrollBarPositions(boolean bottom, boolean right) { }
    public void setFadeScrollBars(boolean value) { fadeScrollBars = value; }
    public boolean getFadeScrollBars() { return fadeScrollBars; }
    public void setupFadeScrollBars(float fadeAlphaSeconds, float fadeDelaySeconds) { }
    public void setScrollBarTouch(boolean value) { scrollBarTouch = value; }
    public void setSmoothScrolling(boolean value) {
        if (smoothScrolling == value) return;
        smoothScrolling = value;
        if (!value) updateVisualScroll();
    }
    /**
     * Keeps this pane's drawing transform enabled. Viewport clipping applies the
     * pane matrix, and child drawing, inherited culling and descendant matrices
     * must use that same coordinate system even when callers request false.
     */
    @Override public void setTransform(boolean transform) { super.setTransform(true); }
    public void setScrollbarsOnTop(boolean value) { scrollbarsOnTop = value; }
    public boolean getVariableSizeKnobs() { return variableSizeKnobs; }
    public void setVariableSizeKnobs(boolean value) { if (variableSizeKnobs != value) { variableSizeKnobs = value; invalidate(); } }
    /** Disable only for custom content that deliberately paints beyond its actor bounds. */
    public void setCullingEnabled(boolean enabled) { if (cullingEnabled != enabled) { cullingEnabled = enabled; ui.requestRendering(); } }
    public boolean isCullingEnabled() { return cullingEnabled; }
    public void setCancelTouchFocus(boolean ignored) { }
    public void setScrollbarsVisible(boolean visible) { fadeVisible = visible; fadeTimer = visible ? 0 : 1; }
    public void cancelTouchFocus() { if (getStage() != null) getStage().cancelTouchFocus(this); }
    public void cancel() { activePointer = -1; dragging = false; scrollbarDragging = false; gestureYielded = false; gestureAxis = 0; clearGestureTarget(); velocityX = velocityY = 0; flingTimer = 0; }

    private void findGestureTarget(Actor target, float stageX, float stageY) {
        gestureTargetActor = null;
        gestureTarget = null;
        for (Actor actor = target; actor != null && actor != this; actor = actor.getParent()) {
            if (actor instanceof UiGestureTarget) {
                gestureTargetActor = actor;
                gestureTarget = (UiGestureTarget) actor;
                Vector2 local = actor.stageToLocalCoordinates(temp.set(stageX, stageY));
                gestureTargetX = local.x;
                gestureTargetY = local.y;
                return;
            }
        }
    }

    private void clearGestureTarget() {
        gestureTargetActor = null;
        gestureTarget = null;
        gestureTargetX = gestureTargetY = 0;
    }

    @Override public void layout() {
        layoutDirty = false;
        viewportX = 0; viewportY = 0; viewportWidth = Math.max(0, getWidth()); viewportHeight = Math.max(0, getHeight());
        float contentWidth = actor == null ? 0 : actor instanceof Layout ? ((Layout)actor).getPrefWidth() : actor.getWidth();
        float contentHeight = actor == null ? 0 : actor instanceof Layout ? ((Layout)actor).getPrefHeight() : actor.getHeight();
        if (contentWidth <= 0) contentWidth = actor == null ? 0 : actor.getWidth();
        if (contentHeight <= 0) contentHeight = actor == null ? 0 : actor.getHeight();
        float actorWidth = disableX ? viewportWidth : Math.max(viewportWidth, contentWidth);
        float actorHeight = disableY ? viewportHeight : Math.max(viewportHeight, contentHeight);
        if (actor != null) {
            actor.setSize(actorWidth, actorHeight);
            if (actor instanceof Layout) {
                Layout layout = (Layout)actor;
                layout.validate();
                // Wrapped content learns its height after receiving the viewport
                // width. Use that height for both the range and actor placement.
                contentWidth = layout.getPrefWidth();
                contentHeight = layout.getPrefHeight();
                actorWidth = disableX ? viewportWidth : Math.max(viewportWidth, contentWidth);
                actorHeight = disableY ? viewportHeight : Math.max(viewportHeight, contentHeight);
                if (Math.abs(actor.getWidth() - actorWidth) > .01f || Math.abs(actor.getHeight() - actorHeight) > .01f) {
                    actor.setSize(actorWidth, actorHeight);
                    layout.validate();
                }
            }
        }
        scrollX = forceX || (!disableX && contentWidth > viewportWidth + .01f);
        scrollY = forceY || (!disableY && contentHeight > viewportHeight + .01f);
        maxX = Math.max(0, actorWidth - viewportWidth); maxY = Math.max(0, actorHeight - viewportHeight);
        amountX = MathUtils.clamp(amountX, 0, maxX); amountY = MathUtils.clamp(amountY, 0, maxY);
        visualAmountX = MathUtils.clamp(visualAmountX, 0, maxX); visualAmountY = MathUtils.clamp(visualAmountY, 0, maxY);
        updateActorPosition(); updateBars();
    }

    private void updateActorPosition() {
        if (actor == null) return;
        actor.setPosition(viewportX - visualAmountX, viewportY - (maxY - visualAmountY));
    }
    private void updateBars() {
        vBarX = getWidth() - 8; vBarY = 0; vBarWidth = 8; vBarHeight = getHeight();
        vKnobHeight = scrollY ? Math.max(28, vBarHeight * viewportHeight / Math.max(viewportHeight, viewportHeight + maxY)) : 0;
        vKnobY = vBarY + (vBarHeight - vKnobHeight) * (1 - getVisualScrollPercentY());
        hBarX = 0; hBarY = 0; hBarWidth = getWidth(); hBarHeight = 8;
        hKnobWidth = scrollX ? Math.max(28, hBarWidth * viewportWidth / Math.max(viewportWidth, viewportWidth + maxX)) : 0;
        hKnobX = hBarX + (hBarWidth - hKnobWidth) * getVisualScrollPercentX();
    }

    @Override public void act(float delta) {
        super.act(delta);
        validate();
        boolean animating = false;
        if (activePointer == -1 && flingTimer > 0 && (velocityX != 0 || velocityY != 0)) {
            float step = Math.min(delta, flingTimer);
            float decay = (float)Math.exp(-6 * step);
            // Integrate the decay so 30/60/120 Hz produce the same travel.
            animating = applyChain(velocityX * (1 - decay) / 6, velocityY * (1 - decay) / 6, true);
            velocityX *= decay; velocityY *= decay; flingTimer -= step;
            if (!animating || Math.abs(velocityX) < 12) velocityX = 0;
            if (!animating || Math.abs(velocityY) < 12) velocityY = 0;
        }
        if (smoothScrolling) {
            float nx = approach(visualAmountX, amountX, Math.min(1, delta * 14));
            float ny = approach(visualAmountY, amountY, Math.min(1, delta * 14));
            animating |= nx != visualAmountX || ny != visualAmountY;
            visualAmountX = nx; visualAmountY = ny;
            updateActorPosition();
        }
        if (fadeVisible && fadeScrollBars) {
            fadeTimer += Math.max(0, delta);
            if (fadeTimer > 1.4f) fadeVisible = false;
        }
        // A persistent scrollbar has no fade animation to advance. Retaining
        // fadeVisible must not keep a non-continuous application awake forever.
        if (animating || fadeVisible && fadeScrollBars) ui.requestRendering();
    }
    private static float approach(float a, float b, float t) { return Math.abs(b - a) < .2f ? b : a + (b - a) * t; }

    private void applyChain(float dx, float dy) { applyChain(dx, dy, false); }
    private boolean applyChain(float dx, float dy, boolean direct) {
        float oldX = amountX, oldY = amountY;
        float leftX = applyX(this, dx), leftY = applyY(this, dy);
        boolean moved = oldX != amountX || oldY != amountY;
        if (direct) updateVisualScroll();
        UiScrollPane previous = this;
        Actor parent = getParent();
        while ((Math.abs(leftX) > .01f || Math.abs(leftY) > .01f) && parent != null) {
            if (parent instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane)parent;
                Vector2 converted = convertRemainder(previous, pane, leftX, leftY, remainder);
                float beforeX = pane.amountX, beforeY = pane.amountY;
                leftX = applyX(pane, converted.x); leftY = applyY(pane, converted.y);
                if (beforeX != pane.amountX || beforeY != pane.amountY) { moved = true; pane.showBars(); pane.ui.requestRendering(); }
                if (direct) pane.updateVisualScroll();
                previous = pane;
            }
            parent = parent.getParent();
        }
        return moved;
    }
    private void interruptMotionChain() {
        for (Actor current = this; current != null; current = current.getParent()) {
            if (!(current instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane)current;
            pane.velocityX = pane.velocityY = pane.flingTimer = 0;
            pane.amountX = pane.visualAmountX; pane.amountY = pane.visualAmountY;
            pane.updateActorPosition();
        }
    }
    private static long inputTime() {
        long now = System.nanoTime(), time = Gdx.input == null ? 0 : Gdx.input.getCurrentEventTime();
        // Manually dispatched Stage events and held fingers have no fresh
        // backend timestamp. Never let a stale event replay an old release.
        return time > 0 && time >= now - 50_000_000L && time <= now + 1_000_000L ? time : now;
    }
    /** Passes a child editor's unconsumed pointer movement to the nearest scroll ancestor. */
    static void routeGestureRemainder(Actor source, float dx, float dy) {
        if (source == null || (Math.abs(dx) <= .01f && Math.abs(dy) <= .01f)) return;
        for (Actor parent = source.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane) parent;
                pane.validate();
                Vector2 converted = convertRemainder(source, pane, dx, dy, pane.remainder);
                pane.applyChain(converted.x, converted.y, true);
                return;
            }
        }
    }
    /** Routes unconsumed wheel units from a nested editor to its nearest scroll ancestor. */
    public static boolean routeWheelRemainder(Actor source, float amountX, float amountY) {
        if (source == null || (Math.abs(amountX) <= .001f && Math.abs(amountY) <= .001f)) return false;
        for (Actor parent = source.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane) parent;
                pane.validate();
                float dx = pane.wheelStepX() * amountX;
                float dy = pane.wheelStepY() * amountY;
                boolean moved = pane.applyChain(dx, dy, false);
                if (moved) {
                    pane.showBars();
                    pane.ui.requestRendering();
                    return true;
                }
                return false;
            }
        }
        return false;
    }
    private static float applyX(UiScrollPane pane, float delta) { if (!pane.scrollX || delta == 0) return delta; float remainder = deltaRemainder(pane.amountX, pane.maxX, delta); pane.setScrollX(pane.amountX + delta - remainder); return remainder; }
    private static float applyY(UiScrollPane pane, float delta) { if (!pane.scrollY || delta == 0) return delta; float remainder = deltaRemainder(pane.amountY, pane.maxY, delta); pane.setScrollY(pane.amountY + delta - remainder); return remainder; }
    static float deltaRemainder(float position, float maximum, float delta) { float consumed = MathUtils.clamp(position + delta, 0, maximum) - MathUtils.clamp(position, 0, maximum); return delta - consumed; }
    static boolean shouldYieldGestureToChild(UiGestureTarget target, float downX, float downY, int button,
                                             float deltaX, float deltaY) {
        return target != null && target.capturesPointerGesture(downX, downY, button, deltaX, deltaY);
    }
    static boolean canRouteGestureRemainder(float deltaX, float deltaY, boolean canScrollX, boolean canScrollY) {
        return (Math.abs(deltaX) > .01f && canScrollX) || (Math.abs(deltaY) > .01f && canScrollY);
    }
    static boolean canAcceptPointerDown(int activePointer, int pointer) {
        return activePointer == -1 || activePointer == pointer;
    }
    /** Converts a scrollbar pointer delta into a normalized scroll delta. */
    static float scrollbarPercentDelta(float pointerDelta, float travel, boolean vertical) {
        if (travel <= 0 || Float.isNaN(pointerDelta) || Float.isNaN(travel)) return 0;
        return (vertical ? -pointerDelta : pointerDelta) / travel;
    }
    /** 1 is horizontal, 2 is vertical, and 0 means this pane cannot consume either axis. */
    static int resolveGestureAxis(boolean canScrollX, boolean canScrollY, float deltaX, float deltaY) {
        if (!canScrollX && !canScrollY) return 0;
        if (!canScrollY) return 1;
        if (!canScrollX) return 2;
        return Math.abs(deltaX) > Math.abs(deltaY) ? 1 : 2;
    }
    /** Preserves two-axis trackpad events while mapping single-axis wheel input to an isolated pane's axis. */
    static float[] routeWheelDeltas(float amountX, float amountY, boolean localX, boolean localY,
                                    boolean ancestorX, boolean ancestorY) {
        float x = amountX, y = amountY;
        if (y == 0 && x != 0 && localY && !localX && !ancestorX) { y = x; x = 0; }
        if (x == 0 && y != 0 && localX && !localY && !ancestorY) { x = y; y = 0; }
        return new float[] {x, y};
    }
    private static Vector2 convertRemainder(Actor source, Actor target, float dx, float dy, Vector2 out) {
        float sx = stageUnitLength(source, true, out), sy = stageUnitLength(source, false, out);
        float tx = stageUnitLength(target, true, out), ty = stageUnitLength(target, false, out);
        return out.set(dx * sx / tx, dy * sy / ty);
    }
    private static float stageUnitLength(Actor actor, boolean horizontal, Vector2 out) {
        actor.localToStageCoordinates(out.set(0, 0));
        float x = out.x, y = out.y;
        actor.localToStageCoordinates(out.set(horizontal ? 1 : 0, horizontal ? 0 : 1));
        return Math.max(.0001f, out.dst(x, y));
    }
    private float wheelStepX() { return Math.min(viewportWidth, Math.max(viewportWidth * .9f, maxX * .1f) / 4); }
    private float wheelStepY() { return Math.min(viewportHeight, Math.max(viewportHeight * .9f, maxY * .1f) / 4); }
    private void showBars() { fadeVisible = true; fadeTimer = 0; }
    private boolean hasScrollableNestedTarget(Actor target) {
        for (Actor actor = target; actor != null && actor != this; actor = actor.getParent())
            if (actor instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane) actor;
                pane.validate();
                if (pane.canConsumeX() || pane.canConsumeY()) return true;
            }
        return false;
    }
    private boolean canConsumeX() { return scrollX && maxX > .01f; }
    private boolean canConsumeY() { return scrollY && maxY > .01f; }
    private boolean hasAncestorScrollableX() { return hasScrollableAxisInAncestors(true); }
    private boolean hasAncestorScrollableY() { return hasScrollableAxisInAncestors(false); }
    private boolean hasScrollableAxisInAncestors(boolean horizontal) {
        for (Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane) parent;
                pane.validate();
                if (horizontal ? pane.canConsumeX() : pane.canConsumeY()) return true;
            }
        }
        return false;
    }
    private boolean hasScrollableAxisInChain(boolean horizontal) {
        if (horizontal ? canConsumeX() : canConsumeY()) return true;
        return hasScrollableAxisInAncestors(horizontal);
    }
    private int hitScrollbarAxis(float x, float y) { return x >= vBarX && y >= vBarY && y <= vBarY + vBarHeight ? 1 : 2; }
    private boolean hitScrollbar(float x, float y) { return (scrollY && x >= vBarX && y >= vBarY && y <= vBarY + vBarHeight) || (scrollX && y <= hBarY + hBarHeight && x >= hBarX && x <= hBarX + hBarWidth); }

    /** Keep children outside the viewport from becoming pointer targets. */
    public boolean isPointInViewport(float x, float y) {
        validate();
        return x >= viewportX && y >= viewportY && x <= viewportX + viewportWidth && y <= viewportY + viewportHeight;
    }

    /** Keep children outside the viewport from becoming pointer targets. */
    @Override public Actor hit(float x, float y, boolean touchable) {
        if (touchable && getTouchable() == Touchable.disabled) return null;
        validate();
        if (x < viewportX || y < viewportY || x > viewportX + viewportWidth || y > viewportY + viewportHeight)
            return null;
        if (scrollBarTouch && hitScrollbar(x, y)) return this;
        return super.hit(x, y, touchable);
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        applyTransform(batch, computeTransform());
        updateActorPosition(); updateBars();
        float alpha = getColor().a * parentAlpha;
        batch.flush();
        if (clipBegin(viewportX, viewportY, viewportWidth, viewportHeight)) {
            try {
                if (cullingEnabled) {
                    // Keep a small overscan for shadows and focus rings. It
                    // never changes the actual scissor or pointer hit area.
                    drawViewport.set(viewportX - 24, viewportY - 24, viewportWidth + 48, viewportHeight + 48);
                    if (getCullingArea() != null) UiViewportCuller.intersect(drawViewport, getCullingArea());
                    culler.begin(actor, drawViewport);
                }
                drawChildren(batch, parentAlpha);
            } finally {
                culler.end();
                batch.flush(); clipEnd();
            }
        }
        float barAlpha = fadeVisible && fadeScrollBars ? alpha * Math.max(0, 1 - Math.max(0, fadeTimer - 1.0f) * 2.5f) : (fadeScrollBars ? 0 : alpha);
        if (barAlpha > 0) {
            Color color = ui.theme().muted;
            if (scrollY) ui.renderer().roundRect(batch, vKnobX(), vKnobY, 5, Math.max(18, vKnobHeight), UiTokens.RADIUS_CONTROL, color, barAlpha * .5f);
            if (scrollX) ui.renderer().roundRect(batch, hKnobX, 2, Math.max(18, hKnobWidth), 5, UiTokens.RADIUS_CONTROL, color, barAlpha * .5f);
        }
        resetTransform(batch);
    }
    private float vKnobX() { return getWidth() - 6; }
    public boolean isFadeScrollBars() { return fadeScrollBars; }
    @Override public float getPrefWidth() { return actor instanceof Layout ? ((Layout)actor).getPrefWidth() : actor == null ? 0 : actor.getWidth(); }
    @Override public float getPrefHeight() { return actor instanceof Layout ? ((Layout)actor).getPrefHeight() : actor == null ? 0 : actor.getHeight(); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }
    @Override public float getMaxWidth() { return 0; }
    @Override public float getMaxHeight() { return 0; }
    @Override public Actor getScrollTarget() { return this; }
}
