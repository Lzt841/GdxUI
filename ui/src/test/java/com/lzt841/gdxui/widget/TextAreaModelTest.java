package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextAreaModelTest {
    @Test void limitedReplacementCountsNormalizedNewlinesAndNoOpPreservesRedo() {
        TextAreaModel model = new TextAreaModel();
        model.setMaxLength(8); model.setText("a\nb\nc\n");
        model.setSelection(4, 1);
        assertTrue(model.insert("\r\nx\r\ny\r\nZ"));
        assertEquals("a\nx\ny\nc\n", model.getText());
        assertEquals(5, model.getLineCount());
        assertArrayEquals(new int[] {0, 2, 4, 6, 8}, model.lineStarts());
        assertTrue(model.undo());
        assertEquals(4, model.getLineCount());
        assertEquals("\nb\n", model.selectedText());
        assertFalse(model.insert("\r\nb\r"));
        assertFalse(model.hasSelection());
        assertEquals(4, model.getCaret());
        assertTrue(model.redo());
        assertEquals(5, model.getLineCount());
        model.selectAll(); assertTrue(model.deleteBackward(false));
        assertEquals(1, model.getLineCount()); assertArrayEquals(new int[] {0}, model.lineStarts());
        assertTrue(model.undo()); assertEquals(5, model.getLineCount());
    }

    @Test void normalizesLineEndingsAndFindsEmptyFirstLine() {
        TextAreaModel model = new TextAreaModel(); model.setText("\r\nalpha\rbeta\r\n");
        assertEquals("\nalpha\nbeta\n", model.getText());
        assertEquals(4, model.getLineCount());
        assertArrayEquals(new int[] { 0, 1, 7, 12 }, model.lineStarts());
        assertEquals(0, model.lineStart(0)); assertEquals(1, model.lineStart(1));
        assertEquals(0, model.lineEndAt(0)); assertEquals("alpha", model.getLine(1));
        assertEquals("", model.getLine(3));
    }
    @Test void insertDeleteAndUndoWorkAcrossLineBreaks() {
        TextAreaModel model = new TextAreaModel(); model.setText("alpha\nbeta");
        model.setCaret(5, false); assertTrue(model.insert("!\ngamma"));
        assertEquals("alpha!\ngamma\nbeta", model.getText());
        assertTrue(model.undo()); assertEquals("alpha\nbeta", model.getText());
        model.setCaret(6, false); assertTrue(model.deleteBackward(false));
        assertEquals("alphabeta", model.getText());
        assertTrue(model.undo()); assertEquals("alpha\nbeta", model.getText());
        assertEquals(6, model.getCaret()); assertFalse(model.hasSelection());
    }
    @Test void selectionReplacementAndHistoryRestoreTheSelection() {
        TextAreaModel model = new TextAreaModel(); model.setText("one\ntwo\nthree");
        model.setCaret(4, false); model.setCaret(7, true);
        assertEquals("two", model.selectedText()); assertTrue(model.insert("2\n"));
        assertEquals("one\n2\n\nthree", model.getText());
        assertTrue(model.undo()); assertEquals("one\ntwo\nthree", model.getText());
        assertEquals("two", model.selectedText());
    }
    @Test void verticalEditingBoundariesRemainOnTheirLogicalLine() {
        TextAreaModel model = new TextAreaModel(); model.setText("\nabc\nxyz");
        model.setCaret(0, false); model.moveLineBoundary(true, false, false); assertEquals(0, model.getCaret());
        model.setCaret(5, false); assertEquals(5, model.lineStart(model.getCaret()));
        assertEquals(8, model.lineEnd(model.getCaret()));
        assertEquals(2, model.lineOf(model.getText().length()));
    }
    @Test void selectedMultilineDeletionAndWordMovementAreUndoable() {
        TextAreaModel model = new TextAreaModel(); model.setText("one two\nthree");
        model.setCaret(13, false); model.moveHorizontal(-1, true, false); assertEquals(8, model.getCaret());
        model.setCaret(3, false); model.setCaret(8, true); assertEquals(" two\n", model.selectedText());
        assertTrue(model.deleteForward(false)); assertEquals("onethree", model.getText());
        assertTrue(model.undo()); assertEquals("one two\nthree", model.getText());
    }
    @Test void maxLengthRespectsSurrogatePairsAndWholeDocumentEditIsUndoable() {
        TextAreaModel model = new TextAreaModel(); model.setMaxLength(4); model.setText("abcd");
        model.setCaret(1, false); model.setCaret(3, true); assertTrue(model.insert("\uD83D\uDE00!"));
        assertEquals("a\uD83D\uDE00d", model.getText());
        model.replaceDocument("x\ny", 3, 0); assertTrue(model.undo()); assertEquals("a\uD83D\uDE00d", model.getText());
    }
    @Test void cancelingEditRestoresDocumentSelectionAndRedoHistory() {
        TextAreaModel model = new TextAreaModel(); model.insert("a"); model.insert("b"); model.insert("c"); model.undo();
        TextAreaModel.Snapshot snapshot = model.checkpoint(); model.insert("d"); model.restore(snapshot);
        assertEquals("ab", model.getText()); assertTrue(model.redo()); assertEquals("abc", model.getText());
    }
    @Test void cachedLineIndexTracksTrailingLinesEditsUndoAndRedo() {
        TextAreaModel model = new TextAreaModel(); model.setText("first\nsecond\n");
        int[] first = model.lineStarts();
        assertSame(first, model.lineStarts());
        assertArrayEquals(new int[]{0, 6, 13}, first);
        assertEquals(0, model.lineOf(-1)); assertEquals(0, model.lineOf(5)); assertEquals(1, model.lineOf(6));
        assertEquals(2, model.lineOf(13)); assertEquals(2, model.lineOf(100));
        assertEquals(13, model.lineStartAt(200));
        model.insert("last\nline");
        int[] edited = model.lineStarts(); assertNotSame(first, edited);
        assertArrayEquals(new int[]{0, 6, 13, 18}, edited); assertEquals(3, model.lineOf(model.getText().length()));
        assertTrue(model.undo()); assertArrayEquals(first, model.lineStarts());
        assertTrue(model.redo()); assertArrayEquals(edited, model.lineStarts());
        model.setText(""); assertArrayEquals(new int[]{0}, model.lineStarts()); assertEquals(0, model.lineOf(200));
    }
}
