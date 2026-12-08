package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.lzt841.gdxui.NoGlUiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiSplitPaneGestureTest {
    @Test void dividerClaimsHorizontalDragButLeavesVerticalScrollToParent() {
        assertTrue(UiSplitPane.ownsPointerGesture(false, true, 12, 2));
        assertFalse(UiSplitPane.ownsPointerGesture(false, true, 2, 12));
        assertFalse(UiSplitPane.ownsPointerGesture(false, false, 12, 2));
    }

    @Test void confirmedDividerDragKeepsPointerWhenDirectionChanges() {
        assertTrue(UiSplitPane.ownsPointerGesture(true, false, 1, 15));
        assertTrue(UiSplitPane.ownsPointerGesture(true, true, -2, 12));
    }

    @Test void minimumPaneWidthRejectsNonFiniteValues() {
        UiSplitPane split = new UiSplitPane(NoGlUiContext.create(), new Actor(), new Actor());
        assertThrows(IllegalArgumentException.class, () -> split.minimumPaneWidth(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> split.minimumPaneWidth(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> split.minimumPaneWidth(-1));
    }

    @Test void arrowKeysFromPaneContentDoNotResizeTheSplit() {
        Actor first = new Actor(), second = new Actor();
        UiSplitPane split = new UiSplitPane(NoGlUiContext.create(), first, second);
        split.setSize(400, 120);
        split.validate();
        float ratio = split.getRatio();

        InputEvent event = new InputEvent();
        event.setType(InputEvent.Type.keyDown);
        event.setKeyCode(Input.Keys.RIGHT);
        first.fire(event);

        assertEquals(ratio, split.getRatio(), .0001f);
        assertFalse(event.isHandled());

        InputEvent dividerEvent = new InputEvent();
        dividerEvent.setType(InputEvent.Type.keyDown);
        dividerEvent.setKeyCode(Input.Keys.RIGHT);
        split.fire(dividerEvent);
        assertTrue(dividerEvent.isHandled());
        assertTrue(split.getRatio() > ratio);
    }

    @Test void hidingOrDisablingTheSplitCancelsAnActiveDividerDrag() {
        for (int mode = 0; mode < 3; mode++) {
            UiSplitPane split = new UiSplitPane(NoGlUiContext.create(), new Actor(), new Actor());
            split.setSize(400, 120);
            split.validate();
            pointer(split, InputEvent.Type.touchDown, 100, 60);
            pointer(split, InputEvent.Type.touchDragged, 120, 60);
            assertEquals(.30f, split.getRatio(), .001f);
            if (mode == 0) split.setVisible(false);
            else if (mode == 1) split.setTouchable(Touchable.disabled);
            else {
                Group parent = new Group();
                parent.addActor(split);
                parent.setVisible(false);
            }
            pointer(split, InputEvent.Type.touchDragged, 180, 60);
            assertEquals(.30f, split.getRatio(), .001f, "Hidden or disabled splitters must release their previous drag");
        }
    }

    private static void pointer(Actor actor, InputEvent.Type type, float x, float y) {
        InputEvent event = new InputEvent();
        event.setType(type);
        event.setStageX(x);
        event.setStageY(y);
        event.setPointer(0);
        event.setButton(Input.Buttons.LEFT);
        event.setTouchFocus(false);
        actor.fire(event);
    }
}
