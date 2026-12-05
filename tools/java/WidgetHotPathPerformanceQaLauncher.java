import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiBadge;
import com.lzt841.gdxui.widget.UiColorPicker;
import com.lzt841.gdxui.widget.UiDateTime;
import com.lzt841.gdxui.widget.UiDateTimePicker;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTimeline;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.Locale;

/** Actual framebuffer equivalence and GL counters; desktop evidence, not native mobile FPS. */
public final class WidgetHotPathPerformanceQaLauncher extends ApplicationAdapter {
    private static final int WIDTH = 640, HEIGHT = 760;
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private UiContext ui;
    private UiStage stage;
    private GLProfiler profiler;
    private FrameBuffer framebuffer;
    private UiTimeline timeline;
    private UiScrollPane pane;
    private Group transformed;
    private int comparisons;

    private WidgetHotPathPerformanceQaLauncher(String path) { output = new FileHandle(path); }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI widget hot-path performance QA"); config.setWindowedMode(WIDTH, HEIGHT);
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(60);
        new Lwjgl3Application(new WidgetHotPathPerformanceQaLauncher(args[0]), config);
    }

    @Override public void create() {
        output.mkdirs();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(WIDTH, HEIGHT, true);
        profiler = new GLProfiler(Gdx.graphics);
        framebuffer = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
        report.append("Actual GL timeline workload, ").append(WIDTH).append('x').append(HEIGHT)
            .append("; uncullled controls and culled results use the same scene, fonts and scissor.\n")
            .append("CPU samples describe this desktop process only; pixel/counter checks are regression gates.\n");
        try {
            framebuffer.begin();
            try {
                for (boolean dark : new boolean[]{false, true}) {
                    ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                    for (int scenario = 0; scenario < 3; scenario++) {
                        build(scenario);
                        for (int position = 0; position < 3; position++) compare(dark, scenario, position);
                    }
                }
                idleScheduling();
                check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "No GL error is permitted");
            } finally { framebuffer.end(); }
            report.append("PASS ").append(comparisons).append(" full-frame pixel comparisons; all visible pixels identical.\n");
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.print(report); System.out.println("WIDGET_HOT_PATH_PERFORMANCE_QA_OK");
            Gdx.app.exit();
        } catch (RuntimeException | AssertionError error) {
            report.append("FAIL ").append(error).append('\n');
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            throw error;
        }
    }

    private void build(int scenario) {
        stage.clear(); transformed = null;
        timeline = new UiTimeline(ui);
        timeline.setWidth(scenario == 2 ? WIDTH - 140 : WIDTH - 64);
        if (scenario == 1) {
            StringBuilder longDescription = new StringBuilder();
            for (int i = 0; i < 2400; i++) longDescription.append("Long retained description line ").append(i).append(".\n");
            timeline.addEvent("09:00", "One event with a very long wrapped description", longDescription.toString(), UiBadge.Tone.ACCENT);
        } else {
            for (int i = 0; i < 1000; i++) timeline.addEvent("09:00", "Retained event " + i,
                "A short description used for identical visible pixels.", i % 2 == 0 ? UiBadge.Tone.SUCCESS : UiBadge.Tone.ACCENT);
        }
        timeline.setHeight(timeline.getPrefHeight());
        if (scenario == 2) {
            Group content = new Group(); content.setTransform(false);
            content.setSize(WIDTH - 64, timeline.getHeight());
            transformed = new Group(); transformed.setBounds(38, 0, timeline.getWidth(), timeline.getHeight());
            transformed.setScale(1.08f, .91f); transformed.setRotation(7);
            transformed.addActor(timeline); content.addActor(transformed);
            pane = new UiScrollPane(ui, content);
        } else pane = new UiScrollPane(ui, timeline);
        pane.setBounds(32, 24, WIDTH - 64, HEIGHT - 104);
        pane.setScrollingDisabled(true, false); pane.setFadeScrollBars(false); pane.setSmoothScrolling(false);
        stage.addActor(pane);
        UiDateTimePicker date = new UiDateTimePicker(ui, new UiDateTime(2026, 12, 5, 9, 7));
        date.setBounds(32, HEIGHT - 60, 310, 36); stage.addActor(date);
        UiColorPicker color = new UiColorPicker(ui, new Color(.5f, .25f, 1, .75f));
        color.setBounds(366, HEIGHT - 60, 240, 36); stage.addActor(color);
        pane.validate();
        timeline.setViewportCullingEnabled(false);
        for (int warm = 0; warm < 32; warm++) {
            renderScene();
            if (warm >= 8 && ui.fonts().pendingGlyphCount() == 0) break;
        }
        check(ui.fonts().pendingGlyphCount() == 0, "Warmup must finish loading the workload's glyphs");
    }

    private void compare(boolean dark, int scenario, int position) {
        String name = (dark ? "dark/" : "light/") + (scenario == 0 ? "thousand-events" : scenario == 1 ? "long-description" : "transformed-parent")
            + (position == 0 ? "-top" : position == 1 ? "-middle" : "-bottom");
        pane.setScrollPercentY(position * .5f); pane.updateVisualScroll();
        if (transformed != null) transformed.setOrigin(transformed.getWidth() * .5f,
            transformed.getHeight() - pane.getVisualScrollY() - pane.getHeight() * .5f);
        timeline.setViewportCullingEnabled(false); renderScene();
        profiler.enable(); profiler.reset();
        long start = System.nanoTime(); renderScene(); long fullNanos = System.nanoTime() - start;
        long fullVertices = (long)profiler.getVertexCount().total;
        int fullDrawCalls = profiler.getDrawCalls(); profiler.disable();
        Pixmap expected = capture();
        timeline.setViewportCullingEnabled(true); renderScene();
        profiler.enable(); profiler.reset();
        start = System.nanoTime(); renderScene(); long culledNanos = System.nanoTime() - start;
        long culledVertices = (long)profiler.getVertexCount().total;
        int culledDrawCalls = profiler.getDrawCalls(); profiler.disable();
        Pixmap actual = capture();
        try {
            int differences = differenceCount(expected, actual);
            if (differences != 0) {
                writePng(name + "-unculled.png", expected); writePng(name + "-culled.png", actual);
                throw new AssertionError(name + " changed " + differences + " RGBA pixels");
            }
            check(culledVertices > 0 && culledVertices * 10 < fullVertices, name + " must reduce submitted vertices by at least 90%: " + fullVertices + " -> " + culledVertices);
            writePng(name + ".png", actual); comparisons++;
            report.append("PASS ").append(name).append(": exact pixels; vertices ").append(fullVertices).append(" -> ").append(culledVertices)
                .append("; draw calls ").append(fullDrawCalls).append(" -> ").append(culledDrawCalls)
                .append("; single CPU sample ").append(ms(fullNanos)).append(" -> ").append(ms(culledNanos)).append(" ms\n");
        } finally { expected.dispose(); actual.dispose(); }
    }

    private void idleScheduling() {
        stage.clear();
        Actor content = new Actor(); content.setSize(300, 1800);
        UiScrollPane idle = new UiScrollPane(ui, content); idle.setBounds(24, 24, 300, 400);
        idle.setFadeScrollBars(false); idle.setScrollbarsVisible(true); stage.addActor(idle); stage.act(1f / 60);
        Graphics original = Gdx.graphics;
        final int[] requests = {0};
        try {
            Gdx.graphics = (Graphics)Proxy.newProxyInstance(Graphics.class.getClassLoader(), new Class<?>[]{Graphics.class}, (proxy, method, arguments) -> {
                if (method.getName().equals("requestRendering")) requests[0]++;
                try { return method.invoke(original, arguments); }
                catch (InvocationTargetException error) { throw error.getCause(); }
            });
            for (int frame = 0; frame < 120; frame++) stage.act(1f / 60);
            check(requests[0] == 0, "Persistent scrollbar must issue zero idle frame requests; actual=" + requests[0]);
            idle.setFadeScrollBars(true); idle.setScrollbarsVisible(true); stage.act(1f / 60);
            check(requests[0] > 0, "Animated fade must request frames");
            for (int frame = 0; frame < 120; frame++) stage.act(1f / 60);
            requests[0] = 0; stage.act(1f / 60);
            check(requests[0] == 0, "Fade must settle back to zero idle requests");
        } finally { Gdx.graphics = original; }
        report.append("PASS real Stage idle scheduling: 120 stationary frames issue zero requests; fade requests frames then settles.\n");
    }

    private void renderScene() { ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw(); }
    private Pixmap capture() { return ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT); }
    private void writePng(String name, Pixmap image) {
        FileHandle file = output.child(name); file.parent().mkdirs(); PixmapIO.writePNG(file, image, -1, true);
    }
    private static int differenceCount(Pixmap expected, Pixmap actual) {
        ByteBuffer a = expected.getPixels(), b = actual.getPixels(); int differences = 0;
        for (int i = 0; i < a.capacity(); i += 4)
            if (a.get(i) != b.get(i) || a.get(i + 1) != b.get(i + 1) || a.get(i + 2) != b.get(i + 2) || a.get(i + 3) != b.get(i + 3)) differences++;
        return differences;
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.3f", nanos / 1000000.0); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    @Override public void dispose() {
        if (profiler != null && profiler.isEnabled()) profiler.disable();
        if (framebuffer != null) framebuffer.dispose();
        if (stage != null) stage.dispose();
        if (ui != null) ui.dispose();
    }
}
