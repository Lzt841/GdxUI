package com.lzt841.gdxui.widget;

import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiButtonPresentationTest {
    @Test void defaultTextAndPickerWidthsRetainTheirExistingInsets() {
        UiContext ui = NoGlUiContext.create(); UiButton button = new UiButton(ui, "Confirm");
        float textWidth = ui.fonts().mediumWidth("Confirm", UiTokens.FONT_BODY);
        assertEquals(textWidth + 28, button.getPrefWidth(), .001f);
        button.trailingIcon(UiIcon.CHEVRON_DOWN); assertEquals(textWidth + 44, button.getPrefWidth(), .001f);
    }
    @Test void compactDateUsesChosenFontAndInsetsWhenMeasuringAndRetainsThemAcrossFontScaleChanges() {
        UiContext ui = NoGlUiContext.create(); UiButton button = new UiButton(ui, "28").fontSize(12).contentPadding(2);
        assertEquals(Math.max(36, ui.fonts().mediumWidth("28", 12) + 8), button.getPrefWidth(), .001f);
        ui.fonts().setScaleMultiplier(1.6f); assertEquals(Math.max(36, ui.fonts().mediumWidth("28", 12) + 8), button.getPrefWidth(), .001f);
        assertEquals(12, button.getFontSize()); assertEquals(2, button.getContentPadding());
        assertThrows(IllegalArgumentException.class, () -> button.fontSize(0)); assertThrows(IllegalArgumentException.class, () -> button.contentPadding(-1));
        assertThrows(IllegalArgumentException.class, () -> button.fontSize(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> button.contentPadding(Float.POSITIVE_INFINITY));
    }
}
