package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.lzt841.gdxui.UiFontProvider.Face;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiFreeTypeStarterTest {
    @Test void latinStartersRetainEveryDefaultAndUiSymbolOnceInOriginalOrder() {
        String original = FreeTypeFontGenerator.DEFAULT_CHARS
            + " ?!.,:;+-*/=()[]{}<>_#%&@'\"\\|~^$€£¥…—–•×÷←↑→↓✓●○□≤≥∞";
        Set<Character> expected = new LinkedHashSet<Character>();
        for (int i = 0; i < original.length(); i++) expected.add(original.charAt(i));
        StringBuilder ordered = new StringBuilder();
        for (char character : expected) ordered.append(character);

        for (Face face : new Face[] {Face.REGULAR, Face.MEDIUM}) {
            String actual = FreeTypeUiFontProvider.starterCharacters(face);
            assertEquals(ordered.toString(), actual, face.toString());
            assertTrue(actual.length() < original.length(), "The duplicate work must actually be removed");
        }
        Set<Character> ascii = new LinkedHashSet<Character>();
        for (int i = 0; i < FreeTypeFontGenerator.DEFAULT_CHARS.length(); i++)
            ascii.add(FreeTypeFontGenerator.DEFAULT_CHARS.charAt(i));
        StringBuilder asciiOrder = new StringBuilder();
        for (char character : ascii) asciiOrder.append(character);
        assertEquals(asciiOrder.toString(), FreeTypeUiFontProvider.starterCharacters(Face.MONO));
        assertTrue(FreeTypeUiFontProvider.starterCharacters(Face.MONO).length() < FreeTypeUiFontProvider.starterCharacters(Face.MEDIUM).length());
    }

    @Test void cjkStarterRemainsMinimalAndDoesNotEagerlyGenerateLatinOrChinese() {
        assertEquals("?", FreeTypeUiFontProvider.starterCharacters(Face.CJK));
        assertNotSame(FreeTypeUiFontProvider.starterCharacters(Face.MONO),
            FreeTypeUiFontProvider.starterCharacters(Face.MEDIUM), "Monospace uses an independently bounded starter set");
    }
}
