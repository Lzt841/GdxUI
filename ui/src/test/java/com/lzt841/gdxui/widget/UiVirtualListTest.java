package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiVirtualListTest {
    @Test void hundredThousandItemsCreateOnlyViewportAndOverscanActors() {
        UiVirtualList<Integer> list = list(100000).overscan(2); size(list, 300, 200);
        assertEquals(0, list.getFirstVisibleIndex()); assertEquals(4, list.getLastVisibleIndex());
        assertEquals(7, list.getRenderedRowCount()); assertTrue(list.getCreatedRowCount() <= 10);
        assertEquals(100000, list.getItemCount()); assertEquals(3999800, list.getScrollPane().getMaxY());
        assertEquals(0, list.getRow(0).getUserObject()); assertNull(list.getRow(99999));
    }

    @Test void largeJumpsAndEndNavigationRecycleTheSameSmallPool() {
        UiVirtualList<Integer> list = list(100000); size(list, 300, 200);
        list.scrollToIndex(50000, true);
        assertEquals(49998, list.getFirstVisibleIndex()); assertEquals(50002, list.getLastVisibleIndex());
        assertEquals(50000, list.getRow(50000).getUserObject()); assertNull(list.getRow(0));
        long created = list.getCreatedRowCount();
        for (int index : new int[]{99999, 0, 24567, 76543, 99999}) list.scrollToIndex(index);
        assertEquals(99995, list.getFirstVisibleIndex()); assertEquals(99999, list.getLastVisibleIndex());
        assertEquals(list.getScrollPane().getMaxY(), list.getScrollPane().getScrollY());
        assertTrue(list.getCreatedRowCount() <= created + 1); assertTrue(list.getInstantiatedRowCount() <= 10);
    }

    @Test void staticFramesReuseBindingsAndPlacements() {
        UiVirtualList<Integer> list = list(10000); size(list, 300, 200);
        long binds = list.getBindCount(), created = list.getCreatedRowCount(), layouts = list.getLayoutCount();
        for (int i = 0; i < 120; i++) { list.act(1f / 60); list.getPrefHeight(); list.validate(); }
        assertEquals(binds, list.getBindCount()); assertEquals(created, list.getCreatedRowCount()); assertEquals(layouts, list.getLayoutCount());
    }

    @Test void smallScrollOnlyBindsNewlyExposedRows() {
        UiVirtualList<Integer> list = list(10000).overscan(0); size(list, 300, 200);
        Actor retained = list.getRow(1); long binds = list.getBindCount(), created = list.getCreatedRowCount();
        scroll(list, 40);
        assertEquals(1, list.getFirstVisibleIndex()); assertEquals(5, list.getLastVisibleIndex());
        assertSame(retained, list.getRow(1)); assertEquals(binds + 1, list.getBindCount()); assertEquals(created, list.getCreatedRowCount());
        scroll(list, 41);
        assertEquals(1, list.getFirstVisibleIndex()); assertEquals(6, list.getLastVisibleIndex()); assertEquals(binds + 2, list.getBindCount());
    }

    @Test void partialRowsCountAsVisibleAndExactBoundariesDoNotAddAnExtraRow() {
        UiVirtualList<Integer> list = list(10).overscan(0); size(list, 300, 81);
        assertEquals(0, list.getFirstVisibleIndex()); assertEquals(2, list.getLastVisibleIndex());
        scroll(list, 39); assertEquals(0, list.getFirstVisibleIndex()); assertEquals(2, list.getLastVisibleIndex());
        scroll(list, 40); assertEquals(1, list.getFirstVisibleIndex()); assertEquals(3, list.getLastVisibleIndex());
        size(list, 300, 80); assertEquals(1, list.getFirstVisibleIndex()); assertEquals(2, list.getLastVisibleIndex());
    }

    @Test void zeroViewportCreatesNoRowsAndCanRecover() {
        UiVirtualList<Integer> list = list(10000); size(list, 0, 200);
        assertEquals(-1, list.getFirstVisibleIndex()); assertEquals(-1, list.getLastVisibleIndex()); assertEquals(0, list.getCreatedRowCount());
        size(list, 300, 0); assertEquals(0, list.getRenderedRowCount());
        size(list, 300, 200); assertEquals(0, list.getFirstVisibleIndex()); assertEquals(7, list.getRenderedRowCount());
        size(list, 300, 0); assertEquals(0, list.getInstantiatedRowCount());
    }

    @Test void shrinkingAndEmptyingDataClampBothScrollPositions() {
        UiVirtualList<Integer> list = list(10000); size(list, 300, 200); list.scrollToIndex(9999);
        list.items(values(3)); list.validate();
        assertEquals(0, list.getScrollPane().getScrollY()); assertEquals(0, list.getScrollPane().getVisualScrollY()); assertEquals(0, list.getScrollPane().getMaxY());
        assertEquals(0, list.getFirstVisibleIndex()); assertEquals(2, list.getLastVisibleIndex());
        list.items(Collections.emptyList()); list.validate();
        assertEquals(-1, list.getFirstVisibleIndex()); assertEquals(-1, list.getLastVisibleIndex()); assertEquals(0, list.getInstantiatedRowCount());
        assertEquals(0, list.getScrollPane().getMaxY()); assertEquals(0, list.getPrefHeight());
        list.items(values(100)); list.validate(); assertEquals(0, list.getFirstVisibleIndex()); assertTrue(list.getScrollPane().getMaxY() > 0);
    }

    @Test void membershipIsAnImmutableSnapshotAndNullItemsAreBoundAsData() {
        List<Integer> source = new ArrayList<Integer>(Arrays.asList(1, null, 3)); UiVirtualList<Integer> list = list(0).items(source);
        source.clear(); size(list, 300, 200);
        assertEquals(Arrays.asList(1, null, 3), list.getItems()); assertEquals(3, list.getItemCount()); assertNull(list.getRow(1).getUserObject());
        assertThrows(UnsupportedOperationException.class, () -> list.getItems().add(4));
    }

    @Test void internalImmutableSnapshotsCanBeSharedWhilePublicMembershipRemainsDefensive() {
        List<Integer> snapshot = Collections.unmodifiableList(new ArrayList<Integer>(Arrays.asList(1, null, 3)));
        UiVirtualList<Integer> list = list(0).itemsSnapshot(snapshot); size(list, 300, 200);
        assertSame(snapshot, list.getItems()); assertNull(list.getRow(1).getUserObject());
        assertThrows(UnsupportedOperationException.class, () -> list.getItems().add(4));
        list.items(snapshot); assertNotSame(snapshot, list.getItems()); assertEquals(snapshot, list.getItems());
        assertThrows(IllegalArgumentException.class, () -> list.itemsSnapshot(null)); assertEquals(snapshot, list.getItems());
    }

    @Test void internalSnapshotReplacementKeepsFocusPreflightAndInputRetirement() {
        UiVirtualList<Integer> list = list(100); TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        List<Integer> previous = list.getItems(); Actor row = list.getRow(0); stage.setKeyboardFocus(row);
        FocusListener veto = vetoBlur(); row.addListener(veto); List<Integer> replacement = Collections.singletonList(42);
        assertThrows(IllegalStateException.class, () -> list.itemsSnapshot(replacement));
        assertSame(previous, list.getItems()); assertSame(row, stage.getKeyboardFocus()); assertEquals(0, list.getRow(0).getUserObject());
        row.removeListener(veto); list.itemsSnapshot(replacement); list.validate();
        assertSame(replacement, list.getItems()); assertNull(stage.getKeyboardFocus()); assertEquals(42, list.getRow(0).getUserObject());
    }

    @Test void refreshRebindsTheExistingPoolWithoutCreatingActors() {
        UiVirtualList<Integer> list = list(10000); size(list, 300, 200);
        long binds = list.getBindCount(), created = list.getCreatedRowCount(); Actor first = list.getRow(0);
        list.refresh(); list.validate();
        assertSame(first, list.getRow(0)); assertEquals(binds + list.getRenderedRowCount(), list.getBindCount()); assertEquals(created, list.getCreatedRowCount());
    }

    @Test void widthChangesPlaceActorsWithoutRebindingItems() {
        UiVirtualList<Integer> list = list(10000); size(list, 300, 200); long binds = list.getBindCount();
        size(list, 500, 200);
        assertEquals(492, list.getRow(0).getWidth()); assertEquals(40, list.getRow(0).getHeight()); assertEquals(binds, list.getBindCount());
    }

    @Test void fontAndSpacingScaleIncreaseFixedHeightWithoutRebindingUnchangedRows() {
        UiContext ui = NoGlUiContext.create(); UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, Actor::new, Actor::setUserObject).items(values(100));
        size(list, 300, 200); Actor first = list.getRow(0); long binds = list.getBindCount();
        ui.fonts().setScaleMultiplier(1.6f); ui.metrics().setSpacingScale(1.25f); list.validate();
        assertEquals(80, list.getEffectiveRowHeight(), .001); assertEquals(80, first.getHeight(), .001); assertEquals(binds, list.getBindCount());
        ui.fonts().setScaleMultiplier(.8f); list.validate(); assertEquals(50, list.getEffectiveRowHeight(), .001);
    }

    @Test void changingRowHeightRetainsBoundActorsAndResetsTheScrollRange() {
        UiVirtualList<Integer> list = list(100); size(list, 300, 200); Actor first = list.getRow(0); long binds = list.getBindCount();
        list.rowHeight(80); list.validate();
        assertSame(first, list.getRow(0)); assertEquals(7800, list.getScrollPane().getMaxY()); assertEquals(80, first.getHeight()); assertEquals(binds, list.getBindCount());
    }

    @Test void repeatedOverscanValuesDoNotRebindAndLargerOverscanStaysBounded() {
        UiVirtualList<Integer> list = list(10000).overscan(0); size(list, 300, 200); long binds = list.getBindCount();
        list.overscan(0); list.validate(); assertEquals(binds, list.getBindCount());
        list.overscan(4); list.validate(); assertEquals(9, list.getRenderedRowCount()); assertTrue(list.getInstantiatedRowCount() <= 14);
        list.overscan(0); list.validate(); assertEquals(5, list.getRenderedRowCount()); assertTrue(list.getInstantiatedRowCount() <= 6);
    }

    @Test void keyboardFocusedOffscreenRowsArePinnedToTheirOriginalItem() {
        UiContext ui = NoGlUiContext.create(); AtomicInteger clicks = new AtomicInteger();
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> new UiButton(ui, ""), (actor, item) -> {
            actor.setUserObject(item); ((UiButton)actor).onClick(() -> clicks.set(item + 1));
        }).items(values(10000));
        TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        Actor first = list.getRow(0); assertTrue(stage.setKeyboardFocus(first)); stage.keyDown(Input.Keys.ENTER);
        list.scrollToIndex(9999);
        assertSame(first, list.getRow(0)); assertEquals(0, first.getUserObject()); assertTrue(list.getInstantiatedRowCount() <= 11);
        stage.keyUp(Input.Keys.ENTER); assertEquals(1, clicks.get(), "The original row, never a recycled item, receives key-up");
        stage.setKeyboardFocus(null); list.validate(); assertNull(list.getRow(0));
    }

    @Test void keyboardAndScrollFocusPinAtMostTwoAdditionalRows() {
        UiVirtualList<Integer> list = list(10000); TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        Actor first = list.getRow(0), second = list.getRow(1); stage.setKeyboardFocus(first); stage.setScrollFocus(second);
        list.scrollToIndex(5000, true);
        assertSame(first, list.getRow(0)); assertSame(second, list.getRow(1)); assertTrue(list.getInstantiatedRowCount() <= 12);
        for (int i = 100; i <= 900; i += 100) list.scrollToIndex(i);
        assertTrue(list.getInstantiatedRowCount() <= 12); stage.setKeyboardFocus(null); stage.setScrollFocus(null); list.validate();
        assertNull(list.getRow(0)); assertNull(list.getRow(1));
    }

    @Test void rejectedRefreshPreservesBothFocusSnapshotsAndDataBindings() {
        UiVirtualList<Integer> list = list(1000); TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        Actor keyboard = list.getRow(0), scroll = list.getRow(1); stage.setKeyboardFocus(keyboard); stage.setScrollFocus(scroll);
        scroll.addListener(vetoBlur()); long binds = list.getBindCount();
        assertThrows(IllegalStateException.class, list::refresh);
        assertSame(keyboard, stage.getKeyboardFocus()); assertSame(scroll, stage.getScrollFocus()); assertEquals(binds, list.getBindCount());
        assertThrows(IllegalStateException.class, () -> list.items(values(3)));
        assertEquals(1000, list.getItemCount()); assertSame(keyboard, list.getRow(0));
    }

    @Test void acceptedDataChangeReleasesFocusAndNativeSessionBeforeRebinding() {
        UiContext ui = NoGlUiContext.create(); NativeAdapter adapter = new NativeAdapter(); ui.setTextInputAdapter(adapter);
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> new UiTextField(ui, ""), (actor, item) -> ((UiTextField)actor).setText("Item " + item)).items(values(100));
        TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        UiTextField field = (UiTextField)list.getRow(0); stage.setKeyboardFocus(field); field.requestNativeInput(); assertTrue(adapter.isOpenFor(field));
        list.items(Arrays.asList(42)); list.validate();
        assertNull(stage.getKeyboardFocus()); assertNull(adapter.session); assertEquals(1, adapter.closes); assertEquals("Item 42", ((UiTextField)list.getRow(0)).getText());
    }

    @Test void recycledRowsCancelPointerPressInsteadOfActivatingTheNewItemOnRelease() {
        UiContext ui = NoGlUiContext.create(); AtomicInteger clicks = new AtomicInteger();
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> {
            UiButton button = new UiButton(ui, ""); button.setFocusable(false); return button;
        }, (actor, item) -> ((UiButton)actor).onClick(clicks::incrementAndGet)).items(values(10000)).overscan(0);
        TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        UiButton first = (UiButton)list.getRow(0); pointer(first, InputEvent.Type.touchDown); assertTrue(first.isPressed());
        list.scrollToIndex(9999); assertFalse(first.isPressed());
        pointer(first, InputEvent.Type.touchUp); assertEquals(0, clicks.get()); assertTrue(stage.touchCancels > 0);
    }

    @Test void delayedNativeCompositionCannotOverwriteAnActorAfterItHasBeenRebound() {
        UiContext ui = NoGlUiContext.create(); DelayedAdapter adapter = new DelayedAdapter(); ui.setTextInputAdapter(adapter);
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> new UiTextField(ui, ""), (actor, item) -> ((UiTextField)actor).setText("Item " + item))
            .items(Arrays.asList(0)).overscan(0);
        TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 40);
        UiTextField field = (UiTextField)list.getRow(0); stage.setKeyboardFocus(field); field.requestNativeInput();
        list.items(Arrays.asList(42)); list.validate(); assertSame(field, list.getRow(0));
        adapter.retired.updateComposition("STALE", 5, 5, -1, -1); adapter.retired.closed();
        assertEquals("Item 42", field.getText()); assertTrue(field.isVisible());
    }

    @Test void revealedPasswordRowsAreMaskedBeforeTheyAreReboundToAnotherSecret() {
        UiContext ui = NoGlUiContext.create();
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 44, () -> new UiPasswordField(ui),
            (actor, item) -> ((UiPasswordField)actor).text("Secret " + item)).items(values(100)).overscan(0);
        size(list, 300, 44); UiPasswordField password = (UiPasswordField)list.getRow(0);
        assertTrue(password.setRevealed(true)); assertTrue(password.isRevealed());
        list.scrollToIndex(99);
        assertSame(password, list.getRow(99)); assertEquals("Secret 99", password.getText());
        assertFalse(password.isRevealed()); assertTrue(password.getField().isPassword()); assertTrue(password.isVisible());
    }

    @Test void recycledCompositeEditorsResetHeldSubmitStateWithoutChangingAuthoredVisibility() {
        UiContext ui = NoGlUiContext.create(); AtomicInteger searches = new AtomicInteger();
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 44, () -> new UiSearchField(ui).onSearch(value -> searches.incrementAndGet()),
            (actor, item) -> ((UiSearchField)actor).text("Query " + item)).items(values(100)).overscan(0);
        size(list, 300, 44); UiSearchField search = (UiSearchField)list.getRow(0);
        InputEvent enter = new InputEvent(); enter.setType(InputEvent.Type.keyDown); enter.setKeyCode(Input.Keys.ENTER); search.getField().fire(enter);
        assertEquals(1, searches.get()); search.getSearchButton().setVisible(false);
        list.scrollToIndex(99); assertSame(search, list.getRow(99));
        enter = new InputEvent(); enter.setType(InputEvent.Type.keyDown); enter.setKeyCode(Input.Keys.ENTER); search.getField().fire(enter);
        assertEquals(2, searches.get()); assertTrue(search.isVisible()); assertFalse(search.getSearchButton().isVisible());
    }

    @Test void cancellationListenerCannotRefocusARowWhileItIsBeingRecycled() {
        UiVirtualList<Integer> list = list(1000).overscan(0); TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        Actor first = list.getRow(0); AtomicInteger attempts = new AtomicInteger();
        stage.onCancel = actor -> { if (actor == first) { attempts.incrementAndGet(); assertFalse(stage.setKeyboardFocus(first)); } };
        list.scrollToIndex(999);
        assertTrue(attempts.get() > 0); assertNull(stage.getKeyboardFocus()); assertNull(list.getRow(0)); assertTrue(list.getInstantiatedRowCount() <= 6);
    }

    @Test void hiddenListRejectsInputAndClosesNativeInputEvenWhenFocusLossIsVetoed() {
        UiContext ui = NoGlUiContext.create(); NativeAdapter adapter = new NativeAdapter(); ui.setTextInputAdapter(adapter);
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> new UiTextField(ui, ""), (actor, item) -> ((UiTextField)actor).setText("kept")).items(values(100));
        TestStage stage = TestStage.create(); stage.addActor(list); size(list, 300, 200);
        UiTextField first = (UiTextField)list.getRow(0); stage.setKeyboardFocus(first); first.addListener(vetoBlur()); first.requestNativeInput();
        list.setVisible(false); assertNull(adapter.session); assertSame(first, stage.getKeyboardFocus());
        assertTrue(stage.keyDown(Input.Keys.BACKSPACE)); assertEquals("kept", first.getText()); assertFalse(stage.setKeyboardFocus(list.getRow(1)));
    }

    @Test void hidingAnAncestorRetiresNativeSessionOnTheNextAct() {
        UiContext ui = NoGlUiContext.create(); NativeAdapter adapter = new NativeAdapter(); ui.setTextInputAdapter(adapter);
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 40, () -> new UiTextField(ui, ""), (actor, item) -> {}).items(values(100));
        TestStage stage = TestStage.create(); Group parent = new Group(); stage.addActor(parent); parent.addActor(list); size(list, 300, 200);
        UiTextField field = (UiTextField)list.getRow(0); stage.setKeyboardFocus(field); field.requestNativeInput(); parent.setVisible(false); list.act(0);
        assertNull(adapter.session); assertNull(stage.getKeyboardFocus());
    }

    @Test void bindersCannotReenterMutationAndRecoverAfterFailure() {
        AtomicInteger attempts = new AtomicInteger(); @SuppressWarnings("unchecked") final UiVirtualList<Integer>[] holder = new UiVirtualList[1];
        holder[0] = new UiVirtualList<Integer>(NoGlUiContext.create(), 40, Actor::new, (actor, value) -> {
            if (attempts.getAndIncrement() == 0) holder[0].items(values(10)); actor.setUserObject(value);
        });
        holder[0].items(values(100)); holder[0].setSize(300, 200);
        assertThrows(IllegalStateException.class, holder[0]::validate); holder[0].validate();
        assertEquals(0, holder[0].getRow(0).getUserObject()); assertEquals(100, holder[0].getItemCount());
    }

    @Test void factoryMustReturnAnUnattachedDistinctActor() {
        Group parent = new Group(); Actor owned = new Actor(); parent.addActor(owned);
        UiVirtualList<Integer> invalid = new UiVirtualList<Integer>(NoGlUiContext.create(), 40, () -> owned, Actor::setUserObject).items(values(100)); invalid.setSize(300, 200);
        assertThrows(IllegalArgumentException.class, invalid::validate); assertSame(parent, owned.getParent());
        Actor shared = new Actor(); UiVirtualList<Integer> duplicate = new UiVirtualList<Integer>(NoGlUiContext.create(), 40, () -> shared, Actor::setUserObject).items(values(100)); duplicate.setSize(300, 200);
        assertThrows(IllegalArgumentException.class, duplicate::validate);
    }

    @Test void invalidDimensionsExtentsIndicesAndStructuralEditsFailClearly() {
        UiContext ui = NoGlUiContext.create();
        for (float value : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new UiVirtualList<Integer>(ui, value, Actor::new, Actor::setUserObject));
        UiVirtualList<Integer> list = list(10);
        assertThrows(IllegalArgumentException.class, () -> list.rowHeight(Float.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> list.overscan(-1)); assertThrows(IllegalArgumentException.class, () -> list.items(null));
        assertThrows(IndexOutOfBoundsException.class, () -> list.scrollToIndex(-1)); assertThrows(IndexOutOfBoundsException.class, () -> list.scrollToIndex(10));
        assertThrows(UnsupportedOperationException.class, () -> list.addActor(new Actor())); assertThrows(UnsupportedOperationException.class, list::clearChildren);
        size(list, 300, 200); assertNull(list.hit(-1, 20, true)); assertNull(list.hit(20, 200, true));
    }

    @Test void rowsReceiveTheirExactFixedSizeWithoutNaturalSizeMeasurement() {
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(NoGlUiContext.create(), 40, Counting::new, Actor::setUserObject).items(values(10000)); size(list, 300, 200);
        for (int i = 0; i < list.getRenderedRowCount(); i++) {
            Counting actor = (Counting)list.getRow(i); assertEquals(292, actor.getWidth()); assertEquals(40, actor.getHeight()); assertEquals(0, actor.prefCalls);
        }
        list.act(.1f); assertEquals(1, ((Counting)list.getRow(0)).acts);
    }

    private static UiVirtualList<Integer> list(int size) { return new UiVirtualList<Integer>(NoGlUiContext.create(), 40, Actor::new, Actor::setUserObject).items(values(size)); }
    private static List<Integer> values(int size) { List<Integer> values = new ArrayList<Integer>(size); for (int i = 0; i < size; i++) values.add(i); return values; }
    private static void size(UiVirtualList<?> list, float width, float height) { list.setSize(width, height); list.validate(); }
    private static void scroll(UiVirtualList<?> list, float y) { list.getScrollPane().setScrollY(y); list.getScrollPane().updateVisualScroll(); list.validate(); }
    private static FocusListener vetoBlur() { return new FocusListener() {
        @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
    }; }
    private static void pointer(Actor target, InputEvent.Type type) {
        InputEvent event = new InputEvent(); event.setType(type); event.setButton(Input.Buttons.LEFT); event.setPointer(0);
        com.badlogic.gdx.math.Vector2 at = target.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(10, 10)); event.setStageX(at.x); event.setStageY(at.y); target.fire(event);
    }
    private static final class Counting extends Widget {
        int acts, prefCalls;
        @Override public float getPrefWidth() { prefCalls++; return 100; }
        @Override public float getPrefHeight() { prefCalls++; return 100; }
        @Override public void act(float delta) { acts++; }
    }
    private static final class NativeAdapter implements UiTextInputAdapter {
        Session session; int closes;
        @Override public void open(Session session) { this.session = session; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { Session old = session; session = null; if (old != null) { closes++; old.closed(); } }
    }
    private static final class DelayedAdapter implements UiTextInputAdapter {
        Session live, retired;
        @Override public void open(Session session) { live = session; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { if (live != null) { retired = live; live = null; } }
    }
    private static final class Root extends Group { void stage(Stage value) { setStage(value); } }
    private static final class Touch {
        EventListener listener; Actor listenerActor, target; int pointer, button;
    }
    /** Real Scene2D propagation with just the backend-free Stage state required by these tests. */
    private static final class TestStage extends Stage {
        Root root; Actor keyboard, scroll; int touchCancels; List<Touch> touches; java.util.function.Consumer<Actor> onCancel;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> type = Class.forName("sun.misc.Unsafe"); Field singleton = type.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)type.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
                stage.root = new Root(); stage.root.stage(stage); stage.touches = new ArrayList<Touch>(); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (focus(keyboard, actor, FocusListener.FocusEvent.Type.keyboard)) { keyboard = actor; return true; } return false; }
        @Override public boolean setScrollFocus(Actor actor) { if (focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) { scroll = actor; return true; } return false; }
        @Override public boolean keyDown(int key) { return key(key, InputEvent.Type.keyDown); }
        @Override public boolean keyUp(int key) { return key(key, InputEvent.Type.keyUp); }
        private boolean key(int code, InputEvent.Type type) { if (keyboard == null) return false; InputEvent event = new InputEvent(); event.setType(type); event.setKeyCode(code); event.setStage(this); return keyboard.fire(event); }
        @Override public void addTouchFocus(EventListener listener, Actor listenerActor, Actor target, int pointer, int button) {
            Touch touch = new Touch(); touch.listener = listener; touch.listenerActor = listenerActor; touch.target = target; touch.pointer = pointer; touch.button = button; touches.add(touch);
        }
        @Override public void cancelTouchFocus(Actor actor) {
            touchCancels++;
            if (onCancel != null) onCancel.accept(actor);
            for (int i = touches.size() - 1; i >= 0; i--) {
                Touch touch = touches.get(i); if (touch.listenerActor != actor) continue; touches.remove(i);
                InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchUp); event.setStage(this); event.setTarget(touch.target); event.setListenerActor(touch.listenerActor);
                event.setStageX(Integer.MIN_VALUE); event.setStageY(Integer.MIN_VALUE); event.setPointer(touch.pointer); event.setButton(touch.button); touch.listener.handle(event);
            }
        }
        @Override protected void actorRemoved(Actor actor) { }
        private boolean focus(Actor previous, Actor next, FocusListener.FocusEvent.Type type) {
            if (previous == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (previous != null && previous.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(previous); if (next.fire(event)) return false; }
            return true;
        }
    }
}
