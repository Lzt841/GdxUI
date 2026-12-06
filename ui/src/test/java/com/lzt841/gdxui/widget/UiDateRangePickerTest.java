package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDateRangePickerTest {
    private Files oldFiles;
    @BeforeEach void files() { oldFiles = Gdx.files; if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> null); }
    @AfterEach void restoreFiles() { Gdx.files = oldFiles; }
    private static UiDateTime day(int number) { return new UiDateTime(2026, 1, number, 0, 0); }

    @Test void immutableRangeNormalizesTimesAcceptsSameDayAndRejectsPartialOrReversedValues() {
        UiDateRangePicker.Range range = new UiDateRangePicker.Range(day(2).withTime(22, 30, 55), day(8).withTime(1, 0));
        assertEquals(day(2), range.getStart()); assertEquals(day(8), range.getEnd());
        assertEquals("2026-01-02 – 2026-01-08", range.toString()); assertEquals(range, new UiDateRangePicker.Range(day(2), day(8)));
        assertEquals(range.hashCode(), new UiDateRangePicker.Range(day(2), day(8)).hashCode());
        assertDoesNotThrow(() -> new UiDateRangePicker.Range(day(2), day(2)));
        assertThrows(IllegalArgumentException.class, () -> new UiDateRangePicker.Range(null, day(2)));
        assertThrows(IllegalArgumentException.class, () -> new UiDateRangePicker.Range(day(8), day(2)));
    }
    @Test void programmaticValueIsOneOwnerEventAndAcceptedCallbackNoOpDoesNotNotify() {
        UiDateRangePicker picker = new UiDateRangePicker(NoGlUiContext.create()); AtomicInteger events = new AtomicInteger(), changes = new AtomicInteger();
        picker.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertSame(picker, event.getTarget()); events.incrementAndGet(); } });
        picker.onChange(value -> changes.incrementAndGet()); assertTrue(picker.setValue(day(2), day(8))); assertTrue(picker.setValue(day(2), day(8)));
        assertEquals(1, events.get()); assertEquals(1, changes.get()); assertEquals(picker.getValue().toString(), picker.getText());
        assertTrue(picker.setValue((UiDateRangePicker.Range)null)); assertNull(picker.getStart()); assertNull(picker.getEnd()); assertEquals(2, changes.get());
    }
    @Test void valueEventVetoAndExceptionRestoreCaptionAndReleaseMutationGuard() {
        UiDateRangePicker picker = new UiDateRangePicker(NoGlUiContext.create()).value(day(2), day(8)); AtomicInteger attempts = new AtomicInteger();
        ChangeListener listener = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { int attempt = attempts.getAndIncrement(); if (attempt == 0) event.cancel(); else if (attempt == 1) picker.bounds(null, null); } };
        picker.addListener(listener); assertFalse(picker.setValue(day(3), day(9))); assertEquals(day(2), picker.getStart());
        assertThrows(RuntimeException.class, () -> picker.setValue(day(3), day(9))); assertEquals("2026-01-02 – 2026-01-08", picker.getText());
        assertTrue(picker.setValue(day(3), day(9)));
    }
    @Test void inclusiveBoundsAreNormalizedAndRejectedConfigurationChangesNothing() {
        UiDateRangePicker picker = new UiDateRangePicker(NoGlUiContext.create()).bounds(day(2).withTime(15, 30), day(8).withTime(1, 5)).value(day(2), day(8));
        assertEquals(day(2), picker.getMinimum()); assertEquals(day(8), picker.getMaximum());
        assertThrows(IllegalArgumentException.class, () -> picker.setValue(day(1), day(8)));
        assertThrows(IllegalArgumentException.class, () -> picker.bounds(day(3), day(8))); assertEquals(day(2), picker.getMinimum());
        assertThrows(IllegalArgumentException.class, () -> picker.bounds(day(8), day(2))); assertEquals(day(8), picker.getMaximum());
    }
    @Test void firstDayAndInvalidInputsAreCheckedBeforeMutation() {
        UiDateRangePicker picker = new UiDateRangePicker(NoGlUiContext.create()).firstDayOfWeek(6);
        assertEquals(6, picker.getFirstDayOfWeek()); assertThrows(IllegalArgumentException.class, () -> picker.firstDayOfWeek(7));
        assertThrows(IllegalArgumentException.class, () -> picker.setValue(day(2), null)); assertThrows(IllegalArgumentException.class, () -> picker.placeholder(null));
        assertThrows(IllegalArgumentException.class, () -> picker.selectEndpoint(null));
    }
    @Test void emptyPopupCannotConfirmIncompleteDraftAndCancelKeepsItEmpty() {
        Fixture f = new Fixture(); f.picker.open(); assertTrue(f.picker.isOpen()); assertNull(f.picker.getValue()); assertTrue(f.picker.getConfirmButton().isDisabled());
        assertTrue(f.picker.previewDate(day(2))); assertEquals(day(2), f.picker.getDraftStart()); assertNull(f.picker.getDraftValue()); assertFalse(f.picker.confirmSelection());
        assertTrue(f.picker.close()); assertNull(f.picker.getValue()); assertNull(f.picker.getCalendar());
    }
    @Test void dayButtonClicksOnlyPreviewAndStandardConfirmCommitsExactlyOnce() {
        Fixture f = new Fixture(); AtomicInteger changes = new AtomicInteger(); f.picker.onChange(value -> changes.incrementAndGet()); f.picker.open(); f.picker.getCalendar().month(2026, 1);
        activate(f.picker.getCalendar().getDateButton(day(2))); activate(f.picker.getCalendar().getDateButton(day(8)));
        assertTrue(f.picker.isOpen()); assertNull(f.picker.getValue()); assertEquals(day(2), f.picker.getDraftStart()); assertEquals(day(8), f.picker.getDraftEnd()); assertEquals(0, changes.get());
        activate(f.picker.getConfirmButton()); assertFalse(f.picker.isOpen()); assertEquals(day(2), f.picker.getStart()); assertEquals(1, changes.get());
    }
    @Test void sameDayCanBeActivatedTwiceToCompleteAnInclusiveSingleDayRange() {
        Fixture f = new Fixture(); f.picker.open(); f.picker.getCalendar().month(2026, 1); Actor button = f.picker.getCalendar().getDateButton(day(2));
        activate(button); activate(button); assertEquals(day(2), f.picker.getDraftStart()); assertEquals(day(2), f.picker.getDraftEnd()); assertTrue(f.picker.confirmSelection());
    }
    @Test void endBeforeStartRestartsDraftAndOutOfBoundsPreviewDoesNothing() {
        Fixture f = new Fixture(); f.picker.bounds(day(1), day(31)); f.picker.open(); f.picker.previewDate(day(8)); f.picker.previewDate(day(2));
        assertEquals(day(2), f.picker.getDraftStart()); assertNull(f.picker.getDraftEnd());
        assertFalse(f.picker.previewDate(new UiDateTime(2026, 2, 1, 0, 0))); assertEquals(day(2), f.picker.getDraftStart());
        f.picker.previewDate(day(9)); assertEquals(day(9), f.picker.getDraftEnd());
    }
    @Test void switchingEndpointsInSameMonthWorksAndStartPastEndClearsOnlyEnd() {
        Fixture f = new Fixture(); f.picker.value(day(2), day(8)); f.picker.open();
        assertTrue(f.picker.selectEndpoint(UiDateRangePicker.Endpoint.END)); assertEquals(UiDateRangePicker.Endpoint.END, f.picker.getActiveEndpoint());
        assertTrue(f.picker.selectEndpoint(UiDateRangePicker.Endpoint.START)); f.picker.previewDate(day(10));
        assertEquals(day(10), f.picker.getDraftStart()); assertNull(f.picker.getDraftEnd()); assertEquals(day(2), f.picker.getStart());
    }
    @Test void escapeOutsideAndCancelDiscardDraftAndReopeningStartsFromCommittedValue() {
        for (int kind = 0; kind < 3; kind++) {
            Fixture f = new Fixture(); f.picker.value(day(2), day(8)); f.picker.open(); f.picker.previewDate(day(4));
            if (kind == 0) key(f.stage.focus, Input.Keys.ESCAPE, true);
            else if (kind == 1) activate(f.picker.getCancelButton());
            else { Actor popup = popup(f.picker); Vector2 at = popup.localToStageCoordinates(new Vector2()); InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchDown); event.setTouchFocus(false); event.setStageX(at.x); event.setStageY(at.y); popup.fire(event); }
            assertFalse(f.picker.isOpen()); assertEquals(day(2), f.picker.getStart()); f.picker.open(); assertEquals(day(2), f.picker.getDraftStart());
        }
    }
    @Test void cancelledOrThrownConfirmationKeepsDraftAndRestoresOriginalFocus() {
        Fixture f = new Fixture(); f.picker.value(day(2), day(8)); f.picker.open(); f.picker.previewDate(day(3)); Actor focus = f.stage.focus;
        AtomicInteger attempts = new AtomicInteger(); ChangeListener listener = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { int attempt = attempts.getAndIncrement(); if (attempt == 0) event.cancel(); else if (attempt == 1) throw new IllegalStateException("observer"); } };
        f.picker.addListener(listener); assertFalse(f.picker.confirmSelection()); assertTrue(f.picker.isOpen()); assertSame(focus, f.stage.focus);
        assertThrows(RuntimeException.class, f.picker::confirmSelection); assertEquals(day(2), f.picker.getStart()); assertEquals(day(3), f.picker.getDraftStart()); assertSame(focus, f.stage.focus);
        assertTrue(f.picker.confirmSelection()); assertEquals(day(3), f.picker.getStart());
    }
    @Test void acceptedCallbackFailureLeavesCommittedValueAndClosedPopup() {
        Fixture f = new Fixture(); f.picker.open(); f.picker.previewDate(day(2)); f.picker.previewDate(day(8)); f.picker.onChange(value -> { throw new AssertionError("observer"); });
        assertThrows(AssertionError.class, f.picker::confirmSelection); assertFalse(f.picker.isOpen()); assertEquals(day(2), f.picker.getStart());
    }
    @Test void focusLossVetoPreventsConfirmCancelAndDataReplacement() {
        Fixture f = new Fixture(); f.picker.value(day(2), day(8)); f.picker.open(); f.picker.previewDate(day(3)); f.stage.focus.addListener(veto());
        assertFalse(f.picker.confirmSelection()); assertFalse(f.picker.close()); assertFalse(f.picker.setValue(day(4), day(10)));
        assertThrows(IllegalStateException.class, () -> f.picker.bounds(null, null)); assertTrue(f.picker.isOpen()); assertEquals(day(2), f.picker.getStart());
        f.picker.setDisabled(true); assertFalse(f.picker.isOpen());
    }
    @Test void scrollFocusVetoRestoresKeyboardFocusAfterPartialClosePreflight() {
        Fixture f = new Fixture(); f.picker.open(); Actor oldKeyboard = f.stage.focus, oldScroll = f.stage.scroll; oldScroll.addListener(veto());
        assertFalse(f.picker.close()); assertSame(oldKeyboard, f.stage.focus); assertSame(oldScroll, f.stage.scroll); assertTrue(f.picker.isOpen());
    }
    @Test void acceptedProgrammaticReplacementRetiresOpenDraftAndOnlyOneCallbackRuns() {
        Fixture f = new Fixture(); f.picker.open(); f.picker.previewDate(day(2)); AtomicInteger calls = new AtomicInteger(); f.picker.onChange(value -> calls.incrementAndGet());
        assertTrue(f.picker.setValue(day(4), day(9))); assertFalse(f.picker.isOpen()); assertEquals(1, calls.get()); assertEquals(day(4), f.picker.getStart());
    }
    @Test void invalidValueReplacementDoesNotCloseExistingDraft() {
        Fixture f = new Fixture(); f.picker.bounds(day(2), day(8)); f.picker.open(); f.picker.previewDate(day(3));
        assertThrows(IllegalArgumentException.class, () -> f.picker.setValue(day(1), day(5))); assertTrue(f.picker.isOpen()); assertEquals(day(3), f.picker.getDraftStart());
    }
    @Test void hiddenDisabledRemovedAndCrossStageOwnersRetireTheirPopup() {
        for (int mode = 0; mode < 4; mode++) {
            Fixture f = new Fixture(); f.picker.open(); Actor old = f.stage.focus;
            if (mode == 0) f.picker.setVisible(false); else if (mode == 1) f.picker.setDisabled(true); else if (mode == 2) f.picker.remove(); else stage().addActor(f.picker);
            assertFalse(f.picker.isOpen()); activate(old); assertNull(f.picker.getValue());
        }
    }
    @Test void hiddenAncestorAndFocusLeavingPopupRetireDraftOnNextAct() {
        Fixture f = new Fixture(); Group container = new Group(); f.stage.addActor(container); container.addActor(f.picker); f.picker.open(); container.setVisible(false); popup(f.picker).act(.016f); assertFalse(f.picker.isOpen());
        container.setVisible(true); f.picker.open(); Actor other = new UiButton(f.ui, "Other"); f.stage.addActor(other); f.stage.setKeyboardFocus(other); popup(f.picker).act(.016f); assertFalse(f.picker.isOpen()); assertSame(other, f.stage.focus);
    }
    @Test void unattachedHiddenDisabledAndRejectedFocusCannotOpen() {
        UiDateRangePicker picker = new UiDateRangePicker(NoGlUiContext.create()); picker.open(); assertFalse(picker.isOpen());
        Fixture f = new Fixture(); f.picker.setVisible(false); f.picker.open(); assertFalse(f.picker.isOpen()); f.picker.setVisible(true); f.picker.setDisabled(true); f.picker.open(); assertFalse(f.picker.isOpen());
        f.picker.setDisabled(false); f.stage.rejectFocus = true; f.picker.open(); assertFalse(f.picker.isOpen());
    }
    @Test void tabStaysWithinPopupAndEscapeDoesNotAlterUnderlyingValue() {
        Fixture f = new Fixture(); f.picker.open();
        for (int i = 0; i < 60; i++) { key(f.stage.focus, Input.Keys.TAB, true); assertTrue(f.stage.focus.isDescendantOf(popup(f.picker))); }
        key(f.stage.focus, Input.Keys.ESCAPE, true); assertFalse(f.picker.isOpen()); assertNull(f.picker.getValue());
    }
    @Test void narrowShortPopupKeepsActionsInsideAndCalendarScrollable() {
        Fixture f = new Fixture(); f.stage.width = 230; f.stage.height = 280; f.ui.fonts().setScaleMultiplier(1.6f); f.picker.open();
        Actor panel = f.picker.getConfirmButton().getParent(); assertTrue(panel.getWidth() <= 214); assertTrue(panel.getHeight() <= 264);
        for (Actor child : ((Group)panel).getChildren()) if (child.isVisible()) { assertTrue(child.getX() >= 0 && child.getY() >= 0); assertTrue(child.getRight() <= panel.getWidth() + .01f && child.getTop() <= panel.getHeight() + .01f); }
        assertTrue(f.picker.getCalendarScrollPane().getMaxY() > 0);
    }
    @Test void staticPopupDoesNotRepeatCalendarBindingMeasurementOrPlacement() {
        Fixture f = new Fixture(); f.picker.open(); Actor popup = popup(f.picker); popup.act(.016f); f.picker.getCalendar().validate();
        long bindings = f.picker.getCalendar().getBindCount(), measurements = f.picker.getCalendar().getMeasurementCount(), layouts = f.picker.getCalendar().getLayoutCount();
        for (int i = 0; i < 120; i++) { popup.act(.016f); ((Group)popup).act(0); f.picker.getCalendar().validate(); }
        assertEquals(bindings, f.picker.getCalendar().getBindCount()); assertEquals(measurements, f.picker.getCalendar().getMeasurementCount()); assertEquals(layouts, f.picker.getCalendar().getLayoutCount());
    }
    @Test void livePlaceholderUsesSameLocaleCatalogReplacementAndCustomTextStaysFixed() {
        UiContext ui = NoGlUiContext.create(); UiDateRangePicker picker = new UiDateRangePicker(ui); ui.localization().put("dateRange.placeholder", "New prompt"); picker.act(.016f); assertEquals("New prompt", picker.getText());
        picker.placeholder("Fixed"); ui.localization().put("dateRange.placeholder", "Other prompt"); picker.act(.016f); assertEquals("Fixed", picker.getText());
    }

    @Test void openingFocusCallbacksCannotMutateOrRetireAnOpeningPopupAndLeaveDetachedFocus() {
        Fixture f = new Fixture(); UiButton old = new UiButton(f.ui, "Old focus"); f.stage.addActor(old); f.stage.setKeyboardFocus(old);
        old.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) f.picker.setValue(day(2), day(8)); } });
        assertThrows(RuntimeException.class, f.picker::open); assertFalse(f.picker.isOpen()); assertNull(f.picker.getValue());
        assertTrue(f.stage.focus == null || f.stage.focus.getStage() == f.stage);
    }
    @Test void ownerDisabledDuringOpeningOrClosingFocusPreflightNeverCommitsAnAbandonedDraft() {
        Fixture opening = new Fixture(); UiButton old = new UiButton(opening.ui, "Old focus"); opening.stage.addActor(old); opening.stage.setKeyboardFocus(old);
        old.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) opening.picker.setDisabled(true); } });
        opening.picker.open(); assertFalse(opening.picker.isOpen()); assertNull(opening.picker.getValue()); assertTrue(opening.stage.focus == null || opening.stage.focus.getStage() == opening.stage);
        Fixture closing = new Fixture(); closing.picker.value(day(2), day(8)); closing.picker.open(); closing.picker.previewDate(day(4));
        closing.stage.focus.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) closing.picker.setVisible(false); } });
        assertFalse(closing.picker.confirmSelection()); assertFalse(closing.picker.isOpen()); assertEquals(day(2), closing.picker.getStart());
    }
    @Test void arrowNavigationRevealsClippedDatesInAShortCalendarViewport() {
        Fixture f = new Fixture(); f.stage.height = 280; f.picker.value(day(2), day(8)); f.picker.open();
        f.picker.getCalendar().focusDate(day(2)); popup(f.picker).act(.016f); float initial = f.picker.getCalendarScrollPane().getScrollY();
        for (int i = 0; i < 4; i++) key(f.stage.focus, Input.Keys.DOWN, true); popup(f.picker).act(.016f);
        assertTrue(f.picker.getCalendarScrollPane().getScrollY() > initial); assertEquals(day(30), f.picker.getCalendar().getFocusedDate());
    }
    @Test void endpointCaptionsAndAccessibleNamesRefreshAfterSameLocaleCatalogReplacement() {
        Fixture f = new Fixture(); f.picker.open(); f.ui.localization().put("date.rangeStart", "Beginning"); f.ui.localization().put("date.rangeEnd", "Ending"); popup(f.picker).act(.016f);
        assertEquals("Beginning", f.picker.getStartButton().getText()); assertEquals("Ending", f.picker.getEndButton().getText());
        assertEquals("Beginning Beginning", f.picker.getStartButton().getAccessibleName());
    }

    private static FocusListener veto() { return new FocusListener() {
        @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
    }; }
    private static void key(Actor actor, int code, boolean down) { InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(code); actor.fire(event); }
    private static void activate(Actor actor) { assertNotNull(actor); key(actor, Input.Keys.ENTER, true); key(actor, Input.Keys.ENTER, false); }
    private static Actor popup(UiDateRangePicker picker) { Actor actor = picker.getConfirmButton(); while (actor != null && !"date-range-popup".equals(actor.getName())) actor = actor.getParent(); assertNotNull(actor); return actor; }
    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create(); final TestStage stage = stage(); final UiDateRangePicker picker = new UiDateRangePicker(ui);
        Fixture() { picker.setBounds(16, 550, 288, 40); stage.addActor(picker); }
    }
    private static TestStage stage() {
        try { Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class); stage.width = 390; stage.height = 640; stage.root = new Root(); stage.root.setSize(390, 640); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static final class Root extends Group { void bind(Stage stage) { setStage(stage); } }
    private static final class TestStage extends UiStage {
        Root root; Actor focus, scroll; float width, height; boolean rejectFocus;
        private TestStage() { super(NoGlUiContext.create()); }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public float getWidth() { return width; }
        @Override public float getHeight() { return height; }
        @Override public Actor hit(float x, float y, boolean touchable) { return root.hit(x, y, touchable); }
        @Override public Actor getKeyboardFocus() { return focus; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (rejectFocus && actor != null || !focus(focus, actor, FocusListener.FocusEvent.Type.keyboard)) return false; focus = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { if (!focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) return false; scroll = actor; return true; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) { if (inside(focus, actor)) focus = null; if (inside(scroll, actor)) scroll = null; }
        private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
        private boolean focus(Actor previous, Actor next, FocusListener.FocusEvent.Type type) {
            if (previous == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (previous != null && previous.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(previous); if (next.fire(event)) return false; }
            return true;
        }
    }
}
