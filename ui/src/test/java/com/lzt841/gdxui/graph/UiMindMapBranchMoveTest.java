package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Structural commands and both pointer modes, without a GL context or dialogs. */
class UiMindMapBranchMoveTest {
    @Test void reparentRetainsTheBranchAndDescendantIdentitiesAndIsUndoable() {
        Fixture f = new Fixture();
        f.map.autoLayoutBranchMoves(false);
        float originalX = f.a.x, originalY = f.a.y;

        assertTrue(f.map.reparent(f.a, f.b, 0));

        assertSame(f.b, f.a.getParent());
        assertSame(f.a, f.b.getChildren().first());
        assertSame(f.a, f.leaf.parent);
        assertSame(f.a, f.map.find("a"));
        assertEquals(originalX, f.a.x, .001f);
        assertEquals(originalY, f.a.y, .001f);
        assertTrue(f.map.undo());
        assertEquals("root", f.map.find("a").parent.id);
        assertEquals("a", f.map.find("leaf").parent.id);
        assertTrue(f.map.redo());
        assertEquals("b", f.map.find("a").parent.id);
    }

    @Test void sameParentInsertionIndexAddressesTheListAfterRemoval() {
        Siblings f = new Siblings();
        assertTrue(f.map.reparent(f.a, f.root, 2));
        assertIds(f.root.getChildren(), "b", "c", "a", "d");
        assertTrue(f.map.reparent(f.d, f.root, 0));
        assertIds(f.root.getChildren(), "d", "b", "c", "a");
        assertFalse(f.map.reparent(f.d, f.root, 0));
    }

    @Test void legalNoOpsDoNotCreateHistoryOrCommitNotifications() {
        Fixture f = new Fixture();
        final int[] changes = {0}, commits = {0};
        f.map.onMapChanged(map -> changes[0]++).onBranchMoved((map, moves) -> commits[0]++);
        assertTrue(f.map.canReparent(f.a, f.root, 0));
        assertFalse(f.map.reparent(f.a, f.root, 0));
        assertFalse(f.map.moveBranch(f.a, f.b, UiMindMap.DropPosition.BEFORE));
        assertEquals(0, changes[0]);
        assertEquals(0, commits[0]);
        assertTrue(f.map.undo());
        assertNull(f.map.find("b"));
    }

    @Test void movingNonContiguousSiblingsUsesTreeOrderRatherThanSelectionOrder() {
        Siblings f = new Siblings();
        f.map.selectNodes(f.c, f.a);

        assertTrue(f.map.moveSelection(f.d, UiMindMap.DropPosition.BEFORE));

        assertIds(f.root.getChildren(), "b", "a", "c", "d");
        assertTrue(f.map.undo());
        assertIds(f.map.find("root").getChildren(), "a", "b", "c", "d");
    }

    @Test void siblingAfterAndRootMovesCalculateTheirFinalIndices() {
        Siblings f = new Siblings();
        assertTrue(f.map.moveBranch(f.a, f.c, UiMindMap.DropPosition.AFTER));
        assertIds(f.root.getChildren(), "b", "c", "a", "d");
        UiMindMap.MindNode second = f.map.addRoot("second", "Second");
        assertTrue(f.map.moveBranch(f.root, second, UiMindMap.DropPosition.AFTER));
        assertIds(f.map.getRoots(), "second", "root");
        assertTrue(f.map.reparent(f.c, null, 1));
        assertIds(f.map.getRoots(), "second", "c", "root");
        assertNull(f.c.parent);
    }

    @Test void selectedAncestorAndDescendantMoveOnceWithOneCallback() {
        Fixture f = new Fixture();
        final List<UiMindMap.BranchMove> events = new ArrayList<UiMindMap.BranchMove>();
        final int[] callbacks = {0};
        f.map.onBranchMoved((map, moves) -> {
            callbacks[0]++;
            for (UiMindMap.BranchMove move : moves) events.add(move);
        });
        f.map.selectNodes(f.leaf, f.a, f.a);

        assertTrue(f.map.moveSelection(f.b, UiMindMap.DropPosition.CHILD));

        assertEquals(1, callbacks[0]);
        assertEquals(1, events.size());
        UiMindMap.BranchMove event = events.get(0);
        assertEquals("a", event.nodeId);
        assertEquals("root", event.previousParentId);
        assertEquals("b", event.parentId);
        assertEquals(0, event.previousIndex);
        assertEquals(0, event.index);
        assertSame(f.a, f.leaf.parent);
        assertTrue(f.map.undo());
        assertTrue(f.map.redo());
        assertEquals(1, callbacks[0], "History uses onMapChanged, not a second move commit callback");
    }

    @Test void callbackIndicesReferToEachOriginalAndFinalSiblingList() {
        Siblings f = new Siblings();
        final List<UiMindMap.BranchMove> events = new ArrayList<UiMindMap.BranchMove>();
        f.map.onBranchMoved((map, moves) -> { for (UiMindMap.BranchMove move : moves) events.add(move); });
        f.map.selectNodes(f.c, f.a);

        assertTrue(f.map.moveSelection(f.d, UiMindMap.DropPosition.AFTER));

        assertIds(f.root.getChildren(), "b", "d", "a", "c");
        assertEquals(2, events.size());
        assertEquals("a", events.get(0).nodeId);
        assertEquals(0, events.get(0).previousIndex);
        assertEquals(2, events.get(0).index);
        assertEquals("c", events.get(1).nodeId);
        assertEquals(2, events.get(1).previousIndex);
        assertEquals(3, events.get(1).index);
    }

    @Test void selfDescendantAndForeignMovesAreRejectedWithoutMutations() {
        Fixture f = new Fixture();
        MindMap other = new MindMap();
        UiMindMap.MindNode foreign = other.addRoot("foreign", "Foreign");
        final int[] changes = {0};
        f.map.onMapChanged(map -> changes[0]++);

        assertFalse(f.map.reparent(f.a, f.a, 0));
        assertFalse(f.map.reparent(f.root, f.leaf, 0));
        assertFalse(f.map.reparent(foreign, f.b, 0));
        assertFalse(f.map.reparent(f.a, foreign, 0));
        assertFalse(f.map.reparent(null, f.b, 0));
        assertFalse(f.map.moveBranch(f.a, f.leaf, UiMindMap.DropPosition.BEFORE));
        assertFalse(f.map.moveBranch(f.a, f.a, UiMindMap.DropPosition.AFTER));
        assertFalse(f.map.moveBranch(f.a, null, UiMindMap.DropPosition.CHILD));
        assertFalse(f.map.moveBranch(f.a, f.b, null));
        assertEquals(0, changes[0]);
        assertIds(f.root.getChildren(), "a", "b");
        assertSame(f.a, f.leaf.parent);
    }

    @Test void policyReceivesFinalDestinationAndCanVetoAnEntireMultiMove() {
        Siblings f = new Siblings();
        final List<Integer> indices = new ArrayList<Integer>();
        f.map.branchMovePolicy((map, branch, parent, index) -> {
            assertSame(f.root, parent);
            indices.add(index);
            return branch != f.c;
        });
        f.map.selectNodes(f.a, f.c);

        assertFalse(f.map.moveSelection(f.d, UiMindMap.DropPosition.AFTER));

        assertEquals(Arrays.asList(2, 3), indices);
        assertIds(f.root.getChildren(), "a", "b", "c", "d");
    }

    @Test void promoteIndentAndSiblingCommandsPreserveTheSelectedSubtrees() {
        Siblings f = new Siblings();
        UiMindMap.MindNode leaf = f.map.addChild(f.c, "leaf", "Leaf");
        f.map.selectNodes(f.b, f.c);
        assertTrue(f.map.canIndentSelection());
        assertTrue(f.map.indentSelection());
        assertIds(f.root.getChildren(), "a", "d");
        assertIds(f.a.getChildren(), "b", "c");
        assertSame(f.c, leaf.parent);

        assertTrue(f.map.canPromoteSelection());
        assertTrue(f.map.promoteSelection());
        assertIds(f.root.getChildren(), "a", "b", "c", "d");
        assertTrue(f.map.moveSelectionEarlier());
        assertIds(f.root.getChildren(), "b", "c", "a", "d");
        assertFalse(f.map.canMoveSelectionEarlier());
        assertTrue(f.map.moveSelectionLater());
        assertIds(f.root.getChildren(), "a", "b", "c", "d");
    }

    @Test void commandAvailabilityRejectsBoundariesAndMixedParentSelections() {
        Fixture f = new Fixture();
        f.map.selectNode(f.root);
        assertFalse(f.map.canPromoteSelection());
        assertFalse(f.map.promoteSelection());
        assertFalse(f.map.canIndentSelection());
        assertFalse(f.map.indentSelection());
        assertFalse(f.map.makeSelectionRoots());
        f.map.selectNode(f.b);
        assertFalse(f.map.canMoveSelectionLater());
        assertFalse(f.map.moveSelectionLater());
        f.map.selectNodes(f.leaf, f.b);
        assertFalse(f.map.canPromoteSelection());
        assertFalse(f.map.canIndentSelection());
        assertFalse(f.map.canMoveSelectionEarlier());
    }

    @Test void makeRootsKeepsTreeOrderAndAvoidsDuplicatingSelectedDescendants() {
        Fixture f = new Fixture();
        f.map.selectNodes(f.b, f.leaf, f.a);
        assertTrue(f.map.makeSelectionRoots());
        assertIds(f.map.getRoots(), "root", "a", "b");
        assertEquals(0, f.root.getChildren().size);
        assertSame(f.a, f.leaf.parent);
        assertFalse(f.map.makeSelectionRoots());
    }

    @Test void destinationExpandsOnCommitAndUndoRestoresItsFoldedState() {
        Fixture f = new Fixture();
        f.map.addChild(f.b, "existing", "Existing");
        f.map.setCollapsed(f.b, true);
        assertTrue(f.map.reparent(f.a, f.b, 1));
        assertFalse(f.b.collapsed);
        assertIds(f.b.getChildren(), "existing", "a");
        assertTrue(f.map.undo());
        assertTrue(f.map.find("b").collapsed);
        assertIds(f.map.find("root").getChildren(), "a", "b");
    }

    @Test void dragPreviewIgnoresTheDraggedNodeAndCommitIsOneHistoryEntry() {
        Fixture f = new Fixture();
        final int[] commits = {0}, changes = {0};
        f.map.onBranchMoved((map, moves) -> commits[0]++).onMapChanged(map -> changes[0]++);
        f.map.down(140, 134);
        f.map.drag(694, 234);

        UiMindMap.DropPreview preview = f.map.getDropPreview();
        assertNotNull(preview);
        assertSame(f.b, preview.target);
        assertSame(f.b, preview.parent);
        assertEquals(UiMindMap.DropPosition.CHILD, preview.position);
        assertTrue(preview.allowed);
        assertEquals(0, commits[0]);
        f.map.up(694, 234);
        assertNull(f.map.getDropPreview());
        assertSame(f.b, f.a.parent);
        assertEquals(1, commits[0]);
        assertEquals(1, changes[0]);

        assertTrue(f.map.undo());
        assertEquals("root", f.map.find("a").parent.id);
        assertEquals(100, f.map.find("a").x, .001f);
        assertEquals(100, f.map.find("a").y, .001f);
        assertEquals(350, f.map.find("leaf").x, .001f);
        assertTrue(f.map.redo());
        assertEquals("b", f.map.find("a").parent.id);
        assertEquals(1, commits[0]);
        assertEquals(3, changes[0]);
        assertTrue(f.map.undo());
        assertTrue(f.map.undo());
        assertNull(f.map.find("b"), "There was no extra drag-position history entry");
    }

    @Test void rejectedDropRollsBackPositionWithoutHistoryOrNotifications() {
        Fixture f = new Fixture();
        final int[] changes = {0}, commits = {0};
        f.map.branchMovePolicy((map, branch, parent, index) -> parent != f.b);
        f.map.onMapChanged(map -> changes[0]++).onBranchMoved((map, moves) -> commits[0]++);
        f.map.down(140, 134);
        f.map.drag(694, 234);
        assertNotNull(f.map.getDropPreview());
        assertFalse(f.map.getDropPreview().allowed);

        f.map.up(694, 234);

        assertNull(f.map.getDropPreview());
        assertEquals("root", f.map.find("a").parent.id);
        assertEquals(100, f.map.find("a").x, .001f);
        assertEquals(100, f.map.find("a").y, .001f);
        assertEquals(0, commits[0]);
        assertEquals(0, changes[0]);
        assertTrue(f.map.undo());
        assertNull(f.map.find("b"));
    }

    @Test void policyIsRecheckedAtReleaseInsteadOfTrustingAnEarlierPreview() {
        Fixture f = new Fixture();
        final boolean[] allow = {true};
        f.map.branchMovePolicy((map, branch, parent, index) -> allow[0]);
        f.map.down(140, 134); f.map.drag(694, 234);
        assertTrue(f.map.getDropPreview().allowed);
        allow[0] = false;

        f.map.up(694, 234);

        assertEquals("root", f.map.find("a").parent.id);
        assertEquals(100, f.map.find("a").x, .001f);
    }

    @Test void cancelRestoresTheCompleteBranchAndClearsTheDropProposal() {
        Fixture f = new Fixture();
        f.map.selectNodes(f.a, f.leaf);
        f.map.down(140, 134); f.map.drag(694, 234);
        assertNotNull(f.map.getDropPreview());

        f.map.cancel();

        assertNull(f.map.getDropPreview());
        assertEquals(100, f.map.find("a").x, .001f);
        assertEquals(350, f.map.find("leaf").x, .001f);
        assertEquals("root", f.map.find("a").parent.id);
        assertIds(f.map.getSelection(), "a", "leaf");
        assertTrue(f.map.undo());
        assertNull(f.map.find("b"));
    }

    @Test void horizontalAndVerticalEdgesExposeSiblingInsertionPreviews() {
        Fixture horizontal = new Fixture();
        horizontal.map.down(140, 134); horizontal.map.drag(694, 201);
        assertEquals(UiMindMap.DropPosition.AFTER, horizontal.map.getDropPreview().position);
        assertSame(horizontal.root, horizontal.map.getDropPreview().parent);
        horizontal.map.up(694, 201);
        assertIds(horizontal.root.getChildren(), "b", "a");

        Fixture vertical = new Fixture();
        vertical.map.arrange(UiMindMap.Layout.TOP_TO_BOTTOM);
        vertical.position();
        vertical.map.down(140, 134); vertical.map.drag(786, 234);
        assertEquals(UiMindMap.DropPosition.AFTER, vertical.map.getDropPreview().position);
        vertical.map.up(786, 234);
        assertIds(vertical.root.getChildren(), "b", "a");
    }

    @Test void touchHasLargerDropTargetsAndUsesTheSameCommitAndUndoContract() {
        Fixture mouse = new Fixture();
        mouse.map.down(140, 134); mouse.map.drag(592, 234);
        assertNull(mouse.map.getDropPreview());
        mouse.map.cancel();

        Fixture touch = new Fixture();
        touch.map.touch = true;
        touch.map.down(140, 134); touch.map.drag(592, 234);
        assertNotNull(touch.map.getDropPreview());
        assertSame(touch.b, touch.map.getDropPreview().target);
        touch.map.up(592, 234);
        assertSame(touch.b, touch.a.parent);
        assertTrue(touch.map.undo());
        assertEquals("root", touch.map.find("a").parent.id);
    }

    @Test void disabledStructuralDraggingAndThresholdKeepFreePositionDragging() {
        Fixture disabled = new Fixture();
        disabled.map.branchDragEnabled(false);
        disabled.map.down(140, 134); disabled.map.drag(694, 234);
        assertNull(disabled.map.getDropPreview());
        disabled.map.up(694, 234);
        assertSame(disabled.root, disabled.a.parent);
        assertEquals(654, disabled.a.x, .001f);
        assertEquals(200, disabled.a.y, .001f);

        Fixture threshold = new Fixture();
        threshold.map.branchDragThreshold(1000);
        threshold.map.down(140, 134); threshold.map.drag(694, 234);
        assertNull(threshold.map.getDropPreview());
        threshold.map.up(694, 234);
        assertSame(threshold.root, threshold.a.parent);
    }

    @Test void structuralDragThresholdUsesScreenDistanceAtTheCurrentZoom() {
        Fixture f = new Fixture();
        f.map.setZoom(.5f);
        f.map.branchDragThreshold(300);
        f.map.down(140, 134); f.map.drag(694, 234);
        assertNull(f.map.getDropPreview(), "563 world units are fewer than 300 screen pixels at 50% zoom");
        f.map.branchDragThreshold(200);
        f.map.drag(694, 234);
        assertNotNull(f.map.getDropPreview());
        f.map.cancel();
    }

    @Test void altArrowShortcutsProvideNonPointerStructuralEditing() {
        Siblings f = new Siblings();
        Input previous = Gdx.input;
        Gdx.input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, arguments) -> "isKeyPressed".equals(method.getName())
                && ((Integer) arguments[0]) == Input.Keys.ALT_LEFT);
        try {
            f.map.selectNode(f.b);
            assertTrue(f.map.key(Input.Keys.RIGHT));
            assertSame(f.a, f.b.parent);
            assertTrue(f.map.key(Input.Keys.LEFT));
            assertSame(f.root, f.b.parent);
            assertTrue(f.map.key(Input.Keys.UP));
            assertIds(f.root.getChildren(), "b", "a", "c", "d");
            assertTrue(f.map.key(Input.Keys.DOWN));
            assertIds(f.root.getChildren(), "a", "b", "c", "d");
        } finally { Gdx.input = previous; }
    }

    @Test void selectionValidationIsAtomicAndConfigurationRejectsNonFiniteValues() {
        Fixture f = new Fixture();
        f.map.selectNode(f.a);
        UiMindMap.MindNode foreign = new MindMap().addRoot("foreign", "Foreign");
        assertThrows(IllegalArgumentException.class, () -> f.map.selectNodes(f.b, foreign));
        assertSame(f.a, f.map.getSelectedNode());
        f.map.selectNodes(f.a, f.a, null, f.b);
        assertIds(f.map.getSelection(), "a", "b");
        assertThrows(IllegalArgumentException.class, () -> f.map.dropZoneFraction(0));
        assertThrows(IllegalArgumentException.class, () -> f.map.dropZoneFraction(.5f));
        assertThrows(IllegalArgumentException.class, () -> f.map.dropZoneFraction(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> f.map.branchDragThreshold(-1));
        assertThrows(IllegalArgumentException.class, () -> f.map.branchDragThreshold(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> f.map.branchDragThreshold(Float.NaN));
        f.map.dropZoneFraction(.2f).branchDragThreshold(0);
        assertEquals(.2f, f.map.getDropZoneFraction(), .001f);
        assertEquals(0, f.map.getBranchDragThreshold(), .001f);
    }

    @Test void undoDuringDragCannotLeaveACancelSnapshotThatReappliesTheUndoneEdit() {
        Fixture f = new Fixture();
        f.map.down(140, 134); f.map.drag(694, 234);
        assertTrue(f.map.undo());
        assertNull(f.map.find("b"));
        f.map.cancel();
        assertNull(f.map.find("b"));
    }

    private static void assertIds(Array<UiMindMap.MindNode> nodes, String... expected) {
        List<String> ids = new ArrayList<String>();
        for (UiMindMap.MindNode node : nodes) ids.add(node.id);
        assertEquals(Arrays.asList(expected), ids);
    }

    private static final class Fixture {
        final MindMap map = new MindMap();
        final UiMindMap.MindNode root = map.addRoot("root", "Root");
        final UiMindMap.MindNode a = map.addChild(root, "a", "A");
        final UiMindMap.MindNode leaf = map.addChild(a, "leaf", "Leaf");
        final UiMindMap.MindNode b = map.addChild(root, "b", "B");
        Fixture() { map.snap(false); position(); }
        void position() {
            root.x = 0; root.y = 400;
            a.x = 100; a.y = 100;
            leaf.x = 350; leaf.y = 100;
            b.x = 600; b.y = 200;
        }
    }

    private static final class Siblings {
        final MindMap map = new MindMap();
        final UiMindMap.MindNode root = map.addRoot("root", "Root");
        final UiMindMap.MindNode a = map.addChild(root, "a", "A");
        final UiMindMap.MindNode b = map.addChild(root, "b", "B");
        final UiMindMap.MindNode c = map.addChild(root, "c", "C");
        final UiMindMap.MindNode d = map.addChild(root, "d", "D");
    }

    private static final class MindMap extends UiMindMap {
        boolean touch;
        MindMap() { super(context()); }
        @Override protected boolean isTouchInput() { return touch; }
        void down(float x, float y) { assertTrue(onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT)); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
        void cancel() { onCanvasGestureCancelled(); }
        boolean key(int key) { return handleKey(key); }
    }

    private static UiContext context() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            Field instance = type.getDeclaredField("theUnsafe");
            instance.setAccessible(true);
            return (UiContext) type.getMethod("allocateInstance", Class.class).invoke(instance.get(null), UiContext.class);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
