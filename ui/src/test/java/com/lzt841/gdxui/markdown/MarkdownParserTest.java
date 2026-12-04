package com.lzt841.gdxui.markdown;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownParserTest {
    @Test void parsesCommonBlocksAndGfmTable() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse(
            "# Title\n\n> quote\n\n- [x] done\n- next\n\n| A | B |\n| --- | :---: |\n| one | two |\n\n```java\nvar x = 1;\n```");
        assertEquals(5, blocks.size());
        assertEquals(MarkdownParser.Kind.HEADING, blocks.get(0).kind);
        assertEquals(MarkdownParser.Kind.QUOTE, blocks.get(1).kind);
        assertEquals(MarkdownParser.Kind.LIST, blocks.get(2).kind);
        assertTrue(blocks.get(2).items.get(0).checked);
        assertEquals(MarkdownParser.Kind.TABLE, blocks.get(3).kind);
        assertEquals(2, blocks.get(3).rows.get(1).size());
        assertEquals(MarkdownParser.Kind.CODE, blocks.get(4).kind);
    }

    @Test void parsesInlineLinksAndFormatting() {
        List<MarkdownParser.Span> spans = MarkdownParser.inline("**bold** [link](https://example.com) `code` ~~old~~");
        assertEquals(MarkdownParser.InlineKind.BOLD, spans.get(0).kind);
        assertEquals(MarkdownParser.InlineKind.LINK, spans.get(2).kind);
        assertEquals("https://example.com", spans.get(2).target);
        assertEquals(MarkdownParser.InlineKind.CODE, spans.get(4).kind);
        assertEquals(MarkdownParser.InlineKind.STRIKE, spans.get(6).kind);
    }

    @Test void fencedBlocksRequireMatchingMarkerAndSufficientRunLength() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse(
            "````java\n```\nkept\n`````\n\n~~~text\n```\nkept too\n~~~");
        assertEquals(2, blocks.size());
        assertEquals("java", blocks.get(0).language);
        assertEquals("```\nkept", blocks.get(0).text);
        assertEquals("```\nkept too", blocks.get(1).text);
    }

    @Test void preservesHardBreakOnFirstParagraphLine() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse("first line  \nsecond line");
        assertEquals(1, blocks.size());
        assertEquals("first line\nsecond line", blocks.get(0).text);
    }

    @Test void hardBreakAppliesAfterTheMarkedLine() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse("first\nsecond  \nthird");
        assertEquals("first second\nthird", blocks.get(0).text);
    }

    @Test void codeFencePreservesLeadingBlankLines() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse("```text\n\n\nkept\n```");
        assertEquals("\n\nkept", blocks.get(0).text);
    }

    @Test void tableEscapesOnlyConsumePipesAndBackslashes() {
        List<MarkdownParser.Block> blocks = MarkdownParser.parse(
            "| path | value |\n| --- | --- |\n| C:\\Users\\me | one\\|two |");
        assertEquals(1, blocks.size());
        assertEquals("C:\\Users\\me", blocks.get(0).rows.get(1).get(0));
        assertEquals("one|two", blocks.get(0).rows.get(1).get(1));
    }

    @Test void tableHeaderDefaultBoldStyleOnlyAppliesToUnformattedText() {
        MarkdownParser.Span plain = new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "plain", null);
        MarkdownParser.Span emphasized = new MarkdownParser.Span(MarkdownParser.InlineKind.ITALIC, "slanted", null);
        MarkdownParser.Span linked = new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, "link", "https://example.com");
        MarkdownParser.Span code = new MarkdownParser.Span(MarkdownParser.InlineKind.CODE, "code", null);
        assertTrue(MarkdownView.isPlainTableHeaderSpan(plain));
        assertFalse(MarkdownView.isPlainTableHeaderSpan(emphasized));
        assertFalse(MarkdownView.isPlainTableHeaderSpan(linked));
        assertFalse(MarkdownView.isPlainTableHeaderSpan(code));
    }
}
