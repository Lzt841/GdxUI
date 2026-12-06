package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.widget.UiCommandPalette.Command;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCommandPaletteTest {
    @Test void keyboardSelectionUsesAVisibleStandardButtonVariantWhileTheQueryKeepsFocus() {
        UiCommandPalette palette = choices(); TestStage stage = TestStage.create(); stage.addActor(palette);
        size(palette, 320, 244); palette.focusQuery();
        assertEquals(UiButton.Variant.SECONDARY, ((UiButton)palette.getResults().getRow(0)).getVariant());
        assertEquals(UiButton.Variant.GHOST, ((UiButton)palette.getResults().getRow(2)).getVariant());
        key(palette.getQueryField(), Input.Keys.DOWN, true);
        assertEquals(UiButton.Variant.GHOST, ((UiButton)palette.getResults().getRow(0)).getVariant());
        assertEquals(UiButton.Variant.SECONDARY, ((UiButton)palette.getResults().getRow(2)).getVariant());
        assertSame(palette.getQueryField(), stage.getKeyboardFocus());
    }

    @Test void commandsAreImmutableAndValidateMetadataBeforeUse() {
        String[] words = {"first"}; Command basic = command("open", "Open file");
        Command grouped = basic.group("Files").keywords(words).disabled(true); words[0] = "changed";
        assertEquals("", basic.getGroup()); assertFalse(basic.isDisabled()); assertTrue(basic.getKeywords().isEmpty());
        assertEquals("Files", grouped.getGroup()); assertEquals(Collections.singletonList("first"), grouped.getKeywords()); assertTrue(grouped.isDisabled());
        assertThrows(UnsupportedOperationException.class, () -> grouped.getKeywords().add("other"));
        assertThrows(IllegalArgumentException.class, () -> command(" ", "label"));
        assertThrows(IllegalArgumentException.class, () -> command("key", " "));
        assertThrows(IllegalArgumentException.class, () -> Command.action("key", "label", null));
        assertThrows(IllegalArgumentException.class, () -> basic.keywords((String[])null));
        assertThrows(IllegalArgumentException.class, () -> basic.keywords("fine", null));
    }

    @Test void dataIsASnapshotAndInvalidReplacementLeavesQuerySelectionAndResultsUntouched() {
        List<Command> data = new ArrayList<Command>(Arrays.asList(command("one", "First"), command("two", "Second")));
        UiCommandPalette palette = palette().commands(data).query("second"); data.clear();
        assertEquals(2, palette.getCommands().size()); assertEquals("two", palette.getSelectedKey());
        assertThrows(IllegalArgumentException.class, () -> palette.commands(Arrays.asList(command("duplicate", "a"), command("duplicate", "b"))));
        assertThrows(IllegalArgumentException.class, () -> palette.commands(Arrays.asList(command("new", "New"), null)));
        assertThrows(IllegalArgumentException.class, () -> palette.commands(null));
        assertEquals("second", palette.getQuery()); assertEquals("two", palette.getSelectedKey()); assertEquals(2, palette.getCommands().size());
        assertThrows(UnsupportedOperationException.class, () -> palette.getCommands().clear());
        assertThrows(UnsupportedOperationException.class, () -> palette.getFilteredCommands().clear());
    }

    @Test void allQueryTokensMatchAcrossKeyLabelGroupAndKeywordsWithoutChangingOrder() {
        UiCommandPalette palette = palette().commands(Arrays.asList(
            command("save-document", "Save file").group("Workspace").keywords("disk", "写入"),
            command("open", "Open file").group("Workspace").keywords("read"),
            command("disabled", "Save archive").group("Workspace").disabled(true)));
        palette.query("  WORKSPACE   disk  "); assertEquals(Collections.singletonList("save-document"), keys(palette));
        palette.query("写入"); assertEquals(Collections.singletonList("save-document"), keys(palette));
        palette.query("save"); assertEquals(Arrays.asList("save-document", "disabled"), keys(palette));
        palette.query("unknown"); assertTrue(palette.getFilteredCommands().isEmpty()); assertNull(palette.getSelectedKey()); assertTrue(palette.getEmptyLabel().isVisible());
        palette.query("\t  "); assertEquals(3, palette.getFilteredCommands().size());
    }

    @Test void progressiveQueriesVisitOnlyEarlierMatchesButBroadeningRevisitsTheCatalog() {
        List<Command> commands = new ArrayList<Command>();
        for (int i = 0; i < 10000; i++) commands.add(command("key-" + i, "Item " + i));
        UiCommandPalette palette = palette().commands(commands); long before = palette.getFilterCandidateCount(), start = before;
        int match9 = fullScanCommandKeys(commands, "item 9").size(), match99 = fullScanCommandKeys(commands, "item 99").size();
        int match999 = fullScanCommandKeys(commands, "item 999").size();
        palette.query("item 9"); assertEquals(10000, palette.getFilterCandidateCount() - before);
        before = palette.getFilterCandidateCount(); palette.query("item 99"); assertEquals(match9, palette.getFilterCandidateCount() - before);
        before = palette.getFilterCandidateCount(); palette.query("item 999"); assertEquals(match99, palette.getFilterCandidateCount() - before);
        before = palette.getFilterCandidateCount(); palette.query("item 9999"); assertEquals(match999, palette.getFilterCandidateCount() - before);
        assertEquals(13738, palette.getFilterCandidateCount() - start);
        assertEquals(Collections.singletonList("key-9999"), keys(palette));
        before = palette.getFilterCandidateCount(); palette.query("item 9"); assertEquals(10000, palette.getFilterCandidateCount() - before);
        assertEquals(match9, palette.getFilteredCommands().size());
        palette.query("missing"); before = palette.getFilterCandidateCount(); palette.query("missing-child");
        assertEquals(before, palette.getFilterCandidateCount()); assertTrue(palette.getFilteredCommands().isEmpty());
        before = palette.getFilterCandidateCount(); palette.query(""); assertEquals(10000, palette.getFilterCandidateCount() - before);
    }

    @Test void rejectedQueriesDoNotReplaceTheRefinementBasis() {
        for (boolean fail : new boolean[]{false, true}) {
            List<Command> commands = Arrays.asList(command("inside", "Item 99"), command("outside", "Needle-child extra"));
            UiCommandPalette palette = palette().commands(commands).query("item 9");
            List<Command> previous = palette.getFilteredCommands(); long candidates = palette.getFilterCandidateCount();
            palette.getQueryField().addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
                if (!"needle".equals(palette.getQuery())) return;
                if (fail) throw new IllegalStateException("rejected query");
                event.cancel();
            }});
            if (fail) assertThrows(RuntimeException.class, () -> palette.query("needle")); else palette.query("needle");
            assertEquals("item 9", palette.getQuery()); assertSame(previous, palette.getFilteredCommands());
            assertEquals(candidates, palette.getFilterCandidateCount());
            palette.query("needle-child"); assertEquals(fullScanCommandKeys(commands, "needle-child"), keys(palette));
            assertEquals(Collections.singletonList("outside"), keys(palette));
            palette.query("needle-child extra"); assertEquals(fullScanCommandKeys(commands, "needle-child extra"), keys(palette));
        }
    }

    @Test void refinedQueriesMatchAFullScanAcrossTokenReorderingWhitespaceAndContextualCaseMapping() {
        List<Command> commands = Arrays.asList(command("first", "Item 99").group("Workspace").keywords("foo", "bar", "中文 字"),
            command("second", "Item 9").keywords("foobar"), command("greek", "ΟΣΑ"), command("turkish", "İSTANBUL"),
            command("disabled", "Item 999").disabled(true));
        UiCommandPalette palette = palette().commands(commands);
        for (String query : new String[]{"item", "item 9", "99 ITEM", "9", "foo bar", "foobar", "missing", "missing-child", "",
            "ΟΣ", "ΟΣΑ", "İ", "İS", "i\u0307", "中文", "中文 字", "\t  "}) {
            palette.query(query); assertEquals(fullScanCommandKeys(commands, query), keys(palette), query);
        }
        palette.query("item 999");
        List<Command> replacement = Arrays.asList(command("replacement", "Item 9999"), command("greek", "Item 999"));
        long before = palette.getFilterCandidateCount(); palette.commands(replacement);
        assertEquals(replacement.size(), palette.getFilterCandidateCount() - before);
        assertEquals(fullScanCommandKeys(replacement, palette.getQuery()), keys(palette));
    }

    private static List<String> fullScanCommandKeys(List<Command> commands, String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split("\\s+"); List<String> keys = new ArrayList<String>();
        for (Command command : commands) {
            StringBuilder text = new StringBuilder(command.getKey()).append('\n').append(command.getLabel()).append('\n').append(command.getGroup());
            for (String keyword : command.getKeywords()) text.append('\n').append(keyword);
            String searchable = text.toString().toLowerCase(Locale.ROOT); boolean matches = true;
            for (String token : tokens) if (!searchable.contains(token)) { matches = false; break; }
            if (matches) keys.add(command.getKey());
        }
        return keys;
    }

    @Test void queryNormalizationUsesRootLocaleRatherThanCurrentTurkishLocale() {
        Locale previous = Locale.getDefault(); Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try { UiCommandPalette palette = palette().commands(Collections.singletonList(command("INSPECT", "Inspect"))).query("inspect"); assertEquals("INSPECT", palette.getSelectedKey()); }
        finally { Locale.setDefault(previous); }
    }

    @Test void equivalentConstraintsReuseTheImmutableResultsAndPreserveSelectionAndDisabledNavigation() {
        UiCommandPalette palette = choices().query("command"); TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244);
        palette.select("last"); List<Command> previous = palette.getFilteredCommands();
        assertSame(previous, palette.getResults().getItems()); long candidates = palette.getFilterCandidateCount(), filters = palette.getFilterCount();
        for (String query : new String[]{"  COMMAND   ", "command command", "COMMAND command"}) {
            palette.query(query); assertSame(previous, palette.getFilteredCommands()); assertSame(previous, palette.getResults().getItems());
            assertEquals(candidates, palette.getFilterCandidateCount()); assertEquals("last", palette.getSelectedKey());
        }
        assertEquals(filters + 3, palette.getFilterCount());
        key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("first", palette.getSelectedKey());
        palette.select(null); palette.query("command"); assertEquals("first", palette.getSelectedKey());
        palette.query(""); assertSame(palette.getCommands(), palette.getFilteredCommands()); assertSame(palette.getCommands(), palette.getResults().getItems());
        assertThrows(UnsupportedOperationException.class, () -> previous.clear());
    }

    @Test void equivalentQueryStillHonorsRowFocusVetoAndRetiresAnAcceptedArmedRow() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run command", actions::incrementAndGet))).query("run");
        TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244);
        Actor row = palette.getResults().getRow(0); stage.setKeyboardFocus(row); FocusListener veto = vetoBlur(); row.addListener(veto);
        List<Command> previous = palette.getFilteredCommands(); long candidates = palette.getFilterCandidateCount(), filters = palette.getFilterCount();
        assertThrows(IllegalStateException.class, () -> palette.query(" RUN ")); assertEquals("run", palette.getQuery());
        assertSame(previous, palette.getFilteredCommands()); assertEquals(filters, palette.getFilterCount()); assertEquals(candidates, palette.getFilterCandidateCount());
        row.removeListener(veto); key(row, Input.Keys.SPACE, true); palette.query(" RUN "); palette.validate();
        assertNull(stage.getKeyboardFocus()); key(row, Input.Keys.SPACE, false); assertEquals(0, actions.get()); assertSame(previous, palette.getFilteredCommands());
    }

    @Test void nonEquivalentQueriesThatMatchEveryCandidateKeepImmutableSnapshotsAndNavigation() {
        UiCommandPalette palette = choices(); TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244); palette.focusQuery();
        List<Command> catalog = palette.getCommands(); long before = palette.getFilterCandidateCount(); palette.select("last");
        palette.query("command"); assertSame(catalog, palette.getFilteredCommands()); assertEquals(before + 3, palette.getFilterCandidateCount());
        assertEquals("last", palette.getSelectedKey()); key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("first", palette.getSelectedKey());
        palette.query("first"); List<Command> subset = palette.getFilteredCommands(); before = palette.getFilterCandidateCount();
        palette.query("first command"); assertSame(subset, palette.getFilteredCommands()); assertSame(subset, palette.getResults().getItems());
        assertEquals(before + 1, palette.getFilterCandidateCount()); assertFalse(palette.select("last")); assertEquals("first", palette.getSelectedKey());
        palette.query("command"); assertSame(catalog, palette.getFilteredCommands()); assertTrue(palette.select("last"));
        palette.query("missing"); before = palette.getFilterCandidateCount(); palette.query("missing-child");
        assertEquals(before, palette.getFilterCandidateCount()); assertTrue(palette.getFilteredCommands().isEmpty());
        palette.query("command"); assertSame(catalog, palette.getFilteredCommands()); key(palette.getQueryField(), Input.Keys.END, true);
        assertEquals("last", palette.getSelectedKey()); assertEquals(Collections.singletonList(catalog.get(0)), subset);
        assertThrows(UnsupportedOperationException.class, subset::clear);
    }

    @Test void firstMiddleAndTrailingExclusionsKeepTheMatchedPrefixAndIndependentOldSnapshots() {
        List<Command> data = Arrays.asList(command("first", "Match first"), command("middle", "Excluded middle").disabled(true),
            command("third", "Match third"), command("tail", "Excluded tail"));
        UiCommandPalette palette = palette().commands(data).query("match"); List<Command> previous = palette.getFilteredCommands();
        for (String query : new String[]{"match first", "middle", "excluded", "match", "first", "missing", ""}) {
            palette.query(query); assertEquals(fullScanCommandKeys(data, query), keys(palette), query);
            assertEquals(Arrays.asList(data.get(0), data.get(2)), previous);
        }
        assertEquals("first", palette.getSelectedKey()); assertFalse(palette.select("middle")); assertTrue(palette.select("tail"));
    }

    @Test void aNonEquivalentFullMatchStillPreflightsFocusAndRetiresArmedRows() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run command", actions::incrementAndGet)));
        TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244);
        Actor row = palette.getResults().getRow(0); stage.setKeyboardFocus(row); FocusListener veto = vetoBlur(); row.addListener(veto);
        List<Command> previous = palette.getFilteredCommands(); long candidates = palette.getFilterCandidateCount(), filters = palette.getFilterCount();
        assertThrows(IllegalStateException.class, () -> palette.query("command")); assertEquals("", palette.getQuery()); assertSame(row, stage.getKeyboardFocus());
        assertSame(previous, palette.getFilteredCommands()); assertEquals(filters, palette.getFilterCount()); assertEquals(candidates, palette.getFilterCandidateCount());
        row.removeListener(veto); key(row, Input.Keys.SPACE, true); palette.query("command"); palette.validate();
        assertNull(stage.getKeyboardFocus()); key(row, Input.Keys.SPACE, false); assertEquals(0, actions.get()); assertSame(previous, palette.getFilteredCommands());
    }

    @Test void equivalentTokenOrderDoesNotLeakAcrossDataReplacementOrBroadenedQueries() {
        List<Command> commands = Arrays.asList(command("one", "First").keywords("foo", "bar"), command("two", "Second").keywords("foobar"), command("three", "Third").keywords("foo"));
        UiCommandPalette palette = palette().commands(commands).query("foo bar"); List<Command> previous = palette.getFilteredCommands(); long before = palette.getFilterCandidateCount();
        palette.query("BAR foo foo"); assertSame(previous, palette.getFilteredCommands()); assertEquals(before, palette.getFilterCandidateCount());
        palette.query("foo"); assertEquals(fullScanCommandKeys(commands, "foo"), keys(palette)); assertEquals(before + commands.size(), palette.getFilterCandidateCount());
        palette.query("foobar"); assertEquals(Collections.singletonList("two"), keys(palette)); assertEquals(commands.subList(0, 2), previous);
        List<Command> replacement = Arrays.asList(command("new", "New").keywords("foobar"), command("one", "First").keywords("foo"));
        before = palette.getFilterCandidateCount(); palette.commands(replacement); assertEquals(before + replacement.size(), palette.getFilterCandidateCount());
        assertEquals(fullScanCommandKeys(replacement, "foobar"), keys(palette)); assertSame(palette.getFilteredCommands(), palette.getResults().getItems());
    }

    @Test void equivalentUnicodeQueriesRemainRootNormalizedAcrossTurkishDefaultLocale() {
        Locale original = Locale.getDefault(); Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            List<Command> commands = Arrays.asList(command("greek", "ΟΣΑ"), command("turkish", "İSTANBUL"), command("plain", "INSPECT"));
            UiCommandPalette palette = palette().commands(commands);
            for (String[] queries : new String[][]{{"inspect", " INSPECT inspect "}, {"İ", " i\u0307  "}, {"ΟΣΑ", " οσα ΟΣΑ "}}) {
                palette.query(queries[0]); List<Command> previous = palette.getFilteredCommands(); long before = palette.getFilterCandidateCount();
                palette.query(queries[1]); assertSame(previous, palette.getFilteredCommands()); assertEquals(before, palette.getFilterCandidateCount());
                assertEquals(fullScanCommandKeys(commands, queries[1]), keys(palette));
            }
            palette.query("ΟΣ"); palette.query("ΟΣΑ"); assertEquals(fullScanCommandKeys(commands, "ΟΣΑ"), keys(palette));
        } finally { Locale.setDefault(original); }
    }

    @Test void navigationSkipsDisabledMatchesAndStopsAtEndpointsWithoutLosingTheQueryFocus() {
        UiCommandPalette palette = choices(); TestStage stage = TestStage.create(); stage.addActor(palette); palette.focusQuery(); size(palette, 320, 164);
        assertEquals("first", palette.getSelectedKey()); key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("last", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("last", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.HOME, true); assertEquals("first", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.END, true); assertEquals("last", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("first", palette.getSelectedKey()); assertSame(palette.getQueryField(), stage.getKeyboardFocus());
        assertFalse(palette.select("disabled")); assertFalse(palette.select("missing")); assertTrue(palette.select(null)); assertNull(palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("last", palette.getSelectedKey());
    }

    @Test void filteringAndReplacingMetadataKeepTheSelectedStableKeyWhenStillEnabled() {
        UiCommandPalette palette = choices(); palette.select("last"); palette.query("command"); assertEquals("last", palette.getSelectedKey());
        palette.commands(Arrays.asList(command("last", "Renamed command"), command("first", "First command"))); assertEquals("last", palette.getSelectedKey());
        palette.commands(Arrays.asList(command("last", "Renamed command").disabled(true), command("first", "First command"))); assertEquals("first", palette.getSelectedKey());
        palette.commands(Collections.singletonList(command("disabled", "Command").disabled(true))); assertNull(palette.getSelectedCommand()); assertFalse(palette.executeSelected());
    }

    @Test void catalogOrdinalsResolveCollidingKeysThroughFilteringReorderingAndDisabledReplacement() {
        List<Command> commands = new ArrayList<Command>(); AtomicInteger executed = new AtomicInteger(-1);
        for (int i = 0; i < 256; i++) {
            final int id = i;
            commands.add(Command.action(collisionKey(i), "Common label", () -> executed.set(id))
                .keywords(i % 3 == 0 ? "focus" : "other").disabled(i % 7 == 0));
        }
        for (Command command : commands) assertEquals(commands.get(0).getKey().hashCode(), command.getKey().hashCode());
        UiCommandPalette palette = palette().commands(commands).query("focus"); List<Command> previous = palette.getFilteredCommands();
        assertTrue(palette.select(collisionKey(129))); assertEquals(collisionKey(129), palette.getSelectedKey());
        assertFalse(palette.select(collisionKey(128))); assertFalse(palette.execute(collisionKey(128)));
        assertFalse(palette.select(collisionKey(126))); assertFalse(palette.execute(collisionKey(126))); assertFalse(palette.execute("not-present"));
        assertTrue(palette.execute(collisionKey(129))); assertEquals(129, executed.get());
        List<Command> reverse = new ArrayList<Command>(commands); Collections.reverse(reverse); palette.commands(reverse);
        assertEquals(collisionKey(129), palette.getSelectedKey()); assertEquals(fullScanCommandKeys(reverse, "focus"), keys(palette));
        palette.query("focus common"); assertTrue(palette.select(collisionKey(3))); assertTrue(palette.execute(collisionKey(3))); assertEquals(3, executed.get());
        palette.query("common"); assertTrue(palette.select(collisionKey(128))); assertTrue(palette.execute(collisionKey(128))); assertEquals(128, executed.get());
        palette.query("focus"); assertEquals(fullScanCommandKeys(reverse, "focus"), keys(palette));
        palette.select(collisionKey(129)); palette.commands(Arrays.asList(commands.get(129).disabled(true), commands.get(51)));
        assertEquals(collisionKey(51), palette.getSelectedKey()); assertFalse(palette.execute(collisionKey(129))); assertFalse(palette.execute(collisionKey(3)));
        assertTrue(palette.execute(collisionKey(51))); assertEquals(51, executed.get()); assertEquals(86, previous.size());
    }

    @Test void collidingKeyValidationAndFocusVetoCannotPublishAnotherCatalogIndex() {
        AtomicInteger actions = new AtomicInteger(); Command first = Command.action(collisionKey(0), "Common first", actions::incrementAndGet);
        Command second = Command.action(collisionKey(1), "Common second", actions::incrementAndGet);
        UiCommandPalette palette = palette().commands(Arrays.asList(first, second)).query("common"); palette.select(second.getKey());
        List<Command> catalog = palette.getCommands(), matches = palette.getFilteredCommands();
        assertThrows(IllegalArgumentException.class, () -> palette.commands(Arrays.asList(first, command(new String(first.getKey()), "Duplicate"))));
        assertSame(catalog, palette.getCommands()); assertSame(matches, palette.getFilteredCommands()); assertEquals(second.getKey(), palette.getSelectedKey());
        TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244); Actor row = palette.getResults().getRow(0);
        stage.setKeyboardFocus(row); FocusListener veto = vetoBlur(); row.addListener(veto);
        assertThrows(IllegalStateException.class, () -> palette.commands(Arrays.asList(command("new", "Common new"), first)));
        assertSame(catalog, palette.getCommands()); assertSame(matches, palette.getFilteredCommands()); assertFalse(palette.execute("new"));
        assertTrue(palette.execute(second.getKey())); assertEquals(1, actions.get());
        row.removeListener(veto); palette.commands(Arrays.asList(second, first));
        assertTrue(palette.select(first.getKey())); assertTrue(palette.execute(first.getKey())); assertEquals(2, actions.get());
    }

    @Test void sparseEnabledIndicesKeepEndpointAndClearedSelectionNavigationAfterRefinement() {
        List<Command> commands = new ArrayList<Command>();
        for (int i = 0; i < 40; i++) commands.add(command("key-" + i, "Common label").keywords(i % 2 == 0 ? "even" : "odd").disabled(i != 8 && i != 24 && i != 32));
        UiCommandPalette palette = palette().commands(commands); TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244); palette.focusQuery();
        assertEquals("key-8", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("key-8", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("key-24", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("key-32", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("key-32", palette.getSelectedKey());
        palette.query("even"); assertEquals("key-32", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("key-24", palette.getSelectedKey());
        palette.select(null); key(palette.getQueryField(), Input.Keys.UP, true); assertEquals("key-32", palette.getSelectedKey());
        palette.select(null); key(palette.getQueryField(), Input.Keys.DOWN, true); assertEquals("key-8", palette.getSelectedKey());
        palette.query("odd"); key(palette.getQueryField(), Input.Keys.END, true); key(palette.getQueryField(), Input.Keys.DOWN, true); assertNull(palette.getSelectedKey());
        palette.query("unmatched"); key(palette.getQueryField(), Input.Keys.UP, true); assertNull(palette.getSelectedKey());
        palette.query(""); key(palette.getQueryField(), Input.Keys.END, true); assertEquals("key-32", palette.getSelectedKey());
    }

    @Test void sharedCommandObjectsHaveIndependentCatalogOrdinalsAndRollbackSelection() {
        List<Command> commands = many(300), reverse = new ArrayList<Command>(commands); Collections.reverse(reverse);
        UiCommandPalette first = palette().commands(commands).query("item 29"), second = palette().commands(reverse).query("item 29");
        assertTrue(first.select("item-299")); assertEquals("item-299", second.getSelectedKey()); assertFalse(second.select("item-299"));
        first.getQueryField().onChange(value -> { throw new AssertionError("observer"); });
        assertThrows(AssertionError.class, () -> first.query("item 2")); assertEquals("item 29", first.getQuery());
        assertEquals("item-299", first.getSelectedKey()); assertEquals(fullScanCommandKeys(commands, "item 29"), keys(first));
        assertEquals(fullScanCommandKeys(reverse, "item 29"), keys(second)); assertEquals("item-299", second.getSelectedKey());
        first.getQueryField().onChange(null); first.commands(Collections.singletonList(commands.get(29)));
        assertEquals("item-29", first.getSelectedKey()); assertTrue(second.select("item-29")); assertTrue(second.select("item-299")); assertEquals("item-299", second.getSelectedKey());
    }

    @Test void completeAndPartialCatalogIndicesRemainDistinctAcrossNoMatchesClearAndEmptyReplacement() {
        AtomicInteger actions = new AtomicInteger();
        List<Command> commands = Arrays.asList(Command.action("last", "Common last", actions::incrementAndGet),
            Command.action("disabled", "Common disabled", actions::incrementAndGet).disabled(true),
            Command.action("first", "Common first", actions::incrementAndGet));
        UiCommandPalette palette = palette().commands(commands).query("common");
        assertEquals(Arrays.asList("last", "disabled", "first"), keys(palette));
        assertTrue(palette.select("first")); assertTrue(palette.execute("first"));
        assertFalse(palette.execute("disabled")); assertFalse(palette.execute("unknown"));
        palette.query("common first"); assertEquals(Collections.singletonList("first"), keys(palette));
        assertEquals("first", palette.getSelectedKey()); assertFalse(palette.select("last")); assertFalse(palette.execute("last"));
        palette.query("COMMON FIRST first"); assertEquals(Collections.singletonList("first"), keys(palette)); assertFalse(palette.execute("last"));
        palette.query("missing"); assertNull(palette.getSelectedKey()); assertFalse(palette.select("first")); assertFalse(palette.execute("first"));
        palette.query(""); assertEquals("last", palette.getSelectedKey()); assertTrue(palette.select("first")); assertTrue(palette.execute("first"));
        assertFalse(palette.select("disabled")); assertFalse(palette.execute("unknown"));
        palette.commands(Collections.<Command>emptyList()); assertTrue(palette.getFilteredCommands().isEmpty()); assertNull(palette.getSelectedKey());
        assertFalse(palette.select("first")); assertFalse(palette.execute("first")); palette.query("missing"); palette.query("");
        assertNull(palette.getSelectedKey()); assertFalse(palette.execute("unknown"));
        palette.commands(Arrays.asList(commands.get(2), commands.get(1), commands.get(0))).query("common");
        assertEquals("first", palette.getSelectedKey()); assertTrue(palette.select("last")); assertTrue(palette.execute("last"));
        assertFalse(palette.execute("disabled")); assertEquals(3, actions.get());
    }

    @Test void heldEnterExecutesOnlyOnceWithoutChangingTheQuery() {
        AtomicInteger actions = new AtomicInteger(), callbacks = new AtomicInteger();
        UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run command", actions::incrementAndGet))).query("run").onExecute(command -> callbacks.incrementAndGet());
        key(palette.getQueryField(), Input.Keys.ENTER, true); key(palette.getQueryField(), Input.Keys.ENTER, true);
        withInput(() -> typed(palette.getQueryField(), '\n')); assertEquals(1, actions.get()); assertEquals(1, callbacks.get()); assertEquals("run", palette.getQuery());
        key(palette.getQueryField(), Input.Keys.ENTER, false); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(2, actions.get());
    }

    @Test void enterReleasedOnTheClearButtonDoesNotLeaveTheQuerySubmitGuardLocked() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run", actions::incrementAndGet)));
        key(palette.getQueryField(), Input.Keys.ENTER, true); key(palette.getClearButton(), Input.Keys.ENTER, false);
        key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(2, actions.get());
    }

    @Test void compositionSuppressesExecutionAndNavigationUntilANewPhysicalEnter() throws Exception {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Arrays.asList(
            Command.action("first", "First command", actions::incrementAndGet), command("last", "Last command")));
        Field composing = UiTextField.class.getDeclaredField("composingStart"); composing.setAccessible(true); composing.setInt(palette.getQueryField(), 0);
        assertFalse(palette.executeSelected()); withInput(() -> key(palette.getQueryField(), Input.Keys.DOWN, true)); assertEquals("first", palette.getSelectedKey());
        key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(0, actions.get());
        composing.setInt(palette.getQueryField(), -1); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(0, actions.get());
        key(palette.getQueryField(), Input.Keys.ENTER, false); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(1, actions.get());
    }

    @Test void onlyExecutionEventsCanCancelTheActionAndTheyTargetTheWholePaletteOnce() {
        AtomicInteger actions = new AtomicInteger(), events = new AtomicInteger(), callbacks = new AtomicInteger();
        UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run command", actions::incrementAndGet))).onExecute(command -> callbacks.incrementAndGet());
        Group parent = new Group(); parent.addActor(palette);
        parent.addCaptureListener(event -> {
            if (event instanceof UiCommandPalette.ExecutionEvent) {
                assertSame(palette, event.getTarget()); assertEquals("run", ((UiCommandPalette.ExecutionEvent)event).getCommand().getKey()); events.incrementAndGet(); event.cancel();
            }
            return false;
        });
        palette.query("Run"); assertEquals(0, events.get()); assertFalse(palette.executeSelected());
        assertEquals(1, events.get()); assertEquals(0, actions.get()); assertEquals(0, callbacks.get()); assertEquals("Run", palette.getQuery());
    }

    @Test void dispatchFailureRestoresTheGuardAndDoesNotRunAnyAction() {
        AtomicInteger attempts = new AtomicInteger(), actions = new AtomicInteger();
        UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run", actions::incrementAndGet)));
        palette.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
            if (event instanceof UiCommandPalette.ExecutionEvent && attempts.getAndIncrement() == 0) palette.query("nested");
        }});
        RuntimeException failure = assertThrows(RuntimeException.class, palette::executeSelected); assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals(0, actions.get()); assertEquals("", palette.getQuery()); assertTrue(palette.executeSelected()); assertEquals(1, actions.get());
    }

    @Test void actionFailurePropagatesWithoutAcceptedCallbackAndActionsMayUpdateDataAfterDispatch() {
        AtomicInteger callbacks = new AtomicInteger(); UiCommandPalette palette = palette(); IllegalStateException error = new IllegalStateException("action failed");
        palette.commands(Collections.singletonList(Command.action("bad", "Bad", () -> { throw error; }))).onExecute(command -> callbacks.incrementAndGet());
        assertSame(error, assertThrows(IllegalStateException.class, palette::executeSelected)); assertEquals(0, callbacks.get());
        palette.commands(Collections.singletonList(Command.action("replace", "Replace", () -> palette.commands(Collections.singletonList(command("next", "Next"))))));
        assertTrue(palette.executeSelected()); assertEquals(1, callbacks.get()); assertEquals("next", palette.getSelectedKey());
    }

    @Test void queryVetoKeepsTheEditorSelectionUndoAndMatchingSnapshot() {
        UiCommandPalette palette = choices().query("command"); UiTextField field = palette.getQueryField(); field.model().insert(" "); field.setSelection(8, 2);
        List<Command> previous = palette.getFilteredCommands();
        field.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        palette.query("first"); assertEquals("command ", palette.getQuery()); assertSame(previous, palette.getFilteredCommands());
        assertEquals(8, field.model().getAnchor()); assertEquals(2, field.getCaretPosition()); assertTrue(field.model().undo()); assertEquals("command", field.getText());
    }

    @Test void queryEventObserversCanReadTheCommittedResultsAndSelectionWhetherTheyAcceptOrVeto() {
        for (boolean cancel : new boolean[]{false, true}) {
            UiCommandPalette palette = choices(); palette.select("last"); List<Command> previous = palette.getFilteredCommands();
            palette.getQueryField().addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
                assertEquals("first", palette.getQuery()); assertSame(previous, palette.getFilteredCommands()); assertEquals("last", palette.getSelectedKey());
                assertEquals(3, palette.getResults().getItemCount()); if (cancel) event.cancel();
            }});
            palette.query("first");
            assertEquals(cancel ? "" : "first", palette.getQuery()); assertEquals(cancel ? "last" : "first", palette.getSelectedKey());
            assertEquals(cancel ? 3 : 1, palette.getFilteredCommands().size());
        }
    }

    @Test void acceptedQueryObserverFailureCannotLeaveTheRenderedMatchesOnTheRejectedValue() {
        UiCommandPalette palette = choices(); UiTextField field = palette.getQueryField();
        field.onChange(text -> { throw new AssertionError("query observer"); });
        assertThrows(AssertionError.class, () -> palette.query("last")); assertEquals("", palette.getQuery());
        assertEquals(Arrays.asList("first", "disabled", "last"), keys(palette));
        field.onChange(null); palette.query("last"); assertEquals(Collections.singletonList("last"), keys(palette));
    }

    @Test void acceptedQueryObserverFailureRestoresThePreviousStableSelectionIncludingNoSelection() {
        for (String selected : new String[]{"last", null}) {
            UiCommandPalette palette = choices(); palette.select(selected);
            palette.getQueryField().onChange(text -> { throw new AssertionError("observer"); });
            assertThrows(AssertionError.class, () -> palette.query("first")); assertEquals("", palette.getQuery());
            assertEquals(selected, palette.getSelectedKey()); assertEquals(Arrays.asList("first", "disabled", "last"), keys(palette));
            palette.getQueryField().onChange(null); palette.query("command"); assertEquals(selected == null ? "first" : "last", palette.getSelectedKey());
        }
    }

    @Test void vetoedIncomingRowFocusDoesNotChangeSelectionOrMakeEnterExecuteTheWrongCommand() {
        AtomicInteger firstActions = new AtomicInteger(), lastActions = new AtomicInteger();
        UiCommandPalette palette = palette().commands(Arrays.asList(Command.action("first", "First", firstActions::incrementAndGet), Command.action("last", "Last", lastActions::incrementAndGet)));
        TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 164);
        Actor first = palette.getResults().getRow(0), last = palette.getResults().getRow(1);
        assertTrue(stage.setKeyboardFocus(first)); assertEquals("first", palette.getSelectedKey());
        last.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
            if (focused) { assertEquals("first", palette.getSelectedKey()); event.cancel(); }
        }});
        assertFalse(stage.setKeyboardFocus(last)); assertSame(first, stage.getKeyboardFocus()); assertEquals("first", palette.getSelectedKey());
        key(first, Input.Keys.ENTER, true); assertEquals(1, firstActions.get()); assertEquals(0, lastActions.get());
    }

    @Test void acceptedRowFocusSynchronizesSelectionOnlyAfterStageCommitsItsOwner() {
        UiCommandPalette palette = choices(); TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244);
        Actor last = palette.getResults().getRow(2);
        last.addListener(new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
            if (focused) assertEquals("first", palette.getSelectedKey());
        }});
        assertTrue(stage.setKeyboardFocus(last)); assertEquals("last", palette.getSelectedKey());
    }

    @Test void rowFocusVetoKeepsBothDataAndARejectedQueryAtomic() {
        UiCommandPalette palette = choices(); TestStage stage = TestStage.create(); stage.addActor(palette); size(palette, 320, 244);
        Actor row = palette.getResults().getRow(0); stage.setKeyboardFocus(row); row.addListener(vetoBlur());
        List<Command> data = palette.getCommands(), matches = palette.getFilteredCommands();
        assertThrows(IllegalStateException.class, () -> palette.commands(Collections.singletonList(command("new", "New"))));
        assertSame(data, palette.getCommands()); assertSame(matches, palette.getFilteredCommands()); assertSame(row, stage.getKeyboardFocus());
        assertThrows(IllegalStateException.class, () -> palette.query("last")); assertEquals("", palette.getQuery()); assertSame(matches, palette.getFilteredCommands());
    }

    @Test void tenThousandCommandsUseOnlyAPooledVisibleWindowAndCacheStaticFiltersAndBindings() {
        UiCommandPalette palette = palette().commands(many(10000)); size(palette, 320, 244);
        assertTrue(palette.getResults().getInstantiatedRowCount() <= 10); assertEquals(10000, palette.getFilteredCommands().size());
        long filters = palette.getFilterCount(), binds = palette.getResults().getBindCount(), measures = palette.getMeasurementCount(), layouts = palette.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { palette.act(1f / 60); palette.getPrefHeight(); palette.validate(); }
        assertEquals(filters, palette.getFilterCount()); assertEquals(binds, palette.getResults().getBindCount());
        assertEquals(measures, palette.getMeasurementCount()); assertEquals(layouts, palette.getLayoutCount());
        key(palette.getQueryField(), Input.Keys.END, true); assertEquals("item-9999", palette.getSelectedKey());
        assertNotNull(palette.getResults().getRow(9999)); assertTrue(palette.getResults().getInstantiatedRowCount() <= 10); assertEquals(filters, palette.getFilterCount());
        palette.query("Item 9999"); assertEquals(Collections.singletonList("item-9999"), keys(palette)); assertEquals(filters + 1, palette.getFilterCount());
    }

    @Test void clearIsAStandardKeyboardButtonAndDoesNotExecuteACommand() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run", actions::incrementAndGet))).query("run");
        key(palette.getClearButton(), Input.Keys.ENTER, true); key(palette.getClearButton(), Input.Keys.ENTER, false);
        assertEquals("", palette.getQuery()); assertEquals(0, actions.get()); assertTrue(palette.getClearButton().isDisabled());
    }

    @Test void replacingCommandsRetiresAnArmedStandardRowBeforeThatActorIsReused() {
        AtomicInteger oldAction = new AtomicInteger(), newAction = new AtomicInteger();
        UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Old", oldAction::incrementAndGet))); size(palette, 320, 164);
        Actor row = palette.getResults().getRow(0); key(row, Input.Keys.SPACE, true);
        palette.commands(Collections.singletonList(Command.action("run", "New", newAction::incrementAndGet))); palette.validate();
        key(row, Input.Keys.SPACE, false); assertEquals(0, oldAction.get()); assertEquals(0, newAction.get());
        key(row, Input.Keys.SPACE, true); key(row, Input.Keys.SPACE, false); assertEquals(1, newAction.get());
    }

    @Test void hidingDisablingAndDetachingClearHeldEnterAndRejectInactiveInput() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Collections.singletonList(Command.action("run", "Run", actions::incrementAndGet)));
        key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(1, actions.get());
        palette.setVisible(false); key(palette.getQueryField(), Input.Keys.ENTER, true); assertFalse(palette.executeSelected()); assertEquals(1, actions.get());
        palette.setVisible(true); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(2, actions.get());
        palette.setDisabled(true); key(palette.getQueryField(), Input.Keys.ENTER, true); assertFalse(palette.executeSelected()); assertEquals(2, actions.get());
        palette.setDisabled(false); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(3, actions.get());
        TestStage stage = TestStage.create(); stage.addActor(palette); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(4, actions.get());
        palette.remove(); stage.addActor(palette); key(palette.getQueryField(), Input.Keys.ENTER, true); assertEquals(5, actions.get());
    }

    @Test void hidingRetiresNativeQuerySessionsBeforeDelayedCallbacksCanEditTheRetainedQuery() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        UiCommandPalette palette = new UiCommandPalette(ui).commands(many(5)).query("Item"); palette.getQueryField().requestNativeInput(); UiTextInputAdapter.Session old = adapter.session;
        palette.setVisible(false); assertNull(adapter.session); old.updateComposition("stale", 5, 5, 0, 5); assertEquals("Item", palette.getQuery());
        palette.setVisible(true); palette.getQueryField().requestNativeInput(); assertNotSame(old, adapter.session);
    }

    @Test void physicalEnterAndNativeSubmitForThatHeldKeyDoNotExecuteTwice() {
        UiContext ui = NoGlUiContext.create(); RecordingAdapter adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter); AtomicInteger actions = new AtomicInteger();
        UiCommandPalette palette = new UiCommandPalette(ui).commands(Collections.singletonList(Command.action("run", "Run", actions::incrementAndGet)));
        palette.getQueryField().requestNativeInput(); UiTextInputAdapter.Session session = adapter.session;
        key(palette.getQueryField(), Input.Keys.ENTER, true); session.submit(); assertEquals(1, actions.get());
        key(palette.getQueryField(), Input.Keys.ENTER, false); palette.getQueryField().requestNativeInput(); adapter.session.submit(); assertEquals(2, actions.get());
    }

    @Test void embeddingInAModalLikeContainerDoesNotReplaceTheHostOrItsFocusOwner() {
        UiCommandPalette palette = choices().query("last"); TestStage stage = TestStage.create(); Group modalContent = new Group(); Actor opener = new Actor();
        stage.addActor(opener); stage.addActor(modalContent); stage.setKeyboardFocus(opener); modalContent.addActor(palette);
        assertSame(opener, stage.getKeyboardFocus()); assertSame(modalContent, palette.getParent()); assertSame(stage, palette.getStage());
        assertEquals("last", palette.getQuery()); assertTrue(palette.focusQuery()); assertSame(palette.getQueryField(), stage.getKeyboardFocus());
        assertSame(modalContent, palette.getParent()); assertSame(stage.root, stage.getRoot());
    }

    @Test void geometryRemainsContainedAtNarrowAndZeroAllocations() {
        UiCommandPalette palette = choices();
        for (float width : new float[]{320, 120, 20, 0}) for (float height : new float[]{244, 20, 0}) {
            size(palette, width, height);
            for (Actor child : palette.getChildren()) {
                assertTrue(child.getX() >= -.001f); assertTrue(child.getY() >= -.001f); assertTrue(child.getWidth() >= 0); assertTrue(child.getHeight() >= 0);
                assertTrue(child.getRight() <= width + .001f); assertTrue(child.getTop() <= height + .001f);
            }
        }
    }

    @Test void localeAndFontUpdatesRefreshDefaultsAndGeometryWithoutRefilteringCallerLabels() {
        UiContext ui = NoGlUiContext.create(); UiCommandPalette palette = new UiCommandPalette(ui).commands(many(20)); size(palette, 320, palette.getPrefHeight());
        long filters = palette.getFilterCount(); float oldHeight = palette.getPrefHeight();
        ui.setLocale(Locale.CHINESE); palette.act(0); assertEquals(ui.tr("command.placeholder"), palette.getQueryField().getAccessibleName());
        assertEquals(ui.tr("command.empty"), palette.getEmptyLabel().getText()); assertEquals(ui.tr("input.clear"), palette.getClearButton().getAccessibleName());
        assertEquals(filters, palette.getFilterCount()); ui.fonts().setScaleMultiplier(1.6f); assertTrue(palette.getPrefHeight() > oldHeight);
        palette.placeholder("Custom query").emptyText("Custom empty"); ui.setLocale(Locale.ENGLISH); palette.act(0);
        assertEquals("Custom query", palette.getQueryField().getAccessibleName()); assertEquals("Custom empty", palette.getEmptyLabel().getText());
    }

    @Test void disabledAndFilteredOutCommandsCannotBeExecutedByKey() {
        AtomicInteger actions = new AtomicInteger(); UiCommandPalette palette = palette().commands(Arrays.asList(
            Command.action("first", "First", actions::incrementAndGet), Command.action("last", "Last", actions::incrementAndGet).disabled(true)));
        assertFalse(palette.execute(null)); assertFalse(palette.execute("missing")); assertFalse(palette.execute("last"));
        palette.query("last"); assertFalse(palette.execute("first")); assertNull(palette.getSelectedKey()); assertEquals(0, actions.get());
        assertThrows(IllegalArgumentException.class, () -> palette.visibleRows(0)); assertThrows(IllegalArgumentException.class, () -> palette.visibleRows(51));
        assertThrows(IllegalArgumentException.class, () -> new UiCommandPalette(null));
    }

    private static UiCommandPalette palette() { return new UiCommandPalette(NoGlUiContext.create()); }
    private static Command command(String key, String label) { return Command.action(key, label, () -> {}); }
    private static String collisionKey(int value) {
        StringBuilder key = new StringBuilder(); for (int bit = 0; bit < 8; bit++) key.append((value & (1 << bit)) == 0 ? "Aa" : "BB"); return key.toString();
    }
    private static UiCommandPalette choices() { return palette().commands(Arrays.asList(command("first", "First command"), command("disabled", "Disabled command").disabled(true), command("last", "Last command"))); }
    private static List<Command> many(int count) { List<Command> values = new ArrayList<Command>(count); for (int i = 0; i < count; i++) values.add(command("item-" + i, "Item " + i)); return values; }
    private static List<String> keys(UiCommandPalette palette) { List<String> keys = new ArrayList<String>(); for (Command command : palette.getFilteredCommands()) keys.add(command.getKey()); return keys; }
    private static void size(UiCommandPalette palette, float width, float height) { palette.setSize(width, height); palette.validate(); }
    private static void key(Actor actor, int code, boolean down) { InputEvent event = new InputEvent(); event.setType(down ? InputEvent.Type.keyDown : InputEvent.Type.keyUp); event.setKeyCode(code); actor.fire(event); }
    private static void typed(Actor actor, char character) { InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyTyped); event.setCharacter(character); actor.fire(event); }
    private static FocusListener vetoBlur() { return new FocusListener() { @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); } }; }
    private static void withInput(Runnable action) {
        Input previous = Gdx.input; Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class}, (proxy, method, args) -> {
            if (method.getReturnType() == boolean.class) return false; if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == long.class) return 0L; if (method.getReturnType() == float.class) return 0f; return null;
        }); try { action.run(); } finally { Gdx.input = previous; }
    }
    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session session;
        @Override public void open(Session value) { session = value; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { session = null; }
    }
    private static final class Root extends Group { void stage(Stage value) { setStage(value); } }
    private static final class TestStage extends Stage {
        Root root; Actor keyboard, scroll;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class);
                stage.root = new Root(); stage.root.stage(stage); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return keyboard; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { if (!focus(keyboard, actor, FocusListener.FocusEvent.Type.keyboard)) return false; keyboard = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { if (!focus(scroll, actor, FocusListener.FocusEvent.Type.scroll)) return false; scroll = actor; return true; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) {
            if (keyboard == actor || keyboard != null && keyboard.isDescendantOf(actor)) setKeyboardFocus(null);
            if (scroll == actor || scroll != null && scroll.isDescendantOf(actor)) setScrollFocus(null);
        }
        private boolean focus(Actor old, Actor next, FocusListener.FocusEvent.Type type) {
            if (old == next) return true;
            FocusListener.FocusEvent event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(false); event.setRelatedActor(next);
            if (old != null && old.fire(event)) return false;
            if (next != null) { event = new FocusListener.FocusEvent(); event.setType(type); event.setStage(this); event.setFocused(true); event.setRelatedActor(old); if (next.fire(event)) return false; }
            return true;
        }
    }
}
