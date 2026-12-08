package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiTokens;

/** A draggable horizontal split with minimum pane sizes. Ratio is normalized to [0,1]. */
public class UiSplitPane extends WidgetGroup implements UiCursorTarget, UiGestureTarget {
    private static final float HANDLE_HIT_WIDTH = UiTokens.HEIGHT_TOUCH_TARGET;
    private final UiContext ui;
    private final Actor first, second;
    private float ratio = .25f;
    private float minimum = 100;
    private boolean dragging;
    private boolean gesturePending;
    private boolean hovered;
    private int activePointer = -1;
    private float downX, downY;
    public UiSplitPane(UiContext ui, Actor first, Actor second) {
        if (ui == null || first == null || second == null)
            throw new IllegalArgumentException("UiContext and both split panes are required");
        this.ui = ui; this.first = first; this.second = second;
        addActor(first); addActor(second);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || activePointer != -1 || y < 0 || y >= getHeight()
                    || Math.abs(x - splitX()) > HANDLE_HIT_WIDTH * .5f) return false;
                activePointer = pointer;
                gesturePending = true;
                dragging = false;
                downX = x;
                downY = y;
                if (getStage() != null) getStage().setKeyboardFocus(UiSplitPane.this);
                ui.requestRendering();
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                if (!isTreeVisible()) { cancelDrag(true); return; }
                if (gesturePending) {
                    float dx = x - downX, dy = y - downY;
                    if (dx * dx + dy * dy < 36f) return;
                    if (!isHorizontalSplitGesture(dx, dy)) {
                        // A vertical swipe that began near the divider belongs
                        // to an enclosing vertical scroll surface.
                        gesturePending = false;
                        activePointer = -1;
                        if (getStage() != null) getStage().cancelTouchFocus(UiSplitPane.this);
                        ui.requestRendering();
                        return;
                    }
                    gesturePending = false;
                    dragging = true;
                }
                if (dragging) setRatio(x / Math.max(1, getWidth()));
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                activePointer = -1;
                dragging = false;
                gesturePending = false;
                ui.requestRendering();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                boolean next = y >= 0 && y < getHeight() && Math.abs(x - splitX()) <= HANDLE_HIT_WIDTH * .5f;
                if (hovered != next) { hovered = next; ui.requestRendering(); }
                return false;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1 && hovered) { hovered = false; ui.requestRendering(); }
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (event.getTarget() != UiSplitPane.this) return false;
                if (keycode == Input.Keys.LEFT || keycode == Input.Keys.DOWN) { setRatio(ratio - .02f); return true; }
                if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.UP) { setRatio(ratio + .02f); return true; }
                if (keycode == Input.Keys.PAGE_DOWN) { setRatio(ratio - .1f); return true; }
                if (keycode == Input.Keys.PAGE_UP) { setRatio(ratio + .1f); return true; }
                if (keycode == Input.Keys.HOME) { setRatio(0); return true; }
                if (keycode == Input.Keys.END) { setRatio(1); return true; }
                return false;
            }
        });
    }
    public UiSplitPane ratio(float ratio) { setRatio(ratio); return this; }
    public void setRatio(float ratio) {
        float next = Math.max(.05f, Math.min(.95f, Float.isNaN(ratio) ? .25f : ratio));
        if (Math.abs(this.ratio - next) < .0001f) return;
        this.ratio = next;
        invalidate();
        ui.requestRendering();
    }
    public float getRatio() { return ratio; }
    /** Only horizontal movement on the divider owns the pointer in a scrollable parent. */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (button != Input.Buttons.LEFT) return false;
        return ownsPointerGesture(dragging && activePointer != -1, isDividerHit(localX, localY), deltaX, deltaY);
    }
    static boolean ownsPointerGesture(boolean dragging, boolean dividerHit, float deltaX, float deltaY) {
        return dragging || dividerHit && isHorizontalSplitGesture(deltaX, deltaY);
    }
    static boolean isHorizontalSplitGesture(float deltaX, float deltaY) {
        return Math.abs(deltaX) >= 6f && Math.abs(deltaX) > Math.abs(deltaY) * 1.12f;
    }
    private boolean isDividerHit(float localX, float localY) {
        return localY >= 0 && localY < getHeight()
            && Math.abs(localX - splitX()) <= HANDLE_HIT_WIDTH * .5f;
    }
    private boolean isTreeVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false;
        return true;
    }
    private void cancelDrag(boolean cancelTouchFocus) {
        boolean active = activePointer != -1;
        activePointer = -1;
        dragging = false;
        gesturePending = false;
        if (active && cancelTouchFocus && getStage() != null) getStage().cancelTouchFocus(this);
        if (active) ui.requestRendering();
    }
    @Override public void setVisible(boolean visible) {
        if (!visible) cancelDrag(true);
        super.setVisible(visible);
    }
    @Override public void setTouchable(Touchable touchable) {
        if (touchable == Touchable.disabled) cancelDrag(true);
        super.setTouchable(touchable);
    }
    @Override protected void setStage(Stage stage) {
        if (getStage() != stage) cancelDrag(true);
        super.setStage(stage);
    }
    @Override protected void setParent(Group parent) {
        if (getParent() != parent) cancelDrag(true);
        super.setParent(parent);
    }
    @Override public void act(float delta) {
        if (!isTreeVisible()) cancelDrag(true);
        super.act(delta);
    }
    public UiSplitPane minimumPaneWidth(float minimum) {
        if (!Float.isFinite(minimum) || minimum < 0) throw new IllegalArgumentException("Minimum pane width must be finite and nonnegative");
        if (this.minimum == minimum) return this;
        this.minimum = minimum;
        invalidate();
        return this;
    }
    private float splitX() { float min = Math.min(minimum, getWidth() / 2); return Math.max(min, Math.min(getWidth() - min, getWidth() * ratio)); }
    @Override public Actor hit(float x, float y, boolean touchable) {
        if ((!touchable || getTouchable() != Touchable.disabled) && isDividerHit(x, y)) return this;
        return super.hit(x, y, touchable);
    }
    @Override public void layout() {
        float split = splitX();
        first.setBounds(0, 0, Math.max(0, split - UiTokens.SPACE_1 / 2), getHeight());
        second.setBounds(split + UiTokens.SPACE_1 / 2, 0, Math.max(0, getWidth() - split - UiTokens.SPACE_1 / 2), getHeight());
        if (first instanceof Layout) ((Layout) first).validate();
        if (second instanceof Layout) ((Layout) second).validate();
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        super.draw(batch, parentAlpha);
        // WidgetGroup uses a local transform while drawing children; this line uses parent coordinates.
        float x = getX() + splitX();
        float alpha = parentAlpha * getColor().a;
        float width = dragging ? 4 : hovered ? 3 : 1;
        float lineX = x - width * .5f;
        ui.renderer().roundRect(batch, lineX, getY(), width, getHeight(), width * .5f,
            dragging ? ui.theme().accent : hovered ? ui.theme().accentSoft : ui.theme().border, alpha);
        if (isKeyboardFocus()) ui.renderer().roundRect(batch, x - 2, getY() + getHeight() * .5f - 18,
            4, 36, 2, ui.theme().accent, alpha);
    }

    private boolean isKeyboardFocus() { return getStage() != null && getStage().getKeyboardFocus() == this; }

    @Override public Cursor.SystemCursor getCursor(Actor hoveredActor) {
        return dragging || hovered ? Cursor.SystemCursor.HorizontalResize : Cursor.SystemCursor.Arrow;
    }
}
