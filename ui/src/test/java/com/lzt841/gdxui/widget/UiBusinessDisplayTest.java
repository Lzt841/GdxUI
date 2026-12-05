package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiBusinessDisplayTest {
    @Test void resultTitleUsesPenAdvanceToAvoidAnUnnecessaryLastCharacterWrap() {
        UiContext ui = NoGlUiContext.create();
        ui.fonts().regular().getData().getGlyph('M').width = 6;
        UiResult result = new UiResult(ui, UiResult.Status.SUCCESS, "MMMM", "");
        layout(result, 400);
        Actor title = result.getChildren().get(1);
        assertTrue(title.getWidth() >= ui.fonts().mediumAdvance("MMMM", UiTokens.FONT_TITLE));
        assertEquals(UiTokens.FONT_TITLE * 1.45f, title.getHeight(), .01f);
    }

    @Test void descriptionsUpdatesKeysInPlaceAndRetainsOrder() {
        UiDescriptions descriptions = new UiDescriptions(NoGlUiContext.create())
            .put("Project", "GdxUI").put("Owner", "Example").put("Project", "Toolkit");
        assertEquals(2, descriptions.size());
        assertEquals("Project", descriptions.getKey(0));
        assertEquals("Owner", descriptions.getKey(1));
        assertEquals("Toolkit", descriptions.getValue("Project"));
        assertNull(descriptions.getValue("Missing"));
        assertTrue(descriptions.remove("Owner"));
        assertFalse(descriptions.remove("Owner"));
        descriptions.setValue(null, null);
        assertEquals("", descriptions.getValue(null));
        descriptions.clearEntries();
        assertEquals(0, descriptions.size());
        assertEquals(0, descriptions.getChildren().size);
        assertEquals(0, descriptions.getRowCount());
    }

    @Test void descriptionsReflowsToOneColumnWithoutClippingLongValues() {
        UiDescriptions descriptions = new UiDescriptions(NoGlUiContext.create()).columns(2).minColumnWidth(220)
            .put("Version", "1.0.0").put("Description", "A long value that wraps naturally onto several lines in narrow layouts.")
            .put("Status", "Ready").put("Owner", "Team");
        layout(descriptions, 600);
        float wideHeight = descriptions.getPrefHeight();
        assertEquals(2, descriptions.getColumnCount());
        assertEquals(2, descriptions.getRowCount());
        assertContained(descriptions);
        layout(descriptions, 150);
        assertEquals(1, descriptions.getColumnCount());
        assertEquals(4, descriptions.getRowCount());
        assertTrue(descriptions.getPrefHeight() > wideHeight);
        assertContained(descriptions);
        layout(descriptions, 600);
        assertEquals(wideHeight, descriptions.getPrefHeight(), .01f);
    }

    @Test void descriptionsRespectsConfiguredColumnLimitAndSpacing() {
        UiContext ui = NoGlUiContext.create();
        UiDescriptions descriptions = new UiDescriptions(ui).columns(3).minColumnWidth(100).gap(10, 12).pad(5)
            .put("a", "one").put("b", "two").put("c", "three");
        layout(descriptions, 340);
        assertEquals(3, descriptions.getColumnCount());
        assertEquals(5, descriptions.getChildren().first().getX(), .01f);
        float original = descriptions.getPrefHeight();
        ui.metrics().setSpacingScale(2);
        layout(descriptions, 340);
        assertTrue(descriptions.getPrefHeight() > original);
        assertContained(descriptions);
        descriptions.columns(1);
        assertEquals(1, descriptions.getColumnCount());
    }

    @Test void descriptionsRejectsInvalidGeometry() {
        UiDescriptions descriptions = new UiDescriptions(NoGlUiContext.create());
        assertThrows(IllegalArgumentException.class, () -> descriptions.columns(0));
        assertThrows(IllegalArgumentException.class, () -> descriptions.minColumnWidth(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> descriptions.labelWidth(0));
        assertThrows(IllegalArgumentException.class, () -> descriptions.gap(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> descriptions.pad(Float.POSITIVE_INFINITY));
    }

    @Test void descriptionsNativeRemovalAlsoUpdatesItsEntryModel() {
        UiDescriptions descriptions = new UiDescriptions(NoGlUiContext.create()).put("a", "one").put("b", "two");
        descriptions.getChildren().first().remove();
        assertEquals(1, descriptions.size());
        assertNull(descriptions.getValue("a"));
        descriptions.clearChildren();
        assertEquals(0, descriptions.size());
        assertEquals(0, descriptions.getPrefHeight(), .01f);
    }

    @Test void statisticPreservesApplicationFormattingAndUpdatesAffixes() {
        UiStatistic statistic = new UiStatistic(NoGlUiContext.create(), "Revenue", "12,480.50").prefix("$").suffix(" / month");
        assertEquals("12,480.50", statistic.getValue());
        assertEquals("$", statistic.getPrefix());
        assertEquals(" / month", statistic.getSuffix());
        assertEquals("$12,480.50 / month", ((UiLabel)statistic.getChildren().get(1)).getText());
        statistic.label("Amount").value("99").prefix(null).suffix(null);
        assertEquals("Amount", statistic.getLabel());
        assertEquals("99", ((UiLabel)statistic.getChildren().get(1)).getText());
        statistic.value(null);
        assertEquals("", statistic.getValue());
    }

    @Test void statisticOptionalCopyCollapsesAndValueWrapsOnNarrowWidths() {
        UiStatistic statistic = new UiStatistic(NoGlUiContext.create(), "Requests", "123,456,789")
            .trend("+12.8% compared with last month", UiStatistic.Trend.UP).description("Updated just now");
        layout(statistic, 260);
        float full = statistic.getPrefHeight();
        assertEquals(UiStatistic.Trend.UP, statistic.getTrend());
        assertEquals("Updated just now", statistic.getDescription());
        assertContained(statistic);
        layout(statistic, 80);
        assertTrue(statistic.getPrefHeight() > full);
        assertContained(statistic);
        layout(statistic, 260);
        statistic.trend(null, null).description(null);
        assertEquals(UiStatistic.Trend.NEUTRAL, statistic.getTrend());
        assertTrue(statistic.getPrefHeight() < full);
        assertFalse(statistic.getChildren().get(2).isVisible());
        assertFalse(statistic.getChildren().get(3).isVisible());
    }

    @Test void statisticUsesSharedFontAndSpacingScale() {
        UiContext ui = NoGlUiContext.create();
        UiStatistic statistic = new UiStatistic(ui, "Downloads", "1,024").description("This month");
        layout(statistic, 300);
        float original = statistic.getPrefHeight();
        ui.fonts().setScaleMultiplier(2);
        layout(statistic, 300);
        assertTrue(statistic.getPrefHeight() > original);
        assertContained(statistic);
        assertThrows(IllegalArgumentException.class, () -> statistic.valueSize(Float.NaN));
    }

    @Test void resultActionsAreRealControlsAndWrapInsteadOfOverflowing() {
        UiContext ui = NoGlUiContext.create();
        int[] presses = {0};
        UiButton button = new UiButton(ui, "Continue", UiButton.Variant.PRIMARY);
        button.onClick(() -> presses[0]++);
        UiResult result = new UiResult(ui, UiResult.Status.SUCCESS, "Saved", "Your application settings are ready.")
            .addActionItem(button).addActionItem(new UiButton(ui, "Back to dashboard", UiButton.Variant.SECONDARY));
        layout(result, 320);
        float wide = result.getPrefHeight();
        assertSame(button, result.actions().getChildren().first());
        assertContained(result);
        layout(result, 100);
        assertEquals(2, result.actions().getRowCount());
        assertTrue(result.getPrefHeight() > wide);
        assertContained(result);
        key(button, InputEvent.Type.keyDown, Input.Keys.ENTER);
        key(button, InputEvent.Type.keyUp, Input.Keys.ENTER);
        assertEquals(1, presses[0]);
    }

    @Test void resultCanChangeStatusCopyAndClearActions() {
        UiContext ui = NoGlUiContext.create();
        UiResult result = new UiResult(ui, null, null, null);
        assertEquals(UiResult.Status.INFO, result.getStatus());
        assertEquals("", result.getTitle());
        result.status(UiResult.Status.ERROR).title("Retry").description("Connection lost")
            .addActionItem(new UiButton(ui, "Retry", UiButton.Variant.PRIMARY));
        layout(result, 320);
        float withAction = result.getPrefHeight();
        result.clearActionItems();
        assertEquals(0, result.actions().getChildren().size);
        assertTrue(result.getPrefHeight() < withAction);
        assertEquals(UiResult.Status.ERROR, result.getStatus());
        assertEquals("Retry", result.getTitle());
        assertEquals("Connection lost", result.getDescription());
        assertThrows(IllegalArgumentException.class, () -> result.addActionItem(null));
    }

    @Test void resultLocalizationAndLargeTypeIncreaseHeightWithoutEscapingBounds() {
        UiContext ui = NoGlUiContext.create();
        UiResult result = new UiResult(ui, UiResult.Status.INFO, "", "").localize("empty.heading", "empty.description");
        layout(result, 160);
        assertEquals(ui.tr("empty.heading"), result.getTitle());
        float original = result.getPrefHeight();
        ui.fonts().setScaleMultiplier(2);
        layout(result, 160);
        assertTrue(result.getPrefHeight() > original);
        assertContained(result);
    }

    @Test void newDisplayComponentsRequireAContext() {
        assertThrows(IllegalArgumentException.class, () -> new UiDescriptions(null));
        assertThrows(IllegalArgumentException.class, () -> new UiStatistic(null, "", ""));
        assertThrows(IllegalArgumentException.class, () -> new UiResult(null, null, "", ""));
    }

    private static void layout(WidgetGroup group, float width) {
        group.setWidth(width);
        group.setHeight(group.getPrefHeight());
        group.validate();
    }
    private static void assertContained(Group parent) {
        for (Actor child : parent.getChildren()) {
            if (!child.isVisible()) continue;
            assertTrue(child.getX() >= -.02f, child + " left");
            assertTrue(child.getY() >= -.02f, child + " bottom");
            assertTrue(child.getRight() <= parent.getWidth() + .02f, child + " right");
            assertTrue(child.getTop() <= parent.getHeight() + .02f, child + " top");
            if (child instanceof Group) assertContained((Group)child);
        }
    }
    private static void key(Actor actor, InputEvent.Type type, int code) {
        InputEvent event = new InputEvent(); event.setType(type); event.setKeyCode(code); actor.fire(event);
    }
}
