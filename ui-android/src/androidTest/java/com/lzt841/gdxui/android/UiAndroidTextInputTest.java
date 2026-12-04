package com.lzt841.gdxui.android;

import android.content.Intent;
import android.os.Build;
import android.test.InstrumentationTestCase;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.lang.reflect.Proxy;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

/** Device/emulator regressions; these exercise Android Editable/InputConnection, not a mock IME buffer. */
@SuppressWarnings("deprecation")
public final class UiAndroidTextInputTest extends InstrumentationTestCase {
    private UiAndroidInputTestActivity activity;
    private UiAndroidTextInputAdapter adapter;
    private final ConcurrentLinkedQueue<Runnable> renderQueue = new ConcurrentLinkedQueue<>();
    private Application previous;

    @Override protected void setUp() throws Exception {
        super.setUp();
        previous = Gdx.app;
        Intent intent = new Intent(getInstrumentation().getContext(), UiAndroidInputTestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity = (UiAndroidInputTestActivity)getInstrumentation().startActivitySync(intent);
        Gdx.app = (Application)Proxy.newProxyInstance(Application.class.getClassLoader(), new Class<?>[]{Application.class}, (proxy, method, args) -> {
            if (method.getName().equals("postRunnable")) { renderQueue.add((Runnable)args[0]); return null; }
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == long.class) return 0L;
            return null;
        });
        adapter = new UiAndroidTextInputAdapter(activity, activity.surface);
    }
    @Override protected void tearDown() throws Exception {
        adapter.dispose(); settle();
        onUi(() -> activity.finish());
        Gdx.app = previous;
        super.tearDown();
    }
    private void onUi(Runnable runnable) { getInstrumentation().runOnMainSync(runnable); }
    private void settle() {
        for (int i = 0; i < 5; i++) {
            getInstrumentation().waitForIdleSync();
            for (Runnable task; (task = renderQueue.poll()) != null;) task.run();
        }
    }
    private InputConnection open(TestSession session) {
        adapter.open(session); settle();
        AtomicReference<InputConnection> result = new AtomicReference<>();
        onUi(() -> result.set(adapter.getInputView().onCreateInputConnection(new EditorInfo())));
        assertNotNull(result.get());
        return result.get();
    }
    public void testCompositionCommitAndEmojiCodePointDeletion() {
        TestSession session = new TestSession("");
        InputConnection connection = open(session);
        onUi(() -> assertTrue(connection.setComposingText("ni", 1))); settle();
        assertEquals("ni", session.text); assertEquals(0, session.composingStart); assertEquals(2, session.composingEnd);
        onUi(() -> assertTrue(connection.commitText("你😀", 1))); settle();
        assertEquals("你😀", session.text); assertEquals(-1, session.composingStart);
        onUi(() -> assertTrue(connection.deleteSurroundingTextInCodePoints(1, 0))); settle();
        assertEquals("你", session.text); assertEquals(1, session.caret);
    }
    public void testBatchEditPublishesTheFinalStateOnce() {
        TestSession session = new TestSession("");
        InputConnection connection = open(session); int before = session.updates;
        onUi(() -> { connection.beginBatchEdit(); connection.commitText("a", 1); connection.commitText("b", 1); }); settle();
        adapter.updateCaret(session, null); settle();
        assertEquals("", session.text); assertEquals(before, session.updates);
        onUi(() -> connection.endBatchEdit()); settle();
        assertEquals("ab", session.text); assertEquals(before + 1, session.updates);
    }
    public void testPendingRenderSnapshotCannotOverwriteNativeTyping() {
        TestSession session = new TestSession("A");
        InputConnection connection = open(session);
        onUi(() -> connection.commitText("B", 1));
        // No render callbacks consumed yet. The widget is still "A" while the
        // real Android buffer has already become "AB".
        adapter.updateCaret(session, null); settle();
        assertEquals("AB", session.text);
        onUi(() -> assertEquals("AB", ((EditText)adapter.getInputView()).getText().toString()));
    }
    public void testDirectionAndOldConnectionIsolation() {
        TestSession first = new TestSession("alpha beta"); first.anchor = 10; first.caret = 0;
        InputConnection old = open(first);
        onUi(() -> { EditText editor = (EditText)adapter.getInputView(); assertEquals(10, editor.getSelectionStart()); assertEquals(0, editor.getSelectionEnd()); });
        TestSession next = new TestSession("second"); next.password = true;
        InputConnection current = open(next);
        onUi(() -> { assertFalse(old.commitText("stale", 1)); assertNull(old.getTextBeforeCursor(20, 0)); assertTrue(current.setSelection(1, 4)); }); settle();
        assertEquals("second", next.text); assertEquals(4, next.caret); assertEquals(1, next.anchor);
    }
    public void testPasswordRevealPreservesConnectionAndSelection() {
        TestSession session = new TestSession("secret"); session.password = true; session.anchor = 1; session.caret = 4;
        InputConnection connection = open(session);
        session.visible = true; adapter.updateConfiguration(session); settle();
        onUi(() -> {
            EditText editor = (EditText)adapter.getInputView();
            assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, editor.getInputType() & InputType.TYPE_MASK_VARIATION);
            assertTrue((editor.getInputType() & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0);
            if (Build.VERSION.SDK_INT >= 26) assertTrue((editor.getImeOptions() & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
            assertEquals(1, editor.getSelectionStart()); assertEquals(4, editor.getSelectionEnd());
            assertTrue(connection.setSelection(2, 5));
        }); settle();
        assertEquals("secret", session.text); assertEquals(5, session.caret); assertEquals(2, session.anchor);
    }
    public void testRejectedInputIsReconciledIntoNativeBuffer() {
        TestSession session = new TestSession("12"); session.digitsOnly = true;
        InputConnection connection = open(session);
        onUi(() -> connection.commitText("bad", 1)); settle();
        assertEquals("12", session.text);
        onUi(() -> assertEquals("12", ((EditText)adapter.getInputView()).getText().toString()));
        onUi(() -> connection.commitText("bad", 1)); settle();
        onUi(() -> assertEquals("12", ((EditText)adapter.getInputView()).getText().toString()));
        onUi(() -> connection.commitText("3", 1)); settle();
        assertEquals("123", session.text);
    }
    public void testNumericPasswordAndKeyboardReconfiguration() {
        TestSession session = new TestSession("1234"); session.password = true; session.type = Input.OnscreenKeyboardType.NumberPad;
        InputConnection connection = open(session);
        onUi(() -> { EditText editor = (EditText)adapter.getInputView(); assertEquals(InputType.TYPE_CLASS_NUMBER, editor.getInputType() & InputType.TYPE_MASK_CLASS); assertEquals(InputType.TYPE_NUMBER_VARIATION_PASSWORD, editor.getInputType() & InputType.TYPE_MASK_VARIATION); });
        session.password = false; session.type = Input.OnscreenKeyboardType.Email;
        adapter.updateConfiguration(session); settle();
        onUi(() -> { assertFalse(connection.commitText("stale", 1)); EditText editor = (EditText)adapter.getInputView(); assertEquals(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, editor.getInputType() & InputType.TYPE_MASK_VARIATION); assertEquals("1234", editor.getText().toString()); });
    }
    public void testReplacingAnImeWithAnOpenBatchCannotBlockFutureEdits() {
        TestSession session = new TestSession("");
        InputConnection first = open(session);
        onUi(() -> { first.beginBatchEdit(); first.commitText("a", 1); });
        AtomicReference<InputConnection> replacement = new AtomicReference<>();
        onUi(() -> replacement.set(adapter.getInputView().onCreateInputConnection(new EditorInfo())));
        settle();
        onUi(() -> { assertFalse(first.endBatchEdit()); assertTrue(replacement.get().commitText("b", 1)); });
        settle();
        assertEquals("ab", session.text);
    }
    public void testOrdinaryEditorDoesNotInheritPasswordKeyboardMetadata() {
        TestSession password = new TestSession("private"); password.password = true;
        InputConnection old = open(password);
        TestSession normal = new TestSession("ordinary");
        open(normal);
        onUi(() -> {
            EditText editor = (EditText)adapter.getInputView();
            EditorInfo info = new EditorInfo();
            assertNotNull(editor.onCreateInputConnection(info));
            assertEquals(InputType.TYPE_CLASS_TEXT, info.inputType & InputType.TYPE_MASK_CLASS);
            assertEquals(InputType.TYPE_TEXT_VARIATION_NORMAL, info.inputType & InputType.TYPE_MASK_VARIATION);
            assertFalse(editor.getTransformationMethod() instanceof PasswordTransformationMethod);
            if (Build.VERSION.SDK_INT >= 26)
                assertEquals(0, info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            assertFalse(old.commitText("stale secret", 1));
        });
    }
    public void testOrdinaryNoSuggestionsDoesNotRequestPasswordKeyboard() {
        TestSession normal = new TestSession("address"); normal.autocorrect = false;
        open(normal);
        onUi(() -> {
            EditText editor = (EditText)adapter.getInputView(); EditorInfo info = new EditorInfo();
            assertNotNull(editor.onCreateInputConnection(info));
            assertEquals(InputType.TYPE_TEXT_VARIATION_NORMAL, info.inputType & InputType.TYPE_MASK_VARIATION);
            assertTrue((info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0);
            assertFalse(editor.getTransformationMethod() instanceof PasswordTransformationMethod);
        });
    }
    public void testPasswordKeyboardTypeHasSecureSessionSemantics() {
        TestSession session = new TestSession("private"); session.type = Input.OnscreenKeyboardType.Password;
        InputConnection connection = open(session);
        onUi(() -> {
            EditText editor = (EditText)adapter.getInputView();
            assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, editor.getInputType() & InputType.TYPE_MASK_VARIATION);
            assertFalse(connection.performContextMenuAction(android.R.id.copy));
            if (Build.VERSION.SDK_INT >= 26)
                assertTrue((editor.getImeOptions() & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
        });
    }
    public void testRenderSelectionBurstPublishesLatestWithoutAQueueBacklog() {
        TestSession session = new TestSession("0123456789"); open(session);
        long before = adapter.caretUpdatePostCount();
        // Hold the main looper for one turn while render snapshots arrive.
        // A slow UI frame must receive the latest selection, not 1000 tasks.
        onUi(() -> {
            for (int i = 0; i < 1000; i++) {
                session.caret = session.anchor = i % 11;
                adapter.updateCaret(session, null);
            }
            session.caret = session.anchor = 7;
            adapter.updateCaret(session, null);
            assertEquals(before + 1, adapter.caretUpdatePostCount());
        });
        settle();
        onUi(() -> {
            EditText editor = (EditText)adapter.getInputView();
            assertEquals(7, editor.getSelectionStart()); assertEquals(7, editor.getSelectionEnd());
        });
    }
    public void testIdleRenderSnapshotsDoNotScheduleNativeWork() {
        TestSession session = new TestSession("unchanged"); open(session);
        adapter.updateCaret(session, null); settle();
        long before = adapter.caretUpdatePostCount();
        for (int i = 0; i < 1000; i++) adapter.updateCaret(session, null);
        settle();
        assertEquals(before, adapter.caretUpdatePostCount());
        assertEquals("unchanged", session.text);
    }
    public void testSelectionOnlyChangesReuseNativeTextSnapshot() {
        TestSession session = new TestSession("long text remains unchanged while its cursor moves");
        InputConnection connection = open(session);
        long before = adapter.nativeTextSnapshotCount();
        for (int i = 0; i < 20; i++) {
            final int position = i;
            onUi(() -> connection.setSelection(position, position)); settle();
        }
        assertEquals("selection must not recopy the Android Editable", before, adapter.nativeTextSnapshotCount());
        onUi(() -> connection.commitText("!", 1)); settle();
        assertTrue(adapter.nativeTextSnapshotCount() > before);
        assertTrue(session.text.contains("!"));
    }
    public void testImmediateCursorRequestWaitsForFirstCaretAndReportsOnce() {
        TestSession session = new TestSession("cursor");
        InputConnection connection = open(session);
        long before = adapter.cursorAnchorReportCount();
        onUi(() -> assertTrue(connection.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE)));
        assertEquals("a caret is not available before the first Stage frame", before, adapter.cursorAnchorReportCount());
        onUi(() -> installStageCaretSnapshot());
        adapter.showKeyboard(session); settle();
        assertEquals("IMMEDIATE reports even without MONITOR", before + 1, adapter.cursorAnchorReportCount());
        adapter.showKeyboard(session); settle();
        assertEquals("a one-shot request stops after its first report", before + 1, adapter.cursorAnchorReportCount());
    }
    public void testReplacementConnectionDoesNotInheritCursorMonitoring() {
        TestSession session = new TestSession("cursor");
        InputConnection connection = open(session);
        onUi(() -> {
            installStageCaretSnapshot();
            assertTrue(connection.requestCursorUpdates(InputConnection.CURSOR_UPDATE_MONITOR));
        });
        long before = adapter.cursorAnchorReportCount();
        assertTrue(before > 0);
        onUi(() -> assertNotNull(adapter.getInputView().onCreateInputConnection(new EditorInfo())));
        adapter.showKeyboard(session); settle();
        assertEquals("the replacement IME chooses its own monitor mode", before, adapter.cursorAnchorReportCount());
    }
    private void installStageCaretSnapshot() {
        // These tests exercise Android's real InputConnection without a GL
        // Stage. Supply the immutable screen snapshot that Stage would publish.
        try {
            Class<?> type = Class.forName(UiAndroidTextInputAdapter.class.getName() + "$Caret");
            java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(float.class, float.class,
                float.class, float.class, int.class, int.class);
            constructor.setAccessible(true);
            java.lang.reflect.Field field = UiAndroidTextInputAdapter.class.getDeclaredField("caret");
            field.setAccessible(true);
            field.set(adapter, constructor.newInstance(10f, 20f, 11f, 40f, 100, 100));
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static final class TestSession implements UiTextInputAdapter.Session {
        volatile String text;
        volatile int caret, anchor, composingStart = -1, composingEnd = -1, updates;
        boolean password, visible, digitsOnly, autocorrect = true;
        Input.OnscreenKeyboardType type = Input.OnscreenKeyboardType.Default;
        TestSession(String text) { this.text = text; caret = anchor = text.length(); }
        @Override public Object getOwner() { return this; }
        @Override public String getText() { return text; }
        @Override public int getSelectionStart() { return Math.min(caret, anchor); }
        @Override public int getSelectionEnd() { return Math.max(caret, anchor); }
        @Override public int getCaretPosition() { return caret; }
        @Override public int getSelectionAnchor() { return anchor; }
        @Override public void update(String text, int caret, int anchor) { if (digitsOnly && !text.matches("[0-9]*")) return; this.text = text; this.caret = caret; this.anchor = anchor; updates++; }
        @Override public void updateComposition(String text, int caret, int anchor, int start, int end) { update(text, caret, anchor); composingStart = start; composingEnd = end; }
        @Override public void submit() { }
        @Override public void cancel() { }
        @Override public void closed() { }
        @Override public boolean isMultiline() { return false; }
        @Override public boolean isPassword() { return password; }
        @Override public boolean isPasswordVisible() { return visible; }
        @Override public Input.OnscreenKeyboardType getKeyboardType() { return type; }
        @Override public boolean isAutocorrectEnabled() { return autocorrect && !password; }
        @Override public int getMaxLength() { return Integer.MAX_VALUE; }
        @Override public String getPlaceholder() { return ""; }
    }
}
