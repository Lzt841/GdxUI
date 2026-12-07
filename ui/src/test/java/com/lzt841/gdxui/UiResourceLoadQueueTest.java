package com.lzt841.gdxui;

import com.badlogic.gdx.utils.Disposable;
import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiResourceLoadQueueTest {
    private static final class Resource implements Disposable {
        int disposals;
        @Override public void dispose() { disposals++; }
    }

    @Test void submissionDoesNoWorkOnOwnerAndAllowsOnlyOnePreparedResource() {
        ArrayDeque<Runnable> work = new ArrayDeque<Runnable>();
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(work::add);
        AtomicInteger loads = new AtomicInteger(), wakes = new AtomicInteger();
        Resource resource = new Resource();
        assertTrue(queue.submit(() -> { loads.incrementAndGet(); return resource; }, wakes::incrementAndGet));
        assertEquals(0, loads.get());
        assertTrue(queue.isLoading());
        assertNull(queue.poll());
        assertFalse(queue.submit(Resource::new, null));
        work.remove().run();
        assertFalse(queue.submit(Resource::new, null), "A ready decoded image still occupies the slot");
        assertEquals(1, loads.get()); assertEquals(1, wakes.get());
        UiResourceLoadQueue.Result<Resource> result = queue.poll();
        assertSame(resource, result.value); assertNull(result.failure);
        assertFalse(queue.isLoading()); assertNull(queue.poll());
        queue.dispose();
        assertEquals(0, resource.disposals, "poll transfers ownership to the render thread");
        resource.dispose();
    }

    @Test void disposeReleasesAnUnconsumedResultExactlyOnce() {
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(Runnable::run);
        Resource resource = new Resource();
        queue.submit(() -> resource, null);
        queue.dispose(); queue.dispose();
        assertEquals(1, resource.disposals); assertNull(queue.poll());
        assertFalse(queue.isLoading()); assertFalse(queue.submit(Resource::new, null));
    }

    @Test void disposeBeforeWorkerStartsSkipsDecoding() {
        ArrayDeque<Runnable> work = new ArrayDeque<Runnable>();
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(work::add);
        AtomicInteger loads = new AtomicInteger(), wakes = new AtomicInteger();
        queue.submit(() -> { loads.incrementAndGet(); return new Resource(); }, wakes::incrementAndGet);
        queue.dispose(); work.remove().run();
        assertEquals(0, loads.get()); assertEquals(0, wakes.get()); assertNull(queue.poll());
    }

    @Test void disposeDuringDecodeDoesNotWaitAndWorkerReleasesLateResult() throws Exception {
        CountDownLatch started = new CountDownLatch(1), finish = new CountDownLatch(1), done = new CountDownLatch(1);
        AtomicInteger wakes = new AtomicInteger();
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(task -> {
            Thread worker = new Thread(() -> { try { task.run(); } finally { done.countDown(); } });
            worker.setDaemon(true); worker.start();
        });
        Resource resource = new Resource();
        try {
            queue.submit(() -> {
                started.countDown();
                try { if (!finish.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Test worker timed out"); }
                catch (InterruptedException error) { throw new IllegalStateException(error); }
                return resource;
            }, wakes::incrementAndGet);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            queue.dispose();
            assertFalse(queue.isLoading()); assertEquals(1, done.getCount());
        } finally { finish.countDown(); }
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(1, resource.disposals); assertEquals(0, wakes.get()); assertNull(queue.poll());
    }

    @Test void failuresAndMissingFilesCanBeConsumedAndRetried() {
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(Runnable::run);
        IllegalStateException failure = new IllegalStateException("decode failed");
        queue.submit(() -> { throw failure; }, null);
        assertSame(failure, queue.poll().failure);
        assertTrue(queue.submit(() -> null, null));
        UiResourceLoadQueue.Result<Resource> missing = queue.poll();
        assertNotNull(missing); assertNull(missing.value); assertNull(missing.failure);
        assertTrue(queue.submit(Resource::new, null));
        queue.dispose();
    }

    @Test void rejectedExecutionBecomesARetryableResult() {
        IllegalStateException failure = new IllegalStateException("executor rejected");
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(task -> { throw failure; });
        AtomicInteger wakes = new AtomicInteger();
        assertTrue(queue.submit(Resource::new, wakes::incrementAndGet));
        assertSame(failure, queue.poll().failure); assertFalse(queue.isLoading()); assertEquals(1, wakes.get());
        queue.dispose();
    }

    @Test void aFailedWakeDoesNotOverwriteOrLeakThePreparedResource() {
        UiResourceLoadQueue<Resource> queue = new UiResourceLoadQueue<Resource>(Runnable::run);
        Resource resource = new Resource();
        queue.submit(() -> resource, () -> { throw new IllegalStateException("Window closed"); });
        UiResourceLoadQueue.Result<Resource> result = queue.poll();
        assertSame(resource, result.value); assertNull(result.failure);
        resource.dispose(); queue.dispose(); assertEquals(1, resource.disposals);
    }
}
