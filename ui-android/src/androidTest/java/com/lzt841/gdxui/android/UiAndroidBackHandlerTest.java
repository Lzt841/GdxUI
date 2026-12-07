package com.lzt841.gdxui.android;

import android.content.Intent;
import android.test.InstrumentationTestCase;
import android.view.KeyEvent;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;

import java.lang.reflect.Proxy;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

/** Android host and render-queue checks for GdxUI's system-back bridge. */
@SuppressWarnings("deprecation")
public final class UiAndroidBackHandlerTest extends InstrumentationTestCase {
    private UiAndroidInputTestActivity activity;
    private Application oldApplication;
    private Input oldInput;
    private final ConcurrentLinkedQueue<Runnable> renderQueue = new ConcurrentLinkedQueue<>();
    private final AtomicReference<InputProcessor> currentProcessor = new AtomicReference<>();
    private final boolean[] caughtBack = {false};

    @Override protected void setUp() throws Exception {
        super.setUp();
        oldApplication = Gdx.app;
        oldInput = Gdx.input;
        Intent intent = new Intent(getInstrumentation().getContext(), UiAndroidInputTestActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity = (UiAndroidInputTestActivity)getInstrumentation().startActivitySync(intent);
        Gdx.app = proxy(Application.class, (method, args) -> {
            if (method.equals("postRunnable")) { renderQueue.add((Runnable)args[0]); return null; }
            return null;
        });
        Gdx.input = proxy(Input.class, (method, args) -> {
            if (method.equals("getInputProcessor")) return currentProcessor.get();
            if (method.equals("setInputProcessor")) { currentProcessor.set((InputProcessor)args[0]); return null; }
            if (method.equals("isCatchKey")) return ((Integer)args[0]) == Input.Keys.BACK && caughtBack[0];
            if (method.equals("setCatchKey")) { if ((Integer)args[0] == Input.Keys.BACK) caughtBack[0] = (Boolean)args[1]; return null; }
            return null;
        });
    }

    @Override protected void tearDown() throws Exception {
        getInstrumentation().runOnMainSync(activity::finish);
        Gdx.app = oldApplication;
        Gdx.input = oldInput;
        super.tearDown();
    }

    public void testConsumedStageBackNeverRunsActivityFallbackAndRestoresInputState() {
        final int[] previousCalls = {0};
        InputProcessor stage = new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (keycode != Input.Keys.BACK) return false;
                previousCalls[0]++;
                return true;
            }
        };
        currentProcessor.set(stage);
        UiAndroidBackHandler handler = new UiAndroidBackHandler(activity).install();
        assertTrue(caughtBack[0]);
        assertTrue(currentProcessor.get().keyDown(Input.Keys.BACK));
        runRenderQueue();
        assertEquals(1, previousCalls[0]);
        assertEquals(0, activity.backCalls);

        handler.dispose();
        assertSame(stage, currentProcessor.get());
        assertFalse(caughtBack[0]);
    }

    public void testUnhandledBackRunsActivityFallbackOnMainThreadAfterRenderDispatch() {
        InputProcessor stage = new InputAdapter() {
            @Override public boolean keyDown(int keycode) { return false; }
        };
        currentProcessor.set(stage);
        UiAndroidBackHandler handler = new UiAndroidBackHandler(activity).install();
        InputProcessor installed = currentProcessor.get();
        assertNotSame(stage, installed);

        assertTrue(installed.keyDown(Input.Keys.BACK));
        assertEquals(0, activity.backCalls);
        runRenderQueue();
        getInstrumentation().waitForIdleSync();
        assertEquals(1, activity.backCalls);

        handler.dispose();
    }

    public void testPlatformThreadBackCallsTheInputChainOnlyFromTheRenderQueue() {
        AtomicInteger observed = new AtomicInteger();
        currentProcessor.set(new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.BACK) { observed.incrementAndGet(); return true; }
                return false;
            }
        });
        UiAndroidBackHandler handler = new UiAndroidBackHandler(activity).install();
        InputProcessor installed = currentProcessor.get();

        getInstrumentation().runOnMainSync(() -> assertTrue(installed.keyDown(Input.Keys.BACK)));
        assertEquals(0, observed.get());
        runRenderQueue();
        assertEquals(1, observed.get());
        assertEquals(0, activity.backCalls);
        handler.dispose();
    }

    public void testCustomFallbackRunsOnUiThreadAndPendingFallbackDiesWithHandler() {
        currentProcessor.set(new InputAdapter());
        UiAndroidBackHandler handler = new UiAndroidBackHandler(activity).install();
        final boolean[] onUiThread = {false};
        final AtomicInteger calls = new AtomicInteger();
        handler.fallback(() -> {
            onUiThread[0] = android.os.Looper.myLooper() == android.os.Looper.getMainLooper();
            calls.incrementAndGet();
        });
        assertTrue(currentProcessor.get().keyDown(Input.Keys.BACK));
        runRenderQueue();
        getInstrumentation().waitForIdleSync();
        assertTrue(onUiThread[0]);
        assertEquals(1, calls.get());

        assertTrue(currentProcessor.get().keyDown(Input.Keys.BACK));
        handler.dispose();
        runRenderQueue();
        getInstrumentation().waitForIdleSync();
        assertEquals(1, calls.get());
        assertFalse(caughtBack[0]);
    }

    public void testLegacyAndroidKeyDispatchUsesTheSameInputProcessorRoute() {
        AtomicInteger observed = new AtomicInteger();
        currentProcessor.set(new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.BACK) { observed.incrementAndGet(); return true; }
                return false;
            }
        });
        UiAndroidBackHandler handler = new UiAndroidBackHandler(activity).install();
        getInstrumentation().runOnMainSync(() -> {
            activity.surface.setFocusableInTouchMode(true);
            activity.surface.setOnKeyListener((view, keyCode, event) -> {
                if (keyCode != KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                    currentProcessor.get().keyDown(Input.Keys.BACK);
                return caughtBack[0];
            });
            activity.surface.requestFocus();
            assertTrue(activity.surface.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)));
        });
        runRenderQueue();
        assertEquals(1, observed.get());
        assertEquals(0, activity.backCalls);
        handler.dispose();
    }

    private void runRenderQueue() {
        for (Runnable task; (task = renderQueue.poll()) != null;) task.run();
    }

    private interface Call { Object result(String method, Object[] args); }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Call call) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (instance, method, args) -> {
            Object value = call.result(method.getName(), args);
            return value == null ? defaultValue(method.getReturnType()) : value;
        });
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }
}
