package com.lzt841.gdxui;

import com.lzt841.gdxui.text.UiTextBoundary;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UiTextBoundaryTest {
    @Test void keepsEmojiZwjFlagAndCombiningMarkTogether() {
        assertArrayEquals(new int[] {0, 1, 3, 4}, UiTextBoundary.boundaries("A😀B"));
        assertArrayEquals(new int[] {0, 5}, UiTextBoundary.boundaries("👨‍💻"));
        assertArrayEquals(new int[] {0, 4}, UiTextBoundary.boundaries("🇨🇳"));
        assertArrayEquals(new int[] {0, 2}, UiTextBoundary.boundaries("e\u0301"));
        assertArrayEquals(new int[] {0, 3}, UiTextBoundary.boundaries("1\ufe0f\u20e3"));
    }

    @Test void caretQueriesClampToGraphemeBoundaries() {
        String text = "A👨‍💻B";
        assertEquals(6, UiTextBoundary.next(text, 1));
        assertEquals(6, UiTextBoundary.next(text, 2));
        assertEquals(1, UiTextBoundary.floor(text, 4));
        assertEquals(6, UiTextBoundary.ceil(text, 4));
        assertEquals(1, UiTextBoundary.previous(text, 6));
    }

    @Test void twemojiAssetKeysUseLowercaseCodePoints() {
        assertEquals("1f468-200d-1f4bb", UiEmojiRenderer.assetKey("👨‍💻"));
        assertEquals("2764-fe0f", UiEmojiRenderer.assetKey("❤️"));
    }
}
