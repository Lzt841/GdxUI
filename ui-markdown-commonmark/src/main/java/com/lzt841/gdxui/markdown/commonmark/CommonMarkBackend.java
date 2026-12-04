package com.lzt841.gdxui.markdown.commonmark;

import com.lzt841.gdxui.markdown.MarkdownParser;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.strikethrough.Strikethrough;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Java 8 CommonMark/GFM parser adapter; drawing stays in the portable UI module. */
public final class CommonMarkBackend implements MarkdownParser.Backend {
    private final Parser parser = Parser.builder().extensions(Arrays.<Extension>asList(
        TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create())).build();

    /** Installs this adapter for document widgets created or reparsed afterwards. */
    public static void installDefault() { MarkdownParser.setDefaultBackend(new CommonMarkBackend()); }

    @Override public List<MarkdownParser.Block> parse(String source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        List<MarkdownParser.Block> result = new ArrayList<MarkdownParser.Block>();
        appendBlocks(parser.parse(source), result, false);
        return result;
    }

    @Override public List<MarkdownParser.Span> inline(String source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        return spans(parser.parse(source));
    }

    private void appendBlocks(Node parent, List<MarkdownParser.Block> target, boolean quoted) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
            MarkdownParser.Block block;
            if (node instanceof BlockQuote) { appendBlocks(node, target, true); continue; }
            if (node instanceof ListBlock) {
                List<MarkdownParser.ListItem> items = new ArrayList<MarkdownParser.ListItem>();
                appendList((ListBlock) node, 0, items);
                target.add(new MarkdownParser.Block(MarkdownParser.Kind.LIST, 0, "", items, null, null));
                continue;
            }
            if (node instanceof TableBlock) { target.add(table(node)); continue; }
            if (node instanceof ThematicBreak) {
                target.add(new MarkdownParser.Block(MarkdownParser.Kind.RULE, 0, "", null, null, null));
                continue;
            }
            if (node instanceof FencedCodeBlock || node instanceof IndentedCodeBlock) {
                String literal = node instanceof FencedCodeBlock ? ((FencedCodeBlock) node).getLiteral()
                    : ((IndentedCodeBlock) node).getLiteral();
                if (literal.endsWith("\n")) literal = literal.substring(0, literal.length() - 1);
                String language = node instanceof FencedCodeBlock ? ((FencedCodeBlock) node).getInfo() : "";
                target.add(new MarkdownParser.Block(MarkdownParser.Kind.CODE, 0, literal, null, null, language));
                continue;
            }
            if (node instanceof Paragraph || node instanceof Heading) {
                List<MarkdownParser.Span> spans = spans(node);
                block = new MarkdownParser.Block(quoted ? MarkdownParser.Kind.QUOTE : node instanceof Heading
                    ? MarkdownParser.Kind.HEADING : MarkdownParser.Kind.PARAGRAPH,
                    node instanceof Heading ? ((Heading) node).getLevel() : 0,
                    plain(spans), null, null, null);
                block.spans = spans;
                target.add(block);
                continue;
            }
            if (node instanceof HtmlBlock) {
                // HTML is deliberately displayed as literal text; never execute it.
                block = new MarkdownParser.Block(MarkdownParser.Kind.PARAGRAPH, 0,
                    ((HtmlBlock) node).getLiteral(), null, null, null);
                block.spans = Collections.singletonList(new MarkdownParser.Span(
                    MarkdownParser.InlineKind.TEXT, block.text, null));
                target.add(block);
            }
        }
    }

    private void appendList(ListBlock list, int depth, List<MarkdownParser.ListItem> target) {
        int number = list instanceof OrderedList ? ((OrderedList) list).getStartNumber() : 0;
        for (Node node = list.getFirstChild(); node != null; node = node.getNext()) {
            if (!(node instanceof ListItem)) continue;
            List<MarkdownParser.Span> itemSpans = new ArrayList<MarkdownParser.Span>();
            boolean task = false, checked = false;
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof ListBlock) continue;
                TaskListItemMarker marker = taskMarker(child);
                if (marker != null) { task = true; checked = marker.isChecked(); }
                if (!itemSpans.isEmpty()) itemSpans.add(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "\n", null));
                if (child instanceof FencedCodeBlock || child instanceof IndentedCodeBlock) {
                    String code = child instanceof FencedCodeBlock ? ((FencedCodeBlock) child).getLiteral()
                        : ((IndentedCodeBlock) child).getLiteral();
                    itemSpans.add(new MarkdownParser.Span(MarkdownParser.InlineKind.CODE, code.trim(), null));
                } else itemSpans.addAll(spans(child));
            }
            String marker = list instanceof OrderedList ? (number++) + "." : "•";
            MarkdownParser.ListItem item = new MarkdownParser.ListItem(depth * 4, marker,
                plain(itemSpans), task, checked);
            item.spans = itemSpans;
            target.add(item);
            for (Node child = node.getFirstChild(); child != null; child = child.getNext())
                if (child instanceof ListBlock) appendList((ListBlock) child, depth + 1, target);
        }
    }

    private TaskListItemMarker taskMarker(Node node) {
        if (node instanceof TaskListItemMarker) return (TaskListItemMarker) node;
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            TaskListItemMarker marker = taskMarker(child);
            if (marker != null) return marker;
        }
        return null;
    }

    private MarkdownParser.Block table(Node node) {
        List<List<String>> rows = new ArrayList<List<String>>();
        List<List<List<MarkdownParser.Span>>> cellSpans = new ArrayList<List<List<MarkdownParser.Span>>>();
        List<Integer> alignments = new ArrayList<Integer>();
        for (Node section = node.getFirstChild(); section != null; section = section.getNext()) {
            for (Node row = section.getFirstChild(); row != null; row = row.getNext()) {
                if (!(row instanceof TableRow)) continue;
                List<String> text = new ArrayList<String>();
                List<List<MarkdownParser.Span>> cells = new ArrayList<List<MarkdownParser.Span>>();
                for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext()) {
                    List<MarkdownParser.Span> spans = spans(cell);
                    cells.add(spans); text.add(plain(spans));
                    if (rows.isEmpty()) {
                        TableCell.Alignment alignment = ((TableCell) cell).getAlignment();
                        alignments.add(alignment == TableCell.Alignment.CENTER ? 0
                            : alignment == TableCell.Alignment.RIGHT ? 1 : -1);
                    }
                }
                rows.add(text); cellSpans.add(cells);
            }
        }
        MarkdownParser.Block block = new MarkdownParser.Block(MarkdownParser.Kind.TABLE, 0, "", null, rows, null);
        block.cellSpans = cellSpans; block.alignments = alignments;
        return block;
    }

    private List<MarkdownParser.Span> spans(Node parent) {
        List<MarkdownParser.Span> result = new ArrayList<MarkdownParser.Span>();
        appendInline(parent, result, false, false, false, null);
        return result;
    }

    private void appendInline(Node node, List<MarkdownParser.Span> out,
                              boolean bold, boolean italic, boolean strike, String target) {
        if (node instanceof TaskListItemMarker) return;
        if (node instanceof Image) {
            out.add(new MarkdownParser.Span(MarkdownParser.InlineKind.IMAGE, plain(spansChildren(node)),
                ((Image) node).getDestination(), bold, italic, strike));
            return;
        }
        if (node instanceof Link) target = ((Link) node).getDestination();
        bold |= node instanceof StrongEmphasis;
        italic |= node instanceof Emphasis;
        strike |= node instanceof Strikethrough;
        String literal = null;
        MarkdownParser.InlineKind kind = MarkdownParser.InlineKind.TEXT;
        if (node instanceof Text) literal = ((Text) node).getLiteral();
        else if (node instanceof Code) { literal = ((Code) node).getLiteral(); kind = MarkdownParser.InlineKind.CODE; }
        else if (node instanceof HardLineBreak) literal = "\n";
        else if (node instanceof SoftLineBreak) literal = " ";
        else if (node instanceof HtmlInline) literal = ((HtmlInline) node).getLiteral();
        if (literal != null) {
            if (kind != MarkdownParser.InlineKind.CODE && target != null) kind = MarkdownParser.InlineKind.LINK;
            out.add(new MarkdownParser.Span(kind, literal, target, bold, italic, strike));
            return;
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNext())
            appendInline(child, out, bold, italic, strike, target);
    }

    private List<MarkdownParser.Span> spansChildren(Node node) {
        List<MarkdownParser.Span> result = new ArrayList<MarkdownParser.Span>();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext())
            appendInline(child, result, false, false, false, null);
        return result;
    }

    private static String plain(List<MarkdownParser.Span> spans) {
        StringBuilder result = new StringBuilder();
        for (MarkdownParser.Span span : spans) result.append(span.text);
        return result.toString();
    }
}
