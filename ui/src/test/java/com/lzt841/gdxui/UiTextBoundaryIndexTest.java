package com.lzt841.gdxui;

import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiTextBoundaryIndexTest {
    @Test void indexedQueriesExactlyMatchStatelessQueriesAcrossUnicodeAndOutOfRangePositions() {
        UiTextBoundary.Index index = new UiTextBoundary.Index();
        for (String value : new String[]{null, "", "ASCII text", "A😀B", "👨‍💻🇨🇳e\u0301",
            "\r\n1\ufe0f\u20e3\n", "\u1100\u1161\u11a8", "क्\u200dष"}) {
            for (int position = -2; position <= (value == null ? 0 : value.length()) + 2; position++) {
                assertEquals(UiTextBoundary.floor(value, position), index.floor(value, position));
                assertEquals(UiTextBoundary.ceil(value, position), index.ceil(value, position));
                assertEquals(UiTextBoundary.previous(value, position), index.previous(value, position));
                assertEquals(UiTextBoundary.next(value, position), index.next(value, position));
            }
        }
    }
    @Test void repeatedNavigationBuildsTheDocumentIndexOnlyOnce() {
        StringBuilder text = new StringBuilder(); for (int i = 0; i < 4000; i++) text.append("A😀e\u0301 ");
        String source = text.toString(); UiTextBoundary.Index index = new UiTextBoundary.Index();
        int position = 0;
        for (int i = 0; i < 1000; i++) position = index.next(source, position);
        for (int i = 0; i < 1000; i++) position = index.previous(source, position);
        assertEquals(0, position); assertEquals(1, index.getBuildCount());
        String edited = source + "!";
        assertEquals(edited.length(), index.floor(edited, edited.length()));
        assertEquals(2, index.getBuildCount());
        index.next(source, 0); assertEquals(3, index.getBuildCount(), "Undo returns to the older immutable source safely");
    }
}
