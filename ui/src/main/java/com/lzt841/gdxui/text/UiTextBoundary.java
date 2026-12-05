package com.lzt841.gdxui.text;

import com.lzt841.gdxui.UiEmojiRenderer;

/** UTF-16 caret boundaries for Unicode extended grapheme-like clusters. */
public final class UiTextBoundary {
    private UiTextBoundary() { }

    /**
     * A per-document index for repeated caret/word navigation. Retains only the
     * current immutable string; edits and undo/redo replace the indexed source.
     * Unlike repeatedly calling the static convenience methods, walking a word
     * does not rescan and allocate arrays for the complete document per cluster.
     */
    public static final class Index {
        private String source;
        private int[] offsets;
        private long builds;

        private int[] offsets(String text) {
            if (source != text || offsets == null) {
                offsets = boundaries(text); source = text; builds++;
            }
            return offsets;
        }
        private int atOrBefore(String text, int index) {
            int[] values = offsets(text);
            int position = clamp(index, textLength(text));
            int found = java.util.Arrays.binarySearch(values, position);
            return found >= 0 ? found : -found - 2;
        }
        public int floor(String text, int index) { return offsets(text)[atOrBefore(text, index)]; }
        public int ceil(String text, int index) {
            int before = atOrBefore(text, index);
            int position = clamp(index, textLength(text));
            return offsets[before] == position ? position : offsets[Math.min(before + 1, offsets.length - 1)];
        }
        public int previous(String text, int index) {
            int before = atOrBefore(text, index);
            if (offsets[before] == clamp(index, textLength(text))) before = Math.max(0, before - 1);
            return offsets[before];
        }
        public int next(String text, int index) {
            return offsets(text)[Math.min(atOrBefore(text, index) + 1, offsets.length - 1)];
        }
        /** Number of index builds, useful for deterministic performance checks. */
        public long getBuildCount() { return builds; }
    }

    public static int[] boundaries(String text) {
        if (text == null || text.length() == 0) return new int[] {0};
        int codePoints = Character.codePointCount(text, 0, text.length());
        int[] cps = new int[codePoints];
        int[] offsets = new int[codePoints + 1];
        int offset = 0;
        for (int i = 0; i < codePoints; i++) {
            offsets[i] = offset;
            cps[i] = text.codePointAt(offset);
            offset += Character.charCount(cps[i]);
        }
        offsets[codePoints] = text.length();
        int[] result = new int[codePoints + 1];
        int count = 0;
        result[count++] = 0;
        for (int i = 1; i < codePoints; i++) if (isBreak(cps, i)) result[count++] = offsets[i];
        result[count++] = text.length();
        int[] trimmed = new int[count];
        System.arraycopy(result, 0, trimmed, 0, count);
        return trimmed;
    }

    public static int next(String text, int index) {
        int[] b = boundaries(text); int p = clamp(index, textLength(text));
        for (int value : b) if (value > p) return value;
        return p;
    }
    public static int previous(String text, int index) {
        int[] b = boundaries(text); int p = clamp(index, textLength(text));
        for (int i = b.length - 1; i >= 0; i--) if (b[i] < p) return b[i];
        return p;
    }
    public static int floor(String text, int index) {
        int[] b = boundaries(text); int p = clamp(index, textLength(text));
        for (int i = b.length - 1; i >= 0; i--) if (b[i] <= p) return b[i];
        return 0;
    }
    public static int ceil(String text, int index) {
        int[] b = boundaries(text); int p = clamp(index, textLength(text));
        for (int value : b) if (value >= p) return value;
        return b[b.length - 1];
    }

    private static boolean isBreak(int[] cps, int index) {
        int a = cps[index - 1], b = cps[index];
        if (a == '\r' && b == '\n') return false;
        if (isControl(a) || isControl(b)) return true;
        if (isExtend(b) || isSpacingMark(b) || isVariationSelector(b) || isEmojiModifier(b)) return false;
        // GB9: do not break before ZWJ. A break after ZWJ is suppressed only
        // by GB11 when it follows an extended-pictographic sequence.
        if (b == 0x200d) return false;
        if (a == 0x200d && isEmojiBaseOrSymbol(b) && hasEmojiBeforeZwj(cps, index - 1)) return false;
        if (isKeycapMark(b)) return false;
        if (isPrepend(a)) return false;
        if (isRegional(a) && isRegional(b)) {
            int run = 1;
            for (int i = index - 2; i >= 0 && isRegional(cps[i]); i--) run++;
            return (run & 1) == 0;
        }
        if (hangulNoBreak(a, b)) return false;
        if (indicNoBreak(cps, index)) return false;
        return true;
    }

    private static boolean hangulNoBreak(int a, int b) {
        int pa = hangulClass(a), pb = hangulClass(b);
        return (pa == 1 && (pb == 1 || pb == 2 || pb == 3))
            || ((pa == 2 || pa == 3) && (pb == 2 || pb == 4))
            || ((pa == 4 || pa == 5) && pb == 4);
    }
    private static int hangulClass(int cp) {
        if ((cp >= 0x1100 && cp <= 0x115f) || (cp >= 0xa960 && cp <= 0xa97c)) return 1;
        if ((cp >= 0x1160 && cp <= 0x11a7) || (cp >= 0xd7b0 && cp <= 0xd7c6)) return 2;
        if ((cp >= 0x11a8 && cp <= 0x11ff) || (cp >= 0xd7cb && cp <= 0xd7fb)) return 4;
        if (cp >= 0xac00 && cp <= 0xd7a3) return ((cp - 0xac00) % 28) == 0 ? 3 : 5;
        return 0;
    }
    private static boolean isControl(int cp) {
        return cp == '\r' || cp == '\n' || cp == 0x0b || cp == 0x0c || cp == 0x85
            || Character.getType(cp) == Character.CONTROL;
    }
    private static boolean isExtend(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
            || cp == 0x200c || cp == 0xfe0e || cp == 0xfe0f || (cp >= 0xe0020 && cp <= 0xe007f);
    }
    private static boolean isSpacingMark(int cp) { return Character.getType(cp) == Character.COMBINING_SPACING_MARK; }
    private static boolean isVariationSelector(int cp) { return (cp >= 0xfe00 && cp <= 0xfe0f) || (cp >= 0xe0100 && cp <= 0xe01ef); }
    private static boolean isEmojiModifier(int cp) { return cp >= 0x1f3fb && cp <= 0x1f3ff; }
    private static boolean isRegional(int cp) { return cp >= 0x1f1e6 && cp <= 0x1f1ff; }
    private static boolean isKeycapMark(int cp) { return cp == 0x20e3; }
    private static boolean isEmojiBaseOrSymbol(int cp) { return UiEmojiRenderer.isEmojiBase(cp); }
    private static boolean hasEmojiBeforeZwj(int[] cps, int zwjIndex) {
        int i = zwjIndex - 1;
        while (i >= 0 && (isExtend(cps[i]) || isVariationSelector(cps[i]))) i--;
        return i >= 0 && isEmojiBaseOrSymbol(cps[i]);
    }
    private static boolean isPrepend(int cp) {
        return (cp >= 0x0600 && cp <= 0x0605) || cp == 0x06dd || cp == 0x070f
            || (cp >= 0x0890 && cp <= 0x0891) || cp == 0x08e2 || cp == 0x0d4e
            || cp == 0x110bd || cp == 0x110cd || (cp >= 0x111c2 && cp <= 0x111c3)
            || cp == 0x113d1 || (cp >= 0x1193f && cp <= 0x11940) || cp == 0x11a3a
            || (cp >= 0x11a84 && cp <= 0x11a89) || cp == 0x11d46;
    }
    private static boolean isIndicLinker(int cp) {
        return cp == 0x094d || cp == 0x09cd || cp == 0x0a4d || cp == 0x0acd || cp == 0x0b4d
            || cp == 0x0bcd || cp == 0x0c4d || cp == 0x0ccd || cp == 0x0d3b || cp == 0x0d3c
            || cp == 0x0d4d || cp == 0x1039 || cp == 0x103a || cp == 0x1714 || cp == 0x17d2;
    }
    /** GB9c: Indic_Conjunct_Break sequence (Consonant Extend* Linker Extend* × Consonant). */
    private static boolean indicNoBreak(int[] cps, int index) {
        int b = cps[index];
        if (!isIndicConsonant(b)) return false;
        int p = index - 1;
        while (p >= 0 && isExtend(cps[p])) p--;
        if (p < 0 || !isIndicLinker(cps[p])) return false;
        p--;
        while (p >= 0 && isExtend(cps[p])) p--;
        return p >= 0 && isIndicConsonant(cps[p]);
    }
    private static boolean isIndicConsonant(int cp) {
        if (!Character.isLetter(cp)) return false;
        return (cp >= 0x0900 && cp <= 0x0dff) || (cp >= 0x1000 && cp <= 0x109f)
            || (cp >= 0x1780 && cp <= 0x17ff) || (cp >= 0x1a20 && cp <= 0x1aaf)
            || (cp >= 0x1b00 && cp <= 0x1bff) || (cp >= 0xa800 && cp <= 0xabff)
            || (cp >= 0x11000 && cp <= 0x11fff) || (cp >= 0x1c00 && cp <= 0x1cff);
    }
    private static int textLength(String text) { return text == null ? 0 : text.length(); }
    private static int clamp(int value, int length) { return Math.max(0, Math.min(length, value)); }
}
