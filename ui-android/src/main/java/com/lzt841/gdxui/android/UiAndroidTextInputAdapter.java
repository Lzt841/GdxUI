package com.lzt841.gdxui.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Matrix;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Selection;
import android.text.TextWatcher;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.CorrectionInfo;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.lzt841.gdxui.UiTextInputAdapter;

/**
 * Live Android IME bridge for GdxUI's custom-drawn editors.
 *
 * <p>A non-painting Android editor owns the system InputConnection, including
 * composing spans, batch edits, surrounding text, hardware keys and keyboard
 * switching. All visible text, caret, handles and menus stay in UiStage. The
 * editor never participates in touch hit testing. One bridge belongs to one
 * Activity/GL surface; install it with UiContext.setTextInputAdapter.</p>
 *
 * <p>Widget sessions run on the render thread; the Android Editable stays on the
 * main thread. Revision checks prevent a delayed render snapshot from replacing
 * characters the IME has just entered, and reject callbacks from older sessions.</p>
 */
public final class UiAndroidTextInputAdapter implements UiTextInputAdapter {
    private final Activity activity;
    private final View surface;
    private final Application application;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final InputMethodManager input;
    private volatile Binding active;
    private volatile boolean disposed;
    private NativeEditor editor;
    private Binding editorBinding;
    private boolean syncing;
    private boolean publishQueued;
    private long publicationToken;
    private boolean cursorMonitoring;
    private boolean cursorImmediatePending;
    private int batchDepth;
    private long connectionEpoch;
    private Caret caret;
    // Coordinates are computed on the render thread; native IME reporting stays
    // on Android's main thread. Neither path needs fresh scratch objects/frame.
    private final Vector2 caretTop = new Vector2(), caretBottom = new Vector2();
    private final int[] surfaceScreenLocation = new int[2], editorScreenLocation = new int[2];
    private final Matrix cursorMatrix = new Matrix();
    private final CursorAnchorInfo.Builder cursorInfo = new CursorAnchorInfo.Builder();
    private boolean hasReportedCursor;
    private float reportedX, reportedTop, reportedRight, reportedBottom;
    private int reportedEditorX, reportedEditorY, reportedAnchor, reportedCaret;
    private int reportedComposeStart, reportedComposeEnd;
    private long reportedRevision, caretUpdatePosts, cursorAnchorReports;
    private long nativeTextGeneration, cachedTextGeneration = -1, nativeTextSnapshots;
    private String cachedNativeText;

    public UiAndroidTextInputAdapter(Activity activity, View glSurface) {
        if (activity == null || glSurface == null) throw new IllegalArgumentException("Activity and GL surface are required");
        this.activity = activity;
        surface = glSurface;
        application = Gdx.app;
        if (application == null) throw new IllegalStateException("Create the Android adapter after libGDX initialization");
        input = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    @Override public void open(Session session) {
        if (session == null || disposed) return;
        if (active != null) close(false);
        final Binding binding = new Binding(session, this);
        final Model model = new Model(binding);
        active = binding;
        main.post(() -> {
            if (!current(binding)) return;
            ensureEditor();
            publicationToken++; publishQueued = false;
            editorBinding = binding;
            batchDepth = 0;
            cursorMonitoring = false;
            cursorImmediatePending = false;
            hasReportedCursor = false;
            caret = null;
            applyModel(binding, model, true);
            binding.lastNative = nativeValue();
            editor.requestFocus();
            // A new session changes the editor's surrounding text and type.
            input.restartInput(editor);
            input.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        });
        updateCaret(session.getOwner(), session.getCaretBounds());
    }

    @Override public boolean isOpenFor(Object owner) {
        Binding binding = active;
        return binding != null && binding.session.getOwner() == owner && !disposed;
    }

    @Override public boolean supportsCancellation() { return false; }

    @Override public void showKeyboard(Object owner) {
        Binding binding = active;
        if (binding == null || binding.session.getOwner() != owner) return;
        main.post(() -> {
            if (!current(binding) || editorBinding != binding) return;
            editor.requestFocus();
            input.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
            reportCursor(true);
        });
    }

    @Override public void updateConfiguration(Object owner) {
        Binding binding = active;
        if (binding == null || binding.session.getOwner() != owner) return;
        Model model = new Model(binding, binding.appliedRevision);
        main.post(() -> {
            if (!current(binding) || editorBinding != binding) return;
            int previousType = editor.getInputType(), previousOptions = editor.getImeOptions();
            applyModel(binding, model, true);
            // Restart keeps the same editor, selection and open keyboard. It
            // asks the active IME to reread password/type/privacy options.
            if (previousType != editor.getInputType() || previousOptions != editor.getImeOptions()) {
                connectionEpoch++;
                input.restartInput(editor);
            }
            reportCursor(true);
        });
    }

    @Override public void updateCaret(Object owner, Rectangle bounds) {
        final Binding binding = active;
        if (binding == null || binding.session.getOwner() != owner || disposed) return;
        long applied = binding.appliedRevision;
        final Model model = applied == binding.nativeRevision && !binding.applying
            ? Model.forSession(binding, applied, binding.lastModel) : null;
        final Caret next = screenCaret(owner, bounds, binding.lastCaret);
        // Called every render frame so a scrolling ancestor or UI scale change
        // follows the caret even when the editing model itself has not changed.
        if (model == binding.lastModel && next == binding.lastCaret) return;
        binding.lastModel = model;
        binding.lastCaret = next;
        synchronized (binding) {
            binding.pendingModel = model;
            binding.pendingCaret = next;
            // A fast drag/keyboard animation may produce several GL frames
            // before Android handles one message. Keep only its newest state.
            if (!binding.caretUpdateQueued) {
                binding.caretUpdateQueued = true;
                caretUpdatePosts++;
                main.post(binding.caretUpdate);
            }
        }
    }

    private void applyPendingCursor(Binding binding) {
        Model model;
        Caret next;
        synchronized (binding) {
            model = binding.pendingModel; next = binding.pendingCaret;
            binding.pendingModel = null; binding.pendingCaret = null;
            binding.caretUpdateQueued = false;
        }
        if (!current(binding) || editorBinding != binding) return;
        if (model != null) applyModel(binding, model, false);
        if (next != null) caret = next;
        reportCursor();
    }

    long caretUpdatePostCount() { return caretUpdatePosts; }
    long nativeTextSnapshotCount() { return nativeTextSnapshots; }
    long cursorAnchorReportCount() { return cursorAnchorReports; }

    @Override public void close(boolean sendReturn) {
        final Binding binding = active;
        if (binding == null) return;
        active = null;
        main.post(() -> {
            if (editorBinding != binding) return;
            NativeValue value = nativeValue();
            publicationToken++; publishQueued = false;
            editorBinding = null;
            connectionEpoch++;
            batchDepth = 0;
            cursorMonitoring = false;
            cursorImmediatePending = false;
            application.postRunnable(() -> {
                // The widget's generation guard decides whether a final edit
                // is still admissible (hiding/disabling deliberately rejects it).
                binding.session.updateComposition(value.text, value.caret, value.anchor, -1, -1);
                if (sendReturn) binding.session.submit();
                binding.session.closed();
            });
            if (active == null) {
                input.hideSoftInputFromWindow(editor.getWindowToken(), 0);
                editor.clearFocus();
                surface.requestFocus();
                syncing = true;
                try { editor.setText(""); } finally { syncing = false; }
            }
        });
    }

    @Override public void dispose() {
        close(false);
        disposed = true;
        main.post(() -> {
            if (editor == null) return;
            input.hideSoftInputFromWindow(editor.getWindowToken(), 0);
            if (editor.getParent() instanceof ViewGroup) ((ViewGroup) editor.getParent()).removeView(editor);
            editor = null;
            editorBinding = null;
        });
    }

    /** The native IME host, for platform integration. It paints and intercepts no touch UI. */
    public View getInputView() { return editor; }

    private boolean current(Binding binding) { return !disposed && active == binding; }

    private void ensureEditor() {
        if (editor != null) return;
        editor = new NativeEditor(activity);
        editor.setBackgroundColor(Color.TRANSPARENT);
        editor.setTextColor(Color.TRANSPARENT);
        editor.setHintTextColor(Color.TRANSPARENT);
        editor.setCursorVisible(false);
        editor.setAlpha(0);
        editor.setPadding(0, 0, 0, 0);
        editor.setSaveEnabled(false);
        editor.setFocusableInTouchMode(true);
        editor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (Build.VERSION.SDK_INT >= 26) editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) throw new IllegalStateException("Activity content must be installed before opening input");
        content.addView(editor, new FrameLayout.LayoutParams(1, 1));
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                nativeTextGeneration++;
                queuePublish();
            }
            @Override public void afterTextChanged(Editable text) { }
        });
        editor.setOnEditorActionListener((view, action, event) -> {
            if (editorBinding == null || (editor.getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) return false;
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) publishNative(true);
            return true;
        });
    }

    private void applyModel(Binding binding, Model model, boolean configure) {
        if (!configure && (model.revision != binding.nativeRevision || batchDepth > 0 || publishQueued)) return;
        syncing = true;
        try {
            int anchor = model.anchor, cursor = model.caret;
            if (configure) {
                int savedAnchor = editor.getSelectionStart(), savedCaret = editor.getSelectionEnd();
                int type = inputType(model.type, model.password, model.autocorrect, model.multiline);
                if (editor.getInputType() != type) editor.setInputType(type);
                // The same hidden editor serves secure and ordinary sessions.
                // Keep its transformation consistent with the new session,
                // including a transformation set outside setInputType().
                // Ordinary fields must not inherit secure-editor metadata.
                if (!model.password && editor.getTransformationMethod() instanceof PasswordTransformationMethod)
                    editor.setTransformationMethod(null);
                int options = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
                    | (model.multiline ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_DONE);
                if (Build.VERSION.SDK_INT >= 26 && model.password) options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
                editor.setImeOptions(options);
                editor.setHint(model.placeholder);
                binding.password = model.password;
                if (model.revision != binding.nativeRevision) {
                    Selection.setSelection(editor.getText(), clamp(savedAnchor, editor.length()), clamp(savedCaret, editor.length()));
                }
            }
            // A configuration change must not replay an older text snapshot
            // over an in-flight IME edit. Preserve the Android buffer instead.
            if (model.revision == binding.nativeRevision && batchDepth == 0 && !publishQueued) {
                if (!model.text.equals(snapshotNativeText())) editor.setText(model.text);
                int length = editor.length();
                anchor = clamp(anchor, length); cursor = clamp(cursor, length);
                if (editor.getSelectionStart() != anchor || editor.getSelectionEnd() != cursor) {
                    Selection.setSelection(editor.getText(), anchor, cursor);
                }
                binding.lastNative = nativeValue();
            }
        } finally { syncing = false; }
    }

    static int inputType(Input.OnscreenKeyboardType type, boolean password, boolean autocorrect, boolean multiline) {
        if (type == Input.OnscreenKeyboardType.NumberPad) return InputType.TYPE_CLASS_NUMBER
            | (password ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        if (type == Input.OnscreenKeyboardType.PhonePad && !password) return InputType.TYPE_CLASS_PHONE;
        int result = InputType.TYPE_CLASS_TEXT;
        if (password || type == Input.OnscreenKeyboardType.Password) result |= InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        else if (type == Input.OnscreenKeyboardType.Email) result |= InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        else if (type == Input.OnscreenKeyboardType.URI) result |= InputType.TYPE_TEXT_VARIATION_URI;
        else result |= autocorrect ? InputType.TYPE_TEXT_FLAG_AUTO_CORRECT : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (multiline && !password) result |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        return result;
    }

    private static int clamp(int value, int length) { return Math.max(0, Math.min(length, value)); }

    private void queuePublish() {
        if (syncing || editorBinding == null || publishQueued || batchDepth > 0) return;
        final Binding binding = editorBinding;
        final long token = ++publicationToken;
        publishQueued = true;
        main.post(() -> {
            if (publicationToken != token) return;
            publishQueued = false;
            if (batchDepth == 0 && editorBinding == binding && current(binding)) publishNative(false);
        });
    }

    private NativeValue nativeValue() {
        Editable text = editor.getText();
        return new NativeValue(snapshotNativeText(), clamp(editor.getSelectionEnd(), text.length()),
            clamp(editor.getSelectionStart(), text.length()), BaseInputConnection.getComposingSpanStart(text),
            BaseInputConnection.getComposingSpanEnd(text));
    }

    private String snapshotNativeText() {
        // Editable.toString copies the complete buffer. Selection drags and
        // composing-span-only changes must not copy a long textarea repeatedly.
        if (cachedTextGeneration != nativeTextGeneration || cachedNativeText == null) {
            cachedNativeText = editor.getText().toString();
            cachedTextGeneration = nativeTextGeneration;
            nativeTextSnapshots++;
        }
        return cachedNativeText;
    }

    private void publishNative(boolean submit) {
        final Binding binding = editorBinding;
        if (syncing || binding == null || !current(binding)) return;
        final NativeValue value = nativeValue();
        if (!submit && value.same(binding.lastNative)) { reportCursor(); return; }
        binding.lastNative = value;
        final long revision = ++binding.nativeRevision;
        reportCursor();
        application.postRunnable(() -> {
            if (!current(binding)) return;
            binding.applying = true;
            try { binding.session.updateComposition(value.text, value.caret, value.anchor, value.composingStart, value.composingEnd); }
            finally { binding.applying = false; binding.appliedRevision = revision; }
            final Model accepted = new Model(binding, revision);
            if (submit) { binding.session.submit(); return; }
            main.post(() -> {
                if (!current(binding) || editorBinding != binding || binding.nativeRevision != revision) return;
                // Core input filters/length/grapheme rules can reject an edit.
                // Mirror only their accepted value back to the InputConnection.
                applyModel(binding, accepted, false);
                reportCursor();
            });
        });
    }

    private Caret screenCaret(Object owner, Rectangle bounds, Caret previous) {
        if (!(owner instanceof Actor) || bounds == null || Gdx.graphics == null) return null;
        Stage stage = ((Actor) owner).getStage();
        if (stage == null) return null;
        Vector2 top = stage.stageToScreenCoordinates(caretTop.set(bounds.x, bounds.y + bounds.height));
        Vector2 bottom = stage.stageToScreenCoordinates(caretBottom.set(bounds.x + bounds.width, bounds.y));
        int width = Gdx.graphics.getWidth(), height = Gdx.graphics.getHeight();
        if (previous != null && previous.left == top.x && previous.top == top.y && previous.right == bottom.x
            && previous.bottom == bottom.y && previous.screenWidth == width && previous.screenHeight == height) return previous;
        return new Caret(top.x, top.y, bottom.x, bottom.y, width, height);
    }

    private void reportCursor() { reportCursor(false); }

    private void reportCursor(boolean force) {
        if (editor == null || editorBinding == null || caret == null || !editor.hasFocus()) return;
        Caret value = caret;
        int[] surfaceLocation = surfaceScreenLocation, editorLocation = editorScreenLocation;
        surface.getLocationOnScreen(surfaceLocation);
        editor.getLocationOnScreen(editorLocation);
        float scaleX = surface.getWidth() / Math.max(1f, value.screenWidth);
        float scaleY = surface.getHeight() / Math.max(1f, value.screenHeight);
        float x = surfaceLocation[0] + value.left * scaleX - editorLocation[0];
        float top = surfaceLocation[1] + value.top * scaleY - editorLocation[1];
        float bottom = surfaceLocation[1] + value.bottom * scaleY - editorLocation[1];
        float right = x + Math.max(1, (value.right - value.left) * scaleX);
        Editable text = editor.getText();
        int anchor = editor.getSelectionStart(), cursor = editor.getSelectionEnd();
        int start = BaseInputConnection.getComposingSpanStart(text), end = BaseInputConnection.getComposingSpanEnd(text);
        long revision = editorBinding.nativeRevision;
        if (!force && !cursorImmediatePending && hasReportedCursor && reportedX == x && reportedTop == top && reportedRight == right
            && reportedBottom == bottom && reportedEditorX == editorLocation[0] && reportedEditorY == editorLocation[1]
            && reportedAnchor == anchor && reportedCaret == cursor && reportedComposeStart == start
            && reportedComposeEnd == end && reportedRevision == revision) return;
        hasReportedCursor = true;
        reportedX = x; reportedTop = top; reportedRight = right; reportedBottom = bottom;
        reportedEditorX = editorLocation[0]; reportedEditorY = editorLocation[1];
        reportedAnchor = anchor; reportedCaret = cursor; reportedComposeStart = start; reportedComposeEnd = end;
        reportedRevision = revision;
        input.updateCursor(editor, Math.round(x), Math.round(top), Math.round(right), Math.round(bottom));
        if (!cursorMonitoring && !cursorImmediatePending) return;
        cursorMatrix.setTranslate(editorLocation[0], editorLocation[1]);
        cursorInfo.reset();
        CursorAnchorInfo.Builder info = cursorInfo.setMatrix(cursorMatrix)
            .setSelectionRange(anchor, cursor)
            .setInsertionMarkerLocation(x, top, bottom - (bottom - top) * .2f, bottom, CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION);
        if (!editorBinding.password && start >= 0 && end >= start && end <= text.length())
            info.setComposingText(start, text.subSequence(start, end));
        input.updateCursorAnchorInfo(editor, info.build());
        cursorImmediatePending = false;
        cursorAnchorReports++;
    }

    private final class NativeEditor extends EditText {
        NativeEditor(Context context) { super(context); }
        @Override public boolean dispatchTouchEvent(MotionEvent event) { return false; }
        @Override protected void onSelectionChanged(int start, int end) { super.onSelectionChanged(start, end); queuePublish(); }
        @Override public boolean onKeyPreIme(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                final Binding binding = editorBinding;
                publishNative(false);
                application.postRunnable(() -> { if (current(binding)) close(false); });
            }
            return super.onKeyPreIme(keyCode, event);
        }
        @Override public InputConnection onCreateInputConnection(EditorInfo info) {
            // The previous IME can leave a batch open while switching. Its
            // late endBatchEdit is intentionally rejected by the epoch guard;
            // that old depth must not block the replacement connection.
            batchDepth = 0;
            hasReportedCursor = false;
            cursorMonitoring = false;
            cursorImmediatePending = false;
            InputConnection connection = super.onCreateInputConnection(info);
            if (connection == null) return null;
            final Binding connectionBinding = editorBinding;
            final long epoch = ++connectionEpoch;
            queuePublish();
            InputConnection guarded = new InputConnectionWrapper(connection, false) {
                private boolean valid() { return connectionBinding != null && current(connectionBinding) && editorBinding == connectionBinding && epoch == connectionEpoch; }
                @Override public CharSequence getTextBeforeCursor(int length, int flags) { return valid() ? super.getTextBeforeCursor(length, flags) : null; }
                @Override public CharSequence getTextAfterCursor(int length, int flags) { return valid() ? super.getTextAfterCursor(length, flags) : null; }
                @Override public CharSequence getSelectedText(int flags) { return valid() ? super.getSelectedText(flags) : null; }
                @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) { return valid() ? super.getExtractedText(request, flags) : null; }
                @Override public int getCursorCapsMode(int modes) { return valid() ? super.getCursorCapsMode(modes) : 0; }
                @Override public boolean beginBatchEdit() { if (!valid()) return false; batchDepth++; return super.beginBatchEdit(); }
                @Override public boolean endBatchEdit() { if (!valid()) return false; boolean result = super.endBatchEdit(); batchDepth = Math.max(0, batchDepth - 1); queuePublish(); return result; }
                @Override public boolean commitText(CharSequence text, int cursor) { if (!valid()) return false; boolean result = super.commitText(text, cursor); queuePublish(); return result; }
                @Override public boolean setComposingText(CharSequence text, int cursor) { if (!valid()) return false; boolean result = super.setComposingText(text, cursor); queuePublish(); return result; }
                @Override public boolean setComposingRegion(int start, int end) { if (!valid()) return false; boolean result = super.setComposingRegion(start, end); queuePublish(); return result; }
                @Override public boolean finishComposingText() { if (!valid()) return false; boolean result = super.finishComposingText(); queuePublish(); return result; }
                @Override public boolean setSelection(int start, int end) { if (!valid()) return false; boolean result = super.setSelection(start, end); queuePublish(); return result; }
                @Override public boolean deleteSurroundingText(int before, int after) { if (!valid()) return false; boolean result = super.deleteSurroundingText(before, after); queuePublish(); return result; }
                @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) { if (!valid()) return false; boolean result = super.deleteSurroundingTextInCodePoints(before, after); queuePublish(); return result; }
                @Override public boolean sendKeyEvent(KeyEvent event) { if (!valid()) return false; boolean result = super.sendKeyEvent(event); queuePublish(); return result; }
                @Override public boolean commitCompletion(CompletionInfo value) { if (!valid()) return false; boolean result = super.commitCompletion(value); queuePublish(); return result; }
                @Override public boolean commitCorrection(CorrectionInfo value) { if (!valid()) return false; boolean result = super.commitCorrection(value); queuePublish(); return result; }
                @Override public boolean performContextMenuAction(int id) {
                    if (!valid() || connectionBinding.password && (id == android.R.id.copy || id == android.R.id.cut)) return false;
                    boolean result = super.performContextMenuAction(id); queuePublish(); return result;
                }
                @Override public void closeConnection() { if (valid()) { super.closeConnection(); batchDepth = 0; queuePublish(); } }
                @Override public boolean requestCursorUpdates(int mode) {
                    if (!valid()) return false;
                    cursorMonitoring = (mode & InputConnection.CURSOR_UPDATE_MONITOR) != 0;
                    // IMMEDIATE is independent of MONITOR. Retain an initial
                    // one-shot request until the Stage caret arrives, rather
                    // than dropping it while the first frame is still pending.
                    cursorImmediatePending = (mode & InputConnection.CURSOR_UPDATE_IMMEDIATE) != 0;
                    // Do not ask the 1px editor to report its own visual caret.
                    // This bridge reports the custom-drawn Stage caret instead.
                    reportCursor(true); return true;
                }
                @Override public boolean performEditorAction(int action) {
                    if (!valid()) return false;
                    if (action == EditorInfo.IME_ACTION_DONE || action == EditorInfo.IME_ACTION_GO
                        || action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_SEARCH) {
                        publishNative(true); return true;
                    }
                    return super.performEditorAction(action);
                }
            };
            ConnectionValidity validity = () -> connectionBinding != null && current(connectionBinding)
                && editorBinding == connectionBinding && epoch == connectionEpoch;
            if (Build.VERSION.SDK_INT >= 33) return new Connection33(guarded, validity);
            if (Build.VERSION.SDK_INT >= 31) return new Connection31(guarded, validity);
            return guarded;
        }
    }

    private interface ConnectionValidity { boolean valid(); }
    /** Keep references to newer Android classes out of the API21-loaded host. */
    @android.annotation.TargetApi(31)
    private static class Connection31 extends InputConnectionWrapper {
        final ConnectionValidity validity;
        Connection31(InputConnection connection, ConnectionValidity validity) { super(connection, false); this.validity = validity; }
        @Override public android.view.inputmethod.SurroundingText getSurroundingText(int before, int after, int flags) {
            return validity.valid() ? super.getSurroundingText(before, after, flags) : null;
        }
    }
    @android.annotation.TargetApi(33)
    private static final class Connection33 extends Connection31 {
        Connection33(InputConnection connection, ConnectionValidity validity) { super(connection, validity); }
        @Override public boolean commitText(CharSequence text, int position, android.view.inputmethod.TextAttribute attributes) { return commitText(text, position); }
        @Override public boolean setComposingText(CharSequence text, int position, android.view.inputmethod.TextAttribute attributes) { return setComposingText(text, position); }
        @Override public boolean setComposingRegion(int start, int end, android.view.inputmethod.TextAttribute attributes) { return setComposingRegion(start, end); }
        @Override public boolean requestCursorUpdates(int mode, int filter) { return requestCursorUpdates(mode); }
        @Override public boolean replaceText(int start, int end, CharSequence text, int cursor, android.view.inputmethod.TextAttribute attributes) {
            if (!validity.valid()) return false;
            beginBatchEdit();
            try { finishComposingText(); return setSelection(start, end) && commitText(text, cursor); }
            finally { endBatchEdit(); }
        }
    }

    private static final class Binding {
        final Session session;
        volatile long nativeRevision, appliedRevision;
        boolean applying;
        boolean password;
        Model lastModel;
        Caret lastCaret;
        NativeValue lastNative;
        Model pendingModel;
        Caret pendingCaret;
        boolean caretUpdateQueued;
        final Runnable caretUpdate;
        Binding(Session session, UiAndroidTextInputAdapter adapter) {
            this.session = session;
            caretUpdate = () -> adapter.applyPendingCursor(this);
        }
    }
    private static final class Model {
        final String text, placeholder;
        final int caret, anchor;
        final long revision;
        final boolean password, autocorrect, multiline;
        final Input.OnscreenKeyboardType type;
        Model(Binding binding) { this(binding, binding.nativeRevision); }
        Model(Binding binding, long revision) {
            Session session = binding.session;
            this.revision = revision; text = session.getText();
            caret = session.getCaretPosition(); anchor = session.getSelectionAnchor();
            type = session.getKeyboardType();
            password = session.isPassword() || type == Input.OnscreenKeyboardType.Password;
            autocorrect = session.isAutocorrectEnabled();
            multiline = session.isMultiline();
            placeholder = session.getPlaceholder();
        }
        static Model forSession(Binding binding, long revision, Model previous) {
            Session session = binding.session;
            // Config changes have their own explicit updateConfiguration path.
            // Compare the model before allocating an immutable cross-thread copy.
            if (previous != null && previous.revision == revision && previous.caret == session.getCaretPosition()
                && previous.anchor == session.getSelectionAnchor() && previous.text.equals(session.getText())) return previous;
            return new Model(binding, revision);
        }
    }
    private static final class NativeValue {
        final String text;
        final int caret, anchor, composingStart, composingEnd;
        NativeValue(String text, int caret, int anchor, int start, int end) { this.text = text; this.caret = caret; this.anchor = anchor; composingStart = start; composingEnd = end; }
        boolean same(NativeValue other) { return other != null && text.equals(other.text) && caret == other.caret && anchor == other.anchor && composingStart == other.composingStart && composingEnd == other.composingEnd; }
    }
    private static final class Caret {
        final float left, top, right, bottom;
        final int screenWidth, screenHeight;
        Caret(float left, float top, float right, float bottom, int width, int height) { this.left = left; this.top = top; this.right = right; this.bottom = bottom; screenWidth = width; screenHeight = height; }
    }
}
