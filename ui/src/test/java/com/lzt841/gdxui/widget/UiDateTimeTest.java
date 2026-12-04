package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiDateTimeTest {
    @Test void validatesGregorianDatesAndLeapYears() {
        assertTrue(UiDateTime.isLeapYear(2000));
        assertFalse(UiDateTime.isLeapYear(1900));
        assertEquals(29, UiDateTime.daysInMonth(2024, 2));
        assertEquals(28, UiDateTime.daysInMonth(2025, 2));
        assertThrows(IllegalArgumentException.class, () -> new UiDateTime(2025, 2, 29, 9, 0));
    }

    @Test void computesMondayBasedWeekdaysAndFormatsValue() {
        assertEquals(0, UiDateTime.weekdayMonday0(2024, 1, 1));
        assertEquals(6, UiDateTime.weekdayMonday0(2024, 1, 7));
        assertEquals("2024-02-29 09:05", new UiDateTime(2024, 2, 29, 9, 5).toString());
    }

    @Test void mapsCalendarCellsAndMovesAcrossMonthAndYearBoundaries() {
        assertEquals(0, UiDateTime.calendarDayAtCell(2024, 2, 2));
        assertEquals(1, UiDateTime.calendarDayAtCell(2024, 2, 3));
        assertEquals(29, UiDateTime.calendarDayAtCell(2024, 2, 31));
        assertEquals(0, UiDateTime.calendarDayAtCell(2024, 2, 32));

        assertEquals(new UiDateTime(2024, 3, 1, 9, 5), new UiDateTime(2024, 2, 29, 9, 5).plusDays(1));
        assertEquals(new UiDateTime(2023, 12, 31, 0, 0), new UiDateTime(2024, 1, 1, 0, 0).plusDays(-1));
        assertEquals(new UiDateTime(1, 1, 1, 0, 0), new UiDateTime(1, 1, 1, 0, 0).plusDays(-1));
        assertEquals(new UiDateTime(9999, 12, 31, 0, 0), new UiDateTime(9999, 12, 31, 0, 0).plusDays(1));
    }

    @Test void rejectsInvalidCalendarCellCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> UiDateTime.calendarDayAtCell(2024, 2, 42));
        assertThrows(IllegalArgumentException.class, () -> UiDateTime.calendarDayAtCell(0, 2, 0));
    }

    @Test void minuteAndMonthArithmeticCarryAndClampAcrossCalendarBoundaries() {
        UiDateTime late = new UiDateTime(2024, 2, 29, 23, 45);
        assertEquals(new UiDateTime(2024, 3, 1, 0, 15), late.plusMinutes(30));
        assertEquals(new UiDateTime(2024, 2, 29, 23, 15), late.plusMinutes(-30));
        assertEquals(new UiDateTime(2024, 2, 29, 23, 45), new UiDateTime(2024, 1, 31, 23, 45).plusMonths(1));
        assertEquals(new UiDateTime(1, 1, 1, 0, 0), new UiDateTime(1, 1, 1, 0, 0).plusMinutes(-1));
        assertEquals(new UiDateTime(9999, 12, 31, 23, 59), new UiDateTime(9999, 12, 31, 23, 59).plusMinutes(1));
    }

    @Test void comparesDateTimesChronologically() {
        UiDateTime before = new UiDateTime(2024, 2, 29, 23, 59);
        UiDateTime after = new UiDateTime(2024, 3, 1, 0, 0);
        assertTrue(before.isBefore(after));
        assertTrue(after.isAfter(before));
        assertEquals(0, before.compareTo(new UiDateTime(2024, 2, 29, 23, 59)));
    }

    @Test void secondPrecisionParticipatesInEqualityOrderingAndArithmetic() {
        UiDateTime base = new UiDateTime(2026, 12, 2, 23, 59, 55);
        assertEquals(new UiDateTime(2026, 12, 3, 0, 0, 55), base.plusMinutes(1));
        assertTrue(base.isBefore(base.withSecond(56)));
        assertFalse(base.equals(base.withSecond(56)));
        assertEquals("2026-12-02 23:59:55", base.toString());
        assertEquals("2026-12-02 23:59", new UiDateTime(2026, 12, 2, 23, 59).toString());
        assertThrows(IllegalArgumentException.class, () -> new UiDateTime(2026, 12, 2, 23, 59, 60));
    }
}
