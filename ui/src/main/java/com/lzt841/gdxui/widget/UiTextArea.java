package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiCaretTarget;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import com.badlogic.gdx.math.Vector2;

/**
 * A self-drawn multi-line text editor with selection, clipboard, undo, optional wrapping,
 * line numbers and keyboard navigation. It only depends on core libGDX.
 * Call {@link #requestNativeInput()} where an application requires the platform input dialog.
 */
public class UiTextArea extends UiControl implements UiKeyboardCapture, UiScrollTarget, UiCaretTarget, UiGestureTarget {
    /** AUTO uses touch editing on mobile; hybrid/web applications can choose explicitly. */
    public enum InteractionMode { AUTO, MOUSE, TOUCH }
    private static final float FONT_SIZE = 13;
    private static final float LINE_HEIGHT = 20;
    private static final float TOP_BOTTOM = 10;
    private static final float TEXT_MARKER_BOTTOM_OFFSET = 15;
    private static final float TEXT_MARKER_HEIGHT = 18;
    private final TextAreaModel model = new TextAreaModel();
    private List<VisualLine> visualLines = new ArrayList<VisualLine>();
    private String placeholder = "";
    private boolean wrapping;
    private boolean lineNumbers;
    private boolean readOnly;
    private boolean autocorrect = true;
    private Input.OnscreenKeyboardType keyboardType = Input.OnscreenKeyboardType.Default;
    private int composingStart = -1, composingEnd = -1;
    private InteractionMode interactionMode = InteractionMode.AUTO;
    private boolean autoIndent = true;
    private int tabSpaces = 4;
    private float scrollLine;
    private float scrollX;
    private float preferredX = Float.NaN;
    private float blinkTime;
    private float visualWidth = -1;
    private String visualText;
    private String measuredDocument;
    private boolean measuredWrapping, measuredLineNumbers;
    private float measuredWrapWidth = Float.NaN;
    private long textLineMeasurementCount;
    private long visualFontGeneration = Long.MIN_VALUE;
    private float widestVisualLine, cachedNumberWidth;
    private int numberWidthDigits = -1;
    private long numberWidthGeneration = Long.MIN_VALUE;
    private Consumer<String> change;
    private Runnable submit;
    private BiConsumer<Vector2, Integer> contextMenu;
    private UiOverlays.ContextMenu inputMenu;
    private char pendingHighSurrogate;
    private long lastClick;
    private float lastClickX, lastClickY, pointerDownX, pointerDownY;
    private int clickCount;
    private int activePointer = -1;
    private int selectionHandle;
    private boolean movingSelectionStart;
    private int fixedHandleEndpoint;
    private float handleOffsetX, handleOffsetY;
    private boolean pointerDownInsideSelection, handleMoved;
    private int pointerDownCaret;
    private int dragWordStart, dragWordEnd;
    private final UiTouchSelection touchSelection;
    private float pointerX, pointerY;
    private float pointerStageX, pointerStageY, pointerDownStageX, pointerDownStageY;
    private final Vector2 gesturePoint = new Vector2();
    private long pointerDownAt;
    private boolean longPressTriggered;
    private boolean longPressSelection;
    private boolean touchScrollGesture;
    private int touchScrollAxis;
    private float consumedPointerX, consumedPointerY, framePointerX, framePointerY;
    private boolean nativeSession;
    private long nativeSessionGeneration;
    private Stage nativeSessionStage;
    private UiTextInputAdapter nativeSessionAdapter;
    private TextAreaModel.Snapshot nativeSnapshot;
    private final class VisualLine {
        final int start, end, logicalLine;
        final int[] indices;
        final float[] advances;
        final String text, numberText;
        final float numberAdvance;
        VisualLine(int start, int end, int logicalLine) {
            textLineMeasurementCount++;
            this.start = start; this.end = end; this.logicalLine = logicalLine;
            text = model.getText().substring(start, end);
            numberText = Integer.toString(logicalLine + 1);
            numberAdvance = lineNumbers ? ui.fonts().monoAdvance(numberText, FONT_SIZE) : 0;
            int[] local = UiTextBoundary.boundaries(text);
            advances = ui.fonts().monoCaretAdvances(text, local, FONT_SIZE);
            indices = local;
        }
        VisualLine(int start, int end, int logicalLine, VisualLine measured) {
            this.start = start; this.end = end; this.logicalLine = logicalLine;
            text = measured.text; indices = measured.indices; advances = measured.advances;
            numberText = logicalLine == measured.logicalLine ? measured.numberText : Integer.toString(logicalLine + 1);
            numberAdvance = !lineNumbers ? 0 : measuredLineNumbers && logicalLine == measured.logicalLine
                ? measured.numberAdvance : ui.fonts().monoAdvance(numberText, FONT_SIZE);
        }
        float xAt(int index) {
            index -= start;
            int low = 0, high = indices.length - 1;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (indices[middle] < index) low = middle + 1; else high = middle;
            }
            if (indices[low] > index) low = Math.max(0, low - 1);
            return advances[low];
        }
        int indexAt(float x) {
            int low = 0, high = indices.length - 1;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (x < (advances[middle] + advances[middle + 1]) * .5f) high = middle;
                else low = middle + 1;
            }
            return start + indices[low];
        }
    }
    public UiTextArea(UiContext ui) { this(ui, ""); }
    public UiTextArea(UiContext ui, String placeholder) {
        super(ui);
        touchSelection = new UiTouchSelection(ui, this, new UiTouchSelection.Host() {
            @Override public boolean enabled() { return isTouchPlatform(); }
            @Override public boolean hasSelection() { return model.hasSelection(); }
            @Override public int start() { return model.getSelectionStart(); }
            @Override public int end() { return model.getSelectionEnd(); }
            @Override public int caret() { return model.getCaret(); }
            @Override public boolean endpointVisible(int index) { return selectionEndpointVisible(index); }
            @Override public void marker(int index, Rectangle out) { touchMarker(index, out); }
            @Override public void selectionAnchor(Rectangle out) {
                touchMarker(indexAt(pointerX, MathUtils.clamp(pointerY, TOP_BOTTOM, Math.max(TOP_BOTTOM, getHeight() - TOP_BOTTOM))), out);
            }
            @Override public boolean beginHandle(int handle, float x, float y, int pointer) { return beginTouchHandle(handle, x, y, pointer); }
            @Override public void dragHandle(float x, float y) { dragTouchHandle(x, y); }
            @Override public void endHandle(boolean cancelled) { finishTouchGesture(cancelled); }
            @Override public UiTouchSelection.Action[] actions() { return touchActions(); }
            @Override public boolean canMagnify() { return true; }
            @Override public void drawMagnifier(Batch batch, float x, float y, float width, float height, float zoom, float alpha) {
                drawTouchMagnifier(batch, x, y, width, height, zoom, alpha);
            }
        });
        this.placeholder = placeholder == null ? "" : placeholder;
        accessibleName(this.placeholder.isEmpty() ? ui.tr("input.textArea") : this.placeholder);
        setSize(360, 200);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (activePointer != -1) return false;
                if (button == Input.Buttons.RIGHT) {
                    if (isDisabled()) return false;
                    touchSelection.hideToolbar();
                    if (getStage() != null) getStage().setKeyboardFocus(UiTextArea.this);
                    int hit = indexAt(x, y);
                    if (!model.hasSelection() || hit < model.getSelectionStart() || hit > model.getSelectionEnd())
                        model.setCaret(hit, false);
                    preferredX = Float.NaN;
                    ensureCaretVisible();
                    if (contextMenu != null) contextMenu.accept(new Vector2(event.getStageX(), event.getStageY()), hit);
                    else showDefaultContextMenu(new Vector2(event.getStageX(), event.getStageY()));
                    return true;
                }
                if (button != Input.Buttons.LEFT || isDisabled()) return false;
                selectionHandle = handleAt(x, y);
                if (selectionHandle != 0) {
                    beginTouchHandle(selectionHandle, x, y, pointer);
                    event.stop();
                    return true;
                }
                touchSelection.hideToolbar();
                int hit = indexAt(x, y);
                pointerDownCaret = hit;
                pointerDownInsideSelection = isTouchPlatform() && selectionContains(x, y);
                long now = TimeUtils.millis();
                if (now - lastClick < 350 && Math.abs(x - lastClickX) < 18 && Math.abs(y - lastClickY) < 18) clickCount++;
                else clickCount = 1;
                if (pointerDownInsideSelection) { /* Keep the existing selection while deciding between tap, pan and hold. */ }
                else if (clickCount == 2 && !isTouchPlatform()) model.selectWordAt(hit);
                else if (clickCount >= 3 && !isTouchPlatform()) { selectAll(); clickCount = 0; }
                else model.setCaret(hit, shift());
                if (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)) selectVisualLine(hit);
                lastClick = now; lastClickX = x; lastClickY = y;
                activePointer = pointer; pointerX = pointerDownX = x; pointerY = pointerDownY = y; pointerDownAt = now; longPressTriggered = false;
                rememberPointer(x, y, true);
                longPressSelection = false; touchScrollGesture = false;
                handleMoved = false;
                touchScrollAxis = 0; consumedPointerX = consumedPointerY = framePointerX = framePointerY = 0;
                preferredX = Float.NaN; blinkTime = 0;
                if (!pointerDownInsideSelection) ensureCaretVisible();
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (isDisabled()) return;
                if (pointer != activePointer) return;
                reprojectPointer();
                float dx = x - pointerX, dy = y - pointerY;
                framePointerX = dx; framePointerY = dy; consumedPointerX = consumedPointerY = 0;
                pointerX = x; pointerY = y;
                rememberPointer(x, y, false);
                if (Math.abs(x - pointerDownX) > 8 || Math.abs(y - pointerDownY) > 8) longPressTriggered = true;
                if (isTouchPlatform() && selectionHandle == 0 && !longPressSelection
                    && !touchScrollGesture && (Math.abs(x - pointerDownX) > 8 || Math.abs(y - pointerDownY) > 8)) {
                    touchScrollGesture = true; touchScrollAxis = Math.abs(x - pointerDownX) > Math.abs(y - pointerDownY) ? 1 : 2;
                    touchSelection.hideInsertion();
                }
                if (touchScrollGesture && !longPressSelection) {
                    float oldLinePixels = scrollLine * lineHeight();
                    float oldScrollX = scrollX;
                    if (touchScrollAxis == 2) scrollLine = MathUtils.clamp(scrollLine + dy / lineHeight(), 0, maxScrollLine());
                    if (touchScrollAxis == 1) scrollX = MathUtils.clamp(scrollX - dx, 0, maxScrollX());
                    consumedPointerY = scrollLine * lineHeight() - oldLinePixels;
                    consumedPointerX = oldScrollX - scrollX;
                    // The enclosing pane observes this same input frame and
                    // consumes only its remainder. Moving it here as well
                    // would count the edge-crossing delta twice.
                    ui.requestRendering();
                    return;
                }
                if (selectionHandle != 0) {
                    dragTouchHandle(x, y); return;
                } else if (longPressSelection) {
                    extendLongPress(indexAt(x, MathUtils.clamp(y, TOP_BOTTOM, getHeight() - TOP_BOTTOM)));
                    syncNativeCaret(); ui.requestRendering(); return;
                } else if (isTouchPlatform()) return;
                else {
                    if (y > getHeight() - TOP_BOTTOM) scrollLine = Math.max(0, scrollLine - 1);
                    else if (y < TOP_BOTTOM) scrollLine = Math.min(maxScrollLine(), scrollLine + 1);
                    model.setCaret(indexAt(x, y), true);
                }
                preferredX = Float.NaN; ensureCaretVisible();
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer == activePointer) {
                    finishTouchGesture(event.isTouchFocusCancel());
                }
            }
            @Override public boolean keyDown(InputEvent event, int keycode) { return handleKey(keycode); }
            @Override public boolean keyTyped(InputEvent event, char character) {
                if (isDisabled() || readOnly || character < 32 || character == 127 || command()) return false;
                if (Character.isHighSurrogate(character)) { pendingHighSurrogate = character; return true; }
                if (Character.isLowSurrogate(character)) {
                    if (pendingHighSurrogate != 0) {
                        final String pair = new String(new char[] { pendingHighSurrogate, character });
                        pendingHighSurrogate = 0; edit(() -> model.insert(pair));
                    }
                    return true;
                }
                pendingHighSurrogate = 0;
                edit(() -> model.insert(String.valueOf(character)));
                return true;
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (isDisabled()) return false;
                float oldLine = scrollLine, oldX = scrollX;
                scrollLine = MathUtils.clamp(scrollLine + amountY * 3, 0, maxScrollLine());
                scrollX = MathUtils.clamp(scrollX + amountX * 24, 0, maxScrollX());
                boolean forwarded = UiScrollPane.routeWheelRemainder(UiTextArea.this,
                    amountX - (scrollX - oldX) / 24, amountY - (scrollLine - oldLine) / 3);
                if (oldLine == scrollLine && oldX == scrollX && !forwarded) return false;
                ui.requestRendering(); event.cancel(); return true;
            }
        });
    }

    public String getText() { return model.getText(); }
    public String text() { return getText(); }
    /** Replaces the document and reports the update unless a ChangeListener cancels it. */
    public void setText(String value) {
        if (getText().equals(value == null ? "" : value)) return;
        TextAreaModel.Snapshot before = model.checkpoint();
        String old = model.getText(); model.setText(value); visualText = null; scrollLine = scrollX = 0;
        if (!old.equals(model.getText())) notifyChange(before);
        composingStart = composingEnd = -1;
        ensureCaretVisible();
    }
    public UiTextArea text(String value) { setText(value); return this; }
    public UiTextArea placeholder(String value) { placeholder = value == null ? "" : value; invalidateHierarchy(); ui.requestRendering(); return this; }
    public UiTextArea wrap(boolean value) { if (wrapping != value) { wrapping = value; visualWidth = -1; ensureCaretVisible(); invalidateHierarchy(); } return this; }
    public boolean isWrapped() { return wrapping; }
    public UiTextArea lineNumbers(boolean value) { lineNumbers = value; visualWidth = -1; ensureCaretVisible(); invalidateHierarchy(); return this; }
    public boolean hasLineNumbers() { return lineNumbers; }
    public UiTextArea readOnly(boolean value) { if (value && !readOnly) cancelNativeInput(); readOnly = value; ui.requestRendering(); return this; }
    public boolean isReadOnly() { return readOnly; }
    public UiTextArea keyboardType(Input.OnscreenKeyboardType value) {
        keyboardType = value == null ? Input.OnscreenKeyboardType.Default : value;
        refreshNativeConfiguration(); return this;
    }
    public Input.OnscreenKeyboardType getKeyboardType() { return keyboardType; }
    public UiTextArea autocorrect(boolean value) { autocorrect = value; refreshNativeConfiguration(); return this; }
    public boolean isAutocorrectEnabled() { return autocorrect; }
    public int getComposingStart() { return composingStart; }
    public int getComposingEnd() { return composingEnd; }
    private void refreshNativeConfiguration() {
        UiTextInputAdapter adapter = ui.textInputAdapter();
        if (nativeSession && adapter != null) adapter.updateConfiguration(this);
        ui.requestRendering();
    }
    public UiTextArea interactionMode(InteractionMode value) {
        interactionMode = value == null ? InteractionMode.AUTO : value;
        resetPointerGesture(); ui.requestRendering(); return this;
    }
    public InteractionMode getInteractionMode() { return interactionMode; }
    public UiTextArea autoIndent(boolean value) { autoIndent = value; return this; }
    public UiTextArea tabSpaces(int count) { if (count < 0 || count > 16) throw new IllegalArgumentException("Tab size must be from 0 to 16"); tabSpaces = count; return this; }
    public UiTextArea maxLength(int length) { model.setMaxLength(length); visualText = null; ensureCaretVisible(); refreshNativeConfiguration(); return this; }
    public UiTextArea onChange(Consumer<String> listener) { change = listener; return this; }
    public UiTextArea onSubmit(Runnable listener) { submit = listener; return this; }
    /** Right-click callback receives stage coordinates and the character index under the pointer. */
    public UiTextArea onContextMenu(BiConsumer<Vector2, Integer> listener) { contextMenu = listener; return this; }
    public UiTextArea selectAll() { model.selectAll(); ensureCaretVisible(); return this; }
    public boolean hasSelection() { return model.hasSelection(); }
    public String selectedText() { return model.selectedText(); }
    public void copySelection() {
        if (model.hasSelection() && Gdx.app != null) Gdx.app.getClipboard().setContents(model.selectedText());
    }
    public void cutSelection() {
        if (isDisabled() || readOnly || !model.hasSelection() || Gdx.app == null) return;
        Gdx.app.getClipboard().setContents(model.selectedText());
        edit(() -> model.insert(""));
    }
    public void pasteFromClipboard() {
        if (isDisabled() || readOnly || Gdx.app == null) return;
        String contents = Gdx.app.getClipboard().getContents();
        if (contents != null && !contents.isEmpty()) edit(() -> model.insert(contents));
    }
    private void showDefaultContextMenu(Vector2 point) {
        showDefaultContextMenu(point, false);
    }
    private void showDefaultContextMenu(Vector2 point, boolean keyboardOpened) {
        if (getStage() == null || ui.stage() == null) return;
        String clipboard = Gdx.app == null ? null : Gdx.app.getClipboard().getContents();
        inputMenu = ui.overlays().contextMenu(point.x, point.y, keyboardOpened,
            UiOverlays.MenuItem.action(ui.tr("input.cut"), this::cutSelection).disabled(readOnly || !model.hasSelection()),
            UiOverlays.MenuItem.action(ui.tr("input.copy"), this::copySelection).disabled(!model.hasSelection()),
            UiOverlays.MenuItem.action(ui.tr("input.paste"), this::pasteFromClipboard)
                .disabled(readOnly || clipboard == null || clipboard.isEmpty()),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.action(ui.tr("input.selectAll"), this::selectAll));
    }
    public int getLineCount() { return model.getLineCount(); }
    public float getScrollLine() { return scrollLine; }
    public void setScrollLine(float value) { scrollLine = MathUtils.clamp(value, 0, Math.max(0, visualLines().size() - visibleLines())); ui.requestRendering(); }
    /** Selection and a multiline editor's own pan take precedence when they can consume the drag. */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (isDisabled() || button != Input.Buttons.LEFT) return false;
        if (selectionHandle != 0 || longPressSelection || !isTouchPlatform()) return true;
        if (activePointer == -1) return false;
        float dx = framePointerX == 0 ? deltaX : framePointerX;
        float dy = framePointerY == 0 ? deltaY : framePointerY;
        boolean horizontal = touchScrollAxis == 1 || touchScrollAxis == 0 && Math.abs(dx) > Math.abs(dy);
        return horizontal ? dx < 0 ? scrollX < maxScrollX() : dx > 0 && scrollX > 0
            : dy > 0 ? scrollLine < maxScrollLine() : dy < 0 && scrollLine > 0;
    }
    @Override public void getUnconsumedPointerGestureDelta(float localX, float localY, int button,
                                                          float deltaX, float deltaY, Vector2 out) {
        out.set(deltaX - consumedPointerX, deltaY - consumedPointerY);
        consumedPointerX = consumedPointerY = 0;
    }
    public TextAreaModel model() { return model; }
    @Override public com.badlogic.gdx.scenes.scene2d.Actor getScrollTarget() { return this; }
    @Override public boolean capturesTab(boolean shiftDown) { return true; }
    @Override public Cursor.SystemCursor getCursor() { return isDisabled() ? Cursor.SystemCursor.Arrow : Cursor.SystemCursor.Ibeam; }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void activated() {
        if (longPressTriggered || Gdx.app == null) return;
        Application.ApplicationType type = Gdx.app.getType();
        if (type == Application.ApplicationType.Android || type == Application.ApplicationType.iOS) requestNativeInput();
    }
    @Override public float getPrefWidth() { return 360; }
    @Override public float getPrefHeight() { return 200; }

    @Override protected void sizeChanged() {
        super.sizeChanged();
        // Width, text and font metrics already key the visual-line cache.
        // A height-only resize changes the viewport, not any line geometry.
        // A compact/restored layout changes the visible row count. Re-clamp
        // the retained scroll position and synchronize any active IME caret.
        ensureCaretVisible();
    }

    private boolean shift() { return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT); }
    private boolean command() { return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT) || Gdx.input.isKeyPressed(Input.Keys.SYM); }
    private boolean handleKey(int keycode) {
        if (isDisabled()) return false;
        if (keycode == Input.Keys.ESCAPE && touchSelection.isToolbarVisible()) { touchSelection.hideToolbar(); return true; }
        touchSelection.hideInsertion();
        boolean cmd = command(), extend = shift();
        blinkTime = 0;
        if (keycode == Input.Keys.MENU || keycode == Input.Keys.F10 && extend) {
            Rectangle caret = getCaretBounds();
            Vector2 point = new Vector2(caret.x, caret.y);
            if (contextMenu != null) contextMenu.accept(point, model.getCaret());
            else showDefaultContextMenu(point, true);
            return true;
        }
        if (cmd) {
            switch (keycode) {
                case Input.Keys.A: model.selectAll(); ensureCaretVisible(); return true;
                case Input.Keys.C: copySelection(); return true;
                case Input.Keys.X: cutSelection(); return true;
                case Input.Keys.V: pasteFromClipboard(); return true;
                case Input.Keys.INSERT: copySelection(); return true;
                case Input.Keys.Z: if (!readOnly) edit(() -> extend ? model.redo() : model.undo()); return true;
                case Input.Keys.Y: if (!readOnly) edit(() -> model.redo()); return true;
                default: break;
            }
        }
        switch (keycode) {
            case Input.Keys.INSERT: if (extend) pasteFromClipboard(); return true;
            case Input.Keys.LEFT: model.moveHorizontal(-1, cmd, extend); horizontalMove(); return true;
            case Input.Keys.RIGHT: model.moveHorizontal(1, cmd, extend); horizontalMove(); return true;
            case Input.Keys.HOME: model.moveLineBoundary(false, cmd, extend); horizontalMove(); return true;
            case Input.Keys.END: model.moveLineBoundary(true, cmd, extend); horizontalMove(); return true;
            case Input.Keys.UP: case Input.Keys.DOWN: moveVertical(keycode == Input.Keys.UP ? -1 : 1, extend); return true;
            case Input.Keys.PAGE_UP: moveVertical(-Math.max(1, visibleLines() - 1), extend); return true;
            case Input.Keys.PAGE_DOWN: moveVertical(Math.max(1, visibleLines() - 1), extend); return true;
            case Input.Keys.BACKSPACE: if (!readOnly) edit(() -> model.deleteBackward(cmd)); return true;
            case Input.Keys.FORWARD_DEL:
                if (!readOnly) { if (extend) cutSelection(); else edit(() -> model.deleteForward(cmd)); }
                return true;
            case Input.Keys.ENTER:
                if (cmd || readOnly) { if (submit != null) submit.run(); }
                else {
                    final String insertion = "\n" + (autoIndent ? currentIndent() : "");
                    edit(() -> model.insert(insertion));
                }
                preferredX = Float.NaN; return true;
            case Input.Keys.TAB:
                if (readOnly) return false;
                if (extend && model.hasSelection()) unindentSelection();
                else if (model.hasSelection()) indentSelection();
                else edit(() -> model.insert(spaces(tabSpaces)));
                preferredX = Float.NaN; return true;
            case Input.Keys.ESCAPE: cancelNativeInput(); if (getStage() != null) getStage().setKeyboardFocus(null); return true;
            default: return false;
        }
    }
    private String spaces(int count) { StringBuilder out = new StringBuilder(count); for (int i = 0; i < count; i++) out.append(' '); return out.toString(); }
    private String currentIndent() {
        int start = model.lineStart(model.getCaret()), end = model.getCaret();
        StringBuilder indent = new StringBuilder();
        while (start < end) {
            char value = model.getText().charAt(start++);
            if (value != ' ' && value != '\t') break;
            indent.append(value);
        }
        return indent.toString();
    }
    private void indentSelection() {
        final int start = model.getSelectionStart(), end = model.getSelectionEnd();
        final int firstLine = model.lineOf(model.lineStart(start));
        final int lastLine = model.lineOf(model.lineStart(end > start ? end - 1 : end));
        final String indent = spaces(tabSpaces);
        if (indent.isEmpty()) return;
        final StringBuilder value = new StringBuilder(model.getText());
        for (int line = lastLine; line >= firstLine; line--) value.insert(model.lineStartAt(line), indent);
        final int nextCaret = remapAfterIndent(firstLine, lastLine, tabSpaces, model.getCaret());
        final int nextAnchor = remapAfterIndent(firstLine, lastLine, tabSpaces, model.getAnchor());
        final String result = value.toString();
        edit(() -> model.replaceDocument(result, nextCaret, nextAnchor));
    }
    private int remapAfterIndent(int firstLine, int lastLine, int length, int index) {
        int result = index;
        for (int line = firstLine; line <= lastLine; line++) {
            int lineStart = model.lineStartAt(line);
            if (lineStart <= index) result += length;
        }
        return result;
    }
    private void unindentSelection() {
        int start = model.getSelectionStart(), end = model.getSelectionEnd();
        int first = model.lineStart(start), last = model.lineStart(end > start ? end - 1 : end);
        int firstLine = model.lineOf(first), lastLine = model.lineOf(last);
        StringBuilder value = new StringBuilder(model.getText());
        for (int line = lastLine; line >= firstLine; line--) {
            int lineStart = model.lineStartAt(line);
            if (lineStart < value.length() && value.charAt(lineStart) == '\t') value.deleteCharAt(lineStart);
            else for (int n = 0; n < tabSpaces && lineStart < value.length() && value.charAt(lineStart) == ' '; n++) value.deleteCharAt(lineStart);
        }
        String result = value.toString();
        if (!result.equals(model.getText())) {
            final int oldCaret = model.getCaret(), oldAnchor = model.getAnchor();
            final int nextCaret = remapAfterIndentation(oldCaret, firstLine, lastLine);
            final int nextAnchor = remapAfterIndentation(oldAnchor, firstLine, lastLine);
            edit(() -> model.replaceDocument(result, nextCaret, nextAnchor));
        }
    }
    private int remapAfterIndentation(int index, int firstLine, int lastLine) {
        int result = index;
        for (int line = firstLine; line <= lastLine; line++) {
            int start = model.lineStartAt(line);
            if (start >= index) break;
            String value = model.getLine(line);
            int remove = value.startsWith("\t") ? 1 : 0;
            if (remove == 0) while (remove < tabSpaces && remove < value.length() && value.charAt(remove) == ' ') remove++;
            result -= Math.min(remove, Math.max(0, index - start));
        }
        return result;
    }
    private void horizontalMove() { preferredX = Float.NaN; ensureCaretVisible(); }
    private void moveVertical(int delta, boolean extend) {
        List<VisualLine> lines = visualLines();
        int current = visualIndexForCaret(model.getCaret());
        if (current < 0) current = 0;
        if (Float.isNaN(preferredX)) preferredX = caretX(model.getCaret(), current);
        int target = MathUtils.clamp(current + delta, 0, lines.size() - 1);
        model.setCaret(indexAtX(lines.get(target), preferredX), extend); ensureCaretVisible(); blinkTime = 0;
    }
    private int indexAt(float localX, float localY) {
        List<VisualLine> lines = visualLines();
        if (lines.isEmpty()) return 0;
        int row = visualRowAt(getHeight(), localY, scrollLine, lines.size(), fontScale());
        float columnX = localX - leftInset() + scrollX;
        return indexAtX(lines.get(row), columnX);
    }

    private boolean selectionContains(float x, float y) {
        if (!model.hasSelection() || x < leftInset() || x > getWidth() - 12) return false;
        List<VisualLine> lines = visualLines();
        int row = visualRowAt(getHeight(), y, scrollLine, lines.size(), fontScale());
        VisualLine line = lines.get(row);
        int start = model.getSelectionStart(), end = model.getSelectionEnd();
        boolean newline = line.end < getText().length() && getText().charAt(line.end) == '\n';
        if (!selectionOverlapsVisualLine(start, end, line.start, line.end, newline)) return false;
        float baseline = visualBaselineAt(getHeight(), row, scrollLine, fontScale());
        float bottom = textMarkerY(baseline, fontScale());
        if (y < bottom || y > bottom + textMarkerHeight(fontScale())) return false;
        float left = leftInset() - scrollX + line.xAt(Math.max(start, line.start));
        float right = leftInset() - scrollX + line.xAt(Math.min(end, line.end));
        if (end > line.end && newline) right += 7;
        return x >= left && x < right;
    }

    /** Text ranges are half-open; a selected line separator still paints its own marker. */
    static boolean selectionOverlapsVisualLine(int start, int end, int lineStart, int lineEnd, boolean newline) {
        return start < end && (Math.max(start, lineStart) < Math.min(end, lineEnd)
            || newline && start <= lineEnd && end > lineEnd);
    }

    /**
     * Maps a local pointer y coordinate to the row whose rendered baseline is
     * nearest. Keep hit testing centered on the same row geometry used by draw
     * and getCaretBounds; starting from the content inset alone shifts rows by
     * the font-size offset.
     */
    static int visualRowAt(float height, float localY, float scrollLine, int lineCount) {
        return visualRowAt(height, localY, scrollLine, lineCount, 1);
    }
    static int visualRowAt(float height, float localY, float scrollLine, int lineCount, float fontScale) {
        if (lineCount <= 1) return 0;
        float lineHeight = LINE_HEIGHT * fontScale;
        float firstBaseline = visualBaselineAt(height, 0, scrollLine, fontScale);
        int row = (int)Math.floor((firstBaseline + lineHeight * .5f - localY) / lineHeight);
        return MathUtils.clamp(row, 0, lineCount - 1);
    }

    static float visualBaselineAt(float height, int row, float scrollLine, float fontScale) {
        return height - TOP_BOTTOM - FONT_SIZE * fontScale - (row - scrollLine) * LINE_HEIGHT * fontScale;
    }

    private boolean isTouchPlatform() {
        if (interactionMode != InteractionMode.AUTO) return interactionMode == InteractionMode.TOUCH;
        if (Gdx.app == null) return false;
        Application.ApplicationType type = Gdx.app.getType();
        return type == Application.ApplicationType.Android || type == Application.ApplicationType.iOS;
    }

    private int handleAt(float x, float y) {
        return touchSelection == null ? 0 : touchSelection.handleAt(x, y);
    }

    private boolean selectionEndpointVisible(int index) {
        int row = visualIndexForCaret(index);
        int first = Math.max(0, (int)scrollLine);
        if (row < first || row >= first + visibleLines() + 1) return false;
        Vector2 position = selectionHandlePosition(index);
        return UiTextField.textEndpointVisible(position.x, position.y, textMarkerHeight(fontScale()),
            leftInset(), getWidth() - 12, 1, getHeight() - 1);
    }

    private Vector2 selectionHandlePosition(int index) {
        List<VisualLine> lines = visualLines();
        int row = MathUtils.clamp(visualIndexForCaret(index), 0, lines.size() - 1);
        VisualLine line = lines.get(row);
        float x = leftInset() - scrollX + line.xAt(index);
        float baseline = visualBaselineAt(getHeight(), row, scrollLine, fontScale());
        return new Vector2(x, textMarkerY(baseline, fontScale()));
    }

    private int indexAtX(VisualLine line, float x) {
        return line.indexAt(x);
    }
    private void selectVisualLine(int index) {
        int start = model.lineStart(index), end = model.lineEnd(index);
        model.setCaret(start, false); model.setCaret(end, true); ensureCaretVisible();
    }
    private float leftInset() { return 12 + (lineNumbers ? numberWidth() : 0); }
    private float numberWidth() {
        int count = model.getLineCount(), digits = 1;
        while (count >= 10) { count /= 10; digits++; }
        long generation = ui.fonts().textGeneration("0123456789");
        if (numberWidthDigits != digits || numberWidthGeneration != generation) {
            cachedNumberWidth = ui.fonts().monoAdvance(repeat('9', digits), FONT_SIZE) + 18;
            numberWidthDigits = digits; numberWidthGeneration = generation;
        }
        return cachedNumberWidth;
    }
    private String repeat(char value, int count) { StringBuilder result = new StringBuilder(count); for (int i = 0; i < count; i++) result.append(value); return result.toString(); }
    private float fontScale() { return ui.fonts().getScaleMultiplier(); }
    private float lineHeight() { return LINE_HEIGHT * fontScale(); }
    private int visibleLines() { return Math.max(1, (int)((getHeight() - TOP_BOTTOM * 2) / lineHeight())); }
    static float textMarkerY(float baseline) { return baseline - TEXT_MARKER_BOTTOM_OFFSET; }
    static float textMarkerHeight() { return TEXT_MARKER_HEIGHT; }
    static float textMarkerY(float baseline, float fontScale) { return baseline - TEXT_MARKER_BOTTOM_OFFSET * fontScale; }
    static float textMarkerHeight(float fontScale) { return TEXT_MARKER_HEIGHT * fontScale; }
    private float maxScrollLine() { return Math.max(0, visualLines().size() - visibleLines()); }
    private float maxScrollX() {
        if (wrapping) return 0;
        float available = Math.max(FONT_SIZE, getWidth() - leftInset() - 12);
        visualLines();
        return Math.max(0, widestVisualLine - available + 4);
    }
    private List<VisualLine> visualLines() {
        String document = model.getText();
        long fontGeneration = ui.fonts().textGeneration(document);
        if (getWidth() == visualWidth && document.equals(visualText)
            && fontGeneration == visualFontGeneration && !visualLines.isEmpty()) return visualLines;
        // Wrapping is local to a logical paragraph. An edit can reuse every
        // unchanged paragraph's visual rows while the available width and
        // font metrics stay unchanged. Line wrappers remap their offsets and
        // line numbers after inserts without measuring their glyphs again.
        float wrapWidth = Math.max(FONT_SIZE, getWidth() - leftInset() - 12);
        List<VisualLine> previous = wrapping == measuredWrapping && (!wrapping || wrapWidth == measuredWrapWidth)
            && measuredDocument != null
            && fontGeneration == visualFontGeneration ? visualLines : null;
        int prefix = 0, suffix = 0;
        if (previous != null) {
            int limit = Math.min(document.length(), measuredDocument.length());
            while (prefix < limit && document.charAt(prefix) == measuredDocument.charAt(prefix)) prefix++;
            while (suffix < limit - prefix && document.charAt(document.length() - suffix - 1)
                == measuredDocument.charAt(measuredDocument.length() - suffix - 1)) suffix++;
        }
        int[] starts = model.lineStarts();
        List<VisualLine> rows = new ArrayList<VisualLine>(previous == null ? starts.length : Math.min(previous.size(), document.length()));
        int previousCursor = 0;
        int previousLogicalCount = previous == null || previous.isEmpty() ? 0 : previous.get(previous.size() - 1).logicalLine + 1;
        for (int line = 0; line < starts.length; line++) {
            int start = starts[line], end = line + 1 < starts.length ? starts[line + 1] - 1 : document.length();
            if (previous != null) {
                int oldLine = end <= prefix ? line : start >= document.length() - suffix
                    ? line - (starts.length - previousLogicalCount) : -1;
                if (oldLine >= 0 && oldLine < previousLogicalCount) {
                    while (previousCursor < previous.size() && previous.get(previousCursor).logicalLine < oldLine) previousCursor++;
                    int first = previousCursor;
                    int last = first;
                    while (last < previous.size() && previous.get(last).logicalLine == oldLine) last++;
                    int shift = end <= prefix ? 0 : document.length() - measuredDocument.length();
                    if (first < last && previous.get(first).start + shift == start
                        && previous.get(last - 1).end + shift == end) {
                        for (int i = first; i < last; i++) {
                            VisualLine retained = previous.get(i);
                            rows.add(shift == 0 && retained.logicalLine == line && measuredLineNumbers == lineNumbers
                                ? retained : new VisualLine(retained.start + shift, retained.end + shift, line, retained));
                        }
                        previousCursor = last;
                        continue;
                    }
                }
            }
            if (wrapping && start < end) appendWrappedRows(rows, document, line, start, end, wrapWidth);
            else rows.add(new VisualLine(start, end, line));
        }
        // Publish only complete measurements. A font provider can fail during
        // measurement; a later retry must not pick up half the document.
        float widest = 0;
        for (VisualLine row : rows) widest = Math.max(widest, row.advances[row.advances.length - 1]);
        visualLines = rows;
        widestVisualLine = widest;
        visualWidth = getWidth(); visualText = document; visualFontGeneration = fontGeneration;
        measuredDocument = document; measuredWrapping = wrapping; measuredLineNumbers = lineNumbers;
        measuredWrapWidth = wrapWidth;
        return visualLines;
    }

    private void appendWrappedRows(List<VisualLine> rows, String document, int line, int start, int end, float wrapWidth) {
        String paragraph = document.substring(start, end);
        int[] boundaries = UiTextBoundary.boundaries(paragraph);
        UiFonts.LineMeasurement measurement = ui.fonts().monoLineMeasurement(this, paragraph, FONT_SIZE);
        int rowStart = 0;
        while (rowStart < boundaries.length - 1) {
            int cursor = rowStart, lastBreak = -1;
            float width = 0;
            while (cursor < boundaries.length - 1) {
                int from = boundaries[cursor], to = boundaries[cursor + 1];
                float glyph = measurement != null ? measurement.advance(from, to)
                    : ui.fonts().monoAdvance(paragraph.substring(from, to), FONT_SIZE);
                // A single wide grapheme always fits on its own row.
                if (width + glyph > wrapWidth && cursor > rowStart) break;
                width += glyph;
                cursor++;
                if (Character.isWhitespace(paragraph.charAt(from))) lastBreak = cursor;
            }
            int rowEnd = cursor < boundaries.length - 1 && lastBreak > rowStart ? lastBreak : cursor;
            rows.add(new VisualLine(start + boundaries[rowStart], start + boundaries[rowEnd], line));
            rowStart = rowEnd;
        }
    }
    /** Diagnostic counter: actual line measurements, excluding reused unchanged lines. */
    public long getTextLineMeasurementCount() { return textLineMeasurementCount; }
    private int visualIndexForCaret(int index) {
        List<VisualLine> lines = visualLines();
        int low = 0, high = lines.size() - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (lines.get(middle).start <= index) low = middle; else high = middle - 1;
        }
        return low;
    }
    private float caretX(int index, int lineIndex) {
        VisualLine line = visualLines().get(MathUtils.clamp(lineIndex, 0, visualLines().size() - 1));
        return line.xAt(index);
    }
    private void ensureCaretVisible() {
        List<VisualLine> lines = visualLines();
        int current = Math.max(0, visualIndexForCaret(model.getCaret()));
        if (current < scrollLine) scrollLine = current;
        if (current >= scrollLine + visibleLines()) scrollLine = current - visibleLines() + 1;
        if (!wrapping) {
            float caret = caretX(model.getCaret(), current), available = Math.max(FONT_SIZE, getWidth() - leftInset() - 12);
            if (caret - scrollX > available - 4) scrollX = caret - available + 4;
            if (caret - scrollX < 0) scrollX = caret;
            float total = lines.get(current).xAt(lines.get(current).end);
            scrollX = Math.max(0, Math.min(scrollX, Math.max(0, total - available + 4)));
        } else scrollX = 0;
        scrollLine = MathUtils.clamp(scrollLine, 0, Math.max(0, lines.size() - visibleLines()));
        if (ui.stage() != null && getStage() == ui.stage() && isFocused()) ui.stage().ensureFocusedControlVisible();
        syncNativeCaret();
        ui.requestRendering();
    }
    @Override public Rectangle getCaretBounds() {
        List<VisualLine> lines = visualLines();
        int row = MathUtils.clamp(visualIndexForCaret(model.getCaret()), 0, lines.size() - 1);
        float caretX = leftInset() - scrollX + lines.get(row).xAt(model.getCaret());
        float baseline = visualBaselineAt(getHeight(), row, scrollLine, fontScale());
        float caretY = textMarkerY(baseline, fontScale());
        Vector2 lower = localToStageCoordinates(new Vector2(caretX, caretY));
        Vector2 upper = localToStageCoordinates(new Vector2(caretX + 1, caretY + textMarkerHeight(fontScale())));
        return new Rectangle(Math.min(lower.x, upper.x), Math.min(lower.y, upper.y), Math.max(1, Math.abs(upper.x - lower.x)), Math.max(1, Math.abs(upper.y - lower.y)));
    }
    private void syncNativeCaret() {
        UiTextInputAdapter adapter = ui.textInputAdapter();
        if ((nativeSession || isFocused()) && adapter != null) adapter.updateCaret(this, getCaretBounds());
    }
    private void notifyChange(TextAreaModel.Snapshot previous) {
        try {
            if (!WidgetSupport.changed(this)) model.restore(previous);
            else if (change != null) change.accept(model.getText());
        } catch (RuntimeException | Error failure) {
            model.restore(previous);
            throw failure;
        } finally {
            visualText = null;
            preferredX = Float.NaN; blinkTime = 0;
            composingStart = composingEnd = -1;
            ensureCaretVisible();
        }
    }
    private void edit(BooleanSupplier action) {
        touchSelection.hideInsertion();
        composingStart = composingEnd = -1;
        TextAreaModel.Snapshot before = model.checkpoint();
        if (action.getAsBoolean()) notifyChange(before);
        else { preferredX = Float.NaN; blinkTime = 0; ensureCaretVisible(); }
    }
    /** Opens the platform-provided text dialog, useful as a mobile IME/input fallback. */
    public void requestNativeInput() {
        if (isDisabled() || readOnly || !ascendantsVisible()
            || ui.stage() != null && getStage() != ui.stage()) return;
        final UiTextInputAdapter adapter = ui.textInputAdapter();
        if (nativeSession && !nativeInputTargetAvailable()) cancelNativeInput();
        if (nativeSession && adapter != null && adapter.isOpenFor(this)) { adapter.showKeyboard(this); return; }
        nativeSnapshot = model.checkpoint();
        nativeSession = true;
        nativeSessionStage = getStage();
        nativeSessionAdapter = adapter;
        final long sessionGeneration = ++nativeSessionGeneration;
        if (adapter != null) {
            adapter.open(new UiTextInputAdapter.Session() {
                @Override public Object getOwner() { return UiTextArea.this; }
                @Override public Rectangle getCaretBounds() { return UiTextArea.this.getCaretBounds(); }
                @Override public String getText() { return model.getText(); }
                @Override public int getSelectionStart() { return model.getSelectionStart(); }
                @Override public int getSelectionEnd() { return model.getSelectionEnd(); }
                @Override public int getCaretPosition() { return model.getCaret(); }
                @Override public int getSelectionAnchor() { return model.getAnchor(); }
                @Override public void update(String text, int selectionStart, int selectionEnd) {
                    if (!acceptsNativeSession(sessionGeneration)) return;
                    composingStart = composingEnd = -1;
                    TextAreaModel.Snapshot before = model.checkpoint();
                    boolean changed = model.replaceExternal(text, selectionStart, selectionEnd);
                    if (changed) notifyChange(before);
                    else { ensureCaretVisible(); blinkTime = 0; }
                }
                @Override public void updateComposition(String text, int selectionStart, int selectionEnd, int start, int end) {
                    update(text, selectionStart, selectionEnd);
                    if (!acceptsNativeSession(sessionGeneration) || !model.getText().equals(text)) return;
                    composingStart = start >= 0 && end > start ? Math.min(start, text.length()) : -1;
                    composingEnd = composingStart >= 0 ? Math.min(end, text.length()) : -1;
                    ui.requestRendering();
                }
                @Override public void submit() {
                    if (!acceptsNativeSession(sessionGeneration)) return;
                    nativeSession = false;
                    nativeSessionGeneration++;
                    nativeSessionStage = null;
                    nativeSessionAdapter = null;
                    composingStart = composingEnd = -1;
                    if (adapter.isOpenFor(UiTextArea.this)) adapter.close(false);
                    if (submit != null) submit.run();
                }
                @Override public void closed() {
                    if (nativeSessionGeneration == sessionGeneration) {
                        nativeSession = false; nativeSessionGeneration++; nativeSessionStage = null; nativeSessionAdapter = null;
                        composingStart = composingEnd = -1;
                    }
                }
                @Override public void cancel() { if (acceptsNativeSession(sessionGeneration)) cancelNativeInput(); }
                @Override public boolean isMultiline() { return true; }
                @Override public boolean isPassword() { return false; }
                @Override public Input.OnscreenKeyboardType getKeyboardType() { return UiTextArea.this.getKeyboardType(); }
                @Override public boolean isAutocorrectEnabled() { return UiTextArea.this.isAutocorrectEnabled(); }
                @Override public int getMaxLength() { return model.getMaxLength(); }
                @Override public String getPlaceholder() { return placeholder; }
            });
            return;
        }
        Gdx.input.getTextInput(new Input.TextInputListener() {
            @Override public void input(final String text) {
                Gdx.app.postRunnable(new Runnable() { @Override public void run() {
                    if (!acceptsNativeSession(sessionGeneration)) return;
                    try { setText(text); } finally { nativeSession = false; nativeSessionGeneration++; nativeSessionStage = null; nativeSessionAdapter = null; }
                } });
            }
            @Override public void canceled() {
                Gdx.app.postRunnable(new Runnable() { @Override public void run() {
                    if (acceptsNativeSession(sessionGeneration)) cancelNativeInput();
                } });
            }
        }, placeholder.isEmpty() ? ui.tr("input.enterText") : placeholder, getText(), placeholder);
    }

    private void cancelNativeInput() {
        if (!nativeSession) return;
        nativeSession = false;
        nativeSessionGeneration++;
        nativeSessionStage = null;
        composingStart = composingEnd = -1;
        UiTextInputAdapter adapter = nativeSessionAdapter;
        nativeSessionAdapter = null;
        boolean ownsAdapter = adapter != null && adapter.isOpenFor(this);
        try {
            if (ownsAdapter && adapter.supportsCancellation()) restoreNativeSnapshot();
        } finally {
            try { if (ownsAdapter) adapter.close(false); }
            finally { visualText = null; ensureCaretVisible(); }
        }
    }
    private boolean acceptsNativeSession(long generation) {
        if (!nativeSession || nativeSessionGeneration != generation) return false;
        if (isDisabled() || readOnly || !nativeInputTargetAvailable()) {
            cancelNativeInput();
            return false;
        }
        return true;
    }
    private boolean nativeInputTargetAvailable() {
        return getStage() == nativeSessionStage && ascendantsVisible()
            && (ui.stage() == null || getStage() == ui.stage())
            && nativeSessionAdapter == ui.textInputAdapter()
            && (nativeSessionAdapter == null || nativeSessionAdapter.isOpenFor(this));
    }
    private void resetPointerGesture() {
        activePointer = -1; selectionHandle = 0; longPressSelection = touchScrollGesture = false;
        touchScrollAxis = 0; consumedPointerX = consumedPointerY = framePointerX = framePointerY = 0;
        longPressTriggered = true; pendingHighSurrogate = 0;
        handleMoved = false;
        if (touchSelection != null) touchSelection.cancel();
    }
    private void restoreNativeSnapshot() {
        if (nativeSnapshot == null) return;
        String previous = getText();
        model.restore(nativeSnapshot);
        if (!previous.equals(getText())) {
            WidgetSupport.changed(this);
            if (change != null) change.accept(getText());
        }
    }
    @Override public void setDisabled(boolean disabled) {
        if (disabled) { cancelNativeInput(); resetPointerGesture(); }
        super.setDisabled(disabled);
    }
    @Override protected void interactionCancelled() {
        super.interactionCancelled();
        if (inputMenu != null) { inputMenu.close(); inputMenu = null; }
        cancelNativeInput(); resetPointerGesture();
    }

    @Override public void act(float delta) {
        if (nativeSession && !nativeInputTargetAvailable()) cancelNativeInput();
        super.act(delta);
        if (!ascendantsVisible()) return;
        if (activePointer != -1) reprojectPointer();
        if (visualFontGeneration != ui.fonts().textGeneration(model.getText())) ensureCaretVisible();
        if (isTouchPlatform() && activePointer != -1 && !longPressTriggered && TimeUtils.millis() - pointerDownAt >= 500) {
            int hit = indexAt(pointerX, pointerY);
            if (!pointerDownInsideSelection) model.selectWordAt(hit);
            dragWordStart = model.getSelectionStart(); dragWordEnd = model.getSelectionEnd();
            longPressTriggered = true; longPressSelection = true; preferredX = Float.NaN; blinkTime = 0;
            if (!pointerDownInsideSelection) ensureCaretVisible();
            touchSelection.begin(UiTouchSelection.END);
        }
        if (activePointer != -1 && handleMoved && (selectionHandle != 0 || longPressSelection)) advanceTouchSelection(delta);
        touchSelection.update(delta);
        if (nativeSession || isFocused()) syncNativeCaret();
        if (isFocused()) {
            blinkTime += delta;
            // A held pointer still needs act() for long-press and edge scrolling.
            if (activePointer != -1 || (!readOnly && !model.hasSelection() && !ui.isReducedMotion()))
                ui.requestRendering();
        }
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .45f : 1);
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        ui.renderer().roundRect(batch, x, y, width, height, 8,
            readOnly ? ui.theme().surfaceAlt : interactionColor(ui.theme().control, ui.theme().hover, ui.theme().surfaceAlt), alpha);
        ui.renderer().border(batch, x, y, width, height, 8, 1,
            interactionColor(ui.theme().border, ui.theme().muted, ui.theme().accent), alpha);
        batch.flush();
        if (!clipBegin(x + 1, y + 1, Math.max(0, width - 2), Math.max(0, height - 2))) return;
        List<VisualLine> lines = visualLines();
        int first = Math.max(0, (int)scrollLine), last = Math.min(lines.size(), first + visibleLines() + 1);
        float inset = leftInset();
        float textX = x + inset - scrollX;
        int selStart = model.getSelectionStart(), selEnd = model.getSelectionEnd();
        int caretLogicalLine = model.lineOf(model.getCaret()), caretVisualLine = visualIndexForCaret(model.getCaret());
        for (int row = first; row < last; row++) {
            VisualLine line = lines.get(row);
            float baseline = y + visualBaselineAt(height, row, scrollLine, fontScale());
            float rowY = baseline - FONT_SIZE * fontScale() * .82f;
            if (caretLogicalLine == line.logicalLine && isFocused())
                ui.renderer().rect(batch, x + 1, rowY - 1, width - 2, lineHeight(), ui.theme().accent, alpha * .035f);
            boolean newline = line.end < model.getText().length() && model.getText().charAt(line.end) == '\n';
            if (selectionOverlapsVisualLine(selStart, selEnd, line.start, line.end, newline)) {
                int a = Math.max(selStart, line.start), b = Math.min(selEnd, line.end);
                float sx = textX + line.xAt(a);
                float sw = line.xAt(b) - line.xAt(a);
                if (selEnd > line.end && newline) sw += 7;
                if (sw <= 0) sw = 7;
                ui.renderer().roundRect(batch, sx, textMarkerY(baseline, fontScale()), sw, textMarkerHeight(fontScale()), 2, ui.theme().accent, alpha * .19f);
            }
            if (lineNumbers && (row == 0 || lines.get(row - 1).logicalLine != line.logicalLine)) {
                ui.fonts().drawMono(batch, line.numberText, x + 10 + numberWidth() - 16 - line.numberAdvance, baseline, FONT_SIZE,
                    line.logicalLine == caretLogicalLine ? ui.theme().text : ui.theme().subtle, alpha);
            }
            if (!line.text.isEmpty()) ui.fonts().drawMono(batch, line.text, textX, baseline, FONT_SIZE, ui.theme().text, alpha);
            if (composingStart >= 0 && composingEnd > line.start && composingStart < line.end) {
                float startX = line.xAt(Math.max(line.start, composingStart));
                float endX = line.xAt(Math.min(line.end, composingEnd));
                ui.renderer().rect(batch, textX + startX, textMarkerY(baseline, fontScale()) - 1,
                    Math.max(1, endX - startX), 1, ui.theme().accent, alpha);
            }
            if (isFocused() && !readOnly && selStart == selEnd && caretVisualLine == row
                && (selectionHandle != 0 || ui.isReducedMotion() || blinkTime % 1.05f < .58f)) {
                float caretX = textX + line.xAt(model.getCaret());
                ui.renderer().roundRect(batch, caretX, textMarkerY(baseline, fontScale()), 1.3f, textMarkerHeight(fontScale()), .6f, ui.theme().accent, alpha);
            }
        }
        if (model.getText().isEmpty() && !isFocused() && !placeholder.isEmpty()) {
            float baseline = y + visualBaselineAt(height, 0, 0, fontScale());
            ui.fonts().draw(batch, placeholder, x + inset, baseline, FONT_SIZE, ui.theme().subtle, alpha);
        }
        batch.flush(); clipEnd();
        if (lines.size() * lineHeight() > height - TOP_BOTTOM * 2) {
            float trackHeight = height - 16;
            float thumb = Math.max(22, trackHeight * visibleLines() / lines.size());
            float thumbY = y + height - 8 - thumb - (trackHeight - thumb) * scrollLine / Math.max(1, lines.size() - visibleLines());
            ui.renderer().roundRect(batch, x + width - 5, thumbY, 2, thumb, 1, ui.theme().muted, alpha * .38f);
        }
        drawFocus(batch, alpha, 8);
    }

    private void touchMarker(int index, Rectangle out) {
        Vector2 p = selectionHandlePosition(index);
        out.set(p.x, p.y, 1, textMarkerHeight(fontScale()));
    }
    private void rememberPointer(float x, float y, boolean down) {
        localToStageCoordinates(gesturePoint.set(x, y)); pointerStageX = gesturePoint.x; pointerStageY = gesturePoint.y;
        if (down) { pointerDownStageX = pointerStageX; pointerDownStageY = pointerStageY; }
    }
    private void reprojectPointer() {
        stageToLocalCoordinates(gesturePoint.set(pointerDownStageX, pointerDownStageY)); pointerDownX = gesturePoint.x; pointerDownY = gesturePoint.y;
        stageToLocalCoordinates(gesturePoint.set(pointerStageX, pointerStageY)); pointerX = gesturePoint.x; pointerY = gesturePoint.y;
    }
    private boolean beginTouchHandle(int handle, float x, float y, int pointer) {
        if (isDisabled() || activePointer != -1) return false;
        selectionHandle = handle; movingSelectionStart = handle == UiTouchSelection.START;
        fixedHandleEndpoint = movingSelectionStart ? model.getSelectionEnd() : model.getSelectionStart();
        int moving = handle == UiTouchSelection.INSERTION ? model.getCaret()
            : movingSelectionStart ? model.getSelectionStart() : model.getSelectionEnd();
        Vector2 position = selectionHandlePosition(moving);
        handleOffsetX = position.x - x;
        handleOffsetY = position.y + TEXT_MARKER_BOTTOM_OFFSET * fontScale() - y;
        activePointer = pointer; pointerX = pointerDownX = x; pointerY = pointerDownY = y;
        rememberPointer(x, y, true);
        pointerDownAt = TimeUtils.millis(); longPressTriggered = longPressSelection = true;
        touchScrollGesture = handleMoved = false; preferredX = Float.NaN; blinkTime = 0;
        touchSelection.begin(handle); return true;
    }
    private void dragTouchHandle(float x, float y) {
        reprojectPointer();
        pointerX = x; pointerY = y;
        rememberPointer(x, y, false);
        handleMoved |= Math.abs(x - pointerDownX) > 3 || Math.abs(y - pointerDownY) > 3;
        int hit = indexAt(MathUtils.clamp(x + handleOffsetX, leftInset(), Math.max(leftInset(), getWidth() - 12)),
            MathUtils.clamp(y + handleOffsetY, TOP_BOTTOM, Math.max(TOP_BOTTOM, getHeight() - TOP_BOTTOM)));
        if (selectionHandle == UiTouchSelection.INSERTION) model.setCaret(hit, false);
        else {
            hit = UiTouchSelection.nonEmptyEndpoint(getText(), hit, fixedHandleEndpoint, selectionHandle);
            model.setSelection(fixedHandleEndpoint, hit);
            selectionHandle = UiTextField.handleSideAfterDrag(movingSelectionStart, hit, fixedHandleEndpoint);
            touchSelection.movingHandle(selectionHandle);
        }
        preferredX = Float.NaN; blinkTime = 0; syncNativeCaret(); ui.requestRendering();
    }
    private void extendLongPress(int hit) {
        handleMoved |= Math.abs(pointerX - pointerDownX) > 3 || Math.abs(pointerY - pointerDownY) > 3;
        if (hit < dragWordStart) model.setSelection(dragWordEnd, hit);
        else if (hit > dragWordEnd) model.setSelection(dragWordStart, hit);
        else model.setSelection(dragWordStart, dragWordEnd);
        touchSelection.movingHandle(hit < dragWordStart ? UiTouchSelection.START : UiTouchSelection.END);
    }
    private void finishTouchGesture(boolean cancelled) {
        boolean menu = isTouchPlatform() && (selectionHandle != 0 || longPressSelection);
        boolean tap = !cancelled && isTouchPlatform() && !longPressTriggered && !touchScrollGesture;
        if (tap && pointerDownInsideSelection) {
            model.setCaret(pointerDownCaret, false); preferredX = Float.NaN; blinkTime = 0; ensureCaretVisible();
        }
        // A held edge drag can leave the moving marker partly below the last
        // visible row. Reveal it on release before anchoring the action bar.
        if (!cancelled && menu && handleMoved) ensureCaretVisible();
        activePointer = -1; selectionHandle = 0; longPressSelection = touchScrollGesture = handleMoved = false;
        pointerDownInsideSelection = false;
        touchScrollAxis = 0; consumedPointerX = consumedPointerY = framePointerX = framePointerY = 0;
        if (cancelled) longPressTriggered = true;
        if (tap && !model.hasSelection()) touchSelection.showInsertion();
        touchSelection.finish(cancelled, menu && contextMenu == null);
        if (!cancelled && menu && contextMenu != null)
            contextMenu.accept(localToStageCoordinates(new Vector2(pointerX, pointerY)), model.getCaret());
    }
    private void advanceTouchSelection(float delta) {
        float effectiveX = pointerX + (selectionHandle == 0 ? 0 : handleOffsetX);
        float effectiveY = pointerY + (selectionHandle == 0 ? 0 : handleOffsetY);
        float vx = wrapping ? 0 : UiTouchSelection.edgeVelocity(effectiveX, leftInset(), getWidth() - 12, 14, 340);
        float vy = UiTouchSelection.edgeVelocity(effectiveY, TOP_BOTTOM, getHeight() - TOP_BOTTOM, 18, 240);
        float seconds = Math.max(0, Math.min(delta, .1f));
        float oldY = scrollLine, oldX = scrollX;
        scrollLine = MathUtils.clamp(scrollLine - vy * seconds / lineHeight(), 0, maxScrollLine());
        scrollX = MathUtils.clamp(scrollX + vx * seconds, 0, maxScrollX());
        if (oldY == scrollLine && oldX == scrollX) return;
        if (selectionHandle != 0) dragTouchHandle(pointerX, pointerY);
        else extendLongPress(indexAt(pointerX, MathUtils.clamp(pointerY, TOP_BOTTOM, getHeight() - TOP_BOTTOM)));
        syncNativeCaret(); ui.requestRendering();
    }
    private UiTouchSelection.Action[] touchActions() {
        List<UiTouchSelection.Action> actions = new ArrayList<UiTouchSelection.Action>();
        if (model.hasSelection()) {
            if (!readOnly) actions.add(new UiTouchSelection.Action("input.cut", this::cutSelection));
            actions.add(new UiTouchSelection.Action("input.copy", this::copySelection));
        }
        String clipboard = Gdx.app == null ? null : Gdx.app.getClipboard().getContents();
        if (!readOnly && clipboard != null && !clipboard.isEmpty()) actions.add(new UiTouchSelection.Action("input.paste", this::pasteFromClipboard));
        if (!getText().isEmpty() && (!model.hasSelection() || model.getSelectionStart() != 0 || model.getSelectionEnd() != getText().length()))
            actions.add(new UiTouchSelection.Action("input.selectAll", () -> { selectAll(); touchSelection.showToolbar(); }));
        return actions.toArray(new UiTouchSelection.Action[actions.size()]);
    }
    private void drawTouchMagnifier(Batch batch, float x, float y, float width, float height, float zoom, float alpha) {
        VisualLine line = visualLines().get(visualIndexForCaret(model.getCaret()));
        float origin = x + width * .5f - line.xAt(model.getCaret()) * zoom;
        if (model.hasSelection()) {
            int a = Math.max(line.start, model.getSelectionStart()), b = Math.min(line.end, model.getSelectionEnd());
            if (b > a) ui.renderer().rect(batch, origin + line.xAt(a) * zoom, y + 8,
                (line.xAt(b) - line.xAt(a)) * zoom, height - 16, ui.theme().accent, alpha * .19f);
        }
        ui.fonts().drawMono(batch, getText().substring(line.start, line.end), origin,
            ui.fonts().centeredMonoBaseline(y, height, FONT_SIZE * zoom), FONT_SIZE * zoom, ui.theme().text, alpha);
        ui.renderer().rect(batch, x + width * .5f, y + 8, 1.5f, height - 16, ui.theme().accent, alpha);
    }
}
