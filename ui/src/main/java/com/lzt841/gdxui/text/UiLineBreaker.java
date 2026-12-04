package com.lzt841.gdxui.text;

import com.lzt841.gdxui.UiContext;

import java.util.ArrayList;
import java.util.List;

/** Shared, locale-neutral line breaking for labels, markdown and compact controls. */
public final class UiLineBreaker {
    private UiLineBreaker() { }

    /** Wraps text while preserving explicit newlines and extended grapheme clusters. */
    public static String[] wrap(UiContext ui, String value, float size, float width, boolean medium) {
        if (value == null || value.length() == 0) return new String[] { "" };
        if (width <= 0 || size <= 0) return value.split("\\n", -1);
        List<String> result = new ArrayList<String>();
        String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
        int paragraphStart = 0;
        while (paragraphStart <= normalized.length()) {
            int newline = normalized.indexOf('\n', paragraphStart);
            int paragraphEnd = newline < 0 ? normalized.length() : newline;
            wrapParagraph(ui, normalized.substring(paragraphStart, paragraphEnd), size, width, medium, result);
            if (newline < 0) break;
            paragraphStart = newline + 1;
        }
        return result.toArray(new String[result.size()]);
    }

    private static void wrapParagraph(UiContext ui, String text, float size, float width,
                                      boolean medium, List<String> out) {
        if (text.isEmpty()) { out.add(""); return; }
        int start = 0;
        int initial = out.size();
        while (start < text.length()) {
            while (start < text.length() && isSpaceCluster(text, start))
                start = UiTextBoundary.next(text, start);
            if (start >= text.length()) break;
            int end = start;
            int lastWordBreak = -1;
            int previous = start;
            while (end < text.length()) {
                int next = UiTextBoundary.next(text, end);
                String candidate = text.substring(start, next);
                float candidateWidth = measure(ui, candidate, size, medium);
                if (candidateWidth > width && end > start) {
                    if (lastWordBreak > start) end = lastWordBreak;
                    else end = previous;
                    break;
                }
                previous = end;
                end = next;
                String cluster = text.substring(previous, end);
                String nextCluster = end < text.length() ? text.substring(end, UiTextBoundary.next(text, end)) : "";
                if (isBreakOpportunity(cluster, previous, text)
                    && !isOpeningPunctuation(cluster)) lastWordBreak = end;
                if (isClosingPunctuation(nextCluster) && end < text.length()) {
                    // Keep a closing mark with the preceding line. It is better to
                    // exceed the line by a mark than to leave punctuation stranded.
                    float withClosing = measure(ui, text.substring(start, UiTextBoundary.next(text, end)), size, medium);
                    if (withClosing <= width || isCjkText(text, start, end)) lastWordBreak = UiTextBoundary.next(text, end);
                }
            }
            if (end <= start) end = UiTextBoundary.next(text, start);
            // A line may not end in an opening punctuation mark. Move that mark
            // to the next line when there is another grapheme available.
            if (end < text.length() && end > start) {
                int previousBoundary = UiTextBoundary.previous(text, end);
                String tail = text.substring(previousBoundary, end);
                if (isOpeningPunctuation(tail) && previousBoundary > start) end = previousBoundary;
            }
            String line = text.substring(start, end).trim();
            if (line.isEmpty()) line = text.substring(start, end);
            out.add(line);
            start = end;
        }
        if (out.size() == initial) out.add("");
    }

    private static float measure(UiContext ui, String text, float size, boolean medium) {
        return medium ? ui.fonts().mediumAdvance(text, size) : ui.fonts().advance(text, size);
    }

    private static boolean isSpaceCluster(String text, int start) {
        int end = UiTextBoundary.next(text, start);
        return end > start && Character.isWhitespace(text.codePointAt(start));
    }

    private static boolean isBreakOpportunity(String cluster, int start, String text) {
        if (cluster.length() == 0) return false;
        int cp = cluster.codePointAt(0);
        if (Character.isWhitespace(cp)) return true;
        return isCjk(cp) || isEmoji(cluster);
    }

    private static boolean isEmoji(String value) {
        int cp = value.codePointAt(0);
        return (cp >= 0x1f000 && cp <= 0x1faff) || (cp >= 0x2600 && cp <= 0x27bf);
    }

    private static boolean isCjkText(String text, int start, int end) {
        if (start >= end) return false;
        return isCjk(text.codePointAt(start));
    }

    private static boolean isCjk(int cp) {
        return (cp >= 0x2e80 && cp <= 0x9fff) || (cp >= 0xf900 && cp <= 0xfaff)
            || (cp >= 0x3040 && cp <= 0x30ff) || (cp >= 0xac00 && cp <= 0xd7af);
    }

    private static boolean isOpeningPunctuation(String value) {
        return value.length() == 0 || "([{〈《「『【〔（［｛‘“«".indexOf(value.codePointAt(0)) >= 0;
    }

    private static boolean isClosingPunctuation(String value) {
        return value.length() > 0 && "、。，．！？：；,!.?;:)]}〉》」』】〕）］｝’”»…".indexOf(value.codePointAt(0)) >= 0;
    }
}
