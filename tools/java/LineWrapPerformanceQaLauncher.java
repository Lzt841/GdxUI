import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.text.UiLineBreaker;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Real desktop fonts, measuring a fresh wrap rather than a label cache hit. */
public final class LineWrapPerformanceQaLauncher extends ApplicationAdapter {
    private static final int SAMPLES = Math.max(1, Integer.getInteger("gdxui.wrap.samples", 12));
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder("case\tutf16_length\twidth\tmedium\tsamples\tmedian_ms\tp95_ms\tjava_bytes_per_wrap\tlines\n");
    private final StringBuilder results = new StringBuilder("case\twidth\tmedium\tutf16_lines\n");
    private UiContext ui;
    private Object allocationBean;
    private Method allocationMethod;
    private volatile int consumed;

    private LineWrapPerformanceQaLauncher(String output) { this.output = new FileHandle(output); }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI line wrap performance QA"); config.setWindowedMode(640, 480);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        new Lwjgl3Application(new LineWrapPerformanceQaLauncher(args[0]), config);
    }
    @Override public void create() {
        output.mkdirs(); ui = new UiContext(); initAllocations();
        try {
            List<String> corpus = corpus();
            String[] workloads = {"A considered foundation for building beautiful applications with libGDX.",
                repeat("Responsive controls keep text readable, with clear feedback. ", 7),
                repeat("中文布局保留标点（完整字簇），同时支持多语言。", 30),
                repeat("Family \ud83d\udc68\u200d\ud83d\udc69\u200d\ud83d\udc67\u200d\ud83d\udc66, cafe\u0301, flag \ud83c\udde8\ud83c\uddf3 and key 1\ufe0f\u20e3. ", 18)};
            for (String text : corpus) request(text);
            for (String text : workloads) request(text);
            ui.fonts().maxGlyphsPerUpdate = 256;
            for (int i = 0; i < 600 && (ui.fonts().pendingGlyphCount() > 0 || ui.fonts().pendingPageCount() > 0); i++) ui.updateFonts();
            if (ui.fonts().pendingGlyphCount() != 0 || ui.fonts().pendingPageCount() != 0) throw new AssertionError("Font settling failed");
            long generation = ui.fonts().generation();
            for (int i = 0; i < corpus.size(); i++) for (float width : new float[]{1, 7, 17, 48, 97, 280, 1200})
                for (boolean medium : new boolean[]{false, true}) result("corpus-" + i, corpus.get(i), width, medium);
            for (int i = 0; i < workloads.length; i++) for (float width : new float[]{144, 360})
                for (boolean medium : new boolean[]{false, true}) measure("workload-" + i, workloads[i], width, medium);
            if (generation != ui.fonts().generation() || ui.fonts().pendingGlyphCount() != 0 || ui.fonts().pendingPageCount() != 0)
                throw new AssertionError("Font delivery contaminated wrap samples");
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            output.child("lines.tsv").writeString(results.toString(), false, "UTF-8");
            output.child("environment.txt").writeString("Fresh paragraph wraps; real FreeType/GL backend; 16 logical font size.\n"
                + "Unicode corpus, glyph settling and report formatting excluded from timing.\n"
                + "Lines are length-framed UTF-16 hex, retaining combining marks and malformed surrogates for exact A/B checks.\n"
                + "Java allocation is current-thread allocation, excluding native/GPU memory. -1 means unavailable.\n"
                + "First-call/JIT/OS cache effects remain; no mobile-device or universal timing claim.\n"
                + "java=" + System.getProperty("java.version") + "; os=" + System.getProperty("os.name") + "; samples=" + SAMPLES
                + "; jvm=" + ManagementFactory.getRuntimeMXBean().getInputArguments() + "; sink=" + consumed + "\n", false, "UTF-8");
            System.out.print(report); System.out.println("LINE_WRAP_PERFORMANCE_QA_OK corpus=" + corpus.size());
        } finally { ui.dispose(); Gdx.app.exit(); }
    }
    private void request(String text) { ui.fonts().width(null, text, 16); ui.fonts().mediumWidth(null, text, 16); }
    private void result(String name, String text, float width, boolean medium) {
        String[] plain = UiLineBreaker.wrap(ui, text, 16, width, medium);
        String[] tracked = UiLineBreaker.wrap(ui, text, 16, width, medium, new Widget());
        if (!Arrays.equals(plain, tracked)) throw new AssertionError("Owner measurement differs: " + name);
        results.append(name).append('\t').append(width).append('\t').append(medium).append('\t');
        for (String line : plain) {
            results.append(line.length()).append(':');
            for (int i = 0; i < line.length(); i++) {
                int c = line.charAt(i);
                for (int shift = 12; shift >= 0; shift -= 4) results.append("0123456789abcdef".charAt((c >>> shift) & 15));
            }
            results.append(';');
        }
        results.append('\n');
    }
    private void measure(String name, String text, float width, boolean medium) {
        Widget owner = new Widget();
        for (int i = 0; i < 4; i++) consumed += UiLineBreaker.wrap(ui, text, 16, width, medium, owner).length;
        long[] nanos = new long[SAMPLES]; long bytes = 0; int lines = 0;
        for (int i = 0; i < SAMPLES; i++) {
            long beforeBytes = allocations(), start = System.nanoTime();
            String[] wrapped = UiLineBreaker.wrap(ui, text, 16, width, medium, owner);
            nanos[i] = System.nanoTime() - start; bytes += allocations() - beforeBytes;
            lines = wrapped.length; consumed += lines;
        }
        Arrays.sort(nanos); result(name, text, width, medium);
        report.append(name).append('\t').append(text.length()).append('\t').append(width).append('\t').append(medium)
            .append('\t').append(SAMPLES).append('\t').append(ms(nanos[(SAMPLES - 1) / 2])).append('\t')
            .append(ms(nanos[(int)((SAMPLES - 1) * .95)])).append('\t')
            .append(allocationMethod == null ? -1 : bytes / SAMPLES).append('\t').append(lines).append('\n');
    }
    private static List<String> corpus() {
        List<String> texts = new ArrayList<String>(Arrays.asList("", " \t ", "a\r\n\r\nb\rc\n", "AVAVAV no spaces",
            "甲乙，丙丁。（开）‘引号’", "A\u0301\u0308B", "\u0915\u094d\u0937\u1100\u1161\u11a8", "\ud83c\udde8\ud83c\uddf3\ud83c\uddef\ud83c\uddf5\ud83c\udde6",
            "\ud83d\udc69\u200d\ud83d\udcbb1\ufe0f\u20e3", "\ud800x\udc00", " \u0301word (more) ", "\u0600A\u200dB"));
        String[] tokens = {"a", "V", "word", " ", "\t", "\r", "\n", "中", "文", "，", "（", "）", "!", "[", "]",
            "e\u0301", "\ud83d\ude00", "\ud83c\udde8\ud83c\uddf3", "\ud83d\udc69\u200d\ud83d\udcbb", "1\ufe0f\u20e3", "\u0915\u094d\u0937", "\u1100\u1161\u11a8"};
        Random random = new Random(841L);
        for (int i = 0; i < 64; i++) {
            StringBuilder value = new StringBuilder(); int count = 8 + random.nextInt(40);
            for (int j = 0; j < count; j++) value.append(tokens[random.nextInt(tokens.length)]);
            texts.add(value.toString());
        }
        return texts;
    }
    private static String repeat(String value, int count) { StringBuilder text = new StringBuilder(); for (int i = 0; i < count; i++) text.append(value); return text.toString(); }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000d); }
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
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
}
