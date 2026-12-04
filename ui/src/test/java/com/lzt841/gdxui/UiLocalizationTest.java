package com.lzt841.gdxui;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UiLocalizationTest {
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
}
