package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.lzt841.gdxui.widget.UiTransfer.Side.SOURCE;
import static com.lzt841.gdxui.widget.UiTransfer.Side.TARGET;
import static org.junit.jupiter.api.Assertions.*;

class UiTransferTest {
    private static UiTransfer transfer() {
        return new UiTransfer(NoGlUiContext.create()).items(new UiTransfer.Item("a", "Same label"),
            new UiTransfer.Item("b", "Same label"), new UiTransfer.Item("c", "C"), new UiTransfer.Item("d", "Locked", true));
    }

    @Test void requiresStableUniqueKeysAndRejectsBadReplacementAtomically() {
        assertThrows(IllegalArgumentException.class, () -> new UiTransfer.Item(" ", "Empty"));
        assertThrows(IllegalArgumentException.class, () -> new UiTransfer.Item(null, "Null"));
        UiTransfer value = transfer();
        assertThrows(IllegalArgumentException.class, () -> value.items(new UiTransfer.Item("a", "A"), new UiTransfer.Item("a", "B")));
        assertThrows(IllegalArgumentException.class, () -> value.items(new UiTransfer.Item("x", "X"), null));
        assertEquals(4, value.getItems().size());
        assertEquals("a", value.getItems().get(0).key);
    }

    @Test void transfersMultipleKeysInMasterOrderAndReturnsThemToTheirOriginalPlace() {
        UiTransfer value = transfer();
        value.select("c", true); value.select("a", true);
        assertTrue(value.moveToTarget());
        assertEquals(Arrays.asList("a", "c"), value.getTargetKeys());
        assertEquals(0, value.getSelectedCount(SOURCE));
        assertEquals("b", value.getSourceItems().get(0).key);
        value.select("a", true); assertTrue(value.moveToSource());
        assertEquals(Collections.singletonList("c"), value.getTargetKeys());
        assertEquals("a", value.getSourceItems().get(0).key);
        assertEquals("b", value.getSourceItems().get(1).key);
    }

    @Test void disabledItemsCannotBeSelectedOrMovedByUserOperations() {
        UiTransfer value = transfer().targetKeys("d");
        assertFalse(value.select("d", true));
        value.selectAll(TARGET, true); assertEquals(0, value.getSelectedCount(TARGET));
        assertFalse(value.moveToSource());
        value.selectAll(SOURCE, true); assertEquals(3, value.getSelectedCount(SOURCE));
        assertTrue(value.moveToTarget());
        assertEquals(Arrays.asList("a", "b", "c", "d"), value.getTargetKeys());
    }

    @Test void cancelledChangeRestoresMembershipSelectionsAndActionAvailability() {
        UiTransfer value = transfer(); value.select("b", true);
        int[] callbacks = {0}; value.onChange(keys -> callbacks[0]++);
        ChangeListener reject = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                assertEquals(Collections.singletonList("b"), value.getTargetKeys());
                assertEquals(1, value.getTargetItems().size()); event.cancel();
            }
        };
        value.addListener(reject); assertFalse(value.moveToTarget());
        assertTrue(value.getTargetKeys().isEmpty()); assertEquals(Collections.singletonList("b"), value.getSelectedKeys(SOURCE));
        assertFalse(value.getAddButton().isDisabled()); assertEquals(0, callbacks[0]);
        value.removeListener(reject); assertTrue(value.moveToTarget()); assertEquals(1, callbacks[0]);
    }

    @Test void programmaticMembershipIsCancellableAndUnknownKeysDoNotChangeIt() {
        UiTransfer value = transfer().targetKeys("c", "a", "a");
        assertEquals(Arrays.asList("a", "c"), value.getTargetKeys());
        assertThrows(IllegalArgumentException.class, () -> value.targetKeys("b", "unknown"));
        assertEquals(Arrays.asList("a", "c"), value.getTargetKeys());
        value.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        assertFalse(value.setTargetKeys(Collections.singleton("b")));
        assertEquals(Arrays.asList("a", "c"), value.getTargetKeys());
    }

    @Test void acceptedCallbackSeesImmutableSnapshotAndNoopsDoNotFireEvents() {
        UiTransfer value = transfer(); int[] events = {0}, callbacks = {0};
        value.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { events[0]++; } });
        value.onChange(keys -> {
            callbacks[0]++; assertEquals(value.getTargetKeys(), keys);
            assertThrows(UnsupportedOperationException.class, () -> keys.add("x"));
        });
        assertFalse(value.moveToTarget()); assertFalse(value.setTargetKeys(Collections.emptyList()));
        value.select("a", true); assertEquals(0, events[0]);
        value.moveToTarget(); value.targetKeys("a");
        assertEquals(1, callbacks[0]); assertEquals(1, events[0]);
    }

    @Test void listenerFailureRestoresStateAndDoesNotLeaveReentrantGuardArmed() {
        UiTransfer value = transfer(); value.select("a", true);
        int[] invocations = {0}, accepted = {0}; value.onChange(keys -> accepted[0]++);
        ChangeListener broken = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (invocations[0]++ == 0) throw new IllegalStateException("Rejected");
            }
        };
        value.addListener(broken);
        RuntimeException failure = assertThrows(RuntimeException.class, value::moveToTarget);
        assertInstanceOf(IllegalStateException.class, failure.getCause()); assertEquals("Rejected", failure.getCause().getMessage());
        assertTrue(value.getTargetKeys().isEmpty()); assertEquals(1, value.getSelectedCount(SOURCE));
        assertEquals(0, accepted[0]);
        // libGDX 1.14 Actor.notify leaves listener iteration open when a callback throws.
        // A one-shot failure verifies rollback/recovery without relying on deferred listener removal.
        assertTrue(value.moveToTarget()); assertEquals(Collections.singletonList("a"), value.getTargetKeys());
        assertEquals(2, invocations[0]); assertEquals(1, accepted[0]);
    }

    @Test void reentrantMembershipMutationIsRejectedAndOuterTransactionRollsBack() {
        UiTransfer value = transfer(); value.select("a", true);
        int[] invocations = {0};
        ChangeListener nested = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { if (invocations[0]++ == 0) value.targetKeys("b"); }
        };
        value.addListener(nested);
        RuntimeException failure = assertThrows(RuntimeException.class, value::moveToTarget);
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertTrue(value.getTargetKeys().isEmpty()); assertEquals(Collections.singletonList("a"), value.getSelectedKeys(SOURCE));
        assertTrue(value.moveToTarget()); assertEquals(Collections.singletonList("a"), value.getTargetKeys());
        assertEquals(2, invocations[0]);
    }

    @Test void replacementPreservesSurvivingKeysButPrunesDisabledAndRemovedSelections() {
        UiTransfer value = transfer().targetKeys("b", "c");
        value.select("b", true); value.select("a", true);
        value.items(new UiTransfer.Item("c", "Updated C"), new UiTransfer.Item("a", "Locked A", true), new UiTransfer.Item("x", "New"));
        assertEquals(Collections.singletonList("c"), value.getTargetKeys());
        assertEquals(0, value.getSelectedCount(SOURCE)); assertEquals(0, value.getSelectedCount(TARGET));
        assertEquals("Updated C", value.getTargetItems().get(0).label);
    }

    @Test void snapshotsAreReadOnlyAndRemainStableAcrossLaterMutations() {
        UiTransfer value = transfer().targetKeys("b");
        List<String> original = value.getTargetKeys(); List<UiTransfer.Item> items = value.getItems();
        assertThrows(UnsupportedOperationException.class, () -> original.clear());
        assertThrows(UnsupportedOperationException.class, () -> items.clear());
        value.targetKeys("c"); assertEquals(Collections.singletonList("b"), original);
        assertThrows(IllegalArgumentException.class, () -> value.getRowCount(null));
    }

    @Test void disabledComponentStopsSelectionAndMovesWhileRetainingCurrentState() {
        UiTransfer value = transfer(); value.select("a", true); value.setDisabled(true);
        assertFalse(value.select("b", true)); assertFalse(value.moveToTarget());
        value.selectAll(SOURCE, true); assertEquals(1, value.getSelectedCount(SOURCE));
        assertTrue(value.getAddButton().isDisabled()); assertTrue(value.getSelectAllButton(SOURCE).isDisabled());
        value.setDisabled(false); assertFalse(value.getAddButton().isDisabled()); assertTrue(value.moveToTarget());
    }

    @Test void keyboardMovesCursorSkipsDisabledRowsAndLeavesTabAvailable() {
        UiTransfer value = new UiTransfer(NoGlUiContext.create()).items(new UiTransfer.Item("a", "A", true),
            new UiTransfer.Item("b", "B"), new UiTransfer.Item("c", "C"), new UiTransfer.Item("d", "D", true));
        value.setSize(640, 360); value.validate(); Actor rows = value.getScrollPane(SOURCE).getActor();
        assertTrue(key(rows, Input.Keys.END)); assertTrue(key(rows, Input.Keys.SPACE));
        assertEquals(Collections.singletonList("c"), value.getSelectedKeys(SOURCE));
        key(rows, Input.Keys.HOME); key(rows, Input.Keys.SPACE);
        assertEquals(Arrays.asList("b", "c"), value.getSelectedKeys(SOURCE));
        assertFalse(key(rows, Input.Keys.TAB)); key(rows, Input.Keys.ESCAPE); assertEquals(0, value.getSelectedCount(SOURCE));
    }

    @Test void wideAndNarrowLayoutsHaveIndependentScrollPanesAndContainedButtons() {
        UiTransfer value = transfer();
        value.setSize(720, 360); value.validate(); assertFalse(value.isStacked());
        assertEquals(value.getScrollPane(SOURCE).getY(), value.getScrollPane(TARGET).getY());
        assertNotSame(value.getScrollPane(SOURCE), value.getScrollPane(TARGET));
        value.setWidth(320); value.setHeight(value.getPrefHeight()); value.validate(); assertTrue(value.isStacked());
        assertTrue(value.getScrollPane(SOURCE).getParent().getY() > value.getScrollPane(TARGET).getParent().getY());
        assertTrue(value.getAddButton().getX() + value.getAddButton().getWidth() <= 320);
        assertTrue(value.getRemoveButton().getX() + value.getRemoveButton().getWidth() <= 320);
        assertTrue(value.getScrollPane(SOURCE).getHeight() > 0); assertTrue(value.getScrollPane(TARGET).getHeight() > 0);
        value.showSelectionControls(false); value.validate(); assertFalse(value.getSelectAllButton(SOURCE).isVisible());
    }

    @Test void pointerReleaseMustMatchThePressedRowAndCancelledScrollCannotSelect() {
        UiTransfer value = transfer(); value.setSize(640, 360); value.validate();
        Actor rows = value.getScrollPane(SOURCE).getActor(); float first = rows.getHeight() - 22;
        touch(rows, first, first, false); assertEquals(Collections.singletonList("a"), value.getSelectedKeys(SOURCE));
        touch(rows, first - 44, first - 88, false); assertEquals(Collections.singletonList("a"), value.getSelectedKeys(SOURCE));
        touch(rows, first - 44, first - 44, true); assertEquals(Collections.singletonList("a"), value.getSelectedKeys(SOURCE));
        touch(rows, first - 132, first - 132, false); assertEquals(Collections.singletonList("a"), value.getSelectedKeys(SOURCE));
    }

    @Test void captionCacheIsViewportBoundedAndStableUntilWidthFontOrItemsChange() throws Exception {
        UiContext ui = NoGlUiContext.create(); UiTransfer value = new UiTransfer(ui);
        UiTransfer.Item[] data = new UiTransfer.Item[2000];
        for (int i = 0; i < data.length; i++) data[i] = new UiTransfer.Item("k" + i, "A very long item caption " + i);
        value.items(data); value.setSize(640, 360); value.validate();
        Actor rows = value.getScrollPane(SOURCE).getActor(); assertTrue(rows.getHeight() >= 2000 * 44);
        String initial = caption(rows, 0, 70); assertTrue(initial.endsWith("..."));
        long count = value.getCaptionLayoutCount(); List<UiTransfer.Item> snapshot = value.getSourceItems();
        for (int frame = 0; frame < 120; frame++) {
            value.act(1f / 60); value.validate(); assertSame(initial, caption(rows, 0, 70)); assertSame(snapshot, value.getSourceItems());
        }
        assertEquals(count, value.getCaptionLayoutCount());
        for (int i = 1; i < 2000; i++) caption(rows, i, 70);
        assertNotSame(initial, caption(rows, 0, 70));
        String wider = caption(rows, 0, 140); assertTrue(wider.length() > initial.length());
        ui.fonts().setScaleMultiplier(2); assertTrue(caption(rows, 0, 140).length() < wider.length());
    }

    @Test void validatesLayoutSizesAndAllowsEmptyDatasets() {
        UiTransfer value = transfer();
        assertThrows(IllegalArgumentException.class, () -> value.breakpoint(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> value.listHeight(0));
        value.items((UiTransfer.Item[])null); assertEquals(0, value.getRowCount(SOURCE)); assertTrue(value.getTargetKeys().isEmpty());
        value.selectAll(SOURCE, true); assertFalse(value.moveToTarget());
        assertTrue(value.getSelectAllButton(SOURCE).isDisabled());
    }

    @Test void breakpointChangesInvalidateTheParentsPreferredHeight() {
        UiTransfer value = transfer().listHeight(120);
        WidgetGroup parent = new WidgetGroup(); parent.addActor(value);
        value.setWidth(800); value.setHeight(value.getPrefHeight()); parent.validate();
        float wide = value.getPrefHeight();
        value.setWidth(350);
        assertTrue(parent.needsLayout(), "A stacked transfer must remeasure its parent, not compress both lists");
        assertTrue(value.getPrefHeight() > wide * 1.8f);
        value.setHeight(value.getPrefHeight()); value.validate();
        assertTrue(value.getScrollPane(SOURCE).getHeight() >= 120);
        assertTrue(value.getScrollPane(TARGET).getHeight() >= 120);
    }

    private static boolean key(Actor actor, int key) {
        for (EventListener listener : actor.getListeners())
            if (listener instanceof InputListener && ((InputListener)listener).keyDown(new InputEvent(), key)) return true;
        return false;
    }
    private static String caption(Actor rows, int index, float width) throws Exception {
        Method method = rows.getClass().getDeclaredMethod("caption", int.class, float.class); method.setAccessible(true);
        return (String)method.invoke(rows, index, width);
    }
    private static void touch(Actor rows, float downY, float upY, boolean cancel) {
        InputListener capture = firstInputListener(rows.getCaptureListeners());
        InputListener pointer = firstInputListener(rows.getListeners());
        InputEvent event = new InputEvent();
        assertTrue(capture.touchDown(event, 12, downY, 0, Input.Buttons.LEFT), "The capture listener must receive native Stage touchUp");
        pointer.touchDown(event, 12, downY, 0, Input.Buttons.LEFT);
        if (cancel) { event.setStageX(Integer.MIN_VALUE); event.setStageY(Integer.MIN_VALUE); }
        capture.touchUp(event, 12, upY, 0, Input.Buttons.LEFT);
        pointer.touchUp(event, 12, upY, 0, Input.Buttons.LEFT);
    }
    private static InputListener firstInputListener(Iterable<EventListener> listeners) {
        for (EventListener listener : listeners) if (listener instanceof InputListener) return (InputListener)listener;
        throw new AssertionError("A pointer input listener is required");
    }
}
