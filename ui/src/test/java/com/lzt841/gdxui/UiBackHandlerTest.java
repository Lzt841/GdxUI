package com.lzt841.gdxui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.widget.UiMultiSelect;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** System-back routing against the real UiStage stack, without a GL context. */
class UiBackHandlerTest {
    private Application previousApp;
    private Graphics previousGraphics;
    private Input previousInput;
    private Files previousFiles;

    @BeforeEach void installBackend() {
        previousApp = Gdx.app; previousGraphics = Gdx.graphics; previousInput = Gdx.input; previousFiles = Gdx.files;
        Gdx.app = null;
        Gdx.graphics = proxy(Graphics.class, (method, args) ->
            method.equals("getWidth") || method.equals("getHeight") ? 800 : null);
        Gdx.input = null;
        Gdx.files = proxy(Files.class, (method, args) -> null);
    }

    @AfterEach void restoreBackend() {
        Gdx.app = previousApp; Gdx.graphics = previousGraphics; Gdx.input = previousInput; Gdx.files = previousFiles;
    }

    @Test void backDismissesTheTopContextMenuBeforeItsOwningDialog() {
        Fixture f = new Fixture();
        UiOverlays.Dialog dialog = f.ui.overlays().dialog("Details", "Message", null, "Continue", null);
        UiOverlays.ContextMenu menu = f.ui.overlays().contextMenu(40, 180,
            UiOverlays.MenuItem.action("Open", () -> fail("Back must not execute a menu item")));

        assertTrue(f.stage.back());
        assertEquals(0, f.ui.overlays().contextMenuCount());
        assertSame(f.stage, dialog.getStage());
        assertEquals(1, f.ui.overlays().dialogCount());
        assertNull(menu.getStage());
        assertTrue(f.stage.back());
        assertEquals(0, f.ui.overlays().dialogCount());
    }

    @Test void backCancelsMultiSelectDraftBeforeDismissesParentDialog() {
        Fixture f = new Fixture();
        UiMultiSelect select = new UiMultiSelect(f.ui).items(
            new UiMultiSelect.Option("one", "One"), new UiMultiSelect.Option("two", "Two"));
        UiOverlays.Dialog dialog = f.ui.overlays().dialog("Filters", null, select, "Apply", null);
        select.open(); select.toggleDraft("one");
        UiTextField query = select.getQueryField();
        query.requestNativeInput();

        assertTrue(f.stage.back());
        assertFalse(select.isOpen());
        assertTrue(select.getSelectedKeys().isEmpty(), "System back discards draft selections");
        assertEquals(Collections.emptyList(), select.getSelectedKeys());
        assertFalse(f.adapter.isOpenFor(query), "The popup close also retires its native query session");
        assertTrue(f.stage.getKeyboardFocus().isDescendantOf(dialog));
        assertEquals(1, f.ui.overlays().dialogCount());
        assertTrue(f.stage.back());
        assertEquals(0, f.ui.overlays().dialogCount());
    }

    @Test void stalePopupBackCannotCloseItsReplacement() throws Exception {
        Fixture f = new Fixture();
        UiMultiSelect select = new UiMultiSelect(f.ui).items(new UiMultiSelect.Option("one", "One"));
        f.stage.addActor(select); select.open();
        Object stale = popup(select);
        assertTrue(f.stage.back());
        select.open();
        Object current = popup(select);

        assertNotSame(stale, current);
        assertFalse(((UiBackHandler)stale).onBack());
        assertTrue(select.isOpen());
        assertTrue(f.stage.back());
        assertFalse(select.isOpen());
    }

    @Test void aPopupFocusLossVetoConsumesBackWithoutClosingItsOwnerOrLosingDraft() {
        Fixture f = new Fixture();
        UiMultiSelect select = new UiMultiSelect(f.ui).items(new UiMultiSelect.Option("one", "One"));
        UiOverlays.Dialog dialog = f.ui.overlays().dialog("Filters", null, select, "Apply", null);
        select.open(); select.toggleDraft("one");
        select.getQueryField().addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (!focused) event.cancel();
            }
        });
        AtomicInteger applicationBack = new AtomicInteger();
        f.stage.onBack(() -> { applicationBack.incrementAndGet(); return true; });

        assertTrue(f.stage.back());
        assertTrue(select.isOpen(), "A focus-loss veto preserves the active popup");
        assertEquals(Collections.singletonList("one"), select.getDraftKeys());
        assertEquals(1, f.ui.overlays().dialogCount());
        assertSame(f.stage, dialog.getStage());
        assertSame(select.getQueryField(), f.stage.getKeyboardFocus());
        assertEquals(0, applicationBack.get(), "The handled popup action cannot fall through");
    }

    @Test void nativeEditorConsumesBackBeforeApplicationFallback() {
        Fixture f = new Fixture();
        UiTextField field = new UiTextField(f.ui).text("draft");
        f.stage.addActor(field); assertTrue(f.stage.setKeyboardFocus(field)); field.requestNativeInput();
        AtomicInteger applicationBack = new AtomicInteger();
        f.stage.onBack(() -> { applicationBack.incrementAndGet(); return true; });

        assertTrue(f.stage.back());
        assertFalse(f.adapter.isOpenFor(field));
        assertNull(f.stage.getKeyboardFocus());
        assertEquals(0, applicationBack.get());
        assertTrue(f.stage.back());
        assertEquals(1, applicationBack.get());
    }

    @Test void aPlatformThreadBackIsDeferredUntilTheStageOwnerThread() throws Exception {
        Fixture f = new Fixture();
        AtomicReference<Runnable> posted = new AtomicReference<Runnable>();
        Gdx.app = proxy(Application.class, (method, args) -> {
            if (method.equals("postRunnable")) { posted.set((Runnable)args[0]); return null; }
            return null;
        });
        AtomicInteger applicationBack = new AtomicInteger();
        f.stage.onBack(() -> { applicationBack.incrementAndGet(); return true; });
        AtomicReference<Boolean> consumed = new AtomicReference<Boolean>();
        Thread platformThread = new Thread(() -> consumed.set(f.stage.back()), "android-ui-test");
        platformThread.start(); platformThread.join();

        assertEquals(Boolean.TRUE, consumed.get());
        assertEquals(0, applicationBack.get(), "The Android callback thread cannot touch Stage actors");
        assertNotNull(posted.get());
        posted.get().run();
        assertEquals(1, applicationBack.get());
    }

    @Test void aNullInputAdapterDoesNotBlockApplicationBack() {
        Fixture f = new Fixture(); f.ui.setTextInputAdapter(null);
        AtomicInteger applicationBack = new AtomicInteger();
        f.stage.onBack(() -> { applicationBack.incrementAndGet(); return true; });
        assertTrue(f.stage.keyDown(Input.Keys.BACK));
        assertEquals(1, applicationBack.get());
    }

    @Test void queuedPlatformBackCannotReachADisposedStage() throws Exception {
        Fixture f = new Fixture();
        AtomicReference<Runnable> posted = new AtomicReference<Runnable>();
        Gdx.app = proxy(Application.class, (method, args) -> {
            if (method.equals("postRunnable")) posted.set((Runnable)args[0]);
            return null;
        });
        AtomicInteger applicationBack = new AtomicInteger();
        f.stage.onBack(() -> { applicationBack.incrementAndGet(); return true; });
        Thread platformThread = new Thread(f.stage::back, "android-ui-disposed-stage-test");
        platformThread.start(); platformThread.join();
        assertNotNull(posted.get());
        f.stage.dispose();
        posted.get().run();
        assertEquals(0, applicationBack.get());
        assertFalse(f.stage.back());
    }

    private static Object popup(UiMultiSelect select) throws Exception {
        Field field = UiMultiSelect.class.getDeclaredField("popup"); field.setAccessible(true); return field.get(select);
    }

    private interface Call { Object invoke(String method, Object[] args); }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, Call call) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (instance, method, args) -> {
            Object value = call.invoke(method.getName(), args);
            if (value != null) return value;
            Class<?> result = method.getReturnType();
            if (result == boolean.class) return false; if (result == int.class) return 0;
            if (result == long.class) return 0L; if (result == float.class) return 0f;
            if (result == double.class) return 0d; return null;
        });
    }

    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create();
        final RecordingInputAdapter adapter = new RecordingInputAdapter();
        final UiStage stage;
        Fixture() {
            ui.setTextInputAdapter(adapter);
            Viewport viewport = new Viewport() {
                @Override public void update(int width, int height, boolean centerCamera) {
                    setScreenBounds(0, 0, width, height); setWorldSize(width, height);
                }
            };
            viewport.setCamera(new OrthographicCamera()); viewport.update(800, 600, true);
            Batch batch = proxy(Batch.class, (method, args) -> null);
            Graphics previous = Gdx.graphics;
            Gdx.graphics = proxy(Graphics.class, (method, args) ->
                method.equals("getWidth") || method.equals("getHeight") ? 800 : null);
            try { stage = new UiStage(ui, viewport, batch); }
            finally { Gdx.graphics = previous; }
            stage.setActionsRequestRendering(false);
        }
    }

    private static final class RecordingInputAdapter implements UiTextInputAdapter {
        private Session active;
        @Override public void open(Session session) { active = session; }
        @Override public boolean isOpenFor(Object owner) { return active != null && active.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { active = null; }
    }
}
