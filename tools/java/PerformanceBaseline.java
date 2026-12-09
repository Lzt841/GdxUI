import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;

/** Records the actual UI code in a QA process; rejects fallback to the current
 * classpath when a comparison explicitly requests a published library JAR. */
final class PerformanceBaseline {
    private PerformanceBaseline() { }

    static String sources(Class<?>... types) {
        return sourcesFor(System.getProperty("gdxui.qa.expectedJar"), types);
    }

    static String sourcesFor(String expected, Class<?>... types) {
        StringBuilder result = new StringBuilder();
        try {
            File origin = expected == null ? null : new File(expected).getCanonicalFile();
            for (Class<?> type : types) {
                URL source = type.getProtectionDomain().getCodeSource().getLocation();
                if (origin != null && !origin.equals(new File(source.toURI()).getCanonicalFile()))
                    throw new AssertionError(type.getName() + " loaded from " + source + ", expected " + origin);
                result.append(type.getSimpleName()).append("_source=").append(source).append('\n');
            }
        } catch (IOException | URISyntaxException failure) { throw new IllegalStateException(failure); }
        return result.toString();
    }
}
