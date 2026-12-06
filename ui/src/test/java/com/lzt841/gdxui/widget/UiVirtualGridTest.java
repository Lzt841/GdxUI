package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.*;

class UiVirtualGridTest {
    private Files previousFiles;
    private Input previousInput;
    @BeforeEach void files() {
        previousFiles = Gdx.files;
        previousInput = Gdx.input;
        if (Gdx.files == null) Gdx.files = (Files)java.lang.reflect.Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> null);
        if (Gdx.input == null) Gdx.input = (Input)java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
            (proxy, method, args) -> method.getReturnType() == boolean.class ? false : method.getReturnType() == int.class ? 0 : null);
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; Gdx.input = previousInput; }
    @Test void hundredThousandItemsUseOnlyVisibleCellsPlusTwoOverscanRows() {
        UiVirtualGrid<Integer> grid = grid(100000).columns(4).overscan(2); size(grid, 480, 200);
        assertEquals(4, grid.getColumnCount()); assertEquals(25000, grid.getRowCount()); assertEquals(0, grid.getFirstVisibleIndex()); assertEquals(19, grid.getLastVisibleIndex());
        assertEquals(28, grid.getRenderedCellCount()); assertTrue(grid.getCreatedCellCount() <= 40); assertTrue(grid.getInstantiatedCellCount() <= 40);
        assertEquals(100000, grid.getItemCount()); assertEquals(0, grid.getCell(0).getUserObject()); assertNull(grid.getCell(99999));
        assertEquals(1_199_792, grid.getScrollPane().getMaxY());
    }

    @Test void responsiveColumnsRespectTheMinimumWidthAndRecomputeOnWindowResize() {
        UiVirtualGrid<Integer> grid = grid(1000).autoColumns(140).gap(8, 12); size(grid, 500, 180);
        assertEquals(3, grid.getColumnCount()); assertEquals(476f / 3, grid.getCellWidth(), .001);
        size(grid, 320, 180); assertEquals(2, grid.getColumnCount()); assertEquals(152, grid.getCellWidth(), .001);
        size(grid, 120, 180); assertEquals(1, grid.getColumnCount()); assertTrue(grid.getCellWidth() <= 112.01f);
        size(grid, 0, 180); assertEquals(1, grid.getColumnCount()); assertEquals(0, grid.getRenderedCellCount());
    }

    @Test void fixedColumnsRetainTheirConfigurationAtNarrowWidths() {
        UiVirtualGrid<Integer> grid = grid(100).columns(5); size(grid, 300, 160);
        assertEquals(5, grid.getColumnCount()); assertEquals(5, grid.getConfiguredColumns()); assertTrue(grid.getCellWidth() >= 0);
        grid.autoColumns(92); assertTrue(grid.isAutoColumns()); assertEquals(3, grid.getColumnCount()); grid.columns(2); assertEquals(2, grid.getColumnCount());
    }

    @Test void verticalScrollingAndCenteringUseCompleteGridRows() {
        UiVirtualGrid<Integer> grid = grid(100000).columns(4); size(grid, 480, 200); grid.scrollToIndex(50000, true);
        assertTrue(grid.getFirstVisibleRow() <= 12500); assertTrue(grid.getLastVisibleRow() >= 12500);
        Actor middle = grid.getCell(50000);
        assertEquals(50000, middle.getUserObject());
        assertEquals(0, middle.getParent().getX(), .001f);
        grid.scrollToIndex(99999); assertEquals(grid.getScrollPane().getMaxY(), grid.getScrollPane().getScrollY());
        assertEquals(24995, grid.getFirstVisibleRow()); assertEquals(24999, grid.getLastVisibleRow()); assertNull(grid.getCell(0));
    }

    @Test void largeJumpsRecycleTheSameBoundedPool() {
        UiVirtualGrid<Integer> grid = grid(100000).columns(3); size(grid, 360, 180); long created = grid.getCreatedCellCount();
        for (int item : new int[]{50000, 99999, 0, 24567, 76543, 99999}) grid.scrollToIndex(item);
        assertEquals(99999, grid.getCell(99999).getUserObject()); assertTrue(grid.getFirstVisibleIndex() <= 99999); assertEquals(99999, grid.getLastVisibleIndex()); assertTrue(grid.getInstantiatedCellCount() <= 27);
        assertTrue(grid.getCreatedCellCount() <= created + 6);
    }

    @Test void scrollByPixelsRebindsOnlyRowsCrossed() {
        UiVirtualGrid<Integer> grid = grid(10000).columns(4).overscan(0); size(grid, 480, 192);
        Actor retained = grid.getCell(4); long binds = grid.getBindCount(), created = grid.getCreatedCellCount(); scroll(grid, 48);
        assertSame(retained, grid.getCell(4)); assertEquals(binds + 4, grid.getBindCount()); assertEquals(created, grid.getCreatedCellCount());
        scroll(grid, 49); assertEquals(binds + 8, grid.getBindCount());
    }

    @Test void partialCellsGapOnlyRegionsAndExactRowBoundariesReportVisibleRows() {
        UiVirtualGrid<Integer> grid = grid(20).columns(2).gap(8, 8).overscan(0); size(grid, 220, 47);
        assertEquals(0, grid.getFirstVisibleRow()); assertEquals(0, grid.getLastVisibleRow()); assertEquals(0, grid.getFirstVisibleIndex()); assertEquals(1, grid.getLastVisibleIndex());
        scroll(grid, 44); assertEquals(1, grid.getFirstVisibleRow()); assertEquals(1, grid.getLastVisibleRow());
        size(grid, 220, 0); assertEquals(-1, grid.getFirstVisibleRow()); assertEquals(-1, grid.getFirstVisibleIndex()); assertEquals(0, grid.getRenderedCellCount());
        size(grid, 220, 4); scroll(grid, 44); assertEquals(-1, grid.getFirstVisibleRow()); assertEquals(-1, grid.getLastVisibleRow());
        size(grid, 220, 48); scroll(grid, 0); assertEquals(0, grid.getLastVisibleRow());
    }

    @Test void emptyContentAndZeroWidthNeverCreateCells() {
        UiVirtualGrid<Integer> grid = grid(10000); size(grid, 0, 200); assertEquals(0, grid.getInstantiatedCellCount()); assertEquals(-1, grid.getFirstVisibleIndex());
        size(grid, 480, 200); assertTrue(grid.getInstantiatedCellCount() > 0); grid.items(Collections.emptyList()); grid.validate();
        assertEquals(0, grid.getItemCount()); assertEquals(0, grid.getRowCount()); assertEquals(0, grid.getScrollPane().getMaxY());
        assertEquals(0, grid.getInstantiatedCellCount()); assertEquals(-1, grid.getLastVisibleIndex());
    }

    @Test void snapshotsRefreshAndShrinkClampScrollWithoutRecreatingTheVisiblePool() {
        UiVirtualGrid<Integer> grid = grid(10000).columns(4); size(grid, 480, 200); grid.scrollToIndex(9999);
        List<Integer> source = new ArrayList<Integer>(Arrays.asList(7, null, 9)); Actor old = grid.getCell(9999);
        grid.items(source).validate(); source.clear(); assertEquals(Arrays.asList(7, null, 9), grid.getItems());
        assertEquals(0, grid.getScrollPane().getScrollY()); assertEquals(3, grid.getItemCount()); assertEquals(7, grid.getCell(0).getUserObject());
        assertNull(grid.getCell(1).getUserObject()); assertEquals(9, grid.getCell(2).getUserObject()); grid.items(Collections.emptyList()); grid.validate(); assertEquals(0, grid.getScrollPane().getMaxY());
    }

    @Test void refreshRebindsVisibleDataInPlaceAndRepeatedFramesStayStable() {
        UiVirtualGrid<Integer> grid = grid(10000).columns(4); size(grid, 480, 200); long bind = grid.getBindCount(), created = grid.getCreatedCellCount(), placements = grid.getCellLayoutCount();
        Actor cell = grid.getCell(0); grid.refresh(); grid.validate(); assertSame(cell, grid.getCell(0)); assertEquals(bind + grid.getRenderedCellCount(), grid.getBindCount());
        bind = grid.getBindCount(); created = grid.getCreatedCellCount(); placements = grid.getCellLayoutCount();
        for (int i = 0; i < 120; i++) { grid.act(1f / 60); grid.getPrefHeight(); grid.validate(); }
        assertEquals(bind, grid.getBindCount()); assertEquals(created, grid.getCreatedCellCount()); assertEquals(placements, grid.getCellLayoutCount());
    }

    @Test void changingCellHeightOrGapsKeepsItemIdentityAndRecomputesScrollExtent() {
        UiVirtualGrid<Integer> grid = grid(100).columns(2); size(grid, 220, 100); Actor first = grid.getCell(0); long binds = grid.getBindCount();
        grid.cellHeight(60).gap(10, 10).validate(); assertSame(first, grid.getCell(0)); assertEquals(60, first.getHeight());
        assertEquals(binds, grid.getBindCount()); assertEquals(3390, grid.getScrollPane().getMaxY(), .001f);
    }

    @Test void resizingAcrossColumnCountsKeepsEachBoundActorsItemIdentityAndFocus() {
        UiVirtualGrid<Integer> grid = grid(10000).autoColumns(120); TestStage stage = TestStage.create(); stage.addActor(grid); size(grid, 400, 180);
        Actor item = grid.getCell(4); assertSame(grid.getCell(4), item); assertTrue(stage.setKeyboardFocus(item)); long binds = grid.getBindCount();
        size(grid, 270, 180); assertEquals(2, grid.getColumnCount()); assertSame(item, grid.getCell(4)); assertSame(item, stage.getKeyboardFocus());
        assertEquals(4, item.getUserObject()); assertEquals(binds, grid.getBindCount()); assertEquals(0, grid.getScrollPane().getScrollY());
        size(grid, 700, 180); assertEquals(5, grid.getColumnCount()); assertSame(item, grid.getCell(4)); assertSame(item, stage.getKeyboardFocus());
    }

    @Test void resizingDeepContentAnchorsTheSameTopItemAndClampsAfterFewerRows() {
        UiVirtualGrid<Integer> grid = grid(100000).columns(4); size(grid, 480, 180); grid.scrollToIndex(30000);
        int anchor = grid.getFirstVisibleRow() * grid.getColumnCount(); grid.columns(6); grid.validate();
        assertEquals(anchor / 6, grid.getFirstVisibleRow()); assertTrue(grid.getFirstVisibleIndex() <= anchor); assertTrue(grid.getFirstVisibleIndex() + 6 > anchor);
        grid.items(Arrays.asList(1, 2, 3)).validate(); assertEquals(0, grid.getScrollPane().getScrollY()); assertEquals(3, grid.getItemCount());
    }

    @Test void fontAndSpacingReflowScalesCellsAndPreservesActorIdentity() {
        UiContext ui = NoGlUiContext.create(); UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 40, Actor::new, Actor::setUserObject).columns(3).items(values(100));
        size(grid, 360, 200); Actor cell = grid.getCell(0); long binds = grid.getBindCount();
        ui.fonts().setScaleMultiplier(1.5f); ui.metrics().setSpacingScale(1.2f); grid.validate();
        assertEquals(72, grid.getEffectiveCellHeight(), .001); assertEquals(72, cell.getHeight(), .001); assertSame(cell, grid.getCell(0)); assertEquals(binds, grid.getBindCount());
    }

    @Test void overscanChangesCompleteRowsWithoutRebindingTheVisibleRegion() {
        UiVirtualGrid<Integer> grid = grid(10000).columns(4).overscan(0); size(grid, 480, 192); long binds = grid.getBindCount();
        grid.overscan(0).validate(); assertEquals(binds, grid.getBindCount()); grid.overscan(3).validate();
        assertEquals(28, grid.getRenderedCellCount()); // Four viewport rows and three following overscan rows at the top.
        assertTrue(grid.getInstantiatedCellCount() <= 36);
    }

    @Test void aFocusedCellPinsItsActorAndItemWhileScrollingAndReflowsAcrossColumns() {
        UiVirtualGrid<Integer> grid = grid(100000).autoColumns(120); TestStage stage = TestStage.create(); stage.addActor(grid); size(grid, 360, 180);
        Actor focused = grid.getCell(4); assertTrue(stage.setKeyboardFocus(focused)); grid.scrollToIndex(99999); assertSame(focused, grid.getCell(4)); assertEquals(4, focused.getUserObject());
        size(grid, 220, 180); assertSame(focused, grid.getCell(4)); assertSame(focused, stage.getKeyboardFocus()); assertTrue(grid.getInstantiatedCellCount() <= 25);
        stage.setKeyboardFocus(null); grid.validate(); assertNull(grid.getCell(4));
    }

    @Test void rejectedCellFocusLossLeavesDataAndBothFocusReferencesUntouched() {
        UiVirtualGrid<Integer> grid = grid(1000).columns(4); TestStage stage = TestStage.create(); stage.addActor(grid); size(grid, 480, 200);
        Actor keyboard = grid.getCell(0), scroll = grid.getCell(1); stage.setKeyboardFocus(keyboard); stage.setScrollFocus(scroll); scroll.addListener(vetoBlur());
        long binds = grid.getBindCount(); assertThrows(IllegalStateException.class, grid::refresh); assertThrows(IllegalStateException.class, () -> grid.items(values(2)));
        assertSame(keyboard, stage.getKeyboardFocus()); assertSame(scroll, stage.getScrollFocus()); assertEquals(1000, grid.getItemCount()); assertSame(keyboard, grid.getCell(0)); assertEquals(binds, grid.getBindCount());
    }

    @Test void cancellationTimeRefocusCannotMakeTheRetiredCellChangeItemIdentity() {
        UiVirtualGrid<Integer> grid = grid(1000).columns(3).overscan(0); TestStage stage = TestStage.create(); stage.addActor(grid); size(grid, 360, 180);
        Actor first = grid.getCell(0); AtomicInteger attempts = new AtomicInteger(); stage.onCancel = actor -> { if (actor == first) { attempts.incrementAndGet(); assertFalse(stage.setKeyboardFocus(first)); } };
        grid.scrollToIndex(999); assertTrue(attempts.get() > 0); assertNull(stage.getKeyboardFocus()); assertNull(grid.getCell(0)); assertTrue(grid.getInstantiatedCellCount() <= 27);
    }

    @Test void realNestedEditorDoesNotHaveItsArrowNavigationCapturedByTheGrid() {
        UiContext ui = NoGlUiContext.create();
        UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 64, () -> new UiTextField(ui, ""), (actor, item) -> ((UiTextField)actor).setText("Text " + item)).columns(2).items(values(10));
        size(grid, 320, 140); UiTextField editor = (UiTextField)grid.getCell(0); editor.setText("abcd"); editor.model().end(false);
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(Input.Keys.LEFT); editor.fire(event);
        assertEquals(3, editor.getCaretPosition()); assertEquals(0, grid.getFirstVisibleIndex());
    }

    @Test void passwordAndSearchCompositeLifecycleResetsRevealAndSubmitWhenRecycled() {
        UiContext ui = NoGlUiContext.create(); AtomicInteger searches = new AtomicInteger();
        UiVirtualGrid<Integer> passwords = new UiVirtualGrid<Integer>(ui, 52, () -> new UiPasswordField(ui), (actor, item) -> ((UiPasswordField)actor).text("Secret " + item)).columns(1).items(values(100)).overscan(0);
        size(passwords, 200, 52); UiPasswordField password = (UiPasswordField)passwords.getCell(0); assertTrue(password.setRevealed(true)); passwords.scrollToIndex(99);
        assertSame(password, passwords.getCell(99)); assertEquals("Secret 99", password.getText()); assertFalse(password.isRevealed());
        UiVirtualGrid<Integer> searchesGrid = new UiVirtualGrid<Integer>(ui, 52,
            () -> new UiSearchField(ui).onSearch(value -> searches.incrementAndGet()), (actor, item) -> ((UiSearchField)actor).text("Query " + item)).columns(1).items(values(100)).overscan(0);
        size(searchesGrid, 200, 52); UiSearchField search = (UiSearchField)searchesGrid.getCell(0); InputEvent enter = new InputEvent(); enter.setType(InputEvent.Type.keyDown); enter.setKeyCode(Input.Keys.ENTER); search.getField().fire(enter);
        searchesGrid.scrollToIndex(99); assertSame(search, searchesGrid.getCell(99)); enter = new InputEvent(); enter.setType(InputEvent.Type.keyDown); enter.setKeyCode(Input.Keys.ENTER); search.getField().fire(enter);
        assertEquals(2, searches.get()); assertEquals("Query 99", search.getText());
    }

    @Test void commandPaletteAndNestedEditorsAreRetiredBeforeRebinding() {
        UiContext ui = NoGlUiContext.create(); UiCommandPalette.Command[] commands = new UiCommandPalette.Command[100];
        for (int i = 0; i < commands.length; i++) commands[i] = UiCommandPalette.Command.action("cmd" + i, "Command " + i, () -> {});
        UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 180, () -> new UiCommandPalette(ui), (actor, item) -> {
            UiCommandPalette palette = (UiCommandPalette)actor; palette.commands(Collections.singletonList(commands[item]));
        }).columns(1).items(values(100)).overscan(0);
        size(grid, 240, 180); UiCommandPalette palette = (UiCommandPalette)grid.getCell(0); assertEquals("cmd0", palette.getCommands().get(0).getKey());
        grid.scrollToIndex(99); assertSame(palette, grid.getCell(99)); assertEquals("cmd99", palette.getCommands().get(0).getKey()); assertEquals(1, palette.getResults().getItemCount());
    }

    @Test void nativeImeSessionIsInvalidatedBeforeAsyncFinalCompositionOnRecycle() {
        UiContext ui = NoGlUiContext.create(); DelayedAdapter adapter = new DelayedAdapter(); ui.setTextInputAdapter(adapter);
        UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 60, () -> new UiTextField(ui, ""), (actor, item) -> ((UiTextField)actor).setText("Item " + item)).columns(1).items(values(20)).overscan(0);
        TestStage stage = TestStage.create(); stage.addActor(grid); size(grid, 240, 60); UiTextField field = (UiTextField)grid.getCell(0); stage.setKeyboardFocus(field); field.requestNativeInput();
        stage.setKeyboardFocus(null); grid.scrollToIndex(19); assertSame(field, grid.getCell(19)); adapter.retired.updateComposition("STALE", 5, 5, -1, -1); adapter.retired.closed();
        assertEquals("Item 19", field.getText()); assertNull(adapter.live);
    }

    @Test void bindersCannotReenterMutationAndThrowingBindersLeaveTheCellRetired() {
        AtomicInteger attempts = new AtomicInteger(); @SuppressWarnings("unchecked") final UiVirtualGrid<Integer>[] holder = new UiVirtualGrid[1];
        holder[0] = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 40, Actor::new, (actor, item) -> {
            if (attempts.getAndIncrement() == 0) holder[0].items(values(2)); actor.setUserObject(item);
        }).columns(2);
        holder[0].items(values(100)); holder[0].setSize(300, 160); assertThrows(IllegalStateException.class, holder[0]::validate); holder[0].validate(); assertEquals(100, holder[0].getItemCount());
        AtomicInteger failure = new AtomicInteger(); UiVirtualGrid<Integer> broken = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 40, Actor::new, (actor, value) -> { if (failure.getAndIncrement() == 0) throw new IllegalStateException("binder"); actor.setUserObject(value); }).columns(2).items(values(100));
        broken.setSize(300, 160); assertThrows(IllegalStateException.class, broken::validate); broken.validate(); assertEquals(0, broken.getCell(0).getUserObject());
    }

    @Test void hiddenAndCrossStageFocusReferencesCannotDeliverStaleKeyboardInput() {
        UiContext ui = NoGlUiContext.create();
        UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 60, () -> new UiTextField(ui),
            (actor, value) -> ((UiTextField)actor).setText("Asset " + value)).columns(1).items(values(100));
        TestStage original = TestStage.create(), next = TestStage.create(); original.addActor(grid); size(grid, 220, 100);
        UiTextField editor = (UiTextField)grid.getCell(0); original.setKeyboardFocus(editor); editor.addListener(vetoBlur());
        grid.setVisible(false); InputEvent hidden = new InputEvent(); hidden.setType(InputEvent.Type.keyTyped); hidden.setCharacter('X'); hidden.setStage(original); editor.fire(hidden);
        assertEquals("Asset 0", editor.getText());
        grid.setVisible(true); next.addActor(grid); grid.validate();
        InputEvent stale = new InputEvent(); stale.setType(InputEvent.Type.keyTyped); stale.setCharacter('Y'); stale.setStage(original); editor.fire(stale);
        assertEquals("Asset 0", editor.getText()); assertSame(next, grid.getStage());
    }

    @Test void invalidDimensionsDataIndicesAndStructuralMutationFailClearly() {
        UiContext ui = NoGlUiContext.create();
        for (float value : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}) assertThrows(IllegalArgumentException.class, () -> new UiVirtualGrid<Integer>(ui, value, Actor::new, Actor::setUserObject));
        UiVirtualGrid<Integer> grid = grid(10);
        assertThrows(IllegalArgumentException.class, () -> grid.columns(0)); assertThrows(IllegalArgumentException.class, () -> grid.autoColumns(0));
        assertThrows(IllegalArgumentException.class, () -> grid.cellHeight(Float.MAX_VALUE)); assertThrows(IllegalArgumentException.class, () -> grid.gap(-1));
        assertThrows(IllegalArgumentException.class, () -> grid.overscan(-1)); assertThrows(IllegalArgumentException.class, () -> grid.items(null));
        assertThrows(IndexOutOfBoundsException.class, () -> grid.scrollToIndex(-1)); assertThrows(IndexOutOfBoundsException.class, () -> grid.scrollToIndex(10));
        assertThrows(UnsupportedOperationException.class, () -> grid.addActor(new Actor())); assertThrows(UnsupportedOperationException.class, grid::clearChildren);
    }

    @Test void hugeExtentsFailBeforeReplacingDataOrGeometry() {
        UiVirtualGrid<Integer> grid = grid(100000); int count = grid.getItemCount();
        List<Integer> enormous = new java.util.AbstractList<Integer>() { @Override public Integer get(int index) { return index; } @Override public int size() { return Integer.MAX_VALUE; } };
        UiVirtualGrid<Integer> tall = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 1e30f, Actor::new, Actor::setUserObject);
        assertThrows(IllegalArgumentException.class, () -> tall.items(enormous)); assertTrue(tall.getItems().isEmpty()); assertEquals(count, grid.getItemCount());
        assertThrows(IllegalArgumentException.class, () -> grid.gap(Float.MAX_VALUE)); assertEquals(8, grid.getHorizontalGap());
    }

    @Test void cellFactoryMustReturnANewUnattachedActor() {
        Group former = new Group(); Actor child = new Actor(); former.addActor(child);
        UiVirtualGrid<Integer> invalid = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 40, () -> child, Actor::setUserObject).columns(2).items(values(100)); invalid.setSize(300, 160);
        assertThrows(IllegalArgumentException.class, invalid::validate); assertSame(former, child.getParent());
        Actor duplicate = new Actor(); UiVirtualGrid<Integer> shared = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 40, () -> duplicate, Actor::setUserObject).columns(2).items(values(100)); shared.setSize(300, 160);
        assertThrows(IllegalArgumentException.class, shared::validate); assertEquals(1, ((Group)shared.getScrollPane().getActor()).getChildren().size);
    }

    @Test void cellSizeAndPlacementDoNotConsultNaturalWidgetMeasurements() {
        UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(NoGlUiContext.create(), 48, Counting::new, Actor::setUserObject).columns(3).items(values(10000)); size(grid, 360, 150);
        for (int i = 0; i < grid.getRenderedCellCount(); i++) {
            Counting cell = (Counting)grid.getCell(i); assertEquals(grid.getCellWidth(), cell.getWidth()); assertEquals(48, cell.getHeight()); assertEquals(0, cell.prefCalls);
        }
        grid.act(.1f); assertEquals(1, ((Counting)grid.getCell(0)).acts);
    }

    private static UiVirtualGrid<Integer> grid(int count) { return new UiVirtualGrid<Integer>(NoGlUiContext.create(), 40, Actor::new, Actor::setUserObject).items(values(count)); }
    private static List<Integer> values(int count) { List<Integer> result = new ArrayList<Integer>(count); for (int i = 0; i < count; i++) result.add(i); return result; }
    private static void size(UiVirtualGrid<?> grid, float width, float height) { grid.setSize(width, height); grid.validate(); }
    private static void scroll(UiVirtualGrid<?> grid, float y) { grid.getScrollPane().setScrollY(y); grid.getScrollPane().updateVisualScroll(); grid.validate(); }
    private static FocusListener vetoBlur() { return new FocusListener() {
        @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
    }; }
    private static final class Counting extends Widget {
        int acts, prefCalls;
        @Override public float getPrefWidth() { prefCalls++; return 100; }
        @Override public float getPrefHeight() { prefCalls++; return 100; }
        @Override public void act(float delta) { acts++; }
    }
    private static final class DelayedAdapter implements UiTextInputAdapter {
        Session live, retired;
        @Override public void open(Session value) { live = value; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { if (live != null) { retired = live; live = null; } }
    }
    private static final class Root extends Group { void stage(Stage value) { setStage(value); } }
    private static final class TestStage extends Stage {
        Root root; Actor keyboard, scroll;
        java.util.function.Consumer<Actor> onCancel;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> type = Class.forName("sun.misc.Unsafe"); Field singleton = type.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)type.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class); stage.root = new Root(); stage.root.stage(stage); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public void cancelTouchFocus(Actor actor) { if (onCancel != null) onCancel.accept(actor); }
        @Override public boolean setKeyboardFocus(Actor actor) { if (!focus(keyboard, actor, FocusListener.FocusEvent.Type.keyboard)) return false; keyboard = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { if (!focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) return false; scroll = actor; return true; }
        @Override public boolean keyDown(int key) { return dispatch(key, InputEvent.Type.keyDown); }
        @Override public boolean keyUp(int key) { return dispatch(key, InputEvent.Type.keyUp); }
        private boolean dispatch(int key, InputEvent.Type type) { if (keyboard == null) return false; InputEvent event = new InputEvent(); event.setType(type); event.setKeyCode(key); event.setStage(this); return keyboard.fire(event); }
        @Override public Actor hit(float x, float y, boolean touchable) { return root.hit(x, y, touchable); }
        @Override protected void actorRemoved(Actor actor) { }
        private boolean focus(Actor old, Actor next, FocusListener.FocusEvent.Type type) {
            if (old == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (old != null && old.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(old); if (next.fire(event)) return false; }
            return true;
        }
    }
}
