import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.TextAreaModel;
import com.lzt841.gdxui.widget.UiTextArea;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Actual FreeType/GL text editing, also runnable with saved UiTextArea classes.
 * CPU samples include model mutation and caret/layout refresh. Drawing, font
 * settling, geometry serialization and PNG encoding are outside all samples. */
public final class WrappedTextEditPerformanceQaLauncher extends ApplicationAdapter {
    private static final int PARAGRAPHS = 2000;
    private static final int SAMPLES = Math.max(1, Integer.getInteger("gdxui.wrappedEdit.samples", 5));
    private static final String PARAGRAPH = " | Responsive wrapped editors retain unchanged paragraphs, keep selections aligned, "
        + "and reveal the insertion caret when editing the middle of a long document. Clear text supports precise navigation.";
    private final int width, height;
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder("operation\twidth\theight\tparagraphs\tsamples\tmedian_ms\tp95_ms\tjava_bytes_per_edit\tmeasured_rows_per_edit\tvisual_rows\n");
    private UiContext ui;
    private UiStage stage;
    private UiTextArea area;
    private Method visualLines, revealCaret, allocationMethod;
    private Field rowStart, rowEnd, rowLogical, rowText, rowIndices, rowAdvances, rowNumber, rowNumberAdvance;
    private Object allocationBean;

    private WrappedTextEditPerformanceQaLauncher(String[] args) {
        width = Integer.parseInt(args[0]); height = Integer.parseInt(args[1]); output = new FileHandle(args[2]);
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI wrapped text edit performance QA");
        config.setWindowedMode(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new WrappedTextEditPerformanceQaLauncher(args), config);
    }
    @Override public void create() {
        String sources = PerformanceBaseline.sources(UiTextArea.class, TextAreaModel.class);
        output.mkdirs(); initAllocations();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(width, height, true);
        try {
            visualLines = UiTextArea.class.getDeclaredMethod("visualLines"); visualLines.setAccessible(true);
            revealCaret = UiTextArea.class.getDeclaredMethod("ensureCaretVisible"); revealCaret.setAccessible(true);
            StringBuilder document = new StringBuilder(PARAGRAPHS * (PARAGRAPH.length() + 20));
            for (int i = 0; i < PARAGRAPHS; i++) {
                if (i > 0) document.append('\n');
                document.append("Paragraph ").append(i).append(PARAGRAPH);
            }
            String originalDocument = document.toString();
            area = new UiTextArea(ui).wrap(true).lineNumbers(true).interactionMode(UiTextArea.InteractionMode.MOUSE);
            area.setBounds(24, 24, Math.min(940, width - 48), height - 48); stage.addActor(area);
            area.text(originalDocument); stage.setKeyboardFocus(area);
            // ASCII is already in the Mono starter, but validate that no glyph
            // delivery can enter a timed edit or change an A/B capture.
            ui.fonts().monoAdvance(null, "Paragraph 0123456789" + PARAGRAPH + "inserted middle paragraph!", 13);
            for (int frame = 0; frame < 40; frame++) renderFrame();
            if (ui.fonts().pendingGlyphCount() != 0 || ui.fonts().pendingPageCount() != 0)
                throw new AssertionError("Unsettled editor fonts");
            long generation = ui.fonts().generation();
            if (lines().size() <= PARAGRAPHS) throw new AssertionError("The fixture must actually wrap paragraphs");
            Object row = lines().get(0); Class<?> rowType = row.getClass();
            rowStart = field(rowType, "start"); rowEnd = field(rowType, "end"); rowLogical = field(rowType, "logicalLine");
            rowText = field(rowType, "text"); rowIndices = field(rowType, "indices"); rowAdvances = field(rowType, "advances");
            rowNumber = field(rowType, "numberText"); rowNumberAdvance = field(rowType, "numberAdvance");
            int target = area.model().lineStartAt(PARAGRAPHS / 2) + 17;
            run("character", "!", target);
            run("newline", "\ninserted middle paragraph\n", target);
            // Exercise the normal event path as well as the timed model edits.
            area.model().setCaret(target, false);
            if (!stage.keyTyped('!') || area.model().getCaret() != target + 1 || area.getText().charAt(target) != '!')
                throw new AssertionError("Stage keyboard input did not reach the wrapped editor");
            if (!area.model().undo()) throw new AssertionError("Stage edit did not enter undo history");
            revealCaret.invoke(area);
            if (!originalDocument.equals(area.getText()) || area.getLineCount() != PARAGRAPHS || ui.fonts().generation() != generation
                || ui.fonts().pendingGlyphCount() != 0 || ui.fonts().pendingPageCount() != 0)
                throw new AssertionError("Samples changed the original document or font generation");
            output.child("performance.tsv").writeString(report.toString(), false, "UTF-8");
            output.child("environment.txt").writeString("Real desktop FreeType/GL; 2000 logical paragraphs; wrapped viewport; light theme.\n"
                + "CPU samples include model insert/undo plus the editor's normal caret/layout refresh.\n"
                + "Font creation/settling, caret preparation, frame drawing, PNG encoding and geometry reports are excluded.\n"
                + "Two insert/undo warmups per workload; no wall-clock pass/fail threshold.\n"
                + "Java bytes are main-thread allocations and exclude native/GPU memory; -1 means unavailable.\n"
                + "Each .rows.tsv preserves every UTF-16 code unit, caret index and float bit pattern for exact A/B comparison.\n"
                + "Each .png is the actual GL framebuffer after selection and caret reveal, without advancing blink time.\n"
                + "Phone dimensions are desktop GL, not a physical Android/iOS result.\n"
                + "java=" + System.getProperty("java.version") + "; os=" + System.getProperty("os.name")
                + "; jvm=" + ManagementFactory.getRuntimeMXBean().getInputArguments() + "\n"
                + sources, false, "UTF-8");
            System.out.print(report); System.out.println("WRAPPED_TEXT_EDIT_PERFORMANCE_QA_OK");
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        finally { stage.dispose(); ui.dispose(); Gdx.app.exit(); }
    }
    private void run(String name, String insertion, int target) throws ReflectiveOperationException {
        for (int warm = 0; warm < 2; warm++) {
            area.model().setCaret(target, false); revealCaret.invoke(area);
            area.model().insert(insertion); revealCaret.invoke(area); area.model().undo(); revealCaret.invoke(area);
        }
        long[] editTimes = new long[SAMPLES], undoTimes = new long[SAMPLES];
        long editBytes = 0, undoBytes = 0, editRows = 0, undoRows = 0;
        int editedVisualRows = 0, originalVisualRows = 0;
        for (int sample = 0; sample < SAMPLES; sample++) {
            area.model().setCaret(target, false); revealCaret.invoke(area);
            long beforeCount = area.getTextLineMeasurementCount(), beforeBytes = allocations(), start = System.nanoTime();
            if (!area.model().insert(insertion)) throw new AssertionError("No inserted text");
            revealCaret.invoke(area);
            editTimes[sample] = System.nanoTime() - start; editBytes += allocations() - beforeBytes;
            editRows += area.getTextLineMeasurementCount() - beforeCount; editedVisualRows = lines().size();
            beforeCount = area.getTextLineMeasurementCount(); beforeBytes = allocations(); start = System.nanoTime();
            if (!area.model().undo()) throw new AssertionError("Undo did not restore the document");
            revealCaret.invoke(area);
            undoTimes[sample] = System.nanoTime() - start; undoBytes += allocations() - beforeBytes;
            undoRows += area.getTextLineMeasurementCount() - beforeCount; originalVisualRows = lines().size();
        }
        report(name, editTimes, editBytes, editRows, editedVisualRows);
        report("undo-" + name, undoTimes, undoBytes, undoRows, originalVisualRows);
        // Replay only after all samples: report encoding and framebuffer
        // allocations must not perturb the following measured sample.
        area.model().setCaret(target, false); area.model().insert(insertion); revealCaret.invoke(area); capture(name);
        area.model().undo(); revealCaret.invoke(area); capture("undo-" + name);
    }
    private void report(String name, long[] nanos, long bytes, long rows, int visualRows) {
        Arrays.sort(nanos);
        report.append(name).append('\t').append(width).append('\t').append(height).append('\t').append(PARAGRAPHS)
            .append('\t').append(SAMPLES).append('\t').append(ms(nanos[(SAMPLES - 1) / 2]))
            .append('\t').append(ms(nanos[(int)Math.ceil((SAMPLES - 1) * .95)]))
            .append('\t').append(allocationMethod == null ? -1 : bytes / SAMPLES)
            .append('\t').append(rows / SAMPLES).append('\t').append(visualRows).append('\n');
    }
    private void capture(String name) throws ReflectiveOperationException {
        StringBuilder geometry = new StringBuilder("row\tstart\tend\tlogical\tnumber_utf16\tnumber_advance_bits\ttext_utf16\tcaret_indices\tcaret_advance_bits\n");
        List<?> rows = lines();
        for (int i = 0; i < rows.size(); i++) {
            Object row = rows.get(i);
            geometry.append(i).append('\t').append(rowStart.getInt(row)).append('\t').append(rowEnd.getInt(row))
                .append('\t').append(rowLogical.getInt(row)).append('\t');
            appendUtf16(geometry, (String)rowNumber.get(row)); geometry.append('\t').append(bits(rowNumberAdvance.getFloat(row))).append('\t');
            appendUtf16(geometry, (String)rowText.get(row)); geometry.append('\t');
            for (int index : (int[])rowIndices.get(row)) geometry.append(index).append(',');
            geometry.append('\t'); for (float advance : (float[])rowAdvances.get(row)) geometry.append(bits(advance)).append(',');
            geometry.append('\n');
        }
        output.child(name + ".rows.tsv").writeString(geometry.toString(), false, "UTF-8");
        int caret = area.model().getCaret(), anchor = area.model().getAnchor();
        area.model().setSelection(Math.max(0, caret - 12), caret); revealCaret.invoke(area); renderFrame(); Gdx.gl.glFinish();
        Rectangle bounds = area.getCaretBounds();
        output.child(name + ".state.tsv").writeString("caret\tanchor\tscroll_line_bits\tcaret_x_bits\tcaret_y_bits\tcaret_width_bits\tcaret_height_bits\n"
            + area.model().getCaret() + "\t" + area.model().getAnchor() + "\t" + bits(area.getScrollLine()) + "\t"
            + bits(bounds.x) + "\t" + bits(bounds.y) + "\t" + bits(bounds.width) + "\t" + bits(bounds.height) + "\n", false, "UTF-8");
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child(name + ".png"), pixels, -1, true); } finally { pixels.dispose(); }
        area.model().setSelection(anchor, caret);
        if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error after " + name);
    }
    private List<?> lines() throws ReflectiveOperationException { return (List<?>)visualLines.invoke(area); }
    private void renderFrame() { ui.updateFonts(); stage.act(0); ScreenUtils.clear(ui.theme().background); stage.draw(); }
    private static Field field(Class<?> type, String name) throws NoSuchFieldException { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
    private static String bits(float value) { return Integer.toHexString(Float.floatToIntBits(value)); }
    private static void appendUtf16(StringBuilder out, String value) {
        for (int i = 0; i < value.length(); i++) for (int shift = 12; shift >= 0; shift -= 4)
            out.append("0123456789abcdef".charAt((value.charAt(i) >>> shift) & 15));
    }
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
