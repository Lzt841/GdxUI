package com.lzt841.gdxui.editor;

import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.Test;

import static org.junit.Assert.*;

public class EditorChromeTextTest {
    @Test public void longFileNameUsesBoundedMeasurementsAndStableFramesDoNotRemeasure() {
        StringBuilder source = new StringBuilder();
        for (int i = 0; i < 10000; i++) source.append('字');
        int[] measurements = {0};
        EditorChromeText.Measure measure = text -> { measurements[0]++; return text.length(); };
        EditorChromeText chrome = new EditorChromeText();
        String title = chrome.title(source.toString(), 40, 1, measure);
        assertEquals(40, title.length()); assertTrue(measurements[0] <= 17);
        int first = measurements[0];
        for (int i = 0; i < 120; i++) assertSame(title, chrome.title(source.toString(), 40, 1, measure));
        assertEquals(first, measurements[0]); assertEquals(1, chrome.titleLayoutCount());
        chrome.title(source.toString(), 41, 1, measure);
        chrome.title(source.toString(), 41, 2, measure);
        chrome.title("Changed.java", 41, 2, measure);
        assertEquals(4, chrome.titleLayoutCount());
    }

    @Test public void fileNameTrimmingPreservesEmojiAndCombiningClusters() {
        EditorChromeText chrome = new EditorChromeText();
        EditorChromeText.Measure measure = text -> UiTextBoundary.boundaries(text).length - 1;
        assertEquals("中👩🏽‍💻", chrome.title("中👩🏽‍💻é.java", 2, 1, measure));
        assertEquals("é", chrome.title("é.java", 1, 1, measure));
        assertEquals("👩🏽‍💻", chrome.title("👩🏽‍💻.java", 0, 1, measure));
        assertEquals("", chrome.title("", 0, 1, measure));
    }

    @Test public void footerReusesStringsButTracksCaretReadonlyLanguageAndSearch() {
        EditorChromeText chrome = new EditorChromeText();
        String position = chrome.position(4, 8);
        assertEquals("Ln 5, Col 9", position); assertSame(position, chrome.position(4, 8));
        assertEquals("Ln 6, Col 1", chrome.position(5, 0));
        String status = chrome.status("Java", false, false, 0, 0);
        assertSame(status, chrome.status("Java", false, false, 0, 0));
        assertEquals("Read only   UTF-8   Kotlin   2/5 matches", chrome.status("Kotlin", true, true, 2, 5));
        assertEquals("UTF-8   Kotlin", chrome.status("Kotlin", false, false, 0, 0));
    }
}
