package com.lzt841.gdxui;

import com.badlogic.gdx.utils.ObjectMap;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiEmojiRendererTest {
    @Test void bundledEmojiIndexPointsIntoSharedAtlasPages() throws IOException {
        InputStream stream = UiEmojiRenderer.class.getResourceAsStream("/gdxui/emoji/atlas/index.txt");
        assertNotNull(stream, "emoji atlas index must be packaged with the UI module");
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
        }

        ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries = UiEmojiRenderer.parseAtlasIndex(text.toString());
        assertEquals(4025, entries.size, "the bundled Twemoji set should be represented by the atlas index");
        Set<String> cells = new HashSet<String>();
        Set<Integer> pages = new HashSet<Integer>();
        for (ObjectMap.Entry<String, UiEmojiRenderer.AtlasEntry> item : entries.entries()) {
            UiEmojiRenderer.AtlasEntry entry = item.value;
            assertTrue(entry.page >= 0 && entry.page < 24);
            assertTrue(entry.x >= 2 && entry.x + 74 <= 1024);
            assertTrue(entry.y >= 2 && entry.y + 74 <= 1024);
            assertEquals(2, entry.x % 76);
            assertEquals(2, entry.y % 76);
            assertTrue(cells.add(entry.page + ":" + entry.x + ":" + entry.y), "atlas cells must not overlap");
            pages.add(entry.page);
        }
        assertEquals(24, pages.size(), "the emoji set should share a bounded page set rather than one texture per file");
        for (Integer page : pages) {
            String name = page < 10 ? "emoji-0" + page + ".png" : "emoji-" + page + ".png";
            assertNotNull(UiEmojiRenderer.class.getResource("/gdxui/emoji/atlas/" + name), "missing atlas page " + name);
        }
    }
}
