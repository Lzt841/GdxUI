package com.lzt841.gdxui.markdown;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiLongPressTimer;
import com.lzt841.gdxui.widget.UiScrollPane;

/** Owns read-only text gestures, leaving ordinary touch panning to the scroll pane. */
final class MarkdownSelectionInput extends InputListener {
    private static final float TAP_SLOP = 7f;
    private static final float HANDLE_RADIUS = 22f;
    private static final float HANDLE_Y_OFFSET = 7f;
    private static final float LONG_PRESS_SECONDS = .5f;
    private static final float EDGE_ZONE = 26f;

    private final MarkdownView view;
    private final UiContext ui;
    private final Actor content;
    private final Vector2 point = new Vector2();
    private final UiLongPressTimer longPressTimer;
    private int pointer = -1;
    private float downStageX, downStageY, stageX, stageY;
    private boolean touch, moved, cancelled, selecting, handleDrag, longPressed;
    private boolean touchSelection;
    private int fixedEndpoint, dragUnit, initialStart, initialEnd;
    private String pressedLink;
    private long lastClickTime;
    private float lastClickX, lastClickY;
    private int clickCount;
    private boolean shiftLeft, shiftRight, controlLeft, controlRight, commandKey;
    private float preferredX = Float.NaN;

    MarkdownSelectionInput(MarkdownView view, UiContext ui, Actor content) {
        this(view, ui, content, new UiLongPressTimer());
    }

    MarkdownSelectionInput(MarkdownView view, UiContext ui, Actor content, UiLongPressTimer longPressTimer) {
        this.view = view;
        this.ui = ui;
        this.content = content;
        this.longPressTimer = longPressTimer;
    }

    @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
        if (this.pointer != -1 && this.pointer != pointer) {
            // A second finger must never turn a cancelled pan/pinch into a link tap.
            cancelled = moved = true;
            longPressTimer.reset();
            selecting = false;
            view.hideSelectionToolbar();
            return false;
        }
        if (button == Input.Buttons.RIGHT) {
            if (!view.isSelectable()) return false;
            focus();
            touchSelection = false;
            view.hideSelectionToolbar();
            int hit = hit(event.getStageX(), event.getStageY(), false);
            MarkdownSelectionModel model = model();
            if (!model.hasSelection() || hit < model.start() || hit > model.end()) {
                model.collapse(hit);
                view.selectionChanged();
            }
            view.showSelectionMenu(event.getStageX(), event.getStageY(), false);
            event.stop();
            return true;
        }
        if (button != Input.Buttons.LEFT || this.pointer != -1) return false;

        this.pointer = pointer;
        stageX = downStageX = event.getStageX();
        stageY = downStageY = event.getStageY();
        longPressTimer.start();
        touch = view.touchInteraction();
        moved = cancelled = selecting = handleDrag = longPressed = false;
        dragUnit = 0;
        preferredX = Float.NaN;
        pressedLink = view.linkAtStage(stageX, stageY);
        view.hideSelectionToolbar();

        if (touch && view.isSelectable() && touchSelection && model().hasSelection()) {
            int side = handleAt(stageX, stageY);
            if (side != 0) {
                fixedEndpoint = side == 1 ? model().end() : model().start();
                handleDrag = selecting = true;
                pressedLink = null;
                focus();
                view.getScrollPane().cancel();
                event.stop();
                return true;
            }
        }
        if (!touch && view.isSelectable()) {
            focus();
            touchSelection = false;
            int hit = hit(stageX, stageY, false);
            long now = TimeUtils.millis();
            float dx = stageX - lastClickX, dy = stageY - lastClickY;
            if (now - lastClickTime < 400 && dx * dx + dy * dy < 144) clickCount = clickCount % 3 + 1;
            else clickCount = 1;
            lastClickTime = now;
            lastClickX = stageX;
            lastClickY = stageY;

            if (shift()) {
                model().moveTo(hit, true);
                clickCount = 1;
                pressedLink = null;
            } else if (clickCount == 2) {
                model().selectWord(hit);
                dragUnit = 1;
                pressedLink = null;
            } else if (clickCount == 3) {
                model().selectParagraph(hit);
                dragUnit = 2;
                pressedLink = null;
            } else model().collapse(hit);
            initialStart = model().start();
            initialEnd = model().end();
            fixedEndpoint = model().anchor();
            selecting = true;
            view.selectionChanged();
            // Desktop left dragging selects text; trackpads/wheels retain their normal route.
            view.getScrollPane().cancel();
            event.stop();
        }
        // Touch selection is deliberately deferred until long press. Returning true
        // observes the gesture without claiming it from the enclosing scroll pane.
        return true;
    }

    @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
        if (pointer != this.pointer || cancelled) return;
        stageX = event.getStageX();
        stageY = event.getStageY();
        float dx = stageX - downStageX, dy = stageY - downStageY;
        if (dx * dx + dy * dy > TAP_SLOP * TAP_SLOP) { moved = true; longPressTimer.reset(); }
        if (selecting && view.isSelectable()) {
            extendSelection();
            event.stop();
        }
    }

    @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
        if (pointer != this.pointer) return;
        if (event.isTouchFocusCancel() || cancelled) {
            endGesture();
            return;
        }
        stageX = event.getStageX();
        stageY = event.getStageY();
        float dx = stageX - downStageX, dy = stageY - downStageY;
        if (dx * dx + dy * dy > TAP_SLOP * TAP_SLOP) moved = true;
        boolean showToolbar = touch && (handleDrag || longPressed);
        boolean cleanTap = !moved && !handleDrag && !longPressed;
        String target = cleanTap && pressedLink != null && pressedLink.equals(view.linkAtStage(stageX, stageY))
            ? pressedLink : null;

        if (selecting && moved && view.isSelectable()) extendSelection();
        if (touch && cleanTap && view.isSelectable()) {
            model().collapse(hit(stageX, stageY, false));
            touchSelection = false;
            view.selectionChanged();
            focus();
        }
        endGesture();
        if (showToolbar && model().hasSelection()) view.showSelectionToolbar();
        if (target != null) view.openLink(target);
    }

    void update(float delta) {
        if (pointer == -1 || cancelled) return;
        if (content.getStage() == null) { cancel(); return; }
        if (touch && !selecting && !moved && view.isSelectable()) {
            if (longPressTimer.hasElapsed(delta, LONG_PRESS_SECONDS)) {
                longPressTimer.reset();
                focus();
                model().selectWord(hit(stageX, stageY, false));
                initialStart = model().start();
                initialEnd = model().end();
                fixedEndpoint = model().anchor();
                selecting = longPressed = touchSelection = true;
                dragUnit = 1;
                pressedLink = null;
                view.selectionChanged();
                view.getScrollPane().cancel();
                // The pane may already hold a deferred pan touch focus. Remove it
                // only after long press wins; normal touch swipes keep that focus.
                Stage stage = content.getStage();
                if (stage != null) stage.cancelTouchFocusExcept(this, content);
            }
        }
        if (selecting && moved && view.isSelectable()) autoScroll(Math.min(.1f, Math.max(0, delta)));
        if (touch && !moved && !selecting) ui.requestRendering();
    }

    void cancel() {
        endGesture();
        touchSelection = false;
        shiftLeft = shiftRight = controlLeft = controlRight = commandKey = false;
        preferredX = Float.NaN;
    }

    boolean capturesPointerGesture(float dx, float dy) {
        return pointer != -1 && !cancelled && selecting;
    }

    boolean isSelecting() { return pointer != -1 && !cancelled && selecting; }
    boolean touchHandlesVisible() { return touchSelection; }

    Cursor.SystemCursor cursor(float contentX, float contentY) {
        if (isSelecting()) return Cursor.SystemCursor.Ibeam;
        content.localToStageCoordinates(point.set(contentX, contentY));
        if (view.linkAtStage(point.x, point.y) != null) return Cursor.SystemCursor.Hand;
        return view.isSelectable() ? Cursor.SystemCursor.Ibeam : Cursor.SystemCursor.Arrow;
    }

    @Override public boolean keyDown(InputEvent event, int keycode) {
        if (modifier(keycode, true)) return false;
        if (!view.isSelectable()) return false;
        MarkdownSelectionModel model = model();
        boolean extend = shift(), command = command();
        if (command && (keycode == Input.Keys.C || keycode == Input.Keys.INSERT)) {
            return view.copySelection();
        }
        if (command && keycode == Input.Keys.A) {
            keyboardSelection();
            view.selectAll();
            return true;
        }
        if (keycode == Input.Keys.MENU || keycode == Input.Keys.F10 && extend) {
            Rectangle caret = view.getTextCaretBounds(model.caret());
            view.localToStageCoordinates(point.set(caret.x, caret.y));
            view.showSelectionMenu(point.x, point.y, true);
            return true;
        }
        if (keycode == Input.Keys.ESCAPE) {
            boolean hadSelection = model.hasSelection() || touchSelection || isSelecting();
            cancel();
            view.clearSelection();
            return hadSelection;
        }
        switch (keycode) {
            case Input.Keys.LEFT:
                keyboardSelection();
                model.moveHorizontal(-1, extend, command);
                preferredX = Float.NaN;
                break;
            case Input.Keys.RIGHT:
                keyboardSelection();
                model.moveHorizontal(1, extend, command);
                preferredX = Float.NaN;
                break;
            case Input.Keys.HOME:
            case Input.Keys.END:
                keyboardSelection();
                if (command) model.moveTo(keycode == Input.Keys.HOME ? 0 : model.text().length(), extend);
                else {
                    Rectangle caret = view.getTextCaretBounds(model.caret());
                    model.moveTo(view.hitText(keycode == Input.Keys.HOME ? 0 : view.getWidth(),
                        caret.y + caret.height * .5f), extend);
                }
                preferredX = Float.NaN;
                break;
            case Input.Keys.UP:
            case Input.Keys.DOWN:
                keyboardSelection();
                moveVertical(keycode == Input.Keys.UP ? 1 : -1, extend, false);
                break;
            case Input.Keys.PAGE_UP:
            case Input.Keys.PAGE_DOWN:
                keyboardSelection();
                moveVertical(keycode == Input.Keys.PAGE_UP ? 1 : -1, extend, true);
                break;
            default: return false;
        }
        view.selectionChanged();
        ensureCaretVisible();
        return true;
    }

    @Override public boolean keyUp(InputEvent event, int keycode) {
        modifier(keycode, false);
        return false;
    }

    private void extendSelection() {
        int hit = hit(stageX, stageY, handleDrag);
        MarkdownSelectionModel model = model();
        long before = model.revision();
        if (handleDrag) model.select(fixedEndpoint, hit);
        else if (dragUnit != 0) {
            if (dragUnit == 1) model.selectWord(hit); else model.selectParagraph(hit);
            int first = model.start(), last = model.end();
            if (hit < initialStart) model.select(initialEnd, first);
            else model.select(initialStart, last);
        } else model.select(fixedEndpoint, hit);
        if (model.revision() != before) view.selectionChanged();
    }

    private void autoScroll(float delta) {
        if (delta == 0 || !view.isScrollingEnabled()) return;
        view.stageToLocalCoordinates(point.set(stageX, stageY));
        float y = point.y + (handleDrag ? HANDLE_Y_OFFSET : 0);
        float speed = y < EDGE_ZONE ? Math.min(720, (EDGE_ZONE - y) * 14)
            : y > view.getHeight() - EDGE_ZONE ? -Math.min(720, (y - view.getHeight() + EDGE_ZONE) * 14) : 0;
        if (speed == 0) return;
        UiScrollPane pane = view.getScrollPane();
        float before = pane.getScrollY();
        pane.setScrollY(before + speed * delta);
        pane.updateVisualScroll();
        if (pane.getScrollY() != before) {
            extendSelection();
            ui.requestRendering();
        }
    }

    private void moveVertical(int direction, boolean extend, boolean page) {
        MarkdownSelectionModel model = model();
        Rectangle caret = view.getTextCaretBounds(model.caret());
        if (Float.isNaN(preferredX)) preferredX = caret.x;
        float step = Math.max(1, caret.height);
        float y = caret.y + caret.height * .5f + direction * (page ? Math.max(step, view.getHeight() - step) : step);
        int hit = view.hitText(preferredX, y);
        // Blocks may have margins and tables may have variable row heights. Walk
        // over the gap instead of leaving the caret stuck on the same visual row.
        if (!page) for (int i = 0; i < 32 && hit == model.caret(); i++) {
            y += direction * step * .5f;
            hit = view.hitText(preferredX, y);
        }
        model.moveTo(hit, extend);
    }

    private void ensureCaretVisible() {
        Rectangle caret = view.getTextCaretBounds(model().caret());
        UiScrollPane pane = view.getScrollPane();
        float top = view.getHeight() - 8;
        if (caret.y < 8) pane.setScrollY(pane.getScrollY() + 8 - caret.y);
        else if (caret.y + caret.height > top) pane.setScrollY(pane.getScrollY() - caret.y - caret.height + top);
        pane.updateVisualScroll();
        ui.requestRendering();
    }

    private int handleAt(float x, float y) {
        view.stageToLocalCoordinates(point.set(x, y));
        Rectangle first = view.getSelectionHandleBounds(true), last = view.getSelectionHandleBounds(false);
        float firstDistance = distanceToHandle(first, point.x, point.y);
        float lastDistance = distanceToHandle(last, point.x, point.y);
        float limit = HANDLE_RADIUS * HANDLE_RADIUS;
        if (firstDistance <= limit && firstDistance <= lastDistance) return 1;
        return lastDistance <= limit ? 2 : 0;
    }

    private static float distanceToHandle(Rectangle bounds, float x, float y) {
        if (bounds.width <= 0 || bounds.height <= 0) return Float.POSITIVE_INFINITY;
        float dx = x - bounds.x - bounds.width * .5f, dy = y - bounds.y - bounds.height * .5f;
        return dx * dx + dy * dy;
    }

    private int hit(float x, float y, boolean fromHandle) {
        view.stageToLocalCoordinates(point.set(x, y));
        float offset = fromHandle ? HANDLE_Y_OFFSET + view.getTextCaretBounds(model().caret()).height * .5f : 0;
        return view.hitText(point.x, point.y + offset);
    }

    private void keyboardSelection() {
        endGesture();
        touchSelection = false;
        view.hideSelectionToolbar();
    }

    private void endGesture() {
        pointer = -1;
        selecting = handleDrag = longPressed = moved = cancelled = false;
        longPressTimer.reset();
        pressedLink = null;
    }

    private void focus() {
        if (content.getStage() != null) content.getStage().setKeyboardFocus(content);
    }

    private MarkdownSelectionModel model() { return view.selectionModel(); }

    private boolean modifier(int key, boolean down) {
        switch (key) {
            case Input.Keys.SHIFT_LEFT: shiftLeft = down; return true;
            case Input.Keys.SHIFT_RIGHT: shiftRight = down; return true;
            case Input.Keys.CONTROL_LEFT: controlLeft = down; return true;
            case Input.Keys.CONTROL_RIGHT: controlRight = down; return true;
            case Input.Keys.SYM: commandKey = down; return true;
            default: return false;
        }
    }

    private boolean shift() {
        return shiftLeft || shiftRight || pressed(Input.Keys.SHIFT_LEFT) || pressed(Input.Keys.SHIFT_RIGHT);
    }

    private boolean command() {
        return controlLeft || controlRight || commandKey || pressed(Input.Keys.CONTROL_LEFT)
            || pressed(Input.Keys.CONTROL_RIGHT) || pressed(Input.Keys.SYM);
    }

    private static boolean pressed(int key) { return Gdx.input != null && Gdx.input.isKeyPressed(key); }
}
