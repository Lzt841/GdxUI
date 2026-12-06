import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.data.UiDataTable;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiScrollPane;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

/** Measures the same weighted 256-column scene against saved baseline classes.
 * PNG encoding and warmup are outside timings. Frame time includes glFinish.
 * Phone-sized windows remain desktop GL measurements. */
public final class TableViewportPerformanceQaLauncher extends ApplicationAdapter {
    private static final int COLUMNS = 256, ROWS = 1000, SAMPLES = 80;
    private final int width, height;
    private final FileHandle output;
    private UiContext ui;
    private UiStage stage;
    private UiDataTable table;
    private UiScrollPane pane, outer;
    private Object allocationBean;
    private Method allocationMethod;
    private final StringBuilder report = new StringBuilder(
        "scene\ttheme\tposition\twidth\theight\tframe_median_ms\tframe_p95_ms\tallocated_bytes_per_frame\tdraw_calls\ttexture_bindings\tvertices\n");

    private TableViewportPerformanceQaLauncher(String[] args) {
        width = Integer.parseInt(args[0]); height = Integer.parseInt(args[1]); output = new FileHandle(args[2]);
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI wide-table viewport QA");
        config.setWindowedMode(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new TableViewportPerformanceQaLauncher(args), config);
    }
    @Override public void create() {
        output.mkdirs(); initAllocations(); ui = new UiContext(); ui.setReducedMotion(true);
        ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(width, height, true);
        try {
            for (boolean dark : new boolean[]{false, true}) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                for (int scene = 0; scene < 4; scene++) {
                    build(scene);
                    for (int position = 0; position < 3; position++) run(scene, position, dark);
                }
            }
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            selectionRegression();
            System.out.print(report); System.out.println("TABLE_VIEWPORT_QA_OK");
        } finally { stage.dispose(); ui.dispose(); Gdx.app.exit(); }
    }
    private void build(int scene) {
        stage.clear(); outer = null;
        String[] columns = new String[COLUMNS];
        String[][] rows = new String[ROWS][COLUMNS];
        float[] weights = new float[COLUMNS];
        for (int col = 0; col < COLUMNS; col++) {
            columns[col] = "Column " + col; weights[col] = 1 + col % 3;
            for (int row = 0; row < ROWS; row++) rows[row][col] = "Cell " + row + "/" + col + " long retained content";
        }
        table = new UiDataTable(ui, columns) { @Override public float getPrefWidth() { return 30720; } };
        table.weights(weights); table.setRows(rows); table.sort(5, false);
        if (scene == 0) pane = new UiScrollPane(ui, table);
        else if (scene == 1) {
            Container<UiDataTable> content = new Container<UiDataTable>(table).pad(12, 29, 8, 17).fill();
            pane = new UiScrollPane(ui, content);
        } else {
            Group content = new Group(); content.setTransform(false); content.setSize(33000, table.getPrefHeight() + 50);
            Group transform = new Group(); transform.setBounds(30, 20, 32000, table.getPrefHeight());
            if (scene == 2) {
                transform.setOrigin(0, table.getPrefHeight()); transform.setScale(.96f, 1.02f); transform.setRotation(.4f);
            } else {
                transform.setTransform(false); transform.setScale(2, 1); transform.setRotation(0);
            }
            table.setSize(table.getPrefWidth(), table.getPrefHeight());
            transform.addActor(table); content.addActor(transform);
            pane = new UiScrollPane(ui, content);
        }
        pane.setScrollingDisabled(false, false); pane.setFadeScrollBars(false); pane.setSmoothScrolling(false);
        if (scene == 1) {
            Group host = new Group(); host.setTransform(false); host.setSize(width + 240, height + 160);
            pane.setBounds(80, 30, width + 80, height + 40); host.addActor(pane);
            outer = new UiScrollPane(ui, host); outer.setBounds(20, 20, width - 40, height - 40);
            outer.setScrollingDisabled(false, false);
            outer.setFadeScrollBars(false); outer.setSmoothScrolling(false);
            stage.addActor(outer); outer.validate(); outer.setScrollX(110); outer.setScrollY(65); outer.updateVisualScroll();
        } else { pane.setBounds(20, 20, width - 40, height - 40); stage.addActor(pane); }
        pane.validate();
    }
    private void run(int scene, int position, boolean dark) {
        pane.setScrollPercentX(position * .49f);
        pane.setScrollY(position == 0 ? 0 : position == 1 ? 100.5f : 22000.25f);
        pane.updateVisualScroll();
        long generation = -1; int stable = 0;
        for (int frame = 0; frame < 80 || stable < 24; frame++) {
            if (frame > 1200) throw new AssertionError("Fonts did not settle");
            renderFrame(); long next = ui.fonts().generation();
            stable = next == generation && ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0 ? stable + 1 : 0;
            generation = next;
        }
        long[] times = new long[SAMPLES]; long before = allocations();
        for (int frame = 0; frame < SAMPLES; frame++) { long start = System.nanoTime(); renderFrame(); times[frame] = System.nanoTime() - start; }
        long allocated = allocations() - before;
        if (generation != ui.fonts().generation()) throw new AssertionError("Font changes in steady samples");
        GLProfiler profiler = new GLProfiler(Gdx.graphics); profiler.enable();
        int calls, binds; long vertices;
        try { profiler.reset(); renderFrame(); calls = profiler.getDrawCalls(); binds = profiler.getTextureBindings(); vertices = (long)profiler.getVertexCount().total; }
        finally { profiler.disable(); }
        String name = (dark ? "dark" : "light") + "-scene" + scene + "-position" + position;
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child(name + ".png"), pixels, -1, true); } finally { pixels.dispose(); }
        if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error");
        Arrays.sort(times);
        report.append(scene).append('\t').append(dark ? "dark" : "light").append('\t').append(position).append('\t')
            .append(width).append('\t').append(height).append('\t').append(ms(times[SAMPLES / 2])).append('\t')
            .append(ms(times[(int)((SAMPLES - 1) * .95)])).append('\t').append(allocationMethod == null ? -1 : allocated / SAMPLES)
            .append('\t').append(calls).append('\t').append(binds).append('\t').append(vertices).append('\n');
        output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
    }
    private void renderFrame() {
        ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw(); Gdx.gl.glFinish();
    }

    /** Separate from all timed samples and original scene captures. Empty cells
     * leave the selected background available for an actual framebuffer check. */
    private void selectionRegression() {
        StringBuilder checks = new StringBuilder(
            "Selection regression uses real GL and Stage keyboard DOWN/HOME events; smooth-lag alone invokes select reflectively.\n"
            + "Expected scroll coordinates and sample rectangles are precomputed from fixture geometry; no production coordinate helper is reused.\n"
            + "Every PASS requires changed pixels matching the selected-background blend inside the expected visible part of the row.\n"
            + "Images and checks are outside all performance samples and do not change original screenshot names.\n");
        output.child("selection-report.txt").writeString(checks.toString(), false, "UTF-8");
        try {
            if (width < 300 || height < 360) throw new AssertionError("Selection fixtures need at least 300x360 desktop pixels");
            for (boolean dark : new boolean[]{false, true}) {
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                String theme = dark ? "dark-" : "light-";
                for (int scene = 0; scene < 7; scene++) {
                    SelectionFixture fixture = buildSelection(scene);
                    if (!stage.setKeyboardFocus(table)) throw new AssertionError("Cannot focus selection table");
                    drawSelectionFrame();
                    Pixmap before = framebuffer();
                    try {
                        if (scene == 5) {
                            // Preserve the deliberate amountY/visualAmountY lag:
                            // Stage.act would advance the animation before select.
                            assertClose("smooth visual before select", 0, pane.getVisualScrollY());
                            Method select = UiDataTable.class.getDeclaredMethod("select", int.class);
                            select.setAccessible(true); select.invoke(table, 10);
                        } else {
                            for (int row = 0; row <= 10; row++) {
                                if (!stage.keyDown(Input.Keys.DOWN)) throw new AssertionError("Table did not handle DOWN at row " + row);
                                stage.keyUp(Input.Keys.DOWN);
                            }
                        }
                        checkSelection(theme + fixture.name, fixture, 10, fixture.expectedScrollY, fixture.sample, before, checks);
                    } finally { before.dispose(); }
                    if (scene == 0 || scene == 1) {
                        // Exercise the upward reveal independently, from an
                        // already selected lower row and settled scroll state.
                        Pixmap lower = framebuffer();
                        try {
                            if (!stage.keyDown(Input.Keys.HOME)) throw new AssertionError("Table did not handle HOME");
                            stage.keyUp(Input.Keys.HOME);
                            Rectangle sample = scene == 0 ? new Rectangle(50, 284, 150, 24) : new Rectangle(50, 244, 150, 50);
                            checkSelection(theme + fixture.name + "-home", fixture, 0, scene == 0 ? 520 : 1100,
                                sample, lower, checks);
                        } finally { lower.dispose(); }
                    }
                }
            }
            checks.append("TABLE_SELECTION_QA_OK\n");
            output.child("selection-report.txt").writeString(checks.toString(), false, "UTF-8");
        } catch (Throwable failure) {
            checks.append("FAIL ").append(failure).append('\n');
            output.child("selection-report.txt").writeString(checks.toString(), false, "UTF-8");
            if (failure instanceof Error) throw (Error)failure;
            throw new IllegalStateException("Table selection GL regression failed", failure);
        }
    }

    private SelectionFixture buildSelection(int scene) {
        stage.setKeyboardFocus(null); stage.clear(); outer = null;
        table = new UiDataTable(ui, "A", "B", "C");
        String[][] rows = new String[20][3];
        for (String[] row : rows) Arrays.fill(row, "");
        table.setRows(rows); table.setSize(scene == 2 ? 120 : 600, table.getPrefHeight());
        // At scale 1 the table is 924 high; row 10 is y=396..440.
        assertClose("selection table height", 924, table.getHeight());
        Group content = new Group(); content.setTransform(false); content.setSize(1400, 2000);
        SelectionFixture fixture;
        if (scene == 0 || scene == 5) {
            table.setPosition(100, 600); content.addActor(table);
            if (scene == 0) {
                content.setOrigin(45, 70); content.setScale(3, 2); content.setRotation(-15);
                table.setOrigin(80, 30); table.setScale(2, 3); table.setRotation(25);
            }
            fixture = new SelectionFixture(scene == 0 ? "ignored-transforms" : "smooth-lag", scene == 0 ? 704 : 900,
                scene == 0 ? new Rectangle(50, 30, 150, 24) : new Rectangle(50, 226, 150, 24));
        } else if (scene == 1) {
            content.setSize(1400, 3000); table.setPosition(10, 20);
            Group scaled = new Group(); scaled.setBounds(100, 200, 1000, 2000);
            scaled.setOrigin(70, 100); scaled.setScale(1.3f, 2); scaled.addActor(table); content.addActor(scaled);
            // Row 10 paints at content y=932..1020, height=88.
            fixture = new SelectionFixture("scaled-origin", 1768, new Rectangle(50, 30, 150, 60));
        } else if (scene == 2) {
            content.setSize(2000, 1600); table.setPosition(30, 20);
            Group rotated = new Group(); rotated.setBounds(1000, 100, 1000, 1000);
            rotated.setOrigin(20, 50); rotated.setScale(1.5f, 2); rotated.setRotation(90);
            rotated.addActor(table); content.addActor(rotated);
            // All row corners are needed: x=200..288 and y=165..345.
            fixture = new SelectionFixture("rotated", 1255, new Rectangle(140, 180, 40, 100));
        } else if (scene == 3) {
            content.setTransform(true); content.setOrigin(40, 100); content.setScale(1.2f, 1.5f);
            table.setPosition(0, 300); content.addActor(table);
            // Direct content transform puts row 10 at y=994..1060.
            fixture = new SelectionFixture("direct-content", 706, new Rectangle(50, 30, 150, 44));
        } else {
            table.setPosition(100, 600); content.addActor(table);
            if (scene == 6) content.setTransform(true);
            fixture = new SelectionFixture(scene == 6 ? "nested-pane-child-matrix" : "nested-pane", 704,
                new Rectangle(50, 264, 150, 40));
        }
        pane = selectionPane(content, Math.min(400, width - 40), 300);
        pane.setPosition(20, 20);
        if (scene == 4 || scene == 6) {
            pane.setSize(400, 300); pane.validate();
            pane.setPosition(100, 500); pane.setOrigin(0, 50); pane.setScale(1, 1.5f); pane.setTransform(false);
            if (!pane.isTransform()) throw new AssertionError("Viewport matrix disabled by setTransform(false)");
            Group outerContent = new Group(); outerContent.setTransform(false); outerContent.setSize(1500, 2000);
            outerContent.addActor(pane);
            outer = selectionPane(outerContent, Math.min(400, width - 40), 300); outer.setPosition(20, 20);
            stage.addActor(outer); outer.setScrollX(150); outer.setScrollY(outer.getMaxY()); outer.updateVisualScroll();
            fixture.expectedOuterScrollY = 1459;
        } else stage.addActor(pane);
        fixture.expectedScrollX = scene == 2 ? 100 : 250;
        pane.setScrollX(fixture.expectedScrollX);
        if (scene == 2) pane.setScrollY(pane.getMaxY());
        if (scene != 5) pane.updateVisualScroll();
        else pane.setScrollY(900);
        return fixture;
    }

    private UiScrollPane selectionPane(Group content, float width, float height) {
        UiScrollPane result = new UiScrollPane(ui, content); result.setScrollingDisabled(false, false);
        result.setFadeScrollBars(false); result.setSize(width, height); result.validate();
        return result;
    }

    private void checkSelection(String name, SelectionFixture fixture, int selected, float expectedY,
                                Rectangle sample, Pixmap before, StringBuilder checks) {
        drawSelectionFrame();
        Pixmap after = framebuffer();
        try {
            PixmapIO.writePNG(output.child("selection-" + name + ".png"), after, -1, true);
            if (table.getSelectedIndex() != selected) throw new AssertionError(name + ": wrong selected row " + table.getSelectedIndex());
            assertClose(name + " scrollY", expectedY, pane.getScrollY());
            assertClose(name + " scrollX", fixture.expectedScrollX, pane.getScrollX());
            if (outer != null) {
                assertClose(name + " outer scrollY", fixture.expectedOuterScrollY, outer.getScrollY());
                assertClose(name + " outer scrollX", 150, outer.getScrollX());
            }
            int selectedPixels = selectedPixels(before, after, sample);
            if (selectedPixels < sample.width * sample.height / 2)
                throw new AssertionError(name + ": selected background missing from visible row sample: " + selectedPixels);
            if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError(name + ": GL error");
            checks.append("PASS ").append(name).append(" selected=").append(selected)
                .append(" scrollY=").append(pane.getScrollY()).append(" scrollX=").append(pane.getScrollX())
                .append(" visible_selected_pixels=").append(selectedPixels).append(" sample=").append(sample).append('\n');
            output.child("selection-report.txt").writeString(checks.toString(), false, "UTF-8");
        } finally { after.dispose(); }
    }

    private int selectedPixels(Pixmap before, Pixmap after, Rectangle stageArea) {
        Color surface = ui.theme().surface, selected = ui.theme().accentSoft;
        float alpha = selected.a * .68f;
        int red = Math.round((selected.r * alpha + surface.r * (1 - alpha)) * 255);
        int green = Math.round((selected.g * alpha + surface.g * (1 - alpha)) * 255);
        int blue = Math.round((selected.b * alpha + surface.b * (1 - alpha)) * 255);
        float scaleX = after.getWidth() / stage.getWidth(), scaleY = after.getHeight() / stage.getHeight();
        int left = Math.max(0, (int)Math.ceil(stageArea.x * scaleX));
        int right = Math.min(after.getWidth(), (int)Math.floor((stageArea.x + stageArea.width) * scaleX));
        int bottom = Math.max(0, (int)Math.ceil(stageArea.y * scaleY));
        int top = Math.min(after.getHeight(), (int)Math.floor((stageArea.y + stageArea.height) * scaleY));
        int count = 0;
        for (int y = bottom; y < top; y++) for (int x = left; x < right; x++) {
            int pixel = after.getPixel(x, y), old = before.getPixel(x, y);
            int r = pixel >>> 24 & 255, g = pixel >>> 16 & 255, b = pixel >>> 8 & 255;
            if (Math.abs(r - red) <= 3 && Math.abs(g - green) <= 3 && Math.abs(b - blue) <= 3
                && Math.max(Math.abs(r - (old >>> 24 & 255)), Math.max(Math.abs(g - (old >>> 16 & 255)), Math.abs(b - (old >>> 8 & 255)))) >= 4)
                count++;
        }
        return count;
    }

    private void drawSelectionFrame() {
        ui.updateFonts(); ScreenUtils.clear(ui.theme().background); stage.draw(); Gdx.gl.glFinish();
    }

    private Pixmap framebuffer() {
        return ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
    }

    private static void assertClose(String name, float expected, float actual) {
        if (Math.abs(expected - actual) > .02f) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
    }

    private static final class SelectionFixture {
        final String name;
        final float expectedScrollY;
        final Rectangle sample;
        float expectedScrollX, expectedOuterScrollY;
        SelectionFixture(String name, float expectedScrollY, Rectangle sample) {
            this.name = name; this.expectedScrollY = expectedScrollY; this.sample = sample;
        }
    }
    private void initAllocations() {
        try {
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean"); allocationBean = ManagementFactory.getThreadMXBean();
            if (!type.isInstance(allocationBean)) return;
            type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
            allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException unavailable) { allocationMethod = null; }
    }
    private long allocations() {
        if (allocationMethod == null) return 0;
        try { return ((Number)allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue(); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.4f", nanos / 1000000.0); }
}
