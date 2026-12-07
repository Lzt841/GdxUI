package com.lzt841.gdxui.android;

import android.app.Activity;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.utils.Disposable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Connects Android system back to the active libGDX input processor and supplies
 * the Activity's normal back action when the UI leaves the event unhandled.
 *
 * <p>Install after the application's input processor is configured, normally
 * from the render thread after {@code UiApplication.create()}. libGDX 1.14
 * forwards Android 13+ predictive back through that processor when BACK is
 * caught; older Android versions deliver the hardware key through the same
 * input path. The handler routes back to the existing input chain on libGDX's
 * render thread, then calls the Activity fallback only if that chain leaves it
 * unhandled. This keeps predictive back from dispatching Scene2D events on the
 * Android UI thread.</p>
 *
 * <p>Dispose this handler before replacing or disposing the libGDX input
 * processor. An unhandled event calls {@link Activity#onBackPressed()} on the
 * Android UI thread by default. Applications may replace that behavior with
 * {@link #fallback(Runnable)}.</p>
 */
public final class UiAndroidBackHandler implements Disposable {
    private final Activity activity;
    private final Application application;
    private final Input input;
    private final Thread renderThread = Thread.currentThread();
    private final AtomicBoolean fallbackQueued = new AtomicBoolean();
    private final AtomicBoolean backDispatchQueued = new AtomicBoolean();
    private final InputProcessor backRouter = new InputAdapter() {
        @Override public boolean keyDown(int keycode) {
            if (keycode != Input.Keys.BACK || disposed) return false;
            dispatchBack();
            return true;
        }
    };
    private volatile Runnable fallback;
    private volatile boolean disposed;
    private boolean previousCatchBack;
    private InputProcessor previousProcessor;
    private InputMultiplexer installedProcessor;

    public UiAndroidBackHandler(Activity activity) {
        if (activity == null) throw new IllegalArgumentException("Activity is required");
        if (Gdx.input == null || Gdx.app == null)
            throw new IllegalStateException("Install the Android back handler after libGDX initializes");
        this.activity = activity;
        application = Gdx.app;
        input = Gdx.input;
        fallback = new Runnable() {
            @Override public void run() { UiAndroidBackHandler.this.activity.onBackPressed(); }
        };
    }

    /** Installs once and keeps the existing processor and key-catch setting for restoration. */
    public UiAndroidBackHandler install() {
        if (disposed) throw new IllegalStateException("The Android back handler is disposed");
        if (installedProcessor != null) return this;
        previousProcessor = input.getInputProcessor();
        previousCatchBack = input.isCatchKey(Input.Keys.BACK);
        InputMultiplexer multiplexer = new InputMultiplexer();
        // libGDX 1.14 invokes this chain directly from Android's UI thread for
        // predictive back. Put the small router first so the full application
        // input chain runs on the thread that created this handler.
        multiplexer.addProcessor(backRouter);
        if (previousProcessor != null) multiplexer.addProcessor(previousProcessor);
        installedProcessor = multiplexer;
        input.setCatchKey(Input.Keys.BACK, true);
        input.setInputProcessor(multiplexer);
        return this;
    }

    /** Replaces the default Activity back action. The callback runs on Android's UI thread. */
    public UiAndroidBackHandler fallback(Runnable action) {
        if (action == null) throw new IllegalArgumentException("Back fallback is required");
        if (disposed) throw new IllegalStateException("The Android back handler is disposed");
        fallback = action;
        return this;
    }

    private void dispatchBack() {
        if (Thread.currentThread() == renderThread) {
            dispatchBackOnRenderThread();
            return;
        }
        if (!backDispatchQueued.compareAndSet(false, true)) return;
        application.postRunnable(new Runnable() {
            @Override public void run() {
                try { if (!disposed) dispatchBackOnRenderThread(); }
                finally { backDispatchQueued.set(false); }
            }
        });
    }

    private void dispatchBackOnRenderThread() {
        InputProcessor processor = previousProcessor;
        if (processor != null && processor.keyDown(Input.Keys.BACK)) return;
        queueFallback();
    }

    private void queueFallback() {
        if (!fallbackQueued.compareAndSet(false, true)) return;
        Runnable action = fallback;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    if (!disposed && !activity.isFinishing() && action != null) action.run();
                } finally {
                    fallbackQueued.set(false);
                }
            }
        });
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        fallbackQueued.set(false);
        backDispatchQueued.set(false);
        if (installedProcessor == null) return;
        if (input.getInputProcessor() == installedProcessor) input.setInputProcessor(previousProcessor);
        input.setCatchKey(Input.Keys.BACK, previousCatchBack);
        installedProcessor = null;
        previousProcessor = null;
        fallback = null;
    }
}
