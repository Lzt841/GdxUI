package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDropdownTest {
    @Test void preferredAndInitialWidthReserveTheCompleteCaptionAndTrailingIcon() {
        UiContext ui = NoGlUiContext.create();
        UiDropdown dropdown = new UiDropdown(ui, "Actions");
        assertTrue(dropdown.getPrefWidth() >= ui.fonts().mediumWidth("Actions", UiTokens.FONT_BODY) + 44);
        assertEquals(dropdown.getPrefWidth(), dropdown.getWidth());
    }

    @Test void usesTheStandardButtonSurfaceAndDefensivelyCopiesItems() {
        UiOverlays.MenuItem first = UiOverlays.MenuItem.action("Export", () -> {});
        UiOverlays.MenuItem[] items = {first};
        UiDropdown dropdown = new UiDropdown(NoGlUiContext.create(), "Actions", items);
        assertInstanceOf(UiButton.class, dropdown);
        assertEquals("Actions", dropdown.getAccessibleName());
        items[0] = UiOverlays.MenuItem.separator();
        assertSame(first, dropdown.getItems()[0]);
        dropdown.getItems()[0] = null;
        assertSame(first, dropdown.getItems()[0]);
    }

    @Test void refusesNullItemsWithoutDestroyingThePreviousConfiguration() {
        UiOverlays.MenuItem first = UiOverlays.MenuItem.action("Export", () -> {});
        UiDropdown dropdown = new UiDropdown(NoGlUiContext.create(), "Actions", first);
        assertThrows(IllegalArgumentException.class, () -> dropdown.items((UiOverlays.MenuItem[])null));
        assertThrows(IllegalArgumentException.class, () -> dropdown.items(first, null));
        assertEquals(1, dropdown.getItems().length);
        assertSame(first, dropdown.getItems()[0]);
    }

    @Test void emptyOrUnattachedDropdownDoesNotTryToCreateOverlays() {
        UiDropdown dropdown = new UiDropdown(NoGlUiContext.create(), "Actions");
        assertDoesNotThrow(dropdown::open);
        dropdown.items(UiOverlays.MenuItem.action("Export", () -> {}));
        assertDoesNotThrow(dropdown::open);
        assertFalse(dropdown.isOpen());
        assertDoesNotThrow(dropdown::close);
        assertDoesNotThrow(dropdown::close);
    }

    @Test void arrowKeysRequestKeyboardNavigationButDisabledControlsDoNot() {
        Probe dropdown = new Probe();
        assertTrue(key(dropdown, Input.Keys.DOWN));
        assertTrue(dropdown.keyboard);
        assertEquals(1, dropdown.opens);
        dropdown.setDisabled(true);
        assertFalse(key(dropdown, Input.Keys.DOWN));
        assertEquals(1, dropdown.opens);
    }

    @Test void tabIsAvailableToTheStageInsteadOfOpeningTheMenu() {
        Probe dropdown = new Probe();
        assertFalse(key(dropdown, Input.Keys.TAB));
        assertEquals(0, dropdown.opens);
    }

    private static boolean key(UiDropdown dropdown, int code) {
        InputEvent event = new InputEvent();
        event.setType(InputEvent.Type.keyDown);
        event.setKeyCode(code);
        dropdown.fire(event);
        return event.isHandled();
    }

    private static final class Probe extends UiDropdown {
        int opens;
        boolean keyboard;
        Probe() { super(NoGlUiContext.create(), "Actions"); }
        @Override protected void openMenu(boolean keyboardOpened) { opens++; keyboard = keyboardOpened; }
    }
}
