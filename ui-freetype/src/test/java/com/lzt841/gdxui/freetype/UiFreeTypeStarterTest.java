package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.lzt841.gdxui.UiFontProvider.Face;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiFreeTypeStarterTest {
    @Test void latinStarterRetainsEveryDefaultAndUiSymbolOnceInOriginalOrder() {
        String original = FreeTypeFontGenerator.DEFAULT_CHARS
            + " ?!.,:;+-*/=()[]{}<>_#%&@'\"\\|~^$€£¥…—–•×÷←↑→↓✓●○□≤≥∞";
        Set<Character> expected = new LinkedHashSet<Character>();
        for (int i = 0; i < original.length(); i++) expected.add(original.charAt(i));
        StringBuilder ordered = new StringBuilder();
        for (char character : expected) ordered.append(character);

        for (Face face : new Face[] {Face.REGULAR, Face.MEDIUM, Face.MONO}) {
            String actual = FreeTypeUiFontProvider.starterCharacters(face);
            assertEquals(ordered.toString(), actual, face.toString());
            assertTrue(actual.length() < original.length(), "The duplicate work must actually be removed");
        }
    }

    @Test void cjkStarterRemainsMinimalAndDoesNotEagerlyGenerateLatinOrChinese() {
        assertEquals("?", FreeTypeUiFontProvider.starterCharacters(Face.CJK));
        assertSame(FreeTypeUiFontProvider.starterCharacters(Face.MONO),
            FreeTypeUiFontProvider.starterCharacters(Face.MEDIUM), "One immutable starter set is shared");
    }
}
