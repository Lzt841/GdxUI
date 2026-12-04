import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.chart.ChartSeries;
import com.lzt841.gdxui.chart.ChartType;
import com.lzt841.gdxui.chart.ChartView;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/** Four seconds of native BAR motion; each PNG is an unmodified, actual GL framebuffer. */
public final class ChartMotionQaLauncher extends UiApplication {
    private static final int WIDTH = 800, HEIGHT = 540, FPS = 30, FRAME_COUNT = 120;
    private static final int UPDATE_FRAME = 24, LEGEND_FRAME = 54, HOVER_FRAME = 81;
    private static final float STEP = 1f / 60f;
    private static final float[] FIRST_INITIAL = {40, 68, 52, 94, 72, 110};
    private static final float[] SECOND_INITIAL = {30, 42, 71, 55, 86, 96};
    private static final float[] FIRST_TARGET = {86, 48, 106, 70, 112, 64};
    private static final float[] SECOND_TARGET = {54, 82, 45, 99, 62, 118};
    private final String output;
    private final StringBuilder report = new StringBuilder("Native BAR animation frame sequence\nResolution: 800x540\nFPS: 30\nFrames: 120\nTimeline: two Stage.act(1/60) calls per captured frame; no real-time delta, generated interpolation or compositing.\n\n");
    private final StringBuilder manifest = new StringBuilder("{\n  \"width\":800,\n  \"height\":540,\n  \"fps\":30,\n  \"durationSeconds\":4,\n  \"framePattern\":\"frames/frame-%03d.png\",\n  \"frames\":[\n");
    private UiLabel phaseLabel;
    private ChartView chart;
    private ChartSeries first, second;
    private int warmFrames, frame, sourceChecks, entryMiddleFrames, updateMiddleFrames, legendMiddleFrames, hoverMiddleFrames;
    private int differentAdjacentFrames;
    private long previousPlotHash;
    private boolean recording, finished;

    private ChartMotionQaLauncher(String output) { this.output = output; }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI native chart motion capture");
        config.setWindowedMode(WIDTH, HEIGHT);
        config.setDecorated(false);
        config.setInitialVisible(false);
        config.setHdpiMode(com.badlogic.gdx.graphics.glutils.HdpiMode.Pixels);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        config.useVsync(false);
        config.setForegroundFPS(FPS);
        new Lwjgl3Application(new ChartMotionQaLauncher(args.length == 0
            ? "../build/visual-qa/chart-motion" : args[0]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setTheme(UiTheme.light()); ui.setReducedMotion(false);
        ui.fonts().maxGlyphsPerUpdate = 512;
        UiLabel heading = new UiLabel(ui, "BAR / native data and interaction motion", 21).medium();
        heading.setBounds(32, 491, 736, 32); stage.addActor(heading);
        phaseLabel = new UiLabel(ui, "Warming native font glyphs and GL resources", 12);
        phaseLabel.setBounds(33, 462, 734, 26); stage.addActor(phaseLabel);
        chart = new ChartView(ui).type(ChartType.BAR).title("Weekly activity")
            .categories("Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
            .animationDuration(.55f).valuesVisible(true).animations(false);
        first = new ChartSeries("Primary", FIRST_INITIAL);
        second = new ChartSeries("Comparison", SECOND_INITIAL);
        chart.addSeries(first).addSeries(second);
        chart.setBounds(32, 48, 736, 404); stage.addActor(chart);
        UiLabel footer = new UiLabel(ui, "Real GL framebuffer / fixed Stage.act time / no synthetic frames", 10);
        footer.setBounds(34, 13, 732, 25); stage.addActor(footer);
    }

    @Override public void render() {
        if (finished) return;
        try {
            ui.fonts().update();
            if (!recording) {
                stage.act(0); draw(); warmFrames++;
                if (warmFrames > 180) throw new AssertionError("Incremental glyph loading did not settle");
                if (warmFrames >= 8 && ui.fonts().pendingGlyphCount() == 0) {
                    chart.animations(true); chart.replayAnimation(); recording = true;
                }
                return;
            }
            if (frame == UPDATE_FRAME) { first.setValues(FIRST_TARGET); second.setValues(SECOND_TARGET); }
            if (frame == LEGEND_FRAME) clickFirstLegend();
            if (frame == HOVER_FRAME) hoverComparison();
            phaseLabel.setText(String.format(Locale.ROOT, "%s   /   %.2f s   /   frame %03d", phaseName(), frame / (float)FPS, frame));
            // Render frame zero at the true initial state, then use exactly two
            // real stage updates per 30fps capture. The wall clock is irrelevant.
            if (frame == 0) stage.act(0); else { stage.act(STEP); stage.act(STEP); }
            draw();
            verifySources(); observeIntermediateStates(); capture();
            frame++;
            if (frame == FRAME_COUNT) finish();
        } catch (Throwable failure) {
            if (!finished) {
                report.append("FAIL frame ").append(frame).append(": ").append(failure).append('\n');
                Gdx.files.absolute(output).child("motion-report.txt").writeString(report.toString(), false, "UTF-8");
                finished = true;
            }
            throw new RuntimeException(failure);
        }
    }

    private String phaseName() {
        if (frame < UPDATE_FRAME) return "01 / Entrance";
        if (frame < LEGEND_FRAME) return "02 / Data update";
        if (frame < HOVER_FRAME) return "03 / Legend hides Primary";
        return "04 / Hover on Comparison";
    }

    private void verifySources() {
        float[] expectedFirst = frame < UPDATE_FRAME ? FIRST_INITIAL : FIRST_TARGET;
        float[] expectedSecond = frame < UPDATE_FRAME ? SECOND_INITIAL : SECOND_TARGET;
        verifyValues(first, expectedFirst); verifyValues(second, expectedSecond);
        require(first.isVisible() == (frame < LEGEND_FRAME), "Primary visibility does not match the actual legend action");
        require(second.isVisible(), "Comparison series visibility changed unexpectedly");
        sourceChecks++;
    }

    private static void verifyValues(ChartSeries series, float[] expected) {
        require(series.size() == expected.length, "Source tuple count changed");
        for (int i = 0; i < expected.length; i++)
            require(Float.floatToIntBits(series.value(i)) == Float.floatToIntBits(expected[i]), "Animation mutated application-owned source data");
    }

    @SuppressWarnings("unchecked") private void observeIntermediateStates() throws Exception {
        Array<ChartSeries> rendered = (Array<ChartSeries>)field(chart, "renderSeries");
        Object motion = field(chart, "animation");
        Method opacity = motion.getClass().getDeclaredMethod("opacity", ChartSeries.class); opacity.setAccessible(true);
        float presence = ((Number)opacity.invoke(motion, rendered.first())).floatValue();
        if (frame < UPDATE_FRAME && presence > .01f && presence < .99f) {
            require(chart.isAnimating(), "Entry geometry stopped while between endpoints"); entryMiddleFrames++;
        }
        if (frame >= UPDATE_FRAME && frame < LEGEND_FRAME) {
            float value = rendered.first().value(0);
            if (value > FIRST_INITIAL[0] + .01f && value < FIRST_TARGET[0] - .01f) updateMiddleFrames++;
        }
        if (frame >= LEGEND_FRAME && frame < HOVER_FRAME && presence > .01f && presence < .99f) legendMiddleFrames++;
        if (frame >= HOVER_FRAME) {
            require(chart.getHoveredIndex() == 2, "Actual Stage hover did not remain on Wednesday");
            float emphasis = number(chart, "hoverEmphasis"), tooltip = number(chart, "tooltipOpacity");
            if (emphasis > .01f && emphasis < .99f || tooltip > .01f && tooltip < .99f) hoverMiddleFrames++;
        }
    }

    private void clickFirstLegend() throws Exception {
        Array<?> hits = (Array<?>)field(chart, "legendHits");
        require(hits.size == 2, "Both series must expose actual legend hit targets");
        Object hit = hits.first();
        Vector2 point = chart.localToStageCoordinates(new Vector2(number(hit, "x") + number(hit, "width") * .5f,
            number(hit, "y") + number(hit, "height") * .5f));
        stage.stageToScreenCoordinates(point);
        stage.touchDown(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT);
        stage.touchUp(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT);
        require(!first.isVisible(), "The Stage legend click did not hide Primary");
    }

    private void hoverComparison() throws Exception {
        float x = number(chart, "plotX") + number(chart, "plotWidth") * 2.5f / 6;
        float y = number(chart, "plotY") + number(chart, "plotHeight") * .45f;
        Vector2 point = chart.localToStageCoordinates(new Vector2(x, y)); stage.stageToScreenCoordinates(point);
        stage.mouseMoved(Math.round(point.x), Math.round(point.y));
        require(chart.getHoveredIndex() == 2, "Stage mouse event did not hit Wednesday");
    }

    private void draw() { ui.fonts().update(); ScreenUtils.clear(ui.theme().background); stage.draw(); }

    private void capture() throws Exception {
        String relative = String.format(Locale.ROOT, "frames/frame-%03d.png", frame);
        FileHandle file = Gdx.files.absolute(output).child(relative); file.parent().mkdirs();
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        long plotHash = 0xcbf29ce484222325L;
        try {
            require(image.getWidth() == WIDTH && image.getHeight() == HEIGHT, "Unexpected framebuffer dimensions");
            int left = Math.round(chart.getX() + number(chart, "plotX")), bottom = Math.round(chart.getY() + number(chart, "plotY"));
            int width = (int)number(chart, "plotWidth"), height = (int)number(chart, "plotHeight");
            for (int row = 0; row < height; row++) for (int column = 0; column < width; column++)
                plotHash = (plotHash ^ image.getPixel(left + column, bottom + row)) * 0x100000001b3L;
            PixmapIO.writePNG(file, image, -1, true);
        } finally { image.dispose(); }
        if (frame > 0 && plotHash != previousPlotHash) differentAdjacentFrames++;
        previousPlotHash = plotHash;
        if (frame > 0) manifest.append(",\n");
        manifest.append("    {\"file\":\"").append(relative).append("\",\"index\":").append(frame)
            .append(",\"timeSeconds\":").append(String.format(Locale.ROOT, "%.6f", frame / (float)FPS))
            .append(",\"phase\":\"").append(phaseName()).append("\",\"plotHash\":\"").append(Long.toHexString(plotHash)).append("\"}");
    }

    private void finish() {
        require(entryMiddleFrames >= 8, "Insufficient actual intermediate entry frames");
        require(updateMiddleFrames >= 8, "Insufficient actual intermediate data-update frames");
        require(legendMiddleFrames >= 8, "Insufficient actual intermediate legend frames");
        require(hoverMiddleFrames >= 2, "Insufficient actual intermediate hover frames");
        require(differentAdjacentFrames >= 35, "Actual plot frames do not contain enough native visual motion");
        require(sourceChecks == FRAME_COUNT, "Every captured frame must preserve its expected source model");
        report.append("PASS captured frames: ").append(frame).append('\n')
            .append("PASS per-frame source value/visibility checks: ").append(sourceChecks).append('\n')
            .append("PASS intermediate entry frames: ").append(entryMiddleFrames).append('\n')
            .append("PASS intermediate data-update frames: ").append(updateMiddleFrames).append('\n')
            .append("PASS intermediate legend frames: ").append(legendMiddleFrames).append('\n')
            .append("PASS intermediate hover frames: ").append(hoverMiddleFrames).append('\n')
            .append("PASS differing adjacent plot frames: ").append(differentAdjacentFrames).append('\n')
            .append("CHART_MOTION_QA_OK\n");
        FileHandle directory = Gdx.files.absolute(output); directory.mkdirs();
        directory.child("motion-report.txt").writeString(report.toString(), false, "UTF-8");
        manifest.append("\n  ]\n}\n"); directory.child("frames.json").writeString(manifest.toString(), false, "UTF-8");
        directory.child("index.html").writeString(index(), false, "UTF-8");
        finished = true;
        System.out.println("CHART_MOTION_QA_OK frames=" + frame + " nativeIntermediateFrames="
            + (entryMiddleFrames + updateMiddleFrames + legendMiddleFrames + hoverMiddleFrames) + " output=" + directory.file().getAbsolutePath());
        Gdx.app.exit();
    }

    private String index() {
        StringBuilder html = new StringBuilder("<!doctype html><html><meta charset='utf-8'><title>Native chart motion frames</title><style>body{font:14px system-ui;background:#f4f5f8;color:#252939;margin:24px}.frames{display:grid;grid-template-columns:repeat(3,minmax(220px,1fr));gap:12px}figure{margin:0;padding:8px;background:white;border-radius:10px}img{width:100%;height:auto}figcaption{padding:7px 0 2px}</style><h1>BAR / native motion sequence</h1><p>120 actual 800×540 GL framebuffer captures, 30 fps, four seconds. No synthetic frame interpolation.</p><p><a href='motion-report.txt'>Assertions</a> · <a href='frames.json'>Frame metadata</a></p><div class='frames'>");
        for (int index : new int[] {0, 5, 12, 23, 27, 35, 53, 58, 65, 80, 84, 119}) {
            String file = String.format(Locale.ROOT, "frames/frame-%03d.png", index);
            html.append("<figure><a href='").append(file).append("'><img src='").append(file).append("'></a><figcaption>Frame ")
                .append(index).append(" / ").append(String.format(Locale.ROOT, "%.2f s", index / (float)FPS)).append("</figcaption></figure>");
        }
        return html.append("</div></html>").toString();
    }

    private static Object field(Object owner, String name) throws Exception { Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(owner); }
    private static float number(Object owner, String name) throws Exception { return ((Number)field(owner, name)).floatValue(); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
