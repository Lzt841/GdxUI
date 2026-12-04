package com.lzt841.gdxui.markdown;

/** Latest-request-wins handoff. The worker only prepares CPU data; the view polls on its own thread. */
final class MarkdownLoadQueue {
    interface Executor { void execute(Runnable task); }
    static final class Result {
        final MarkdownDocument document;
        final RuntimeException error;
        Result(MarkdownDocument document, RuntimeException error) { this.document = document; this.error = error; }
    }
    private long revision;
    private boolean loading, disposed;
    private Result ready;

    void submit(final String source, final MarkdownParser.Backend backend, Executor executor, final Runnable requestRendering) {
        if (executor == null) throw new IllegalArgumentException("executor cannot be null");
        final long ticket;
        synchronized (this) {
            if (disposed) throw new IllegalStateException("Markdown view has been disposed");
            ticket = ++revision; ready = null; loading = true;
        }
        try {
            executor.execute(() -> {
                synchronized (MarkdownLoadQueue.this) { if (disposed || ticket != revision) return; }
                Result result;
                try { result = new Result(MarkdownDocument.parse(source, backend), null); }
                catch (RuntimeException error) { result = new Result(null, error); }
                synchronized (MarkdownLoadQueue.this) {
                    if (disposed || ticket != revision) return;
                    ready = result;
                }
                // UiContext.requestRendering is thread-safe and does not mutate Scene2D.
                if (requestRendering != null) requestRendering.run();
            });
        } catch (RuntimeException error) {
            synchronized (this) { if (!disposed && ticket == revision) ready = new Result(null, error); }
            if (requestRendering != null) requestRendering.run();
        }
    }

    synchronized Result poll() {
        Result result = ready;
        if (result != null) { ready = null; loading = false; }
        return result;
    }
    synchronized boolean isLoading() { return loading; }
    synchronized void cancel() { revision++; loading = false; ready = null; }
    synchronized void dispose() { cancel(); disposed = true; }
}
