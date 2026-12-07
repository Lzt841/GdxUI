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
    private static List<?> lines(UiTextArea area) throws Exception { Method method = UiTextArea.class.getDeclaredMethod("visualLines"); method.setAccessible(true); return (List<?>)method.invoke(area); }
    private static Object field(Object value, String name) throws Exception { Field field = value.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(value); }
    private static String document() { StringBuilder out = new StringBuilder(); for (int i = 0; i < 2000; i++) { if (i > 0) out.append('\n'); out.append("Line ").append(i).append(" content"); } return out.toString(); }
}
