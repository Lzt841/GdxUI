package com.lzt841.gdxui.widget;

import java.util.ArrayDeque;
import com.lzt841.gdxui.text.UiTextBoundary;

/** Platform independent, multi-line editor model with selection and bounded undo history. */
public final class TextAreaModel {
    private String text = "";
    private final UiTextBoundary.Index graphemes = new UiTextBoundary.Index();
    private int caret;
    private int anchor;
    private int maxLength = Integer.MAX_VALUE;
    private int lineCount = 1;
    private String indexedText;
    private int[] indexedLineStarts;
    private final ArrayDeque<State> undo = new ArrayDeque<State>();
    private final ArrayDeque<State> redo = new ArrayDeque<State>();

    private static final class State {
        final String text;
        final int caret, anchor, lineCount;
        State(String text, int caret, int anchor, int lineCount) {
            this.text = text; this.caret = caret; this.anchor = anchor; this.lineCount = lineCount;
        }
    }
    static final class Snapshot {
        final State current;
        final ArrayDeque<State> undo, redo;
        Snapshot(State current, ArrayDeque<State> undo, ArrayDeque<State> redo) {
            this.current = current; this.undo = new ArrayDeque<State>(undo); this.redo = new ArrayDeque<State>(redo);
        }
    }

    public String getText() { return text; }
    public int getCaret() { return caret; }
    public int getAnchor() { return anchor; }
    public int getMaxLength() { return maxLength; }
    public int getSelectionStart() { return Math.min(caret, anchor); }
    public int getSelectionEnd() { return Math.max(caret, anchor); }
    public boolean hasSelection() { return caret != anchor; }
    public String selectedText() { return text.substring(getSelectionStart(), getSelectionEnd()); }
    public int getLineCount() { return lineCount; }
    int[] lineStarts() {
        if (indexedText == text && indexedLineStarts != null) return indexedLineStarts;
        int[] starts = new int[lineCount];
        int next = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n' && next < starts.length) starts[next++] = i + 1;
        indexedText = text; indexedLineStarts = starts;
        return starts;
    }

    public void setText(String value) {
        text = sanitize(value); text = limit(text, maxLength); lineCount = countLines(text); caret = anchor = text.length(); undo.clear(); redo.clear();
    }
    public void setMaxLength(int maximum) {
        if (maximum < 0) throw new IllegalArgumentException("maxLength must be >= 0");
        maxLength = maximum;
        if (text.length() > maximum) setText(text);
    }
    public void setCaret(int position, boolean extendSelection) {
        caret = boundary(Math.max(0, Math.min(text.length(), position)));
        if (!extendSelection) anchor = caret;
    }
    public void selectAll() { anchor = 0; caret = text.length(); }
    /** Selects the contiguous word (or whitespace run) containing {@code position}. */
    public void selectWordAt(int position) {
        int point = boundary(Math.max(0, Math.min(text.length(), position)));
        if (text.isEmpty()) { caret = anchor = 0; return; }
        if (point == text.length()) point = graphemes.previous(text, point);
        boolean whitespace = Character.isWhitespace(text.codePointAt(point));
        int start = point, end = graphemes.next(text, point);
        while (start > 0) {
            int previous = graphemes.previous(text, start);
            if (Character.isWhitespace(text.codePointAt(previous)) != whitespace) break;
            start = previous;
        }
        while (end < text.length() && Character.isWhitespace(text.codePointAt(end)) == whitespace)
            end = graphemes.next(text, end);
        anchor = start; caret = end;
    }
    /** Sets both selection endpoints while keeping them on Unicode grapheme boundaries. */
    public void setSelection(int start, int end) {
        anchor = boundary(Math.max(0, Math.min(text.length(), start)));
        caret = boundary(Math.max(0, Math.min(text.length(), end)));
    }
    public boolean insert(String value) { return replace(value, snapshot()); }

    /** Applies text supplied by a platform IME while retaining its selection. */
    boolean replaceExternal(String value, int nextCaret, int nextAnchor) {
        String next = limit(sanitize(value), maxLength);
        if (next.equals(text)) next = text;
        int caretValue = graphemes.floor(next, Math.max(0, Math.min(next.length(), nextCaret)));
        int anchorValue = graphemes.floor(next, Math.max(0, Math.min(next.length(), nextAnchor)));
        if (next.equals(text)) {
            caret = caretValue; anchor = anchorValue; return false;
        }
        undo.push(snapshot()); while (undo.size() > 100) undo.removeLast(); redo.clear();
        text = next; lineCount = countLines(text); caret = caretValue; anchor = anchorValue;
        return true;
    }

    /** Replaces the document as one undoable edit while retaining a mapped selection. */
    boolean replaceDocument(String value, int nextCaret, int nextAnchor) {
        String next = limit(sanitize(value), maxLength);
        if (next.equals(text)) return false;
        undo.push(snapshot()); while (undo.size() > 100) undo.removeLast(); redo.clear();
        text = next; lineCount = countLines(text);
        caret = boundary(Math.max(0, Math.min(text.length(), nextCaret)));
        anchor = boundary(Math.max(0, Math.min(text.length(), nextAnchor)));
        return true;
    }

    private boolean replace(String value, State before) {
        int start = getSelectionStart(), end = getSelectionEnd();
        int keptLength = text.length() - (end - start);
        String insertion = limit(sanitize(value), maxLength - keptLength);
        if (insertion.length() == end - start && text.regionMatches(start, insertion, 0, insertion.length())) {
            caret = anchor = start + insertion.length();
            return false;
        }
        // Append ranges directly. Making two substrings first copies nearly
        // the entire document an extra time on every single-character edit.
        String next = keptLength == 0 ? insertion : new StringBuilder(keptLength + insertion.length())
            .append(text, 0, start).append(insertion).append(text, end, text.length()).toString();
        int nextLineCount = lineCount - countBreaks(text, start, end) + countBreaks(insertion, 0, insertion.length());
        undo.push(before); while (undo.size() > 100) undo.removeLast(); redo.clear();
        text = next; lineCount = nextLineCount; caret = anchor = start + insertion.length(); return true;
    }

    public boolean deleteBackward(boolean byWord) {
        if (hasSelection()) return insert("");
        if (caret == 0) return false;
        State before = snapshot();
        anchor = byWord ? wordBoundary(caret, -1) : graphemes.previous(text, caret);
        return replace("", before);
    }
    public boolean deleteForward(boolean byWord) {
        if (hasSelection()) return insert("");
        if (caret == text.length()) return false;
        State before = snapshot();
        anchor = byWord ? wordBoundary(caret, 1) : graphemes.next(text, caret);
        return replace("", before);
    }
    public void moveHorizontal(int direction, boolean byWord, boolean extendSelection) {
        if (direction == 0) return;
        if (!extendSelection && hasSelection()) { setCaret(direction < 0 ? getSelectionStart() : getSelectionEnd(), false); return; }
        int next = caret;
        if (byWord) next = wordBoundary(caret, direction);
        else if (direction < 0 && caret > 0) next = graphemes.previous(text, caret);
        else if (direction > 0 && caret < text.length()) next = graphemes.next(text, caret);
        setCaret(next, extendSelection);
    }
    public void moveLineBoundary(boolean end, boolean document, boolean extendSelection) {
        if (document) setCaret(end ? text.length() : 0, extendSelection);
        else setCaret(end ? lineEnd(caret) : lineStart(caret), extendSelection);
    }
    public int lineStart(int index) {
        int position = boundary(Math.max(0, Math.min(text.length(), index)));
        int newline = text.lastIndexOf('\n', position - 1);
        return newline < 0 ? 0 : newline + 1;
    }
    public int lineEnd(int index) {
        int newline = text.indexOf('\n', Math.max(0, Math.min(text.length(), index)));
        return newline < 0 ? text.length() : newline;
    }
    public int lineOf(int index) {
        int end = Math.max(0, Math.min(text.length(), index));
        int[] starts = lineStarts(); int low = 0, high = starts.length - 1;
        while (low < high) { int middle = (low + high + 1) >>> 1; if (starts[middle] <= end) low = middle; else high = middle - 1; }
        return low;
    }
    public int lineStartAt(int line) {
        if (line <= 0) return 0;
        int[] starts = lineStarts(); return line >= starts.length ? text.length() : starts[line];
    }
    public int lineEndAt(int line) { return lineEnd(lineStartAt(line)); }
    public String getLine(int line) { int start = lineStartAt(line), end = lineEndAt(line); return text.substring(start, end); }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        redo.push(snapshot()); restore(undo.pop()); return true;
    }
    public boolean redo() {
        if (redo.isEmpty()) return false;
        undo.push(snapshot()); restore(redo.pop()); return true;
    }
    Snapshot checkpoint() { return new Snapshot(snapshot(), undo, redo); }
    void restore(Snapshot checkpoint) {
        restore(checkpoint.current); undo.clear(); undo.addAll(checkpoint.undo); redo.clear(); redo.addAll(checkpoint.redo);
    }
    private State snapshot() { return new State(text, caret, anchor, lineCount); }
    private void restore(State state) {
        text = state.text; lineCount = state.lineCount; caret = state.caret; anchor = state.anchor;
    }

    private int wordBoundary(int position, int direction) {
        int next = position;
        if (direction < 0) {
            while (next > 0 && Character.isWhitespace(text.codePointBefore(next))) next = graphemes.previous(text, next);
            while (next > 0 && !Character.isWhitespace(text.codePointBefore(next))) next = graphemes.previous(text, next);
        } else {
            while (next < text.length() && !Character.isWhitespace(text.codePointAt(next))) next = graphemes.next(text, next);
            while (next < text.length() && Character.isWhitespace(text.codePointAt(next))) next = graphemes.next(text, next);
        }
        return next;
    }
    private int boundary(int position) {
        return graphemes.floor(text, position);
    }
    private static String sanitize(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n');
    }
    private static int countLines(String value) { return 1 + countBreaks(value, 0, value.length()); }
    private static int countBreaks(String value, int start, int end) {
        int breaks = 0;
        for (int i = start; i < end; i++) if (value.charAt(i) == '\n') breaks++;
        return breaks;
    }
    private static String limit(String value, int max) {
        if (value.length() <= max) return value;
        int end = UiTextBoundary.floor(value, Math.max(0, max));
        return value.substring(0, end);
    }
}
