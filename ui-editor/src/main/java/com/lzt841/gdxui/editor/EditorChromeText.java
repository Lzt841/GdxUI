package com.lzt841.gdxui.editor;

import com.lzt841.gdxui.text.UiTextBoundary;

/** Retains editor chrome text until the values that affect it change. */
final class EditorChromeText {
    interface Measure { float width(String text); }
    private String file, title = "", position = "", status = "", language;
    private float available = Float.NaN, titleWidth;
    private long fontGeneration = Long.MIN_VALUE, titleLayoutCount;
    private int line = -1, column = -1, ordinal = -1, matches = -1;
    private boolean readOnly, matching;

    String title(String source, float width, long generation, Measure measure) {
        if (source.equals(file) && available == width && fontGeneration == generation) return title;
        file = source; available = width; fontGeneration = generation; titleLayoutCount++;
        title = source;
        titleWidth = measure.width(source);
        if (titleWidth <= width || source.isEmpty()) return title;
        int[] boundaries = UiTextBoundary.boundaries(source);
        int low = 1, high = boundaries.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (measure.width(source.substring(0, boundaries[middle])) <= width) low = middle;
            else high = middle - 1;
        }
        title = source.substring(0, boundaries[low]); titleWidth = measure.width(title);
        return title;
    }

    float titleWidth() { return titleWidth; }
    long titleLayoutCount() { return titleLayoutCount; }

    String position(int nextLine, int nextColumn) {
        if (line != nextLine || column != nextColumn) {
            line = nextLine; column = nextColumn;
            position = "Ln " + (line + 1) + ", Col " + (column + 1);
        }
        return position;
    }

    String status(String nextLanguage, boolean nextReadOnly, boolean nextMatching, int nextOrdinal, int nextMatches) {
        if (!nextLanguage.equals(language) || readOnly != nextReadOnly || matching != nextMatching
            || ordinal != nextOrdinal || matches != nextMatches) {
            language = nextLanguage; readOnly = nextReadOnly; matching = nextMatching; ordinal = nextOrdinal; matches = nextMatches;
            status = (readOnly ? "Read only   " : "") + "UTF-8   " + language
                + (matching ? "   " + ordinal + "/" + matches + " matches" : "");
        }
        return status;
    }
}
