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
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.widget.UiMultiSelect.Option;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiMultiSelectTest {
    private Files previousFiles;
    @BeforeEach void before() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> null);
    }
    @AfterEach void after() { Gdx.files = previousFiles; }

    @Test void optionsAndDataMembershipAreImmutableSnapshotsAndDuplicateLabelsAreAllowed() {
        String[] words = {"Chinese"}; Option original = option("first", "Same"), modified = original.disabled(true).keywords(words); words[0] = "changed";
        assertFalse(original.isDisabled()); assertTrue(original.getKeywords().isEmpty()); assertTrue(modified.isDisabled()); assertEquals(Collections.singletonList("Chinese"), modified.getKeywords());
        List<Option> data = new ArrayList<Option>(Arrays.asList(original, option("last", "Same"))); UiMultiSelect select = new UiMultiSelect(NoGlUiContext.create()).items(data); data.clear();
        assertEquals(2, select.getItems().size()); assertThrows(UnsupportedOperationException.class, () -> select.getItems().clear());
        assertThrows(UnsupportedOperationException.class, () -> modified.getKeywords().clear());
        assertThrows(IllegalArgumentException.class, () -> option(" ", "Blank key")); assertThrows(IllegalArgumentException.class, () -> option("key", null));
        assertThrows(IllegalArgumentException.class, () -> original.keywords("okay", null));
    }

    @Test void selectedKeysHaveStableOptionOrderAndProgramsMayInitializeDisabledEntries() {
        UiMultiSelect select = example(NoGlUiContext.create()); assertInstanceOf(UiButton.class, select);
        select.selectedKeys("last", "disabled", "first", "last");
        assertEquals(Arrays.asList("first", "disabled", "last"), select.getSelectedKeys()); assertEquals("First, Disabled, Last", select.getText());
        assertEquals(select.getText(), select.getAccessibleName()); assertEquals(3, select.getSelectedOptions().size());
        assertThrows(UnsupportedOperationException.class, () -> select.getSelectedKeys().clear());
        assertThrows(IllegalArgumentException.class, () -> select.setSelectedKeys("first", "missing")); assertEquals(3, select.getSelectedKeys().size());
    }

    @Test void dataReplacementKeepsSurvivingSelectionByKeyAndInvalidDataChangesNothing() {
        Fixture f = new Fixture(); f.select.selectedKeys("last"); f.select.open(); f.select.toggleDraft("first");
        assertThrows(IllegalArgumentException.class, () -> f.select.items(option("dup", "a"), option("dup", "b")));
        assertThrows(IllegalArgumentException.class, () -> f.select.items(option("new", "New"), null));
        assertTrue(f.select.isOpen()); assertEquals(Arrays.asList("first", "last"), f.select.getDraftKeys());
        f.select.items(option("last", "Renamed"), option("new", "New")); assertFalse(f.select.isOpen());
        assertEquals(Collections.singletonList("last"), f.select.getSelectedKeys()); assertEquals("Renamed", f.select.getText());
        f.select.items(); assertTrue(f.select.getSelectedKeys().isEmpty());
    }

    @Test void oneCancellableOwnerEventCommitsTheWholeSelectionAndNoOpDoesNotNotify() {
        UiMultiSelect select = example(NoGlUiContext.create()); AtomicInteger events = new AtomicInteger(), callbacks = new AtomicInteger();
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { assertSame(select, event.getTarget()); events.incrementAndGet(); } });
        select.onChange(keys -> callbacks.incrementAndGet()); assertTrue(select.setSelectedKeys("last", "first")); assertTrue(select.setSelectedKeys("first", "last"));
        assertEquals(1, events.get()); assertEquals(1, callbacks.get()); assertEquals(Arrays.asList("first", "last"), select.getSelectedKeys());
    }

    @Test void cancellationAndDispatchFailuresRestoreTheCommittedValueCaptionAndGuard() {
        UiMultiSelect select = example(NoGlUiContext.create()).selectedKeys("last"); AtomicInteger attempts = new AtomicInteger();
        select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (attempts.getAndIncrement() == 0) event.cancel(); else if (attempts.get() == 2) select.items(option("nested", "Nested"));
        }});
        assertFalse(select.setSelectedKeys("first")); assertEquals(Collections.singletonList("last"), select.getSelectedKeys());
        assertThrows(RuntimeException.class, () -> select.setSelectedKeys("first")); assertEquals("Last", select.getText());
        assertTrue(select.setSelectedKeys("first")); assertEquals(Collections.singletonList("first"), select.getSelectedKeys());
    }

    @Test void acceptedCallbackFailureKeepsTheAcceptedValueAndLeavesThePopupClosed() {
        Fixture f = new Fixture(); f.select.onChange(keys -> { throw new AssertionError("observer"); }); f.select.open(); f.select.toggleDraft("first");
        assertThrows(AssertionError.class, f.select::confirmSelection); assertFalse(f.select.isOpen()); assertEquals(Collections.singletonList("first"), f.select.getSelectedKeys());
    }

    @Test void standardRowButtonsOnlyToggleDraftAndConfirmSubmitsOnce() {
        Fixture f = new Fixture(); AtomicInteger changes = new AtomicInteger(); f.select.onChange(keys -> changes.incrementAndGet()); f.select.open();
        UiButton first = (UiButton)f.select.getList().getRow(0); activate(first, Input.Keys.SPACE);
        assertTrue(f.select.isOpen()); assertTrue(f.select.getSelectedKeys().isEmpty()); assertEquals(Collections.singletonList("first"), f.select.getDraftKeys());
        assertEquals(UiButton.Variant.SECONDARY, first.getVariant()); assertEquals(0, changes.get());
        activate(f.select.getConfirmButton(), Input.Keys.ENTER); assertFalse(f.select.isOpen()); assertEquals(Collections.singletonList("first"), f.select.getSelectedKeys()); assertEquals(1, changes.get());
    }

    @Test void cancelledAndThrownConfirmPreserveTheDraftAndOriginalFocusForRetry() {
        Fixture f = new Fixture(); f.select.selectedKeys("last"); AtomicInteger attempts = new AtomicInteger();
        f.select.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            int attempt = attempts.getAndIncrement(); if (attempt == 0) event.cancel(); else if (attempt == 1) throw new IllegalStateException("retry");
        }});
        f.select.open(); Actor query = f.select.getQueryField(); f.select.toggleDraft("first");
        assertFalse(f.select.confirmSelection()); assertTrue(f.select.isOpen()); assertSame(query, f.stage.focus); assertEquals(Collections.singletonList("last"), f.select.getSelectedKeys());
        assertThrows(RuntimeException.class, f.select::confirmSelection); assertTrue(f.select.isOpen()); assertSame(query, f.stage.focus); assertEquals(Arrays.asList("first", "last"), f.select.getDraftKeys());
        assertTrue(f.select.confirmSelection()); assertEquals(Arrays.asList("first", "last"), f.select.getSelectedKeys()); assertFalse(f.select.isOpen());
    }

    @Test void cancelEscapeAndOutsidePressDiscardDraftWithoutSendingAValueChange() {
        for (int mode = 0; mode < 3; mode++) {
            Fixture f = new Fixture(); f.select.selectedKeys("last"); AtomicInteger changes = new AtomicInteger(); f.select.onChange(keys -> changes.incrementAndGet()); f.select.open(); f.select.toggleDraft("first");
            if (mode == 0) activate(f.select.getCancelButton(), Input.Keys.ENTER);
            else if (mode == 1) key(f.stage.focus, Input.Keys.ESCAPE, true);
            else pointer(popup(f.select), InputEvent.Type.touchDown, 0, 0);
            assertFalse(f.select.isOpen()); assertEquals(Collections.singletonList("last"), f.select.getSelectedKeys()); assertEquals(0, changes.get());
            f.select.open(); assertEquals(Collections.singletonList("last"), f.select.getDraftKeys()); f.select.close();
        }
    }

    @Test void searchingMatchesKeyLabelAndKeywordsAndNeverLosesHiddenDraftSelections() {
        Fixture f = new Fixture(); f.select.items(option("first", "First").keywords("alpha", "中文"), option("last", "Last").keywords("omega")); f.select.open();
        f.select.toggleDraft("last"); f.select.query("  FIRST alpha  "); assertEquals(Collections.singletonList("first"), filteredKeys(f.select));
        f.select.toggleDraft("first"); f.select.query("中文"); assertEquals(Collections.singletonList("first"), filteredKeys(f.select));
        f.select.query("no result"); assertTrue(f.select.getFilteredItems().isEmpty()); assertEquals(Arrays.asList("first", "last"), f.select.getDraftKeys());
        assertTrue(f.select.confirmSelection()); assertEquals(Arrays.asList("first", "last"), f.select.getSelectedKeys());
    }

    @Test void disabledOptionsRemainVisibleAndCannotBeToggledEvenWhenInitiallySelected() {
        Fixture f = new Fixture(); f.select.selectedKeys("disabled"); f.select.open();
        assertFalse(f.select.toggleDraft("disabled")); UiButton disabled = (UiButton)f.select.getList().getRow(1); assertTrue(disabled.isDisabled()); activate(disabled, Input.Keys.SPACE);
        assertEquals(Collections.singletonList("disabled"), f.select.getDraftKeys()); key(f.stage.focus, Input.Keys.DOWN, true); assertEquals("last", f.select.getActiveKey());
        f.select.confirmSelection(); assertEquals(Collections.singletonList("disabled"), f.select.getSelectedKeys());
    }

    @Test void enterOnlyTogglesHighlightedDraftAndHeldEnterDoesNotToggleItBack() {
        Fixture f = new Fixture(); f.select.open(); key(f.stage.focus, Input.Keys.ENTER, true); key(f.stage.focus, Input.Keys.ENTER, true);
        assertEquals(Collections.singletonList("first"), f.select.getDraftKeys()); assertTrue(f.select.isOpen()); assertTrue(f.select.getSelectedKeys().isEmpty());
        key(f.stage.focus, Input.Keys.ENTER, false); key(f.stage.focus, Input.Keys.ENTER, true); assertTrue(f.select.getDraftKeys().isEmpty()); f.select.close();
    }

    @Test void compositionCannotToggleClearConfirmOrCancelWithItsConfirmationEnter() throws Exception {
        Fixture f = new Fixture(); f.select.open(); Field composing = UiTextField.class.getDeclaredField("composingStart"); composing.setAccessible(true); composing.setInt(f.select.getQueryField(), 0);
        key(f.stage.focus, Input.Keys.ENTER, true); assertTrue(f.select.getDraftKeys().isEmpty()); assertFalse(f.select.confirmSelection());
        composing.setInt(f.select.getQueryField(), -1); key(f.stage.focus, Input.Keys.ENTER, true); assertTrue(f.select.getDraftKeys().isEmpty());
        key(f.stage.focus, Input.Keys.ENTER, false); key(f.stage.focus, Input.Keys.ENTER, true); assertEquals(Collections.singletonList("first"), f.select.getDraftKeys()); f.select.close();
    }

    @Test void focusLossVetoKeepsConfirmAndCancelOpenWithoutChangingTheValue() {
        Fixture f = new Fixture(); f.select.open(); f.select.toggleDraft("first"); f.select.getQueryField().addListener(vetoBlur());
        assertFalse(f.select.confirmSelection()); assertFalse(f.select.close()); assertTrue(f.select.isOpen()); assertTrue(f.select.getSelectedKeys().isEmpty());
        f.select.setDisabled(true); assertFalse(f.select.isOpen()); assertTrue(f.select.getSelectedKeys().isEmpty());
    }

    @Test void scrollFocusVetoRestoresKeyboardWhenClosePreflightPartiallySucceeded() {
        Fixture f = new Fixture(); f.select.open(); Actor query = f.stage.focus, scroll = f.stage.scroll; scroll.addListener(vetoBlur());
        assertFalse(f.select.close()); assertSame(query, f.stage.focus); assertSame(scroll, f.stage.scroll); assertTrue(f.select.isOpen()); f.select.setVisible(false);
    }

    @Test void invalidOrFocusVetoedReplacementLeavesTheOpenPopupAndDraftUnchanged() {
        Fixture f = new Fixture(); f.select.open(); f.select.toggleDraft("first"); f.select.getQueryField().addListener(vetoBlur());
        assertThrows(IllegalStateException.class, () -> f.select.items(option("new", "New"))); assertTrue(f.select.isOpen()); assertEquals(3, f.select.getItems().size());
        assertFalse(f.select.setSelectedKeys("last")); assertTrue(f.select.getSelectedKeys().isEmpty()); assertEquals(Collections.singletonList("first"), f.select.getDraftKeys()); f.select.setVisible(false);
    }

    @Test void popupTabStaysInsideTheControllerWithoutReplacingADialogFocusRoot() throws Exception {
        Fixture f = new Fixture(); Group dialog = new Group(); f.stage.addActor(dialog); dialog.addActor(f.select); Actor previous = new Actor(); dialog.addActor(previous); f.stage.focus = previous;
        Field root = UiStage.class.getDeclaredField("focusRoot"); root.setAccessible(true); root.set(f.stage, dialog); f.select.open();
        assertSame(dialog, root.get(f.stage)); assertInstanceOf(UiKeyboardCapture.class, popup(f.select)); key(f.stage.focus, Input.Keys.TAB, true); assertSame(f.select.getList(), f.stage.focus);
        key(f.stage.focus, Input.Keys.TAB, true); assertSame(f.select.getCancelButton(), f.stage.focus); assertTrue(f.select.close());
        assertSame(previous, f.stage.focus); assertSame(dialog, root.get(f.stage));
    }

    @Test void hideDisableRemoveAncestorHideAndReparentDiscardDraftAndDetachPopup() {
        for (int mode = 0; mode < 5; mode++) {
            Fixture f = new Fixture(); Group parent = new Group(); f.stage.addActor(parent); parent.addActor(f.select); f.select.open(); f.select.toggleDraft("first");
            if (mode == 0) f.select.setVisible(false); else if (mode == 1) f.select.setDisabled(true); else if (mode == 2) f.select.remove();
            else if (mode == 3) { parent.setVisible(false); f.stage.root.act(.016f); }
            else { Group next = new Group(); f.stage.addActor(next); next.addActor(f.select); f.stage.root.act(.016f); }
            assertFalse(f.select.isOpen()); assertTrue(f.select.getSelectedKeys().isEmpty());
        }
    }

    @Test void ownerMoveResizeAndFocusLeavingDismissWithoutStealingAnExternalFocus() {
        Fixture f = new Fixture(); Actor elsewhere = new Actor(); f.stage.addActor(elsewhere); f.select.open(); f.stage.focus = elsewhere; f.stage.root.act(.016f);
        assertFalse(f.select.isOpen()); assertSame(elsewhere, f.stage.focus); f.select.open(); f.select.moveBy(4, 0); f.stage.root.act(.016f); assertFalse(f.select.isOpen());
        f.select.open(); f.stage.width += 10; f.stage.root.act(.016f); assertFalse(f.select.isOpen());
    }

    @Test void forcedCloseInvalidatesNativeSessionBeforeDelayedResultsCanEditAReopenedQuery() {
        Fixture f = new Fixture(); DelayedAdapter adapter = new DelayedAdapter(); f.ui.setTextInputAdapter(adapter); f.select.open(); f.select.query("first"); f.select.getQueryField().requestNativeInput();
        UiTextInputAdapter.Session old = adapter.live; f.select.setVisible(false); assertNull(adapter.live); old.updateComposition("stale", 5, 5, 0, 5);
        f.select.setVisible(true); f.select.open(); assertEquals("", f.select.getQuery()); old.update("last", 4, 4); assertEquals("", f.select.getQuery()); f.select.close();
    }

    @Test void tenThousandOptionsArePooledAndStableFramesDoNotRefilterOrRebind() {
        Fixture f = new Fixture(); List<Option> many = new ArrayList<Option>(); for (int i = 0; i < 10000; i++) many.add(option("key-" + i, "Item " + i)); f.select.items(many); f.select.open();
        UiVirtualList<Option> list = f.select.getList(); assertTrue(list.getInstantiatedRowCount() < 20); key(f.stage.focus, Input.Keys.END, true); assertEquals("key-9999", f.select.getActiveKey());
        long filters = f.select.getFilterCount(), binds = list.getBindCount(), created = list.getCreatedRowCount(); for (int i = 0; i < 120; i++) f.stage.root.act(1f / 60);
        assertEquals(filters, f.select.getFilterCount()); assertEquals(binds, list.getBindCount()); assertEquals(created, list.getCreatedRowCount());
        f.select.query("Item 9999"); assertEquals(Collections.singletonList("key-9999"), filteredKeys(f.select)); f.select.close();
    }

    @Test void progressiveQueriesNarrowCandidateVisitsWithoutDroppingHiddenDrafts() {
        Fixture f = new Fixture(); List<Option> options = new ArrayList<Option>();
        for (int i = 0; i < 10000; i++) options.add(option("key-" + i, "Item " + i));
        f.select.items(options); f.select.open(); f.select.toggleDraft("key-1"); long before = f.select.getFilterCandidateCount(), start = before;
        int match9 = fullScanOptionKeys(options, "item 9").size(), match99 = fullScanOptionKeys(options, "item 99").size();
        int match999 = fullScanOptionKeys(options, "item 999").size();
        f.select.query("item 9"); assertEquals(10000, f.select.getFilterCandidateCount() - before);
        before = f.select.getFilterCandidateCount(); f.select.query("item 99"); assertEquals(match9, f.select.getFilterCandidateCount() - before);
        before = f.select.getFilterCandidateCount(); f.select.query("item 999"); assertEquals(match99, f.select.getFilterCandidateCount() - before);
        before = f.select.getFilterCandidateCount(); f.select.query("item 9999"); assertEquals(match999, f.select.getFilterCandidateCount() - before);
        assertEquals(13738, f.select.getFilterCandidateCount() - start);
        assertEquals(Collections.singletonList("key-9999"), filteredKeys(f.select)); assertEquals(Collections.singletonList("key-1"), f.select.getDraftKeys());
        before = f.select.getFilterCandidateCount(); f.select.query("item 9"); assertEquals(10000, f.select.getFilterCandidateCount() - before);
        assertEquals(match9, f.select.getFilteredItems().size());
        f.select.query("missing"); before = f.select.getFilterCandidateCount(); f.select.query("missing-child");
        assertEquals(before, f.select.getFilterCandidateCount()); assertTrue(f.select.getFilteredItems().isEmpty());
        assertTrue(f.select.confirmSelection()); assertEquals(Collections.singletonList("key-1"), f.select.getSelectedKeys());
        assertEquals(0, f.select.getFilterCandidateCount()); f.select.open(); assertEquals(10000, f.select.getFilterCandidateCount()); f.select.close();
    }

    @Test void rejectedQueriesDoNotReplaceTheRefinementBasis() {
        for (boolean fail : new boolean[]{false, true}) {
            Fixture f = new Fixture(); List<Option> options = Arrays.asList(option("inside", "Item 99"), option("outside", "Needle-child extra"));
            f.select.items(options); f.select.open(); f.select.toggleDraft("inside"); f.select.query("item 9");
            List<Option> previous = f.select.getFilteredItems(); long candidates = f.select.getFilterCandidateCount();
            f.select.getQueryField().addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
                if (!"needle".equals(f.select.getQuery())) return;
                if (fail) throw new IllegalStateException("rejected query");
                event.cancel();
            }});
            if (fail) assertThrows(RuntimeException.class, () -> f.select.query("needle")); else f.select.query("needle");
            assertEquals("item 9", f.select.getQuery()); assertSame(previous, f.select.getFilteredItems());
            assertEquals(candidates, f.select.getFilterCandidateCount());
            f.select.query("needle-child"); assertEquals(fullScanOptionKeys(options, "needle-child"), filteredKeys(f.select));
            assertEquals(Collections.singletonList("outside"), filteredKeys(f.select));
            f.select.query("needle-child extra"); assertEquals(fullScanOptionKeys(options, "needle-child extra"), filteredKeys(f.select));
            assertEquals(Collections.singletonList("inside"), f.select.getDraftKeys()); f.select.close();
        }
    }

    @Test void refinedQueriesRemainEquivalentToFullScanForContextualCaseMappingAndReorderedTokens() {
        Fixture f = new Fixture(); List<Option> options = Arrays.asList(option("first", "Item 99").keywords("foo", "bar", "中文 字"),
            option("second", "Item 9").keywords("foobar"), option("greek", "ΟΣΑ"), option("turkish", "İSTANBUL"),
            option("disabled", "Item 999").disabled(true));
        f.select.items(options); f.select.open();
        for (String query : new String[]{"item", "item 9", "99 ITEM", "9", "foo bar", "foobar", "missing", "missing-child", "",
            "ΟΣ", "ΟΣΑ", "İ", "İS", "i\u0307", "中文", "中文 字", "\t  "}) {
            f.select.query(query); assertEquals(fullScanOptionKeys(options, query), filteredKeys(f.select), query);
        }
        f.select.close();
    }

    private static List<String> fullScanOptionKeys(List<Option> options, String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split("\\s+"); List<String> keys = new ArrayList<String>();
        for (Option option : options) {
            StringBuilder text = new StringBuilder(option.getKey()).append('\n').append(option.getLabel());
            for (String keyword : option.getKeywords()) text.append('\n').append(keyword);
            String searchable = text.toString().toLowerCase(Locale.ROOT); boolean matches = true;
            for (String token : tokens) if (!searchable.contains(token)) { matches = false; break; }
            if (matches) keys.add(option.getKey());
        }
        return keys;
    }

    @Test void queryObserversCanReadCommittedMatchesAndVetoWithoutLosingDrafts() {
        Fixture f = new Fixture(); f.select.open(); f.select.toggleDraft("last"); List<Option> previous = f.select.getFilteredItems();
        f.select.getQueryField().addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            assertSame(previous, f.select.getFilteredItems()); assertEquals(Collections.singletonList("last"), f.select.getDraftKeys()); event.cancel();
        }});
        f.select.query("first"); assertEquals("", f.select.getQuery()); assertSame(previous, f.select.getFilteredItems()); f.select.close();
    }

    @Test void equivalentQueriesShareImmutableMatchesWithoutRebuildingNavigationOrLosingDrafts() {
        Fixture f = new Fixture(); f.select.open(); f.select.toggleDraft("last"); f.select.query("first");
        List<Option> previous = f.select.getFilteredItems(); long candidates = f.select.getFilterCandidateCount(), filters = f.select.getFilterCount();
        assertSame(previous, f.select.getList().getItems());
        for (String query : new String[]{"  FIRST   ", "first first", "FIRST first"}) {
            f.select.query(query); assertSame(previous, f.select.getFilteredItems()); assertSame(previous, f.select.getList().getItems());
            assertEquals(candidates, f.select.getFilterCandidateCount()); assertEquals("first", f.select.getActiveKey());
            assertEquals(Collections.singletonList("last"), f.select.getDraftKeys());
        }
        assertEquals(filters + 3, f.select.getFilterCount());
        f.select.query(""); assertSame(f.select.getItems(), f.select.getFilteredItems()); assertSame(f.select.getItems(), f.select.getList().getItems());
        key(f.stage.focus, Input.Keys.END, true); assertEquals("last", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.UP, true); assertEquals("first", f.select.getActiveKey());
        assertThrows(UnsupportedOperationException.class, previous::clear); assertTrue(f.select.confirmSelection());
        assertEquals(Collections.singletonList("last"), f.select.getSelectedKeys());
    }

    @Test void nonEquivalentFullCandidateMatchesKeepSnapshotsNavigationAndHiddenDrafts() {
        Fixture f = new Fixture(); f.select.items(option("first", "First common"), option("disabled", "Disabled common").disabled(true), option("last", "Last common"));
        f.select.open(); f.select.toggleDraft("last"); List<Option> catalog = f.select.getItems(); long before = f.select.getFilterCandidateCount();
        f.select.query("common"); assertSame(catalog, f.select.getFilteredItems()); assertEquals(before + 3, f.select.getFilterCandidateCount());
        key(f.stage.focus, Input.Keys.END, true); assertEquals("last", f.select.getActiveKey());
        f.select.query("first"); List<Option> subset = f.select.getFilteredItems(); before = f.select.getFilterCandidateCount();
        f.select.query("first common"); assertSame(subset, f.select.getFilteredItems()); assertSame(subset, f.select.getList().getItems());
        assertEquals(before + 1, f.select.getFilterCandidateCount()); assertEquals("first", f.select.getActiveKey());
        f.select.query("common"); assertSame(catalog, f.select.getFilteredItems()); key(f.stage.focus, Input.Keys.END, true);
        key(f.stage.focus, Input.Keys.UP, true); assertEquals("first", f.select.getActiveKey());
        f.select.query("missing"); before = f.select.getFilterCandidateCount(); f.select.query("missing-child");
        assertEquals(before, f.select.getFilterCandidateCount()); assertNull(f.select.getActiveKey());
        f.select.query("common"); assertSame(catalog, f.select.getFilteredItems()); assertEquals(Collections.singletonList(catalog.get(0)), subset);
        assertThrows(UnsupportedOperationException.class, subset::clear); assertEquals(Collections.singletonList("last"), f.select.getDraftKeys());
        assertTrue(f.select.confirmSelection()); assertEquals(Collections.singletonList("last"), f.select.getSelectedKeys());
    }

    @Test void prefixAndLaterMatchesRemainOrderedAcrossEachFirstExclusionPosition() {
        Fixture f = new Fixture(); List<Option> options = Arrays.asList(option("first", "Match first"), option("middle", "Excluded middle").disabled(true),
            option("third", "Match third"), option("tail", "Excluded tail"));
        f.select.items(options); f.select.open(); f.select.toggleDraft("third"); f.select.query("match"); List<Option> previous = f.select.getFilteredItems();
        for (String query : new String[]{"match first", "middle", "excluded", "match", "first", "missing", ""}) {
            f.select.query(query); assertEquals(fullScanOptionKeys(options, query), filteredKeys(f.select), query);
            assertEquals(Arrays.asList(options.get(0), options.get(2)), previous); assertEquals(Collections.singletonList("third"), f.select.getDraftKeys());
        }
        key(f.stage.focus, Input.Keys.END, true); assertEquals("tail", f.select.getActiveKey()); key(f.stage.focus, Input.Keys.UP, true); assertEquals("third", f.select.getActiveKey());
        assertTrue(f.select.confirmSelection()); assertEquals(Collections.singletonList("third"), f.select.getSelectedKeys());
    }

    @Test void aNonEquivalentFullMatchDoesNotBypassRowFocusVetoOrPressedRowRetirement() {
        Fixture f = new Fixture(); f.select.items(option("first", "First common"), option("last", "Last common")); f.select.open(); f.select.toggleDraft("last");
        Actor row = f.select.getList().getRow(0); f.stage.setKeyboardFocus(row); FocusListener veto = vetoBlur(); row.addListener(veto);
        List<Option> previous = f.select.getFilteredItems(); long candidates = f.select.getFilterCandidateCount(), filters = f.select.getFilterCount();
        assertThrows(IllegalStateException.class, () -> f.select.query("common")); assertEquals("", f.select.getQuery()); assertSame(row, f.stage.focus);
        assertSame(previous, f.select.getFilteredItems()); assertEquals(candidates, f.select.getFilterCandidateCount()); assertEquals(filters, f.select.getFilterCount());
        assertEquals(Collections.singletonList("last"), f.select.getDraftKeys()); row.removeListener(veto);
        key(row, Input.Keys.SPACE, true); f.select.query("common"); key(row, Input.Keys.SPACE, false);
        assertSame(previous, f.select.getFilteredItems()); assertEquals(Collections.singletonList("last"), f.select.getDraftKeys()); f.select.setVisible(false);
    }

    @Test void reorderedEquivalentTokensBroadenAndReplaceWithoutReusingAnOldPopupSnapshot() {
        Fixture f = new Fixture(); List<Option> options = Arrays.asList(option("one", "First").keywords("foo", "bar"), option("two", "Second").keywords("foobar"), option("three", "Third").keywords("foo"));
        f.select.items(options); f.select.open(); f.select.query("foo bar"); List<Option> previous = f.select.getFilteredItems(); long before = f.select.getFilterCandidateCount();
        f.select.query("BAR foo foo"); assertSame(previous, f.select.getFilteredItems()); assertEquals(before, f.select.getFilterCandidateCount());
        f.select.query("foo"); assertEquals(fullScanOptionKeys(options, "foo"), filteredKeys(f.select)); assertEquals(before + options.size(), f.select.getFilterCandidateCount());
        f.select.query("foobar"); assertEquals(Collections.singletonList("two"), filteredKeys(f.select)); assertEquals(2, previous.size());
        f.select.items(Collections.singletonList(option("new", "New").keywords("foobar"))); assertFalse(f.select.isOpen());
        f.select.open(); f.select.query("foobar"); assertEquals(Collections.singletonList("new"), filteredKeys(f.select));
        assertSame(f.select.getFilteredItems(), f.select.getList().getItems()); f.select.close();
    }

    @Test void equivalentUnicodeConstraintsUseRootCaseMappingWithoutAssumingRawPrefixes() {
        Locale original = Locale.getDefault(); Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            Fixture f = new Fixture(); List<Option> options = Arrays.asList(option("greek", "ΟΣΑ"), option("turkish", "İSTANBUL"), option("plain", "INSPECT"));
            f.select.items(options); f.select.open();
            for (String[] queries : new String[][]{{"inspect", " INSPECT inspect "}, {"İ", " i\u0307  "}, {"ΟΣΑ", " οσα ΟΣΑ "}}) {
                f.select.query(queries[0]); List<Option> previous = f.select.getFilteredItems(); long before = f.select.getFilterCandidateCount();
                f.select.query(queries[1]); assertSame(previous, f.select.getFilteredItems()); assertEquals(before, f.select.getFilterCandidateCount());
                assertEquals(fullScanOptionKeys(options, queries[1]), filteredKeys(f.select));
            }
            f.select.query("ΟΣ"); f.select.query("ΟΣΑ"); assertEquals(fullScanOptionKeys(options, "ΟΣΑ"), filteredKeys(f.select)); f.select.close();
        } finally { Locale.setDefault(original); }
    }

    @Test void sparseEnabledIndicesNavigateAcrossDisabledRunsAndFilteredEndpoints() {
        Fixture f = new Fixture(); List<Option> options = new ArrayList<Option>();
        for (int i = 0; i < 40; i++) options.add(option("key-" + i, "Common label").keywords(i % 2 == 0 ? "even" : "odd").disabled(i != 8 && i != 24 && i != 32));
        f.select.items(options); f.select.open(); f.select.toggleDraft("key-24"); assertEquals("key-8", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.UP, true); assertEquals("key-8", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.DOWN, true); assertEquals("key-24", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.DOWN, true); assertEquals("key-32", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.DOWN, true); assertEquals("key-32", f.select.getActiveKey());
        f.select.query("even"); assertEquals("key-32", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.UP, true); assertEquals("key-24", f.select.getActiveKey());
        key(f.stage.focus, Input.Keys.HOME, true); assertEquals("key-8", f.select.getActiveKey());
        f.select.query("odd"); key(f.stage.focus, Input.Keys.END, true); key(f.stage.focus, Input.Keys.DOWN, true); assertNull(f.select.getActiveKey());
        f.select.query("unmatched"); key(f.stage.focus, Input.Keys.UP, true); assertNull(f.select.getActiveKey());
        f.select.query(""); key(f.stage.focus, Input.Keys.END, true); assertEquals("key-32", f.select.getActiveKey());
        assertTrue(f.select.confirmSelection()); assertEquals(Collections.singletonList("key-24"), f.select.getSelectedKeys());
    }

    @Test void entirelyDisabledAndSingleEnabledResultsKeepNavigationAndDraftConfirmationDefined() {
        Fixture f = new Fixture(); f.select.items(option("disabled-first", "Disabled entry").disabled(true), option("only", "Only enabled"), option("disabled-last", "Disabled entry").disabled(true));
        f.select.open(); f.select.toggleDraft("only");
        for (String query : new String[]{"disabled", "missing", "only", ""}) {
            f.select.query(query);
            for (int key : new int[]{Input.Keys.UP, Input.Keys.DOWN, Input.Keys.HOME, Input.Keys.END}) {
                key(f.stage.focus, key, true); assertEquals(query.equals("disabled") || query.equals("missing") ? null : "only", f.select.getActiveKey());
            }
            assertEquals(Collections.singletonList("only"), f.select.getDraftKeys());
        }
        assertTrue(f.select.confirmSelection()); assertEquals(Collections.singletonList("only"), f.select.getSelectedKeys());
    }

    @Test void fontsLocalesAndTinyStagesPreserveDraftAndKeepAllPopupControlsContained() {
        Fixture f = new Fixture(); f.stage.width = 320; f.select.setBounds(16, 550, 288, 40); f.select.open(); f.select.toggleDraft("last");
        f.ui.fonts().setScaleMultiplier(1.6f); f.ui.setLocale("zh-CN"); f.stage.root.act(.016f); assertEquals(Collections.singletonList("last"), f.select.getDraftKeys()); assertEquals(f.ui.tr("action.confirm"), f.select.getConfirmButton().getText());
        assertTrue(f.select.getList().getEffectiveRowHeight() > 44); contained(popup(f.select), f.stage.width, f.stage.height);
        Group panel = f.select.getConfirmButton().getParent(); contained(panel, panel.getWidth(), panel.getHeight()); f.select.close();
        f.stage.width = 0; f.stage.height = 0; f.select.open(); contained(popup(f.select), 0, 0); panel = f.select.getConfirmButton().getParent(); contained(panel, panel.getWidth(), panel.getHeight()); f.select.close();
    }

    @Test void unattachedHiddenDisabledAndRejectedFocusOwnersCannotOpen() {
        UiMultiSelect select = example(NoGlUiContext.create()); select.open(); assertFalse(select.isOpen()); Fixture f = new Fixture();
        f.select.setDisabled(true); f.select.open(); assertFalse(f.select.isOpen()); f.select.setDisabled(false); f.select.setVisible(false); f.select.open(); assertFalse(f.select.isOpen());
        f.select.setVisible(true); f.stage.rejectFocus = true; f.select.open(); assertFalse(f.select.isOpen());
        assertThrows(IllegalArgumentException.class, () -> f.select.popupSize(Float.NaN, 100)); assertThrows(IllegalArgumentException.class, () -> f.select.items((Option[])null));
    }

    @Test void replacingCatalogEntriesInTheSameLocaleRefreshesTheEmptyCaption() {
        UiContext ui = NoGlUiContext.create(); UiMultiSelect select = new UiMultiSelect(ui);
        ui.localization().put("multiSelect.placeholder", "Custom prompt"); select.act(.016f);
        assertEquals("Custom prompt", select.getText());
        select.placeholder("Fixed prompt"); ui.localization().put("multiSelect.placeholder", "Other prompt"); select.act(.016f);
        assertEquals("Fixed prompt", select.getText());
    }

    private static UiMultiSelect example(UiContext ui) { return new UiMultiSelect(ui, option("first", "First"), option("disabled", "Disabled").disabled(true), option("last", "Last")); }
    private static Option option(String key, String label) { return new Option(key, label); }
    private static List<String> filteredKeys(UiMultiSelect select) { List<String> keys = new ArrayList<String>(); for (Option option : select.getFilteredItems()) keys.add(option.getKey()); return keys; }
    private static FocusListener vetoBlur() { return new FocusListener() {
        @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
        @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
    }; }
    private static void key(Actor actor, int key, boolean down) { InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(key); actor.fire(event); }
    private static void activate(Actor actor, int key) { assertNotNull(actor); key(actor, key, true); key(actor, key, false); }
    private static void pointer(Actor actor, InputEvent.Type type, float x, float y) {
        Vector2 at = actor.localToStageCoordinates(new Vector2(x, y)); InputEvent event = new InputEvent(); event.setType(type); event.setButton(Input.Buttons.LEFT); event.setPointer(0); event.setTouchFocus(false); event.setStageX(at.x); event.setStageY(at.y); actor.fire(event);
    }
    private static Actor popup(UiMultiSelect select) { Actor current = select.getConfirmButton(); while (current != null && !"multi-select-popup".equals(current.getName())) current = current.getParent(); assertNotNull(current); return current; }
    private static void contained(Actor actor, float width, float height) {
        if (!(actor instanceof Group)) return;
        for (Actor child : ((Group)actor).getChildren()) if (child.isVisible()) {
            assertTrue(child.getX() >= -.01f && child.getY() >= -.01f, child.getName()); assertTrue(child.getRight() <= width + .01f && child.getTop() <= height + .01f, child.getName());
        }
    }
    private static final class DelayedAdapter implements UiTextInputAdapter {
        Session live;
        @Override public void open(Session value) { live = value; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { live = null; }
    }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
            stage.width = 390; stage.height = 640; stage.root = new Root(); stage.root.setSize(390, 640); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static final class Root extends Group { void bind(Stage stage) { setStage(stage); } }
    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create(); final TestStage stage = stage(); final UiMultiSelect select = example(ui);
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
        @Override public boolean setKeyboardFocus(Actor actor) { if (rejectFocus && actor != null || !focus(focus, actor, FocusListener.FocusEvent.Type.keyboard)) return false; focus = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { if (!focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) return false; scroll = actor; return true; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) { if (inside(focus, actor)) focus = null; if (inside(scroll, actor)) scroll = null; }
        private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
        private boolean focus(Actor old, Actor next, FocusListener.FocusEvent.Type type) {
            if (old == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (old != null && old.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(old); if (next.fire(event)) return false; }
            return true;
        }
    }
}
