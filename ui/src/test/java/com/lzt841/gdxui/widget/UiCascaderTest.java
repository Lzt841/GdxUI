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
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiStage;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCascaderTest {
    @Test void previewPathUsesAVisibleStandardButtonVariantWithoutCommitting() {
        Fixture fixture = new Fixture(); fixture.select.open(); fixture.select.previewKey("desktop");
        UiVirtualList<UiCascader.Node> column = fixture.select.getColumnList(2);
        assertEquals(UiButton.Variant.SECONDARY, ((UiButton)column.getRow(0)).getVariant());
        fixture.select.back();
        assertNull(fixture.select.getSelectedKey()); assertEquals("desktop", fixture.select.getPreviewKey());
        fixture.select.close();
    }

    private Files previousFiles;
    @BeforeEach void before() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> null);
    }
    @AfterEach void after() { Gdx.files = previousFiles; }

    @Test void triggerUsesUiButtonAndSelectionHasAnImmutableCompletePath() {
        UiCascader select = example(NoGlUiContext.create()); assertInstanceOf(UiButton.class, select); assertNull(select.getSelectedKey());
        select.selectedKey("desktop"); assertEquals("Desktop", select.getText()); assertEquals("Desktop", select.getAccessibleName());
        assertEquals(Arrays.asList("Products", "Applications", "Desktop"), labels(select.getSelectedPath()));
        assertThrows(UnsupportedOperationException.class, () -> select.getSelectedPath().clear());
        select.setSelectedKey(null); assertNull(select.getSelectedNode()); assertTrue(select.getSelectedPath().isEmpty());
    }

    @Test void immutableNodeAndRootArraysCannotChangeTheValidatedData() {
        UiCascader.Node[] children = {node("child", "Child")}; UiCascader.Node parent = node("parent", "Parent", children);
        UiCascader.Node[] roots = {parent}; UiCascader select = new UiCascader(NoGlUiContext.create(), roots); children[0] = null; roots[0] = null;
        assertEquals("child", select.getItems().get(0).getChildren().get(0).getKey());
        assertThrows(UnsupportedOperationException.class, () -> select.getItems().clear()); assertThrows(UnsupportedOperationException.class, () -> parent.getChildren().clear());
    }

    @Test void duplicateLabelsAreAllowedAndDuplicateKeysFailAtomically() {
        UiCascader select = new UiCascader(NoGlUiContext.create(), node("one", "Same"), node("two", "Same")).selectedKey("two");
        assertThrows(IllegalArgumentException.class, () -> select.items(node("same", "A", node("same", "B"))));
        assertEquals("two", select.getSelectedKey()); assertEquals(2, select.getItems().size());
    }

    @Test void dataReplacementPreservesStableKeyAndRefreshesLabelWithoutAChangeEvent() {
        UiCascader select = example(NoGlUiContext.create()).selectedKey("desktop"); AtomicInteger changes = new AtomicInteger(); select.onChange(value -> changes.incrementAndGet());
        select.items(node("new-root", "New root", node("desktop", "Renamed")));
        assertEquals("desktop", select.getSelectedKey()); assertEquals("Renamed", select.getText()); assertEquals(2, select.getSelectedPath().size()); assertEquals(0, changes.get());
        select.items(node("other", "Other")); assertNull(select.getSelectedKey()); assertEquals(0, changes.get());
    }

    @Test void leafOnlyPolicyAndUnknownKeysAreExplicit() {
        UiCascader select = example(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> select.setSelectedKey("products")); assertThrows(IllegalArgumentException.class, () -> select.setSelectedKey("missing"));
        select.allowBranchSelection(true).selectedKey("products"); assertEquals("products", select.getSelectedKey());
        select.allowBranchSelection(false); assertNull(select.getSelectedKey()); assertFalse(select.isBranchSelectionAllowed());
    }

    @Test void cancelledProgrammaticChangeRestoresValueCaptionAndCallbackCount() {
        UiCascader select = example(NoGlUiContext.create()).selectedKey("design"); AtomicInteger changes = new AtomicInteger(); select.onChange(value -> changes.incrementAndGet());
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertSame(select, event.getTarget()); assertEquals("desktop", select.getSelectedKey()); event.cancel(); } });
        assertFalse(select.setSelectedKey("desktop")); assertEquals("design", select.getSelectedKey()); assertEquals("Design", select.getText()); assertEquals(0, changes.get());
    }

    @Test void thrownAndReentrantChangeListenersRollBackAndReleaseTheGuard() {
        UiCascader select = example(NoGlUiContext.create()).selectedKey("design"); AtomicInteger attempts = new AtomicInteger();
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) select.items(node("nested", "Nested")); } });
        assertThrows(RuntimeException.class, () -> select.setSelectedKey("desktop")); assertEquals("design", select.getSelectedKey()); assertEquals("Design", select.getText());
        assertTrue(select.setSelectedKey("desktop")); assertEquals("desktop", select.getSelectedKey());
    }

    @Test void errorsFromChangeDispatchRestoreTheOriginalSelection() {
        UiCascader select = example(NoGlUiContext.create()).selectedKey("design");
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { throw new AssertionError("listener"); } });
        assertThrows(AssertionError.class, () -> select.setSelectedKey("desktop")); assertEquals("design", select.getSelectedKey()); assertEquals("Design", select.getText());
    }

    @Test void cancelledPolicyClearKeepsTheBranchAndOriginalPolicy() {
        UiCascader select = example(NoGlUiContext.create()).allowBranchSelection(true).selectedKey("products"); select.addListener(veto());
        select.allowBranchSelection(false); assertTrue(select.isBranchSelectionAllowed()); assertEquals("products", select.getSelectedKey());
    }

    @Test void acceptedPolicyClearCannotReintroduceABranchUnderThePreviousPolicy() {
        UiCascader select = example(NoGlUiContext.create()).allowBranchSelection(true).selectedKey("products");
        select.onChange(node -> { if (node == null) select.setSelectedKey("products"); });
        assertThrows(IllegalArgumentException.class, () -> select.allowBranchSelection(false));
        assertFalse(select.isBranchSelectionAllowed()); assertNull(select.getSelectedKey());
    }

    @Test void openingCreatesOnlyRootColumnAndNeverSelectsTheFirstItemImplicitly() {
        Fixture f = new Fixture(); f.select.open(); assertTrue(f.select.isOpen()); assertEquals(1, f.select.getColumnCount()); assertEquals(0, f.select.getActiveColumnIndex());
        assertSame(f.select.getColumnList(0), f.stage.focus); assertNull(f.select.getPreviewKey()); assertNull(f.select.getSelectedKey()); assertTrue(f.select.getConfirmButton().isDisabled()); f.select.close();
    }

    @Test void clickingBranchesCreatesAdjacentSiblingColumnsWithoutCommitting() {
        Fixture f = new Fixture(); AtomicInteger changes = new AtomicInteger(); f.select.onChange(value -> changes.incrementAndGet()); f.select.open();
        activate(f.select.getColumnList(0).getRow(0));
        assertEquals("products", f.select.getPreviewKey()); assertEquals(2, f.select.getColumnCount()); assertEquals(1, f.select.getActiveColumnIndex());
        assertNull(f.select.getSelectedKey()); assertTrue(f.select.getConfirmButton().isDisabled()); assertEquals(0, changes.get());
        activate(f.select.getColumnList(1).getRow(0)); assertEquals(3, f.select.getColumnCount()); assertEquals(2, f.select.getActiveColumnIndex()); assertEquals("applications", f.select.getPreviewKey()); f.select.close();
    }

    @Test void leafPointerPreviewDoesNotCloseUntilTheStandardConfirmButtonActivates() {
        Fixture f = new Fixture(); AtomicInteger changes = new AtomicInteger(); f.select.onChange(value -> changes.incrementAndGet()); f.select.open(); f.select.previewKey("applications");
        pointer(f.select.getColumnList(2).getRow(0), InputEvent.Type.touchDown); pointer(f.select.getColumnList(2).getRow(0), InputEvent.Type.touchUp);
        assertEquals("desktop", f.select.getPreviewKey()); assertNull(f.select.getSelectedKey()); assertTrue(f.select.isOpen()); assertFalse(f.select.getConfirmButton().isDisabled());
        activate(f.select.getConfirmButton()); assertEquals("desktop", f.select.getSelectedKey()); assertFalse(f.select.isOpen()); assertEquals(1, changes.get());
    }

    @Test void cancellingDiscardsPreviewAndReopeningUsesTheCommittedPath() {
        Fixture f = new Fixture(); f.select.selectedKey("design"); f.select.open(); f.select.previewKey("desktop"); activate(f.select.getCancelButton());
        assertEquals("design", f.select.getSelectedKey()); assertEquals("design", f.select.getPreviewKey()); assertFalse(f.select.isOpen());
        f.select.open(); assertEquals("design", f.select.getPreviewKey()); assertEquals(1, f.select.getColumnCount()); f.select.close();
    }

    @Test void cancelledConfirmationKeepsThePopupPreviewAndOriginalValue() {
        Fixture f = new Fixture(); f.select.selectedKey("design"); f.select.open(); f.select.previewKey("desktop"); f.select.addListener(veto());
        assertFalse(f.select.confirmSelection()); assertTrue(f.select.isOpen()); assertEquals("desktop", f.select.getPreviewKey()); assertEquals("design", f.select.getSelectedKey()); f.select.close();
    }

    @Test void throwingConfirmationRollsBackAndAllowsALaterRetry() {
        Fixture f = new Fixture(); f.select.selectedKey("design"); AtomicInteger attempts = new AtomicInteger();
        f.select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { if (attempts.getAndIncrement() == 0) throw new IllegalStateException("retry"); } });
        f.select.open(); f.select.previewKey("desktop"); assertThrows(RuntimeException.class, f.select::confirmSelection);
        assertTrue(f.select.isOpen()); assertEquals("design", f.select.getSelectedKey()); assertEquals("desktop", f.select.getPreviewKey());
        assertTrue(f.select.confirmSelection()); assertEquals("desktop", f.select.getSelectedKey()); assertFalse(f.select.isOpen());
    }

    @Test void enterAndSpaceDrillAndPreviewButNeverBypassExplicitConfirmation() {
        Fixture f = new Fixture(); f.select.open(); key(f.stage.focus, Input.Keys.ENTER);
        assertEquals("products", f.select.getPreviewKey()); assertEquals(1, f.select.getActiveColumnIndex());
        key(f.stage.focus, Input.Keys.SPACE); assertEquals("applications", f.select.getPreviewKey()); assertEquals(2, f.select.getActiveColumnIndex());
        key(f.stage.focus, Input.Keys.ENTER); assertEquals("desktop", f.select.getPreviewKey()); assertTrue(f.select.isOpen()); assertNull(f.select.getSelectedKey()); f.select.close();
    }

    @Test void arrowsHomeAndEndNavigateCurrentSiblingsWithoutCommitting() {
        Fixture f = new Fixture(); f.select.open(); key(f.stage.focus, Input.Keys.END); assertEquals("design", f.select.getPreviewKey());
        key(f.stage.focus, Input.Keys.HOME); assertEquals("products", f.select.getPreviewKey()); assertEquals(0, f.select.getActiveColumnIndex());
        key(f.stage.focus, Input.Keys.RIGHT); assertEquals(1, f.select.getActiveColumnIndex()); key(f.stage.focus, Input.Keys.DOWN); assertEquals("applications", f.select.getPreviewKey());
        key(f.stage.focus, Input.Keys.DOWN); assertEquals("platform", f.select.getPreviewKey()); assertNull(f.select.getSelectedKey()); f.select.close();
    }

    @Test void backAndLeftReturnToParentsWhileRetainingTheCurrentPreview() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); assertEquals(2, f.select.getActiveColumnIndex());
        assertTrue(f.select.back()); assertEquals(1, f.select.getActiveColumnIndex()); assertEquals("desktop", f.select.getPreviewKey());
        key(f.stage.focus, Input.Keys.LEFT); assertEquals(0, f.select.getActiveColumnIndex()); assertFalse(f.select.back());
        assertTrue(f.select.getBackButton().isDisabled()); assertEquals("desktop", f.select.getPreviewKey()); f.select.close();
    }

    @Test void compactForwardNavigationRespectsOutgoingKeyboardFocusVeto() {
        Fixture f = new Fixture(); f.select.open(); UiVirtualList<UiCascader.Node> original = f.select.getColumnList(0); original.addListener(vetoBlur());
        assertFalse(f.select.previewKey("desktop")); key(f.stage.focus, Input.Keys.ENTER);
        assertSame(original, f.stage.focus); assertEquals(0, f.select.getActiveColumnIndex()); assertEquals(1, f.select.getColumnCount()); assertTrue(original.isVisible()); assertNull(f.select.getPreviewKey());
        f.select.close();
    }

    @Test void compactBackNavigationRespectsOutgoingScrollFocusVetoAndRestoresKeyboard() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); UiVirtualList<UiCascader.Node> original = f.select.getColumnList(2);
        original.getScrollPane().addListener(vetoBlur()); assertFalse(f.select.back());
        assertSame(original, f.stage.focus); assertSame(original.getScrollPane(), f.stage.scroll); assertEquals(2, f.select.getActiveColumnIndex()); assertTrue(original.isVisible());
        f.select.close();
    }

    @Test void rejectedNewColumnFocusLeavesTheVisiblePopupControllerAbleToNavigate() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); f.select.back(); f.select.back();
        f.select.getColumnList(1).addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (focused) event.cancel(); }
        });
        key(f.stage.focus, Input.Keys.RIGHT); assertEquals(1, f.select.getActiveColumnIndex()); assertEquals("cascader-popup", f.stage.focus.getName());
        key(f.stage.focus, Input.Keys.DOWN); assertEquals("applications", f.select.getPreviewKey()); assertTrue(f.select.isOpen()); f.select.close();
    }

    @Test void popupCapturesTabWithoutChangingAnExistingDialogFocusRoot() throws Exception {
        Fixture f = new Fixture(); Group dialog = new Group(); f.stage.addActor(dialog); dialog.addActor(f.select); Actor previous = new Actor(); dialog.addActor(previous); f.stage.focus = previous;
        Field focusRoot = UiStage.class.getDeclaredField("focusRoot"); focusRoot.setAccessible(true); focusRoot.set(f.stage, dialog);
        f.select.open(); assertSame(dialog, focusRoot.get(f.stage)); assertInstanceOf(UiKeyboardCapture.class, popup(f.select));
        assertTrue(((UiKeyboardCapture)popup(f.select)).capturesTab(false)); key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getCancelButton(), f.stage.focus);
        assertSame(dialog, focusRoot.get(f.stage)); f.select.close(); assertSame(previous, f.stage.focus); assertSame(dialog, focusRoot.get(f.stage));
    }

    @Test void tabTrapsFocusAndSkipsDisabledConfirmation() {
        Fixture f = new Fixture(); f.select.open(); key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getCancelButton(), f.stage.focus);
        key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getColumnList(0), f.stage.focus);
        f.select.previewKey("design"); key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getCancelButton(), f.stage.focus);
        key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getConfirmButton(), f.stage.focus); key(f.stage.focus, Input.Keys.TAB); assertSame(f.select.getColumnList(0), f.stage.focus); f.select.close();
    }

    @Test void escapeAndOutsidePointerDownCancelWithoutAChange() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); key(f.stage.focus, Input.Keys.ESCAPE); assertFalse(f.select.isOpen()); assertNull(f.select.getSelectedKey());
        f.select.open(); Actor popup = popup(f.select); InputEvent event = new InputEvent(); event.setType(InputEvent.Type.touchDown); event.setButton(Input.Buttons.RIGHT); event.setTouchFocus(false); popup.fire(event);
        assertFalse(f.select.isOpen()); assertNull(f.select.getSelectedKey());
    }

    @Test void closingRestoresValidFocusAndDoesNotStealFocusThatAlreadyLeft() {
        Fixture f = new Fixture(); Actor previous = new Actor(), next = new Actor(); f.stage.addActor(previous); f.stage.addActor(next); f.stage.focus = previous; f.stage.scroll = previous;
        f.select.open(); f.select.close(); assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
        f.select.open(); f.stage.setKeyboardFocus(next); f.stage.setScrollFocus(next); f.select.close(); assertSame(next, f.stage.focus); assertSame(next, f.stage.scroll);
    }

    @Test void disablingHidingAndRemovingCloseImmediately() {
        Fixture f = new Fixture(); f.select.open(); f.select.setDisabled(true); assertFalse(f.select.isOpen());
        f.select.setDisabled(false); f.select.open(); f.select.setVisible(false); assertFalse(f.select.isOpen());
        f.select.setVisible(true); f.select.open(); f.select.remove(); assertFalse(f.select.isOpen()); assertNull(f.stage.focus);
    }

    @Test void nativeParentRemovalDoesNotRestoreFocusToTheDetachingOwner() {
        Fixture f = new Fixture(); f.stage.setKeyboardFocus(f.select); f.select.open();
        f.stage.root.removeActor(f.select); assertFalse(f.select.isOpen()); assertNull(f.select.getStage()); assertNull(f.stage.focus);
    }

    @Test void nativeCrossStageReparentingClosesTheOldPopupWithoutAnOrphanedFocus() {
        Fixture f = new Fixture(); f.stage.setKeyboardFocus(f.select); f.select.open(); TestStage other = stage();
        other.addActor(f.select); assertFalse(f.select.isOpen()); assertSame(other, f.select.getStage()); assertNull(f.stage.focus); assertNull(other.focus);
    }

    @Test void hiddenAncestorsOwnerMovementAndStageResizeCloseOnTheNextTick() {
        Fixture f = new Fixture(); Group parent = new Group(); f.stage.addActor(parent); parent.addActor(f.select);
        f.select.open(); parent.setVisible(false); f.stage.root.act(.016f); assertFalse(f.select.isOpen());
        parent.setVisible(true); f.select.open(); f.select.moveBy(10, 0); f.stage.root.act(.016f); assertFalse(f.select.isOpen());
        f.select.open(); f.stage.width += 10; f.stage.root.act(.016f); assertFalse(f.select.isOpen());
    }

    @Test void focusLeavingThePopupClosesAndPreservesTheNewOwner() {
        Fixture f = new Fixture(); Actor next = new Actor(); f.stage.addActor(next); f.select.open(); f.stage.focus = next;
        f.stage.root.act(.016f); assertFalse(f.select.isOpen()); assertSame(next, f.stage.focus);
    }

    @Test void emptyUnattachedHiddenDisabledAndFocusRejectedOwnersDoNotOpen() {
        UiCascader unattached = example(NoGlUiContext.create()); unattached.open(); assertFalse(unattached.isOpen());
        Fixture f = new Fixture(); f.select.items(); f.select.open(); assertFalse(f.select.isOpen());
        f.select.items(node("leaf", "Leaf")); f.select.setDisabled(true); f.select.open(); assertFalse(f.select.isOpen());
        f.select.setDisabled(false); f.select.setVisible(false); f.select.open(); assertFalse(f.select.isOpen());
        f.select.setVisible(true); f.stage.rejectFocus = true; f.select.open(); assertFalse(f.select.isOpen()); assertEquals(0, f.select.getColumnCount());
    }

    @Test void openingFocusFailureRetiresThePopupAndAllowsRetry() {
        Fixture f = new Fixture(); Actor previous = new Actor(); f.stage.addActor(previous); f.stage.focus = previous; f.stage.scroll = previous;
        AssertionError failure = new AssertionError("focus observer");
        AtomicInteger attempts = new AtomicInteger();
        FocusListener listener = new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused && attempts.getAndIncrement() == 0) throw failure; }
        };
        previous.addListener(listener); int childCount = f.stage.root.getChildren().size;
        assertSame(failure, assertThrows(AssertionError.class, f.select::open));
        assertFalse(f.select.isOpen()); assertEquals(0, f.select.getColumnCount()); assertEquals(childCount, f.stage.root.getChildren().size);
        assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
        // Actor.notify leaves its listener-array iteration open after failure;
        // a one-shot observer verifies our guard recovery independently of it.
        f.select.open(); assertTrue(f.select.isOpen()); assertEquals(2, attempts.get()); f.select.close();
        assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
    }

    @Test void openingFocusCallbackCanCancelWithoutLeavingDetachedFocus() {
        Fixture f = new Fixture(); Actor previous = new Actor(); f.stage.addActor(previous); f.stage.focus = previous; f.stage.scroll = previous;
        AtomicInteger cancellations = new AtomicInteger();
        previous.addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (!focused && cancellations.getAndIncrement() == 0) f.select.close();
            }
        });
        f.select.open(); assertFalse(f.select.isOpen()); assertEquals(0, f.select.getColumnCount());
        assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
        f.select.open(); assertTrue(f.select.isOpen()); f.select.close();
    }

    @Test void disablingOwnerDuringOpeningNeverFocusesItsRemovedColumns() {
        Fixture f = new Fixture(); Actor previous = new Actor(); f.stage.addActor(previous); f.stage.focus = previous; f.stage.scroll = previous;
        previous.addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) f.select.setDisabled(true); }
        });
        f.select.open(); assertTrue(f.select.isDisabled()); assertFalse(f.select.isOpen());
        assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
    }

    @Test void openingFocusCallbackCannotReplaceDataAndLeaveAnOrphanedPopup() {
        Fixture f = new Fixture(); Actor previous = new Actor(); f.stage.addActor(previous); f.stage.focus = previous;
        AtomicInteger attempts = new AtomicInteger();
        FocusListener listener = new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused && attempts.getAndIncrement() == 0) f.select.items(node("replacement", "Replacement")); }
        };
        previous.addListener(listener); RuntimeException failure = assertThrows(RuntimeException.class, f.select::open);
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertFalse(f.select.isOpen()); assertEquals(2, f.select.getItems().size()); assertSame(previous, f.stage.focus);
        f.select.open(); assertTrue(f.select.isOpen()); assertEquals(2, attempts.get()); f.select.close();
    }

    @Test void openingScrollFocusVetoRetiresThePopupAndPreservesPreviousFocus() {
        Fixture f = new Fixture(); Actor previous = new Actor(); f.stage.addActor(previous); f.stage.focus = previous; f.stage.scroll = previous;
        FocusListener listener = new FocusListener() {
            @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        };
        previous.addListener(listener); f.select.open(); assertFalse(f.select.isOpen());
        assertSame(previous, f.stage.focus); assertSame(previous, f.stage.scroll);
        previous.removeListener(listener); f.select.open(); assertTrue(f.select.isOpen()); f.select.close();
    }

    @Test void narrowLargeFontPopupShowsExactlyTheActiveColumnWithinTheStage() {
        Fixture f = new Fixture(); f.stage.width = 320; f.stage.height = 640; f.ui.fonts().setScaleMultiplier(1.6f); f.select.setBounds(16, 550, 288, 40);
        f.select.open(); f.select.previewKey("desktop"); assertTrue(f.select.isCompactMode()); assertEquals(2, f.select.getActiveColumnIndex());
        for (int i = 0; i < f.select.getColumnCount(); i++) assertEquals(i == 2, f.select.getColumnList(i).isVisible());
        contained(popup(f.select), f.stage.width, f.stage.height); Group panel = (Group)f.select.getBackButton().getParent(); contained(panel, panel.getWidth(), panel.getHeight());
        assertTrue(f.select.back()); assertTrue(f.select.getColumnList(1).isVisible()); assertFalse(f.select.getColumnList(2).isVisible()); f.select.close();
    }

    @Test void widePopupUsesABoundedWindowOfAdjacentColumns() {
        Fixture f = new Fixture(); f.stage.width = 1000; f.stage.height = 800; f.select.popupSize(900, 500);
        f.select.open(); f.select.previewKey("desktop"); assertFalse(f.select.isCompactMode()); assertTrue(f.select.getColumnList(0).isVisible());
        assertTrue(f.select.getColumnList(1).isVisible()); assertTrue(f.select.getColumnList(2).isVisible()); f.select.close();
    }

    @Test void largeSiblingSetsUseVirtualRowsAndStableTicksDoNotRebind() {
        UiContext ui = NoGlUiContext.create(); UiCascader.Node[] nodes = new UiCascader.Node[10000]; for (int i = 0; i < nodes.length; i++) nodes[i] = node("item" + i, "Item " + i);
        UiCascader select = new UiCascader(ui, node("root", "Root", nodes)); TestStage stage = stage(); stage.addActor(select); select.setBounds(16, 550, 288, 40);
        select.open(); select.previewKey("root"); UiVirtualList<UiCascader.Node> list = select.getColumnList(1); assertTrue(list.getInstantiatedRowCount() < 20);
        key(stage.focus, Input.Keys.END); assertEquals("item9999", select.getPreviewKey()); assertTrue(list.getLastVisibleIndex() >= 9999);
        long binds = list.getBindCount(), created = list.getCreatedRowCount(); for (int i = 0; i < 120; i++) stage.root.act(1f / 60);
        assertEquals(binds, list.getBindCount()); assertEquals(created, list.getCreatedRowCount()); assertTrue(list.getInstantiatedRowCount() < 20); select.close();
    }

    @Test void fontAndLocaleChangesReflowWithoutReplacingPreviewData() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); f.ui.fonts().setScaleMultiplier(1.6f); f.ui.setLocale("zh-CN"); f.stage.root.act(.016f);
        assertTrue(f.select.isOpen()); assertEquals("desktop", f.select.getPreviewKey()); assertEquals("确定", f.select.getConfirmButton().getText());
        assertTrue(f.select.getColumnList(2).getEffectiveRowHeight() > 44); f.select.close();
    }

    @Test void invalidReplacementKeepsTheOpenPopupAndItsPreviewIntact() {
        Fixture f = new Fixture(); f.select.open(); f.select.previewKey("desktop"); UiVirtualList<UiCascader.Node> list = f.select.getColumnList(2);
        assertThrows(IllegalArgumentException.class, () -> f.select.items(node("duplicate", "A"), node("duplicate", "B")));
        assertTrue(f.select.isOpen()); assertEquals("desktop", f.select.getPreviewKey()); assertSame(list, f.select.getColumnList(2)); f.select.close();
    }

    @Test void programmaticSelectionWhileOpenSynchronizesThePendingColumns() {
        Fixture f = new Fixture(); f.select.open(); f.select.setSelectedKey("desktop");
        assertEquals("desktop", f.select.getPreviewKey()); assertEquals(3, f.select.getColumnCount()); assertTrue(f.select.isOpen());
        f.select.setSelectedKey(null); assertNull(f.select.getPreviewKey()); assertEquals(1, f.select.getColumnCount()); assertTrue(f.select.getConfirmButton().isDisabled()); f.select.close();
    }

    @Test void enablingBranchSelectionStillRequiresConfirmation() {
        Fixture f = new Fixture(); f.select.allowBranchSelection(true); f.select.open(); f.select.previewKey("products");
        assertFalse(f.select.getConfirmButton().isDisabled()); assertNull(f.select.getSelectedKey()); assertTrue(f.select.confirmSelection()); assertEquals("products", f.select.getSelectedKey());
    }

    @Test void dimensionsAndDepthAreValidatedBeforeMutation() {
        UiCascader select = example(NoGlUiContext.create()); assertThrows(IllegalArgumentException.class, () -> node(" ", "blank")); assertThrows(IllegalArgumentException.class, () -> node("a", null));
        assertThrows(IllegalArgumentException.class, () -> select.items((UiCascader.Node[])null)); assertThrows(IllegalArgumentException.class, () -> select.items((UiCascader.Node)null));
        assertThrows(IllegalArgumentException.class, () -> select.popupSize(Float.NaN, 100)); assertThrows(IllegalArgumentException.class, () -> select.columnWidth(0));
        UiCascader.Node deep = node("leaf", "Leaf"); for (int i = 0; i < 128; i++) deep = node("depth" + i, "Depth", deep); UiCascader.Node tooDeep = deep;
        assertThrows(IllegalArgumentException.class, () -> select.items(tooDeep)); assertEquals(2, select.getItems().size());
    }

    private static UiCascader.Node node(String key, String label, UiCascader.Node... children) { return new UiCascader.Node(key, label, children); }
    private static UiCascader example(UiContext ui) { return new UiCascader(ui, node("products", "Products", node("applications", "Applications", node("desktop", "Desktop"), node("mobile", "Mobile")), node("platform", "Platform")), node("design", "Design")); }
    private static List<String> labels(List<UiCascader.Node> nodes) { List<String> values = new java.util.ArrayList<String>(); for (UiCascader.Node node : nodes) values.add(node.getLabel()); return values; }
    private static ChangeListener veto() { return new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }; }
    private static FocusListener vetoBlur() { return new FocusListener() {
        @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
    }; }
    private static boolean key(Actor actor, int key) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(key); actor.fire(event); return event.isHandled(); }
    private static void activate(Actor actor) { assertNotNull(actor); key(actor, Input.Keys.ENTER); InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyUp); event.setKeyCode(Input.Keys.ENTER); actor.fire(event); }
    private static void pointer(Actor actor, InputEvent.Type type) {
        assertNotNull(actor); Vector2 point = actor.localToStageCoordinates(new Vector2(10, 10)); InputEvent event = new InputEvent(); event.setType(type); event.setTouchFocus(false);
        event.setStageX(point.x); event.setStageY(point.y); event.setPointer(0); event.setButton(Input.Buttons.LEFT); actor.fire(event);
    }
    private static Actor popup(UiCascader select) { Actor actor = select.getBackButton(); while (actor.getParent() != null && !"cascader-popup".equals(actor.getName())) actor = actor.getParent(); return actor; }
    private static void contained(Actor actor, float width, float height) {
        if (!(actor instanceof Group)) return;
        for (Actor child : ((Group)actor).getChildren()) {
            if (!child.isVisible()) continue;
            assertTrue(child.getX() >= -.01f && child.getY() >= -.01f, child.getName());
            assertTrue(child.getRight() <= width + .01f && child.getTop() <= height + .01f, child.getName());
        }
    }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field field = unsafe.getDeclaredField("theUnsafe"); field.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), TestStage.class);
            stage.width = 390; stage.height = 640; stage.root = new Root(); stage.root.setSize(stage.width, stage.height); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static final class Root extends Group { void bind(Stage stage) { setStage(stage); } }
    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create(); final TestStage stage = stage(); final UiCascader select = example(ui);
        Fixture() { select.setBounds(16, 550, 288, 40); stage.addActor(select); }
    }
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
        @Override public boolean setKeyboardFocus(Actor actor) { if (rejectFocus && actor != null) return false; if (!focus(focus, actor, FocusListener.FocusEvent.Type.keyboard)) return false; focus = actor; return true; }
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
