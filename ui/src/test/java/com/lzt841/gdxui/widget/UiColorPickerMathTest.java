package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiColorPickerMathTest {
    @Test void parsesLongAndShortHexWithoutAcceptingSignsOrInvalidDigits() {
        assertEquals(new Color(0x112233ff), UiColorPicker.parseHex(" #123 "));
        assertEquals(new Color(0x11223344), UiColorPicker.parseHex("1234"));
        assertEquals(new Color(0xaabbccff), UiColorPicker.parseHex("#AaBbCc"));
        assertEquals(new Color(0xaabbccdd), UiColorPicker.parseHex("#aabbccdd"));
        for (String invalid : new String[] {"", "#", "12", "12345", "-00000", "+fffff", "#GG0000", "#123456789"})
            assertNull(UiColorPicker.parseHex(invalid), invalid);
        assertNull(UiColorPicker.parseHex(null));
    }

    @Test void hexRoundTripPreservesAllRgbaBytes() {
        for (int rgba : new int[] {0, 0xffffffff, 0x7357e880, 0xff000001, 0x00ff00fe, 0x0000ff00}) {
            Color original = new Color(rgba);
            assertEquals(original, UiColorPicker.parseHex(UiColorPicker.toHex(original)));
        }
    }

    @Test void hsvCornersAndHueWrapMatchThePickerCoordinates() {
        assertColor(Color.RED, UiColorPicker.fromHsv(0, 1, 1, 1));
        assertColor(Color.GREEN, UiColorPicker.fromHsv(1f / 3, 1, 1, 1));
        assertColor(Color.BLUE, UiColorPicker.fromHsv(2f / 3, 1, 1, 1));
        assertColor(Color.RED, UiColorPicker.fromHsv(1, 1, 1, 1));
        assertColor(Color.WHITE, UiColorPicker.fromHsv(.65f, 0, 1, 1));
        assertColor(Color.BLACK, UiColorPicker.fromHsv(.65f, 1, 0, 1));
        Color original = new Color(.18f, .73f, .52f, .24f);
        float[] hsv = UiColorPicker.toHsv(original);
        assertColor(original, UiColorPicker.fromHsv(hsv[0], hsv[1], hsv[2], original.a));
    }

    private static void assertColor(Color expected, Color actual) {
        assertEquals(expected.r, actual.r, .00001f); assertEquals(expected.g, actual.g, .00001f);
        assertEquals(expected.b, actual.b, .00001f); assertEquals(expected.a, actual.a, .00001f);
    }
}
