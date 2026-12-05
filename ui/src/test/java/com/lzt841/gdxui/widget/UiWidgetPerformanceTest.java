package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.*;

class UiWidgetPerformanceTest {
    @Test void persistentScrollbarsDoNotKeepAnIdleApplicationRendering() {
        Graphics previous = Gdx.graphics;
        int[] requests = {0};
        try {
            Gdx.graphics = (Graphics)Proxy.newProxyInstance(Graphics.class.getClassLoader(), new Class<?>[]{Graphics.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("requestRendering")) requests[0]++;
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    if (method.getReturnType() == float.class) return 0f;
                    if (method.getReturnType() == long.class) return 0L;
                    return null;
                });
            Actor content = new Actor(); content.setSize(300, 1800);
            UiScrollPane pane = new UiScrollPane(NoGlUiContext.create(), content);
            pane.setSize(300, 400); pane.validate();
            pane.setFadeScrollBars(false); pane.setScrollbarsVisible(true);
            requests[0] = 0;
            for (int i = 0; i < 120; i++) pane.act(1f / 60);
            assertEquals(0, requests[0], "A visible persistent scrollbar has no animation to schedule");

            pane.setFadeScrollBars(true); pane.setScrollbarsVisible(true);
            pane.act(1f / 60);
            assertTrue(requests[0] > 0, "A fading scrollbar must still schedule its animation");
            for (int i = 0; i < 120; i++) pane.act(1f / 60);
            requests[0] = 0;
            pane.act(1f / 60);
            assertEquals(0, requests[0], "Fade animation must eventually settle");
        } finally { Gdx.graphics = previous; }
    }

    @Test void tabsRetainMeasurementAndReflowAfterTypographyChanges() {
        UiContext ui = NoGlUiContext.create();
        UiTabs tabs = new UiTabs(ui, "Short", "A much longer title", "Last");
        float original = tabs.getPrefWidth();
        tabs.setWidth(120);
        for (int i = 0; i < 120; i++) {
            tabs.act(1f / 60);
            assertEquals(original, tabs.getPrefWidth(), .001f);
        }
        tabs.setSelected("Last");
        assertEquals(2, tabs.getSelectedIndex());
        ui.fonts().setScaleMultiplier(1.5f);
        assertTrue(tabs.getPrefWidth() > original);
        InputEvent key = new InputEvent(); key.setType(InputEvent.Type.keyDown); key.setKeyCode(Input.Keys.HOME);
        tabs.fire(key);
        assertTrue(key.isHandled());
        assertEquals(0, tabs.getSelectedIndex());
        for (int i = 0; i < 120; i++) tabs.act(1f / 60);
        assertEquals("Short", tabs.getSelected());
    }

    @Test void timelineFindsOnlyVisibleEventsAndKeepsThePrecedingConnector() {
        UiContext ui = NoGlUiContext.create(); ui.fonts().setScaleMultiplier(.9f);
        UiTimeline timeline = new UiTimeline(ui);
        for (int i = 0; i < 10000; i++) timeline.addEvent("Entry " + i);
        timeline.setWidth(300); timeline.setHeight(timeline.getPrefHeight());
        float row = (timeline.getPrefHeight() + 18) / 10000;
        float top = timeline.getHeight() - row * 5000;
        int first = timeline.firstVisibleEvent(top);
        int last = timeline.lastVisibleEvent(top - row * 5);
        assertEquals(4999, first, "The previous connector can cross the viewport boundary");
        assertEquals(5006, last);
        assertEquals(0, timeline.firstVisibleEvent(timeline.getHeight()));
        assertEquals(10000, timeline.lastVisibleEvent(0));
        for (int i = 0; i < 120; i++) {
            assertEquals(first, timeline.firstVisibleEvent(top));
            assertEquals(last, timeline.lastVisibleEvent(top - row * 5));
        }
    }

    @Test void dateCaptionIsRetainedUntilTheValueModePrecisionOrRangeChanges() {
        UiDateTimePicker picker = new UiDateTimePicker(NoGlUiContext.create(), new UiDateTime(2026, 12, 5, 9, 7, 6));
        String original = picker.caption();
        assertEquals("2026-12-05 09:07", original);
        for (int i = 0; i < 120; i++) assertSame(original, picker.caption());
        picker.precision(UiDateTimePicker.Precision.SECOND);
        assertEquals("2026-12-05 09:07:06", picker.caption());
        picker.mode(UiDateTimePicker.Mode.TIME);
        assertEquals("09:07:06", picker.caption());
        picker.mode(UiDateTimePicker.Mode.DATE).selectionRange(new UiDateTime(2026, 12, 1, 0, 0), new UiDateTime(2026, 12, 9, 0, 0)).rangeSelection(true);
        assertEquals("2026-12-01 – 2026-12-09", picker.caption());
        picker.clearSelectionRange();
        assertEquals("2026-12-01", picker.caption());
        picker.setValue(new UiDateTime(2026, 12, 5, 0, 0));
        assertEquals("2026-12-05", picker.caption());
    }

    @Test void colorCaptionIsRetainedUntilRgbaChanges() {
        UiColorPicker picker = new UiColorPicker(NoGlUiContext.create(), new Color(.5f, .25f, 1, .75f));
        String original = picker.caption();
        assertEquals("#8040FFBF", original);
        for (int i = 0; i < 120; i++) assertSame(original, picker.caption());
        picker.setValue(new Color(0, 1, .5f, 1));
        assertEquals("#00FF80FF", picker.caption());
    }

    @Test void retainedCalendarCellsMatchDateArithmeticAndRefreshWhenDraftChanges() {
        UiDateTimePicker.CalendarGrid grid = new UiDateTimePicker.CalendarGrid();
        for (int[] month : new int[][]{{2024, 2}, {1, 1}, {9999, 12}}) {
            for (int firstDay : new int[]{0, 6}) {
                UiDateTime first = new UiDateTime(month[0], month[1], 1, 13, 7, 59);
                for (int cell = 0; cell < 42; cell++) {
                    UiDateTime actual = grid.dateAtCell(month[0], month[1], 13, 7, 59, firstDay, cell);
                    assertEquals(UiDateTimePicker.calendarDateAtCell(first, cell, firstDay), actual);
                    assertSame(actual, grid.dateAtCell(month[0], month[1], 13, 7, 59, firstDay, cell));
                }
            }
        }
        UiDateTime before = grid.dateAtCell(2026, 12, 9, 7, 6, 0, 12);
        UiDateTime after = grid.dateAtCell(2026, 12, 9, 8, 7, 0, 12);
        assertEquals(9, before.hour); assertEquals(7, before.minute); assertEquals(6, before.second);
        assertEquals(9, after.hour); assertEquals(8, after.minute); assertEquals(7, after.second);
        assertNotEquals(before, after);
    }
}
