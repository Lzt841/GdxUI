package com.lzt841.ui.android;

import android.content.Intent;
import android.test.ActivityInstrumentationTestCase2;
import android.util.Log;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.lzt841.gdxui.qa.UiPerformanceScene;
import com.lzt841.gdxui.qa.UiTouchLatencyScene;
import com.lzt841.gdxui.qa.UiHotPathPerformanceScene;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Real EGL counters and visible-pixel equivalence, independent of device FPS. */
@SuppressWarnings("deprecation")
public final class AndroidUiPerformanceTest extends ActivityInstrumentationTestCase2<AndroidLauncher> {
    public AndroidUiPerformanceTest() { super(AndroidLauncher.class); }

    public void testSharedComponentsAvoidOffscreenDrawAndScrollRelayout() throws Exception {
        Intent intent = new Intent(Intent.ACTION_MAIN); intent.putExtra("gdxui.query", "Numeric inputs");
        setActivityIntent(intent); getActivity(); getInstrumentation().waitForIdleSync();
        CountDownLatch finished = new CountDownLatch(1); AtomicReference<Throwable> failure = new AtomicReference<>();
        Gdx.app.postRunnable(() -> {
            try {
                FileHandle output = new FileHandle(new java.io.File(getActivity().getExternalFilesDir(null), "ui-performance"));
                Log.i("GdxUiPerformance", new UiPerformanceScene(output).run());
            } catch (Throwable problem) { failure.set(problem); }
            finally { finished.countDown(); }
        });
        Gdx.graphics.requestRendering();
        assertTrue("Android shared performance QA timeout", finished.await(120, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError("Android UI performance regression", failure.get());
    }

    public void testLongPressUsesElapsedTimeAcrossClampedFrames() throws Exception {
        Intent intent = new Intent(Intent.ACTION_MAIN); intent.putExtra("gdxui.query", "Numeric inputs");
        setActivityIntent(intent); getActivity(); getInstrumentation().waitForIdleSync();
        CountDownLatch finished = new CountDownLatch(1); AtomicReference<Throwable> failure = new AtomicReference<>();
        Gdx.app.postRunnable(() -> {
            try {
                FileHandle output = new FileHandle(new java.io.File(getActivity().getExternalFilesDir(null), "ui-touch-latency"));
                Log.i("GdxUiPerformance", new UiTouchLatencyScene(output).run());
            } catch (Throwable problem) { failure.set(problem); }
            finally { finished.countDown(); }
        });
        Gdx.graphics.requestRendering();
        assertTrue("Android touch latency QA timeout", finished.await(120, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError("Android touch latency regression", failure.get());
    }

    public void testSharedTextChartAndLargeTableHotPaths() throws Exception {
        Intent intent = new Intent(Intent.ACTION_MAIN); intent.putExtra("gdxui.query", "Numeric inputs");
        setActivityIntent(intent); getActivity(); getInstrumentation().waitForIdleSync();
        CountDownLatch finished = new CountDownLatch(1); AtomicReference<Throwable> failure = new AtomicReference<>();
        Gdx.app.postRunnable(() -> {
            try {
                FileHandle output = new FileHandle(new java.io.File(getActivity().getExternalFilesDir(null), "ui-hot-path-performance"));
                Log.i("GdxUiPerformance", new UiHotPathPerformanceScene(output).run());
            } catch (Throwable problem) { failure.set(problem); }
            finally { finished.countDown(); }
        });
        Gdx.graphics.requestRendering();
        assertTrue("Android hot-path performance QA timeout", finished.await(240, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError("Android text/chart/table performance regression", failure.get());
    }
}
