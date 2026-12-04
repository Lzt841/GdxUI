package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;
import com.lzt841.gdxui.UiFileSystemAdapter;

import static org.junit.jupiter.api.Assertions.*;

class UiPickerBoundaryTest {
    @Test void fileGridKeyboardNavigationUsesTheVisibleColumnsAndClampsIncompleteRows() {
        assertEquals(4, UiFilePicker.arrowSelection(1, 8, 3, com.badlogic.gdx.Input.Keys.DOWN));
        assertEquals(1, UiFilePicker.arrowSelection(4, 8, 3, com.badlogic.gdx.Input.Keys.UP));
        assertEquals(3, UiFilePicker.arrowSelection(4, 8, 3, com.badlogic.gdx.Input.Keys.LEFT));
        assertEquals(5, UiFilePicker.arrowSelection(4, 8, 3, com.badlogic.gdx.Input.Keys.RIGHT));
        assertEquals(7, UiFilePicker.arrowSelection(5, 8, 3, com.badlogic.gdx.Input.Keys.DOWN));
        assertEquals(0, UiFilePicker.arrowSelection(0, 8, 3, com.badlogic.gdx.Input.Keys.UP));
        assertEquals(7, UiFilePicker.arrowSelection(-1, 8, 3, com.badlogic.gdx.Input.Keys.UP));
        assertEquals(0, UiFilePicker.arrowSelection(-1, 8, 3, com.badlogic.gdx.Input.Keys.DOWN));
        assertEquals(-1, UiFilePicker.arrowSelection(-1, 0, 3, com.badlogic.gdx.Input.Keys.DOWN));
        assertEquals(2, UiFilePicker.arrowSelection(1, 8, 1, com.badlogic.gdx.Input.Keys.DOWN));
    }
    @Test void onlyDateDayTapsCommitWithoutUsingTheDoneButton() {
        assertTrue(UiDateTimePicker.shouldConfirmSelection(UiDateTimePicker.Mode.DATE));
        assertFalse(UiDateTimePicker.shouldConfirmSelection(UiDateTimePicker.Mode.MONTH));
        assertFalse(UiDateTimePicker.shouldConfirmSelection(UiDateTimePicker.Mode.YEAR));
        assertFalse(UiDateTimePicker.shouldConfirmSelection(UiDateTimePicker.Mode.DATE_TIME));
    }

    @Test void calendarHitTestingRejectsMarginsAndMapsExactRenderedCellCenters() {
        for (int cell = 0; cell < 42; cell++) {
            float x = 16 + cell % 7 * 44 + 22;
            float y = 504 - 92 - (cell / 7 + 1) * 44 + 22;
            assertEquals(cell, UiDateTimePicker.calendarCellAt(x, y, 340, 504));
        }
        assertEquals(-1, UiDateTimePicker.calendarCellAt(15.99f, 390, 340, 504));
        assertEquals(-1, UiDateTimePicker.calendarCellAt(324, 390, 340, 504));
        assertEquals(-1, UiDateTimePicker.calendarCellAt(38, 412, 340, 504));
        assertEquals(-1, UiDateTimePicker.calendarCellAt(38, 148, 340, 504));
    }

    @Test void adjacentMonthCalendarCellsRetainTimeAndRespectSupportedYearLimits() {
        UiDateTime february = new UiDateTime(2024, 2, 1, 23, 17);
        assertEquals(new UiDateTime(2024, 1, 29, 23, 17), UiDateTimePicker.calendarDateAtCell(february, 0));
        assertEquals(new UiDateTime(2024, 2, 29, 23, 17), UiDateTimePicker.calendarDateAtCell(february, 31));
        assertEquals(new UiDateTime(2024, 3, 10, 23, 17), UiDateTimePicker.calendarDateAtCell(february, 41));
        UiDateTime lastMonth = new UiDateTime(9999, 12, 1, 0, 0);
        int lastCell = UiDateTime.weekdayMonday0(9999, 12, 1) + 30;
        assertEquals(new UiDateTime(9999, 12, 31, 0, 0), UiDateTimePicker.calendarDateAtCell(lastMonth, lastCell));
        assertNull(UiDateTimePicker.calendarDateAtCell(lastMonth, lastCell + 1));
        assertThrows(IllegalArgumentException.class, () -> UiDateTimePicker.calendarDateAtCell(february, -1));
        assertThrows(IllegalArgumentException.class, () -> UiDateTimePicker.calendarDateAtCell(february, 42));
    }

    @Test void calendarSupportsSundayFirstLocalesWithoutChangingTheMondayDefault() {
        UiDateTime january = new UiDateTime(2024, 1, 1, 8, 15); // Monday.
        assertEquals(new UiDateTime(2023, 12, 31, 8, 15), UiDateTimePicker.calendarDateAtCell(january, 0, 6));
        assertEquals(new UiDateTime(2024, 1, 1, 8, 15), UiDateTimePicker.calendarDateAtCell(january, 1, 6));
        assertEquals(new UiDateTime(2024, 1, 1, 8, 15), UiDateTimePicker.calendarDateAtCell(january, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> UiDateTimePicker.calendarDateAtCell(january, 0, 7));
    }

    @Test void savingUsesASingleNameAndDoesNotTurnCurrentFolderIntoFilesystemRoot() {
        assertEquals("report.md", UiFilePicker.joinPath("", "report.md"));
        assertEquals("/docs/report.md", UiFilePicker.joinPath("/docs", "report.md"));
        assertEquals("/docs/report.md", UiFilePicker.joinPath("/docs/", "report.md"));
        assertEquals("C:\\docs\\report.md", UiFilePicker.joinPath("C:\\docs\\", "report.md"));
        for (String invalid : new String[] {"", " ", ".", "..", "../secret", "folder/name", "folder\\name", "a\nname", "\0name"}) {
            assertFalse(UiFilePicker.isValidFileName(invalid), invalid);
            assertThrows(IllegalArgumentException.class, () -> UiFilePicker.joinPath("docs", invalid));
        }
        assertTrue(UiFilePicker.isValidFileName("季度报告 2026.md"));
        assertFalse(UiFilePicker.isValidFileName(null));
    }

    @Test void fileFiltersRetainDirectoriesAndApplyCaseInsensitiveExtensions() {
        String[] extensions = {"png", "jpg"};
        assertTrue(UiFilePicker.isVisibleEntry(new UiFileSystemAdapter.Entry("Assets", "/Assets", UiFileSystemAdapter.Kind.DIRECTORY), extensions, false));
        assertTrue(UiFilePicker.isVisibleEntry(new UiFileSystemAdapter.Entry("PHOTO.JPG", "/PHOTO.JPG", UiFileSystemAdapter.Kind.FILE), extensions, false));
        assertFalse(UiFilePicker.isVisibleEntry(new UiFileSystemAdapter.Entry("notes.txt", "/notes.txt", UiFileSystemAdapter.Kind.FILE), extensions, false));
        assertFalse(UiFilePicker.isVisibleEntry(new UiFileSystemAdapter.Entry(".secret.png", "/.secret.png", UiFileSystemAdapter.Kind.FILE), extensions, false));
        assertTrue(UiFilePicker.isVisibleEntry(new UiFileSystemAdapter.Entry(".secret.png", "/.secret.png", UiFileSystemAdapter.Kind.FILE), extensions, true));
    }

    @Test void singleSaveExtensionIsAppliedAndUnsupportedExtensionsAreRejected() {
        assertEquals("report.png", UiFilePicker.applyDefaultExtension("report", new String[] {"png"}));
        assertEquals("report.PNG", UiFilePicker.applyDefaultExtension("report.PNG", new String[] {"png"}));
        assertNull(UiFilePicker.applyDefaultExtension("report.txt", new String[] {"png"}));
        assertEquals("report", UiFilePicker.applyDefaultExtension("report", new String[] {"png", "jpg"}));
        assertEquals("report", UiFilePicker.applyDefaultExtension("report", new String[0]));
    }

    @Test void timeStepPreservesModeAndClampsToConfiguredRange() {
        UiDateTime value = new UiDateTime(2026, 12, 2, 23, 58);
        assertEquals(new UiDateTime(2026, 12, 3, 0, 3),
            UiDateTimePicker.stepTime(value, UiDateTimePicker.Mode.DATE_TIME, 5, null, null));
        assertEquals(new UiDateTime(2026, 12, 2, 0, 3),
            UiDateTimePicker.stepTime(value, UiDateTimePicker.Mode.TIME, 5, null, null));
        UiDateTime min = new UiDateTime(2026, 12, 2, 23, 55);
        UiDateTime max = new UiDateTime(2026, 12, 3, 0, 2);
        assertEquals(min, UiDateTimePicker.stepTime(value, UiDateTimePicker.Mode.DATE_TIME, -10, min, max));
        assertEquals(max, UiDateTimePicker.stepTime(value, UiDateTimePicker.Mode.DATE_TIME, 10, min, max));
        assertThrows(IllegalArgumentException.class, () ->
            UiDateTimePicker.stepTime(value, UiDateTimePicker.Mode.DATE_TIME, 1, max, min));
    }

}
