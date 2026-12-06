package com.lzt841.gdxui.widget;

import com.badlogic.gdx.files.FileHandle;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class UiTreeViewUpdateTest {
    @Test void throwingSelectionCallbackDoesNotLockLaterStructuralChanges() {
        UiTreeView tree = new UiTreeView(NoGlUiContext.create());
        UiTreeView.Node child = new UiTreeView.Node("child");
        UiTreeView.Node root = new UiTreeView.Node("root").add(child);
        root.setExpanded(true); tree.add(root); tree.setSelected(child);
        IllegalStateException rejected = new IllegalStateException("rejected");
        tree.onSelect(node -> { throw rejected; });
        assertSame(rejected, assertThrows(IllegalStateException.class, () -> root.setExpanded(false)));
        tree.onSelect(null);
        UiTreeView.Node later = new UiTreeView.Node("later");
        tree.add(later);
        assertEquals(2, tree.getVisibleNodes().size());
        assertSame(later, tree.getVisibleNodes().get(1));
        root.setExpanded(true);
        assertEquals(3, tree.getVisibleNodes().size());
        assertSame(child, tree.getVisibleNodes().get(1));
    }

    @Test void nestedBatchDefersRowsAndInvalidatesOnceAtTheOuterCommit() {
        CountingTree tree = new CountingTree(NoGlUiContext.create());
        UiTreeView.Node root = new UiTreeView.Node("root").add("initial");
        root.setExpanded(true); tree.add(root); tree.invalidations = 0;
        tree.beginUpdate(); tree.beginUpdate();
        for (int i = 0; i < 1000; i++) root.add("child " + i);
        assertEquals(2, tree.getVisibleNodes().size());
        assertEquals(0, tree.invalidations);
        tree.endUpdate();
        assertEquals(2, tree.getVisibleNodes().size());
        tree.endUpdate();
        assertEquals(1002, tree.getVisibleNodes().size());
        assertEquals(1, tree.invalidations);
        assertThrows(IllegalStateException.class, tree::endUpdate);
    }

    @Test void mutationExceptionStillCommitsTheCompletedChangesAndReleasesBatchState() {
        CountingTree tree = new CountingTree(NoGlUiContext.create());
        IllegalArgumentException failure = new IllegalArgumentException("stop");
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> tree.update(() -> {
            tree.add(new UiTreeView.Node("kept")); throw failure;
        })));
        assertEquals(1, tree.getVisibleNodes().size());
        tree.add(new UiTreeView.Node("next"));
        assertEquals(2, tree.getVisibleNodes().size());
        assertThrows(IllegalArgumentException.class, () -> tree.update(null));
    }

    @Test void batchWithoutChangesDoesNotRebuild() {
        CountingTree tree = new CountingTree(NoGlUiContext.create()); tree.invalidations = 0;
        tree.update(() -> { });
        assertEquals(0, tree.invalidations);
    }

    @Test void lazyDirectoryExpansionCommitsAllChildrenTogether() {
        CountingTree tree = new CountingTree(NoGlUiContext.create());
        FileHandle[] files = new FileHandle[1000];
        for (int i = 0; i < files.length; i++) files[i] = new MemoryFile("child" + i + ".txt", null);
        UiTreeView.Node root = UiTreeView.fileTree(new MemoryFile("root", files), 1);
        tree.add(root); tree.invalidations = 0;
        root.setExpanded(true);
        assertEquals(1001, tree.getVisibleNodes().size());
        assertEquals(1, tree.invalidations);
    }

    @Test void stableOnscreenLabelsReuseClippingAndRespondToWidthAndFontChanges() {
        UiContext ui = NoGlUiContext.create();
        UiTreeView tree = new UiTreeView(ui);
        tree.add(new UiTreeView.Node("A long file name that overflows a narrow sidebar"));
        tree.setSize(180, 220);
        String first = tree.fittedLabel(0);
        assertTrue(first.endsWith("..."));
        for (int frame = 0; frame < 120; frame++) assertSame(first, tree.fittedLabel(0));
        tree.setWidth(240);
        String wider = tree.fittedLabel(0);
        assertNotSame(first, wider); assertTrue(wider.length() > first.length());
        ui.fonts().setScaleMultiplier(1.5f);
        assertTrue(tree.fittedLabel(0).length() < wider.length());
    }

    @Test void scrollingKeepsOnlyAViewportOfPreparedCaptions() throws Exception {
        UiTreeView tree = new UiTreeView(NoGlUiContext.create()); tree.setSize(180, 220);
        tree.update(() -> {
            for (int i = 0; i < 1000; i++) tree.add(new UiTreeView.Node("Long item caption " + i + " that needs clipping"));
        });
        String first = tree.fittedLabel(0);
        for (int i = 1; i < 1000; i++) tree.fittedLabel(i);
        Field cache = UiTreeView.class.getDeclaredField("clippedLabels"); cache.setAccessible(true);
        assertTrue(((Object[])cache.get(tree)).length <= 7);
        assertNotSame(first, tree.fittedLabel(0));
        String[] visible = new String[5];
        for (int i = 0; i < visible.length; i++) visible[i] = tree.fittedLabel(500 + i);
        for (int frame = 0; frame < 120; frame++)
            for (int i = 0; i < visible.length; i++) assertSame(visible[i], tree.fittedLabel(500 + i));
    }

    @Test void removingRowsReleasesTheOldCaptionNodes() throws Exception {
        UiTreeView tree = new UiTreeView(NoGlUiContext.create());
        tree.add(new UiTreeView.Node("A sufficiently long label for clipping")); tree.fittedLabel(0);
        tree.setRoots(new UiTreeView.Node("replacement"));
        Field cache = UiTreeView.class.getDeclaredField("clippedLabels"); cache.setAccessible(true);
        for (Object slot : (Object[])cache.get(tree)) assertNull(slot);
        assertEquals("replacement", tree.fittedLabel(0));
    }

    private static final class CountingTree extends UiTreeView {
        int invalidations;
        CountingTree(UiContext ui) { super(ui); }
        @Override public void invalidateHierarchy() { super.invalidateHierarchy(); invalidations++; }
    }

    private static final class MemoryFile extends FileHandle {
        final FileHandle[] children;
        MemoryFile(String name, FileHandle[] children) { super(name); this.children = children; }
        @Override public boolean isDirectory() { return children != null; }
        @Override public FileHandle[] list() { return children; }
    }
}
