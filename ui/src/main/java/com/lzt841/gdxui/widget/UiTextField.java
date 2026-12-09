package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCaretTarget;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * A self-drawn single-line editor with selection, word navigation, clipboard and undo.
 * Call {@link #requestNativeInput()} for platform text entry (including IME).
 */
public class UiTextField extends UiControl implements UiCaretTarget, UiGestureTarget {
    /** AUTO uses touch editing on mobile; hybrid/web applications can choose explicitly. */
    public enum InteractionMode { AUTO, MOUSE, TOUCH }
    private final TextEditModel model = new TextEditModel();
    private String placeholder = "";
    private boolean password, readOnly, error;
    private boolean passwordVisible;
    private boolean autocorrect = true;
    private Input.OnscreenKeyboardType keyboardType = Input.OnscreenKeyboardType.Default;
    private int composingStart = -1, composingEnd = -1;
    private InteractionMode interactionMode = InteractionMode.AUTO;
    private boolean chromeVisible = true;
    private boolean centeredText;
    private UiIcon icon;
    private float leadingInset;
    private float trailingInset;
    private float scroll;
    private float blinkTime;
    private long lastClick;
    private float lastClickX, pointerDownX;
    private int clickCount;
    private int activePointer = -1;
    private float pointerX, pointerY;
    private float pointerStageX, pointerStageY, pointerDownStageX, pointerDownStageY;
    private final Vector2 gesturePoint = new Vector2();
    private long pointerDownAt;
    private boolean longPressTriggered;
    private boolean longPressSelection;
    private int selectionHandle;
    private boolean movingSelectionStart;
    private int fixedHandleEndpoint;
    private float handleOffsetX;
    private float pointerDownY;
    private boolean pointerDownInsideSelection, touchScrollGesture, handleMoved;
    private int pointerDownCaret;
    private float consumedPointerX, framePointerX;
    private final UiTouchSelection touchSelection;
    private int dragWordStart, dragWordEnd;
    private boolean dragByWord;
    private boolean nativeSession;
    private long nativeSessionGeneration;
    private Stage nativeSessionStage;
    private UiTextInputAdapter nativeSessionAdapter;
    private TextEditModel.Snapshot nativeSnapshot;
    private Consumer<String> change;
    private BiConsumer<Vector2, Integer> contextMenu;
    private UiOverlays.ContextMenu inputMenu;
    private Predicate<String> inputFilter;
    private Runnable submit;
    private final float fontSize = 13;
    private char pendingHighSurrogate;
    private String measuredText, measuredDisplay;
    private boolean measuredPassword;
    private long measuredFontGeneration = Long.MIN_VALUE;
    private int[] measuredIndices = {0};
    private float[] measuredAdvances = {0};

    public UiTextField(UiContext ui) { this(ui, ""); }
    public UiTextField(UiContext ui, String placeholder) {
        super(ui); this.placeholder = placeholder == null ? "" : placeholder;
        touchSelection = new UiTouchSelection(ui, this, new UiTouchSelection.Host() {
            @Override public boolean enabled() { return isTouchPlatform(); }
            @Override public boolean hasSelection() { return model.hasSelection(); }
            @Override public int start() { return model.getSelectionStart(); }
            @Override public int end() { return model.getSelectionEnd(); }
            @Override public int caret() { return model.getCaret(); }
            @Override public boolean endpointVisible(int index) { return selectionEndpointVisible(index); }
            @Override public void marker(int index, Rectangle out) { touchMarker(index, out); }
            @Override public void selectionAnchor(Rectangle out) { touchMarker(indexAt(pointerX), out); }
            @Override public boolean beginHandle(int handle, float x, float y, int pointer) { return beginTouchHandle(handle, x, y, pointer); }
            @Override public void dragHandle(float x, float y) { dragTouchHandle(x, y); }
            @Override public void endHandle(boolean cancelled) { finishTouchGesture(cancelled); }
            @Override public UiTouchSelection.Action[] actions() { return touchActions(); }
            @Override public boolean canMagnify() { return !password; }
            @Override public void drawMagnifier(Batch batch, float x, float y, float width, float height, float zoom, float alpha) {
                drawTouchMagnifier(batch, x, y, width, height, zoom, alpha);
            }
        });
        accessibleName(this.placeholder);
        setSize(220, 36);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled() || activePointer != -1) return false;
                if (button == Input.Buttons.RIGHT) {
                    touchSelection.hideToolbar();
                    if (getStage() != null) getStage().setKeyboardFocus(UiTextField.this);
                    int hit = indexAt(x);
                    if (!model.hasSelection() || hit < model.getSelectionStart() || hit > model.getSelectionEnd())
                        model.setCaret(hit, false);
                    ensureCaretVisible();
                    if (contextMenu != null)
                        contextMenu.accept(new Vector2(event.getStageX(), event.getStageY()), hit);
                    else showDefaultContextMenu(new Vector2(event.getStageX(), event.getStageY()));
                    return true;
                }
                if (button != Input.Buttons.LEFT) return false;
                long now = TimeUtils.millis();
                selectionHandle = handleAt(x, y);
                if (selectionHandle != 0) {
                    beginTouchHandle(selectionHandle, x, y, pointer);
                    event.stop();
                    return true;
                }
                touchSelection.hideToolbar();
                int hit = indexAt(x);
                pointerDownCaret = hit;
                pointerDownInsideSelection = isTouchPlatform() && selectionContains(x, y);
                if (now - lastClick < 350 && Math.abs(x - lastClickX) < 18) clickCount++;
                else clickCount = 1;
                if (pointerDownInsideSelection) { /* A hold inside the selection must preserve both endpoints. */ }
                else if (clickCount == 2 && !isTouchPlatform()) model.selectWordAt(hit);
                else if (clickCount >= 3 && !isTouchPlatform()) { model.selectAll(); clickCount = 0; }
                else model.setCaret(hit, shift());
                dragByWord = clickCount == 2 && !isTouchPlatform();
                dragWordStart = model.getSelectionStart(); dragWordEnd = model.getSelectionEnd();
                lastClick = now; lastClickX = x; blinkTime = 0;
                if (!pointerDownInsideSelection) ensureCaretVisible();
                activePointer = pointer; pointerX = pointerDownX = x; pointerY = pointerDownY = y; pointerDownAt = now; longPressTriggered = false; longPressSelection = false;
                rememberPointer(x, y, true);
                touchScrollGesture = handleMoved = false;
                consumedPointerX = framePointerX = 0;
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (isDisabled()) return;
                if (pointer != activePointer) return;
                reprojectPointer();
                float dx = x - pointerX;
                framePointerX = dx; consumedPointerX = 0;
                pointerX = x; pointerY = y;
                rememberPointer(x, y, false);
                if (Math.abs(x - pointerDownX) > 8 || Math.abs(y - pointerDownY) > 8) longPressTriggered = true;
                if (isTouchPlatform() && selectionHandle == 0 && !longPressSelection) {
                    if (!touchScrollGesture && Math.abs(x - pointerDownX) > 8 && Math.abs(x - pointerDownX) > Math.abs(y - pointerDownY))
                        touchScrollGesture = true;
                    if (touchScrollGesture) {
                        float previous = scroll;
                        scroll = MathUtils.clamp(scroll - dx, 0, maxScroll());
                        consumedPointerX = previous - scroll;
                        touchSelection.hideInsertion(); syncNativeCaret(); ui.requestRendering();
                    }
                    return;
                }
                if (selectionHandle != 0) {
                    dragTouchHandle(x, y); return;
                }
                if (!isTouchPlatform()) {
                    if (x < leftPadding()) scroll = Math.max(0, scroll - 10);
                    if (x > getWidth() - rightPadding()) scroll = Math.min(maxScroll(), scroll + 10);
                }
                int hit = indexAt(x);
                if (longPressSelection) {
                    extendLongPress(hit);
                } else if (dragByWord) {
                    model.selectWordAt(hit);
                    int start = model.getSelectionStart(), end = model.getSelectionEnd();
                    if (hit < dragWordStart) model.setSelection(dragWordEnd, start);
                    else model.setSelection(dragWordStart, end);
                } else model.setCaret(hit, true);
                blinkTime = 0; ensureCaretVisible();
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
                        final String codePoint = new String(new char[] { pendingHighSurrogate, character });
                        pendingHighSurrogate = 0; edit(() -> model.insert(codePoint));
                    }
                    return true;
                }
                pendingHighSurrogate = 0;
                edit(() -> model.insert(String.valueOf(character))); return true;
            }
        });
    }
    public String getText() { return model.getText(); }
    /** Text selection gestures should win over a desktop pane drag; mobile long-press handles also keep ownership. */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (isDisabled() || button != Input.Buttons.LEFT) return false;
        if (selectionHandle != 0 || longPressSelection) return true;
        // A one-line editor owns horizontal selection drags; vertical drags
        // remain available to an enclosing touch-scroll layout.
        if (Math.abs(deltaX) <= Math.abs(deltaY)) return false;
        if (!isTouchPlatform()) return true;
        float dx = framePointerX == 0 ? deltaX : framePointerX;
        return activePointer != -1 && (dx < 0 ? scroll < maxScroll() : dx > 0 && scroll > 0);
    }
    @Override public void getUnconsumedPointerGestureDelta(float localX, float localY, int button,
                                                          float deltaX, float deltaY, Vector2 out) {
        out.set(deltaX - consumedPointerX, deltaY); consumedPointerX = 0;
    }
    public String text() { return getText(); }
    public void setText(String value) {
        if (getText().equals(value == null ? "" : value)) return;
        TextEditModel.Snapshot previous = model.checkpoint();
        String oldText = getText(); model.setText(value); scroll = 0;
        if (inputFilter != null && !inputFilter.test(getText())) {
            model.restore(previous);
            return;
        }
        if (!oldText.equals(getText())) notifyChange(previous);
        composingStart = composingEnd = -1;
        ensureCaretVisible();
    }
    public UiTextField text(String value) { setText(value); return this; }
    public UiTextField placeholder(String value) { placeholder = value == null ? "" : value; return this; }
    public UiTextField icon(UiIcon value) { icon = value; ensureCaretVisible(); invalidateHierarchy(); return this; }
    /** Reserves a right-side inset for an embedded accessory such as numeric steppers. */
    public UiTextField trailingInset(float value) {
        trailingInset = Math.max(0, value);
        ensureCaretVisible();
        return this;
    }
    public float getTrailingInset() { return trailingInset; }
    /** Centers short values while preserving caret and selection behavior as text grows. */
    public UiTextField centeredText(boolean centered) { centeredText = centered; ensureCaretVisible(); ui.requestRendering(); return this; }
    /** Reserves a left-side inset for an embedded accessory such as a numeric stepper. */
    public UiTextField leadingInset(float value) {
        leadingInset = Math.max(0, value);
        ensureCaretVisible();
        return this;
    }
    public float getLeadingInset() { return leadingInset; }
    /** Allows a composite field to draw one shared surface around this editor. */
    public UiTextField drawChrome(boolean visible) { chromeVisible = visible; ui.requestRendering(); return this; }
    public boolean isChromeVisible() { return chromeVisible; }
    public UiTextField password(boolean value) {
        if (password == value) return this;
        password = value;
        if (!password && keyboardType == Input.OnscreenKeyboardType.Password) keyboardType = Input.OnscreenKeyboardType.Default;
        touchSelection.hideToolbar();
        ensureCaretVisible(); refreshNativeConfiguration(); return this;
    }
    public boolean isPassword() { return password; }
    /** Reveals glyphs without enabling copying, correction, extraction or magnification. */
    public UiTextField passwordVisible(boolean value) {
        if (passwordVisible == value) return this;
        passwordVisible = value;
        ensureCaretVisible(); refreshNativeConfiguration(); return this;
    }
    public boolean isPasswordVisible() { return passwordVisible; }
    public UiTextField keyboardType(Input.OnscreenKeyboardType value) {
        keyboardType = value == null ? Input.OnscreenKeyboardType.Default : value;
        if (keyboardType == Input.OnscreenKeyboardType.Password && !password) password(true);
        refreshNativeConfiguration(); return this;
    }
    public Input.OnscreenKeyboardType getKeyboardType() { return keyboardType; }
    public UiTextField autocorrect(boolean value) { autocorrect = value; refreshNativeConfiguration(); return this; }
    public boolean isAutocorrectEnabled() { return autocorrect && !password; }
    public int getComposingStart() { return composingStart; }
    public int getComposingEnd() { return composingEnd; }
    private void refreshNativeConfiguration() {
        UiTextInputAdapter adapter = ui.textInputAdapter();
        if (nativeSession && adapter != null) adapter.updateConfiguration(this);
        ui.requestRendering();
    }
    public UiTextField readOnly(boolean value) { if (value && !readOnly) cancelNativeInput(); readOnly = value; ui.requestRendering(); return this; }
    public boolean isReadOnly() { return readOnly; }
    public UiTextField interactionMode(InteractionMode value) {
        interactionMode = value == null ? InteractionMode.AUTO : value;
        resetPointerGesture(); ui.requestRendering(); return this;
    }
    public InteractionMode getInteractionMode() { return interactionMode; }
    @Override public Cursor.SystemCursor getCursor() { return isDisabled() ? Cursor.SystemCursor.Arrow : Cursor.SystemCursor.Ibeam; }
    public UiTextField error(boolean value) { error = value; return this; }
    public boolean hasError() { return error; }
    public UiTextField maxLength(int length) { model.setMaxLength(length); ensureCaretVisible(); refreshNativeConfiguration(); return this; }
    public UiTextField onChange(Consumer<String> listener) { change = listener; return this; }
    public UiTextField onSubmit(Runnable listener) { submit = listener; return this; }
    /** Adds a right-click or touch-and-hold context-menu callback in stage coordinates. */
    public UiTextField onContextMenu(BiConsumer<Vector2, Integer> listener) { contextMenu = listener; return this; }
    /** Restricts keyboard, paste and native IME edits to values accepted by the predicate. */
    public UiTextField inputFilter(Predicate<String> listener) { inputFilter = listener; return this; }
    private void showDefaultContextMenu(Vector2 point) {
        showDefaultContextMenu(point, false);
    }
    private void showDefaultContextMenu(Vector2 point, boolean keyboardOpened) {
        if (getStage() == null || ui.stage() == null) return;
        String clipboard = Gdx.app == null ? null : Gdx.app.getClipboard().getContents();
        inputMenu = ui.overlays().contextMenu(point.x, point.y, keyboardOpened,
            UiOverlays.MenuItem.action(ui.tr("input.cut"), this::cutSelection)
                .disabled(readOnly || password || !model.hasSelection()),
            UiOverlays.MenuItem.action(ui.tr("input.copy"), this::copySelection)
                .disabled(password || !model.hasSelection()),
            UiOverlays.MenuItem.action(ui.tr("input.paste"), this::pasteFromClipboard)
                .disabled(readOnly || clipboard == null || clipboard.isEmpty()),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.action(ui.tr("input.selectAll"), this::selectAll));
    }
    public void selectAll() { model.selectAll(); ensureCaretVisible(); }
    public boolean hasSelection() { return model.hasSelection(); }
    public String selectedText() { return model.selectedText(); }
    public int getCaretPosition() { return model.getCaret(); }
    public void setCaretPosition(int position, boolean extendSelection) {
        model.setCaret(position, extendSelection);
        ensureCaretVisible();
    }
    public void setSelection(int start, int end) { model.setSelection(start, end); ensureCaretVisible(); }
    public void selectWordAt(int index) { model.selectWordAt(index); ensureCaretVisible(); }
    public void copySelection() {
        if (!password && model.hasSelection() && Gdx.app != null)
            Gdx.app.getClipboard().setContents(model.selectedText());
    }
    public void cutSelection() {
        if (isDisabled() || readOnly || password || !model.hasSelection() || Gdx.app == null) return;
        Gdx.app.getClipboard().setContents(model.selectedText());
        edit(() -> model.insert(""));
    }
    public void pasteFromClipboard() {
        if (isDisabled() || readOnly || Gdx.app == null) return;
        String contents = Gdx.app.getClipboard().getContents();
        if (contents != null && !contents.isEmpty()) edit(() -> model.insert(contents));
    }
    public TextEditModel model() { return model; }
    private boolean shift() { return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT); }
    private boolean command() {
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
            || Gdx.input.isKeyPressed(Input.Keys.SYM);
    }
    private boolean handleKey(int key) {
        if (isDisabled()) return false;
        if (key == Input.Keys.ESCAPE && touchSelection.isToolbarVisible()) { touchSelection.hideToolbar(); return true; }
        touchSelection.hideInsertion();
        boolean command = command(), select = shift();
        blinkTime = 0;
        if (key == Input.Keys.MENU || key == Input.Keys.F10 && select) {
            Rectangle caret = getCaretBounds();
            Vector2 point = new Vector2(caret.x, caret.y);
            if (contextMenu != null) contextMenu.accept(point, model.getCaret());
            else showDefaultContextMenu(point, true);
            return true;
        }
        if (command) {
            switch (key) {
                case Input.Keys.A: model.selectAll(); ensureCaretVisible(); return true;
                case Input.Keys.C: copySelection(); return true;
                case Input.Keys.X: cutSelection(); return true;
                case Input.Keys.V: pasteFromClipboard(); return true;
                case Input.Keys.Z: if (!readOnly) edit(() -> select ? model.redo() : model.undo()); return true;
                case Input.Keys.Y: if (!readOnly) edit(() -> model.redo()); return true;
                case Input.Keys.INSERT: copySelection(); return true;
                default: break;
            }
        }
        switch (key) {
            case Input.Keys.INSERT:
                if (select) pasteFromClipboard();
                return true;
            case Input.Keys.LEFT: model.move(-1, command, select); ensureCaretVisible(); return true;
            case Input.Keys.RIGHT: model.move(1, command, select); ensureCaretVisible(); return true;
            case Input.Keys.HOME: model.home(select); ensureCaretVisible(); return true;
            case Input.Keys.END: model.end(select); ensureCaretVisible(); return true;
            case Input.Keys.BACKSPACE: if (!readOnly) edit(() -> model.deleteBackward(command)); return true;
            case Input.Keys.FORWARD_DEL:
                if (!readOnly) {
                    if (select) cutSelection();
                    else edit(() -> model.deleteForward(command));
                }
                return true;
            case Input.Keys.ENTER: if (submit != null) submit.run(); return true;
            case Input.Keys.ESCAPE: cancelNativeInput(); if (getStage() != null) getStage().setKeyboardFocus(null); return true;
            default: return false;
        }
    }
    private void notifyChange(TextEditModel.Snapshot previous) {
        try {
            if (!WidgetSupport.changed(this)) model.restore(previous);
            else if (change != null) change.accept(getText());
        } catch (RuntimeException | Error failure) {
            model.restore(previous);
            ensureCaretVisible(); ui.requestRendering();
            throw failure;
        }
        ui.requestRendering();
    }
    private void edit(BooleanSupplier action) {
        touchSelection.hideInsertion();
        composingStart = composingEnd = -1;
        TextEditModel.Snapshot previous = model.checkpoint();
        if (action.getAsBoolean()) {
            if (inputFilter != null && !inputFilter.test(model.getText())) model.restore(previous);
            else notifyChange(previous);
        }
        ensureCaretVisible(); blinkTime = 0;
    }
    private float leftPadding() { return (icon == null ? 12 : 36) + leadingInset; }
    private float rightPadding() { return 12 + trailingInset; }
    private String displayText() {
        ensureMeasuredText();
        return measuredDisplay;
    }
    private void ensureMeasuredText() {
        String text = getText();
        long fontGeneration = ui.fonts().textGeneration(text);
        boolean masked = password && !passwordVisible;
        if (text.equals(measuredText) && masked == measuredPassword && fontGeneration == measuredFontGeneration) return;
        measuredText = text; measuredPassword = masked; measuredFontGeneration = fontGeneration;
        int[] boundaries = UiTextBoundary.boundaries(text);
        int count = Math.max(0, boundaries.length - 1);
        int[] displayIndices;
        if (masked) {
            StringBuilder maskText = new StringBuilder(count);
            for (int i = 0; i < count; i++) maskText.append('*');
            measuredDisplay = maskText.toString();
            // Hit testing and caret/selection APIs use UTF-16 document offsets,
            // while the masked drawing string contains one ASCII star per
            // grapheme. Keep those coordinate spaces separate: for example,
            // a single emoji occupies two document offsets but one mask glyph.
            measuredIndices = boundaries;
            displayIndices = new int[count + 1];
            for (int i = 0; i <= count; i++) displayIndices[i] = i;
        } else {
            measuredDisplay = text;
            measuredIndices = boundaries;
            displayIndices = measuredIndices;
        }
        // Measure the same continuous font runs used to draw the line. This
        // preserves kerning across graphemes instead of accumulating slightly
        // different per-character widths that make the caret drift.
        measuredAdvances = ui.fonts().caretAdvances(measuredDisplay, displayIndices, fontSize);
    }
    private float offsetAt(int index) {
        ensureMeasuredText();
        int low = 0, high = measuredIndices.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (measuredIndices[middle] <= index) low = middle; else high = middle - 1;
        }
        return measuredAdvances[low];
    }
    private int indexAt(float x) {
        float target = MathUtils.clamp(x, leftPadding(), Math.max(leftPadding(), getWidth() - rightPadding())) - textStartOffset() + scroll;
        ensureMeasuredText();
        return nearestCaretIndex(target, measuredIndices, measuredAdvances);
    }

    static int nearestCaretIndex(float target, int[] codePointOffsets, float[] advances) {
        if (codePointOffsets == null || advances == null || codePointOffsets.length == 0
            || codePointOffsets.length != advances.length) return 0;
        for (int i = 0; i < codePointOffsets.length - 1; i++) {
            float midpoint = (advances[i] + advances[i + 1]) * .5f;
            if (target < midpoint) return codePointOffsets[i];
            if (Math.abs(target - midpoint) < .0001f) {
                // Keep a tie on the preceding boundary when the next visible
                // grapheme is a normal one-unit boundary. For a surrogate
                // span, retain the historic forward tie-break so a tap never
                // lands inside the pair.
                return codePointOffsets[i + 1] - codePointOffsets[i] == 1
                    ? codePointOffsets[i] : codePointOffsets[i + 1];
            }
        }
        return codePointOffsets[codePointOffsets.length - 1];
    }
    private void ensureCaretVisible() {
        float width = Math.max(1, getWidth() - leftPadding() - rightPadding());
        float caret = offsetAt(model.getCaret());
        if (caret - scroll > width - 2) scroll = caret - width + 2;
        if (caret - scroll < 0) scroll = caret;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, offsetAt(getText().length()) - width + 2)));
        if (ui.stage() != null && getStage() == ui.stage() && isFocused()) ui.stage().ensureFocusedControlVisible();
        syncNativeCaret();
        ui.requestRendering();
    }
    private float textStartOffset() {
        float available = Math.max(0, getWidth() - leftPadding() - rightPadding());
        float textWidth = offsetAt(getText().length());
        return leftPadding() + (centeredText ? Math.max(0, (available - textWidth) * .5f) : 0);
    }
    @Override protected void sizeChanged() {
        super.sizeChanged();
        // Layouts can resize a field while it is hidden. Clamp its retained
        // horizontal scroll before it is shown again so the text cannot be
        // left entirely outside the new viewport.
        ensureCaretVisible();
    }
    @Override public Rectangle getCaretBounds() {
        float caretHeight = Math.min(Math.max(0, getHeight() - 4), 18 * ui.fonts().getScaleMultiplier());
        Vector2 lower = localToStageCoordinates(new Vector2(textStartOffset() - scroll + offsetAt(model.getCaret()), (getHeight() - caretHeight) / 2));
        Vector2 upper = localToStageCoordinates(new Vector2(textStartOffset() - scroll + offsetAt(model.getCaret()) + 1, (getHeight() + caretHeight) / 2));
        return new Rectangle(Math.min(lower.x, upper.x), Math.min(lower.y, upper.y), Math.max(1, Math.abs(upper.x - lower.x)), Math.max(1, Math.abs(upper.y - lower.y)));
    }
    private void syncNativeCaret() {
        UiTextInputAdapter adapter = ui.textInputAdapter();
        if ((nativeSession || isFocused()) && adapter != null) adapter.updateCaret(this, getCaretBounds());
    }
    /** Opens the backend's text dialog. This is also a practical desktop IME fallback. */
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
                @Override public Object getOwner() { return UiTextField.this; }
                @Override public Rectangle getCaretBounds() { return UiTextField.this.getCaretBounds(); }
                @Override public String getText() { return model.getText(); }
                @Override public int getSelectionStart() { return model.getSelectionStart(); }
                @Override public int getSelectionEnd() { return model.getSelectionEnd(); }
                @Override public int getCaretPosition() { return model.getCaret(); }
                @Override public int getSelectionAnchor() { return model.getAnchor(); }
                @Override public void update(String text, int selectionStart, int selectionEnd) {
                    if (!acceptsNativeSession(sessionGeneration)) return;
                    composingStart = composingEnd = -1;
                    TextEditModel.Snapshot before = model.checkpoint();
                    boolean changed = model.replaceExternal(text, selectionStart, selectionEnd);
                    if (changed && inputFilter != null && !inputFilter.test(model.getText())) {
                        model.restore(before);
                        changed = false;
                    }
                    if (changed) notifyChange(before); else ui.requestRendering();
                    ensureCaretVisible(); blinkTime = 0;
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
                    if (adapter.isOpenFor(UiTextField.this)) adapter.close(false);
                    if (submit != null) submit.run();
                }
                @Override public void closed() {
                    if (nativeSessionGeneration == sessionGeneration) {
                        nativeSession = false; nativeSessionGeneration++; nativeSessionStage = null; nativeSessionAdapter = null;
                        composingStart = composingEnd = -1;
                    }
                }
                @Override public void cancel() { if (acceptsNativeSession(sessionGeneration)) cancelNativeInput(); }
                @Override public boolean isMultiline() { return false; }
                @Override public boolean isPassword() { return password; }
                @Override public boolean isPasswordVisible() { return passwordVisible; }
                @Override public Input.OnscreenKeyboardType getKeyboardType() { return UiTextField.this.getKeyboardType(); }
                @Override public boolean isAutocorrectEnabled() { return UiTextField.this.isAutocorrectEnabled(); }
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
            finally { ensureCaretVisible(); }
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
        activePointer = -1; selectionHandle = 0; dragByWord = longPressSelection = false;
        longPressTriggered = true; pendingHighSurrogate = 0;
        touchScrollGesture = handleMoved = false;
        consumedPointerX = framePointerX = 0;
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
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void activated() {
        if (longPressTriggered || Gdx.app == null) return;
        Application.ApplicationType type = Gdx.app.getType();
        if (type == Application.ApplicationType.Android || type == Application.ApplicationType.iOS) requestNativeInput();
    }
    @Override public float getPrefWidth() { return 220; }
    @Override public float getPrefHeight() { return Math.max(36, fontSize * ui.fonts().getScaleMultiplier() + 18); }
    @Override public void act(float delta) {
        if (nativeSession && !nativeInputTargetAvailable()) cancelNativeInput();
        super.act(delta);
        if (!ascendantsVisible()) return;
        if (activePointer != -1) reprojectPointer();
        if (isTouchPlatform() && activePointer != -1 && !longPressTriggered && TimeUtils.millis() - pointerDownAt >= 500) {
            int hit = indexAt(pointerX);
            if (!pointerDownInsideSelection) model.selectWordAt(hit);
            dragWordStart = model.getSelectionStart(); dragWordEnd = model.getSelectionEnd();
            longPressTriggered = true; longPressSelection = true; blinkTime = 0;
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

    private boolean selectionVisible() {
        return model.hasSelection() && (isFocused()
            || ui.stage() != null && ui.overlays().hasContextMenuFrom(this));
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float x = getX(), y = getY(), height = getHeight();
        if (chromeVisible) {
            ui.renderer().roundRect(batch, x, y, getWidth(), height, 7,
                readOnly ? ui.theme().surfaceAlt : interactionColor(ui.theme().control, ui.theme().hover, ui.theme().surfaceAlt), alpha);
            ui.renderer().border(batch, x, y, getWidth(), height, 7, 1,
                error ? ui.theme().danger : interactionColor(ui.theme().border, ui.theme().muted, ui.theme().accent), alpha);
        }
        if (icon != null) ui.renderer().icon(batch, icon, x + 12, y + (height - 15) / 2, 15, ui.theme().muted, alpha);
        batch.flush();
        if (clipBegin(x + leftPadding(), y + 2, Math.max(0, getWidth() - leftPadding() - rightPadding()), Math.max(0, height - 4))) {
            float baselineTop = ui.fonts().centeredBaseline(y, height, fontSize);
            float textX = x + textStartOffset() - scroll;
            // Keep the selection visible while the context menu owns keyboard
            // focus. The menu restores the field's focus when it closes.
            if (selectionVisible()) {
                float selectionX = textX + offsetAt(model.getSelectionStart());
                float selectionWidth = offsetAt(model.getSelectionEnd()) - offsetAt(model.getSelectionStart());
                float selectionHeight = Math.min(Math.max(0, height - 4), 20 * ui.fonts().getScaleMultiplier());
                ui.renderer().rect(batch, selectionX, y + (height - selectionHeight) / 2, selectionWidth, selectionHeight, ui.theme().accent, alpha * .18f);
            }
            if (getText().isEmpty()) ui.fonts().draw(batch, placeholder, x + leftPadding(), baselineTop, fontSize, ui.theme().subtle, alpha);
            else ui.fonts().draw(batch, displayText(), textX, baselineTop, fontSize, ui.theme().text, alpha);
            if (!password && composingStart >= 0 && composingEnd > composingStart) {
                float underlineY = y + (height - Math.min(height - 4, 18 * ui.fonts().getScaleMultiplier())) * .5f - 1;
                ui.renderer().rect(batch, textX + offsetAt(composingStart), underlineY,
                    Math.max(1, offsetAt(composingEnd) - offsetAt(composingStart)), 1, ui.theme().accent, alpha);
            }
            if (isFocused() && !readOnly && !model.hasSelection() && (selectionHandle != 0 || ui.isReducedMotion() || blinkTime % 1.05f < .58f)) {
                float caretHeight = Math.min(Math.max(0, height - 4), 18 * ui.fonts().getScaleMultiplier());
                ui.renderer().rect(batch, textX + offsetAt(model.getCaret()), y + (height - caretHeight) / 2, 1, caretHeight, ui.theme().accent, alpha);
            }
            batch.flush(); clipEnd();
        }
        if (chromeVisible) drawFocus(batch, alpha, 7);
    }

    private int handleAt(float x, float y) {
        return touchSelection == null ? 0 : touchSelection.handleAt(x, y);
    }

    private boolean selectionEndpointVisible(int index) {
        float x = textStartOffset() - scroll + offsetAt(index);
        float markerHeight = Math.min(Math.max(0, getHeight() - 4), 18 * ui.fonts().getScaleMultiplier());
        return textEndpointVisible(x, (getHeight() - markerHeight) * .5f, markerHeight,
            leftPadding(), getWidth() - rightPadding(), 2, getHeight() - 2);
    }

    /** Test the text endpoint rather than its knob, which may extend beyond a visible edge. */
    static boolean textEndpointVisible(float x, float markerY, float markerHeight,
                                       float left, float right, float bottom, float top) {
        return right >= left && top > bottom && markerHeight > 0 && x >= left && x <= right
            && markerY < top && markerY + markerHeight > bottom;
    }

    /** Pure geometry used by both pointer routing and no-GL regression tests. */
    static int selectionHandleAt(float x, float y, float startX, float startY,
                                 float endX, float endY, float radius) {
        return selectionHandleAt(x, y, startX, startY, endX, endY, radius, true, true);
    }
    static int selectionHandleAt(float x, float y, float startX, float startY,
                                 float endX, float endY, float radius, boolean startVisible, boolean endVisible) {
        float startDx = x - startX, startDy = y - startY;
        float endDx = x - endX, endDy = y - endY;
        float startDistance = startDx * startDx + startDy * startDy;
        float endDistance = endDx * endDx + endDy * endDy;
        float limit = Math.max(0, radius) * Math.max(0, radius);
        boolean startHit = startVisible && startDistance <= limit;
        boolean endHit = endVisible && endDistance <= limit;
        if (startHit && endHit) return startDistance <= endDistance ? 1 : 2;
        return startHit ? 1 : endHit ? 2 : 0;
    }

    /** Keeps the dragged endpoint attached to its finger after it crosses the fixed end. */
    static int handleSideAfterDrag(boolean movingStart, int movingIndex, int fixedIndex) {
        return movingStart ? (movingIndex <= fixedIndex ? 1 : 2)
            : (movingIndex >= fixedIndex ? 2 : 1);
    }

    private boolean isTouchPlatform() {
        if (interactionMode != InteractionMode.AUTO) return interactionMode == InteractionMode.TOUCH;
        if (Gdx.app == null) return false;
        Application.ApplicationType type = Gdx.app.getType();
        return type == Application.ApplicationType.Android || type == Application.ApplicationType.iOS;
    }

    private void touchMarker(int index, Rectangle out) {
        float height = Math.min(Math.max(0, getHeight() - 4), 18 * ui.fonts().getScaleMultiplier());
        out.set(textStartOffset() - scroll + offsetAt(index), (getHeight() - height) * .5f, 1, height);
    }
    private void rememberPointer(float x, float y, boolean down) {
        localToStageCoordinates(gesturePoint.set(x, y)); pointerStageX = gesturePoint.x; pointerStageY = gesturePoint.y;
        if (down) { pointerDownStageX = pointerStageX; pointerDownStageY = pointerStageY; }
    }
    private void reprojectPointer() {
        stageToLocalCoordinates(gesturePoint.set(pointerDownStageX, pointerDownStageY)); pointerDownX = gesturePoint.x; pointerDownY = gesturePoint.y;
        stageToLocalCoordinates(gesturePoint.set(pointerStageX, pointerStageY)); pointerX = gesturePoint.x; pointerY = gesturePoint.y;
    }
    private boolean selectionContains(float x, float y) {
        if (!model.hasSelection()) return false;
        float left = textStartOffset() - scroll + offsetAt(model.getSelectionStart());
        float right = textStartOffset() - scroll + offsetAt(model.getSelectionEnd());
        float height = Math.min(Math.max(0, getHeight() - 4), 20 * ui.fonts().getScaleMultiplier());
        // indexAt intentionally clamps in padding and after the last glyph.
        // Those points are not part of the rendered selection.
        return x >= Math.max(leftPadding(), left) && x < Math.min(getWidth() - rightPadding(), right)
            && y >= (getHeight() - height) * .5f && y <= (getHeight() + height) * .5f;
    }
    private boolean beginTouchHandle(int handle, float x, float y, int pointer) {
        if (isDisabled() || activePointer != -1) return false;
        selectionHandle = handle; movingSelectionStart = handle == UiTouchSelection.START;
        fixedHandleEndpoint = movingSelectionStart ? model.getSelectionEnd() : model.getSelectionStart();
        int moving = handle == UiTouchSelection.INSERTION ? model.getCaret()
            : movingSelectionStart ? model.getSelectionStart() : model.getSelectionEnd();
        handleOffsetX = textStartOffset() - scroll + offsetAt(moving) - x;
        activePointer = pointer; pointerX = pointerDownX = x; pointerY = pointerDownY = y;
        rememberPointer(x, y, true);
        pointerDownAt = TimeUtils.millis(); longPressTriggered = longPressSelection = true;
        dragByWord = touchScrollGesture = handleMoved = false;
        touchSelection.begin(handle); return true;
    }
    private void dragTouchHandle(float x, float y) {
        reprojectPointer();
        pointerX = x; pointerY = y;
        rememberPointer(x, y, false);
        handleMoved |= Math.abs(x - pointerDownX) > 3 || Math.abs(y - pointerDownY) > 3;
        int hit = indexAt(x + handleOffsetX);
        if (selectionHandle == UiTouchSelection.INSERTION) model.setCaret(hit, false);
        else {
            hit = UiTouchSelection.nonEmptyEndpoint(getText(), hit, fixedHandleEndpoint, selectionHandle);
            model.setSelection(fixedHandleEndpoint, hit);
            selectionHandle = handleSideAfterDrag(movingSelectionStart, hit, fixedHandleEndpoint);
            touchSelection.movingHandle(selectionHandle);
        }
        blinkTime = 0; syncNativeCaret(); ui.requestRendering();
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
            // Delay collapsing until release, so a hold can still preserve
            // the existing range and a pan does not turn into a caret move.
            model.setCaret(pointerDownCaret, false); ensureCaretVisible(); blinkTime = 0;
        }
        if (!cancelled && menu && handleMoved) ensureCaretVisible();
        activePointer = -1; selectionHandle = 0; dragByWord = longPressSelection = touchScrollGesture = handleMoved = false;
        pointerDownInsideSelection = false;
        consumedPointerX = framePointerX = 0;
        if (cancelled) longPressTriggered = true;
        if (tap && !model.hasSelection()) touchSelection.showInsertion();
        touchSelection.finish(cancelled, menu && contextMenu == null);
        if (!cancelled && menu && contextMenu != null)
            contextMenu.accept(localToStageCoordinates(new Vector2(pointerX, pointerY)), model.getCaret());
    }
    private float maxScroll() { return Math.max(0, offsetAt(getText().length()) - Math.max(1, getWidth() - leftPadding() - rightPadding()) + 2); }
    private void advanceTouchSelection(float delta) {
        float x = pointerX + (selectionHandle == 0 ? 0 : handleOffsetX);
        float velocity = UiTouchSelection.edgeVelocity(x, leftPadding(), getWidth() - rightPadding(), 14, 340);
        float previous = scroll;
        scroll = MathUtils.clamp(scroll + velocity * Math.max(0, Math.min(delta, .1f)), 0, maxScroll());
        if (previous == scroll) return;
        if (selectionHandle != 0) dragTouchHandle(pointerX, pointerY); else extendLongPress(indexAt(pointerX));
        syncNativeCaret(); ui.requestRendering();
    }
    private UiTouchSelection.Action[] touchActions() {
        java.util.List<UiTouchSelection.Action> actions = new java.util.ArrayList<UiTouchSelection.Action>();
        if (model.hasSelection() && !password) {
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
        float origin = x + width * .5f - offsetAt(model.getCaret()) * zoom;
        if (model.hasSelection()) ui.renderer().rect(batch, origin + offsetAt(model.getSelectionStart()) * zoom,
            y + 8, (offsetAt(model.getSelectionEnd()) - offsetAt(model.getSelectionStart())) * zoom, height - 16, ui.theme().accent, alpha * .18f);
        ui.fonts().draw(batch, displayText(), origin, ui.fonts().centeredBaseline(y, height, fontSize * zoom), fontSize * zoom, ui.theme().text, alpha);
        ui.renderer().rect(batch, x + width * .5f, y + 8, 1.5f, height - 16, ui.theme().accent, alpha);
    }
}
