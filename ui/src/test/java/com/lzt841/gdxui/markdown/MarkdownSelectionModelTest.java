package com.lzt841.gdxui.markdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownSelectionModelTest {
    private MarkdownSelectionModel model(String text) {
        MarkdownSelectionModel result = new MarkdownSelectionModel(); result.setText(text); return result;
    }

    @Test void emptyDocumentAndExtremeOffsetsStaySafe() {
        MarkdownSelectionModel model = model(null);
        model.select(Integer.MIN_VALUE, Integer.MAX_VALUE);
        model.selectWord(9); model.selectParagraph(-4);
        model.moveHorizontal(-1, false, true); model.moveHorizontal(1, true, false);
        assertEquals("", model.text()); assertEquals("", model.selectedText());
        assertEquals(0, model.anchor()); assertEquals(0, model.caret()); assertEquals(0, model.revision());
        assertEquals(0, model.floor(-8)); assertEquals(0, model.ceil(8));
        assertEquals(0, model.previous(8)); assertEquals(0, model.next(-8));
    }

    @Test void reverseSelectionKeepsAnchorDirectionAndCopiesExactNewlines() {
        MarkdownSelectionModel model = model("Heading\n\n正文 text\nlast");
        model.select(16, 9);
        assertEquals(16, model.anchor()); assertEquals(9, model.caret());
        assertEquals(9, model.start()); assertEquals(16, model.end());
        assertEquals("正文 text", model.selectedText());
        model.select(Integer.MIN_VALUE, Integer.MAX_VALUE);
        assertEquals(model.text(), model.selectedText());
    }

    @Test void graphemeNavigationNeverSplitsZwjEmojiModifiersOrCombiningMarks() {
        String emoji = "👩🏽‍💻", combining = "e\u0301", flag = "🇨🇳";
        MarkdownSelectionModel model = model("A" + emoji + combining + flag + "中");
        int[] expected = {0, 1, 1 + emoji.length(), 1 + emoji.length() + combining.length(),
            1 + emoji.length() + combining.length() + flag.length(), model.text().length()};
        for (int i = 0; i + 1 < expected.length; i++) {
            assertEquals(expected[i + 1], model.next(expected[i]));
            assertEquals(expected[i], model.previous(expected[i + 1]));
            for (int p = expected[i] + 1; p < expected[i + 1]; p++) {
                assertEquals(expected[i], model.floor(p)); assertEquals(expected[i + 1], model.ceil(p));
                assertEquals(expected[i], model.previous(p)); assertEquals(expected[i + 1], model.next(p));
            }
        }
        model.select(emoji.length(), 1 + emoji.length());
        assertEquals(emoji, model.selectedText());
    }

    @Test void wordSelectionUnderstandsLatinDigitsUnderscoresAndContractions() {
        MarkdownSelectionModel model = model("alpha_42 don't l’été");
        model.selectWord(3); assertEquals("alpha_42", model.selectedText());
        model.selectWord(12); assertEquals("don't", model.selectedText());
        model.selectWord(model.text().indexOf('’')); assertEquals("l’été", model.selectedText());
        model.selectWord(model.text().length()); assertEquals("l’été", model.selectedText());
    }

    @Test void cjkCharactersAndEmojiSelectIndividuallyWhileKeepingWholeGraphemes() {
        String emoji = "👨‍👩‍👧‍👦";
        MarkdownSelectionModel model = model("中文かな한글 " + emoji + "😀");
        for (int i = 0; i < 6; i++) {
            model.selectWord(i); assertEquals(model.text().substring(i, i + 1), model.selectedText());
        }
        model.selectWord(8); assertEquals(emoji, model.selectedText());
        model.selectWord(model.text().length() - 1); assertEquals("😀", model.selectedText());
    }

    @Test void punctuationAndWhitespaceRunsStaySeparateFromWordsAndLineBreaks() {
        MarkdownSelectionModel model = model("one... \t two\n\nthree");
        model.selectWord(4); assertEquals("...", model.selectedText());
        model.selectWord(7); assertEquals(" \t ", model.selectedText());
        model.selectWord(model.text().indexOf('\n')); assertEquals("\n", model.selectedText());
        model.selectWord(0); assertEquals("one", model.selectedText());
    }

    @Test void keycapEmojiDoesNotMergeIntoNeighboringDigitsOrPunctuation() {
        MarkdownSelectionModel model = model("12️⃣3 #️⃣!");
        model.selectWord(2); assertEquals("2️⃣", model.selectedText());
        model.selectWord(model.text().indexOf('#')); assertEquals("#️⃣", model.selectedText());
    }

    @Test void commandRightMovesToNextWordAcrossWhitespaceWithoutRescanningBoundaries() {
        MarkdownSelectionModel model = model("one  two 中文 👩🏽‍💻 end");
        model.moveHorizontal(1, false, true); assertEquals(5, model.caret());
        model.moveHorizontal(1, false, true); assertEquals(9, model.caret());
        model.moveHorizontal(1, false, true); assertEquals(10, model.caret());
        model.moveHorizontal(1, false, true); assertEquals(12, model.caret());
        model.moveHorizontal(1, false, true); assertEquals(model.text().indexOf("end"), model.caret());
        model.moveHorizontal(1, false, true); assertEquals(model.text().length(), model.caret());
        long revision = model.revision(); model.moveHorizontal(1, false, true);
        assertEquals(revision, model.revision());
    }

    @Test void commandLeftSkipsWhitespaceThenMovesToPreviousWordStart() {
        MarkdownSelectionModel model = model("one  two\n中文"); model.collapse(model.text().length());
        model.moveHorizontal(-1, false, true); assertEquals(10, model.caret());
        model.moveHorizontal(-1, false, true); assertEquals(9, model.caret());
        model.moveHorizontal(-1, false, true); assertEquals(5, model.caret());
        model.moveHorizontal(-1, false, true); assertEquals(0, model.caret());
    }

    @Test void arrowWithoutShiftCollapsesToDirectionalSelectionEdge() {
        MarkdownSelectionModel model = model("abcdef"); model.select(5, 1);
        model.moveHorizontal(-1, false, false); assertEquals(1, model.caret()); assertFalse(model.hasSelection());
        model.select(1, 5); model.moveHorizontal(1, false, true);
        assertEquals(5, model.caret()); assertFalse(model.hasSelection());
    }

    @Test void shiftMovementPreservesAnchorAcrossDirectionChanges() {
        MarkdownSelectionModel model = model("a😀bc"); model.collapse(1);
        model.moveHorizontal(1, true, false); assertEquals("😀", model.selectedText());
        assertEquals(1, model.anchor()); assertEquals(3, model.caret());
        model.moveHorizontal(-1, true, false); assertFalse(model.hasSelection());
        model.moveHorizontal(-1, true, false); assertEquals(1, model.anchor()); assertEquals(0, model.caret());
        model.moveTo(5, true); assertEquals(1, model.anchor()); assertEquals(5, model.caret());
        model.moveTo(0, false); assertEquals(0, model.anchor()); assertEquals(0, model.caret());
    }

    @Test void paragraphSelectionPreservesLogicalLinesAndCrLfClusters() {
        MarkdownSelectionModel model = model("first\r\nsecond\n\nlast");
        model.selectParagraph(2); assertEquals("first\r\n", model.selectedText());
        model.selectParagraph(6); assertEquals("first\r\n", model.selectedText());
        model.selectParagraph(7); assertEquals("second\n", model.selectedText());
        model.selectParagraph(14); assertEquals("\n", model.selectedText());
        model.selectParagraph(model.text().length()); assertEquals("last", model.selectedText());
    }

    @Test void emptyTrailingParagraphDoesNotSelectPreviousLine() {
        MarkdownSelectionModel model = model("line\n"); model.selectParagraph(model.text().length());
        assertFalse(model.hasSelection()); assertEquals(model.text().length(), model.caret());
        model.selectParagraph(4); assertEquals("line\n", model.selectedText());
    }

    @Test void changingDocumentResetsSelectionAndAdvancesRevisionOnce() {
        MarkdownSelectionModel model = model("first"); model.select(0, 5);
        long before = model.revision(); model.setText("second");
        assertEquals(before + 1, model.revision()); assertEquals("second", model.text());
        assertEquals(0, model.anchor()); assertEquals(0, model.caret());
        before = model.revision(); model.setText("second");
        assertEquals(before, model.revision());
        model.select(0, 6); before = model.revision(); model.setText("second");
        assertEquals(before + 1, model.revision()); assertFalse(model.hasSelection());
    }

    @Test void revisionChangesOnlyWhenTextOrEndpointsActuallyChange() {
        MarkdownSelectionModel model = model("abc"); long revision = model.revision();
        model.collapse(-1); model.moveTo(0, true); model.moveHorizontal(0, true, true);
        assertEquals(revision, model.revision());
        model.select(0, 2); assertEquals(revision + 1, model.revision());
        model.select(-3, 2); assertEquals(revision + 1, model.revision());
        model.select(2, 0); assertEquals(revision + 2, model.revision());
        model.collapse(9); assertEquals(revision + 3, model.revision());
        model.collapse(3); assertEquals(revision + 3, model.revision());
    }

    @Test void selectedTextRetainsTabsAndDoesNotNormalizeRenderedContent() {
        String text = "Header\tValue\n中文\t42\n\n  code\n";
        MarkdownSelectionModel model = model(text); model.select(0, text.length());
        assertEquals(text, model.selectedText());
        model.select(text.length(), 0); assertEquals(text, model.selectedText());
    }
}
