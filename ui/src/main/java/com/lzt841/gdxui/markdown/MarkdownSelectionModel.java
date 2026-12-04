package com.lzt841.gdxui.markdown;

import com.lzt841.gdxui.UiEmojiRenderer;
import com.lzt841.gdxui.text.UiTextBoundary;

/** Read-only selection over rendered document text, using UTF-16 grapheme boundaries. */
final class MarkdownSelectionModel {
    private static final int SPACE = 0, WORD = 1, ATOMIC = 2, PUNCTUATION = 3;

    private String text = "";
    private int[] boundaries = {0};
    private int anchor, caret;
    private long revision;

    /** Replacing the document resets selection; unchanged state does not create a revision. */
    void setText(String value) {
        String next = value == null ? "" : value;
        boolean changed = !text.equals(next);
        if (changed) {
            text = next;
            // Selection drags and keyboard repeats reuse this scan. In particular,
            // moving through a long document must not rescan its full Unicode text.
            boundaries = UiTextBoundary.boundaries(text);
        }
        if (changed || anchor != 0 || caret != 0) {
            anchor = caret = 0;
            revision++;
        }
    }

    String text() { return text; }
    int anchor() { return anchor; }
    int caret() { return caret; }
    int start() { return Math.min(anchor, caret); }
    int end() { return Math.max(anchor, caret); }
    boolean hasSelection() { return anchor != caret; }
    String selectedText() { return text.substring(start(), end()); }
    long revision() { return revision; }

    /** Both endpoints snap down to a legal grapheme boundary and retain their direction. */
    void select(int nextAnchor, int nextCaret) {
        int a = floor(nextAnchor), c = floor(nextCaret);
        if (anchor == a && caret == c) return;
        anchor = a; caret = c; revision++;
    }

    void collapse(int position) { select(position, position); }

    void moveTo(int position, boolean extend) {
        int next = floor(position);
        select(extend ? anchor : next, next);
    }

    void moveHorizontal(int direction, boolean extend, boolean byWord) {
        if (direction == 0) return;
        if (!extend && hasSelection()) {
            collapse(direction < 0 ? start() : end());
            return;
        }
        int next = byWord ? wordBoundary(caret, direction) : direction < 0 ? previous(caret) : next(caret);
        moveTo(next, extend);
    }

    /** Latin words form runs; CJK characters and emoji are individually selectable graphemes. */
    void selectWord(int position) {
        if (text.isEmpty()) { collapse(0); return; }
        int cluster = floorIndex(position);
        if (cluster == boundaries.length - 1) cluster--;
        int kind = kind(cluster), first = cluster, last = cluster + 1;
        if (kind != ATOMIC) {
            while (first > 0 && kind(first - 1) == kind) first--;
            while (last < boundaries.length - 1 && kind(last) == kind) last++;
        }
        select(boundaries[first], boundaries[last]);
    }

    /** Selects one logical line, including its following newline cluster when one exists. */
    void selectParagraph(int position) {
        int first = floorIndex(position), last = first;
        while (first > 0 && !lineBreak(first - 1)) first--;
        while (last < boundaries.length - 1 && !lineBreak(last)) last++;
        if (last < boundaries.length - 1) last++;
        select(boundaries[first], boundaries[last]);
    }

    int previous(int position) {
        int p = clamp(position), index = lowerBound(p);
        return index == 0 ? 0 : boundaries[index - 1];
    }

    int next(int position) {
        int p = clamp(position), index = lowerBound(p);
        if (boundaries[index] == p && index < boundaries.length - 1) index++;
        return boundaries[index];
    }

    int floor(int position) { return boundaries[floorIndex(position)]; }
    int ceil(int position) { return boundaries[lowerBound(clamp(position))]; }

    private int floorIndex(int position) {
        int p = clamp(position), index = lowerBound(p);
        return boundaries[index] == p ? index : Math.max(0, index - 1);
    }

    private int lowerBound(int position) {
        int low = 0, high = boundaries.length - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (boundaries[middle] < position) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private int clamp(int position) { return Math.max(0, Math.min(text.length(), position)); }

    private int wordBoundary(int position, int direction) {
        int index = floorIndex(position), limit = boundaries.length - 1;
        if (direction < 0) {
            while (index > 0 && whitespace(index - 1)) index--;
            if (index == 0) return 0;
            int kind = kind(index - 1);
            index--;
            if (kind != ATOMIC) while (index > 0 && kind(index - 1) == kind) index--;
        } else {
            if (index == limit) return text.length();
            int kind = kind(index);
            index++;
            if (kind != ATOMIC) while (index < limit && kind(index) == kind) index++;
            while (index < limit && whitespace(index)) index++;
        }
        return boundaries[index];
    }

    private boolean whitespace(int cluster) {
        int cp = text.codePointAt(boundaries[cluster]);
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp);
    }

    private boolean lineBreak(int cluster) {
        int cp = text.codePointAt(boundaries[cluster]);
        return cp == '\r' || cp == '\n' || cp == 0x85 || cp == 0x2028 || cp == 0x2029;
    }

    private int kind(int cluster) {
        int offset = boundaries[cluster], cp = text.codePointAt(offset);
        if (lineBreak(cluster) || cjk(cp) || UiEmojiRenderer.isEmojiAt(text, offset)
            || text.charAt(boundaries[cluster + 1] - 1) == 0x20e3) return ATOMIC;
        if (whitespace(cluster)) return SPACE;
        if (Character.isLetterOrDigit(cp) || cp == '_') return WORD;
        // A contraction's apostrophe belongs to the surrounding word. Quotes
        // at its edges retain punctuation behavior instead of swallowing words.
        if ((cp == '\'' || cp == 0x2019) && offset > 0 && offset + 1 < text.length()
            && Character.isLetterOrDigit(text.codePointBefore(offset))
            && Character.isLetterOrDigit(text.codePointAt(offset + 1))) return WORD;
        return PUNCTUATION;
    }

    private static boolean cjk(int cp) {
        return cp >= 0x3400 && cp <= 0x4dbf || cp >= 0x4e00 && cp <= 0x9fff
            || cp >= 0x20000 && cp <= 0x323af || cp >= 0x3040 && cp <= 0x30ff
            || cp >= 0x31f0 && cp <= 0x31ff || cp >= 0x3100 && cp <= 0x312f
            || cp >= 0x31a0 && cp <= 0x31bf || cp >= 0xac00 && cp <= 0xd7af
            || cp >= 0x1100 && cp <= 0x11ff || cp >= 0x3130 && cp <= 0x318f
            || cp >= 0xff66 && cp <= 0xff9d;
    }
}
