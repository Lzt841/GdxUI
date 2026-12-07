package com.lzt841.gdxui;

import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.async.AsyncExecutor;

/** Single CPU-resource handoff; only the owner thread consumes or uploads a result. */
final class UiResourceLoadQueue<T extends Disposable> implements Disposable {
    interface Executor { void execute(Runnable task); }
    interface Load<T> { T load(); }

    static final class Result<T> {
        final T value;
        final Throwable failure;
        Result(T value, Throwable failure) { this.value = value; this.failure = failure; }
    }

    // Process-wide daemon, created only on the first submitted request. Using
    // libGDX's executor also preserves its synchronous GWT emulation.
    private static final class Worker {
        static final AsyncExecutor INSTANCE = new AsyncExecutor(1, "GdxUI-resource-loader");
    }

    private final Executor executor;
    private boolean loading, disposed;
    private Result<T> ready;

    UiResourceLoadQueue() { this(task -> Worker.INSTANCE.submit(() -> { task.run(); return null; })); }
    UiResourceLoadQueue(Executor executor) { this.executor = executor; }

    boolean submit(final Load<T> load, final Runnable requestRendering) {
        synchronized (this) {
            if (disposed || loading) return false;
            loading = true;
        }
        try {
            executor.execute(() -> {
                synchronized (UiResourceLoadQueue.this) { if (disposed) return; }
                T value = null;
                Throwable failure = null;
                try { value = load.load(); }
                catch (RuntimeException | Error error) { failure = error; }
                publish(new Result<T>(value, failure), requestRendering);
            });
        } catch (RuntimeException | Error rejected) {
            synchronized (this) {
                // A synchronous executor may have already published before a
                // wake-up callback failed. Never overwrite that owned resource.
                if (ready != null || disposed) return true;
            }
            publish(new Result<T>(null, rejected), requestRendering);
        }
        return true;
    }

    private void publish(Result<T> result, Runnable requestRendering) {
        boolean discard;
        synchronized (this) {
            discard = disposed;
            if (!discard) ready = result;
        }
        // Never wait for a decoder during dispose(). A result that completes
        // after disposal is freed by its worker, without any GL calls.
        if (discard) { if (result.value != null) result.value.dispose(); }
        else if (requestRendering != null) {
            try { requestRendering.run(); }
            catch (RuntimeException closedBackend) { /* The next owner update can still consume ready. */ }
        }
    }

    synchronized Result<T> poll() {
        Result<T> result = ready;
        if (result != null) { ready = null; loading = false; }
        return result;
    }

    synchronized boolean isLoading() { return loading; }
    synchronized boolean isReady() { return ready != null; }

    @Override public void dispose() {
        T abandoned;
        synchronized (this) {
            if (disposed) return;
            disposed = true; loading = false;
            abandoned = ready == null ? null : ready.value;
            ready = null;
        }
        if (abandoned != null) abandoned.dispose();
    }
}
