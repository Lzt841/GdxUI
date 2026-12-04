package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiRatingCarouselTest {
    @Test void halfRatingCanBeCancelledAndKeyboardHonorsReadOnly() {
        UiRating rating = new UiRating(NoGlUiContext.create()).halfSteps(true).value(2.5f);
        key(rating, Input.Keys.RIGHT); assertEquals(3, rating.getValue());
        rating.readOnly(true); key(rating, Input.Keys.RIGHT); assertEquals(3, rating.getValue());
        rating.readOnly(false); rating.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        rating.setValue(5); assertEquals(3, rating.getValue());
    }
    @Test void tapPreviewCommitsOnReleaseAndVerticalSwipeDoesNotRate() {
        UiRating rating = new UiRating(NoGlUiContext.create()).halfSteps(true).value(1);
        touch(rating, InputEvent.Type.touchDown, 110, 22); assertEquals(1, rating.getValue()); assertEquals(2.5f, rating.getPreviewValue());
        touch(rating, InputEvent.Type.touchUp, 110, 22); assertEquals(2.5f, rating.getValue());
        touch(rating, InputEvent.Type.touchDown, 180, 22); touch(rating, InputEvent.Type.touchDragged, 183, 65); touch(rating, InputEvent.Type.touchUp, 183, 22);
        assertEquals(2.5f, rating.getValue());
    }
    @Test void carouselSwipesRequireHorizontalIntentAndCanBeCancelled() {
        UiContext ui = NoGlUiContext.create(); ui.setReducedMotion(true);
        UiCarousel carousel = new UiCarousel(ui).addPage(new Actor()).addPage(new Actor()).addPage(new Actor()); carousel.setSize(300, 220); carousel.validate();
        touch(carousel, InputEvent.Type.touchDown, 240, 150); touch(carousel, InputEvent.Type.touchDragged, 100, 155); touch(carousel, InputEvent.Type.touchUp, 100, 155);
        assertEquals(1, carousel.getSelectedIndex()); carousel.act(.01f);
        touch(carousel, InputEvent.Type.touchDown, 240, 150); touch(carousel, InputEvent.Type.touchDragged, 235, 70); touch(carousel, InputEvent.Type.touchUp, 235, 70);
        assertEquals(1, carousel.getSelectedIndex());
        carousel.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }); carousel.next(); assertEquals(1, carousel.getSelectedIndex());
    }
    @Test void autoplayStopsWhenHiddenOrDisabledAndPagesRetainTheirTouchPolicy() {
        UiContext ui = NoGlUiContext.create(); ui.setReducedMotion(true);
        Actor page = new Actor(); page.setTouchable(Touchable.childrenOnly);
        UiCarousel carousel = new UiCarousel(ui).addPage(page).addPage(new Actor()).loop(true).autoplay(.5f);
        carousel.validate(); assertEquals(Touchable.childrenOnly, page.getTouchable());
        carousel.act(.6f); assertEquals(1, carousel.getSelectedIndex());
        carousel.setVisible(false); carousel.act(1); assertEquals(1, carousel.getSelectedIndex());
        carousel.setVisible(true); carousel.setDisabled(true); carousel.act(1); assertEquals(1, carousel.getSelectedIndex());
        carousel.setDisabled(false); carousel.act(.6f); assertEquals(0, carousel.getSelectedIndex());
    }
    @Test void carouselDoesNotStealHorizontalEditingFromItsCustomPageControl() {
        UiContext ui = NoGlUiContext.create(); ui.setReducedMotion(true);
        UiRating rating = new UiRating(ui).halfSteps(true).value(1);
        UiCarousel carousel = new UiCarousel(ui).addPage(rating).addPage(new Actor()); carousel.setSize(300, 220); carousel.validate();
        touch(rating, InputEvent.Type.touchDown, 250, 70);
        assertFalse(carousel.capturesPointerGesture(250, 130, Input.Buttons.LEFT, -140, 0));
        touch(rating, InputEvent.Type.touchDragged, 110, 70); touch(rating, InputEvent.Type.touchUp, 110, 70);
        assertEquals(0, carousel.getSelectedIndex()); assertEquals(2, rating.getValue());
    }
    private static void key(Actor actor, int key) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(key); actor.fire(event); }
    private static void touch(Actor actor, InputEvent.Type type, float x, float y) { com.badlogic.gdx.math.Vector2 point = actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(x, y)); InputEvent event = new InputEvent(); event.setType(type); event.setTouchFocus(false); event.setStageX(point.x); event.setStageY(point.y); event.setPointer(0); event.setButton(Input.Buttons.LEFT); actor.fire(event); }
}
