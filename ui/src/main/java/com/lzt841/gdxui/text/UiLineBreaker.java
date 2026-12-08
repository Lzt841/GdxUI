package com.lzt841.gdxui.text;

import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFonts;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;

import java.util.ArrayList;
import java.util.List;

/** Shared, locale-neutral line breaking for labels, markdown and compact controls. */
public final class UiLineBreaker {
    private UiLineBreaker() { }

    /** Wraps text while preserving explicit newlines and extended grapheme clusters. */
    public static String[] wrap(UiContext ui, String value, float size, float width, boolean medium) {
        return wrapInternal(ui, value, size, width, medium, null, false);
    }

    /** Wraps for a known layout, so delivered glyphs reflow only its ancestor branch. */
    public static String[] wrap(UiContext ui, String value, float size, float width, boolean medium, Layout owner) {
        return wrapInternal(ui, value, size, width, medium, owner, true);
    }

    private static String[] wrapInternal(UiContext ui, String value, float size, float width, boolean medium,
                                         Layout owner, boolean tracked) {
        if (value == null || value.length() == 0) return new String[] { "" };
        if (width <= 0 || size <= 0) return value.split("\\n", -1);
        List<String> result = new ArrayList<String>();
        String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
        int paragraphStart = 0;
        while (paragraphStart <= normalized.length()) {
            int newline = normalized.indexOf('\n', paragraphStart);
            int paragraphEnd = newline < 0 ? normalized.length() : newline;
            wrapParagraph(ui, normalized.substring(paragraphStart, paragraphEnd), size, width, medium, result, owner, tracked);
            if (newline < 0) break;
            paragraphStart = newline + 1;
        }
        return result.toArray(new String[result.size()]);
    }

    private static void wrapParagraph(UiContext ui, String text, float size, float width,
                                      boolean medium, List<String> out, Layout owner, boolean tracked) {
        if (text.isEmpty()) { out.add(""); return; }
        // A paragraph is immutable during wrapping. Walking the static next/
        // previous helpers used to rebuild its complete Unicode boundary arrays
        // for every candidate, including lookahead and whitespace handling.
        int[] boundaries = UiTextBoundary.boundaries(text);
        UiFonts.LineMeasurement measurement = ui.fonts().lineMeasurement(owner, text, size, medium);
        int limit = boundaries.length - 1;
        int start = 0;
        int initial = out.size();
        while (start < limit) {
            while (start < limit && Character.isWhitespace(text.codePointAt(boundaries[start]))) start++;
            if (start >= limit) break;
            int end = start;
            int lastWordBreak = -1;
            int previous = start;
            while (end < limit) {
                int next = end + 1;
                float candidateWidth = measure(ui, text, boundaries[start], boundaries[next], size, medium,
                    owner, tracked, measurement);
                if (candidateWidth > width && end > start) {
                    if (lastWordBreak > start) end = lastWordBreak;
                    else end = previous;
                    break;
                }
                previous = end;
                end = next;
                int codePoint = text.codePointAt(boundaries[previous]);
                if (isBreakOpportunity(codePoint) && !isOpeningPunctuation(codePoint)) lastWordBreak = end;
                if (end < limit && isClosingPunctuation(text.codePointAt(boundaries[end]))) {
                    // Keep a closing mark with the preceding line. It is better to
                    // exceed the line by a mark than to leave punctuation stranded.
                    float withClosing = measure(ui, text, boundaries[start], boundaries[end + 1], size, medium,
                        owner, tracked, measurement);
                    if (withClosing <= width || isCjk(text.codePointAt(boundaries[start]))) lastWordBreak = end + 1;
                }
            }
            if (end <= start) end = start + 1;
            // A line may not end in an opening punctuation mark. Move that mark
            // to the next line when there is another grapheme available.
            if (end < limit && end > start) {
                int previousBoundary = end - 1;
                if (isOpeningPunctuation(text.codePointAt(boundaries[previousBoundary])) && previousBoundary > start) end = previousBoundary;
            }
            String line = text.substring(boundaries[start], boundaries[end]).trim();
            if (line.isEmpty()) line = text.substring(boundaries[start], boundaries[end]);
            out.add(line);
            start = end;
        }
        if (out.size() == initial) out.add("");
    }

    private static float measure(UiContext ui, String paragraph, int start, int end, float size, boolean medium,
                                 Layout owner, boolean tracked, UiFonts.LineMeasurement measurement) {
        if (measurement != null) return measurement.advance(start, end);
        String text = paragraph.substring(start, end);
        if (tracked) return medium ? ui.fonts().mediumAdvance(owner, text, size) : ui.fonts().advance(owner, text, size);
        return medium ? ui.fonts().mediumAdvance(text, size) : ui.fonts().advance(text, size);
    }

    private static boolean isBreakOpportunity(int cp) {
        if (Character.isWhitespace(cp)) return true;
        return isCjk(cp) || (cp >= 0x1f000 && cp <= 0x1faff) || (cp >= 0x2600 && cp <= 0x27bf);
    }

    private static boolean isCjk(int cp) {
        return (cp >= 0x2e80 && cp <= 0x9fff) || (cp >= 0xf900 && cp <= 0xfaff)
            || (cp >= 0x3040 && cp <= 0x30ff) || (cp >= 0xac00 && cp <= 0xd7af);
    }

    private static boolean isOpeningPunctuation(int cp) {
        return "([{〈《「『【〔（［｛‘“«".indexOf(cp) >= 0;
    }

    private static boolean isClosingPunctuation(int cp) {
        return "、。，．！？：；,!.?;:)]}〉》」』】〕）］｝’”»…".indexOf(cp) >= 0;
    }
}
