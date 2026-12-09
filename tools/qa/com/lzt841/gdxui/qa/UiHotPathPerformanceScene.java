package com.lzt841.gdxui.qa;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.chart.ChartSeries;
import com.lzt841.gdxui.chart.ChartType;
import com.lzt841.gdxui.chart.ChartView;
import com.lzt841.gdxui.data.UiDataTable;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextArea;

import java.util.Arrays;
import java.util.Locale;

/** Shared LWJGL/EGL workload: cache work and submitted geometry, never a device-FPS claim. */
public final class UiHotPathPerformanceScene {
    private static final int WIDTH = 390, HEIGHT = 780, FRAMES = 120, CAPTIONS = 200, ROWS = 2000;
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private UiContext ui;
    private UiStage stage;
    private GLProfiler profiler;

    public UiHotPathPerformanceScene(FileHandle output) { this.output = output; }

    public String run() {
        return run(new boolean[] {false, true}, new float[] {1, 1.3f});
    }

    /** One complete configuration, so Android can return to its GL event loop between scenarios. */
    public String run(boolean dark, float scale) {
        return run(new boolean[] {dark}, new float[] {scale});
    }

    private String run(boolean[] themes, float[] scales) {
        output.mkdirs();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(WIDTH, HEIGHT, true);
        profiler = new GLProfiler(Gdx.graphics);
        FrameBuffer framebuffer = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
        report.append("Actual GL hot paths: ").append(WIDTH).append('x').append(HEIGHT)
            .append("; renderer=").append(Gdx.gl.glGetString(GL20.GL_RENDERER)).append('\n')
            .append("120-frame counter gates; CPU samples describe this process, not physical-device FPS.\n");
        try {
            framebuffer.begin();
            for (boolean dark : themes) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                for (float scale : scales) {
                    ui.metrics().setFontScale(scale);
                    String name = (dark ? "dark" : "light") + (scale == 1 ? "-100" : "-130");
                    captions(name);
                    charts(name);
                    table(name);
                    wrappedEditor(name);
                }
            }
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "GL error in shared hot-path fixture");
            report.append("PASS: all evidence is actual EGL/LWJGL framebuffer output; no native iOS coverage.\n");
            return report.toString();
        } catch (RuntimeException | AssertionError error) {
            report.append("FAIL: ").append(error).append('\n');
            capture("FAILED");
            throw error;
        } finally {
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            if (profiler.isEnabled()) profiler.disable();
            framebuffer.end(); framebuffer.dispose(); stage.dispose(); ui.dispose();
        }
    }

    private void captions(String name) {
        stage.clear();
        CaptionActor labels = new CaptionActor(); stage.addActor(labels);
        for (int face = 0; face < 3; face++) {
            labels.face = face; settle(null);
            long[] before = textCounts();
            long[] samples = new long[FRAMES];
            for (int frame = 0; frame < FRAMES; frame++) {
                long start = System.nanoTime(); render(); samples[frame] = System.nanoTime() - start;
                check(labels.drawn == CAPTIONS, "The caption workload did not draw all 200 entries");
            }
            checkSameTextCounts(before, "200 captions " + name + " face " + face);
            check(before[0] > 0, "The font geometry path was never exercised");
            capture(name + "-captions-" + face);
            report.append("PASS ").append(name).append(" captions face=").append(face)
                .append(": 200 distinct labels/frame, 120 frames, geometry/mixed/dynamic builds +[0,0,0]; cache chars=")
                .append(ui.fonts().getCachedTextCharacterCount()).append("; CPU median/p95=")
                .append(times(samples)).append(" ms\n");
        }
    }

    private void charts(String name) {
        stage.clear();
        ChartView chart = new ChartView(ui).animations(false).title("Chart axes / 坐标标签")
            .categories("Mon Monday", "Tue Tuesday", "Wed Wednesday", "Thu Thursday", "Fri Friday");
        chart.setBounds(10, 18, WIDTH - 20, HEIGHT - 36);
        ChartSeries values = chart.addSeries("Values", 2.7f, 6.8f, 3.3f, 13.9f, 19.1f);
        chart.addSeries("Other", 1.2f, 3.4f, 6.9f, 7.5f, 9.6f);
        stage.addActor(chart);
        for (ChartType type : new ChartType[] {ChartType.LINE, ChartType.BAR}) {
            chart.type(type); settle(null);
            long layouts = chart.getAxisLabelLayoutCount();
            long[] counts = textCounts();
            for (int frame = 0; frame < FRAMES; frame++) render();
            check(chart.getAxisLabelLayoutCount() == layouts, "Stable chart ticks were laid out again: " + name + " " + type);
            checkSameTextCounts(counts, "chart " + name + " " + type);
            capture(name + "-" + type.name().toLowerCase(Locale.ROOT));
            report.append("PASS ").append(name).append(' ').append(type)
                .append(": 120 frames, axis layouts +0, geometry/mixed/dynamic builds +[0,0,0]\n");
        }
        long layouts = chart.getAxisLabelLayoutCount();
        values.setValue(4, 0, 91.8f); settle(null);
        check(chart.getAxisLabelLayoutCount() > layouts, "Data edits did not invalidate numeric ticks");
        layouts = chart.getAxisLabelLayoutCount();
        chart.categories("A changed", "B changed", "C changed", "D changed", "E changed"); settle(null);
        check(chart.getAxisLabelLayoutCount() > layouts, "Category edits did not invalidate ticks");
        report.append("PASS ").append(name).append(": chart data/category invalidation\n");
    }

    private void table(String name) {
        stage.clear();
        UiDataTable table = new UiDataTable(ui, "Project / 项目", "Owner", "Status");
        String[][] rows = new String[ROWS][];
        for (int i = 0; i < rows.length; i++) rows[i] = new String[] {
            "Project " + i + " with long label", "Owner " + i, i % 2 == 0 ? "Ready" : "Pending"
        };
        table.setRows(rows);
        CountingPane pane = new CountingPane(table); pane.setBounds(10, 14, WIDTH - 20, HEIGHT - 28);
        pane.setScrollingDisabled(true, false); pane.setFadeScrollBars(false); stage.addActor(pane);
        for (float percent : new float[] {0, .5f, 1}) {
            pane.validate(); pane.setScrollPercentY(percent); pane.updateVisualScroll();
            final float base = pane.getScrollY();
            Runnable scroll = () -> {
                // Exercise two already-visible cell windows without retaining all 2000 rows.
                pane.setScrollY(base + (pane.iteration++ % 2 == 0 ? 0 : base > 0 ? -2 : 2));
                pane.updateVisualScroll();
            };
            settle(scroll);
            long[] counts = textCounts();
            int layouts = pane.layouts;
            profiler.enable(); profiler.reset();
            for (int frame = 0; frame < FRAMES; frame++) { scroll.run(); render(); }
            long vertices = (long)profiler.getVertexCount().total;
            int calls = profiler.getDrawCalls(); profiler.disable();
            check(table.getRowCount() == ROWS && table.getHeight() > ROWS * 40,
                "The table did not contain the complete 2000-row dataset");
            check(pane.layouts == layouts, "Tiny table scrolling remeasured the scroll pane");
            checkSameTextCounts(counts, "table " + name + " at " + percent);
            check(vertices / FRAMES < ROWS * 24L, "Table drawing submitted the entire offscreen dataset");
            capture(name + "-table-" + (int)(percent * 100));
            report.append("PASS ").append(name).append(" table at ").append(percent)
                .append(": 2000 rows, 120 tiny-scroll frames, pane layouts +0, geometry/mixed/dynamic builds +[0,0,0]; mean vertices/calls=")
                .append(vertices / FRAMES).append('/').append(calls / FRAMES).append('\n');
        }
    }

    private void wrappedEditor(String name) {
        stage.clear();
        UiTextArea editor = new UiTextArea(ui).wrap(true).lineNumbers(true).interactionMode(UiTextArea.InteractionMode.MOUSE);
        editor.setBounds(12, 14, WIDTH - 24, HEIGHT - 28);
        stage.addActor(editor);
        String paragraph = "Wrapped 中文 e\u0301 👩‍💻: select text across a soft wrap and keep the caret aligned.";
        StringBuilder document = new StringBuilder();
        int paragraphs = 128;
        for (int i = 0; i < paragraphs; i++) {
            if (i != 0) document.append('\n');
            document.append(paragraph);
        }
        editor.text(document.toString());
        stage.setKeyboardFocus(editor);
        settle(null);
        int target = editor.model().lineStartAt(paragraphs / 2) + 7;
        editor.model().setCaret(target, false);
        long before = editor.getTextLineMeasurementCount();
        check(stage.keyTyped('!') && editor.model().getCaret() == target + 1 && editor.getText().charAt(target) == '!',
            "Wrapped Stage edit lost caret or text");
        long measured = editor.getTextLineMeasurementCount() - before;
        check(measured > 0 && measured < paragraphs, "A one-character edit remeasured the wrapped document: " + measured);
        editor.model().setSelection(target - 4, target + 24);
        float scroll = editor.getScrollLine();
        Rectangle caret = new Rectangle(editor.getCaretBounds());
        Pixmap incremental = editorFrame();
        try {
            // Changing width and back forces a full reflow at the original
            // font, content and width. Freeze animation time for both draws.
            float width = editor.getWidth();
            editor.setWidth(width - 24); editor.getCaretBounds();
            before = editor.getTextLineMeasurementCount();
            editor.setWidth(width); editor.setScrollLine(scroll);
            check(caret.equals(editor.getCaretBounds()), "Full reflow moved the selection caret: " + name);
            long full = editor.getTextLineMeasurementCount() - before;
            check(full >= paragraphs, "Reference did not remeasure all paragraphs");
            Pixmap reference = editorFrame();
            try {
                check(incremental.getPixels().equals(reference.getPixels()), "Full reflow changed visible selection pixels: " + name);
                PixmapIO.writePNG(output.child(name + "-wrapped-editor.png"), incremental, -1, true);
            } finally { reference.dispose(); }
            report.append("PASS ").append(name).append(" wrapped edit: measured rows=").append(measured)
                .append(", full reflow rows=").append(full).append(", caret and framebuffer identical\n");
        } finally { incremental.dispose(); }
    }

    private Pixmap editorFrame() {
        ScreenUtils.clear(ui.theme().background);
        stage.draw();
        return ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT);
    }

    private void settle(Runnable beforeRender) {
        long generation = -1, emojiGeneration = -1; int stable = 0;
        for (int frame = 0; frame < 1500; frame++) {
            if (beforeRender != null) beforeRender.run();
            render();
            long current = ui.fonts().generation(), currentEmoji = ui.fonts().emoji().generation();
            stable = current == generation && currentEmoji == emojiGeneration && ui.fonts().pendingGlyphCount() == 0
                && ui.fonts().pendingPageCount() == 0 && ui.fonts().emoji().pendingUploadCount() == 0 ? stable + 1 : 0;
            generation = current; emojiGeneration = currentEmoji;
            if (stable >= 16) return;
        }
        throw new AssertionError("Font or emoji resources never settled");
    }

    private long[] textCounts() {
        return new long[] {ui.fonts().getTextGeometryBuildCount(), ui.fonts().getMixedTextBuildCount(), ui.fonts().getDynamicTextBuildCount()};
    }

    private void checkSameTextCounts(long[] expected, String scenario) {
        long[] actual = textCounts();
        check(Arrays.equals(expected, actual), scenario + " repeated text preparation: "
            + Arrays.toString(expected) + " -> " + Arrays.toString(actual));
    }

    private void render() { ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw(); }

    private void capture(String name) {
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT);
        try { PixmapIO.writePNG(output.child(name + ".png"), pixels, -1, true); }
        finally { pixels.dispose(); }
    }

    private static String times(long[] samples) {
        Arrays.sort(samples);
        return String.format(Locale.ROOT, "%.3f/%.3f", samples[samples.length / 2] / 1e6,
            samples[(int)(samples.length * .95)] / 1e6);
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    private final class CaptionActor extends Actor {
        final String[] values = new String[CAPTIONS];
        final String[] headings = {"200 captions / regular", "200 captions / medium", "200 captions / mono"};
        int face, drawn, frame;
        CaptionActor() {
            for (int i = 0; i < values.length; i++) values[i] = i % 10 == 0 ? "R" + i + " 中 😀" : "Item " + i;
        }
        @Override public void act(float delta) { super.act(delta); frame++; }
        @Override public void draw(Batch batch, float alpha) {
            drawn = 0;
            ui.fonts().drawMedium(batch, headings[face], 14, HEIGHT - 20, 14, ui.theme().text, alpha);
            for (int i = 0; i < values.length; i++) {
                float x = 14 + i % 5 * 74 + (frame % 2 == 0 ? 0 : .25f);
                float baseline = HEIGHT - 55 - i / 5 * 17;
                Color color = frame % 2 == 0 ? ui.theme().text : ui.theme().muted;
                if (face == 0) ui.fonts().draw(batch, values[i], x, baseline, 10, color, alpha);
                else if (face == 1) ui.fonts().drawMedium(batch, values[i], x, baseline, 10, color, alpha);
                else ui.fonts().drawMono(batch, values[i], x, baseline, 10, color, alpha);
                drawn++;
            }
        }
    }

    private final class CountingPane extends UiScrollPane {
        int layouts, iteration;
        CountingPane(UiDataTable table) { super(UiHotPathPerformanceScene.this.ui, table); }
        @Override public void layout() { layouts++; super.layout(); }
    }
}
