package com.lzt841.gdxui.widget;

import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiTextAreaIncrementalLayoutTest {
    @Test void changingOneOfTwoThousandLinesOnlyMeasuresTheChangedLine() throws Exception {
        UiTextArea area = new UiTextArea(NoGlUiContext.create()).lineNumbers(true).text(document()); area.setSize(400, 200);
        List<?> before = new ArrayList<Object>(lines(area)); long count = area.getTextLineMeasurementCount();
        int start = area.model().lineStartAt(1000); area.model().setCaret(start + 3, false); area.model().insert("!");
        List<?> after = lines(area);
        assertEquals(count + 1, area.getTextLineMeasurementCount());
        assertSame(before.get(1), after.get(1));
        assertSame(field(before.get(1001), "advances"), field(after.get(1001), "advances"));
        assertEquals((int)field(before.get(1001), "start") + 1, field(after.get(1001), "start"));
        assertEquals(field(before.get(1001), "text"), field(after.get(1001), "text"));
        int suffixStart = (Integer)field(after.get(1001), "start");
        Method xAt = after.get(1001).getClass().getDeclaredMethod("xAt", int.class); xAt.setAccessible(true);
        assertEquals(0f, ((Float)xAt.invoke(after.get(1001), suffixStart)).floatValue(), .001f);
    }
    @Test void insertingNewlinesRemapsSuffixLineNumbersAndUndoRestoresMeasurements() throws Exception {
        UiTextArea area = new UiTextArea(NoGlUiContext.create()).lineNumbers(true).text("alpha\nbeta\ngamma"); area.setSize(400, 200);
        List<?> original = new ArrayList<Object>(lines(area));
        area.model().setCaret(6, false); area.model().insert("new\n"); List<?> changed = lines(area);
        assertEquals(4, changed.size()); assertEquals("3", field(changed.get(2), "numberText"));
        assertSame(field(original.get(1), "advances"), field(changed.get(2), "advances"));
        area.model().undo(); List<?> undone = lines(area);
        assertEquals(3, undone.size()); assertEquals("2", field(undone.get(1), "numberText"));
        assertEquals(6, field(undone.get(1), "start"));
        assertSame(field(original.get(1), "advances"), field(undone.get(1), "advances"));
    }
    @Test void wrappedEditsOnlyMeasureTheChangedParagraphAndMatchFullReflow() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiTextArea area = new UiTextArea(ui).wrap(true).lineNumbers(true).text(document()); area.setSize(160, 200);
        List<?> before = new ArrayList<Object>(lines(area));
        Object suffix = firstLogicalRow(before, 1001);
        long count = area.getTextLineMeasurementCount();
        area.model().setCaret(area.model().lineStartAt(1000) + 3, false); area.model().insert("!");
        List<?> after = lines(area);
        int changedRows = 0;
        for (Object row : after) if ((Integer)field(row, "logicalLine") == 1000) changedRows++;
        assertTrue(changedRows > 1, "The edited paragraph must actually be wrapped");
        assertEquals(count + changedRows, area.getTextLineMeasurementCount(), "Unchanged wrapped paragraphs must retain their measurements");
        assertSame(before.get(0), after.get(0));
        Object movedSuffix = firstLogicalRow(after, 1001);
        assertSame(field(suffix, "advances"), field(movedSuffix, "advances"));
        assertEquals((int)field(suffix, "start") + 1, field(movedSuffix, "start"));
        assertGeometryMatchesFresh(ui, area);
    }
    @Test void wrappedNewlineInsertionDeletionAndUndoRetainWholeUnchangedParagraphs() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiTextArea area = new UiTextArea(ui).wrap(true).lineNumbers(true)
            .text("alpha beta gamma\ndelta epsilon zeta\neta theta iota\n"); area.setSize(125, 200);
        List<?> original = new ArrayList<Object>(lines(area));
        Object second = firstLogicalRow(original, 1), third = firstLogicalRow(original, 2);
        area.model().setCaret(area.model().lineStartAt(1), false); area.model().insert("\nnew wrapped paragraph\n");
        List<?> inserted = lines(area);
        assertSame(field(second, "advances"), field(firstLogicalRow(inserted, 3), "advances"));
        assertEquals("4", field(firstLogicalRow(inserted, 3), "numberText"));
        assertGeometryMatchesFresh(ui, area);
        area.model().undo(); List<?> undone = lines(area);
        assertSame(field(second, "advances"), field(firstLogicalRow(undone, 1), "advances"));
        assertGeometryMatchesFresh(ui, area);
        area.model().setCaret(area.model().lineEndAt(0), false); area.model().deleteForward(false);
        List<?> merged = lines(area);
        assertSame(field(third, "advances"), field(firstLogicalRow(merged, 1), "advances"));
        assertGeometryMatchesFresh(ui, area);
        area.model().undo(); lines(area); assertGeometryMatchesFresh(ui, area);
    }
    @Test void lineNumberDigitGrowthReflowsAllWrappedParagraphs() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiTextArea area = new UiTextArea(ui).wrap(true).lineNumbers(true)
            .text("alpha beta\nalpha beta\nalpha beta\nalpha beta\nalpha beta\nalpha beta\nalpha beta\nalpha beta\nalpha beta");
        area.setSize(100, 200); lines(area);
        long count = area.getTextLineMeasurementCount();
        area.model().setCaret(area.getText().length(), false); area.model().insert("\n");
        List<?> changed = lines(area);
        assertEquals(count + changed.size(), area.getTextLineMeasurementCount(), "An extra line-number digit changes every paragraph's wrap width");
        assertGeometryMatchesFresh(ui, area);
        area.setWidth(180); lines(area); assertGeometryMatchesFresh(ui, area);
        ui.fonts().setScaleMultiplier(1.6f); lines(area); assertGeometryMatchesFresh(ui, area);
    }
    @Test void incrementalWrappingMatchesFullReflowAcrossUnicodeAndSeparatorEdits() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiTextArea area = new UiTextArea(ui).wrap(true).lineNumbers(true)
            .text("alpha beta gamma\na\u0301 x 👨‍💻 tail\n\nlast wrapped paragraph\n"); area.setSize(125, 200);
        java.util.Random random = new java.util.Random(841);
        String[] insertions = {"!", "\n", "\n\n", "a\u0301", "👨‍💻", " xyz ", ""};
        for (int step = 0; step < 60; step++) {
            int length = area.getText().length();
            int start = random.nextInt(length + 1), end = Math.min(length, start + random.nextInt(5));
            area.model().setSelection(start, end); area.model().insert(insertions[step % insertions.length]);
            lines(area); assertGeometryMatchesFresh(ui, area);
            if (step % 7 == 0) { area.model().undo(); lines(area); assertGeometryMatchesFresh(ui, area); }
            if (step % 11 == 0) { area.setWidth(step % 22 == 0 ? 90 : 125); assertGeometryMatchesFresh(ui, area); }
        }
    }
    @Test void typographyChangesRefreshAllMeasurementsAndWrappingStillReflows() throws Exception {
        UiContext ui = NoGlUiContext.create(); UiTextArea area = new UiTextArea(ui).text("alpha beta gamma\ndelta epsilon"); area.setSize(400, 200);
        lines(area); long count = area.getTextLineMeasurementCount();
        ui.fonts().setScaleMultiplier(1.6f); lines(area);
        assertEquals(count + 2, area.getTextLineMeasurementCount());
        area.wrap(true); area.setSize(90, 200); int narrow = lines(area).size();
        area.setSize(400, 200); assertTrue(lines(area).size() < narrow);
        area.wrap(false); area.lineNumbers(true); List<?> numbered = lines(area);
        assertEquals(2, numbered.size()); assertTrue((Float)field(numbered.get(1), "numberAdvance") > 0);
    }

    @Test void heightOnlyResizeReusesWrappedGeometryButWidthAndFontChangesReflow() throws Exception {
        UiContext ui = NoGlUiContext.create();
        UiTextArea area = new UiTextArea(ui).wrap(true).text("alpha beta gamma delta epsilon\nsecond wrapped paragraph");
        area.setSize(120, 200);
        List<?> before = new ArrayList<Object>(lines(area));
        long count = area.getTextLineMeasurementCount();
        area.setHeight(90); area.setHeight(260);
        List<?> after = lines(area);
        assertEquals(count, area.getTextLineMeasurementCount(), "Changing only the viewport height must not remeasure text");
        assertEquals(before.size(), after.size());
        for (int i = 0; i < before.size(); i++) assertSame(before.get(i), after.get(i));
        area.setWidth(90); lines(area);
        assertTrue(area.getTextLineMeasurementCount() > count, "A width change still reflows wrapped lines");
        count = area.getTextLineMeasurementCount(); ui.fonts().setScaleMultiplier(1.6f); area.setHeight(300); lines(area);
        assertTrue(area.getTextLineMeasurementCount() > count, "Changed font metrics still invalidate wrapped geometry");
    }

    @Test void selectionsUseHalfOpenSoftWrapBoundariesInBothDirections() throws Exception {
        UiTextArea area = new UiTextArea(NoGlUiContext.create()).wrap(true).text("abcdefghijklmno");
        area.setSize(70, 200);
        List<?> visual = lines(area); assertTrue(visual.size() > 2);
        int boundary = (Integer)field(visual.get(1), "start");
        area.model().setSelection(0, boundary); assertEquals(java.util.Arrays.asList(0), selectedRows(area));
        area.model().setSelection(boundary, 0); assertEquals(java.util.Arrays.asList(0), selectedRows(area));
        area.model().setSelection(boundary, area.getText().length());
        assertEquals(java.util.Arrays.asList(1, 2), selectedRows(area));
        area.model().setSelection(area.getText().length(), boundary);
        assertEquals(java.util.Arrays.asList(1, 2), selectedRows(area));
        area.model().setSelection(boundary - 1, boundary + 1);
        assertEquals(java.util.Arrays.asList(0, 1), selectedRows(area));
    }

    @Test void selectedSeparatorsKeepEmptyLineMarkersWithoutHighlightingTheFollowingRow() throws Exception {
        UiTextArea area = new UiTextArea(NoGlUiContext.create()).text("alpha\n\nbeta\n");
        area.model().setSelection(0, 6); assertEquals(java.util.Arrays.asList(0), selectedRows(area));
        area.model().setSelection(5, 7); assertEquals(java.util.Arrays.asList(0, 1), selectedRows(area));
        area.model().setSelection(7, 5); assertEquals(java.util.Arrays.asList(0, 1), selectedRows(area));
        area.model().setSelection(11, 12); assertEquals(java.util.Arrays.asList(2), selectedRows(area));
        area.selectAll(); assertEquals(java.util.Arrays.asList(0, 1, 2), selectedRows(area));
        area.model().setSelection(6, 6); assertTrue(selectedRows(area).isEmpty());
    }

    private static List<Integer> selectedRows(UiTextArea area) throws Exception {
        List<Integer> result = new ArrayList<Integer>(); List<?> visual = lines(area);
        for (int i = 0; i < visual.size(); i++) {
            int start = (Integer)field(visual.get(i), "start"), end = (Integer)field(visual.get(i), "end");
            boolean newline = end < area.getText().length() && area.getText().charAt(end) == '\n';
            if (UiTextArea.selectionOverlapsVisualLine(area.model().getSelectionStart(), area.model().getSelectionEnd(), start, end, newline)) result.add(i);
        }
        return result;
    }
    private static Object firstLogicalRow(List<?> rows, int logicalLine) throws Exception {
        for (Object row : rows) if ((Integer)field(row, "logicalLine") == logicalLine) return row;
        throw new AssertionError("Missing logical line " + logicalLine);
    }
    private static void assertGeometryMatchesFresh(UiContext ui, UiTextArea area) throws Exception {
        UiTextArea fresh = new UiTextArea(ui).wrap(area.isWrapped()).lineNumbers(area.hasLineNumbers());
        fresh.setSize(area.getWidth(), area.getHeight()); fresh.text(area.getText());
        List<?> expected = lines(fresh), actual = lines(area);
        assertEquals(expected.size(), actual.size(), "Visual row count");
        for (int i = 0; i < expected.size(); i++) {
            Object left = expected.get(i), right = actual.get(i);
            for (String property : new String[] {"start", "end", "logicalLine", "text", "numberText"})
                assertEquals(field(left, property), field(right, property), property + " at visual row " + i);
            assertEquals((Float)field(left, "numberAdvance"), (Float)field(right, "numberAdvance"), .0001f);
            assertArrayEquals((int[])field(left, "indices"), (int[])field(right, "indices"));
            assertArrayEquals((float[])field(left, "advances"), (float[])field(right, "advances"), .0001f);
        }
    }
    private static List<?> lines(UiTextArea area) throws Exception { Method method = UiTextArea.class.getDeclaredMethod("visualLines"); method.setAccessible(true); return (List<?>)method.invoke(area); }
    private static Object field(Object value, String name) throws Exception { Field field = value.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(value); }
    private static String document() { StringBuilder out = new StringBuilder(); for (int i = 0; i < 2000; i++) { if (i > 0) out.append('\n'); out.append("Line ").append(i).append(" content"); } return out.toString(); }
}
