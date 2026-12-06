package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiLocalizationTest {
    @Test void additionalComponentGalleryCopyIsAvailableInBothBuiltInLanguages() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] components = {"tagInput", "checkboxGroup", "radioGroup", "card", "collapse", "border", "spanningGrid", "masonry",
            "searchField", "avatarGroup", "stateView", "anchor", "constrained", "deck",
            "passwordField", "virtualList", "responsiveLayout", "uniformGrid",
            "commandPalette", "cascader", "buttonBar", "radialLayout", "multiSelect", "virtualGrid", "multiSplit", "weightedGrid",
            "calendar", "dateRange", "dock", "scaleBox"};
        for (String component : components) {
            String title = "demo." + component + ".title", description = "demo." + component + ".description";
            localization.setLocale(Locale.ENGLISH);
            String english = localization.text(title);
            org.junit.jupiter.api.Assertions.assertNotEquals(title, english);
            org.junit.jupiter.api.Assertions.assertNotEquals(description, localization.text(description));
            localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(title));
            org.junit.jupiter.api.Assertions.assertNotEquals(description, localization.text(description));
        }
    }
    @Test void searchAndStateDefaultsAreLocalizedInBothLanguages() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] keys = {"input.search", "state.loading", "state.empty.title", "state.empty.description",
            "state.error.title", "state.error.description", "state.retry"};
        for (String key : keys) {
            localization.setLocale(Locale.ENGLISH); String english = localization.text(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, english);
            localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, localization.text(key));
            org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(key));
        }
    }
    @Test void passwordAndVirtualListActionsHaveBuiltInTranslations() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] keys = {"password.show", "password.hide", "demo.passwordField.help", "demo.passwordField.submitted",
            "demo.virtualList.first", "demo.virtualList.middle", "demo.virtualList.last", "demo.virtualList.status",
            "demo.responsiveLayout.compact", "demo.responsiveLayout.wide", "demo.responsiveLayout.help", "demo.uniformGrid.help"};
        for (String key : keys) {
            localization.setLocale(Locale.ENGLISH); String english = localization.text(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, english);
            localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, localization.text(key));
            org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(key));
        }
        assertEquals("共 10000 条记录 · 保留 8 个行 Actor", localization.text("demo.virtualList.status", 10000, 8));
    }
    @Test void commandCascaderAndActionLayoutCopyIsLocalized() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] keys = {"command.placeholder", "command.empty", "cascader.placeholder", "cascader.back", "cascader.root",
            "demo.commandPalette.help", "demo.commandPalette.new", "demo.commandPalette.save", "demo.commandPalette.theme",
            "demo.commandPalette.locked", "demo.commandPalette.project", "demo.commandPalette.view", "demo.cascader.help",
            "demo.cascader.desktop", "demo.cascader.mobile", "demo.cascader.cleared", "demo.buttonBar.help",
            "demo.buttonBar.cancel", "demo.buttonBar.draft", "demo.buttonBar.publish", "demo.radialLayout.help", "demo.radialLayout.selected"};
        for (String key : keys) {
            localization.setLocale(Locale.ENGLISH); String english = localization.text(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, english);
            localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, localization.text(key));
            org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(key));
        }
    }
    @Test void multipleSelectionVirtualGridAndWorkspaceLayoutCopyIsLocalized() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] keys = {"multiSelect.placeholder", "multiSelect.search", "multiSelect.empty", "demo.multiSelect.help",
            "demo.multiSelect.changed", "demo.virtualGrid.item", "demo.virtualGrid.selected", "demo.virtualGrid.status", "demo.virtualGrid.help",
            "demo.multiSplit.help", "demo.multiSplit.orientation", "demo.multiSplit.first", "demo.multiSplit.editor", "demo.multiSplit.last",
            "demo.weightedGrid.help", "demo.weightedGrid.header", "demo.weightedGrid.main", "demo.weightedGrid.top", "demo.weightedGrid.bottom", "demo.weightedGrid.selected"};
        for (String key : keys) {
            localization.setLocale(Locale.ENGLISH); String english = localization.text(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, english);
            localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, localization.text(key));
            org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(key));
        }
        assertEquals("共 10000 项资源 · 3 列 · 保留 24 个卡片 Actor", localization.text("demo.virtualGrid.status", 10000, 3, 24));
    }
    @Test void builtInCatalogSwitchesAtRuntimeAndFallsBackToEnglish() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        assertEquals("Choose file…", localization.text("file.open"));
        localization.setLocale(Locale.SIMPLIFIED_CHINESE);
        assertEquals("选择文件…", localization.text("file.open"));
        assertEquals("完成", localization.text("date.done"));
        assertEquals("系列 2", localization.text("chart.series", 2));
        assertEquals("单元格 1，3", localization.text("chart.cell", 1, 3));
        localization.setLocale(Locale.ENGLISH);
        assertEquals("+4 more", localization.text("chart.more", 4));
    }

    @Test void calendarRangeDockAndScaleCopyIsAvailableInBothLanguages() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        String[] keys = {"calendar.previousMonth", "calendar.nextMonth", "dateRange.placeholder", "demo.calendar.help", "demo.calendar.selected",
            "demo.dateRange.help", "demo.dateRange.selected", "demo.dock.help", "demo.dock.tools", "demo.dock.status", "demo.dock.side", "demo.dock.editor",
            "demo.scaleBox.help", "demo.scaleBox.mode", "demo.scaleBox.action", "demo.scaleBox.clicked"};
        for (String key : keys) {
            localization.setLocale(Locale.ENGLISH); String english = localization.text(key);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, english); localization.setLocale(Locale.CHINESE);
            org.junit.jupiter.api.Assertions.assertNotEquals(key, localization.text(key)); org.junit.jupiter.api.Assertions.assertNotEquals(english, localization.text(key));
        }
    }

    @Test void customCatalogUsesNumberedArgumentsAndUnknownKeysRemainReadable() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        localization.addCatalog(Locale.ENGLISH, new HashMap<String, String>() {{
            put("items.count", "{0} items in {1}");
        }});
        assertEquals("3 items in Inbox", localization.text("items.count", 3, "Inbox"));
        assertEquals("app.unknown", localization.text("app.unknown"));
    }

    @Test void localeChangesNotifyListenersOnlyWhenTheLanguageChanges() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        final int[] changes = {0};
        localization.addListener(() -> changes[0]++);
        localization.setLocale(Locale.ENGLISH);
        assertEquals(0, changes[0]);
        localization.setLocale(Locale.CHINESE);
        assertEquals(1, changes[0]);
    }

    @Test void regionalCatalogsOverrideLanguageDefaultsAndRetainEnglishFallback() {
        UiLocalization localization = new UiLocalization(Locale.ENGLISH);
        localization.addCatalog("fr", new HashMap<String, String>() {{ put("action.cancel", "Annuler"); put("action.continue", "Continuer"); }});
        localization.addCatalog("fr-CA", new HashMap<String, String>() {{ put("action.cancel", "Fermer"); }});
        localization.setLocale("fr-CA");
        assertEquals("Fermer", localization.text("action.cancel"));
        assertEquals("Continuer", localization.text("action.continue"));
        assertEquals("Done", localization.text("date.done"));
    }

    @Test void regionalLookupObservesCatalogEditsAndRemovalWithoutChangingLocale() {
        UiLocalization localization = new UiLocalization(Locale.CANADA_FRENCH);
        localization.addCatalog("fr", new HashMap<String, String>() {{ put("action.cancel", "Annuler"); }});
        assertEquals("Annuler", localization.text("action.cancel"));
        localization.addCatalog("fr-CA", new HashMap<String, String>() {{ put("action.cancel", "Fermer"); }});
        assertEquals("Fermer", localization.text("action.cancel"));
        localization.put("action.cancel", "Retour");
        assertEquals("Retour", localization.text("action.cancel"));
        localization.put("action.cancel", null);
        assertEquals("Annuler", localization.text("action.cancel"));
        assertEquals("Done", localization.text("date.done"));
        assertEquals("custom.missing", localization.text("custom.missing"));
    }

    @Test void localeSwitchListenersReadTheNewRegionalCatalogImmediately() {
        UiLocalization localization = new UiLocalization(Locale.US);
        localization.addCatalog("en-GB", new HashMap<String, String>() {{ put("action.cancel", "UK cancel"); }});
        localization.addCatalog("zh-TW", new HashMap<String, String>() {{ put("action.cancel", "返回"); }});
        java.util.List<String> observed = new java.util.ArrayList<String>();
        localization.addListener(() -> observed.add(localization.text("action.cancel")));
        localization.setLocale(Locale.UK);
        localization.setLocale(Locale.TRADITIONAL_CHINESE);
        localization.setLocale(Locale.ENGLISH);
        assertEquals(java.util.Arrays.asList("UK cancel", "返回", "Cancel"), observed);
    }
}
