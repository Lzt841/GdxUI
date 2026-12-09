import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.chart.*;
import com.lzt841.gdxui.data.UiDataTable;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.*;
import com.lzt841.ui.demo.ComponentGallery;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

/** Repeatable desktop GL workload, also usable against a saved baseline classpath.
 * Timings exclude PNG encoding, include the same GL calls in both versions, and
 * are observations on this host, never claims about physical mobile devices. */
public final class FullUiPerformanceQaLauncher extends ApplicationAdapter {
    private static final int WARMUP = 80, SAMPLES = Math.max(1, Integer.getInteger("gdxui.qa.samples", 240));
    private final int width, height;
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder(
        "scene\ttheme\twidth\theight\tbuild_ms\tact_median_ms\tdraw_median_ms\tframe_median_ms\tframe_p95_ms\tallocated_bytes_per_frame\tdraw_calls\ttexture_bindings\tvertices"
        + "\tact_p95_ms\tdraw_p95_ms\tgl_finish_median_ms\tgl_finish_p95_ms\n");
    private UiContext ui;
    private UiStage stage;
    private UiScrollPane scroll;
    private UiCodeEditor editor;
    private ComponentGallery gallery;
    private Object allocationBean;
    private Method allocationMethod;

    private FullUiPerformanceQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = new FileHandle(output);
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI full performance QA");
        // The gallery restores settings from GdxUI preferences during construction.
        // Never read or change the desktop user's saved settings for a benchmark.
        config.setPreferencesConfig(new FileHandle(args[2]).child("preferences").file().getAbsolutePath(), Files.FileType.Absolute);
        config.setWindowedMode(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false);
        config.setForegroundFPS(0); config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new FullUiPerformanceQaLauncher(
            Integer.parseInt(args[0]), Integer.parseInt(args[1]), args[2]), config);
    }
    @Override public void create() {
        output.mkdirs();
        String sources = PerformanceBaseline.sources(UiContext.class, UiTextArea.class, TextAreaModel.class,
            com.lzt841.gdxui.layout.UiResponsiveGrid.class)
            + PerformanceBaseline.sourcesFor(System.getProperty("gdxui.qa.expectedFont"),
                com.lzt841.gdxui.freetype.FreeTypeUiFontProvider.class)
            + PerformanceBaseline.sourcesFor(System.getProperty("gdxui.qa.expectedEditor"), com.lzt841.editor.CodeEditor.class);
        output.child("environment.txt").writeString("samples=" + SAMPLES + "\njava=" + System.getProperty("java.version")
            + "\nGL_renderer=" + Gdx.gl.glGetString(GL20.GL_RENDERER) + "\n" + sources, false, "UTF-8");
        initAllocations();
        Preferences prefs = Gdx.app.getPreferences("GdxUI");
        prefs.clear(); prefs.putBoolean("reducedMotion", true);
        ui = new UiContext(); ui.setReducedMotion(true); ui.setLocale("en"); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(width, height, true);
        try {
            for (boolean dark : new boolean[]{false, true}) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                for (String scene : new String[]{"text-controls", "table", "tabs", "charts", "editor", "gallery"}) {
                    String selected = System.getProperty("gdxui.qa.scenes");
                    if (selected != null && !Arrays.asList(selected.split(",")).contains(scene)) continue;
                    run(scene, dark);
                }
            }
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            System.out.print(report); System.out.println("FULL_UI_PERFORMANCE_QA_OK");
        } finally {
            disposeScene();
            stage.dispose(); ui.dispose(); Gdx.app.exit();
        }
    }
    private void disposeScene() {
        if (editor != null) { editor.dispose(); editor = null; }
        if (gallery != null) { gallery.dispose(); gallery = null; }
    }
    private void run(String name, boolean dark) {
        disposeScene();
        stage.setKeyboardFocus(null); stage.clear(); scroll = null;
        long start = System.nanoTime();
        if ("text-controls".equals(name)) textControls();
        else if ("table".equals(name)) table();
        else if ("tabs".equals(name)) tabs();
        else if ("charts".equals(name)) charts();
        else if ("editor".equals(name)) editor();
        else gallery();
        long buildNanos = System.nanoTime() - start;
        if (ui.theme().dark != dark || !ui.isReducedMotion() || ui.metrics().getUiScale() != 1
            || ui.metrics().getFontScale() != 1 || ui.metrics().getPaddingScale() != 1
            || ui.metrics().getMarginScale() != 1 || ui.metrics().getSpacingScale() != 1)
            throw new AssertionError("Scene changed its benchmark theme, motion or scale: " + name);
        int settled = 0; long generation = ui.fonts().generation(), emojiGeneration = ui.fonts().emoji().generation();
        for (int frame = 0; frame < WARMUP || settled < 24; frame++) {
            if (frame > 1200) throw new AssertionError("Font or emoji resources did not settle: " + name);
            if (scroll != null && "table".equals(name)) {
                scroll.setScrollY(frame % 2 == 0 ? 0 : 2); scroll.updateVisualScroll();
            }
            renderFrame();
            settled = queuesEmpty() && ui.fonts().generation() == generation
                && ui.fonts().emoji().generation() == emojiGeneration ? settled + 1 : 0;
            generation = ui.fonts().generation();
            emojiGeneration = ui.fonts().emoji().generation();
        }
        long[] actTimes = new long[SAMPLES], drawTimes = new long[SAMPLES], frameTimes = new long[SAMPLES], waits = new long[SAMPLES];
        PerformanceAllocationRecording recording = PerformanceAllocationRecording.start(
            output.child((dark ? "dark-" : "light-") + name + ".jfr").file().toPath());
        Gdx.gl.glFinish(); long allocatedBefore = allocations();
        long allocated;
        try {
            for (int frame = 0; frame < SAMPLES; frame++) {
                // Alternate nearby positions without forcing full layout or making
                // screenshots depend on sample count. Exercise scrolling separately
                // from the stable retained-text scenes.
                if (scroll != null && "table".equals(name)) {
                    scroll.setScrollY(frame % 2 == 0 ? 0 : 2); scroll.updateVisualScroll();
                }
                long frameStart = System.nanoTime(); ui.updateFonts();
                long actStart = System.nanoTime(); stage.act(1f / 60);
                long drawStart = System.nanoTime(); ScreenUtils.clear(ui.theme().background); stage.draw();
                long drawEnd = System.nanoTime();
                actTimes[frame] = drawStart - actStart; drawTimes[frame] = drawEnd - drawStart;
                // Finish outside CPU submission timing to prevent hiding GPU backlog
                // in later frames. The frame measure explicitly includes this wait.
                Gdx.gl.glFinish(); long frameEnd = System.nanoTime();
                waits[frame] = frameEnd - drawEnd; frameTimes[frame] = frameEnd - frameStart;
            }
            allocated = allocations() - allocatedBefore;
        } finally { recording.close(); }
        if (!queuesEmpty() || ui.fonts().generation() != generation || ui.fonts().emoji().generation() != emojiGeneration)
            throw new AssertionError("Font or emoji loading contaminated steady samples: " + name);
        if (scroll != null) { scroll.setScrollY(0); scroll.updateVisualScroll(); }
        GLProfiler profiler = new GLProfiler(Gdx.graphics); profiler.enable();
        long calls, binds, vertices;
        try { profiler.reset(); renderFrame(); calls = profiler.getDrawCalls(); binds = profiler.getTextureBindings(); vertices = (long)profiler.getVertexCount().total; }
        finally { profiler.disable(); }
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            if ("table".equals(name)) verifyTableText(pixels);
            PixmapIO.writePNG(output.child((dark ? "dark-" : "light-") + name + ".png"), pixels, -1, true);
        }
        finally { pixels.dispose(); }
        if ("editor".equals(name) && Boolean.getBoolean("gdxui.qa.gutterChecks")) captureGutterChecks(dark);
        if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error: " + name);
        String line = name + '\t' + (dark ? "dark" : "light") + '\t' + width + '\t' + height
            + '\t' + ms(buildNanos) + '\t' + ms(percentile(actTimes, .5)) + '\t' + ms(percentile(drawTimes, .5))
            + '\t' + ms(percentile(frameTimes, .5)) + '\t' + ms(percentile(frameTimes, .95))
            + '\t' + (allocationMethod == null ? -1 : allocated / SAMPLES) + '\t' + calls + '\t' + binds + '\t' + vertices
            + '\t' + ms(percentile(actTimes, .95)) + '\t' + ms(percentile(drawTimes, .95))
            + '\t' + ms(percentile(waits, .5)) + '\t' + ms(percentile(waits, .95)) + '\n';
        report.append(line); System.out.print(line);
        output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
    }
    private boolean queuesEmpty() {
        return ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0 && ui.fonts().emoji().pendingUploadCount() == 0;
    }
    private void renderFrame() { ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw(); }
    private Table root() { Table root = new Table(); root.setFillParent(true); root.pad(12); stage.addActor(root); return root; }
    private void textControls() {
        Table root = root(), labels = new Table();
        for (int row = 0; row < 24; row++) {
            for (int col = 0; col < 4; col++) labels.add(new UiLabel(ui,
                "项目 " + row + "/" + col + "  Clear text 😀", 12)).growX().minWidth(0).height(20);
            labels.row();
        }
        root.add(labels).growX().row();
        for (int row = 0; row < 4; row++) {
            Table fields = new Table();
            for (int col = 0; col < 3; col++) fields.add(new UiTextField(ui, "Name").text("Value " + row + "/" + col)).growX().minWidth(0).height(32).pad(2);
            root.add(fields).growX().row();
        }
        Table buttons = new Table();
        for (int i = 0; i < 6; i++) buttons.add(new UiButton(ui, "Action " + i)).growX().minWidth(0).height(34).pad(2);
        root.add(buttons).growX();
    }
    private void table() {
        UiDataTable table = new UiDataTable(ui, "Project", "Owner", "Status", "Description", "Region", "Version", "Created", "Updated") {
            @Override public float getPrefWidth() { return 8 * 120; }
        };
        String[][] rows = new String[2000][8];
        for (int row = 0; row < rows.length; row++) for (int col = 0; col < 8; col++)
            rows[row][col] = "Long cell " + row + "/" + col + " · 需要省略的内容";
        table.setRows(rows); scroll = new UiScrollPane(ui, table); scroll.setScrollingDisabled(false, false); scroll.setFadeScrollBars(false);
        root().add(scroll).grow().minSize(0);
    }
    private void verifyTableText(Pixmap pixels) {
        // Inside the first column, row fills and dividers are horizontally uniform.
        // Compare against the empty left gutter on the SAME scanline: a frame
        // containing only stripes and borders must not count as a text workload.
        Vector2 a = new Vector2(6, scroll.getHeight() * .25f), b = new Vector2(90, scroll.getHeight() * .75f);
        stage.getViewport().project(scroll.localToStageCoordinates(a));
        stage.getViewport().project(scroll.localToStageCoordinates(b));
        float sx = (float)pixels.getWidth() / Gdx.graphics.getWidth(), sy = (float)pixels.getHeight() / Gdx.graphics.getHeight();
        int left = Math.round(a.x * sx), right = Math.round(b.x * sx);
        int bottom = Math.round(a.y * sy), top = Math.round(b.y * sy);
        if (left < 0 || right > pixels.getWidth() || bottom < 0 || top > pixels.getHeight() || left >= right || bottom >= top)
            throw new AssertionError("Table text sample is outside its framebuffer");
        for (int y = bottom; y < top; y++) {
            int background = pixels.getPixel(left, y) >>> 24;
            for (int x = left + 1; x < right; x++)
                if (Math.abs((pixels.getPixel(x, y) >>> 24) - background) > 32) return;
        }
        throw new AssertionError("No visible table body text at " + width + "x" + height);
    }
    private void tabs() {
        Table root = root(); String[] names = new String[256];
        for (int i = 0; i < names.length; i++) names[i] = "Document " + i;
        for (int i = 0; i < 6; i++) root.add(new UiTabs(ui, names)).growX().minWidth(0).height(42).padBottom(8).row();
    }
    private void charts() {
        Table root = root();
        for (int i = 0; i < 3; i++) {
            ChartView chart = new ChartView(ui).type(i == 0 ? ChartType.LINE : i == 1 ? ChartType.BAR : ChartType.SCATTER)
                .title("Measured chart " + i).animations(false);
            String[] categories = new String[24]; float[] a = new float[24], b = new float[24];
            for (int j = 0; j < 24; j++) { categories[j] = "Category " + j; a[j] = 10 + (j * 17 % 90); b[j] = 12 + (j * 23 % 80); }
            chart.categories(categories); chart.addSeries("Current period", a); chart.addSeries("Previous period", b);
            root.add(chart).grow().minSize(0).row();
        }
    }
    private void editor() {
        editor = new UiCodeEditor(ui); StringBuilder text = new StringBuilder();
        for (int i = 0; i < 4000; i++) text.append("private final String value").append(i).append(" = \"Retained editor text\"; // line ").append(i).append('\n');
        editor.setText(text.toString()); editor.setFileName("Large_document_for_stable_frame_measurements.java");
        root().add(editor).grow().minSize(0);
    }
    // Additional reference frames only; keep all navigation and PNG work outside the samples.
    private void captureGutterChecks(boolean dark) {
        com.lzt841.editor.CodeEditor source = editor.getEditor();
        boolean revisited = false;
        for (int line : new int[] {98, 354, 98, 998}) {
            source.scrollLineToCenter(line);
            renderFrame();
            if (source.getScrollY() <= 0) throw new AssertionError("Expected visible noninitial editor rows");
            saveGutterFrame(dark, line == 98 && revisited ? "return-98" : "line-" + line);
            if (line == 98) revisited = true;
        }
        source.setZoomScale(1.5f);
        saveGutterFrame(dark, "zoom");
        source.setLineNumbersVisible(false);
        saveGutterFrame(dark, "hidden");
        source.setLineNumbersVisible(true);
        editor.setText("one\ntwo\nthree");
        saveGutterFrame(dark, "short");
    }
    private void saveGutterFrame(boolean dark, String label) {
        renderFrame();
        Pixmap frame = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child((dark ? "dark-" : "light-") + "gutter-" + label + ".png"), frame, -1, true); }
        finally { frame.dispose(); }
    }
    private void gallery() {
        System.setProperty("gdxui.page", "Components");
        gallery = new ComponentGallery(ui); root().add(gallery).grow().minSize(0);
    }
    private void initAllocations() {
        try {
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean");
            allocationBean = ManagementFactory.getThreadMXBean();
            if (!type.isInstance(allocationBean)) return;
            type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
            allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException ignored) { allocationMethod = null; }
    }
    private long allocations() {
        if (allocationMethod == null) return 0;
        try { return ((Number)allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue(); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static long percentile(long[] source, double p) { long[] sorted = source.clone(); Arrays.sort(sorted); return sorted[(int)((sorted.length - 1) * p)]; }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0); }
}
