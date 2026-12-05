import com.lzt841.gdxui.widget.TextAreaModel;
import com.lzt841.gdxui.widget.TextEditModel;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.Locale;

/** Small non-GL baseline-compatible interaction benchmark; no wall-clock pass/fail gates. */
public final class TextInteractionPerformanceQa {
    private static Object allocationBean;
    private static Method allocationMethod;
    public static void main(String[] args) throws Exception {
        Class<?> type = Class.forName("com.sun.management.ThreadMXBean");
        allocationBean = ManagementFactory.getThreadMXBean();
        type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
        allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        StringBuilder word = new StringBuilder(); for (int i = 0; i < 4096; i++) word.append('a');
        final TextEditModel single = new TextEditModel(); single.setText(word + " tail");
        final TextAreaModel multi = new TextAreaModel(); multi.setText(word + "\ntail");
        for (int i = 0; i < 20; i++) { TextEditModel warm = new TextEditModel(); warm.setText("small warmup"); warm.selectWordAt(2); }
        measure("single-line select 4096-character word", () -> single.selectWordAt(2048));
        if (single.selectedText().length() != 4096) throw new AssertionError("Single-line selection changed");
        measure("multi-line select 4096-character word", () -> multi.selectWordAt(2048));
        if (multi.selectedText().length() != 4096) throw new AssertionError("Multiline selection changed");
        StringBuilder document = new StringBuilder(); for (int i = 0; i < 2000; i++) document.append("Line content\n");
        multi.setText(document.toString());
        measure("1000 caret moves in 26000-character document", () -> { for (int i = 0; i < 1000; i++) multi.setCaret(i * 17, false); });
        System.out.println("TEXT_INTERACTION_PERFORMANCE_QA_OK");
    }
    private static void measure(String name, Runnable operation) throws Exception {
        long bytes = allocations(), start = System.nanoTime(); operation.run(); long elapsed = System.nanoTime() - start;
        bytes = allocations() - bytes;
        System.out.printf(Locale.ROOT, "%s\t%.4f ms\t%d bytes%n", name, elapsed / 1_000_000.0, bytes);
    }
    private static long allocations() throws Exception { return ((Number)allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue(); }
}
