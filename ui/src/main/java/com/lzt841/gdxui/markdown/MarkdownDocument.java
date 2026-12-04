package com.lzt841.gdxui.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** CPU-only parse results and exact layout identities; never touches fonts, textures or Scene2D. */
final class MarkdownDocument {
    final String source;
    final List<MarkdownParser.Block> blocks;
    final List<String> keys;
    final long parseNanos;

    private MarkdownDocument(String source, List<MarkdownParser.Block> blocks, List<String> keys, long parseNanos) {
        this.source = source;
        this.blocks = Collections.unmodifiableList(blocks);
        this.keys = Collections.unmodifiableList(keys);
        this.parseNanos = parseNanos;
    }

    static MarkdownDocument parse(String source, MarkdownParser.Backend backend) {
        long started = System.nanoTime();
        String value = source == null ? "" : source;
        List<MarkdownParser.Block> parsed = backend == null ? MarkdownParser.parsePortable(value) : backend.parse(value);
        List<MarkdownParser.Block> blocks = new ArrayList<MarkdownParser.Block>(parsed.size());
        List<String> keys = new ArrayList<String>(parsed.size());
        for (MarkdownParser.Block input : parsed) {
            // Own the snapshot: a backend may reuse its model, and worker completion
            // must not fill inline lists in an object still displayed by the UI.
            MarkdownParser.Block block = snapshot(input, backend);
            blocks.add(block);
            keys.add(key(block));
        }
        return new MarkdownDocument(value, blocks, keys, System.nanoTime() - started);
    }

    private static List<MarkdownParser.Span> inline(String text, MarkdownParser.Backend backend) {
        return backend == null ? MarkdownParser.inlinePortable(text) : backend.inline(text);
    }

    private static List<MarkdownParser.Span> spansSnapshot(List<MarkdownParser.Span> spans, String text, MarkdownParser.Backend backend) {
        return Collections.unmodifiableList(new ArrayList<MarkdownParser.Span>(spans == null ? inline(text, backend) : spans));
    }
    private static MarkdownParser.Block snapshot(MarkdownParser.Block input, MarkdownParser.Backend backend) {
        List<MarkdownParser.ListItem> items = null;
        if (input.items != null) {
            items = new ArrayList<MarkdownParser.ListItem>();
            for (MarkdownParser.ListItem item : input.items) {
                MarkdownParser.ListItem copy = new MarkdownParser.ListItem(item.indent, item.marker, item.text, item.task, item.checked);
                copy.spans = spansSnapshot(item.spans, item.text, backend); items.add(copy);
            }
            items = Collections.unmodifiableList(items);
        }
        List<List<String>> rows = null;
        if (input.rows != null) {
            rows = new ArrayList<List<String>>();
            for (List<String> row : input.rows) rows.add(Collections.unmodifiableList(new ArrayList<String>(row)));
            rows = Collections.unmodifiableList(rows);
        }
        MarkdownParser.Block block = new MarkdownParser.Block(input.kind, input.level, input.text, items, rows, input.language);
        if (input.kind != MarkdownParser.Kind.CODE) block.spans = spansSnapshot(input.spans, input.text, backend);
        if (rows != null) {
            List<List<List<MarkdownParser.Span>>> table = new ArrayList<List<List<MarkdownParser.Span>>>();
            for (int r = 0; r < rows.size(); r++) {
                List<List<MarkdownParser.Span>> cells = new ArrayList<List<MarkdownParser.Span>>();
                for (int c = 0; c < rows.get(r).size(); c++) {
                    List<MarkdownParser.Span> source = input.cellSpans != null && r < input.cellSpans.size()
                        && c < input.cellSpans.get(r).size() ? input.cellSpans.get(r).get(c) : null;
                    cells.add(spansSnapshot(source, rows.get(r).get(c), backend));
                }
                table.add(Collections.unmodifiableList(cells));
            }
            block.cellSpans = Collections.unmodifiableList(table);
        }
        if (input.alignments != null) block.alignments = Collections.unmodifiableList(new ArrayList<Integer>(input.alignments));
        return block;
    }

    /** Length prefixes distinguish literal markup, nulls, nested lists and delimiter characters. */
    static String key(MarkdownParser.Block block) {
        StringBuilder out = new StringBuilder();
        value(out, block.kind.name()); value(out, Integer.toString(block.level));
        value(out, block.text); value(out, block.language); spans(out, block.spans);
        count(out, block.items);
        if (block.items != null) for (MarkdownParser.ListItem item : block.items) {
            value(out, Integer.toString(item.indent)); value(out, item.marker); value(out, item.text);
            value(out, item.task ? "1" : "0"); value(out, item.checked ? "1" : "0"); spans(out, item.spans);
        }
        count(out, block.rows);
        if (block.rows != null) for (List<String> row : block.rows) {
            count(out, row); if (row != null) for (String cell : row) value(out, cell);
        }
        count(out, block.cellSpans);
        if (block.cellSpans != null) for (List<List<MarkdownParser.Span>> row : block.cellSpans) {
            count(out, row); if (row != null) for (List<MarkdownParser.Span> cell : row) spans(out, cell);
        }
        count(out, block.alignments);
        if (block.alignments != null) for (Integer alignment : block.alignments) value(out, String.valueOf(alignment));
        return out.toString();
    }

    private static void spans(StringBuilder out, List<MarkdownParser.Span> spans) {
        count(out, spans);
        if (spans != null) for (MarkdownParser.Span span : spans) {
            value(out, span.kind.name()); value(out, span.text); value(out, span.target);
            value(out, (span.bold ? "1" : "0") + (span.italic ? "1" : "0") + (span.strike ? "1" : "0"));
        }
    }
    private static void count(StringBuilder out, List<?> list) { out.append(list == null ? -1 : list.size()).append(';'); }
    private static void value(StringBuilder out, String value) {
        if (value == null) out.append("-1:");
        else out.append(value.length()).append(':').append(value);
    }
}
