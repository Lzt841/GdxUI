package com.lzt841.gdxui.qa;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.widget.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;

/** Identical actual GL workload on LWJGL and Android; counts, not FPS, are gates. */
public final class UiPerformanceScene {
    private static final int WIDTH = 390, HEIGHT = 780, CARDS = 48;
    private final FileHandle output;
    private int drawnCards;
    private UiContext ui;
    private UiStage stage;
    private CountingPane pane;
    private GLProfiler profiler;
    private FrameBuffer framebuffer;

    public UiPerformanceScene(FileHandle output) { this.output = output; }

    public String run() {
        output.mkdirs();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(WIDTH, HEIGHT, true);
        Table root = new Table(); root.setFillParent(true); root.pad(12);
        root.add(new UiLabel(ui, "UI performance · 安卓公共路径", 20).medium()).growX().minWidth(0).left().row();
        root.add(new UiLabel(ui, "48 cards · mixed inputs · identical visible pixels", 11)).left().padBottom(12).row();
        Table body = new Table(); body.top().pad(12);
        for (int i = 0; i < CARDS; i++) {
            final int index = i;
            UiPanel card = new UiPanel(ui) {
                @Override public void draw(Batch batch, float alpha) { drawnCards++; super.draw(batch, alpha); }
            };
            card.pad(12);
            Table title = new Table();
            title.add(new UiLabel(ui, "Card " + (index + 1) + " · 增量字体", 14).medium()).growX().minWidth(0).left();
            title.add(new UiSwitch(ui, i % 2 == 0)).size(38, 24);
            card.add(title).growX().padBottom(8).row();
            card.add(new UiTextField(ui, "Touch / mouse · 输入内容").text("Project " + (index + 1))).growX().minWidth(0).height(36).row();
            card.add(new UiSlider(ui, 0, 100, 1, 64)).growX().height(28).padTop(4).row();
            Table actions = new Table();
            actions.add(new UiButton(ui, "Edit", UiButton.Variant.PRIMARY).icon(UiIcon.EDIT)).growX().minWidth(0).height(32).padRight(8);
            actions.add(new UiButton(ui, "Details", UiButton.Variant.SECONDARY).icon(UiIcon.CHEVRON_RIGHT)).growX().minWidth(0).height(32);
            card.add(actions).growX().padTop(4).row();
            card.add(new UiProgressBar(ui, .64f)).growX().height(5).padTop(10);
            body.add(card).growX().minWidth(0).padBottom(12).row();
        }
        pane = new CountingPane(ui, body); pane.setScrollingDisabled(true, false); pane.setFadeScrollBars(false);
        root.add(pane).grow().minWidth(0).minHeight(0); stage.addActor(root);
        framebuffer = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
        profiler = new GLProfiler(Gdx.graphics);
        StringBuilder report = new StringBuilder();
        try {
            framebuffer.begin();
            pane.setCullingEnabled(false);
            for (int i = 0; i < 12; i++) render();
            profiler.enable();
            long[][] counters = new long[2][];
            for (int mode = 0; mode < 2; mode++) {
                pane.setCullingEnabled(mode == 1);
                for (int i = 0; i < 3; i++) render();
                drawnCards = 0; profiler.reset();
                render();
                counters[mode] = new long[]{drawnCards, profiler.getDrawCalls(), profiler.getTextureBindings(), (long)profiler.getVertexCount().total};
                report.append(mode == 0 ? "Unculled: " : "Culled: ")
                    .append("cards=").append(counters[mode][0]).append(", drawCalls=").append(counters[mode][1])
                    .append(", textureBindings=").append(counters[mode][2]).append(", vertices=").append(counters[mode][3]).append('\n');
            }
            profiler.disable();
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            check(counters[0][0] == CARDS, "The uncullled control must exercise all cards");
            check(counters[1][0] > 0 && counters[1][0] <= 6, "Only viewport/overscan cards should execute draw");
            check(counters[1][1] < counters[0][1] / 3, "Culling must substantially reduce GL calls in the same scene");
            check(counters[1][3] < counters[0][3] / 3, "Culling must substantially reduce submitted vertices");

            for (boolean dark : new boolean[]{false, true}) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                for (float percent : new float[]{0, .48f, 1}) {
                    pane.setScrollPercentY(percent); pane.updateVisualScroll();
                    String name = (dark ? "dark-" : "light-") + (percent == 0 ? "top" : percent == 1 ? "bottom" : "middle");
                    pane.setCullingEnabled(false); render(); Pixmap reference = capture();
                    pane.setCullingEnabled(true); render(); Pixmap actual = capture();
                    try {
                        check(equalPixels(reference, actual), "Culling changed visible pixels: " + name);
                        PixmapIO.writePNG(output.child(name + ".png"), actual, -1, true);
                    } finally { reference.dispose(); actual.dispose(); }
                }
            }
            ui.setTheme(UiTheme.light()); pane.setScrollY(0); pane.updateVisualScroll(); render();
            long builds = ui.renderer().getGeometryBuildCount(); int layouts = pane.layouts;
            long[] times = new long[90];
            for (int i = 0; i < times.length; i++) {
                // A common animated scroll path. It must never remeasure the
                // content or retessellate unchanged controls.
                pane.setScrollY(i % 2 == 0 ? 0 : 2); pane.updateVisualScroll();
                long start = System.nanoTime(); render(); times[i] = System.nanoTime() - start;
            }
            check(pane.layouts == layouts, "Scroll offsets triggered " + (pane.layouts - layouts) + " full pane layouts");
            check(ui.renderer().getGeometryBuildCount() == builds, "Steady component drawing rebuilt rounded geometry");
            Arrays.sort(times);
            report.append("90 scrolling frames: pane relayouts=0, rounded geometry builds=0\n")
                .append("Geometry cache bytes=").append(ui.renderer().getCachedGeometryBytes()).append(" (budget 1048576)\n")
                .append("CPU render sample median/p95=").append(ms(times[45])).append('/').append(ms(times[85])).append(" ms\n")
                .append("Six full-frame pixel comparisons: identical with culling on/off.\n")
                .append("Timings describe this host only. Emulator timings are not physical-device FPS.\n");
            output.child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "GL error in component performance scene");
            return report.toString();
        } finally {
            if (profiler.isEnabled()) profiler.disable();
            framebuffer.end(); framebuffer.dispose(); stage.dispose(); ui.dispose();
        }
    }

    private void render() {
        ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw();
    }
    private Pixmap capture() { return ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT); }
    private static boolean equalPixels(Pixmap a, Pixmap b) {
        ByteBuffer first = a.getPixels(), second = b.getPixels();
        for (int i = 0; i < first.capacity(); i++) if (first.get(i) != second.get(i)) return false;
        return true;
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.3f", nanos / 1000000.0); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static final class CountingPane extends UiScrollPane {
        int layouts;
        CountingPane(UiContext ui, Table body) { super(ui, body); }
        @Override public void layout() { layouts++; super.layout(); }
    }
}
