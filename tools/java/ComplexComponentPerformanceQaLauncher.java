import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.UiMindMap;
import com.lzt841.gdxui.graph.UiNodeGraph;
import com.lzt841.gdxui.graph.UiWorkflow;
import com.lzt841.gdxui.widget.UiLabel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Real GL cache checks. Local CPU samples are diagnostics, never mobile FPS claims. */
public final class ComplexComponentPerformanceQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final StringBuilder report = new StringBuilder();
    private final List<Long> renderNanos = new ArrayList<Long>();
    private UiNodeGraph graph;
    private UiWorkflow workflow;
    private UiMindMap mind;
    private UiCodeEditor editor;
    private UiNodeGraph.Node movingNode;
    private UiWorkflow.Step movingStep;
    private UiMindMap.MindNode changingIdea;
    private long[] baseline;
    private int theme, phase, frames, stableFrames;
    private boolean finished;

    private ComplexComponentPerformanceQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI retained complex-component performance QA"); config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(120);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new ComplexComponentPerformanceQaLauncher(width, height, args[2]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Real GL, retained edge placement and text fitting, ").append(width).append('x').append(height).append('\n')
            .append("Counters gate repeated work. CPU samples describe this desktop process only.\n");
        buildTheme();
    }

    private void buildTheme() {
        if (editor != null) editor.dispose();
        stage.clear(); stage.setKeyboardFocus(null); ui.setTheme(theme == 0 ? UiTheme.light() : UiTheme.dark());
        UiLabel heading = new UiLabel(ui, "Retained layouts · static / direct model edits / pan / zoom", 15).medium();
        heading.setBounds(16, height - 48, width - 32, 28); stage.addActor(heading);
        float panelWidth = (width - 44) * .5f, panelHeight = (height - 92) * .5f;
        graph = new UiNodeGraph(ui); graph.setBounds(16, 22 + panelHeight + 12, panelWidth, panelHeight); stage.addActor(graph);
        workflow = new UiWorkflow(ui); workflow.setBounds(28 + panelWidth, 22 + panelHeight + 12, panelWidth, panelHeight); stage.addActor(workflow);
        mind = new UiMindMap(ui); mind.setBounds(16, 22, panelWidth, panelHeight); stage.addActor(mind);
        editor = new UiCodeEditor(ui); editor.setBounds(28 + panelWidth, 22, panelWidth, panelHeight); stage.addActor(editor);
        UiNodeGraph.Node previousNode = null;
        UiWorkflow.Step previousStep = null;
        for (int i = 0; i < 12; i++) {
            float x = i % 4 * 280, y = i / 4 * 170;
            UiNodeGraph.Node node = graph.addNode("n" + i, "Cached title " + i, "Cached detail " + i, x, y);
            UiWorkflow.Step step = workflow.addStep("s" + i, "Cached task " + i, UiWorkflow.StepType.TASK, x, y);
            step.description = "Cached detail " + i;
            if (previousNode != null) graph.connect(previousNode, node, "Edge " + i);
            if (previousStep != null) workflow.connect(previousStep, step, "Edge " + i);
            previousNode = node; previousStep = step;
            if (i == 4) { movingNode = node; movingStep = step; }
        }
        UiMindMap.MindNode root = mind.addRoot("root", "Cached title"); root.note = "Cached detail";
        for (int i = 0; i < 12; i++) {
            UiMindMap.MindNode idea = mind.addChild(root, "idea" + i, "Cached title " + i);
            idea.note = "Cached detail " + i;
            if (i == 4) changingIdea = idea;
        }
        graph.validate(); workflow.validate(); mind.validate(); editor.validate();
        graph.fitToContent(); workflow.fitToContent(); mind.fitToContent();
        editor.setLanguage(UiCodeEditor.Language.TEXT); editor.setText("Cached title\nCached detail\nEdge 1234567890\nUpdated title\n");
        editor.setFileName("A_very_long_file_name_that_requires_fitting_at_every_supported_width.java");
        baseline = counts(); phase = frames = stableFrames = 0; renderNanos.clear();
    }

    private long[] counts() {
        return new long[] {graph.getEdgeLabelLayoutCount(), workflow.getEdgeLabelLayoutCount(),
            workflow.getTextLayoutCount(), mind.getTextLayoutCount(), editor.getTitleLayoutCount()};
    }

    private static boolean same(long[] a, long[] b) {
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    @Override public void render() {
        if (finished) return;
        try {
            long start = System.nanoTime(); super.render(); long elapsed = System.nanoTime() - start;
            frames++;
            boolean fontsReady = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (phase % 2 == 0) {
                long[] current = counts();
                stableFrames = fontsReady && same(baseline, current) ? stableFrames + 1 : 0;
                baseline = current;
                if (frames > 900) throw new AssertionError("Complex component caches never settled: " + java.util.Arrays.toString(current));
                if (stableFrames < 12 || frames < 24) return;
                for (long count : baseline) if (count <= 0) throw new AssertionError("A component was never laid out or drawn");
                phase++; frames = 0; renderNanos.clear();
                return;
            }
            renderNanos.add(elapsed);
            if (!same(baseline, counts())) throw new AssertionError("Stable frames repeated collision/text work: "
                + java.util.Arrays.toString(baseline) + " -> " + java.util.Arrays.toString(counts()));
            if (frames < 120) return;
            String name = (theme == 0 ? "light/" : "dark/") + (phase == 1 ? "steady" : phase == 3 ? "edited" : "panned-zoomed");
            capture(name + ".png");
            report.append("PASS ").append(name).append(": 120 frames, zero repeated collision/text layouts; counters=")
                .append(java.util.Arrays.toString(counts())).append("; CPU median/p95=")
                .append(milliseconds(.5)).append('/').append(milliseconds(.95)).append(" ms\n");
            if (phase == 1) {
                movingNode.x += 11; movingStep.x += 13;
                movingStep.title = "Updated title"; changingIdea.title = "Updated title";
                editor.setFileName("Updated_file_name_that_requires_fitting.java");
                // Read/write model fields are public; cache invalidation must
                // observe them without requiring an undocumented setter call.
                super.render();
                long[] changed = counts();
                for (int i = 0; i < baseline.length; i++) if (changed[i] <= baseline[i])
                    throw new AssertionError("Direct model edit failed to invalidate cache " + i);
                baseline = changed; phase = 2; frames = stableFrames = 0;
            } else if (phase == 3) {
                graph.setPan(graph.getPanX() + 7, graph.getPanY() + 9);
                workflow.setPan(workflow.getPanX() + 5, workflow.getPanY() + 8);
                mind.setZoom(mind.getZoom() * 1.1f); ui.metrics().setFontScale(1.2f);
                phase = 4; frames = stableFrames = 0;
            } else if (++theme < 2) {
                ui.metrics().setFontScale(1); buildTheme();
            } else {
                finished = true; new FileHandle(output).child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
                System.out.print(report); System.out.println("COMPLEX_COMPONENT_PERFORMANCE_QA_OK"); Gdx.app.exit();
            }
        } catch (RuntimeException | AssertionError error) {
            finished = true;
            report.append("FAIL ").append(error).append('\n');
            capture((theme == 0 ? "light/" : "dark/") + "FAILED.png");
            new FileHandle(output).child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            throw error;
        }
    }

    private String milliseconds(double percentile) {
        List<Long> sorted = new ArrayList<Long>(renderNanos); Collections.sort(sorted);
        return String.format(java.util.Locale.ROOT, "%.3f", sorted.get(Math.min(sorted.size() - 1,
            (int)(percentile * (sorted.size() - 1)))) / 1_000_000.0);
    }

    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); }
    }

    @Override public void dispose() { if (editor != null) editor.dispose(); super.dispose(); }
}
