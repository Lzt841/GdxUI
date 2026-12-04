package com.lzt841.gdxui.markdown;

import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MarkdownTextRunsTest {
    @Test void preservesWordsSpacesCjkAndEmojiClusters() {
        String source = "Hello  中文 e\u0301 👩🏽‍💻 family 👨‍👩‍👧‍👦 🇨🇳 1️⃣\nnext";
        List<String> runs = MarkdownTextRuns.pieces(source);
        assertEquals(source, String.join("", runs));
        assertTrue(runs.contains("e\u0301"));
        assertTrue(runs.contains("👩🏽‍💻"));
        assertTrue(runs.contains("👨‍👩‍👧‍👦"));
        assertTrue(runs.contains("🇨🇳"));
        assertTrue(runs.contains("1️⃣"));
        assertTrue(runs.contains("中"));
        assertTrue(runs.contains("文"));
    }

    @Test void normalizesCrLfAsOneHardBreak() {
        assertEquals("first\nsecond\nthird", String.join("", MarkdownTextRuns.pieces("first\r\nsecond\rthird")));
    }

    @Test void tokenizesLargeCodeFenceWithOneBoundaryScan() {
        StringBuilder source = new StringBuilder();
        for (int i = 0; i < 4000; i++) source.append("renderVisibleLine(document, ").append(i).append("); // cached layout\n");
        // A generous guard against the former quadratic rescan; this is not an
        // FPS assertion and remains suitable for slow CI machines.
        assertTimeout(Duration.ofSeconds(4), () -> {
            List<String> runs = MarkdownTextRuns.pieces(source.toString());
            assertEquals(source.toString(), String.join("", runs));
        });
    }
}
