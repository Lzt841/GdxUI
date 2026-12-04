package com.lzt841.gdxui.markdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownSelectionTextTest {
    @Test void renderedTextOmitsMarkupAndLinkTargetsAndKeepsUnicode() {
        MarkdownSelectionText result = parsed("# 标题 👩🏽‍💻\n\nHello **bold** [链接](https://example.test) ![图片说明](image.png) e\u0301");
        assertEquals("标题 👩🏽‍💻\n\nHello bold 链接 图片说明 e\u0301", result.text);
        assertEquals(2, result.blocks.size());
        assertBlock(result, 0, "标题 👩🏽‍💻");
        assertBlock(result, 1, "Hello bold 链接 图片说明 e\u0301");
        assertEquals(result.blocks.get(1).start, result.blocks.get(1).flowStarts[0]);
    }

    @Test void preparedSpansOverrideRawTextAndPreserveCombinedStylesOnlyAsText() {
        MarkdownParser.Block block = block(MarkdownParser.Kind.PARAGRAPH, "unrendered **raw**", null, null);
        block.spans = Arrays.asList(
            new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "combined", null, true, true, true),
            new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, " target", "/not-copied", true, false, false),
            new MarkdownParser.Span(MarkdownParser.InlineKind.IMAGE, " image alt", "/also-not-copied"));
        MarkdownSelectionText result = MarkdownSelectionText.create(Collections.singletonList(block));
        assertEquals("combined target image alt", result.text);
        assertArrayEquals(new int[] {0}, result.blocks.get(0).flowStarts);
    }

    @Test void orderedAndTaskListMarkersHaveBodyOffsetsAfterTheirPrefixes() {
        MarkdownParser.ListItem ordered = new MarkdownParser.ListItem(0, "12.", "**十二**", false, false);
        MarkdownParser.ListItem unchecked = new MarkdownParser.ListItem(1, "-", "check", true, false);
        MarkdownParser.ListItem checked = new MarkdownParser.ListItem(1, "-", "ignored", true, true);
        checked.spans = Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "完成 👩🏽‍💻", null));
        MarkdownSelectionText result = MarkdownSelectionText.create(Collections.singletonList(
            block(MarkdownParser.Kind.LIST, "", Arrays.asList(ordered, unchecked, checked), null)));
        assertEquals("12. 十二\n[ ] check\n[x] 完成 👩🏽‍💻", result.text);
        int[] starts = result.blocks.get(0).flowStarts;
        assertEquals("十二", result.text.substring(starts[0], result.text.indexOf('\n')));
        assertEquals("check", result.text.substring(starts[1], result.text.indexOf('\n', starts[1])));
        assertEquals("完成 👩🏽‍💻", result.text.substring(starts[2]));
    }

    @Test void tableUsesRowMajorTabAndNewlineProjectionIncludingMissingCells() {
        MarkdownParser.Block table = block(MarkdownParser.Kind.TABLE, "", null,
            Arrays.asList(Arrays.asList("**组件**", "State", "Count"), Arrays.asList("链接", "**原值**")));
        table.cellSpans = Arrays.asList(
            Arrays.asList(null, Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "Prepared", null))),
            Arrays.asList(Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, "图表", "/charts"))));
        MarkdownSelectionText result = MarkdownSelectionText.create(Collections.singletonList(table));
        assertEquals("组件\tPrepared\tCount\n图表\t原值\t", result.text);
        int[] starts = result.blocks.get(0).flowStarts;
        assertEquals(6, starts.length);
        assertEquals("组件", cellAt(result.text, starts[0]));
        assertEquals("Prepared", cellAt(result.text, starts[1]));
        assertEquals("Count", cellAt(result.text, starts[2]));
        assertEquals("图表", cellAt(result.text, starts[3]));
        assertEquals("原值", cellAt(result.text, starts[4]));
        assertEquals(result.text.length(), starts[5]);
    }

    @Test void codeKeepsLiteralMarkdownWhitespaceAndNewlines() {
        MarkdownParser.Block code = block(MarkdownParser.Kind.CODE, "  **literal**\n\t`code`\n", null, null);
        code.spans = Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "must not replace code", null));
        MarkdownSelectionText result = MarkdownSelectionText.create(Collections.singletonList(code));
        assertEquals(code.text, result.text);
        assertBlock(result, 0, code.text);
        assertArrayEquals(new int[] {0}, result.blocks.get(0).flowStarts);
    }

    @Test void emptyInputAndRulesKeepBlockIndexCorrespondence() {
        assertEquals("", MarkdownSelectionText.create(null).text);
        assertTrue(MarkdownSelectionText.create(Collections.<MarkdownParser.Block>emptyList()).blocks.isEmpty());
        MarkdownSelectionText result = MarkdownSelectionText.create(Arrays.asList(
            block(MarkdownParser.Kind.HEADING, "A", null, null),
            block(MarkdownParser.Kind.RULE, "not rendered", null, null),
            block(MarkdownParser.Kind.QUOTE, "B", null, null)));
        assertEquals("A\n\n\n\nB", result.text);
        assertBlock(result, 1, "");
        assertArrayEquals(new int[0], result.blocks.get(1).flowStarts);
        assertBlock(result, 2, "B");
        assertEquals(5, result.blocks.get(2).flowStarts[0]);
    }

    @Test void projectionIsIndependentOfBackendOwnedListsAndSnapshotsCollections() {
        List<MarkdownParser.Span> spans = new ArrayList<MarkdownParser.Span>();
        spans.add(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "snapshot", null));
        MarkdownParser.Block paragraph = block(MarkdownParser.Kind.PARAGRAPH, "ignored", null, null);
        paragraph.spans = spans;
        List<MarkdownParser.Block> input = new ArrayList<MarkdownParser.Block>(); input.add(paragraph);
        MarkdownSelectionText result = MarkdownSelectionText.create(input);
        spans.clear(); input.clear();
        assertEquals("snapshot", result.text);
        assertEquals(1, result.blocks.size());
        assertThrows(UnsupportedOperationException.class, result.blocks::clear);
        assertArrayEquals(new int[] {0}, result.blocks.get(0).flowStarts);
    }

    @Test void allFlowsRemainGlobalWhenAnEarlierBlockContainsSurrogatePairs() {
        MarkdownSelectionText result = parsed("😀 Heading\n\n- One\n- 二\n\n| A | B |\n|---|---|\n| 中文 | 👩🏽‍💻 |");
        assertEquals("😀 Heading\n\n- One\n- 二\n\nA\tB\n中文\t👩🏽‍💻", result.text);
        assertBlock(result, 0, "😀 Heading");
        assertBlock(result, 1, "- One\n- 二");
        assertBlock(result, 2, "A\tB\n中文\t👩🏽‍💻");
        int[] listStarts = result.blocks.get(1).flowStarts;
        assertTrue(result.text.startsWith("One", listStarts[0]));
        assertTrue(result.text.startsWith("二", listStarts[1]));
        int[] tableStarts = result.blocks.get(2).flowStarts;
        assertTrue(result.text.startsWith("中文", tableStarts[2]));
        assertTrue(result.text.startsWith("👩🏽‍💻", tableStarts[3]));
        assertEquals(result.text.length(), result.blocks.get(2).end);
    }

    @Test void emptyTablesAndRowsMatchTheRendererAtLeastOneColumnLayout() {
        MarkdownSelectionText empty = MarkdownSelectionText.create(Collections.singletonList(
            block(MarkdownParser.Kind.TABLE, "", null, Collections.<List<String>>emptyList())));
        assertEquals("", empty.text);
        assertArrayEquals(new int[0], empty.blocks.get(0).flowStarts);
        MarkdownSelectionText rows = MarkdownSelectionText.create(Collections.singletonList(
            block(MarkdownParser.Kind.TABLE, "", null,
                Arrays.asList(Collections.<String>emptyList(), Collections.<String>emptyList()))));
        assertEquals("\n", rows.text);
        assertArrayEquals(new int[] {0, 1}, rows.blocks.get(0).flowStarts);
    }

    private static MarkdownSelectionText parsed(String markdown) {
        return MarkdownSelectionText.create(MarkdownDocument.parse(markdown, null).blocks);
    }
    private static MarkdownParser.Block block(MarkdownParser.Kind kind, String text,
        List<MarkdownParser.ListItem> items, List<List<String>> rows) {
        return new MarkdownParser.Block(kind, 0, text, items, rows, null);
    }
    private static void assertBlock(MarkdownSelectionText result, int index, String expected) {
        MarkdownSelectionText.BlockText block = result.blocks.get(index);
        assertEquals(expected, result.text.substring(block.start, block.end));
        assertTrue(block.start >= 0 && block.end >= block.start && block.end <= result.text.length());
        for (int flow : block.flowStarts) assertTrue(flow >= block.start && flow <= block.end);
    }
    private static String cellAt(String text, int start) {
        int end = start;
        while (end < text.length() && text.charAt(end) != '\t' && text.charAt(end) != '\n') end++;
        return text.substring(start, end);
    }
}
