package com.lzt841.gdxui.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Portable document model and the dependency-free fallback Markdown parser. */
public final class MarkdownParser {
    public enum Kind { PARAGRAPH, HEADING, QUOTE, LIST, CODE, RULE, TABLE }
    public enum InlineKind { TEXT, BOLD, ITALIC, CODE, LINK, STRIKE, IMAGE }

    /** Optional standards parser supplied by a platform module. */
    public interface Backend {
        List<Block> parse(String source);
        List<Span> inline(String source);
    }
    private static volatile Backend defaultBackend;
    public static void setDefaultBackend(Backend backend) { defaultBackend = backend; }
    /** Captures the configured parser for a background parse without racing later backend changes. */
    public static Backend getDefaultBackend() { return defaultBackend; }

    private static final String[][] DELIMITERS = {{"**", "**", "BOLD"}, {"__", "__", "BOLD"},
        {"~~", "~~", "STRIKE"}, {"*", "*", "ITALIC"}, {"_", "_", "ITALIC"}, {"`", "`", "CODE"}};
    private static final Pattern LIST_PATTERN = Pattern.compile("^\\s{0,12}([-+*]|\\d+[.)])\\s+.*$");
    private static final Pattern LIST_MARKER_PATTERN = Pattern.compile("^([-+*]|\\d+[.)])\\s+");
    private static final Pattern TASK_PATTERN = Pattern.compile("^\\[[ xX]\\]\\s+.*$");
    private static final Pattern TABLE_CELL_RULE = Pattern.compile(":?-{3,}:?");

    public static final class Block {
        public final Kind kind;
        public final int level;
        public final String text;
        public final List<ListItem> items;
        public final List<List<String>> rows;
        public final String language;
        public List<Span> spans;
        public List<List<List<Span>>> cellSpans;
        /** Table cell alignments: -1 left, 0 center, 1 right. */
        public List<Integer> alignments;
        public Block(Kind kind, int level, String text, List<ListItem> items,
              List<List<String>> rows, String language) {
            this.kind = kind; this.level = level; this.text = text;
            this.items = items; this.rows = rows; this.language = language;
        }
    }

    public static final class ListItem {
        public final int indent;
        public final String marker;
        public final String text;
        public final boolean task;
        public final boolean checked;
        public List<Span> spans;
        public ListItem(int indent, String marker, String text, boolean task, boolean checked) {
            this.indent = indent; this.marker = marker; this.text = text;
            this.task = task; this.checked = checked;
        }
    }

    public static final class Span {
        public final InlineKind kind;
        public final String text;
        public final String target;
        public final boolean bold, italic, strike;
        public Span(InlineKind kind, String text, String target) {
            this(kind, text, target, kind == InlineKind.BOLD, kind == InlineKind.ITALIC, kind == InlineKind.STRIKE);
        }
        public Span(InlineKind kind, String text, String target, boolean bold, boolean italic, boolean strike) {
            this.kind = kind; this.text = text; this.target = target;
            this.bold = bold; this.italic = italic; this.strike = strike;
        }
    }

    private MarkdownParser() { }

    public static List<Block> parse(String source) {
        Backend backend = defaultBackend;
        return backend == null ? parsePortable(source) : backend.parse(source);
    }

    public static List<Block> parsePortable(String source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        String[] lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<Block> blocks = new ArrayList<Block>();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.trim().isEmpty()) { i++; continue; }
            String fence = fence(line);
            if (fence != null) {
                String language = line.trim().substring(fence.length()).trim();
                StringBuilder code = new StringBuilder();
                boolean firstCodeLine = true;
                i++;
                while (i < lines.length && !closesFence(lines[i], fence)) {
                    if (!firstCodeLine) code.append('\n');
                    code.append(lines[i++]);
                    firstCodeLine = false;
                }
                if (i < lines.length) i++;
                blocks.add(block(Kind.CODE, 0, code.toString(), null, null, language));
                continue;
            }
            int heading = headingLevel(line);
            if (heading > 0) {
                String text = line.trim().replaceFirst("^#{1,6}\\s+", "");
                text = text.replaceFirst("\\s+#+\\s*$", "");
                blocks.add(block(Kind.HEADING, heading, text, null, null, null));
                i++; continue;
            }
            if (isRule(line)) { blocks.add(block(Kind.RULE, 0, "", null, null, null)); i++; continue; }
            if (i + 1 < lines.length && line.contains("|") && isTableRule(lines[i + 1])) {
                List<List<String>> rows = new ArrayList<List<String>>();
                rows.add(cells(line));
                i += 2;
                while (i < lines.length && lines[i].contains("|") && !lines[i].trim().isEmpty())
                    rows.add(cells(lines[i++]));
                blocks.add(block(Kind.TABLE, 0, "", null, rows, null));
                continue;
            }
            if (isList(line)) {
                List<ListItem> items = new ArrayList<ListItem>();
                while (i < lines.length && isList(lines[i])) items.add(listItem(lines[i++]));
                blocks.add(block(Kind.LIST, 0, "", items, null, null));
                continue;
            }
            if (isQuote(line)) {
                StringBuilder quote = new StringBuilder();
                while (i < lines.length && isQuote(lines[i])) {
                    if (quote.length() > 0) quote.append('\n');
                    quote.append(lines[i++].replaceFirst("^\\s{0,3}> ?", ""));
                }
                blocks.add(block(Kind.QUOTE, 0, quote.toString(), null, null, null));
                continue;
            }

            StringBuilder paragraph = new StringBuilder(line.trim());
            // Leading indentation is not part of a paragraph, but two or more
            // trailing spaces on its first line are the Markdown hard-break
            // marker and must survive trimming just like continuation lines.
            boolean previousHardBreak = hasHardBreak(line);
            i++;
            while (i < lines.length && !lines[i].trim().isEmpty() && !startsBlock(lines, i)) {
                String current = lines[i++];
                paragraph.append(previousHardBreak ? '\n' : ' ').append(current.trim());
                previousHardBreak = hasHardBreak(current);
            }
            blocks.add(block(Kind.PARAGRAPH, 0, paragraph.toString(), null, null, null));
        }
        return blocks;
    }

    public static List<Span> inline(String text) {
        Backend backend = defaultBackend;
        return backend == null ? inlinePortable(text) : backend.inline(text);
    }

    public static List<Span> inlinePortable(String text) {
        if (text == null || text.isEmpty()) return Collections.emptyList();
        List<Span> out = new ArrayList<Span>();
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < text.length();) {
            if (text.charAt(i) == '\\' && i + 1 < text.length()) {
                plain.append(text.charAt(i + 1)); i += 2; continue;
            }
            int consumed = 0;
            if (text.startsWith("![", i)) {
                int close = text.indexOf("](", i + 2), end = close < 0 ? -1 : text.indexOf(')', close + 2);
                if (close > i + 2 && end > close + 2) {
                    flush(out, plain); out.add(new Span(InlineKind.IMAGE,
                        text.substring(i + 2, close), text.substring(close + 2, end).trim()));
                    consumed = end + 1 - i;
                }
            } else if (text.charAt(i) == '[') {
                int close = text.indexOf("](", i + 1), end = close < 0 ? -1 : text.indexOf(')', close + 2);
                if (close > i + 1 && end > close + 2) {
                    flush(out, plain); out.add(new Span(InlineKind.LINK,
                        text.substring(i + 1, close), text.substring(close + 2, end).trim()));
                    consumed = end + 1 - i;
                }
            }
            if (consumed == 0) {
                for (String[] delimiter : DELIMITERS) {
                    String open = delimiter[0];
                    if (!text.startsWith(open, i)) continue;
                    int end = text.indexOf(delimiter[1], i + open.length());
                    if (end <= i + open.length()) continue;
                    flush(out, plain);
                    InlineKind kind = InlineKind.valueOf(delimiter[2]);
                    out.add(new Span(kind, text.substring(i + open.length(), end), null));
                    consumed = end + delimiter[1].length() - i;
                    break;
                }
            }
            if (consumed > 0) i += consumed;
            else plain.append(text.charAt(i++));
        }
        flush(out, plain);
        return out;
    }

    private static void flush(List<Span> out, StringBuilder text) {
        if (text.length() > 0) { out.add(new Span(InlineKind.TEXT, text.toString(), null)); text.setLength(0); }
    }
    private static Block block(Kind kind, int level, String text, List<ListItem> items,
                               List<List<String>> rows, String language) {
        return new Block(kind, level, text, items, rows, language);
    }
    private static boolean startsBlock(String[] lines, int index) {
        String line = lines[index];
        if (fence(line) != null || headingLevel(line) > 0 || isRule(line) || isList(line) || isQuote(line)) return true;
        return index + 1 < lines.length && line.contains("|") && isTableRule(lines[index + 1]);
    }
    /** Returns the complete opening fence run, or {@code null} when the line is not a fence. */
    private static String fence(String line) {
        int start = 0;
        while (start < line.length() && start < 4 && line.charAt(start) == ' ') start++;
        if (start > 3 || start >= line.length()) return null;
        char marker = line.charAt(start);
        if (marker != '`' && marker != '~') return null;
        int end = start + 1;
        while (end < line.length() && line.charAt(end) == marker) end++;
        return end - start >= 3 ? line.substring(start, end) : null;
    }

    /** A closing fence must use the same marker and be at least as long as its opener. */
    private static boolean closesFence(String line, String fence) {
        int start = 0;
        while (start < line.length() && start < 4 && line.charAt(start) == ' ') start++;
        if (start > 3 || start >= line.length() || line.charAt(start) != fence.charAt(0)) return false;
        int end = start;
        while (end < line.length() && line.charAt(end) == fence.charAt(0)) end++;
        if (end - start < fence.length()) return false;
        while (end < line.length() && (line.charAt(end) == ' ' || line.charAt(end) == '\t')) end++;
        return end == line.length();
    }
    private static int headingLevel(String line) {
        int spaces = 0; while (spaces < line.length() && spaces < 4 && line.charAt(spaces) == ' ') spaces++;
        if (spaces > 3) return 0;
        int count = 0; while (spaces + count < line.length() && line.charAt(spaces + count) == '#') count++;
        return count > 0 && count <= 6 && spaces + count < line.length()
            && Character.isWhitespace(line.charAt(spaces + count)) ? count : 0;
    }
    private static boolean isRule(String line) {
        char marker = 0;
        int count = 0;
        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == ' ' || current == '\t') continue;
            if (current != '-' && current != '*' && current != '_') return false;
            if (marker == 0) marker = current;
            else if (marker != current) return false;
            count++;
        }
        return count >= 3;
    }
    private static boolean isQuote(String line) { return line.trim().startsWith(">"); }
    private static boolean hasHardBreak(String line) {
        int end = line.length();
        while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) end--;
        return line.length() - end >= 2;
    }
    private static boolean isList(String line) {
        return LIST_PATTERN.matcher(line).matches();
    }
    private static ListItem listItem(String line) {
        int indent = 0; while (indent < line.length() && line.charAt(indent) == ' ') indent++;
        String suffix = line.substring(indent);
        java.util.regex.Matcher marker = LIST_MARKER_PATTERN.matcher(suffix);
        boolean hasMarker = marker.find();
        String mark = hasMarker ? marker.group(1) : "•";
        String content = hasMarker ? suffix.substring(marker.end()) : suffix;
        boolean task = TASK_PATTERN.matcher(content).matches();
        boolean checked = task && content.charAt(1) != ' ';
        if (task) content = content.substring(4);
        return new ListItem(indent, mark, content, task, checked);
    }
    private static boolean isTableRule(String line) {
        List<String> cells = cells(line);
        if (cells.isEmpty()) return false;
        for (String cell : cells) if (!TABLE_CELL_RULE.matcher(cell.trim()).matches()) return false;
        return true;
    }
    private static List<String> cells(String line) {
        String value = line.trim();
        if (value.startsWith("|")) value = value.substring(1);
        if (value.endsWith("|")) value = value.substring(0, value.length() - 1);
        List<String> cells = new ArrayList<String>();
        StringBuilder cell = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (escaped) {
                if (current == '|' || current == '\\') cell.append(current);
                else cell.append('\\').append(current);
                escaped = false;
            }
            else if (current == '\\') escaped = true;
            else if (current == '|') { cells.add(cell.toString().trim()); cell.setLength(0); }
            else cell.append(current);
        }
        if (escaped) cell.append('\\');
        cells.add(cell.toString().trim());
        return cells;
    }
}
