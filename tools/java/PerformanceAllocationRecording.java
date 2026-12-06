import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;

/** Optional JDK 11+ allocation stacks; normal QA keeps its Java 8 runtime contract.
 * Profiling changes timings, so use a separate report label from acceptance runs. */
final class PerformanceAllocationRecording implements AutoCloseable {
    private final Object recording;
    private final Class<?> type;
    private final Path output;

    private PerformanceAllocationRecording(Object recording, Class<?> type, Path output) {
        this.recording = recording;
        this.type = type;
        this.output = output;
    }

    static PerformanceAllocationRecording start(Path output) {
        if (!Boolean.getBoolean("gdxui.qa.allocations")) {
            return new PerformanceAllocationRecording(null, null, output);
        }
        try {
            Class<?> type = Class.forName("jdk.jfr.Recording");
            Object recording = type.getConstructor().newInstance();
            try {
                Class<?> settings = Class.forName("jdk.jfr.EventSettings");
                for (String event : new String[]{"jdk.ObjectAllocationInNewTLAB", "jdk.ObjectAllocationOutsideTLAB"}) {
                    Object enabled = type.getMethod("enable", String.class).invoke(recording, event);
                    settings.getMethod("withStackTrace").invoke(enabled);
                }
                type.getMethod("start").invoke(recording);
                return new PerformanceAllocationRecording(recording, type, output);
            } catch (ReflectiveOperationException error) {
                type.getMethod("close").invoke(recording);
                throw error;
            }
        } catch (ReflectiveOperationException error) {
            throw failure(error);
        }
    }

    @Override public void close() {
        if (recording == null) return;
        try {
            try {
                type.getMethod("stop").invoke(recording);
                type.getMethod("dump", Path.class).invoke(recording, output);
            } finally {
                type.getMethod("close").invoke(recording);
            }
        } catch (ReflectiveOperationException error) {
            throw failure(error);
        }
    }

    private static IllegalStateException failure(ReflectiveOperationException error) {
        Throwable cause = error instanceof InvocationTargetException ? error.getCause() : error;
        return new IllegalStateException("Allocation profiling needs a JDK with working Flight Recorder support", cause);
    }
}
