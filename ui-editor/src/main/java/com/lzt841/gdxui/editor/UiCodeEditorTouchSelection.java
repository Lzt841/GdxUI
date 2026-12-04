package com.lzt841.gdxui.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.editor.CodeEditor;
import com.lzt841.editor.CodeEditorPosition;
import com.lzt841.editor.CodeEditorTextRange;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTextHandleStyle;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiScrollPane;

import java.util.ArrayList;
import java.util.List;

/** Shared-style selection chrome without altering upstream document, undo, pan or pinch APIs. */
final class UiCodeEditorTouchSelection {
    private final UiContext ui;
    private final UiCodeEditor host;
    private final CodeEditor editor;
    private final Vector2 point = new Vector2();
    private final Vector2 clipCorner = new Vector2();
    private final Rectangle marker = new Rectangle(), otherMarker = new Rectangle();
    private final Rectangle textViewport = new Rectangle();
    private final InputListener watcher;
    private Layer layer;
    private Table toolbar;
    private int pointer = -1, overlayPointer = -1, activeHandle, fixedOffset;
    private int downSelectionStart = -1, downSelectionEnd = -1;
    private long downAt;
    private float downX, downY, pointerX, pointerY, handleOffsetX, handleOffsetY;
    private boolean moved, longPress, pendingRelease, releaseCancelled, releaseMoved, releaseLong;
    private boolean insertionVisible, handleMoved;
    private float pressAmount, toolbarAmount;
    private float toolbarWidth = -1, toolbarFontScale = -1;
    private String toolbarLocale;
    private int documentVersion = -1;
    private String dragText;

    UiCodeEditorTouchSelection(UiContext ui, UiCodeEditor host, CodeEditor editor) {
        this.ui = ui; this.host = host; this.editor = editor;
        watcher = new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int index, int button) {
                if (!available() || button != Input.Buttons.LEFT) return false;
                if (activeHandle != 0) { event.stop(); return true; }
                if (pointer != -1) { moved = true; longPress = false; return false; }
                // A programmatic selection can precede the overlay's next act.
                // Capture its shared handle here too: upstream's invisible
                // handles still hit-test when all four drawables are null.
                int handle = handleAt(event.getStageX(), event.getStageY());
                if (handle != 0) {
                    beginHandle(handle, event.getStageX(), event.getStageY(), index);
                    event.stop(); return true;
                }
                hideToolbar(); insertionVisible = false;
                pointer = index; downX = pointerX = x; downY = pointerY = y;
                downAt = TimeUtils.millis(); moved = longPress = false;
                CodeEditorTextRange selection = editor.getSelection();
                downSelectionStart = selection == null ? -1 : editor.toOffset(selection.startLine, selection.startColumn);
                downSelectionEnd = selection == null ? -1 : editor.toOffset(selection.endLine, selection.endColumn);
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int index) {
                if (activeHandle != 0 && index == overlayPointer) {
                    dragHandle(event.getStageX(), event.getStageY()); event.stop(); return;
                }
                if (index != pointer) return;
                pointerX = x; pointerY = y;
                if (longPress) { extendLongPress(x, y); event.stop(); return; }
                if (Math.abs(x - downX) > 8 || Math.abs(y - downY) > 8) moved = true;
            }

            @Override public void touchUp(InputEvent event, float x, float y, int index, int button) {
                if (activeHandle != 0 && index == overlayPointer) {
                    finishHandle(event.isTouchFocusCancel()); event.stop(); return;
                }
                if (index != pointer) return;
                pendingRelease = true; releaseCancelled = event.isTouchFocusCancel();
                releaseMoved = moved; releaseLong = longPress;
                pointer = -1; longPress = false;
            }

            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE && toolbar != null) {
                    hideToolbar(); event.stop(); return true;
                }
                insertionVisible = false; hideToolbar(); return false;
            }

            @Override public boolean keyTyped(InputEvent event, char character) {
                insertionVisible = false; hideToolbar(); return false;
            }
        };
        editor.addCaptureListener(watcher);
    }

    boolean ownsPointer() { return activeHandle != 0 || longPress; }

    private boolean available() {
        return host.interactionEnabled() && host.isTouchInteractionEnabled() && editor.getStage() != null;
    }

    private boolean focused() {
        return available() && editor.getStage().getKeyboardFocus() == editor;
    }

    void update(float delta) {
        if (!focused()) { cancel(); return; }
        if (documentVersion != editor.getDocumentVersion()) {
            documentVersion = editor.getDocumentVersion();
            if (activeHandle == 0 && !longPress) { hideToolbar(); insertionVisible = false; }
        }
        if (pointer != -1 && !moved && !longPress && TimeUtils.timeSinceMillis(downAt) >= 500) beginLongPress();
        if (pendingRelease) {
            pendingRelease = false;
            if (!releaseCancelled && !releaseMoved) {
                if (releaseLong || editor.hasSelection()) showToolbar();
                else insertionVisible = true;
            } else if (!releaseCancelled && releaseLong) showToolbar();
        }
        if (activeHandle != 0 || longPress) advanceEdge(delta);
        pressAmount = UiMotion.approach(pressAmount, activeHandle == 0 ? 0 : 1, delta, UiMotion.QUICK, ui.isReducedMotion());
        toolbarAmount = UiMotion.approach(toolbarAmount, toolbar == null ? 0 : 1, delta, UiMotion.QUICK, ui.isReducedMotion());
        if (toolbar != null && (toolbarWidth != visibleBounds().width || toolbarFontScale != ui.fonts().getScaleMultiplier()
            || !ui.localization().getLocale().toLanguageTag().equals(toolbarLocale))) showToolbar();
        if (editor.hasSelection() || insertionVisible || toolbar != null || activeHandle != 0 || longPress) attachLayer();
        else detachLayer();
        if (layer != null) { layer.toFront(); positionToolbar(); }
        if (activeHandle != 0 || pointer != -1 && !moved && !longPress
            || pressAmount > 0 || toolbar != null && toolbarAmount < 1) ui.requestRendering();
    }

    private void beginLongPress() {
        CodeEditorPosition at = editor.getPositionAtLocal(downX, downY, true);
        if (at == null) return;
        longPress = true; insertionVisible = false;
        boolean preserve = downSelectionStart >= 0 && at.offset >= downSelectionStart && at.offset < downSelectionEnd;
        if (!preserve) {
            CodeEditorTextRange word = editor.getWordRangeAt(at.line, at.column);
            if (word != null) editor.setSelection(word.startLine, word.startColumn, word.endLine, word.endColumn);
        }
        CodeEditorTextRange selection = editor.getSelection();
        fixedOffset = selection == null ? at.offset : editor.toOffset(selection.startLine, selection.startColumn);
        dragText = editor.getText();
        // The hold has now become text selection. Cancel the pending native
        // pan and ancestor pane ownership while preserving this capture focus.
        editor.getStage().cancelTouchFocusExcept(watcher, editor);
        attachLayer(); ui.requestRendering();
    }

    private void extendLongPress(float x, float y) {
        CodeEditorPosition at = editor.getPositionAtLocal(x, y, true);
        if (at == null) return;
        int offset = snapOffset(dragText, at.offset);
        offset = UiTextHandleStyle.nonEmptyEndpoint(dragText, offset, fixedOffset,
            offset < fixedOffset ? UiTextHandleStyle.START : UiTextHandleStyle.END);
        selectDirected(fixedOffset, offset); ui.requestRendering();
    }

    static int snapOffset(String text, int offset) {
        return UiTextBoundary.floor(text, offset);
    }

    private void selectDirected(int anchor, int caret) {
        CodeEditorPosition a = editor.toPosition(anchor), b = editor.toPosition(caret);
        editor.setSelection(a.line, a.column, b.line, b.column);
    }

    private void beginHandle(int handle, float stageX, float stageY, int index) {
        activeHandle = handle; overlayPointer = index; handleMoved = false;
        hideToolbar(); insertionVisible = handle == UiTextHandleStyle.INSERTION;
        point.set(stageX, stageY); editor.stageToLocalCoordinates(point); pointerX = point.x; pointerY = point.y;
        int offset = endpoint(handle); marker(offset, marker);
        handleOffsetX = pointerX - marker.x; handleOffsetY = pointerY - marker.y - marker.height * .5f;
        CodeEditorTextRange selection = editor.getSelection();
        fixedOffset = selection == null ? offset : handle == UiTextHandleStyle.START
            ? editor.toOffset(selection.endLine, selection.endColumn) : editor.toOffset(selection.startLine, selection.startColumn);
        dragText = editor.getText();
        attachLayer();
        ui.requestRendering();
    }

    private void dragHandle(float stageX, float stageY) {
        point.set(stageX, stageY); editor.stageToLocalCoordinates(point); pointerX = point.x; pointerY = point.y;
        CodeEditorPosition at = editor.getPositionAtLocal(pointerX - handleOffsetX, pointerY - handleOffsetY, true);
        if (at == null) return;
        int offset = snapOffset(dragText, at.offset);
        handleMoved |= offset != endpoint(activeHandle);
        if (activeHandle == UiTextHandleStyle.INSERTION) editor.setCursorOffset(offset);
        else {
            offset = UiTextHandleStyle.nonEmptyEndpoint(dragText, offset, fixedOffset, activeHandle);
            selectDirected(fixedOffset, offset);
            activeHandle = offset < fixedOffset ? UiTextHandleStyle.START : UiTextHandleStyle.END;
        }
        ui.requestRendering();
    }

    private void finishHandle(boolean cancelled) {
        insertionVisible = activeHandle == UiTextHandleStyle.INSERTION;
        activeHandle = 0; overlayPointer = -1;
        if (!cancelled) {
            // Frame-based edge scrolling may leave a fractional final row.
            // Reveal the moved caret before measuring the released action bar.
            if (handleMoved) editor.revealCursor();
            showToolbar();
        }
        handleMoved = false; ui.requestRendering();
    }

    private void advanceEdge(float delta) {
        CodeEditor.CodeEditorStyle style = editor.getStyle();
        float x = pointerX - (activeHandle == 0 ? 0 : handleOffsetX);
        float y = pointerY - (activeHandle == 0 ? 0 : handleOffsetY);
        float vx = UiTextHandleStyle.edgeVelocity(x, style.gutterMinWidth + style.textLeftPadding,
            editor.getWidth() - style.textRightPadding, 24, 420);
        float vy = UiTextHandleStyle.edgeVelocity(y, style.statusBarHeight, editor.getHeight() - style.topBarHeight, 28, 380);
        if (vx == 0 && vy == 0) return;
        float oldX = editor.getScrollX(), oldY = editor.getScrollY();
        editor.setScroll(oldX + vx * delta, oldY - vy * delta);
        if (editor.getScrollX() == oldX && editor.getScrollY() == oldY) return;
        if (activeHandle == 0) extendLongPress(pointerX, pointerY);
        else {
            Vector2 stagePoint = editor.localToStageCoordinates(new Vector2(pointerX, pointerY));
            dragHandle(stagePoint.x, stagePoint.y);
        }
    }

    private int endpoint(int handle) {
        CodeEditorTextRange selection = editor.getSelection();
        if (selection == null || handle == UiTextHandleStyle.INSERTION) return editor.getCursorOffset();
        return handle == UiTextHandleStyle.START ? editor.toOffset(selection.startLine, selection.startColumn)
            : editor.toOffset(selection.endLine, selection.endColumn);
    }

    private void marker(int offset, Rectangle out) {
        CodeEditorPosition at = editor.toPosition(offset);
        out.set(editor.getLocalXAt(at.line, at.column), editor.getLocalYAt(at.line, at.column) + 2,
            1, Math.max(1, editor.getLineHeight() - 4));
    }

    private boolean visible(int offset) {
        marker(offset, marker);
        CodeEditor.CodeEditorStyle style = editor.getStyle();
        if (!Float.isFinite(marker.x) || !Float.isFinite(marker.y)
            || marker.x < style.gutterMinWidth + style.textLeftPadding - 1
            || marker.x > editor.getWidth() - style.textRightPadding + 1
            || marker.y < style.statusBarHeight - 1
            || marker.y + marker.height > editor.getHeight() - style.topBarHeight + 2) return false;
        point.set(marker.x, marker.y + marker.height * .5f); editor.localToStageCoordinates(point);
        float stageX = point.x, stageY = point.y;
        if (!visibleBounds().contains(stageX, stageY)) return false;
        for (Actor ancestor = editor.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (!(ancestor instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane)ancestor;
            pane.stageToLocalCoordinates(point.set(stageX, stageY));
            if (!pane.isPointInViewport(point.x, point.y)) return false;
        }
        return true;
    }

    private void stageMarker(int offset, Rectangle out) {
        marker(offset, out); point.set(out.x, out.y); editor.localToStageCoordinates(point); out.x = point.x; out.y = point.y;
    }

    private int handleAt(float stageX, float stageY) {
        if (!focused()) return 0;
        editor.stageToLocalCoordinates(point.set(stageX, stageY)); float x = point.x, y = point.y;
        int start = editor.hasSelection() ? UiTextHandleStyle.START : UiTextHandleStyle.INSERTION;
        if (start == UiTextHandleStyle.INSERTION && !insertionVisible) return 0;
        int end = editor.hasSelection() ? UiTextHandleStyle.END : start;
        int found = 0; float best = Float.MAX_VALUE;
        for (int side = start; side <= end; side++) {
            int index = endpoint(side); if (!visible(index)) continue;
            marker(index, marker);
            if (!UiTextHandleStyle.hit(x, y, marker.x, marker.y, side)) continue;
            float distance = UiTextHandleStyle.distanceSquared(x, y, marker.x, marker.y, side);
            if (distance < best) { best = distance; found = side; }
        }
        return found;
    }

    private Rectangle visibleBounds() {
        Stage stage = editor.getStage();
        return stage instanceof UiStage ? ((UiStage)stage).getVisibleBounds() : new Rectangle(0, 0, stage.getWidth(), stage.getHeight());
    }

    private void attachLayer() {
        if (layer == null || layer.getStage() != editor.getStage()) {
            detachLayer(); layer = new Layer(); editor.getStage().addActor(layer);
            editor.getStage().getRoot().addCaptureListener(layer.outside);
        }
        layer.setBounds(0, 0, editor.getStage().getWidth(), editor.getStage().getHeight());
        layer.toFront();
    }

    private void detachLayer() {
        if (layer == null) return;
        if (layer.getStage() != null) layer.getStage().getRoot().removeCaptureListener(layer.outside);
        layer.remove(); layer = null; toolbar = null;
    }

    void cancel() {
        pointer = overlayPointer = -1; activeHandle = 0; longPress = moved = pendingRelease = insertionVisible = handleMoved = false;
        pressAmount = toolbarAmount = 0; dragText = null;
        detachLayer();
    }

    private void hideToolbar() {
        if (toolbar == null) return;
        toolbar.remove(); toolbar = null; toolbarAmount = 0; ui.requestRendering();
    }

    private void showToolbar() {
        if (!focused()) return;
        if (!editor.hasSelection()) insertionVisible = true;
        attachLayer(); hideToolbar();
        List<String> keys = new ArrayList<String>(); List<Runnable> actions = new ArrayList<Runnable>();
        if (editor.hasSelection()) {
            if (!editor.isReadOnly()) { keys.add("input.cut"); actions.add(() -> editor.cutSelection()); }
            keys.add("input.copy"); actions.add(() -> editor.copySelection());
        }
        String clipboard = Gdx.app == null ? null : Gdx.app.getClipboard().getContents();
        if (!editor.isReadOnly() && clipboard != null && !clipboard.isEmpty()) { keys.add("input.paste"); actions.add(() -> editor.pasteClipboard()); }
        if (!editor.getText().isEmpty()) { keys.add("input.selectAll"); actions.add(() -> editor.selectAllText()); }
        if (keys.isEmpty()) return;
        toolbar = new Table() {
            @Override public void draw(Batch batch, float parentAlpha) {
                float alpha = parentAlpha * getColor().a;
                ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 10, alpha);
                ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 10, ui.theme().surface, alpha);
                ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 10, 1, ui.theme().border, alpha);
                super.draw(batch, parentAlpha);
            }
        };
        toolbar.setName("code-touch-selection-toolbar"); toolbar.pad(4);
        float maximum = Math.max(1, visibleBounds().width - 16), total = 8;
        UiButton[] buttons = new UiButton[keys.size()]; float[] widths = new float[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i); final Runnable action = actions.get(i);
            buttons[i] = new UiButton(ui, ui.tr(key), UiButton.Variant.GHOST).localize(key);
            buttons[i].setName("code-touch-selection-" + key.substring(key.lastIndexOf('.') + 1));
            buttons[i].setFocusable(false);
            buttons[i].onClick(() -> { hideToolbar(); action.run(); ui.requestRendering(); });
            widths[i] = Math.max(48, buttons[i].getPrefWidth()); total += widths[i];
        }
        int rows = Math.max(1, (int)Math.ceil(total / maximum));
        int columns = Math.max(1, (buttons.length + rows - 1) / rows), rowItems = 0;
        float rowWidth = 8;
        for (int i = 0; i < buttons.length; i++) {
            if (rowItems >= columns || rowWidth + widths[i] > maximum && rowItems > 0) { toolbar.row(); rowWidth = 8; rowItems = 0; }
            toolbar.add(buttons[i]).width(Math.min(widths[i], Math.max(1, maximum - 8)))
                .height(Math.max(44, 13 * ui.fonts().getScaleMultiplier() * 1.4f + 16));
            rowWidth += widths[i]; rowItems++;
        }
        toolbar.pack(); layer.addActor(toolbar);
        toolbarWidth = visibleBounds().width; toolbarFontScale = ui.fonts().getScaleMultiplier();
        toolbarLocale = ui.localization().getLocale().toLanguageTag(); toolbarAmount = ui.isReducedMotion() ? 1 : 0;
        positionToolbar(); ui.requestRendering();
    }

    private void positionToolbar() {
        if (toolbar == null || !focused()) return;
        int first = endpoint(editor.hasSelection() ? UiTextHandleStyle.START : UiTextHandleStyle.INSERTION);
        int last = endpoint(editor.hasSelection() ? UiTextHandleStyle.END : UiTextHandleStyle.INSERTION);
        boolean a = visible(first), b = visible(last);
        if (!a && !b) {
            if (!visibleSelectionAnchor(first, last, marker)) { toolbar.setVisible(false); return; }
            otherMarker.set(marker);
        } else {
            stageMarker(a ? first : last, marker); stageMarker(b ? last : first, otherMarker);
        }
        Rectangle visible = visibleBounds(); toolbar.setVisible(true);
        float center = (marker.x + otherMarker.x) * .5f;
        float top = Math.max(marker.y + marker.height, otherMarker.y + otherMarker.height);
        float y = top + 18;
        if (y + toolbar.getHeight() > visible.y + visible.height - 8)
            y = Math.min(marker.y, otherMarker.y) - UiTextHandleStyle.DIAMETER - toolbar.getHeight() - 12;
        toolbar.setPosition(MathUtils.clamp(center - toolbar.getWidth() * .5f, visible.x + 8,
                Math.max(visible.x + 8, visible.x + visible.width - toolbar.getWidth() - 8)),
            MathUtils.clamp(y, visible.y + 8, Math.max(visible.y + 8, visible.y + visible.height - toolbar.getHeight() - 8)));
        toolbar.getColor().a = toolbarAmount;
    }

    private boolean visibleSelectionAnchor(int first, int last, Rectangle out) {
        CodeEditor.CodeEditorStyle style = editor.getStyle();
        float left = style.gutterMinWidth + style.textLeftPadding;
        textViewport.set(left, style.statusBarHeight, Math.max(0, editor.getWidth() - style.textRightPadding - left),
            Math.max(0, editor.getHeight() - style.topBarHeight - style.statusBarHeight));
        Rectangle usable = visibleBounds();
        if (!intersectTextViewport(null, usable.x, usable.y, usable.width, usable.height)) return false;
        for (Actor ancestor = editor.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (ancestor instanceof UiScrollPane
                && !intersectTextViewport(ancestor, 0, 0, ancestor.getWidth(), ancestor.getHeight())) return false;
        }
        // Clamp an outside edge pointer to a fully visible text row. Otherwise
        // clamping only to the document can choose the next offscreen row and
        // hide actions even though selected text fills the entire viewport.
        float inset = Math.min(editor.getLineHeight(), textViewport.height * .5f);
        float x = MathUtils.clamp(pointerX, textViewport.x, textViewport.x + textViewport.width);
        float y = MathUtils.clamp(pointerY, textViewport.y + inset, textViewport.y + textViewport.height - inset);
        CodeEditorPosition at = editor.getPositionAtLocal(x, y, true);
        if (at == null || at.offset < first || at.offset > last || !visible(at.offset)) return false;
        stageMarker(at.offset, out); return true;
    }

    private boolean intersectTextViewport(Actor owner, float x, float y, float width, float height) {
        point.set(x, y); clipCorner.set(x + width, y + height);
        if (owner == null) {
            editor.stageToLocalCoordinates(point); editor.stageToLocalCoordinates(clipCorner);
        } else {
            owner.localToActorCoordinates(editor, point); owner.localToActorCoordinates(editor, clipCorner);
        }
        float left = Math.max(textViewport.x, Math.min(point.x, clipCorner.x));
        float bottom = Math.max(textViewport.y, Math.min(point.y, clipCorner.y));
        float right = Math.min(textViewport.x + textViewport.width, Math.max(point.x, clipCorner.x));
        float top = Math.min(textViewport.y + textViewport.height, Math.max(point.y, clipCorner.y));
        textViewport.set(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
        return textViewport.width > 0 && textViewport.height > 0;
    }

    private final class Layer extends Group {
        final InputListener outside = new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int index, int button) {
                Actor target = event.getTarget();
                if (target != editor && target != Layer.this && !target.isDescendantOf(Layer.this)) hideToolbar();
                return false;
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float ax, float ay) {
                hideToolbar(); insertionVisible = false; return false;
            }
        };
        Layer() {
            setName("code-touch-selection-layer"); setTransform(false); setTouchable(Touchable.childrenOnly);
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int index, int button) {
                    if (event.getTarget() != Layer.this || overlayPointer != -1 || button != Input.Buttons.LEFT) return false;
                    int handle = handleAt(event.getStageX(), event.getStageY());
                    if (handle == 0) return false;
                    beginHandle(handle, event.getStageX(), event.getStageY(), index); event.stop(); return true;
                }
                @Override public void touchDragged(InputEvent event, float x, float y, int index) {
                    if (index != overlayPointer) return;
                    dragHandle(event.getStageX(), event.getStageY()); event.stop();
                }
                @Override public void touchUp(InputEvent event, float x, float y, int index, int button) {
                    if (index != overlayPointer) return;
                    finishHandle(event.isTouchFocusCancel()); event.stop();
                }
            });
        }

        @Override public Actor hit(float x, float y, boolean touchable) {
            if (!focused()) return null;
            Actor child = super.hit(x, y, touchable); if (child != null) return child;
            return overlayPointer == -1 && handleAt(x, y) != 0 ? this : null;
        }

        @Override public void act(float delta) { super.act(delta); if (!focused()) cancel(); else positionToolbar(); }

        @Override public void draw(Batch batch, float parentAlpha) {
            if (!focused()) return;
            float alpha = parentAlpha;
            for (Actor actor = editor; actor != null; actor = actor.getParent()) alpha *= actor.getColor().a;
            if (editor.hasSelection()) { drawHandle(batch, UiTextHandleStyle.START, alpha); drawHandle(batch, UiTextHandleStyle.END, alpha); }
            else if (insertionVisible) drawHandle(batch, UiTextHandleStyle.INSERTION, alpha);
            if (activeHandle != 0) drawMagnifier(batch, alpha);
            positionToolbar(); super.draw(batch, alpha);
        }

        private void drawHandle(Batch batch, int side, float alpha) {
            int offset = endpoint(side); if (!visible(offset)) return;
            stageMarker(offset, marker);
            float diameter = UiTextHandleStyle.DIAMETER + (activeHandle == side
                ? pressAmount * (UiTextHandleStyle.PRESSED_DIAMETER - UiTextHandleStyle.DIAMETER) : 0);
            ui.renderer().rect(batch, marker.x - 1, marker.y, 2, marker.height, ui.theme().accent, alpha);
            ui.renderer().textHandle(batch, marker.x, marker.y, diameter,
                side == UiTextHandleStyle.START ? -1 : side == UiTextHandleStyle.END ? 1 : 0, ui.theme().accent, alpha);
        }

        private void drawMagnifier(Batch batch, float alpha) {
            int offset = editor.getCursorOffset(); if (!visible(offset)) return;
            stageMarker(offset, marker); Rectangle visible = visibleBounds();
            float width = Math.min(148, visible.width - 16), height = Math.max(48, Math.min(72, marker.height * 1.5f + 16));
            float x = MathUtils.clamp(marker.x - width * .5f, visible.x + 8, Math.max(visible.x + 8, visible.x + visible.width - width - 8));
            float y = marker.y + marker.height + 28;
            if (y + height > visible.y + visible.height - 8) y = marker.y - UiTextHandleStyle.DIAMETER - height - 28;
            y = MathUtils.clamp(y, visible.y + 8, Math.max(visible.y + 8, visible.y + visible.height - height - 8));
            ui.renderer().shadow(batch, x, y, width, height, height * .5f, alpha);
            ui.renderer().roundRect(batch, x, y, width, height, height * .5f, ui.theme().surface, alpha);
            batch.flush();
            if (clipBegin(x + 16, y + 8, Math.max(1, width - 32), height - 16)) {
                CodeEditorPosition at = editor.getCursorPosition();
                String line = editor.getLineText(at.line);
                float advance = editor.getLocalXAt(at.line, at.column) - editor.getLocalXAt(at.line, 0);
                float zoom = 1.45f;
                ui.fonts().drawMono(batch, line, x + width * .5f - advance * zoom,
                    y + height * .5f + editor.getLineHeight() * .5f * zoom, 13 * editor.getZoomScale() * zoom,
                    ui.theme().text, alpha);
                ui.renderer().rect(batch, x + width * .5f, y + 12, 1.5f, height - 24, ui.theme().accent, alpha);
                batch.flush(); clipEnd();
            }
            ui.renderer().border(batch, x, y, width, height, height * .5f, 1, ui.theme().border, alpha);
        }
    }
}
