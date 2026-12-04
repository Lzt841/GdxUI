package com.lzt841.gdxui.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UiNumberFieldLayoutTest {
    @Test void compactSteppersLeaveRoomForTwoDigitTimeValues() {
        float compactLane = UiNumberField.editorTextLaneWidth(96, 44, true);
        float regularLane = UiNumberField.editorTextLaneWidth(96, 44, false);

        assertTrue(compactLane >= 20, "compact time fields must leave a readable two-digit text lane");
        assertTrue(compactLane > regularLane, "compact steppers must widen the editable text lane");
    }
}
