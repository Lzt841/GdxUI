import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiCommandPalette;
import com.lzt841.gdxui.widget.UiMultiSelect;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Query transactions, with input text/model creation outside measured operations.
 * This measures the render-thread API call, not human input latency or physical mobile hardware. */
public final class QueryPerformanceQaLauncher extends ApplicationAdapter {
    private static final int SAMPLES = Math.max(1, Integer.getInteger("gdxui.query.samples", 16));
    private static final String[][] CASES = {
        {"first-all-match", "", "item"},
        {"first-no-match", "", "unmatched-token"},
        {"refinement", "item 9", "item 99"},
        {"equivalent-case-space", "item 9", "  ITEM   9  "},
        {"equivalent-order-duplicate", "item 9", "9 ITEM item"},
        {"broaden", "item 9999", "item 9"},
        {"clear", "item 9999", ""}
    };
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder("component\titems\tcase\tsamples\tmedian_ms\tp95_ms\tbytes_per_query\tcandidates_per_query\tmatches\n");
    private UiContext ui;
    private UiStage stage;
    private Object allocationBean;
    private Method allocationMethod;
    private QueryPerformanceQaLauncher(String path) { output = new FileHandle(path); }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI query performance QA"); config.setWindowedMode(900, 800);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false);
        config.setForegroundFPS(0);
        new Lwjgl3Application(new QueryPerformanceQaLauncher(args[0]), config);
    }
    @Override public void create() {
        output.mkdirs(); initAllocations(); ui = new UiContext(); ui.setReducedMotion(true);
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(900, 800, true);
        try {
            for (String count : System.getProperty("gdxui.query.sizes", "10000,100000").split(",")) {
                int size = Integer.parseInt(count.trim()); palette(size); clearStage(); multiSelect(size); clearStage();
            }
            output.child("environment.txt").writeString("Synchronous query setters; real UiTextField event/rollback path, real Scene2D Stage and GL backend.\n"
                + "Data creation, expected-result oracle, glyph settling, scene layout and captures are outside query timing.\n"
                + "Wall-clock values are observations on this desktop; no fixed timing threshold and no mobile-device inference.\n"
                + "Fresh JVM still shares OS/driver caches; allocations cover main Java thread, excluding native/GPU/background allocations.\n"
                + "Only explicit pre-measurement System.gc() is used; query times may include normal collection.\n"
                + "java=" + System.getProperty("java.version") + "; os=" + System.getProperty("os.name") + "; samples=" + SAMPLES
                + "; warmup_pairs=" + Math.max(0, Integer.getInteger("gdxui.query.warmups", 3))
                + "; jvm=" + ManagementFactory.getRuntimeMXBean().getInputArguments() + "\n", false, "UTF-8");
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            System.out.print(report); System.out.println("QUERY_PERFORMANCE_QA_OK");
        } finally { stage.dispose(); ui.dispose(); Gdx.app.exit(); }
    }
    private void palette(int count) {
        List<UiCommandPalette.Command> data = new ArrayList<UiCommandPalette.Command>(count);
        Runnable noop = () -> { };
        for (int i = 0; i < count; i++) data.add(new UiCommandPalette.Command("key-" + i, "Item " + i, noop).disabled(i % 19 == 0));
        UiCommandPalette palette = new UiCommandPalette(ui).commands(data);
        palette.setBounds(20, 100, 500, 650); stage.addActor(palette); stage.setKeyboardFocus(palette.getQueryField());
        settle();
        for (String[] scenario : CASES) {
            List<String> expected = expected(count, scenario[2]);
            measure("palette", count, scenario, new Query() {
                public void query(String text) { palette.query(text); }
                public long candidates() { return palette.getFilterCandidateCount(); }
                public List<String> keys() {
                    List<String> keys = new ArrayList<String>();
                    for (UiCommandPalette.Command command : palette.getFilteredCommands()) keys.add(command.getKey());
                    return keys;
                }
            }, expected);
        }
        palette.query("item 99"); settle(); capture("palette-" + count + ".png");
    }
    private void multiSelect(int count) {
        List<UiMultiSelect.Option> data = new ArrayList<UiMultiSelect.Option>(count);
        for (int i = 0; i < count; i++) data.add(new UiMultiSelect.Option("key-" + i, "Item " + i, i % 19 == 0));
        UiMultiSelect select = new UiMultiSelect(ui).items(data);
        select.setBounds(20, 720, 360, 40); stage.addActor(select); select.open();
        if (!select.isOpen()) throw new AssertionError("Popup did not open"); settle();
        for (String[] scenario : CASES) {
            List<String> expected = expected(count, scenario[2]);
            measure("multi-select", count, scenario, new Query() {
                public void query(String text) { select.query(text); }
                public long candidates() { return select.getFilterCandidateCount(); }
                public List<String> keys() {
                    List<String> keys = new ArrayList<String>();
                    for (UiMultiSelect.Option option : select.getFilteredItems()) keys.add(option.getKey());
                    return keys;
                }
            }, expected);
        }
        select.query("item 99"); settle(); capture("multi-select-" + count + ".png");
        select.setVisible(false);
    }
    private void measure(String component, int count, String[] scenario, Query query, List<String> expected) {
        // Avoid measuring class initialization as the operation's steady interaction cost.
        for (int i = 0; i < Math.max(0, Integer.getInteger("gdxui.query.warmups", 3)); i++) { query.query(scenario[1]); query.query(scenario[2]); }
        System.gc();
        long[] nanos = new long[SAMPLES]; long bytes = 0, candidates = 0;
        for (int sample = 0; sample < SAMPLES; sample++) {
            query.query(scenario[1]);
            long beforeCandidates = query.candidates(), beforeBytes = allocations(), start = System.nanoTime();
            query.query(scenario[2]);
            nanos[sample] = System.nanoTime() - start; bytes += allocations() - beforeBytes;
            candidates += query.candidates() - beforeCandidates;
        }
        if (!expected.equals(query.keys())) throw new AssertionError(component + " " + scenario[0] + " full-scan mismatch");
        Arrays.sort(nanos);
        report.append(component).append('\t').append(count).append('\t').append(scenario[0]).append('\t').append(SAMPLES)
            .append('\t').append(ms(nanos[(SAMPLES - 1) / 2])).append('\t').append(ms(nanos[(int)((SAMPLES - 1) * .95)]))
            .append('\t').append(allocationMethod == null ? -1 : bytes / SAMPLES).append('\t').append(candidates / SAMPLES)
            .append('\t').append(expected.size()).append('\n');
        output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
    }
    private List<String> expected(int count, String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        List<String> keys = new ArrayList<String>();
        for (int i = 0; i < count; i++) {
            String searchable = "key-" + i + "\nItem " + i; searchable = searchable.toLowerCase(Locale.ROOT); boolean matches = true;
            for (String token : tokens) if (!searchable.contains(token)) { matches = false; break; }
            if (matches) keys.add("key-" + i);
        }
        return keys;
    }
    private void clearStage() { stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.clear(); }
    private void settle() {
        int stable = 0; long generation = ui.fonts().generation();
        for (int frame = 0; frame < 600 && stable < 8; frame++) {
            ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw();
            stable = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0 && generation == ui.fonts().generation() ? stable + 1 : 0;
            generation = ui.fonts().generation();
        }
        if (stable < 8) throw new AssertionError("Fonts did not settle"); Gdx.gl.glFinish();
    }
    private void capture(String name) {
        com.badlogic.gdx.graphics.Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { com.badlogic.gdx.graphics.PixmapIO.writePNG(output.child(name), pixels, -1, true); }
        finally { pixels.dispose(); }
        if (Gdx.gl.glGetError() != 0) throw new AssertionError("GL error after " + name);
    }
    private interface Query { void query(String text); long candidates(); List<String> keys(); }
    private void initAllocations() {
        try {
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean"); allocationBean = ManagementFactory.getThreadMXBean();
            if (!type.isInstance(allocationBean)) return;
            type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
            allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException ignored) { allocationMethod = null; }
    }
    private long allocations() {
        if (allocationMethod == null) return 0;
        try { return ((Number)allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue(); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000d); }
}
