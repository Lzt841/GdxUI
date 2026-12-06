package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCalendarTest {
    private Files previousFiles;
    @BeforeEach void filesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void valuesHaveDayPrecisionNullClearsAndProgrammaticUpdatesDoNotBrowse() {
        UiCalendar calendar = calendar(); assertEquals(date(2024, 2, 15), calendar.getValue());
        AtomicInteger calls = new AtomicInteger(); calendar.onChange(value -> calls.incrementAndGet());
        assertTrue(calendar.setValue(new UiDateTime(2025, 6, 9, 17, 42, 59))); assertEquals(date(2025, 6, 9), calendar.getValue());
        assertEquals(2024, calendar.getDisplayedYear()); assertEquals(2, calendar.getDisplayedMonth()); assertFalse(calendar.setValue(new UiDateTime(2025, 6, 9, 1, 2, 3)));
        assertTrue(calendar.setValue(null)); assertNull(calendar.getValue()); assertFalse(calendar.setValue(null)); assertEquals(2, calls.get());
    }
    @Test void fortyTwoRealDayButtonsAreRetainedAndExposeAnImmutableMapping() {
        UiCalendar calendar = calendar(); List<UiButton> buttons = calendar.getDayButtons(); assertEquals(42, buttons.size());
        assertThrows(UnsupportedOperationException.class, () -> buttons.clear()); UiButton leap = calendar.getDateButton(date(2024, 2, 29)); assertNotNull(leap);
        assertEquals(date(2024, 2, 29), calendar.dateForButton(leap)); assertEquals("29", leap.getText()); assertEquals("2024-02-29", leap.getAccessibleName());
        assertNull(calendar.dateForButton(new UiButton(NoGlUiContext.create(), "other"))); assertNull(calendar.dateForButton(calendar().getDayButtons().get(0)));
        calendar.month(2024, 3); assertSame(buttons, calendar.getDayButtons()); for (int i = 0; i < buttons.size(); i++) assertSame(buttons.get(i), calendar.getDayButtons().get(i));
    }
    @Test void mondayAndSundayFirstMappingsIncludeCorrectAdjacentLeapDays() {
        UiCalendar calendar = calendar(); assertEquals(date(2024, 1, 29), calendar.dateForButton(calendar.getDayButtons().get(0)));
        assertEquals(date(2024, 2, 1), calendar.dateForButton(calendar.getDayButtons().get(3)));
        calendar.firstDayOfWeek(6); assertEquals(6, calendar.getFirstDayOfWeek()); assertEquals(date(2024, 1, 28), calendar.dateForButton(calendar.getDayButtons().get(0)));
        calendar.month(2023, 2); assertNull(calendar.getDateButton(date(2024, 2, 29))); assertEquals(date(2023, 3, 1), calendar.dateForButton(calendar.getDayButtons().get(31)));
    }
    @Test void adjacentVisibilityKeepsCellBindingsWhileHidingOutsideMonthActors() {
        UiCalendar calendar = calendar().showAdjacentDays(false); UiButton outside = calendar.getDayButtons().get(0);
        assertFalse(outside.isVisible()); assertTrue(outside.isDisabled()); assertEquals(date(2024, 1, 29), calendar.dateForButton(outside)); assertNull(calendar.getDateButton(date(2024, 1, 29)));
        assertNotNull(calendar.getDateButton(date(2024, 2, 29))); calendar.showAdjacentDays(true); assertTrue(outside.isVisible()); assertFalse(outside.isDisabled());
    }
    @Test void supportedYearEndpointsHaveBlankOverflowCellsAndDisabledBoundaryNavigation() {
        UiCalendar calendar = new UiCalendar(NoGlUiContext.create(), date(1, 1, 1)).firstDayOfWeek(6);
        assertTrue(calendar.getPreviousButton().isDisabled()); assertNull(calendar.dateForButton(calendar.getDayButtons().get(0))); assertFalse(calendar.getDayButtons().get(0).isVisible());
        calendar.month(9999, 12); assertTrue(calendar.getNextButton().isDisabled()); assertNotNull(calendar.getDateButton(date(9999, 12, 31)));
        for (UiButton button : calendar.getDayButtons()) { UiDateTime day = calendar.dateForButton(button); if (day != null) assertTrue(day.year >= 1 && day.year <= 9999); }
        activate(calendar.getNextButton()); assertEquals(9999, calendar.getDisplayedYear()); assertEquals(12, calendar.getDisplayedMonth());
    }
    @Test void valueEventTargetsCalendarOnceBeforeAncestorsAndAcceptedCallbackRunsAfterward() {
        UiCalendar calendar = calendar(); Group parent = new Group(); parent.addActor(calendar); AtomicInteger events = new AtomicInteger(), changes = new AtomicInteger();
        parent.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent) { assertSame(calendar, event.getTarget()); assertEquals(date(2024, 2, 20), calendar.getValue()); events.incrementAndGet(); }
            return false;
        });
        calendar.onChange(value -> { assertEquals(1, events.get()); changes.incrementAndGet(); }); assertTrue(calendar.setValue(date(2024, 2, 20))); assertEquals(1, changes.get());
        assertEquals(UiButton.Variant.PRIMARY, calendar.getDateButton(date(2024, 2, 20)).getVariant());
    }
    @Test void vetoRestoresSelectedValueAndVisualVariantWithoutAcceptedCallbacks() {
        UiCalendar calendar = calendar(); AtomicInteger changes = new AtomicInteger(); calendar.onChange(value -> changes.incrementAndGet()); calendar.addListener(veto());
        assertFalse(calendar.setValue(date(2024, 2, 20))); assertEquals(date(2024, 2, 15), calendar.getValue()); assertEquals(0, changes.get());
        assertEquals(UiButton.Variant.PRIMARY, calendar.getDateButton(date(2024, 2, 15)).getVariant()); assertEquals(UiButton.Variant.GHOST, calendar.getDateButton(date(2024, 2, 20)).getVariant());
    }
    @Test void reentrantEventFailureRollsBackAndReleasesTheValueGuard() {
        UiCalendar calendar = calendar(); AtomicInteger attempts = new AtomicInteger();
        calendar.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) calendar.setValue(date(2024, 2, 2)); } });
        assertThrows(RuntimeException.class, () -> calendar.setValue(date(2024, 2, 20))); assertEquals(date(2024, 2, 15), calendar.getValue());
        assertTrue(calendar.setValue(date(2024, 2, 20))); assertEquals(date(2024, 2, 20), calendar.getValue());
    }
    @Test void candidateCaptionSyncFailureAlsoRollsBackAndReleasesTheGuard() throws Exception {
        UiContext ui = NoGlUiContext.create(); UiCalendar calendar = new UiCalendar(ui, date(2024, 2, 15));
        UiLabel faulty = new UiLabel(ui, "") { boolean fail = true;
            @Override public void setText(String value) { if (fail) { fail = false; throw new IllegalStateException("caption sync failure"); } super.setText(value); }
        };
        Field label = UiCalendar.class.getDeclaredField("monthLabel"); label.setAccessible(true); label.set(calendar, faulty);
        assertThrows(IllegalStateException.class, () -> calendar.setValue(date(2024, 2, 20))); assertEquals(date(2024, 2, 15), calendar.getValue());
        assertTrue(calendar.setValue(date(2024, 2, 21))); assertEquals(date(2024, 2, 21), calendar.getValue());
    }
    @Test void acceptedValueCallbackFailureKeepsTheCommittedValue() {
        UiCalendar calendar = calendar().onChange(value -> { throw new AssertionError("observer"); });
        assertThrows(AssertionError.class, () -> calendar.setValue(date(2024, 2, 20))); assertEquals(date(2024, 2, 20), calendar.getValue());
        calendar.onChange(null); assertTrue(calendar.setValue(date(2024, 2, 21)));
    }
    @Test void dateActivationReportsEveryAcceptedPressIncludingSameDayButNotProgrammaticChanges() {
        UiCalendar calendar = calendar(); AtomicInteger activations = new AtomicInteger(), changes = new AtomicInteger();
        calendar.onChange(value -> changes.incrementAndGet()).onDateActivated(value -> { assertEquals(date(2024, 2, 20), value); activations.incrementAndGet(); });
        UiButton button = calendar.getDateButton(date(2024, 2, 20)); activate(button); activate(button);
        assertEquals(2, activations.get()); assertEquals(1, changes.get()); calendar.setValue(date(2024, 2, 21)); assertEquals(2, activations.get()); assertEquals(2, changes.get());
    }
    @Test void vetoedActivationDoesNotEmitTheActivationCallbackAndActivationFailureKeepsValue() {
        UiCalendar calendar = calendar(); AtomicInteger activations = new AtomicInteger(); calendar.onDateActivated(value -> activations.incrementAndGet()); calendar.addListener(veto());
        activate(calendar.getDateButton(date(2024, 2, 20))); assertEquals(0, activations.get()); assertEquals(date(2024, 2, 15), calendar.getValue());
        UiCalendar accepted = calendar().onDateActivated(value -> { throw new AssertionError("activation"); });
        assertThrows(AssertionError.class, () -> activate(accepted.getDateButton(date(2024, 2, 20)))); assertEquals(date(2024, 2, 20), accepted.getValue());
    }
    @Test void repeatedKeyDownArmsOnlyOneStandardActivationUntilRelease() {
        UiCalendar calendar = calendar(); AtomicInteger activations = new AtomicInteger(); calendar.onDateActivated(value -> activations.incrementAndGet()); UiButton button = calendar.getDateButton(date(2024, 2, 20));
        key(button, Input.Keys.SPACE, true); key(button, Input.Keys.SPACE, true); key(button, Input.Keys.SPACE, true); assertEquals(0, activations.get()); key(button, Input.Keys.SPACE, false); assertEquals(1, activations.get());
    }
    @Test void inclusiveBoundsNormalizeDaysAndConfigurationClearsOutOfRangeSelectionWithoutEvent() {
        UiCalendar calendar = calendar(); AtomicInteger events = new AtomicInteger(); calendar.onChange(value -> events.incrementAndGet());
        calendar.range(new UiDateTime(2024, 2, 16, 23, 59), new UiDateTime(2024, 2, 20, 1, 2)); assertNull(calendar.getValue()); assertEquals(0, events.get());
        assertEquals(date(2024, 2, 16), calendar.getMinimum()); assertEquals(date(2024, 2, 20), calendar.getMaximum()); assertTrue(calendar.getDateButton(date(2024, 2, 15)).isDisabled());
        assertFalse(calendar.getDateButton(date(2024, 2, 16)).isDisabled()); assertFalse(calendar.getDateButton(date(2024, 2, 20)).isDisabled()); assertTrue(calendar.setValue(date(2024, 2, 20)));
        assertThrows(IllegalArgumentException.class, () -> calendar.setValue(date(2024, 2, 21))); assertFalse(calendar.setRange(date(2024, 2, 16), date(2024, 2, 20)));
        assertThrows(IllegalArgumentException.class, () -> calendar.range(date(2024, 3, 1), date(2024, 2, 1))); assertEquals(date(2024, 2, 16), calendar.getMinimum());
    }
    @Test void rangeFocusLossVetoLeavesAllBoundsSelectionAndFocusUntouched() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); assertTrue(calendar.focusDate(date(2024, 2, 15))); Actor focused = stage.focus;
        focused.addListener(vetoBlur()); assertFalse(calendar.setRange(date(2024, 2, 16), date(2024, 2, 20))); assertNull(calendar.getMinimum()); assertNull(calendar.getMaximum());
        assertEquals(date(2024, 2, 15), calendar.getValue()); assertSame(focused, stage.focus); assertFalse(((UiButton)focused).isDisabled());
    }
    @Test void selectedRangeOnlyHighlightsInclusiveDaysWithoutChangingValueOrFocus() {
        UiCalendar calendar = calendar(); AtomicInteger events = new AtomicInteger(); calendar.onChange(value -> events.incrementAndGet());
        calendar.selectedRange(date(2024, 2, 10), date(2024, 2, 20)); assertEquals(date(2024, 2, 15), calendar.getValue()); assertEquals(0, events.get());
        assertEquals(UiButton.Variant.SECONDARY, calendar.getDateButton(date(2024, 2, 10)).getVariant()); assertEquals(UiButton.Variant.SECONDARY, calendar.getDateButton(date(2024, 2, 20)).getVariant());
        assertEquals(UiButton.Variant.PRIMARY, calendar.getDateButton(date(2024, 2, 15)).getVariant()); assertEquals(UiButton.Variant.GHOST, calendar.getDateButton(date(2024, 2, 21)).getVariant());
        assertThrows(IllegalArgumentException.class, () -> calendar.selectedRange(date(2024, 2, 21), date(2024, 2, 10))); assertEquals(date(2024, 2, 10), calendar.getRangeStart());
        calendar.selectedRange(date(2024, 2, 10), null); assertNull(calendar.getRangeEnd()); assertEquals(UiButton.Variant.GHOST, calendar.getDateButton(date(2024, 2, 20)).getVariant());
    }
    @Test void arrowWeekAndHomeEndNavigationMoveRealFocusWithoutSelecting() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 2, 15));
        key(stage.focus, Input.Keys.RIGHT, true); assertEquals(date(2024, 2, 16), calendar.getFocusedDate()); key(stage.focus, Input.Keys.DOWN, true); assertEquals(date(2024, 2, 23), calendar.getFocusedDate());
        key(stage.focus, Input.Keys.HOME, true); assertEquals(date(2024, 2, 19), calendar.getFocusedDate()); key(stage.focus, Input.Keys.END, true); assertEquals(date(2024, 2, 25), calendar.getFocusedDate());
        key(stage.focus, Input.Keys.UP, true); key(stage.focus, Input.Keys.LEFT, true); assertEquals(date(2024, 2, 17), calendar.getFocusedDate()); assertEquals(date(2024, 2, 15), calendar.getValue());
        activate((UiButton)stage.focus); assertEquals(date(2024, 2, 17), calendar.getValue());
    }
    @Test void pageNavigationClampsMonthDaysAndMovesAcrossYearBoundaries() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 1, 31)); key(stage.focus, Input.Keys.PAGE_DOWN, true);
        assertEquals(date(2024, 2, 29), calendar.getFocusedDate()); assertEquals(2, calendar.getDisplayedMonth()); key(stage.focus, Input.Keys.PAGE_UP, true); assertEquals(date(2024, 1, 29), calendar.getFocusedDate());
        calendar.focusDate(date(2024, 12, 31)); key(stage.focus, Input.Keys.RIGHT, true); assertEquals(date(2025, 1, 1), calendar.getFocusedDate()); assertEquals(2025, calendar.getDisplayedYear());
    }
    @Test void monthBrowsingHonorsOutgoingFocusLossVeto() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 2, 15)); Actor focused = stage.focus; focused.addListener(vetoBlur());
        assertFalse(calendar.showMonth(2024, 3)); assertEquals(2, calendar.getDisplayedMonth()); assertSame(focused, stage.focus); assertEquals(date(2024, 2, 15), calendar.getFocusedDate());
    }
    @Test void incomingFocusVetoRollsBackMonthMappingAndKeyboardCursor() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 2, 15)); Actor original = stage.focus;
        calendar.addCaptureListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
            if (focused && actor != calendar && calendar.getDisplayedMonth() == 3) event.cancel();
        }});
        assertFalse(calendar.focusDate(date(2024, 3, 20))); assertEquals(2, calendar.getDisplayedMonth()); assertSame(original, stage.focus); assertEquals(date(2024, 2, 15), calendar.getFocusedDate());
    }
    @Test void directRejectedIncomingFocusNeverChangesRetainedCursor() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 2, 15)); Actor elsewhere = new Actor(); stage.addActor(elsewhere); stage.setKeyboardFocus(elsewhere);
        UiButton rejected = calendar.getDateButton(date(2024, 2, 20)); rejected.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (focused) event.cancel(); } });
        assertFalse(stage.setKeyboardFocus(rejected)); assertSame(elsewhere, stage.focus); assertEquals(date(2024, 2, 15), calendar.getFocusedDate());
    }
    @Test void viewPreflightRejectsReentrantConfigurationAndAlwaysReleasesItsGuard() {
        UiCalendar calendar = calendar(); TestStage stage = stage(); stage.addActor(calendar); calendar.focusDate(date(2024, 2, 15)); AtomicInteger attempts = new AtomicInteger();
        stage.focus.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
            if (!focused && attempts.getAndIncrement() == 0) calendar.month(2024, 4);
        }});
        assertThrows(RuntimeException.class, () -> calendar.showMonth(2024, 3)); assertEquals(2, calendar.getDisplayedMonth()); assertTrue(calendar.showMonth(2024, 3));
    }
    @Test void heldDayKeyCannotActivateTheDifferentDateBoundAfterMonthChange() {
        UiCalendar calendar = calendar(); AtomicInteger activations = new AtomicInteger(); calendar.onDateActivated(value -> activations.incrementAndGet()); UiButton held = calendar.getDateButton(date(2024, 2, 20));
        key(held, Input.Keys.SPACE, true); calendar.month(2024, 3); assertNotEquals(date(2024, 2, 20), calendar.dateForButton(held)); key(held, Input.Keys.SPACE, false);
        assertEquals(0, activations.get()); assertEquals(date(2024, 2, 15), calendar.getValue()); activate(held); assertEquals(1, activations.get());
    }
    @Test void pointerPressReleaseUsesTheStandardDayButtonAndDateActivationPath() {
        UiCalendar calendar = calendar(); calendar.setSize(320, calendar.getPrefHeight()); calendar.validate(); AtomicInteger activations = new AtomicInteger(); calendar.onDateActivated(value -> activations.incrementAndGet());
        UiButton button = calendar.getDateButton(date(2024, 2, 20)); pointer(button, InputEvent.Type.touchDown, button.getWidth() / 2, button.getHeight() / 2); assertEquals(0, activations.get());
        pointer(button, InputEvent.Type.touchUp, button.getWidth() / 2, button.getHeight() / 2); assertEquals(1, activations.get()); assertEquals(date(2024, 2, 20), calendar.getValue());
    }
    @Test void disabledHiddenDetachedAndAncestorHiddenCalendarsCancelPendingInput() {
        for (int scenario = 0; scenario < 4; scenario++) {
            UiCalendar calendar = calendar(); AtomicInteger activations = new AtomicInteger(); calendar.onDateActivated(value -> activations.incrementAndGet()); TestStage stage = stage(); Group parent = new Group(); stage.addActor(parent); parent.addActor(calendar);
            UiButton held = calendar.getDateButton(date(2024, 2, 20)); key(held, Input.Keys.SPACE, true);
            if (scenario == 0) calendar.setDisabled(true); else if (scenario == 1) calendar.setVisible(false); else if (scenario == 2) calendar.remove(); else { parent.setVisible(false); calendar.act(0); }
            key(held, Input.Keys.SPACE, false); assertEquals(0, activations.get()); assertFalse(calendar.focusDate(date(2024, 2, 20)));
        }
    }
    @Test void unavailableOrUnattachedFocusRequestsAndInvalidArgumentsDoNotChangeTheView() {
        UiCalendar calendar = calendar().range(date(2024, 2, 10), date(2024, 2, 20)); assertFalse(calendar.focusDate(date(2024, 2, 15))); TestStage stage = stage(); stage.addActor(calendar);
        assertFalse(calendar.focusDate(null)); assertFalse(calendar.focusDate(date(2024, 2, 21))); assertEquals(2, calendar.getDisplayedMonth());
        assertThrows(IllegalArgumentException.class, () -> calendar.month(0, 1)); assertThrows(IllegalArgumentException.class, () -> calendar.month(10000, 1)); assertThrows(IllegalArgumentException.class, () -> calendar.month(2024, 13));
        assertThrows(IllegalArgumentException.class, () -> calendar.firstDayOfWeek(7)); assertThrows(IllegalArgumentException.class, () -> new UiCalendar(null));
    }
    @Test void staticFramesPreserveAllButtonIdentitiesAndDoNotRebindMeasureOrPlace() {
        UiCalendar calendar = calendar(); calendar.setSize(320, calendar.getPrefHeight()); calendar.validate(); List<UiButton> identities = new ArrayList<UiButton>(calendar.getDayButtons());
        long binds = calendar.getBindCount(), measurements = calendar.getMeasurementCount(), layouts = calendar.getLayoutCount();
        for (int i = 0; i < 120; i++) { calendar.act(1f / 60); calendar.getPrefHeight(); calendar.getDayButtons(); calendar.validate(); }
        assertEquals(binds, calendar.getBindCount()); assertEquals(measurements, calendar.getMeasurementCount()); assertEquals(layouts, calendar.getLayoutCount());
        for (int i = 0; i < identities.size(); i++) assertSame(identities.get(i), calendar.getDayButtons().get(i));
    }
    @Test void narrowLargeFontAndZeroAllocationsKeepEveryVisibleCellContained() {
        UiContext ui = NoGlUiContext.create(); ui.fonts().setScaleMultiplier(1.6f); UiCalendar calendar = new UiCalendar(ui, date(2024, 2, 15));
        for (float width : new float[]{320, 180, 20, 0}) for (float height : new float[]{calendar.getPrefHeight(), 100, 0}) {
            calendar.setSize(width, height); calendar.validate();
            for (Actor child : calendar.getChildren()) if (child.isVisible()) {
                assertTrue(child.getX() >= -.001f); assertTrue(child.getY() >= -.001f); assertTrue(child.getWidth() >= 0); assertTrue(child.getHeight() >= 0);
                assertTrue(child.getRight() <= width + .001f); assertTrue(child.getTop() <= height + .001f);
            }
        }
    }
    @Test void sameLocaleCatalogReplacementRefreshesMonthWeekdaysAndAccessibleNavigation() {
        UiContext ui = NoGlUiContext.create(); UiCalendar calendar = new UiCalendar(ui, date(2024, 2, 15)); calendar.setSize(320, calendar.getPrefHeight()); calendar.validate(); long binds = calendar.getBindCount();
        ui.localization().put("date.month.2", "Custom February").put("date.weekday.0", "Custom Monday").put("calendar.previousMonth", "Earlier").put("calendar.nextMonth", "Later");
        calendar.act(0); assertEquals("Custom February 2024", calendar.getMonthLabel().getText()); assertEquals("Custom Monday", ((UiLabel)calendar.findActor("calendar-weekday-0")).getText());
        assertEquals("Earlier", calendar.getPreviousButton().getAccessibleName()); assertEquals("Later", calendar.getNextButton().getAccessibleName()); assertTrue(calendar.getBindCount() > binds);
        binds = calendar.getBindCount(); calendar.act(0); calendar.validate(); assertEquals(binds, calendar.getBindCount());
        float height = calendar.getPrefHeight(); ui.fonts().setScaleMultiplier(2); ui.metrics().setSpacingScale(1.5f); ui.metrics().setPaddingScale(1.5f); assertTrue(calendar.getPrefHeight() > height);
    }

    private static UiDateTime date(int year, int month, int day) { return new UiDateTime(year, month, day, 0, 0); }
    private static UiCalendar calendar() { return new UiCalendar(NoGlUiContext.create(), date(2024, 2, 15)); }
    private static void activate(UiButton button) { key(button, Input.Keys.ENTER, true); key(button, Input.Keys.ENTER, false); }
    private static void key(Actor actor, int code, boolean down) { InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(code); actor.fire(event); }
    private static void pointer(Actor actor, InputEvent.Type type, float x, float y) {
        Vector2 point = actor.localToStageCoordinates(new Vector2(x, y)); InputEvent event = new InputEvent(); event.setType(type); event.setStageX(point.x); event.setStageY(point.y); event.setPointer(0); event.setButton(Input.Buttons.LEFT); event.setTouchFocus(false); actor.fire(event);
    }
    private static ChangeListener veto() { return new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }; }
    private static FocusListener vetoBlur() { return new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } }; }
    private static final class Root extends Group { void bind(Stage stage) { setStage(stage); } }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class); stage.root = new Root(); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static final class TestStage extends Stage {
        Root root; Actor focus, scroll;
        private TestStage() { super((Viewport)null, (Batch)null); }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return focus; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor next) { if (!focus(focus, next, FocusListener.FocusEvent.Type.keyboard)) return false; focus = next; return true; }
        @Override public boolean setScrollFocus(Actor next) { if (!focus(scroll, next, FocusListener.FocusEvent.Type.scroll)) return false; scroll = next; return true; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public Actor hit(float x, float y, boolean touchable) { return root.hit(x, y, touchable); }
        @Override public void unfocus(Actor actor) { if (inside(focus, actor)) setKeyboardFocus(null); if (inside(scroll, actor)) setScrollFocus(null); }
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
