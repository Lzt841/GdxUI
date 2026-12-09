package com.lzt841.ui.android;

import android.content.Intent;
import android.test.ActivityInstrumentationTestCase2;
import android.util.Log;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.lzt841.gdxui.qa.UiPerformanceScene;
import com.lzt841.gdxui.qa.UiTouchLatencyScene;
import com.lzt841.gdxui.qa.UiHotPathPerformanceScene;
import com.lzt841.gdxui.qa.UiFontAtlasBatchQa;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Real EGL counters and visible-pixel equivalence, independent of device FPS. */
@SuppressWarnings("deprecation")
public final class AndroidUiPerformanceTest extends ActivityInstrumentationTestCase2<AndroidLauncher> {
    public AndroidUiPerformanceTest() { super(AndroidLauncher.class); }

    public void testSharedComponentsAvoidOffscreenDrawAndScrollRelayout() throws Exception {
        runGlFixture("ui-performance", 120, output -> new UiPerformanceScene(output).run());
    }

    public void testLongPressUsesElapsedTimeAcrossClampedFrames() throws Exception {
        runGlFixture("ui-touch-latency", 120, output -> new UiTouchLatencyScene(output).run());
    }

    public void testSharedTextChartAndLargeTableHotPaths() throws Exception {
        // A slow EGL backend may take minutes to finish all four workloads. Release
        // the render thread between them; a timeout applies to the active configuration.
        AndroidLauncher activity = startFixtureActivity();
        for (boolean dark : new boolean[] {false, true}) {
            for (float scale : new float[] {1, 1.3f}) {
                String path = "ui-hot-path-performance/" + (dark ? "dark-" : "light-") + (scale == 1 ? "100" : "130");
                runGlFixture(activity, path, 240, output -> new UiHotPathPerformanceScene(output).run(dark, scale));
            }
        }
    }

    public void testMixedFontAtlasBatching() throws Exception {
        runGlFixture("ui-font-atlas", 120, UiFontAtlasBatchQa::run);
    }

    private interface GlFixture { String run(FileHandle output); }

    private AndroidLauncher startFixtureActivity() {
        Intent intent = new Intent(Intent.ACTION_MAIN); intent.putExtra("gdxui.query", "Numeric inputs");
        setActivityIntent(intent);
        AndroidLauncher activity = getActivity(); getInstrumentation().waitForIdleSync();
        return activity;
    }

    private void runGlFixture(String name, int timeoutSeconds, GlFixture fixture) throws Exception {
        runGlFixture(startFixtureActivity(), name, timeoutSeconds, fixture);
    }

    private void runGlFixture(AndroidLauncher activity, String name, int timeoutSeconds, GlFixture fixture) throws Exception {
        CountDownLatch finished = new CountDownLatch(1); AtomicReference<Throwable> failure = new AtomicReference<>();
        Gdx.app.postRunnable(() -> {
            try {
                FileHandle output = new FileHandle(new java.io.File(activity.getExternalFilesDir(null), name));
                Log.i("GdxUiPerformance", fixture.run(output));
            } catch (Throwable problem) { failure.set(problem); }
            finally { finished.countDown(); }
        });
        Gdx.graphics.requestRendering();
        assertTrue("Android " + name + " timeout", finished.await(timeoutSeconds, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError("Android " + name + " regression", failure.get());
    }
}
