package com.lzt841.gdxui.markdown;

import com.lzt841.gdxui.UiEmojiRenderer;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.util.ArrayList;
import java.util.List;

/** One boundary scan per span, including CJK, combining marks and emoji clusters. */
final class MarkdownTextRuns {
    private MarkdownTextRuns() { }

    static List<String> pieces(String text) {
        List<String> result = new ArrayList<String>();
        int[] boundaries = UiTextBoundary.boundaries(text);
        for (int cluster = 0; cluster + 1 < boundaries.length;) {
            int start = boundaries[cluster];
            int cp = text.codePointAt(start);
            if (cp == '\n' || cp == '\r') {
                result.add("\n");
                cluster++;
                continue;
            }
            boolean whitespace = Character.isWhitespace(cp);
            boolean separate = cp >= 0x2e80 || UiEmojiRenderer.isEmojiAt(text, start);
            cluster++;
            if (!separate) {
                while (cluster + 1 < boundaries.length) {
                    int next = text.codePointAt(boundaries[cluster]);
                    if (next == '\n' || next == '\r' || Character.isWhitespace(next) != whitespace
                        || next >= 0x2e80 || UiEmojiRenderer.isEmojiAt(text, boundaries[cluster])) break;
                    cluster++;
                }
            }
            result.add(text.substring(start, boundaries[cluster]));
        }
        return result;
    }
}
