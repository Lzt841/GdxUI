package com.lzt841.gdxui.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.editor.CodeBracketAutoEditStrategy;
import com.lzt841.editor.CodeEditor;
import com.lzt841.editor.CodeEditorInputInterceptor;
import com.lzt841.editor.highlight.BuiltinCodeHighlighters;
import com.lzt841.editor.input.CodeEditorInteractionMode;
import com.lzt841.editor.structure.BraceCodeStructureProvider;
import com.lzt841.editor.structure.PythonIndentCodeStructureProvider;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextField;

/**
 * A themed host for the real gdx-code-editor widget, with a file bar, status bar
 * and keyboard-accessible find/replace. The document and all editing features
 * are supplied by the upstream editor, accessible through {@link #getEditor()}.
 * Dispose the host before disposing its UiContext.
 */
public class UiCodeEditor extends WidgetGroup implements UiKeyboardCapture, UiScrollTarget, UiCursorTarget, UiGestureTarget, Disposable {
    public enum Language { JAVA, KOTLIN, JAVASCRIPT, PYTHON, JSON, XML, TEXT }

    private static final float HEADER_HEIGHT = 46;
    private static final float FOOTER_HEIGHT = 29;
    private static final float FIND_HEIGHT = 87;
    private final UiContext ui;
    private final BitmapFont font;
    private final CodeEditor editor;
    private final UiCodeEditorTouchSelection touchSelection;
    private final UiButton undo, redo, find, wrap, closeFind, previous, next, replace, replaceAll;
    private final UiButton caseSensitive, wholeWord, regex;
    private final UiTextField searchField, replaceField;
    private CodeEditor.CodeEditorStyle style;
    private UiTheme appliedTheme;
    private Language language = Language.JAVA;
    private String fileName = "Workspace.java";
    private boolean findVisible;
    private boolean disabled;
    private boolean disposed;
    private boolean hierarchyInteractive = true;
    private int editorGesturePointer = -1;
    private int editorGestureSecondaryPointer = -1;
    private boolean editorGesturePinching;
    private boolean editorGestureRemainderAvailable;
    private float editorGestureLastX, editorGestureLastY;
    private float editorGestureLastScrollX, editorGestureLastScrollY;
    private float editorGestureRemainderX, editorGestureRemainderY;
    private Runnable saveAction;
    private final EditorChromeText chromeText = new EditorChromeText();
    private final Vector2 nativeCaret = new Vector2();
    private final Rectangle nativeCaretBounds = new Rectangle();
    private final EditorChromeText.Measure titleMeasure;

    public UiCodeEditor(final UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("ui cannot be null");
        this.ui = ui;
        titleMeasure = text -> ui.fonts().mediumWidth(this, text, 12);
        font = ui.fonts().createMono(13f);
        style = createStyle();
        appliedTheme = ui.theme();
        editor = new ClippedCodeEditor(style);
        editor.setLineNumbersFixed(true);
        editor.setLineNumbersVisible(true);
        editor.setWrapEnabled(false);
        editor.setOverscrollEnabled(false);
        editor.setAutoEditStrategy(new CodeBracketAutoEditStrategy());
        editor.setMessageText("Start writing here...");
        setLanguage(Language.JAVA);
        addActor(editor);
        editor.setTransientCaretHandleEnabled(false);
        editor.setMagnifierEnabled(false);
        touchSelection = new UiCodeEditorTouchSelection(ui, this, editor);
        // Observe the editor after its own listener has applied each drag. This
        // lets the parent pane receive only movement left over at an editor edge.
        editor.addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!interactionEnabled() || !isTouchInteractionEnabled() || button != Input.Buttons.LEFT) return false;
                if (editorGesturePointer == -1) {
                    editorGesturePointer = pointer;
                    editorGestureLastX = x;
                    editorGestureLastY = y;
                    editorGestureLastScrollX = editor.getScrollX();
                    editorGestureLastScrollY = editor.getScrollY();
                    editorGestureRemainderAvailable = false;
                } else if (pointer != editorGesturePointer && editorGestureSecondaryPointer == -1) {
                    editorGestureSecondaryPointer = pointer;
                    editorGesturePinching = true;
                }
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != editorGesturePointer) return;
                float pointerDx = x - editorGestureLastX;
                float pointerDy = y - editorGestureLastY;
                float scrollDx = editor.getScrollX() - editorGestureLastScrollX;
                float scrollDy = editor.getScrollY() - editorGestureLastScrollY;
                if (editor.isTouchScrollDragging() && !editorGesturePinching) {
                    // The editor scrolls opposite the pointer horizontally and
                    // with it vertically. Clamp consumed motion to the current
                    // frame so unrelated caret/layout changes cannot leak out.
                    editorGestureRemainderX = horizontalScrollRemainder(pointerDx,
                        editorGestureLastScrollX, editor.getScrollX());
                    editorGestureRemainderY = verticalScrollRemainder(pointerDy,
                        editorGestureLastScrollY, editor.getScrollY());
                } else {
                    editorGestureRemainderX = pointerDx;
                    editorGestureRemainderY = pointerDy;
                }
                editorGestureRemainderAvailable = true;
                editorGestureLastX = x;
                editorGestureLastY = y;
                editorGestureLastScrollX = editor.getScrollX();
                editorGestureLastScrollY = editor.getScrollY();
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer == editorGestureSecondaryPointer) {
                    editorGestureSecondaryPointer = -1;
                    editorGesturePinching = false;
                    editorGestureLastScrollX = editor.getScrollX();
                    editorGestureLastScrollY = editor.getScrollY();
                    return;
                }
                if (pointer == editorGesturePointer) {
                    editorGesturePointer = -1;
                    editorGestureSecondaryPointer = -1;
                    editorGesturePinching = false;
                    editorGestureRemainderAvailable = false;
                }
            }
        });

        undo = button("Undo", UiIcon.CHEVRON_LEFT, new Runnable() {
            @Override public void run() { editor.undo(); focusEditor(); }
        });
        redo = button("Redo", UiIcon.CHEVRON_RIGHT, new Runnable() {
            @Override public void run() { editor.redo(); focusEditor(); }
        });
        find = button("", UiIcon.SEARCH, new Runnable() {
            @Override public void run() { showFind(); }
        });
        wrap = button("Wrap", null, new Runnable() {
            @Override public void run() { setWrapEnabled(!editor.isWrapEnabled()); focusEditor(); }
        });
        searchField = new UiTextField(ui, "Find in document").icon(UiIcon.SEARCH)
            .onChange(new java.util.function.Consumer<String>() {
                @Override public void accept(String value) { editor.setSearchText(value); }
            }).onSubmit(new Runnable() {
                @Override public void run() { findNext(); }
            });
        replaceField = new UiTextField(ui, "Replace with").onSubmit(new Runnable() {
            @Override public void run() { replaceCurrent(); }
        });
        addActor(searchField);
        addActor(replaceField);
        caseSensitive = button("Aa", null, new Runnable() {
            @Override public void run() {
                editor.setSearchCaseSensitive(!editor.isSearchCaseSensitive());
                syncSearchToggles();
            }
        });
        wholeWord = button("W", null, new Runnable() {
            @Override public void run() {
                editor.setSearchWholeWord(!editor.isSearchWholeWord());
                syncSearchToggles();
            }
        });
        regex = button(".*", null, new Runnable() {
            @Override public void run() {
                editor.setSearchRegexEnabled(!editor.isSearchRegexEnabled());
                syncSearchToggles();
            }
        });
        previous = button("", UiIcon.CHEVRON_LEFT, new Runnable() {
            @Override public void run() { editor.findPreviousSearchMatch(); }
        });
        next = button("", UiIcon.CHEVRON_RIGHT, new Runnable() {
            @Override public void run() { findNext(); }
        });
        closeFind = button("", UiIcon.CLOSE, new Runnable() {
            @Override public void run() { hideFind(); }
        });
        replace = button("Replace", null, new Runnable() {
            @Override public void run() { replaceCurrent(); }
        });
        replaceAll = button("All", null, new Runnable() {
            @Override public void run() { editor.replaceAllSearchMatches(replaceField.getText()); }
        });
        editor.addInputInterceptor(new CodeEditorInputInterceptor() {
            @Override public boolean onKeyDown(CodeEditor source, int keycode) {
                if (commandDown() && (keycode == Input.Keys.F || keycode == Input.Keys.H)) {
                    showFind();
                    return true;
                }
                if (!disabled && commandDown() && keycode == Input.Keys.S && saveAction != null) {
                    saveAction.run();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE && findVisible) {
                    hideFind();
                    return true;
                }
                return false;
            }
        });
        addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE && findVisible) {
                    hideFind(); event.stop(); return true;
                }
                return false;
            }
        });
        addCaptureListener(new InputListener() {
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (event.getTarget() != editor && !event.getTarget().isDescendantOf(editor)) return false;
                routeEditorWheel(amountX, amountY);
                event.stop();
                return true;
            }
        });
        updateFindVisibility();
        setSize(getPrefWidth(), getPrefHeight());
    }

    private static final class ClippedCodeEditor extends CodeEditor {
        ClippedCodeEditor(CodeEditorStyle style) { super(style); }

        @Override public void draw(Batch batch, float parentAlpha) {
            // The upstream editor expands its glyph scissors beyond its actor.
            // Keep rows, selection and caret inside this host's editing lane;
            // shared touch handles deliberately render in their Stage overlay.
            batch.flush();
            if (!clipBegin(getX(), getY(), getWidth(), getHeight())) return;
            try {
                super.draw(batch, parentAlpha);
            } finally {
                batch.flush();
                clipEnd();
            }
        }
    }

    private UiButton button(String text, UiIcon icon, Runnable callback) {
        UiButton button = new UiButton(ui, text, UiButton.Variant.GHOST).icon(icon).onClick(callback);
        addActor(button);
        return button;
    }

    private CodeEditor.CodeEditorStyle createStyle() {
        final UiTheme theme = ui.theme();
        CodeEditor.CodeEditorStyle result = CodeEditor.CodeEditorStyle.theme(font)
            .themeColor(theme.accent).backgroundColor(theme.surface)
            .gutterColor(theme.surfaceAlt).textColor(theme.text)
            .gutterTextColor(theme.subtle).scrollbarWidth(5).build();
        result.background = null;
        result.focusedBackground = null;
        result.disabledBackground = null;
        result.topBarHeight = 7;
        result.statusBarHeight = 0;
        result.rowPadding = 4;
        result.textBaselineOffset = codeTextBaselineOffset();
        result.textLeftPadding = 14;
        result.textRightPadding = 18;
        result.gutterMinWidth = 57;
        result.gutterLeftPadding = 12;
        result.gutterFoldIndicatorGap = 8;
        result.foldIndicatorSize = 10;
        result.foldIndicatorRightPadding = 7;
        result.scrollbarHitWidth = 14;
        result.scrollbarGap = 2;
        result.scrollbarMargin = 3;
        result.currentBlock = null;
        result.currentLine = fill(new Color(theme.accent).mul(1, 1, 1, theme.dark ? .07f : .045f));
        result.selection = fill(new Color(theme.accent).mul(1, 1, 1, .22f));
        // The host draws shared GdxUI touch chrome above nested scroll clips.
        // Upstream's bitmap handles/magnifier must not paint or intercept taps.
        result.selectionHandle = null;
        result.selectionHandleStart = null;
        result.selectionHandleEnd = null;
        result.selectionHandleCaret = null;
        result.gutterBackground = fill(theme.surfaceAlt);
        result.scrollbarTrack = null;
        result.scrollbarKnob = rounded(new Color(theme.muted).mul(1, 1, 1, .35f));
        result.keywordColor.set(theme.dark ? Color.valueOf("C4A1FF") : Color.valueOf("7D43C6"));
        result.typeColor.set(theme.dark ? Color.valueOf("75C9DB") : Color.valueOf("197687"));
        result.stringColor.set(theme.dark ? Color.valueOf("A8D090") : Color.valueOf("38833E"));
        result.commentColor.set(theme.subtle);
        result.numberColor.set(theme.dark ? Color.valueOf("E6B979") : Color.valueOf("AC6429"));
        result.annotationColor.set(theme.dark ? Color.valueOf("E8CB80") : Color.valueOf("99711A"));
        result.literalColor.set(result.keywordColor);
        return result;
    }

    private BaseDrawable fill(final Color color) {
        return new BaseDrawable() {
            @Override public void draw(Batch batch, float x, float y, float width, float height) {
                ui.renderer().rect(batch, x, y, width, height, color, batch.getColor().a);
            }
        };
    }

    static float codeTextBaselineOffset() { return -6f; }

    /**
     * The upstream cursor position is the lower edge of its visual row. Keep
     * the native IME rectangle on that row so candidate and composition UI do
     * not drift to the line below.
     */
    static Rectangle codeCaretBounds(Rectangle out, float x, float rowBottom, float lineHeight) {
        return out.set(x, rowBottom, 1, lineHeight);
    }

    private BaseDrawable rounded(final Color color) {
        return new BaseDrawable() {
            @Override public void draw(Batch batch, float x, float y, float width, float height) {
                ui.renderer().roundRect(batch, x, y, width, height, 3, color, batch.getColor().a);
            }
        };
    }

    /** Restyles the existing editor while keeping its document, caret and undo history. */
    public void refreshTheme() {
        if (disposed) return;
        CodeEditor.CodeEditorStyle previousStyle = style;
        style = createStyle();
        editor.setStyle(style);
        appliedTheme = ui.theme();
        previousStyle.disposeGeneratedResources();
        ui.requestRendering();
    }

    public CodeEditor getEditor() { return editor; }
    /** Header fitting work, excluding unchanged frames served by the retained text cache. */
    public long getTitleLayoutCount() { return chromeText.titleLayoutCount(); }
    /** Sets whether the upstream editor uses mouse-first or touch-first gestures. */
    public void setInteractionMode(CodeEditorInteractionMode mode) {
        if (touchSelection != null) touchSelection.cancel();
        editor.setInteractionMode(mode);
    }
    public CodeEditorInteractionMode getInteractionMode() { return editor.getInteractionMode(); }
    @Override public Actor getScrollTarget() { return editor; }
    /**
     * Keep code editing, text selection and the editor's own touch pan on the
     * editor surface. Touch panning yields at its scroll boundary to a parent
     * pane; mouse drags remain text selection gestures by desktop convention.
     */
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (!interactionEnabled()) return false;
        if (button != Input.Buttons.LEFT && button != -1) return false;
        boolean touch = button == -1 || isTouchInteractionEnabled();
        if (!touch || touchSelection.ownsPointer() || editorGesturePinching) return true;
        if (editor.isTouchScrollDragging()) return canEditorConsumeDrag(deltaX, deltaY);
        // On the first frame of a touch pan the editor has already processed
        // the same drag event before the enclosing pane arbitrates ownership.
        return canEditorConsumeDrag(deltaX, deltaY);
    }

    @Override public void getUnconsumedPointerGestureDelta(float localX, float localY, int button,
                                                            float deltaX, float deltaY, Vector2 out) {
        if (!interactionEnabled() || !isTouchInteractionEnabled() || !editorGestureRemainderAvailable) {
            out.set(deltaX, deltaY);
            return;
        }
        // The observer receives the exact same frame delta in editor-local
        // coordinates; its cached remainder accounts for the editor's clamped
        // scroll movement in that frame.
        out.set(editorGestureRemainderX, editorGestureRemainderY);
        editorGestureRemainderAvailable = false;
    }

    static float unconsumedPointerDelta(float pointerDelta, float consumedPointerDelta) {
        if (Float.isNaN(pointerDelta) || Float.isNaN(consumedPointerDelta)) return pointerDelta;
        float consumed = pointerDelta >= 0
            ? Math.max(0, Math.min(pointerDelta, consumedPointerDelta))
            : Math.min(0, Math.max(pointerDelta, consumedPointerDelta));
        return pointerDelta - consumed;
    }

    static float horizontalScrollRemainder(float pointerDelta, float scrollBefore, float scrollAfter) {
        // Horizontal text panning moves the document opposite the finger.
        return unconsumedPointerDelta(pointerDelta, scrollBefore - scrollAfter);
    }

    static float verticalScrollRemainder(float pointerDelta, float scrollBefore, float scrollAfter) {
        return unconsumedPointerDelta(pointerDelta, scrollAfter - scrollBefore);
    }

    private boolean canEditorConsumeDrag(float dx, float dy) {
        float horizontalMax = maxEditorScrollX();
        float verticalMax = maxEditorScrollY();
        if (Math.abs(dx) > Math.abs(dy) * 1.12f) {
            // CodeEditor maps a rightward finger drag to a lower scrollX.
            return dx > 0 ? editor.getScrollX() > .5f : editor.getScrollX() < horizontalMax - .5f;
        }
        if (Math.abs(dy) > Math.abs(dx) * 1.12f)
            return dy > 0 ? editor.getScrollY() < verticalMax - .5f : editor.getScrollY() > .5f;
        return false;
    }

    private float maxEditorScrollY() {
        CodeEditor.CodeEditorStyle current = editor.getStyle();
        float viewport = Math.max(1, editor.getHeight() - current.topBarHeight - current.statusBarHeight);
        return Math.max(0, editor.getContentHeightPixels() - viewport);
    }

    private float maxEditorScrollX() {
        CodeEditor.CodeEditorStyle current = editor.getStyle();
        float viewport = Math.max(1, editor.getWidth() - current.gutterMinWidth
            - current.textLeftPadding - current.textRightPadding);
        return Math.max(0, editor.getContentWidthPixels() - viewport);
    }

    private void routeEditorWheel(float amountX, float amountY) {
        if (!interactionEnabled()) {
            UiScrollPane.routeWheelRemainder(editor, amountX, amountY);
            return;
        }
        if (Gdx.input == null) return;
        boolean shift = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
            || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
        float horizontalAmount = Math.abs(amountX) > 0f ? amountX : (shift ? amountY : 0f);
        float verticalAmount = (!shift || Math.abs(amountX) > 0f) ? amountY : 0f;
        float step = editor.getLineHeight() * 3f;
        float oldX = editor.getScrollX(), oldY = editor.getScrollY();
        float rawX = oldX + horizontalAmount * step;
        float rawY = oldY + verticalAmount * step;
        float nextX = Math.max(0, Math.min(maxEditorScrollX(), rawX));
        float nextY = Math.max(0, Math.min(maxEditorScrollY(), rawY));
        editor.setScroll(nextX, nextY);
        float remainderX = step <= 0 ? 0 : (rawX - nextX) / step;
        float remainderY = step <= 0 ? 0 : (rawY - nextY) / step;
        float parentX = remainderX;
        float parentY = shift && Math.abs(amountX) == 0 ? 0 : remainderY;
        if (Math.abs(parentX) > .001f || Math.abs(parentY) > .001f)
            UiScrollPane.routeWheelRemainder(editor, parentX, parentY);
        ui.requestRendering();
    }

    static boolean isTouchInteractionEnabled(CodeEditorInteractionMode mode,
                                               com.badlogic.gdx.Application.ApplicationType type) {
        if (mode == CodeEditorInteractionMode.TOUCH) return true;
        if (mode == CodeEditorInteractionMode.MOUSE) return false;
        return type == com.badlogic.gdx.Application.ApplicationType.Android
            || type == com.badlogic.gdx.Application.ApplicationType.iOS;
    }
    boolean isTouchInteractionEnabled() {
        return isTouchInteractionEnabled(editor.getInteractionMode(), Gdx.app == null ? null : Gdx.app.getType());
    }
    @Override public Cursor.SystemCursor getCursor(Actor hovered) {
        return hovered == editor || hovered == searchField || hovered == replaceField
            ? Cursor.SystemCursor.Ibeam : Cursor.SystemCursor.Arrow;
    }
    /** Callback for the application's persistence action; markSaved after writing succeeds. */
    public UiCodeEditor onSave(Runnable action) { saveAction = action; return this; }
    public void setText(String value) { editor.setText(value == null ? "" : value); ui.requestRendering(); }
    public String getText() { return editor.getText(); }
    public UiCodeEditor text(String value) { setText(value); return this; }
    public String getFileName() { return fileName; }
    public void setFileName(String value) { fileName = value == null ? "Untitled" : value; }
    public Language getLanguage() { return language; }
    public void setLanguageJava() { setLanguage(Language.JAVA); }
    public void setLanguage(Language value) {
        language = value == null ? Language.TEXT : value;
        switch (language) {
            case JAVA: editor.setHighlighter(BuiltinCodeHighlighters.java()); break;
            case KOTLIN: editor.setHighlighter(BuiltinCodeHighlighters.kotlin()); break;
            case JAVASCRIPT: editor.setHighlighter(BuiltinCodeHighlighters.javascript()); break;
            case PYTHON: editor.setHighlighter(BuiltinCodeHighlighters.python()); break;
            case JSON: editor.setHighlighter(BuiltinCodeHighlighters.json()); break;
            case XML: editor.setHighlighter(BuiltinCodeHighlighters.xml()); break;
            default: editor.setHighlighter(BuiltinCodeHighlighters.plainText()); break;
        }
        editor.setStructureProvider(language == Language.PYTHON
            ? new PythonIndentCodeStructureProvider() : new BraceCodeStructureProvider());
    }

    public void setReadOnly(boolean value) { editor.setReadOnly(value); }
    public boolean isReadOnly() { return editor.isReadOnly(); }
    public void setSearchCaseSensitive(boolean value) { editor.setSearchCaseSensitive(value); syncSearchToggles(); }
    public boolean isSearchCaseSensitive() { return editor.isSearchCaseSensitive(); }
    public void setSearchWholeWord(boolean value) { editor.setSearchWholeWord(value); syncSearchToggles(); }
    public boolean isSearchWholeWord() { return editor.isSearchWholeWord(); }
    public void setSearchRegexEnabled(boolean value) { editor.setSearchRegexEnabled(value); syncSearchToggles(); }
    public boolean isSearchRegexEnabled() { return editor.isSearchRegexEnabled(); }
    public void setSearchRangeToSelection() {
        if (editor.setSearchRangeToSelection()) ui.requestRendering();
    }
    public void clearSearchRange() { editor.clearSearchRange(); ui.requestRendering(); }
    public void setDisabled(boolean value) {
        disabled = value;
        if (value) cancelEditorGesture();
        editor.setDisabled(value);
        find.setDisabled(value);
        wrap.setDisabled(value);
        searchField.setDisabled(value);
        replaceField.setDisabled(value);
        for (UiButton button : new UiButton[] { previous, next, replace, replaceAll, caseSensitive, wholeWord, regex })
            button.setDisabled(value);
        if (value && getStage() != null && getStage().getKeyboardFocus() != null
            && getStage().getKeyboardFocus().isDescendantOf(this)) getStage().setKeyboardFocus(null);
        ui.requestRendering();
    }
    public boolean isDisabled() { return disabled; }

    boolean interactionEnabled() {
        if (disposed || disabled || editor.isDisabled()) return false;
        for (Actor ancestor = this; ancestor != null; ancestor = ancestor.getParent())
            if (!ancestor.isVisible() || ancestor.getTouchable() == com.badlogic.gdx.scenes.scene2d.Touchable.disabled) return false;
        return true;
    }

    private void cancelEditorGesture() {
        editorGesturePointer = editorGestureSecondaryPointer = -1;
        editorGesturePinching = editorGestureRemainderAvailable = false;
        editorGestureRemainderX = editorGestureRemainderY = 0;
        if (touchSelection != null) touchSelection.cancel();
        if (editor != null && getStage() != null) getStage().cancelTouchFocus(editor);
    }

    @Override public void setVisible(boolean visible) {
        if (!visible) cancelEditorGesture();
        super.setVisible(visible);
    }

    @Override protected void setStage(Stage stage) {
        if (getStage() != null && getStage() != stage) cancelEditorGesture();
        super.setStage(stage);
    }

    @Override public boolean remove() { cancelEditorGesture(); return super.remove(); }
    public void markSaved() { editor.markSaved(); }
    public boolean isDirty() { return editor.isDirty(); }
    public void setWrapEnabled(boolean value) {
        editor.setWrapEnabled(value);
        wrap.variant(value ? UiButton.Variant.SECONDARY : UiButton.Variant.GHOST);
    }
    public boolean isWrapEnabled() { return editor.isWrapEnabled(); }
    public boolean isFindVisible() { return findVisible; }

    public void showFind() {
        if (disposed || disabled) return;
        String selected = editor.getSelectionText();
        if (selected != null && !selected.isEmpty() && selected.indexOf('\n') < 0)
            searchField.setText(selected);
        findVisible = true;
        editor.setSearchText(searchField.getText());
        updateFindVisibility();
        invalidateHierarchy();
        if (getStage() != null) getStage().setKeyboardFocus(searchField);
        searchField.selectAll();
    }

    public void hideFind() {
        findVisible = false;
        updateFindVisibility();
        editor.setSearchText("");
        invalidateHierarchy();
        focusEditor();
    }

    private void updateFindVisibility() {
        for (Actor actor : new Actor[] { searchField, replaceField, previous, next, closeFind, replace, replaceAll,
            caseSensitive, wholeWord, regex })
            actor.setVisible(findVisible);
        syncSearchToggles();
    }

    private void syncSearchToggles() {
        caseSensitive.variant(editor.isSearchCaseSensitive()
            ? UiButton.Variant.SECONDARY : UiButton.Variant.GHOST);
        wholeWord.variant(editor.isSearchWholeWord()
            ? UiButton.Variant.SECONDARY : UiButton.Variant.GHOST);
        regex.variant(editor.isSearchRegexEnabled()
            ? UiButton.Variant.SECONDARY : UiButton.Variant.GHOST);
    }

    private void findNext() { editor.findNextSearchMatch(); ui.requestRendering(); }
    private void replaceCurrent() {
        if (!editor.hasCurrentSearchMatch()) editor.findNextSearchMatch();
        editor.replaceCurrentSearchMatch(replaceField.getText());
        ui.requestRendering();
    }

    public void focusEditor() {
        if (!disabled && !disposed && getStage() != null) {
            getStage().setKeyboardFocus(editor);
            getStage().setScrollFocus(editor);
        }
    }

    @Override public boolean capturesTab(boolean shiftDown) {
        return !editor.isDisabled() && !editor.isReadOnly()
            && getStage() != null && getStage().getKeyboardFocus() == editor;
    }

    private static boolean commandDown() {
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
            || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
            || Gdx.input.isKeyPressed(Input.Keys.SYM);
    }

    @Override public void layout() {
        float width = getWidth(), height = getHeight();
        boolean spacious = width >= 580;
        float right = width - 9;
        right = placeFromRight(wrap, right, height - 39, 55);
        right = placeFromRight(find, right, height - 39, 32);
        redo.setVisible(spacious);
        undo.setVisible(spacious);
        if (spacious) {
            right = placeFromRight(redo, right, height - 39, 73);
            placeFromRight(undo, right, height - 39, 73);
        }
        float findHeight = findPanelHeight(width);
        float searchBottom = height - HEADER_HEIGHT - findHeight;
        if (findVisible) {
            boolean filtersFit = width >= 580;
            boolean stackedActions = width < 360;
            caseSensitive.setVisible(filtersFit);
            wholeWord.setVisible(filtersFit);
            regex.setVisible(filtersFit);
            float searchY = searchBottom + findHeight - 40;
            float replacementY = searchY - 38;
            float actionsY = stackedActions ? searchBottom + 9 : replacementY;
            float fieldWidth = Math.max(1, width - (filtersFit ? 298 : 130));
            searchField.setBounds(12, searchY, fieldWidth, 32);
            replaceField.setBounds(12, replacementY, replacementFieldWidth(width), 32);
            if (filtersFit) {
                caseSensitive.setBounds(width - 279, searchY, 32, 32);
                wholeWord.setBounds(width - 244, searchY, 32, 32);
                regex.setBounds(width - 209, searchY, 32, 32);
                previous.setBounds(width - 172, searchY, 29, 32);
                next.setBounds(width - 139, searchY, 29, 32);
            } else {
                previous.setBounds(width - 108, searchY, 29, 32);
                next.setBounds(width - 75, searchY, 29, 32);
            }
            closeFind.setBounds(width - 41, searchY, 29, 32);
            replace.setBounds(width - 192, actionsY, 91, 32);
            replaceAll.setBounds(width - 97, actionsY, 55, 32);
        }
        editor.setBounds(1, FOOTER_HEIGHT, Math.max(1, width - 2),
            Math.max(1, height - HEADER_HEIGHT - FOOTER_HEIGHT - (findVisible ? findHeight : 0)));
    }

    static float findPanelHeight(float width) { return width < 360 ? FIND_HEIGHT + 38 : FIND_HEIGHT; }

    static float replacementFieldWidth(float width) {
        // A compact first row reserves only navigation buttons; the second
        // reserves wider Replace/All actions. Below 360, actions get a third
        // row so the replacement value retains a usable editing lane.
        return Math.max(1, width - (width >= 580 ? 298 : width >= 360 ? 216 : 24));
    }

    private float placeFromRight(Actor actor, float right, float bottom, float width) {
        actor.setBounds(right - width, bottom, width, 32);
        return right - width - 2;
    }

    @Override public void act(float delta) {
        if (disposed) return;
        super.act(delta);
        boolean hierarchyAvailable = true;
        for (Actor ancestor = this; ancestor != null; ancestor = ancestor.getParent()) {
            if (ancestor.isVisible() && ancestor.getTouchable() != com.badlogic.gdx.scenes.scene2d.Touchable.disabled) continue;
            hierarchyAvailable = false;
            break;
        }
        if (!hierarchyAvailable && hierarchyInteractive) cancelEditorGesture();
        hierarchyInteractive = hierarchyAvailable;
        if (appliedTheme != ui.theme()) refreshTheme();
        undo.setDisabled(disabled || editor.isReadOnly() || !editor.canUndo());
        redo.setDisabled(disabled || editor.isReadOnly() || !editor.canRedo());
        replace.setDisabled(editor.isReadOnly() || editor.isDisabled() || editor.getSearchMatchCount() == 0);
        replaceAll.setDisabled(replace.isDisabled());
        previous.setDisabled(disabled || editor.getSearchMatchCount() == 0);
        next.setDisabled(previous.isDisabled());
        searchField.error(editor.isSearchRegexEnabled() && !editor.isSearchPatternValid());
        touchSelection.update(delta);
        if (getStage() != null && getStage().getKeyboardFocus() == editor && ui.textInputAdapter() != null) {
            Vector2 caret = editor.getCursorStagePosition(nativeCaret);
            if (caret != null) ui.textInputAdapter().updateCaret(editor, codeCaretBounds(
                nativeCaretBounds, caret.x, caret.y, editor.getLineHeight()));
        }
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (disposed) return;
        validate();
        float alpha = parentAlpha * getColor().a;
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        UiTheme theme = ui.theme();
        ui.renderer().roundRect(batch, x, y, width, height, 9, theme.surface, alpha);
        ui.renderer().line(batch, x + 1, y + height - HEADER_HEIGHT, x + width - 1,
            y + height - HEADER_HEIGHT, 1, theme.border, alpha);
        ui.renderer().line(batch, x + 1, y + FOOTER_HEIGHT, x + width - 1,
            y + FOOTER_HEIGHT, 1, theme.border, alpha);
        ui.renderer().icon(batch, UiIcon.CODE, x + 16, y + height - 31, 16, theme.accent, alpha);
        float titleWidth = Math.max(0, width - (width >= 580 ? 335 : 145));
        String title = chromeText.title(fileName, titleWidth, ui.fonts().textGeneration(fileName), titleMeasure);
        ui.fonts().drawMedium(batch, title, x + 40, y + height - 15, 12, theme.text, alpha);
        if (editor.isDirty() && titleWidth > 65)
            ui.renderer().roundRect(batch, x + 48 + chromeText.titleWidth(),
                y + height - 25, 5, 5, 2.5f, theme.accent, alpha);
        if (findVisible) {
            float findHeight = findPanelHeight(width);
            float searchBottom = y + height - HEADER_HEIGHT - findHeight;
            ui.renderer().rect(batch, x + 1, searchBottom, width - 2, findHeight, theme.surfaceAlt, alpha);
            ui.renderer().line(batch, x + 1, searchBottom, x + width - 1, searchBottom, 1, theme.border, alpha);
        }
        String position = chromeText.position(editor.getCursorLine(), editor.getCursorColumn());
        ui.fonts().drawMono(batch, position, x + 14, y + 20, 10, theme.muted, alpha);
        boolean matching = findVisible && !editor.getSearchText().isEmpty();
        String status = chromeText.status(languageName(), editor.isReadOnly(), matching,
            matching ? editor.getCurrentSearchMatchOrdinal() : 0, matching ? editor.getSearchMatchCount() : 0);
        ui.fonts().draw(batch, status, x + width - 14 - ui.fonts().width(null, status, 10), y + 20, 10, theme.muted, alpha);
        super.draw(batch, parentAlpha);
        ui.renderer().border(batch, x, y, width, height, 9, 1, theme.border, alpha);
    }

    private String languageName() {
        switch (language) {
            case JAVA: return "Java";
            case KOTLIN: return "Kotlin";
            case JAVASCRIPT: return "JavaScript";
            case PYTHON: return "Python";
            case JSON: return "JSON";
            case XML: return "XML";
            default: return "Plain text";
        }
    }

    @Override public float getMinWidth() { return 340; }
    @Override public float getMinHeight() { return 190; }
    @Override public float getPrefWidth() { return 760; }
    @Override public float getPrefHeight() { return 440; }

    @Override public void dispose() {
        if (disposed) return;
        cancelEditorGesture();
        disposed = true;
        if (getStage() != null && getStage().getKeyboardFocus() != null
            && getStage().getKeyboardFocus().isDescendantOf(this)) getStage().setKeyboardFocus(null);
        style.disposeGeneratedResources();
        ui.fonts().releaseFont(font);
        clearChildren();
    }
}
