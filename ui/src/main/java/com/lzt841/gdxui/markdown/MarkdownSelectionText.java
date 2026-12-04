package com.lzt841.gdxui.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Rendered plain-text projection; offsets are global UTF-16 positions, not Markdown source positions. */
final class MarkdownSelectionText {
    final String text;
    final List<BlockText> blocks;

    private MarkdownSelectionText(String text, List<BlockText> blocks) {
        this.text = text;
        this.blocks = Collections.unmodifiableList(new ArrayList<BlockText>(blocks));
    }

    static MarkdownSelectionText create(List<MarkdownParser.Block> source) {
        StringBuilder text = new StringBuilder();
        List<BlockText> blocks = new ArrayList<BlockText>(source == null ? 0 : source.size());
        if (source != null) for (MarkdownParser.Block block : source) {
            if (!blocks.isEmpty()) text.append("\n\n");
            int start = text.length();
            int[] flows;
            if (block == null || block.kind == MarkdownParser.Kind.RULE) {
                flows = new int[0];
            } else if (block.kind == MarkdownParser.Kind.LIST) {
                int count = block.items == null ? 0 : block.items.size();
                flows = new int[count];
                for (int i = 0; i < count; i++) {
                    if (i > 0) text.append('\n');
                    MarkdownParser.ListItem item = block.items.get(i);
                    if (item != null) {
                        if (item.task) text.append(item.checked ? "[x] " : "[ ] ");
                        else { append(text, item.marker); text.append(' '); }
                    }
                    flows[i] = text.length();
                    if (item != null) appendInline(text, item.spans, item.text);
                }
            } else if (block.kind == MarkdownParser.Kind.TABLE) {
                int rowCount = block.rows == null ? 0 : block.rows.size();
                int columns = 1; // Match MarkdownView's layout for an empty row.
                if (block.rows != null) for (List<String> row : block.rows)
                    if (row != null) columns = Math.max(columns, row.size());
                flows = new int[rowCount * columns];
                for (int r = 0; r < rowCount; r++) {
                    if (r > 0) text.append('\n');
                    List<String> row = block.rows.get(r);
                    for (int c = 0; c < columns; c++) {
                        if (c > 0) text.append('\t');
                        flows[r * columns + c] = text.length();
                        String fallback = row != null && c < row.size() ? row.get(c) : "";
                        List<MarkdownParser.Span> spans = null;
                        if (block.cellSpans != null && r < block.cellSpans.size()) {
                            List<List<MarkdownParser.Span>> cells = block.cellSpans.get(r);
                            if (cells != null && c < cells.size()) spans = cells.get(c);
                        }
                        appendInline(text, spans, fallback);
                    }
                }
            } else {
                flows = new int[] {text.length()};
                if (block.kind == MarkdownParser.Kind.CODE) append(text, block.text);
                else appendInline(text, block.spans, block.text);
            }
            blocks.add(new BlockText(start, text.length(), flows));
        }
        return new MarkdownSelectionText(text.toString(), blocks);
    }

    private static void appendInline(StringBuilder text, List<MarkdownParser.Span> spans, String fallback) {
        List<MarkdownParser.Span> prepared = spans == null ? MarkdownParser.inlinePortable(fallback) : spans;
        for (MarkdownParser.Span span : prepared) if (span != null) append(text, span.text);
    }

    private static void append(StringBuilder text, String value) {
        if (value != null) text.append(value);
    }

    static final class BlockText {
        /** Full block contents, excluding the separating two newlines. */
        final int start, end;
        /** Body starts for paragraph/code, list items or row-major table cells; all offsets are global. */
        final int[] flowStarts;

        private BlockText(int start, int end, int[] flowStarts) {
            this.start = start;
            this.end = end;
            this.flowStarts = flowStarts.clone();
        }
    }
}
