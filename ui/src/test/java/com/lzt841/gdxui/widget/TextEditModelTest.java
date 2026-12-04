package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextEditModelTest {
    @Test void replacesSelectionAndRestoresItOnUndo() {
        TextEditModel model = new TextEditModel();
        model.setText("hello world"); model.setCaret(6, false); model.end(true);
        assertEquals("world", model.selectedText());
        assertTrue(model.insert("there")); assertEquals("hello there", model.getText());
        assertTrue(model.undo()); assertEquals("hello world", model.getText());
        assertEquals("world", model.selectedText());
        assertTrue(model.redo()); assertEquals("hello there", model.getText());
    }
    @Test void deletionAndMovementNeverSplitSurrogatePairs() {
        TextEditModel model = new TextEditModel(); model.setText("a\uD83D\uDE00b");
        model.move(-1, false, false); assertEquals(3, model.getCaret());
        model.move(-1, false, false); assertEquals(1, model.getCaret());
        model.deleteForward(false); assertEquals("ab", model.getText());
        model.undo(); model.setCaret(2, false); assertEquals(1, model.getCaret());
    }
    @Test void wordNavigationAndWordDeletionAreConsistent() {
        TextEditModel model = new TextEditModel(); model.setText("one  two three");
        model.move(-1, true, false); assertEquals(9, model.getCaret());
        model.deleteBackward(true); assertEquals("one  three", model.getText());
        model.home(false); model.move(1, true, true); assertEquals("one  ", model.selectedText());
    }
    @Test void maxLengthAccountsForReplacedSelectionAndUnicode() {
        TextEditModel model = new TextEditModel(); model.setMaxLength(5); model.setText("hello");
        assertFalse(model.insert("x"));
        model.setCaret(1, false); model.setCaret(4, true); model.insert("ABCDE");
        assertEquals("hABCo", model.getText());
        model.setMaxLength(2); model.setText("x\uD83D\uDE00"); assertEquals("x", model.getText());
    }
    @Test void collapsesSelectionBeforeMovingWithoutShift() {
        TextEditModel model = new TextEditModel(); model.setText("abcd"); model.setCaret(1, false); model.setCaret(3, true);
        model.move(-1, false, false); assertEquals(1, model.getCaret()); assertFalse(model.hasSelection());
        model.selectAll(); model.move(1, false, false); assertEquals(4, model.getCaret()); assertFalse(model.hasSelection());
    }
    @Test void newEditClearsRedoAndSingleLinePasteRemovesLineBreaks() {
        TextEditModel model = new TextEditModel(); model.insert("a"); model.insert("b"); model.undo();
        model.insert("c\r\nd\te"); assertEquals("ac d e", model.getText()); assertFalse(model.redo());
    }
    @Test void emptyBoundaryOperationsAreNoOps() {
        TextEditModel model = new TextEditModel();
        assertFalse(model.deleteBackward(false)); assertFalse(model.deleteForward(true));
        assertFalse(model.undo()); assertFalse(model.redo()); assertFalse(model.insert(""));
    }
    @Test void cancelingAnEditRestoresSelectionAndBothHistoryStacks() {
        TextEditModel model = new TextEditModel(); model.setText("a"); model.insert("b"); model.insert("c"); model.undo();
        TextEditModel.Snapshot checkpoint = model.checkpoint(); model.insert("d"); model.restore(checkpoint);
        assertEquals("ab", model.getText()); assertTrue(model.redo()); assertEquals("abc", model.getText());
        assertTrue(model.undo()); assertTrue(model.undo()); assertEquals("a", model.getText());
    }
    @Test void undoingBackspaceRestoresTheOriginalCaretWithoutASelection() {
        TextEditModel model = new TextEditModel(); model.setText("abc"); model.deleteBackward(false); model.undo();
        assertEquals("abc", model.getText()); assertEquals(3, model.getCaret()); assertFalse(model.hasSelection());
    }
    @Test void wordSelectionAndExternalImeSelectionStayOnCodePointBoundaries() {
        TextEditModel model = new TextEditModel(); model.setText("one \uD83D\uDE00two!");
        model.selectWordAt(7);
        assertEquals("two", model.selectedText());
        model.setText("a\uD83D\uDE00b");
        assertTrue(model.replaceExternal("x\uD83D\uDE00y", 2, 2));
        assertEquals(1, model.getCaret()); assertEquals(1, model.getAnchor());
        assertTrue(model.undo()); assertEquals("a\uD83D\uDE00b", model.getText());
    }
    @Test void externalImeUpdatesRespectMaximumLengthAndCanBeCancelledBySnapshot() {
        TextEditModel model = new TextEditModel(); model.setMaxLength(3); model.setText("old");
        TextEditModel.Snapshot before = model.checkpoint();
        assertTrue(model.replaceExternal("new value", 9, 9));
        assertEquals("new", model.getText()); assertEquals(3, model.getCaret());
        model.restore(before); assertEquals("old", model.getText());
    }
    @Test void wordSelectionKeepsPunctuationSeparateAndDoesNotSplitSurrogates() {
        TextEditModel model = new TextEditModel(); model.setText("name.value \uD83D\uDE00 next");
        model.selectWordAt(6);
        assertEquals("value", model.selectedText());
        model.selectWordAt(4);
        assertEquals(".", model.selectedText());
        model.selectWordAt(12);
        assertEquals("\uD83D\uDE00", model.selectedText());
    }
}
