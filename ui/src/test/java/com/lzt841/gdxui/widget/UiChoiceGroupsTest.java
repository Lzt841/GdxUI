package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiChoiceGroupsTest {
    @Test void checkboxKeysStayInOptionOrderAndSnapshotsCannotMutateState() {
        UiCheckboxGroup choices = checks();
        choices.setSelectedKeys("c", "a");
        assertEquals(Arrays.asList("a", "c"), choices.getSelectedKeys());
        assertThrows(UnsupportedOperationException.class, () -> choices.getSelectedKeys().add("b"));
        assertThrows(UnsupportedOperationException.class, () -> choices.getOptionKeys().clear());
        assertTrue(choices.getOption("a").isChecked()); assertFalse(choices.getOption("b").isChecked());
    }

    @Test void checkboxBulkChangeIsAtomicAndCancelledChangesRestoreAllControls() {
        UiCheckboxGroup choices = checks().setSelectedKeys("a"); AtomicInteger events = new AtomicInteger(), callbacks = new AtomicInteger();
        choices.onChange(keys -> callbacks.incrementAndGet());
        ChangeListener veto = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                events.incrementAndGet(); assertSame(choices, event.getTarget());
                assertEquals(Arrays.asList("b", "c"), choices.getSelectedKeys());
                assertFalse(choices.getOption("a").isChecked()); assertTrue(choices.getOption("b").isChecked());
                event.cancel();
            }
        };
        choices.addListener(veto); choices.setSelectedKeys("b", "c");
        assertEquals(1, events.get()); assertEquals(0, callbacks.get());
        assertEquals(Collections.singletonList("a"), choices.getSelectedKeys());
        assertTrue(choices.getOption("a").isChecked()); assertFalse(choices.getOption("b").isChecked());
        choices.removeListener(veto); choices.setSelectedKeys("b", "c"); assertEquals(1, callbacks.get());
        choices.setSelectedKeys("c", "b"); assertEquals(1, callbacks.get());
    }

    @Test void childCheckboxMutationAndKeyboardUseGroupTransaction() {
        UiCheckboxGroup choices = checks(); AtomicInteger calls = new AtomicInteger();
        choices.onChange(keys -> calls.incrementAndGet());
        choices.getOption("b").setChecked(true);
        assertEquals(Collections.singletonList("b"), choices.getSelectedKeys()); assertEquals(1, calls.get());
        activate(choices.getOption("a")); assertEquals(Arrays.asList("a", "b"), choices.getSelectedKeys());
        assertEquals(2, calls.get());
    }

    @Test void checkboxDisabledAndReadOnlyBlockActivationButPermitProgrammaticValues() {
        UiCheckboxGroup choices = checks().optionDisabled("b", true);
        activate(choices.getOption("b")); assertTrue(choices.getSelectedKeys().isEmpty());
        choices.setDisabled(true); activate(choices.getOption("a")); assertTrue(choices.getSelectedKeys().isEmpty());
        choices.setSelectedKeys("c"); assertEquals(Collections.singletonList("c"), choices.getSelectedKeys());
        choices.setDisabled(false); assertTrue(choices.getOption("b").isDisabled()); assertFalse(choices.getOption("a").isDisabled());
        choices.setReadOnly(true); activate(choices.getOption("a")); assertEquals(Collections.singletonList("c"), choices.getSelectedKeys());
        assertFalse(choices.getOption("a").isFocusable());
        choices.setSelectedKeys("a"); assertEquals(Collections.singletonList("a"), choices.getSelectedKeys());
    }

    @Test void labelReplacementPreservesSelectionDisabledStateAndOrder() {
        UiCheckboxGroup choices = checks().setSelectedKeys("b").optionDisabled("b", true);
        UiCheckbox previous = choices.getOption("b");
        choices.optionLabel("b", "Renamed");
        assertNotSame(previous, choices.getOption("b")); assertNull(previous.getParent());
        assertEquals(Arrays.asList("a", "b", "c"), choices.getOptionKeys());
        assertTrue(choices.getOption("b").isChecked()); assertTrue(choices.getOption("b").isDisabled());
        UiCheckbox same = choices.getOption("b"); choices.optionLabel("b", "Renamed"); assertSame(same, choices.getOption("b"));
        choices.removeOption("b"); assertFalse(choices.getSelectedKeys().contains("b")); assertEquals(2, choices.getOptionCount());
        choices.clearOptions(); assertEquals(0, choices.getOptionCount());
    }

    @Test void radioInitialDataAndProgrammaticSelectionKeepExactlyOneChecked() {
        UiRadioGroup choices = radios();
        choices.addOption("d", "Fourth", true); assertEquals("d", choices.getSelectedKey());
        assertFalse(choices.getOption("a").isChecked()); assertTrue(choices.getOption("d").isChecked());
        choices.getOption("b").setChecked(true); assertEquals("b", choices.getSelectedKey());
        assertFalse(choices.getOption("d").isChecked()); assertTrue(choices.getOption("b").isChecked());
        choices.setSelectedKey(null); assertNull(choices.getSelectedKey()); assertFalse(choices.getOption("b").isChecked());
    }

    @Test void cancelledRadioChangeRollsBackValueAndBothVisualStates() {
        UiRadioGroup choices = radios(); AtomicInteger events = new AtomicInteger(), callbacks = new AtomicInteger();
        choices.onChange(key -> callbacks.incrementAndGet());
        choices.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                events.incrementAndGet(); assertEquals("b", choices.getSelectedKey());
                assertFalse(choices.getOption("a").isChecked()); assertTrue(choices.getOption("b").isChecked()); event.cancel();
            }
        });
        choices.getOption("b").setChecked(true);
        assertEquals("a", choices.getSelectedKey()); assertTrue(choices.getOption("a").isChecked());
        assertFalse(choices.getOption("b").isChecked()); assertEquals(1, events.get()); assertEquals(0, callbacks.get());
    }

    @Test void radioArrowsWrapAndSkipDisabledOrHiddenChoices() {
        UiRadioGroup choices = radios().optionDisabled("b", true);
        key(choices.getOption("a"), Input.Keys.RIGHT); assertEquals("c", choices.getSelectedKey());
        key(choices.getOption("c"), Input.Keys.RIGHT); assertEquals("a", choices.getSelectedKey());
        choices.getOption("c").setVisible(false);
        key(choices.getOption("a"), Input.Keys.RIGHT); assertEquals("a", choices.getSelectedKey());
        choices.setReadOnly(true); choices.optionDisabled("b", false);
        key(choices.getOption("a"), Input.Keys.RIGHT); activate(choices.getOption("b")); assertEquals("a", choices.getSelectedKey());
    }

    @Test void radioLabelAndDataChangesPreserveKeysAndClearRemovedSelection() {
        UiRadioGroup choices = radios().optionDisabled("a", true);
        choices.optionLabel("a", "Renamed"); assertEquals("a", choices.getSelectedKey()); assertTrue(choices.getOption("a").isChecked());
        assertTrue(choices.getOption("a").isDisabled());
        choices.removeOption("a"); assertNull(choices.getSelectedKey()); assertEquals(2, choices.getOptionCount());
        choices.clearOptions(); assertEquals(0, choices.getOptionCount());
    }

    @Test void invalidKeysAndInvalidSpacingFailBeforeChangingValues() {
        UiCheckboxGroup checks = checks(); UiRadioGroup radios = radios();
        assertThrows(IllegalArgumentException.class, () -> checks.addOption("a", "Duplicate"));
        assertThrows(IllegalArgumentException.class, () -> checks.addOption("", "Empty"));
        assertThrows(IllegalArgumentException.class, () -> checks.setSelectedKeys("missing"));
        assertThrows(IllegalArgumentException.class, () -> checks.gap(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> radios.setSelectedKey("missing"));
        assertThrows(IllegalArgumentException.class, () -> radios.gap(-1));
        assertTrue(checks.getSelectedKeys().isEmpty()); assertEquals("a", radios.getSelectedKey());
    }

    @Test void narrowGroupsWrapAndVerticalGroupsRetainChildOrdering() {
        UiCheckboxGroup choices = checks().gap(8, 4); choices.setWidth(110); choices.setHeight(choices.getPrefHeight()); choices.validate();
        assertTrue(choices.getOption("a").getY() > choices.getOption("b").getY());
        assertTrue(choices.getOption("b").getY() > choices.getOption("c").getY());
        assertEquals(choices.getPrefHeight(), choices.getMinHeight(), .001f);
        for (String key : choices.getOptionKeys()) assertTrue(choices.getOption(key).getRight() <= choices.getWidth() + .001f);
        choices.vertical(true); choices.setWidth(300); choices.setHeight(choices.getPrefHeight()); choices.validate();
        assertTrue(choices.getOption("a").getY() > choices.getOption("b").getY());
        float before = choices.getPrefHeight(); choices.getOption("b").setVisible(false); choices.act(0); assertTrue(choices.getPrefHeight() < before);
    }

    @Test void stableGroupFramesDoNotInvalidateAncestors() {
        UiContext ui = NoGlUiContext.create(); UiRadioGroup choices = new UiRadioGroup(ui).addOption("a", "Alpha").addOption("b", "Beta");
        TrackingGroup parent = new TrackingGroup(); parent.addActor(choices); choices.setWidth(300); choices.setHeight(choices.getPrefHeight()); choices.validate();
        for (int i = 0; i < 3; i++) { choices.act(0); choices.getPrefHeight(); choices.validate(); }
        parent.invalidations = 0;
        for (int i = 0; i < 120; i++) { choices.act(1f / 60); choices.getPrefHeight(); choices.validate(); }
        assertEquals(0, parent.invalidations);
    }

    @Test void structuralMutationDuringEventsIsRejectedAndSelectionRollsBack() {
        UiCheckboxGroup checks = checks();
        checks.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { checks.removeOption("a"); }
        });
        assertThrows(RuntimeException.class, () -> checks.setSelectedKeys("b"));
        assertEquals(3, checks.getOptionCount()); assertTrue(checks.getSelectedKeys().isEmpty()); assertFalse(checks.getOption("b").isChecked());
        UiRadioGroup radios = radios();
        radios.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { radios.optionLabel("a", "Changed during dispatch"); }
        });
        assertThrows(RuntimeException.class, () -> radios.setSelectedKey("b"));
        assertEquals("a", radios.getSelectedKey()); assertTrue(radios.getOption("a").isChecked()); assertFalse(radios.getOption("b").isChecked());
    }

    @Test void childCallbacksOnlyObserveAcceptedGroupChanges() {
        UiCheckboxGroup checks = checks(); AtomicInteger childCalls = new AtomicInteger();
        checks.getOption("a").onChange(value -> childCalls.incrementAndGet());
        ChangeListener veto = new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } };
        checks.addListener(veto); checks.setSelectedKeys("a"); assertEquals(0, childCalls.get());
        checks.removeListener(veto); checks.setSelectedKeys("a"); assertEquals(1, childCalls.get());
        checks.optionLabel("a", "Renamed"); checks.setSelectedKeys(); assertEquals(2, childCalls.get());
    }

    @Test void checkboxErrorRollsBackValueAndControlsAndAllowsRetry() {
        UiCheckboxGroup checks = checks().setSelectedKeys("a"); AtomicInteger calls = new AtomicInteger(), attempts = new AtomicInteger();
        checks.onChange(keys -> calls.incrementAndGet());
        AssertionError failure = new AssertionError("observer");
        ChangeListener listener = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) throw failure; }
        };
        checks.addListener(listener);
        assertSame(failure, assertThrows(AssertionError.class, () -> checks.setSelectedKeys("b", "c")));
        assertEquals(Collections.singletonList("a"), checks.getSelectedKeys());
        assertTrue(checks.getOption("a").isChecked()); assertFalse(checks.getOption("b").isChecked()); assertFalse(checks.getOption("c").isChecked());
        // Actor.notify does not end its listener-array iteration after an error;
        // retry with a one-shot failure rather than relying on listener removal.
        assertEquals(0, calls.get()); checks.setSelectedKeys("b", "c");
        assertEquals(Arrays.asList("b", "c"), checks.getSelectedKeys()); assertEquals(1, calls.get()); assertEquals(2, attempts.get());
    }

    @Test void radioErrorRollsBackValueAndControlsAndAllowsRetry() {
        UiRadioGroup radios = radios(); AtomicInteger calls = new AtomicInteger(), attempts = new AtomicInteger(); radios.onChange(key -> calls.incrementAndGet());
        AssertionError failure = new AssertionError("observer");
        ChangeListener listener = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) throw failure; }
        };
        radios.addListener(listener);
        assertSame(failure, assertThrows(AssertionError.class, () -> radios.setSelectedKey("b")));
        assertEquals("a", radios.getSelectedKey()); assertTrue(radios.getOption("a").isChecked()); assertFalse(radios.getOption("b").isChecked());
        assertEquals(0, calls.get()); radios.setSelectedKey("b");
        assertEquals("b", radios.getSelectedKey()); assertEquals(1, calls.get()); assertEquals(2, attempts.get());
    }

    @Test void ancestorCaptureCannotVetoInternalCheckboxPresentationSync() {
        UiCheckboxGroup checks = checks(); TrackingGroup root = new TrackingGroup(); root.addActor(checks);
        AtomicInteger childEvents = new AtomicInteger();
        root.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent && event.getTarget() instanceof UiCheckbox) { childEvents.incrementAndGet(); event.cancel(); }
            return false;
        });
        checks.setSelectedKeys("a", "b");
        assertEquals(Arrays.asList("a", "b"), checks.getSelectedKeys());
        assertTrue(checks.getOption("a").isChecked()); assertTrue(checks.getOption("b").isChecked()); assertEquals(0, childEvents.get());
    }

    @Test void ancestorCaptureCannotVetoInternalRadioPresentationSync() {
        UiRadioGroup radios = radios(); TrackingGroup root = new TrackingGroup(); root.addActor(radios);
        AtomicInteger childEvents = new AtomicInteger();
        root.addCaptureListener(event -> {
            if (event instanceof ChangeListener.ChangeEvent && event.getTarget() instanceof UiRadioButton) { childEvents.incrementAndGet(); event.cancel(); }
            return false;
        });
        radios.getOption("b").setChecked(true);
        assertEquals("b", radios.getSelectedKey()); assertFalse(radios.getOption("a").isChecked());
        assertTrue(radios.getOption("b").isChecked()); assertEquals(0, childEvents.get());
    }

    private static UiCheckboxGroup checks() { return new UiCheckboxGroup(NoGlUiContext.create()).addOption("a", "Alpha").addOption("b", "Beta").addOption("c", "Gamma"); }
    private static UiRadioGroup radios() { return new UiRadioGroup(NoGlUiContext.create()).addOption("a", "Alpha", true).addOption("b", "Beta").addOption("c", "Gamma"); }
    private static void activate(Actor actor) {
        key(actor, Input.Keys.SPACE); InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyUp); event.setKeyCode(Input.Keys.SPACE); actor.fire(event);
    }
    private static void key(Actor actor, int keycode) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(keycode); actor.fire(event); }
    private static final class TrackingGroup extends com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
}
