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
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiTreeSelectTest {
    private Files previousFiles;
    @BeforeEach void setUp() {
        previousFiles = Gdx.files;
        // Scene2D Cell defaults need a non-null Files identity, even without file IO.
        if (Gdx.files == null) Gdx.files = (Files) Proxy.newProxyInstance(Files.class.getClassLoader(),
            new Class<?>[] {Files.class}, (proxy, method, args) -> null);
    }
    @AfterEach void tearDown() { Gdx.files = previousFiles; }

    private static UiTreeSelect example(UiContext ui) {
        return new UiTreeSelect(ui,
            new UiTreeSelect.Node("engineering", "Engineering",
                new UiTreeSelect.Node("platform", "Platform"), new UiTreeSelect.Node("apps", "Applications")),
            new UiTreeSelect.Node("design", "Design"));
    }

    @Test void standardButtonDisplaysPlaceholderThenStableKeyLabel() {
        UiTreeSelect select = example(NoGlUiContext.create());
        assertInstanceOf(UiButton.class, select);
        assertNull(select.getSelectedKey()); assertEquals("Select an item", select.getText());
        assertTrue(select.setSelectedKey("platform"));
        assertEquals("platform", select.getSelectedKey());
        assertEquals("Platform", select.getSelectedLabel()); assertEquals("Platform", select.getText());
        assertEquals("Platform", select.getAccessibleName());
        assertTrue(select.setSelectedKey(null)); assertEquals("Select an item", select.getText());
    }

    @Test void duplicateLabelsAreAllowedButDuplicateKeysFailAtomically() {
        UiTreeSelect select = new UiTreeSelect(NoGlUiContext.create(),
            new UiTreeSelect.Node("one", "Same"), new UiTreeSelect.Node("two", "Same"));
        select.selectedKey("two");
        assertThrows(IllegalArgumentException.class, () -> select.items(
            new UiTreeSelect.Node("dup", "A", new UiTreeSelect.Node("dup", "B"))));
        assertEquals("two", select.getSelectedKey()); assertEquals(2, select.getItems().size());
    }

    @Test void dataArraysAndListsCannotMutateTheModel() {
        UiTreeSelect.Node[] children = {new UiTreeSelect.Node("child", "Child")};
        UiTreeSelect.Node root = new UiTreeSelect.Node("root", "Root", children);
        UiTreeSelect.Node[] roots = {root};
        UiTreeSelect select = new UiTreeSelect(NoGlUiContext.create(), roots);
        children[0] = null; roots[0] = null;
        assertEquals("child", select.getItems().get(0).getChildren().get(0).getKey());
        assertThrows(UnsupportedOperationException.class, () -> select.getItems().clear());
        assertThrows(UnsupportedOperationException.class, () -> root.getChildren().clear());
    }

    @Test void rejectedChangePreservesCaptionValueAndCallbackCount() {
        UiTreeSelect select = example(NoGlUiContext.create()).selectedKey("design");
        AtomicInteger callbacks = new AtomicInteger(); select.onChange(node -> callbacks.incrementAndGet());
        select.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                assertEquals("platform", select.getSelectedKey()); assertEquals("Platform", select.getText());
                event.cancel();
            }
        });
        assertFalse(select.setSelectedKey("platform"));
        assertEquals("design", select.getSelectedKey()); assertEquals("Design", select.getText());
        assertEquals(0, callbacks.get());
    }

    @Test void branchPolicyAndUnknownKeysAreExplicit() {
        UiTreeSelect select = example(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> select.setSelectedKey("missing"));
        assertThrows(IllegalArgumentException.class, () -> select.setSelectedKey("engineering"));
        select.allowBranchSelection(true).selectedKey("engineering");
        assertEquals("engineering", select.getSelectedKey());
        select.allowBranchSelection(false);
        assertNull(select.getSelectedKey()); assertFalse(select.isBranchSelectionAllowed());
    }

    @Test void externalSelectionWhileOpenExpandsAndUpdatesThePreview() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select; select.open();
        assertTrue(select.setSelectedKey("platform"));
        assertEquals("platform", select.getTreeView().getSelected().getValue());
        assertTrue(select.getTreeView().getRoots().get(0).isExpanded()); assertTrue(select.isOpen());
        select.close();
    }

    @Test void throwingOrReentrantChangeListenersRollBackWithoutLeavingTheControlLocked() {
        UiTreeSelect select = example(NoGlUiContext.create()).selectedKey("design");
        int[] invocations = {0}, accepted = {0};
        select.onChange(node -> accepted[0]++);
        ChangeListener listener = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (invocations[0]++ == 0) select.setSelectedKey("apps");
            }
        };
        select.addListener(listener);
        RuntimeException failure = assertThrows(RuntimeException.class, () -> select.setSelectedKey("platform"));
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals("design", select.getSelectedKey()); assertEquals("Design", select.getText());
        assertEquals(0, accepted[0]);
        // Actor.notify in libGDX 1.14 does not balance its listener iteration after a thrown
        // callback. Keep the now-successful listener installed rather than testing deferred removal.
        assertTrue(select.setSelectedKey("platform")); assertEquals("Platform", select.getText());
        assertEquals(2, invocations[0]); assertEquals(1, accepted[0]);
    }

    @Test void cancelledBranchClearKeepsPolicyConsistent() {
        UiTreeSelect select = example(NoGlUiContext.create()).allowBranchSelection(true).selectedKey("engineering");
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        select.allowBranchSelection(false);
        assertTrue(select.isBranchSelectionAllowed()); assertEquals("engineering", select.getSelectedKey());
    }

    @Test void replacementPreservesKeyAndExpansionButRefreshesLabels() {
        UiTreeSelect select = example(NoGlUiContext.create()).selectedKey("platform");
        select.getTreeView().getRoots().get(0).setExpanded(true);
        AtomicInteger callbacks = new AtomicInteger(); select.onChange(node -> callbacks.incrementAndGet());
        select.items(new UiTreeSelect.Node("engineering", "Engineering 2",
            new UiTreeSelect.Node("platform", "Platform 2")));
        assertEquals("platform", select.getSelectedKey()); assertEquals("Platform 2", select.getText());
        assertTrue(select.getTreeView().getRoots().get(0).isExpanded()); assertEquals(0, callbacks.get());
        select.items(new UiTreeSelect.Node("other", "Other"));
        assertNull(select.getSelectedKey()); assertEquals(0, callbacks.get());
    }

    @Test void cancelledConfirmationKeepsPreviewOpenAndCommittedValueUnchanged() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select;
        select.selectedKey("design"); select.open();
        UiTreeView.Node root = select.getTreeView().getRoots().get(0); root.setExpanded(true);
        select.getTreeView().setSelected(root.getChildren().get(0));
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        assertFalse(select.confirmSelection()); assertTrue(select.isOpen());
        assertEquals("design", select.getSelectedKey());
        assertEquals("platform", select.getTreeView().getSelected().getValue());
        select.close();
    }

    @Test void branchPreviewNeedsExplicitPolicyAndConfirmation() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select; select.open();
        select.getTreeView().setSelected(select.getTreeView().getRoots().get(0));
        assertFalse(select.confirmSelection()); assertTrue(select.isOpen()); assertNull(select.getSelectedKey());
        select.allowBranchSelection(true);
        assertTrue(select.confirmSelection()); assertFalse(select.isOpen()); assertEquals("engineering", select.getSelectedKey());
    }

    @Test void enterCommitsALeafWhileEscapeDiscardsPreview() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select; select.open();
        UiTreeView.Node root = select.getTreeView().getRoots().get(0); root.setExpanded(true);
        select.getTreeView().setSelected(root.getChildren().get(0));
        assertTrue(key(select.getTreeView(), Input.Keys.ESCAPE));
        assertFalse(select.isOpen()); assertNull(select.getSelectedKey());
        select.open(); select.getTreeView().setSelected(root.getChildren().get(1));
        assertTrue(key(select.getTreeView(), Input.Keys.ENTER));
        assertFalse(select.isOpen()); assertEquals("apps", select.getSelectedKey());
    }

    @Test void branchEnterExpandsAndArrowNavigationDoesNotCommit() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select; select.open();
        UiTreeView tree = select.getTreeView();
        key(tree, Input.Keys.DOWN); key(tree, Input.Keys.ENTER);
        assertTrue(tree.getRoots().get(0).isExpanded()); assertTrue(select.isOpen());
        key(tree, Input.Keys.DOWN);
        assertEquals("platform", tree.getSelected().getValue()); assertNull(select.getSelectedKey());
        select.close();
    }

    @Test void tabRemainsWithinThePopupAndSkipsDisabledConfirm() {
        Fixture fixture = new Fixture(); fixture.select.open();
        UiTreeView tree = fixture.select.getTreeView(); Actor popup = tree.getParent().getParent();
        key(tree, Input.Keys.TAB); assertEquals("tree-select-cancel", fixture.stage.focus.getName());
        key(fixture.stage.focus, Input.Keys.TAB); assertSame(tree, fixture.stage.focus);
        tree.setSelected(tree.getRoots().get(1));
        key(tree, Input.Keys.TAB); key(fixture.stage.focus, Input.Keys.TAB);
        assertEquals("tree-select-confirm", fixture.stage.focus.getName());
        assertTrue(fixture.stage.focus.isDescendantOf(popup));
        fixture.select.close();
    }

    @Test void outsidePointerDownClosesWithoutChangingSelection() {
        Fixture fixture = new Fixture(); fixture.select.open();
        Actor popup = fixture.select.getTreeView().getParent().getParent();
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchDown);
        event.setButton(Input.Buttons.LEFT); event.setTouchFocus(false); event.setStageX(1); event.setStageY(1);
        popup.fire(event);
        assertFalse(fixture.select.isOpen()); assertNull(fixture.select.getSelectedKey());
    }

    @Test void closingRestoresKeyboardAndScrollFocusWithoutStealingNewFocus() {
        Fixture fixture = new Fixture(); Actor previous = new Actor(); fixture.stage.addActor(previous);
        fixture.stage.focus = previous; fixture.stage.scroll = previous;
        fixture.select.open(); assertSame(fixture.select.getTreeView(), fixture.stage.focus);
        fixture.select.close(); assertSame(previous, fixture.stage.focus); assertSame(previous, fixture.stage.scroll);
        fixture.select.open(); Actor next = new Actor(); fixture.stage.addActor(next);
        fixture.stage.focus = next; fixture.stage.scroll = next;
        fixture.select.close(); assertSame(next, fixture.stage.focus); assertSame(next, fixture.stage.scroll);
    }

    @Test void disablingHidingAndDetachingCloseImmediately() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select;
        select.open(); select.setDisabled(true); assertFalse(select.isOpen());
        select.setDisabled(false); select.open(); select.setVisible(false); assertFalse(select.isOpen());
        select.setVisible(true); select.open(); select.remove(); assertFalse(select.isOpen());
        assertNull(fixture.stage.focus); assertNull(select.getTreeView().getParent());
    }

    @Test void hiddenAncestorsMovingOwnersAndResizeCloseOnThePopupTick() {
        Fixture fixture = new Fixture(); Group group = new Group(); fixture.stage.addActor(group); group.addActor(fixture.select);
        fixture.select.open(); group.setVisible(false); fixture.stage.root.act(.016f);
        assertFalse(fixture.select.isOpen()); assertNull(fixture.stage.focus);
        group.setVisible(true); fixture.select.open(); fixture.select.moveBy(10, 0); fixture.stage.root.act(.016f);
        assertFalse(fixture.select.isOpen());
        fixture.select.open(); fixture.stage.width += 10; fixture.stage.root.act(.016f);
        assertFalse(fixture.select.isOpen());
    }

    @Test void popupClosesAfterKeyboardFocusLeavesAndPreservesTheNewOwner() {
        Fixture fixture = new Fixture(); Actor next = new Actor(); fixture.stage.addActor(next);
        fixture.select.open(); fixture.stage.focus = next; fixture.stage.root.act(.016f);
        assertFalse(fixture.select.isOpen()); assertSame(next, fixture.stage.focus);
    }

    @Test void reopeningRetainsScrollAndStableTicksDoNotRebuildTreeRows() throws Exception {
        UiContext ui = NoGlUiContext.create(); UiTreeSelect.Node[] nodes = new UiTreeSelect.Node[1000];
        for (int i = 0; i < nodes.length; i++) nodes[i] = new UiTreeSelect.Node("node" + i, "Node " + i);
        UiTreeSelect select = new UiTreeSelect(ui, nodes); TestStage stage = stage(); stage.addActor(select); select.setPosition(10, 500);
        select.open(); select.getTreeView().setScrollOffset(3000);
        Field rows = UiTreeView.class.getDeclaredField("visibleRows"); rows.setAccessible(true);
        Object list = rows.get(select.getTreeView()); Object first = ((java.util.List<?>)list).get(0);
        for (int i = 0; i < 100; i++) stage.root.act(.016f);
        assertSame(list, rows.get(select.getTreeView())); assertSame(first, ((java.util.List<?>)list).get(0));
        select.close(); select.open(); assertEquals(3000, select.getTreeView().getScrollOffset()); select.close();
    }

    @Test void touchRowsPreviewAndConfirmButtonUsesStandardPressRelease() {
        Fixture fixture = new Fixture(); UiTreeSelect select = fixture.select; select.open();
        UiTreeView tree = select.getTreeView();
        pointer(tree, InputEvent.Type.touchDown, 150, tree.getHeight() - 66);
        pointer(tree, InputEvent.Type.touchUp, 150, tree.getHeight() - 66);
        assertEquals("design", tree.getSelected().getValue()); assertNull(select.getSelectedKey());
        Actor popup = tree.getParent().getParent();
        UiButton confirm = ((Group)popup).findActor("tree-select-confirm");
        pointer(confirm, InputEvent.Type.touchDown, 10, 10); pointer(confirm, InputEvent.Type.touchUp, 10, 10);
        assertEquals("design", select.getSelectedKey()); assertFalse(select.isOpen());
    }

    @Test void placeholderLocalizationDoesNotOverrideSelectedDataLabels() {
        UiContext ui = NoGlUiContext.create(); UiTreeSelect select = example(ui).localize("action.confirm");
        assertEquals("Confirm", select.getText());
        ui.setLocale("zh-CN"); select.act(.016f); assertEquals("确定", select.getText());
        select.selectedKey("design"); select.act(.016f); assertEquals("Design", select.getText());
    }

    @Test void emptyUnattachedOrDisabledControlsDoNotOpen() {
        UiTreeSelect empty = new UiTreeSelect(NoGlUiContext.create());
        assertDoesNotThrow(empty::open); assertFalse(empty.isOpen());
        Fixture fixture = new Fixture(); fixture.select.setDisabled(true); fixture.select.open(); assertFalse(fixture.select.isOpen());
        fixture.select.setDisabled(false); fixture.stage.rejectFocus = true; fixture.select.open();
        assertFalse(fixture.select.isOpen()); assertNull(fixture.select.getTreeView().getParent());
    }

    @Test void invalidInputsAndOverdeepTreesFailBeforeReplacingData() {
        UiTreeSelect select = example(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> new UiTreeSelect.Node("", "Empty"));
        assertThrows(IllegalArgumentException.class, () -> new UiTreeSelect.Node("key", null));
        assertThrows(IllegalArgumentException.class, () -> select.items((UiTreeSelect.Node[])null));
        assertThrows(IllegalArgumentException.class, () -> select.items((UiTreeSelect.Node)null));
        assertThrows(IllegalArgumentException.class, () -> select.popupSize(Float.NaN, 300));
        UiTreeSelect.Node deep = new UiTreeSelect.Node("bottom", "Bottom");
        for (int i = 0; i < 130; i++) deep = new UiTreeSelect.Node("depth" + i, "Depth", deep);
        UiTreeSelect.Node invalid = deep;
        assertThrows(IllegalArgumentException.class, () -> select.items(invalid)); assertEquals(2, select.getItems().size());
    }

    private static boolean key(Actor actor, int key) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(key);
        actor.fire(event); return event.isHandled();
    }
    private static void pointer(Actor actor, InputEvent.Type type, float x, float y) {
        Vector2 point = actor.localToStageCoordinates(new Vector2(x, y));
        InputEvent event = new InputEvent(); event.setType(type); event.setTouchFocus(false);
        event.setStageX(point.x); event.setStageY(point.y); event.setPointer(0); event.setButton(Input.Buttons.LEFT); actor.fire(event);
    }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field field = unsafe.getDeclaredField("theUnsafe"); field.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), TestStage.class);
            stage.width = 390; stage.height = 640; stage.root = new Root(); stage.root.setSize(stage.width, stage.height); stage.root.bind(stage);
            return stage;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static final class Root extends Group { void bind(Stage stage) { super.setStage(stage); } }
    private static final class Fixture {
        final TestStage stage = stage();
        final UiTreeSelect select = example(NoGlUiContext.create());
        Fixture() { select.setBounds(20, 500, 240, 36); stage.addActor(select); }
    }
    /** Only scene ownership and focus, with no batch, viewport or graphics initialization. */
    private static final class TestStage extends Stage {
        Root root; Actor focus, scroll; float width, height; boolean rejectFocus;
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public float getWidth() { return width; }
        @Override public float getHeight() { return height; }
        @Override public Actor getKeyboardFocus() { return focus; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (rejectFocus && actor != null) return false; focus = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { scroll = actor; return true; }
        @Override public Actor hit(float x, float y, boolean touchable) { return root.hit(x, y, touchable); }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) {
            if (focus != null && focus.isDescendantOf(actor)) focus = null;
            if (scroll != null && scroll.isDescendantOf(actor)) scroll = null;
        }
    }
}
