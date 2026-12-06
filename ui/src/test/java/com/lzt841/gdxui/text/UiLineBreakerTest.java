package com.lzt841.gdxui.text;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiLineBreakerTest {
    @Test void explicitParagraphsAndEmptyLinesSurviveNormalization() {
        UiContext ui = NoGlUiContext.create();
        assertArrayEquals(new String[]{"a", "", "b", "c", ""},
            UiLineBreaker.wrap(ui, "a\r\n\r\nb\rc\n", 16, 1000, false));
        assertArrayEquals(new String[]{""}, UiLineBreaker.wrap(ui, null, 16, 100, false));
        assertArrayEquals(new String[]{""}, UiLineBreaker.wrap(ui, " \t  ", 16, 100, true));
        assertArrayEquals(new String[]{"a\r", "b"}, UiLineBreaker.wrap(ui, "a\r\nb", 16, 0, false));
    }

    @Test void wordBreaksAndUnbrokenOverflowKeepTheirEstablishedResults() {
        UiContext ui = NoGlUiContext.create();
        assertArrayEquals(new String[]{"one", "two", "three"}, UiLineBreaker.wrap(ui, "  one two three  ", 16, 50, false));
        assertArrayEquals(new String[]{"abcde", "fghij"}, UiLineBreaker.wrap(ui, "abcdefghij", 16, 48, false));
        assertArrayEquals(new String[]{"abcde", "fghij"}, UiLineBreaker.wrap(ui, "abcdefghij", 16, 48, true));
    }

    @Test void aTooNarrowLineStillKeepsEachUnicodeClusterWhole() {
        UiContext ui = NoGlUiContext.create();
        String[] clusters = {"A\u0301", "\ud83d\udc69\u200d\ud83d\udcbb", "\ud83c\udde8\ud83c\uddf3",
            "1\ufe0f\u20e3", "\u0915\u094d\u0937", "\u1100\u1161\u11a8", "\ud83d\ude00\udb40\udc67\udb40\udc7f"};
        StringBuilder text = new StringBuilder();
        for (String cluster : clusters) text.append(cluster);
        assertArrayEquals(clusters, UiLineBreaker.wrap(ui, text.toString(), 16, 1, false));
    }

    @Test void chineseClosingPunctuationStaysWithItsPriorLine() {
        UiContext ui = NoGlUiContext.create();
        for (char c : "甲乙，丙丁。".toCharArray()) glyph(ui.fonts().regular().getData(), c);
        assertArrayEquals(new String[]{"甲乙，", "丙丁。"}, UiLineBreaker.wrap(ui, "甲乙，丙丁。", 16, 17, false));
    }

    @Test void measurementRetainsKerningInsteadOfAddingIsolatedClusterWidths() {
        UiContext ui = NoGlUiContext.create();
        ui.fonts().regular().getData().getGlyph('A').setKerning('V', -12);
        assertArrayEquals(new String[]{"AV", "AV"}, UiLineBreaker.wrap(ui, "AV AV", 16, 22, false));
        ui.fonts().setScaleMultiplier(2);
        assertArrayEquals(new String[]{"AV", "AV"}, UiLineBreaker.wrap(ui, "AV AV", 16, 44, false));
    }

    private static void glyph(BitmapFont.BitmapFontData data, char c) {
        BitmapFont.Glyph glyph = new BitmapFont.Glyph();
        glyph.id = c; glyph.xadvance = glyph.width = 16; glyph.height = 24;
        data.setGlyph(c, glyph);
    }
}
