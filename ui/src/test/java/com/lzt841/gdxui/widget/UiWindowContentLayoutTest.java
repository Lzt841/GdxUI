package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiWindowContentLayoutTest {
    @Test void contentBoundsReserveTitleBarAndFrameAsWindowChangesSize() {
        Actor content = new Actor();

        UiWindow.layoutContent(content, 680, 540, false);
        assertBounds(content, 8, 8, 664, 480);

        UiWindow.layoutContent(content, 320, 180, false);
        assertBounds(content, 8, 8, 304, 120);

        UiWindow.layoutContent(content, 320, UiWindow.TITLE_BAR_HEIGHT, true);
        assertBounds(content, 8, 8, 304, 0);
    }

    private static void assertBounds(Actor content, float x, float y, float width, float height) {
        assertEquals(x, content.getX(), .01f);
        assertEquals(y, content.getY(), .01f);
        assertEquals(width, content.getWidth(), .01f);
        assertEquals(height, content.getHeight(), .01f);
    }
}
