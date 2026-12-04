package com.lzt841.gdxui.markdown.commonmark;

import com.lzt841.gdxui.markdown.MarkdownParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommonMarkBackendTest {
    private final CommonMarkBackend backend = new CommonMarkBackend();

    @Test void retainsNestedInlineStylesAndResolvedReferenceLinks() {
        List<MarkdownParser.Block> blocks = backend.parse(
            "[**strong and *nested* text**][reference]\n\n[reference]: https://example.com/a_(b) \"Title\"");
        assertEquals(1, blocks.size());
        assertEquals("strong and nested text", blocks.get(0).text);
        MarkdownParser.Span nested = blocks.get(0).spans.stream().filter(span -> span.text.equals("nested")).findFirst().get();
        assertTrue(nested.bold);
        assertTrue(nested.italic);
        assertEquals("https://example.com/a_(b)", nested.target);
        assertEquals(MarkdownParser.InlineKind.LINK, nested.kind);
    }

    @Test void preservesBalancedDestinationsImagesAndEscapedPunctuation() {
        List<MarkdownParser.Span> spans = backend.inline(
            "\\*literal\\* [link](https://example.com/a_(b)) ![an image](images/a.png \"title\") C:\\Users\\me");
        assertEquals("*literal* ", spans.get(0).text);
        MarkdownParser.Span link = spans.stream().filter(span -> span.kind == MarkdownParser.InlineKind.LINK).findFirst().get();
        assertEquals("https://example.com/a_(b)", link.target);
        MarkdownParser.Span image = spans.stream().filter(span -> span.kind == MarkdownParser.InlineKind.IMAGE).findFirst().get();
        assertEquals("an image", image.text);
        assertEquals("images/a.png", image.target);
        assertTrue(spans.get(spans.size() - 1).text.endsWith("C:\\Users\\me"));
    }

    @Test void nestedListsKeepOrderTaskStateAndContinuationText() {
        List<MarkdownParser.Block> blocks = backend.parse(
            "3. parent\n   continuation\n   - [x] nested done\n   - [ ] nested open\n4. sibling");
        assertEquals(1, blocks.size());
        List<MarkdownParser.ListItem> items = blocks.get(0).items;
        assertEquals(4, items.size());
        assertEquals("3.", items.get(0).marker);
        assertEquals("parent continuation", items.get(0).text);
        assertEquals(4, items.get(1).indent);
        assertTrue(items.get(1).task);
        assertTrue(items.get(1).checked);
        assertFalse(items.get(2).checked);
        assertEquals("4.", items.get(3).marker);
        assertEquals(0, items.get(3).indent);
    }

    @Test void tablesKeepAlignmentInlineMarkupAndEscapedPipes() {
        MarkdownParser.Block table = backend.parse(
            "| Left | Center | Right |\n| :--- | :---: | ---: |\n| **one** | two\\|three | `code` |").get(0);
        assertEquals(MarkdownParser.Kind.TABLE, table.kind);
        assertEquals(java.util.Arrays.asList(-1, 0, 1), table.alignments);
        assertEquals("two|three", table.rows.get(1).get(1));
        assertTrue(table.cellSpans.get(1).get(0).get(0).bold);
        assertEquals(MarkdownParser.InlineKind.CODE, table.cellSpans.get(1).get(2).get(0).kind);
    }

    @Test void hardBreaksCodeFencesEntitiesAndSetextHeadingsFollowCommonMark() {
        List<MarkdownParser.Block> blocks = backend.parse(
            "Heading\n=======\n\nfirst\\\nsecond  \nthird &amp; fourth\n\n````java\n\n```\nkept\n````");
        assertEquals(MarkdownParser.Kind.HEADING, blocks.get(0).kind);
        assertEquals("first\nsecond\nthird & fourth", blocks.get(1).text);
        assertEquals("\n```\nkept", blocks.get(2).text);
    }

    @Test void htmlRemainsLiteralAndStrikeCanContainEmphasis() {
        List<MarkdownParser.Block> blocks = backend.parse("<script>alert('x')</script>\n\n~~**retired**~~");
        assertTrue(blocks.get(0).spans.get(0).text.startsWith("<script>"));
        MarkdownParser.Span span = blocks.get(1).spans.get(0);
        assertTrue(span.bold);
        assertTrue(span.strike);
        assertEquals("retired", span.text);
    }
}
