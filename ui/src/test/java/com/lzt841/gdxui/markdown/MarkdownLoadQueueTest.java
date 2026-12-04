package com.lzt841.gdxui.markdown;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MarkdownLoadQueueTest {
    @Test void workerDoesNotPublishBeforePollingAndNewerRequestWins() {
        MarkdownLoadQueue queue = new MarkdownLoadQueue();
        List<Runnable> jobs = new ArrayList<Runnable>();
        int[] wakeups = {0};
        queue.submit("old", null, jobs::add, () -> wakeups[0]++);
        queue.submit("latest", null, jobs::add, () -> wakeups[0]++);
        jobs.get(1).run(); jobs.get(0).run();
        assertTrue(queue.isLoading());
        MarkdownLoadQueue.Result result = queue.poll();
        assertEquals("latest", result.document.source);
        assertNull(result.error); assertFalse(queue.isLoading());
        assertNull(queue.poll()); assertEquals(1, wakeups[0]);
    }

    @Test void cancellationInvalidatesAlreadyPreparedResultAndQueuedJob() {
        MarkdownLoadQueue queue = new MarkdownLoadQueue();
        List<Runnable> jobs = new ArrayList<Runnable>();
        queue.submit("ready", null, Runnable::run, null);
        queue.cancel(); assertNull(queue.poll());
        queue.submit("queued", null, jobs::add, null);
        queue.cancel(); jobs.get(0).run();
        assertNull(queue.poll()); assertFalse(queue.isLoading());
    }

    @Test void failureCanBeObservedAndNextRequestRecovers() {
        MarkdownLoadQueue queue = new MarkdownLoadQueue();
        MarkdownParser.Backend broken = new MarkdownParser.Backend() {
            @Override public List<MarkdownParser.Block> parse(String source) { throw new IllegalArgumentException("bad source"); }
            @Override public List<MarkdownParser.Span> inline(String source) { throw new AssertionError("not reached"); }
        };
        queue.submit("broken", broken, Runnable::run, null);
        MarkdownLoadQueue.Result failure = queue.poll();
        assertNull(failure.document); assertEquals("bad source", failure.error.getMessage());
        queue.submit("recovered", null, Runnable::run, null);
        assertEquals("recovered", queue.poll().document.source);
    }

    @Test void rejectedExecutorAndDisposalDoNotLeaveLoadingState() {
        MarkdownLoadQueue queue = new MarkdownLoadQueue();
        queue.submit("not scheduled", null, job -> { throw new IllegalStateException("executor closed"); }, null);
        assertEquals("executor closed", queue.poll().error.getMessage());
        List<Runnable> jobs = new ArrayList<Runnable>();
        queue.submit("pending", null, jobs::add, null);
        queue.dispose(); jobs.get(0).run();
        assertFalse(queue.isLoading()); assertNull(queue.poll());
        assertThrows(IllegalStateException.class, () -> queue.submit("late", null, Runnable::run, null));
    }

    @Test void runningOldParseCannotReplaceNewerCompletion() {
        MarkdownLoadQueue queue = new MarkdownLoadQueue();
        MarkdownParser.Backend superseded = new MarkdownParser.Backend() {
            @Override public List<MarkdownParser.Block> parse(String source) {
                queue.submit("newer", null, Runnable::run, null);
                return MarkdownParser.parsePortable(source);
            }
            @Override public List<MarkdownParser.Span> inline(String source) { return MarkdownParser.inlinePortable(source); }
        };
        queue.submit("old running job", superseded, Runnable::run, null);
        assertEquals("newer", queue.poll().document.source);
    }
}
