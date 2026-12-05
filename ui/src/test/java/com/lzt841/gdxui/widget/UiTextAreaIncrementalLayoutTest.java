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
    private static List<?> lines(UiTextArea area) throws Exception { Method method = UiTextArea.class.getDeclaredMethod("visualLines"); method.setAccessible(true); return (List<?>)method.invoke(area); }
    private static Object field(Object value, String name) throws Exception { Field field = value.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(value); }
    private static String document() { StringBuilder out = new StringBuilder(); for (int i = 0; i < 2000; i++) { if (i > 0) out.append('\n'); out.append("Line ").append(i).append(" content"); } return out.toString(); }
}
