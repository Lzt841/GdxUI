import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.chart.ChartSeries;
import com.lzt841.gdxui.chart.ChartType;
import com.lzt841.gdxui.chart.ChartView;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.UiCanvas;
import com.lzt841.gdxui.graph.UiMindMap;
import com.lzt841.gdxui.graph.UiNodeGraph;
import com.lzt841.gdxui.graph.UiWorkflow;

import java.nio.ByteBuffer;
import java.util.Locale;

/** Actual GL tests. Counts and pixel equivalence gate behavior; timings are host-local diagnostics. */
public final class ChartGraphPerformanceQaLauncher extends ApplicationAdapter {
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private UiContext ui;
    private UiStage stage;
    private GLProfiler profiler;

    private ChartGraphPerformanceQaLauncher(String output) { this.output = new FileHandle(output); }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI chart and graph performance QA"); config.setWindowedMode(900, 700);
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(0);
        new Lwjgl3Application(new ChartGraphPerformanceQaLauncher(args[0]), config);
    }

    @Override public void create() {
        output.mkdirs();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(900, 700, true);
        profiler = new GLProfiler(Gdx.graphics);
        try {
            for (boolean dark : new boolean[] {false, true}) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                String theme = dark ? "dark" : "light";
                checkCanvas(theme + "-node", nodeGraph());
                checkCanvas(theme + "-workflow", workflow());
                checkCanvas(theme + "-mindmap", mindMap());
                checkCharts(theme);
            }
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "GL error");
            report.append("All culling comparisons use actual framebuffers; no native mobile-device FPS claim.\n");
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.println(report); System.out.println("CHART_GRAPH_PERFORMANCE_QA_OK");
            Gdx.app.exit();
        } catch (RuntimeException | AssertionError error) {
            report.append("FAIL ").append(error).append('\n');
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            throw error;
        }
    }

    private UiNodeGraph nodeGraph() {
        UiNodeGraph graph = new UiNodeGraph(ui);
        UiNodeGraph.Node previous = null;
        for (int i = 0; i < 60; i++) {
            UiNodeGraph.Node node = graph.addNode("n" + i, "节点 / Node " + i, "Details", i % 10 * 450, i / 10 * 180);
            if (previous != null) graph.connect(previous, node, i < 5 ? "Retained edge " + i : "");
            previous = node;
        }
        graph.select(graph.getNodes().get(2));
        return graph;
    }

    private UiWorkflow workflow() {
        UiWorkflow graph = new UiWorkflow(ui);
        UiWorkflow.Step previous = null;
        for (int i = 0; i < 60; i++) {
            UiWorkflow.Step node = graph.addStep("s" + i, "任务 / Task " + i, UiWorkflow.StepType.TASK,
                i % 10 * 450, i / 10 * 180);
            if (previous != null) graph.connect(previous, node, i < 5 ? "Retained edge " + i : "");
            previous = node;
        }
        graph.selectStep(graph.getSteps().get(2));
        return graph;
    }

    private UiMindMap mindMap() {
        UiMindMap graph = new UiMindMap(ui);
        UiMindMap.MindNode root = graph.addRoot("r", "中心 / Root");
        for (int i = 0; i < 59; i++) graph.addChild(root, "c" + i, "想法 / Idea " + i);
        int i = 0;
        for (UiMindMap.MindNode node : graph.getNodes()) {
            node.x = i % 10 * 450; node.y = i / 10 * 180; i++;
        }
        graph.selectNode(graph.getNodes().get(2));
        return graph;
    }

    private void checkCanvas(String name, UiCanvas graph) {
        stage.clear(); graph.setBounds(12, 12, 876, 676); stage.addActor(graph); graph.validate();
        graph.zoomAt(0, 0, 1); graph.setPan(24, 24);
        graph.setViewportCullingEnabled(false); settle();
        for (int view = 0; view < 3; view++) {
            graph.zoomAt(0, 0, view == 0 ? 1 : view == 1 ? .6f : 1.4f);
            graph.setPan(view == 0 ? 24 : -450, view == 2 ? -210 : 24);
            graph.setViewportCullingEnabled(false); settle();
            profiler.enable(); profiler.reset(); draw();
            long before = (long)profiler.getVertexCount().total;
            profiler.disable(); Pixmap reference = ScreenUtils.getFrameBufferPixmap(0, 0, 900, 700);
            graph.setViewportCullingEnabled(true); draw();
            profiler.enable(); profiler.reset(); draw();
            long after = (long)profiler.getVertexCount().total;
            profiler.disable(); Pixmap actual = ScreenUtils.getFrameBufferPixmap(0, 0, 900, 700);
            try {
                PixmapIO.writePNG(output.child(name + "-" + view + ".png"), actual, -1, true);
                check(equal(reference, actual), "Culling changed visible pixels: " + name + " view " + view);
                check(after < before * .7, "Culling did not reduce vertices: " + name + " " + before + " -> " + after);
                report.append("PASS ").append(name).append(" view ").append(view)
                    .append(": identical framebuffer; vertices ").append(before).append(" -> ").append(after).append('\n');
            } finally { reference.dispose(); actual.dispose(); }
        }
    }

    private void checkCharts(String theme) {
        stage.clear();
        ChartView chart = new ChartView(ui).title("Retained axis labels / 坐标标签").animations(false)
            .categories("Monday Monday", "Tuesday Tuesday", "Wednesday Wednesday", "Thursday Thursday", "Friday Friday");
        chart.setBounds(16, 16, 868, 668);
        ChartSeries data = chart.addSeries("Mixed values", .7f, 12.3f, 7.6f, 8.4f, 19.8f);
        chart.addSeries("Secondary", 1.1f, 3.9f, 4.1f, 7.2f, 12.5f);
        stage.addActor(chart); settle();
        for (ChartType type : new ChartType[] {ChartType.LINE, ChartType.BAR, ChartType.AREA, ChartType.CANDLESTICK}) {
            if (type == ChartType.CANDLESTICK) data.setRows(new float[][] {
                {3, 5, 2, 7}, {5, 4, 3, 8}, {4, 8, 3, 10}, {8, 12, 6, 14}, {12, 16, 11, 19}
            });
            chart.type(type); settle();
            long before = chart.getAxisLabelLayoutCount();
            long start = System.nanoTime();
            for (int frame = 0; frame < 120; frame++) draw();
            long elapsed = System.nanoTime() - start;
            check(chart.getAxisLabelLayoutCount() == before, "Stable axis labels were rebuilt for " + type);
            report.append("PASS ").append(theme).append(' ').append(type)
                .append(": 120 frames, zero tick formatting/layout; mean CPU ")
                .append(String.format(Locale.ROOT, "%.3f", elapsed / 120e6)).append(" ms\n");
        }
        long before = chart.getAxisLabelLayoutCount();
        chart.setWidth(390); settle(); check(chart.getAxisLabelLayoutCount() > before, "Resize did not update labels");
        before = chart.getAxisLabelLayoutCount();
        chart.categories("修改 A", "修改 B", "修改 C", "修改 D", "修改 E"); settle();
        check(chart.getAxisLabelLayoutCount() > before, "Category edits did not update labels");
        chart.type(ChartType.LINE); settle(); before = chart.getAxisLabelLayoutCount();
        data.setValue(4, 0, 90.4f); settle();
        check(chart.getAxisLabelLayoutCount() > before, "Data range did not update labels");
        before = chart.getAxisLabelLayoutCount();
        ui.metrics().setFontScale(1.3f); settle();
        check(chart.getAxisLabelLayoutCount() > before, "Font scale did not update labels");
        ui.metrics().setFontScale(1); settle();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, 900, 700);
        try { PixmapIO.writePNG(output.child(theme + "-chart.png"), pixels, -1, true); }
        finally { pixels.dispose(); }
        report.append("PASS ").append(theme).append(": resize/category/data/font-scale invalidation\n");
    }

    private void settle() {
        long generation = -1; int stable = 0;
        for (int i = 0; i < 1500; i++) {
            draw();
            long current = ui.fonts().generation();
            stable = current == generation && ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0 ? stable + 1 : 0;
            generation = current;
            if (stable >= 12) return;
        }
        throw new AssertionError("Fonts did not settle");
    }

    private void draw() { ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw(); }
    private static boolean equal(Pixmap a, Pixmap b) {
        ByteBuffer x = a.getPixels(), y = b.getPixels();
        for (int i = 0; i < x.capacity(); i++) if (x.get(i) != y.get(i)) return false;
        return true;
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    @Override public void dispose() {
        if (profiler != null && profiler.isEnabled()) profiler.disable();
        if (stage != null) stage.dispose(); if (ui != null) ui.dispose();
    }
}
