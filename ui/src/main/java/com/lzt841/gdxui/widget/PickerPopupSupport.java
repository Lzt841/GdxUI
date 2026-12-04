package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;

/** Shared fixed frame and touch-sized navigation for clipped picker content. */
final class PickerPopupSupport {
    private static final UiIcon[] ICONS = {UiIcon.CHEVRON_LEFT, null, UiIcon.CHEVRON_DOWN, UiIcon.CHEVRON_RIGHT};
    private static final float EDGE = UiTokens.SPACE_4, GAP = UiTokens.SPACE_2;
    private PickerPopupSupport() { }

    /** Auxiliary actions stay left; cancel and the primary action share the right edge and width. */
    static void layoutFooter(float x, float y, float width, UiButton cancel, UiButton confirm, UiButton... leading) {
        float actionWidth = Math.max(80, Math.max(cancel.getPrefWidth(), confirm.getPrefWidth()));
        int leadingCount = 0;
        float leadingWidth = 0;
        for (UiButton button : leading) if (button.isVisible()) {
            leadingWidth += footerWidth(button);
            leadingCount++;
        }
        float extra = footerExtraHeight(width, cancel, confirm, leading);
        float actualActionWidth = Math.min(actionWidth, Math.max(0, (width - EDGE * 2 - GAP) * .5f));
        float bottom = y + UiTokens.SPACE_3;
        float height = UiTokens.HEIGHT_TOUCH_TARGET;
        confirm.setBounds(x + width - EDGE - actualActionWidth, bottom, actualActionWidth, height);
        cancel.setBounds(confirm.getX() - GAP - actualActionWidth, bottom, actualActionWidth, height);
        float leadingAvailable = Math.max(0, width - EDGE * 2 - Math.max(0, leadingCount - 1) * GAP);
        float scale = leadingWidth > leadingAvailable ? leadingAvailable / leadingWidth : 1;
        float left = x + EDGE;
        for (UiButton button : leading) if (button.isVisible()) {
            float actualWidth = footerWidth(button) * scale;
            button.setBounds(left, bottom + extra, actualWidth, height);
            left += actualWidth + GAP;
        }
    }

    /** Enlarged/localized auxiliary captions get their own row instead of squeezing the primary actions. */
    static float footerExtraHeight(float width, UiButton cancel, UiButton confirm, UiButton... leading) {
        float desired = Math.max(80, Math.max(cancel.getPrefWidth(), confirm.getPrefWidth())) * 2 + GAP;
        int count = 0;
        for (UiButton button : leading) if (button.isVisible()) {
            desired += footerWidth(button) + GAP;
            count++;
        }
        return count > 0 && desired > width - EDGE * 2 + .01f ? UiTokens.HEIGHT_TOUCH_TARGET + GAP : 0;
    }

    private static float footerWidth(UiButton button) {
        return Math.max(button.getText().isEmpty() ? UiTokens.HEIGHT_TOUCH_TARGET : 60, button.getPrefWidth());
    }

    /** Child buttons own their press/release and Enter/Space activation. */
    static boolean isButtonTarget(Actor target) {
        for (Actor actor = target; actor != null; actor = actor.getParent())
            if (actor instanceof UiButton) return true;
        return false;
    }

    /** Traps Tab inside the popup and reveals controls clipped by a small viewport. */
    static void focusNext(WidgetGroup popup, PickerPopupLayout viewport, boolean backwards) {
        if (popup.getStage() == null) return;
        Array<UiControl> controls = new Array<>();
        collectControls(popup, controls);
        if (controls.size == 0) return;
        Actor focus = popup.getStage().getKeyboardFocus();
        int current = focus instanceof UiControl ? controls.indexOf((UiControl)focus, true) : -1;
        int next = current < 0 ? (backwards ? controls.size - 1 : 0) : current + (backwards ? -1 : 1);
        // The popup itself handles the palette, calendar or file list keyboard commands.
        if (next < 0 || next >= controls.size) {
            popup.getStage().setKeyboardFocus(popup);
            return;
        }
        UiControl control = controls.get(next);
        popup.getStage().setKeyboardFocus(control);
        revealFocusedControl(popup, viewport);
    }

    /** Keeps a focused child visible when a popup changes its content geometry. */
    static boolean revealFocusedControl(WidgetGroup popup, PickerPopupLayout viewport) {
        if (popup.getStage() == null) return false;
        Actor control = popup.getStage().getKeyboardFocus();
        if (control == null || control == popup || !control.isDescendantOf(popup)) return false;
        Vector2 point = control.localToAscendantCoordinates(popup, new Vector2());
        viewport.reveal(point.x - viewport.contentX(), point.y - viewport.contentY(),
            control.getWidth(), control.getHeight());
        return true;
    }

    private static void collectControls(Actor actor, Array<UiControl> controls) {
        if (!actor.isVisible()) return;
        if (actor instanceof UiControl && ((UiControl)actor).isFocusable()) controls.add((UiControl)actor);
        if (actor instanceof Group)
            for (Actor child : ((Group)actor).getChildren()) collectControls(child, controls);
    }

    static void frame(UiContext ui, Batch batch, PickerPopupLayout layout, float alpha) {
        ui.renderer().shadow(batch, layout.panelX, layout.panelY, layout.panelWidth, layout.panelHeight, 12, alpha);
        ui.renderer().roundRect(batch, layout.panelX, layout.panelY, layout.panelWidth, layout.panelHeight, 12, ui.theme().surface, alpha);
        ui.renderer().border(batch, layout.panelX, layout.panelY, layout.panelWidth, layout.panelHeight, 12, 1, ui.theme().border, alpha);
        if (!layout.scrolling) return;
        ui.renderer().line(batch, layout.panelX + 12, layout.viewY, layout.panelX + layout.panelWidth - 12,
            layout.viewY, 1, ui.theme().border, alpha);
        float left = layout.panelX + (layout.panelWidth - 4 * PickerPopupLayout.TOUCH) * .5f;
        for (int i = 0; i < ICONS.length; i++) {
            boolean enabled = i == 0 ? layout.scrollX > 0 : i == 1 ? layout.scrollY > 0
                : i == 2 ? layout.scrollY < layout.maxScrollY() : layout.scrollX < layout.maxScrollX();
            ui.renderer().roundRect(batch, left + i * 44 + 3, layout.panelY + 7, 38, 38, 7, ui.theme().surfaceAlt, alpha);
            if (i == 1) {
                float cx = left + i * 44 + 22, cy = layout.panelY + 26;
                ui.renderer().line(batch, cx - 4, cy - 2, cx, cy + 2, 1.4f,
                    enabled ? ui.theme().text : ui.theme().subtle, alpha * (enabled ? 1 : .45f));
                ui.renderer().line(batch, cx, cy + 2, cx + 4, cy - 2, 1.4f,
                    enabled ? ui.theme().text : ui.theme().subtle, alpha * (enabled ? 1 : .45f));
            } else ui.renderer().icon(batch, ICONS[i], left + i * 44 + 15, layout.panelY + 19, 14,
                    enabled ? ui.theme().text : ui.theme().subtle, alpha * (enabled ? 1 : .45f));
        }
    }
}
