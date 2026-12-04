package com.lzt841.gdxui.widget;

import com.lzt841.gdxui.text.UiTextBoundary;

import java.util.ArrayDeque;

/** Platform independent single-line editing model, including selection and undo. */
public final class TextEditModel {
    private String text = "";
    private int caret;
    private int anchor;
    private int maxLength = Integer.MAX_VALUE;
    private final ArrayDeque<State> undo = new ArrayDeque<State>();
    private final ArrayDeque<State> redo = new ArrayDeque<State>();
    private static final class State {
        final String text; final int caret, anchor;
        State(String text, int caret, int anchor) { this.text = text; this.caret = caret; this.anchor = anchor; }
    }
    static final class Snapshot {
        final State current;
        final ArrayDeque<State> undo, redo;
        Snapshot(State current, ArrayDeque<State> undo, ArrayDeque<State> redo) {
            this.current = current; this.undo = new ArrayDeque<State>(undo); this.redo = new ArrayDeque<State>(redo);
        }
    }
    Snapshot checkpoint() { return new Snapshot(state(), undo, redo); }
    void restore(Snapshot snapshot) {
        restore(snapshot.current);
        undo.clear(); undo.addAll(snapshot.undo);
        redo.clear(); redo.addAll(snapshot.redo);
    }
    public String getText() { return text; }
    public int getCaret() { return caret; }
    public int getAnchor() { return anchor; }
    public int getMaxLength() { return maxLength; }
    public int getSelectionStart() { return Math.min(caret, anchor); }
    public int getSelectionEnd() { return Math.max(caret, anchor); }
    public boolean hasSelection() { return caret != anchor; }
    public String selectedText() { return text.substring(getSelectionStart(), getSelectionEnd()); }
    public void setText(String value) {
        text = sanitize(value); text = limit(text, maxLength);
        caret = anchor = text.length(); undo.clear(); redo.clear();
    }
    public void setMaxLength(int maxLength) {
        if (maxLength < 0) throw new IllegalArgumentException("maxLength must be >= 0");
        this.maxLength = maxLength;
        if (text.length() > maxLength) setText(text);
    }
    public void setCaret(int position, boolean select) {
        caret = boundary(Math.max(0, Math.min(text.length(), position)));
        if (!select) anchor = caret;
    }
    public void selectAll() { anchor = 0; caret = text.length(); }
    /** Selects the contiguous word, punctuation run, or whitespace run at {@code position}. */
    public void selectWordAt(int position) {
        int point = boundary(Math.max(0, Math.min(text.length(), position)));
        if (text.isEmpty()) { caret = anchor = 0; return; }
        if (point == text.length()) point = UiTextBoundary.previous(text, point);
        int kind = wordKind(text.codePointAt(point));
        int start = point, end = UiTextBoundary.next(text, point);
        while (start > 0) {
            int previous = UiTextBoundary.previous(text, start);
            if (wordKind(text.codePointAt(previous)) != kind) break;
            start = previous;
        }
        while (end < text.length() && wordKind(text.codePointAt(end)) == kind)
            end = UiTextBoundary.next(text, end);
        anchor = start; caret = end;
    }
    /** Sets both selection endpoints while keeping them on Unicode grapheme boundaries. */
    public void setSelection(int start, int end) {
        anchor = boundary(Math.max(0, Math.min(text.length(), start)));
        caret = boundary(Math.max(0, Math.min(text.length(), end)));
    }
    public void home(boolean select) { setCaret(0, select); }
    public void end(boolean select) { setCaret(text.length(), select); }
    public void move(int direction, boolean byWord, boolean select) {
        if (direction == 0) return;
        if (!select && hasSelection()) { setCaret(direction < 0 ? getSelectionStart() : getSelectionEnd(), false); return; }
        int next = caret;
        if (byWord) next = wordBoundary(caret, direction);
        else if (direction < 0 && caret > 0) next = UiTextBoundary.previous(text, caret);
        else if (direction > 0 && caret < text.length()) next = UiTextBoundary.next(text, caret);
        setCaret(next, select);
    }
    public boolean insert(String insertion) {
        return replaceSelection(insertion, state());
    }
    /** Applies text supplied by a platform IME while retaining its selection. */
    boolean replaceExternal(String value, int nextCaret, int nextAnchor) {
        String clean = limit(sanitize(value), maxLength);
        int caretValue = boundary(clean, Math.max(0, Math.min(clean.length(), nextCaret)));
        int anchorValue = boundary(clean, Math.max(0, Math.min(clean.length(), nextAnchor)));
        if (clean.equals(text)) {
            caret = caretValue; anchor = anchorValue; return false;
        }
        remember(state());
        text = clean; caret = caretValue; anchor = anchorValue;
        return true;
    }
    private boolean replaceSelection(String insertion, State before) {
        String clean = sanitize(insertion);
        clean = limit(clean, maxLength - (text.length() - (getSelectionEnd() - getSelectionStart())));
        if (clean.isEmpty() && !hasSelection()) return false;
        String next = text.substring(0, getSelectionStart()) + clean + text.substring(getSelectionEnd());
        if (next.equals(text)) { caret = anchor = getSelectionStart() + clean.length(); return false; }
        remember(before);
        int nextCaret = getSelectionStart() + clean.length();
        text = next; caret = anchor = nextCaret; return true;
    }
    public boolean deleteBackward(boolean byWord) {
        if (hasSelection()) return insert("");
        if (caret == 0) return false;
        State before = state();
        anchor = byWord ? wordBoundary(caret, -1) : UiTextBoundary.previous(text, caret);
        return replaceSelection("", before);
    }
    public boolean deleteForward(boolean byWord) {
        if (hasSelection()) return insert("");
        if (caret == text.length()) return false;
        State before = state();
        anchor = byWord ? wordBoundary(caret, 1) : UiTextBoundary.next(text, caret);
        return replaceSelection("", before);
    }
    public boolean undo() {
        if (undo.isEmpty()) return false;
        redo.push(state()); restore(undo.pop()); return true;
    }
    public boolean redo() {
        if (redo.isEmpty()) return false;
        undo.push(state()); restore(redo.pop()); return true;
    }
    private State state() { return new State(text, caret, anchor); }
    private void restore(State state) { text = state.text; caret = state.caret; anchor = state.anchor; }
    private void remember(State before) { undo.push(before); while (undo.size() > 100) undo.removeLast(); redo.clear(); }
    private int boundary(int position) {
        return boundary(text, position);
    }
    private static int boundary(String value, int position) {
        if (position > 0 && position < value.length() && Character.isLowSurrogate(value.charAt(position)) && Character.isHighSurrogate(value.charAt(position - 1))) return position - 1;
        return UiTextBoundary.floor(value, position);
    }
    private int wordBoundary(int position, int direction) {
        int next = position;
        if (direction < 0) {
            while (next > 0 && Character.isWhitespace(text.codePointBefore(next))) next = UiTextBoundary.previous(text, next);
            if (next > 0) {
                int kind = wordKind(text.codePointBefore(next));
                while (next > 0 && wordKind(text.codePointBefore(next)) == kind)
                    next = UiTextBoundary.previous(text, next);
            }
        } else {
            if (next < text.length()) {
                int kind = wordKind(text.codePointAt(next));
                while (next < text.length() && wordKind(text.codePointAt(next)) == kind)
                    next = UiTextBoundary.next(text, next);
            }
            while (next < text.length() && Character.isWhitespace(text.codePointAt(next))) next = UiTextBoundary.next(text, next);
        }
        return next;
    }

    private static int wordKind(int codePoint) {
        if (Character.isWhitespace(codePoint)) return 0;
        if (Character.isLetterOrDigit(codePoint) || codePoint == '_') return 1;
        return 2;
    }
    private static String sanitize(String value) {
        if (value == null) return "";
        return value.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
    }
    private static String limit(String text, int length) {
        if (text.length() <= length) return text;
        int end = UiTextBoundary.floor(text, Math.max(0, length));
        return text.substring(0, end);
    }
}
