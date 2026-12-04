package com.lzt841.gdxui.markdown;

import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;

class MarkdownDocumentTest {
    @Test void unchangedBlocksHaveIdenticalKeysAfterInsertion() {
        MarkdownDocument before = MarkdownDocument.parse("# Title\n\nBody 中文 👩🏽‍💻\n\n```java\nint n = 1;\n```", null);
        MarkdownDocument after = MarkdownDocument.parse("New paragraph\n\n# Title\n\nBody 中文 👩🏽‍💻\n\n```java\nint n = 1;\n```", null);
        assertEquals(before.keys, after.keys.subList(1, after.keys.size()));
        assertNotNull(before.blocks.get(1).spans);
        assertTrue(before.parseNanos >= 0);
    }

    @Test void identitiesIncludeInlineTargetsAndCombinedStyles() {
        MarkdownParser.Block block = paragraph("same label");
        block.spans = Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, "same label", "/one"));
        String original = MarkdownDocument.key(block);
        block.spans = Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, "same label", "/two"));
        assertNotEquals(original, MarkdownDocument.key(block));
        block.spans = Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.LINK, "same label", "/one", true, true, true));
        assertNotEquals(original, MarkdownDocument.key(block));
    }

    @Test void identitiesIncludeTableAlignmentAndTaskState() {
        MarkdownParser.Block table = new MarkdownParser.Block(MarkdownParser.Kind.TABLE, 0, "", null,
            Collections.singletonList(Arrays.asList("a", "b")), null);
        table.alignments = Arrays.asList(-1, 1);
        String first = MarkdownDocument.key(table);
        table.alignments = Arrays.asList(1, -1);
        assertNotEquals(first, MarkdownDocument.key(table));
        MarkdownDocument unchecked = MarkdownDocument.parse("- [ ] task", null);
        MarkdownDocument checked = MarkdownDocument.parse("- [x] task", null);
        assertNotEquals(unchecked.keys, checked.keys);
    }

    @Test void literalDelimitersCannotCollideAndCollectionsAreReadOnly() {
        assertNotEquals(MarkdownDocument.key(paragraph("a:1;b")), MarkdownDocument.key(paragraph("a:1;")));
        MarkdownDocument document = MarkdownDocument.parse("body", null);
        assertThrows(UnsupportedOperationException.class, document.blocks::clear);
        assertThrows(UnsupportedOperationException.class, document.keys::clear);
    }

    @Test void capturesBackendForBlockAndInlineParsing() {
        MarkdownParser.Backend backend = new MarkdownParser.Backend() {
            @Override public java.util.List<MarkdownParser.Block> parse(String source) { return Collections.singletonList(paragraph(source)); }
            @Override public java.util.List<MarkdownParser.Span> inline(String source) {
                return Collections.singletonList(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "prepared:" + source, null));
            }
        };
        MarkdownDocument result = MarkdownDocument.parse("body", backend);
        assertEquals("prepared:body", result.blocks.get(0).spans.get(0).text);
    }

    @Test void snapshotDoesNotMutateOrRetainBackendOwnedLists() {
        MarkdownParser.Block input = paragraph("original");
        java.util.List<MarkdownParser.Span> spans = new java.util.ArrayList<MarkdownParser.Span>();
        spans.add(new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, "original", null)); input.spans = spans;
        MarkdownParser.Backend backend = new MarkdownParser.Backend() {
            @Override public java.util.List<MarkdownParser.Block> parse(String source) { return Collections.singletonList(input); }
            @Override public java.util.List<MarkdownParser.Span> inline(String source) { return MarkdownParser.inlinePortable(source); }
        };
        MarkdownDocument document = MarkdownDocument.parse("original", backend);
        assertNotSame(input, document.blocks.get(0));
        assertNotSame(spans, document.blocks.get(0).spans);
        spans.clear();
        assertEquals("original", document.blocks.get(0).spans.get(0).text);
        assertThrows(UnsupportedOperationException.class, () -> document.blocks.get(0).spans.clear());
        input.spans = null;
        MarkdownDocument.parse("original", backend);
        assertNull(input.spans, "Inline preparation must not write into the parser's reusable model");
    }

    private static MarkdownParser.Block paragraph(String text) {
        return new MarkdownParser.Block(MarkdownParser.Kind.PARAGRAPH, 0, text, null, null, null);
    }
}
