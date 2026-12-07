package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.NoGlUiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiWindowContentLayoutTest {
    @Test void sizeAndMinimizeChangesImmediatelyRelayoutContentOnce() {
        UiDesktop desktop = new UiDesktop(NoGlUiContext.create());
        desktop.setSize(800, 600);
        CountingActor content = new CountingActor();
        UiWindow window = desktop.openWindow("Test", content, 0, 0, 400, 300);
        int before = content.boundsCalls;
        window.setBounds(0, 0, 400, 300);
        window.setBounds(10, 10, 400, 300);
        assertEquals(before, content.boundsCalls, "Unchanged dimensions do not relayout local content");
        window.setSize(500, 350);
        assertBounds(content, 8, 8, 484, 290);
        assertEquals(before + 1, content.boundsCalls);
        window.minimize();
        assertBounds(content, 8, 8, 484, 0);
        window.restoreMinimized();
        assertBounds(content, 8, 8, 484, 290);
        assertEquals(before + 3, content.boundsCalls);
    }

    @Test void desktopSetSizeUpdatesMaximizedWindows() {
        UiDesktop desktop = new UiDesktop(NoGlUiContext.create());
        desktop.setSize(800, 600);
        Actor content = new Actor();
        UiWindow window = desktop.openWindow("Test", content, 0, 0, 400, 300);
        window.maximize();
        assertBounds(content, 8, 8, 784, 540);
        desktop.setSize(700, 500);
        assertEquals(700, window.getWidth());
        assertEquals(500, window.getHeight());
        assertBounds(content, 8, 8, 684, 440);
    }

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

    private static final class CountingActor extends Actor {
        int boundsCalls;
        @Override public void setBounds(float x, float y, float width, float height) {
            boundsCalls++;
            super.setBounds(x, y, width, height);
        }
    }
}
