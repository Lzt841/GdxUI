package com.lzt841.gdxui;

import com.badlogic.gdx.utils.ObjectMap;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/** CPU-only comparison with the previous per-row regex parser, using the packaged atlas index. */
public final class EmojiIndexPerformanceProbe {
    private static final int WARMUP = 24, SAMPLES = 80;
    private static volatile long consumed;
    private static Object allocationBean;
    private static Method allocationMethod;

    public static void main(String[] arguments) throws Exception {
        String contents;
        try (InputStream stream = UiEmojiRenderer.class.getResourceAsStream("/gdxui/emoji/atlas/index.txt")) {
            if (stream == null) throw new AssertionError("Packaged emoji atlas index is missing");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[8192];
            for (int read; (read = stream.read(buffer)) != -1;) bytes.write(buffer, 0, read);
            contents = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
        initAllocations();
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> expected = previousParser(contents);
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> actual = UiEmojiRenderer.parseAtlasIndex(contents);
        if (expected.size != 4025 || actual.size != expected.size) throw new AssertionError("Unexpected atlas key count");
        for (ObjectMap.Entry<String, UiEmojiRenderer.AtlasEntry> entry : expected) {
            UiEmojiRenderer.AtlasEntry found = actual.get(entry.key);
            if (found == null || found.page != entry.value.page || found.x != entry.value.x || found.y != entry.value.y)
                throw new AssertionError("Parser changed atlas entry " + entry.key);
        }
        for (int sample = 0; sample < WARMUP; sample++) {
            consume(previousParser(contents)); consume(UiEmojiRenderer.parseAtlasIndex(contents));
        }
        long[][] nanos = new long[2][SAMPLES], allocations = new long[2][SAMPLES];
        for (int sample = 0; sample < SAMPLES; sample++) {
            // Alternate ordering so both implementations see the same warmed process.
            for (int order = 0; order < 2; order++) {
                int variant = (sample + order) & 1;
                long beforeBytes = allocated(), beforeTime = System.nanoTime();
                consume(variant == 0 ? previousParser(contents) : UiEmojiRenderer.parseAtlasIndex(contents));
                nanos[variant][sample] = System.nanoTime() - beforeTime;
                allocations[variant][sample] = allocationMethod == null ? -1 : allocated() - beforeBytes;
            }
        }
        StringBuilder report = new StringBuilder("variant\tentries\tmedian_ms\tp95_ms\tmedian_allocated_bytes_per_parse\n");
        for (int variant = 0; variant < 2; variant++) {
            Arrays.sort(nanos[variant]); Arrays.sort(allocations[variant]);
            report.append(variant == 0 ? "previous-per-row-regex" : "current-single-pass").append('\t').append(actual.size)
                .append('\t').append(String.format(Locale.ROOT, "%.4f", nanos[variant][SAMPLES / 2] / 1_000_000.0))
                .append('\t').append(String.format(Locale.ROOT, "%.4f", nanos[variant][(SAMPLES - 1) * 95 / 100] / 1_000_000.0))
                .append('\t').append(allocations[variant][SAMPLES / 2]).append('\n');
        }
        if (arguments.length > 0) {
            File output = new File(arguments[0]); File parent = output.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IllegalStateException("Cannot create " + parent);
            try (FileOutputStream stream = new FileOutputStream(output)) { stream.write(report.toString().getBytes(StandardCharsets.UTF_8)); }
        }
        System.out.print(report);
        System.out.println("EMOJI_INDEX_PERFORMANCE_PROBE_OK checksum=" + consumed);
    }

    private static void consume(ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries) {
        consumed += entries.size;
    }

    /** Kept only in this diagnostic tool as an explicit comparator; not used by the library. */
    private static ObjectMap<String, UiEmojiRenderer.AtlasEntry> previousParser(String contents) throws Exception {
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> parsed = new ObjectMap<String, UiEmojiRenderer.AtlasEntry>();
        if (contents == null) return parsed;
        BufferedReader reader = new BufferedReader(new StringReader(contents));
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] fields = line.split("\\s+");
            if (fields.length != 4) throw new IllegalArgumentException("Invalid emoji atlas row");
            int page = Integer.parseInt(fields[1]);
            int x = Integer.parseInt(fields[2]);
            int y = Integer.parseInt(fields[3]);
            if (page < 0 || x < 0 || y < 0 || x + 72 > 1024 || y + 72 > 1024 || parsed.containsKey(fields[0]))
                throw new IllegalArgumentException("Invalid emoji atlas coordinate");
            parsed.put(fields[0], new UiEmojiRenderer.AtlasEntry(page, x, y));
        }
        return parsed;
    }

    private static void initAllocations() {
        try {
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean");
            allocationBean = ManagementFactory.getThreadMXBean();
            if (!type.isInstance(allocationBean)) return;
            type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(allocationBean, true);
            allocationMethod = type.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException ignored) { allocationMethod = null; }
    }
    private static long allocated() throws Exception {
        return allocationMethod == null ? 0 : ((Number) allocationMethod.invoke(allocationBean, Thread.currentThread().getId())).longValue();
    }
}
