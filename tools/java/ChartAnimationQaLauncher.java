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
import com.lzt841.gdxui.chart.ChartMath;
import com.lzt841.gdxui.chart.ChartSeries;
import com.lzt841.gdxui.chart.ChartType;
import com.lzt841.gdxui.chart.ChartView;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Actual GL framebuffer captures with deterministic Stage.act time, never wall-clock delta. */
public final class ChartAnimationQaLauncher extends UiApplication {
    private static final int WIDTH = 1180, HEIGHT = 820;
    private static final float STEP = 1f / 60f;
    private static final String[] PHASES = {
        "01-entry-start", "02-entry-middle", "03-entry-settled", "04-update-middle",
        "05-update-settled", "06-legend-middle", "07-hover"
    };
    private final String output;
    private final List<String> failures = new ArrayList<String>();
    private final StringBuilder report = new StringBuilder("Deterministic chart animation GL QA\nStage.act step = 1/60 second; entry/update duration = 0.6 second.\n\n");
    private final StringBuilder html = new StringBuilder("<!doctype html><html lang='en'><meta charset='utf-8'><title>Chart animation GL QA</title><style>body{font:14px system-ui,sans-serif;background:#f4f5f8;color:#252939;margin:26px}h1{font-size:26px}h2{margin:34px 0 12px}.shots{display:grid;grid-template-columns:repeat(3,minmax(240px,1fr));gap:14px}figure{margin:0;background:white;padding:10px;border-radius:10px;box-shadow:0 1px 6px #0001}img{width:100%;height:auto;display:block}figcaption{padding:9px 2px 0}a{color:#7357e8}</style><h1>Chart animation · actual GL framebuffer</h1><p>13 chart types, seven deterministic frames each. Open an image for full resolution. The report includes geometry, state, source-data and pixel-difference assertions.</p><p><a href='animation-report.txt'>Assertion report</a></p>");
    private int typeIndex, phase = -1, warmFrames, captures, assertions;
    private ChartType type;
    private ChartView chart;
    private UiLabel status;
    private final Array<ChartSeries> originals = new Array<ChartSeries>();
    private final List<float[][]> expected = new ArrayList<float[][]>();
    private Frame entryStart, entryMiddle, entrySettled, updateSettled;
    private boolean finished;

    private ChartAnimationQaLauncher(String output) { this.output = output; }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI chart animation GL QA");
        config.setWindowedMode(WIDTH, HEIGHT);
        config.setDecorated(false);
        config.setInitialVisible(false);
        config.setHdpiMode(com.badlogic.gdx.graphics.glutils.HdpiMode.Pixels);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        config.useVsync(false);
        config.setForegroundFPS(60);
        new Lwjgl3Application(new ChartAnimationQaLauncher(args.length == 0
            ? "../build/visual-qa/chart-animation" : args[0]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setTheme(UiTheme.light());
        ui.fonts().maxGlyphsPerUpdate = 512;
        prepareType();
    }

    private void prepareType() {
        stage.clear();
        type = ChartType.values()[typeIndex];
        ui.setReducedMotion(false);
        originals.clear(); expected.clear();
        entryStart = entryMiddle = entrySettled = updateSettled = null;
        UiLabel heading = new UiLabel(ui, "GdxUI / Chart animation / " + type.name(), 23).medium();
        heading.setBounds(42, HEIGHT - 65, WIDTH - 84, 34); stage.addActor(heading);
        status = new UiLabel(ui, "Warming glyphs and GL resources", 13);
        status.setBounds(44, HEIGHT - 99, WIDTH - 88, 26); stage.addActor(status);
        chart = new ChartView(ui).type(type).title(title(type)).animationDuration(.6f).valuesVisible(true).animations(false);
        chart.categories("Mon", "Tue", "Wed", "Thu", "Fri", "Sat");
        chart.rowCategories("North", "South", "East", "West");
        for (int i = 0; i < 2; i++) {
            float[][] data = sample(type, i);
            ChartSeries item = new ChartSeries(i == 0 ? "Primary" : "Comparison", data);
            chart.addSeries(item); originals.add(item); expected.add(copy(item));
        }
        chart.setBounds(42, 54, WIDTH - 84, HEIGHT - 174);
        stage.addActor(chart);
        UiLabel note = new UiLabel(ui, "Fixed Stage.act(1/60) timeline · no wall-clock animation · application data is preserved", 11);
        note.setBounds(44, 16, WIDTH - 88, 26); stage.addActor(note);
        warmFrames = 0; phase = -1;
        html.append("<h2>").append(type).append("</h2><div class='shots'>");
    }

    @Override public void render() {
        if (finished) return;
        try {
            ui.fonts().update();
            if (phase < 0) {
                stage.act(0); draw(); warmFrames++;
                if (warmFrames > 180) throw new IllegalStateException("Incremental glyph loading did not settle before deterministic captures");
                if (warmFrames >= 8 && ui.fonts().pendingGlyphCount() == 0) {
                    chart.animations(true); chart.replayAnimation();
                    phase = 0;
                }
                return;
            }
            runPhase();
            phase++;
            if (phase == PHASES.length) {
                verifyImmediateModes();
                html.append("</div>");
                typeIndex++;
                if (typeIndex == ChartType.values().length) finish(); else prepareType();
            }
        } catch (Throwable error) {
            if (finished) throw new RuntimeException(error);
            String failure = type + " / " + (phase < 0 ? "warmup" : phase < PHASES.length ? PHASES[phase] : "immediate modes") + ": " + error;
            failures.add(failure); report.append("FAIL ").append(failure).append('\n');
            error.printStackTrace();
            html.append("<p>FAILED: ").append(escape(failure)).append("</p></div>");
            typeIndex++;
            if (typeIndex == ChartType.values().length) finish(); else prepareType();
        }
    }

    private void runPhase() throws Exception {
        switch (phase) {
            case 0:
                status.setText("01 / Entry start · 0.000 s");
                stage.act(0); draw();
                check(chart.isAnimating(), "entry starts an active timeline");
                check(presence() == 0, "entry begins with zero geometry presence");
                entryStart = capture(); break;
            case 1:
                status.setText("02 / Entry middle · 0.100 s of 0.600 s");
                advance(.1f); draw();
                check(chart.isAnimating(), "entry remains active at 0.100 s");
                check(presence() > 0 && presence() < 1, "entry presence is strictly between endpoints");
                verifyEntryGeometry();
                entryMiddle = capture();
                check(difference(entryStart, entryMiddle) > 120, "actual GL plot pixels differ between entry start and middle");
                break;
            case 2:
                status.setText("03 / Entry settled · exact model values");
                settle(); draw(); verifyRenderedTargets();
                check(!chart.isAnimating(), "entry settles and stops scheduling animation");
                verifyFinancialGrouping();
                entrySettled = capture();
                check(difference(entryMiddle, entrySettled) > 120, "entry middle and settled GL geometry differ");
                break;
            case 3:
                status.setText("04 / Data update middle · 0.100 s after setRows");
                updateData(); advance(.1f); draw();
                check(chart.isAnimating(), "data update starts its own transition");
                verifyUpdateGeometry();
                Frame middle = capture();
                check(difference(entrySettled, middle) > 80, "actual GL plot changes during data update");
                break;
            case 4:
                status.setText("05 / Data update settled · exact new model values");
                settle(); draw(); verifyRenderedTargets();
                check(!chart.isAnimating(), "data update settles");
                verifyFinancialGrouping();
                updateSettled = capture();
                check(difference(entrySettled, updateSettled) > 120, "updated plot differs from original data in actual GL output");
                break;
            case 5:
                status.setText("06 / Legend visibility transition · Primary fades out");
                toggleFirstLegend();
                advance(.1f); draw();
                check(!originals.first().isVisible(), "legend action changes the application series visibility");
                check(chart.isAnimating(), "legend visibility changes start transitions");
                check(presence() > 0 && presence() < 1, "hidden series retains intermediate drawing presence");
                Frame hidden = capture();
                check(difference(updateSettled, hidden) > 80, "legend transition changes actual GL plot pixels");
                break;
            case 6:
                originals.first().visible(true); settle(); draw();
                Frame beforeHover = pixels();
                status.setText("07 / Hover settled · emphasis and tooltip");
                verifyFinancialPointerTargets();
                hover(); advance(.25f); draw();
                check(chart.getHoveredIndex() >= 0, "Stage mouse input hits visible chart data");
                check(number(chart, "hoverEmphasis") > .9f && number(chart, "tooltipOpacity") > .9f,
                    "hover and tooltip ease into their visible states");
                Frame hovered = capture();
                check(difference(beforeHover, hovered) > 30, "hover produces visible GL emphasis or tooltip pixels");
                break;
            default: throw new IllegalStateException("Unknown phase " + phase);
        }
        verifySourceValues();
    }

    private void verifyEntryGeometry() throws Exception {
        ChartSeries display = displayed().first();
        ChartSeries source = originals.first();
        float p = presence();
        if (type == ChartType.LINE || type == ChartType.SCATTER || type == ChartType.PIE || type == ChartType.DONUT || type == ChartType.FUNNEL) {
            check(p > .05f && p < .95f, "entry projection/reveal is not at its final geometric extent");
        } else if (type == ChartType.CANDLESTICK || type == ChartType.BOXPLOT) {
            int last = type == ChartType.CANDLESTICK ? 3 : 4, first = type == ChartType.CANDLESTICK ? 2 : 0;
            float span = display.value(0, last) - display.value(0, first);
            check(span > 0 && span < source.value(0, last) - source.value(0, first), "financial tuple expands geometrically from its anchor");
        } else if (type == ChartType.HEATMAP) {
            check(display.value(0, 0) == source.value(0, 0) && display.value(0, 1) == source.value(0, 1), "heatmap row/column indices remain stable");
            check(display.value(0, 2) > 0 && display.value(0, 2) < source.value(0, 2), "heatmap magnitude and cell inset are intermediate");
        } else {
            check(display.value(0) > 0 && display.value(0) < source.value(0), "plotted magnitude is between its initial and target geometry");
        }
        if (type == ChartType.BAR || type == ChartType.STACKED_BAR || type == ChartType.AREA || type == ChartType.LINE || type == ChartType.SCATTER) {
            ChartMath.Range range = (ChartMath.Range)field(chart, "animatedYRange");
            ChartMath.Range target = (ChartMath.Range)field(chart, "targetYRange");
            check(range.min == target.min && range.max == target.max, "entry axes stay fixed on model extents instead of following animated magnitudes");
        }
    }

    private void verifyUpdateGeometry() throws Exception {
        ChartSeries display = displayed().first(), source = originals.first();
        int dimension = type == ChartType.HEATMAP ? 2 : 0;
        // A heatmap's first two dimensions and a gauge's bounds are structural;
        // the first numeric magnitude must still be transitioning.
        check(Math.abs(display.value(0, dimension) - source.value(0, dimension)) > .0001f,
            "updated magnitude has not jumped directly to the target");
    }

    private void verifyImmediateModes() throws Exception {
        ui.setReducedMotion(true); updateData(); stage.act(0); draw();
        check(!chart.isAnimating(), "reduced motion publishes targets without elapsed animation time");
        verifyRenderedTargets(); verifySourceValues();
        ui.setReducedMotion(false); chart.animations(false); updateData(); stage.act(0); draw();
        check(!chart.isAnimating(), "explicitly disabled animation publishes targets immediately");
        verifyRenderedTargets(); verifySourceValues();
    }

    private void updateData() {
        for (int s = 0; s < originals.size; s++) {
            ChartSeries item = originals.get(s); float[][] rows = copy(item);
            for (int r = 0; r < rows.length; r++) for (int d = 0; d < rows[r].length; d++) {
                if (type == ChartType.HEATMAP && d < 2 || type == ChartType.GAUGE && d > 0) continue;
                if (type == ChartType.CANDLESTICK || type == ChartType.BOXPLOT) rows[r][d] = rows[r][d] * (1.04f + r * .025f) + 7;
                else if (type == ChartType.GAUGE) rows[r][d] = rows[r][d] > 55 ? 38 : 76;
                else rows[r][d] = rows[r][d] * (.56f + ((r + d + s) % 4) * .16f) + 9 + (r % 3) * 3;
            }
            item.setRows(rows); expected.set(s, rows);
        }
    }

    private void verifySourceValues() {
        for (int s = 0; s < originals.size; s++) compareRows(originals.get(s), expected.get(s), "animation preserves application-owned source values");
    }

    private void verifyRenderedTargets() throws Exception {
        Array<ChartSeries> displayed = displayed();
        for (int s = 0; s < originals.size; s++) compareRows(displayed.get(s), expected.get(s), "settled rendered snapshot equals source target");
    }

    private void compareRows(ChartSeries item, float[][] rows, String label) {
        boolean same = item.size() == rows.length;
        for (int r = 0; same && r < rows.length; r++) {
            same = item.dimensions(r) == rows[r].length;
            for (int d = 0; same && d < rows[r].length; d++) same = Float.floatToIntBits(item.value(r, d)) == Float.floatToIntBits(rows[r][d]);
        }
        check(same, label + " (" + item.getName() + ")");
    }

    private void hover() throws Exception {
        float x = number(chart, "plotX"), y = number(chart, "plotY"), w = number(chart, "plotWidth"), h = number(chart, "plotHeight");
        float lx = x + w * .42f, ly = y + h * .55f;
        if (type == ChartType.PIE || type == ChartType.DONUT) {
            ChartSeries item = originals.first(); double total = ChartMath.positiveTotalDouble(item);
            float angle = (float)Math.toRadians(90 - item.value(0) / total * 180);
            float radius = Math.min(w, h) * .42f * .78f;
            lx = x + w * .5f + (float)Math.cos(angle) * radius; ly = y + h * .5f + (float)Math.sin(angle) * radius;
        } else if (type == ChartType.GAUGE) {
            lx = x + w * .5f; ly = y + h * .5f + Math.min(w, h) * .42f * .85f;
        } else if (type == ChartType.RADAR) {
            lx = x + w * .5f; ly = y + h * .5f - Math.min(w, h) * .2f;
        } else if (type == ChartType.FUNNEL) {
            lx = x + w * .5f; ly = y + h - h / originals.first().size() * 1.5f;
        } else if (type == ChartType.HEATMAP) {
            lx = x + w / 12; ly = y + h / 8;
        } else if (type == ChartType.CANDLESTICK || type == ChartType.BOXPLOT) {
            Vector2 local = financialPosition(0, 2); lx = local.x; ly = local.y;
        } else if (type == ChartType.SCATTER) {
            ChartSeries item = originals.first();
            ChartMath.Range xr = (ChartMath.Range)field(chart, "animatedXRange"), yr = (ChartMath.Range)field(chart, "animatedYRange");
            lx = x + xr.normalize(item.value(2, 0)) * w; ly = y + yr.normalize(item.value(2, 1)) * h;
        }
        Vector2 position = chart.localToStageCoordinates(new Vector2(lx, ly));
        stage.stageToScreenCoordinates(position);
        stage.mouseMoved(Math.round(position.x), Math.round(position.y));
    }

    private void verifyFinancialGrouping() throws Exception {
        if (type != ChartType.CANDLESTICK && type != ChartType.BOXPLOT) return;
        Vector2 first = financialPosition(0, 2), second = financialPosition(1, 2);
        check(second.x - first.x > 26, "identical financial tuples have distinct, non-overlapping series centers");
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            for (int s = 0; s < 2; s++) {
                Vector2 local = financialPosition(s, 2);
                int color = pixmap.getPixel(Math.round(chart.getX() + local.x), Math.round(chart.getY() + local.y));
                int r = color >>> 24, g = color >>> 16 & 255, b = color >>> 8 & 255;
                check(Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 20,
                    "actual GL output contains financial series " + s + " at its own category slot");
            }
        } finally { pixmap.dispose(); }
    }

    private void verifyFinancialPointerTargets() throws Exception {
        if (type != ChartType.CANDLESTICK && type != ChartType.BOXPLOT) return;
        for (int s = 0; s < 2; s++) {
            Vector2 position = chart.localToStageCoordinates(financialPosition(s, 2));
            stage.stageToScreenCoordinates(position);
            stage.mouseMoved(Math.round(position.x), Math.round(position.y));
            check(chart.getHoveredIndex() == 2 && number(chart, "hoverSeriesIndex") == s,
                "Stage pointer identifies financial series " + s + " instead of the overlaid first series");
        }
    }

    private Vector2 financialPosition(int series, int category) throws Exception {
        float w = number(chart, "plotWidth"), h = number(chart, "plotHeight"), band = w / 6;
        Method offset = ChartView.class.getDeclaredMethod("financialSeriesOffset", float.class, float.class, float.class, float.class);
        offset.setAccessible(true);
        float dx = ((Number)offset.invoke(null, band, (float)series, 1f, 2f)).floatValue();
        ChartSeries item = originals.get(series);
        float value = type == ChartType.CANDLESTICK ? (item.value(category, 0) + item.value(category, 1)) * .5f : item.value(category, 2);
        ChartMath.Range range = (ChartMath.Range)field(chart, "animatedYRange");
        return new Vector2(number(chart, "plotX") + (category + .5f) * band + dx,
            number(chart, "plotY") + range.normalize(value) * h);
    }

    private void toggleFirstLegend() throws Exception {
        if (type == ChartType.PIE || type == ChartType.DONUT) {
            // Circular legends identify slices rather than series and are not
            // interactive in the current API. Exercise the same visibility
            // transition through the public model instead of faking a click.
            originals.first().visible(false);
            report.append("NOTE ").append(type).append(" / slice legend is non-interactive; series visibility uses public API\n");
            return;
        }
        Array<?> hits = (Array<?>)field(chart, "legendHits");
        check(hits.size > 0, "interactive series legend exposes a hit target");
        Object hit = hits.first();
        Vector2 position = chart.localToStageCoordinates(new Vector2(
            number(hit, "x") + number(hit, "width") * .5f, number(hit, "y") + number(hit, "height") * .5f));
        stage.stageToScreenCoordinates(position);
        stage.touchDown(Math.round(position.x), Math.round(position.y), 0, Input.Buttons.LEFT);
        stage.touchUp(Math.round(position.x), Math.round(position.y), 0, Input.Buttons.LEFT);
    }

    private void advance(float seconds) {
        int steps = Math.max(1, Math.round(seconds / STEP));
        for (int i = 0; i < steps; i++) stage.act(STEP);
    }
    private void settle() {
        for (int i = 0; i < 360; i++) { stage.act(STEP); if (!chart.isAnimating() && i >= 40) return; }
        throw new AssertionError("Animation did not settle within six seconds of Stage.act time");
    }
    private void draw() { ui.fonts().update(); ScreenUtils.clear(ui.theme().background); stage.draw(); }

    private Frame capture() {
        String relative = type.name().toLowerCase(Locale.ROOT) + "/" + PHASES[phase] + ".png";
        FileHandle file = Gdx.files.absolute(output).child(relative); file.parent().mkdirs();
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        Frame frame;
        try { PixmapIO.writePNG(file, pixmap, -1, true); frame = pixels(pixmap); }
        finally { pixmap.dispose(); }
        captures++;
        html.append("<figure><a href='").append(relative).append("'><img src='").append(relative).append("' loading='lazy'></a><figcaption>")
            .append(PHASES[phase]).append("</figcaption></figure>");
        report.append("CAPTURE ").append(type).append('/').append(PHASES[phase]).append(" plotHash=").append(frame.hash).append('\n');
        return frame;
    }
    private Frame pixels() {
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { return pixels(pixmap); } finally { pixmap.dispose(); }
    }
    private Frame pixels(Pixmap pixmap) {
        try {
            int x = Math.round(chart.getX() + number(chart, "plotX")) + 2, y = Math.round(chart.getY() + number(chart, "plotY")) + 2;
            int w = Math.max(1, (int)number(chart, "plotWidth") - 4), h = Math.max(1, (int)number(chart, "plotHeight") - 4);
            int[] data = new int[w * h]; long hash = 0xcbf29ce484222325L;
            for (int row = 0; row < h; row++) for (int column = 0; column < w; column++) {
                int color = pixmap.getPixel(x + column, y + row); data[row * w + column] = color;
                hash = (hash ^ color) * 0x100000001b3L;
            }
            return new Frame(data, Long.toHexString(hash));
        } catch (Exception error) { throw new RuntimeException(error); }
    }
    private static int difference(Frame a, Frame b) {
        if (a.pixels.length != b.pixels.length) throw new AssertionError("Plot viewport changed between deterministic frames");
        int count = 0;
        for (int i = 0; i < a.pixels.length; i++) {
            int x = a.pixels[i], y = b.pixels[i];
            int delta = Math.abs((x >>> 24) - (y >>> 24)) + Math.abs((x >>> 16 & 255) - (y >>> 16 & 255)) + Math.abs((x >>> 8 & 255) - (y >>> 8 & 255));
            if (delta > 15) count++;
        }
        return count;
    }
    private static final class Frame { final int[] pixels; final String hash; Frame(int[] pixels, String hash) { this.pixels = pixels; this.hash = hash; } }

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++; report.append("PASS ").append(type).append(" / ").append(message).append('\n');
    }
    private void finish() {
        if (finished) return; finished = true;
        report.append("\nCaptures: ").append(captures).append("\nAssertions: ").append(assertions).append("\nFailures: ").append(failures.size()).append('\n');
        FileHandle directory = Gdx.files.absolute(output); directory.mkdirs();
        directory.child("animation-report.txt").writeString(report.toString(), false, "UTF-8");
        html.append("<p>Captures: ").append(captures).append(" · assertions: ").append(assertions).append(" · failures: ").append(failures.size()).append("</p></html>");
        directory.child("index.html").writeString(html.toString(), false, "UTF-8");
        System.out.println("CHART_ANIMATION_QA_FINISHED captures=" + captures + " assertions=" + assertions + " failures=" + failures.size());
        if (!failures.isEmpty()) throw new IllegalStateException("Chart animation QA failed: " + failures);
        if (captures != ChartType.values().length * PHASES.length) throw new IllegalStateException("Incomplete chart capture coverage");
        System.out.println("CHART_ANIMATION_QA_OK " + directory.file().getAbsolutePath());
        Gdx.app.exit();
    }

    @SuppressWarnings("unchecked") private Array<ChartSeries> displayed() throws Exception { return (Array<ChartSeries>)field(chart, "renderSeries"); }
    private float presence() throws Exception {
        Object motion = field(chart, "animation"); Method opacity = motion.getClass().getDeclaredMethod("opacity", ChartSeries.class); opacity.setAccessible(true);
        return ((Number)opacity.invoke(motion, displayed().first())).floatValue();
    }
    private static Object field(Object owner, String name) throws Exception { Field field = owner.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(owner); }
    private static float number(Object owner, String name) throws Exception { return ((Number)field(owner, name)).floatValue(); }
    private static float[][] copy(ChartSeries item) {
        float[][] rows = new float[item.size()][];
        for (int r = 0; r < rows.length; r++) { rows[r] = new float[item.dimensions(r)]; for (int d = 0; d < rows[r].length; d++) rows[r][d] = item.value(r, d); }
        return rows;
    }
    private static String title(ChartType type) { return type.name().replace('_', ' ') + " / data and interaction transitions"; }
    private static String escape(String value) { return value.replace("&", "&amp;").replace("<", "&lt;").replace("'", "&#39;"); }
    private static float[][] sample(ChartType type, int series) {
        float offset = series * 9;
        switch (type) {
            case SCATTER: return new float[][] {{12, 31 + offset}, {21, 66 - offset}, {38, 52 + offset}, {52, 89 - offset}, {74, 61 + offset}, {88, 96 - offset}};
            case RADAR: return new float[][] {{78 - offset, 52 + offset, 88 - offset, 66 + offset, 92 - offset, 72 + offset}};
            case GAUGE: return new float[][] {{72 - offset, 0, 100}};
            case HEATMAP:
                float[][] cells = new float[24][3];
                for (int i = 0; i < cells.length; i++) cells[i] = new float[] {i % 6, i / 6, 18 + (i * 17 + series * 9) % 82};
                return cells;
            case CANDLESTICK: return new float[][] {{42, 56, 34, 63}, {55, 47, 41, 66}, {48, 68, 39, 76}, {69, 61, 55, 83}, {62, 78, 52, 87}, {80, 71, 64, 94}};
            case BOXPLOT: return new float[][] {{12, 24, 33, 47, 58}, {19, 29, 44, 58, 72}, {24, 41, 55, 68, 86}, {17, 35, 48, 62, 77}, {32, 47, 62, 77, 96}, {28, 41, 59, 71, 91}};
            case FUNNEL: return new float[][] {{100}, {82}, {64}, {47}, {31}, {18}};
            case PIE: case DONUT: return new float[][] {{35 + offset}, {24}, {18}, {13}, {7}, {3}};
            default: return new float[][] {{32 + offset}, {58 - offset}, {46 + offset}, {81 - offset}, {63 + offset}, {96 - offset}};
        }
    }
}
