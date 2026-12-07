package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiScrollTarget;
import com.lzt841.gdxui.UiTokens;
import java.util.Arrays;
import java.util.function.Consumer;

/** A real dropdown with an outside-click shield, scrolling and keyboard navigation. */
public class UiSelect extends UiControl {
    private final String[] items;
    private int selected;
    private Popup popup;
    private Consumer<String> change;
    private final WidgetSupport.TextFit textFit = new WidgetSupport.TextFit();
    private float preferredWidth;
    private long preferredWidthGeneration = Long.MIN_VALUE, preferredWidthBuildCount;
    public UiSelect(UiContext ui, String... items) {
        super(ui);
        if (items == null || items.length == 0) throw new IllegalArgumentException("Select requires at least one item");
        this.items = Arrays.copyOf(items, items.length);
        for (String item : this.items) if (item == null) throw new IllegalArgumentException("Select items cannot be null");
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled()) return false;
                if (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP) { open(); return true; }
                return false;
            }
        });
    }
    public String getSelected() { return items[selected]; }
    public int getSelectedIndex() { return selected; }
    public String[] getItems() { return Arrays.copyOf(items, items.length); }
    public void setSelected(String value) {
        for (int i = 0; i < items.length; i++) if (items[i].equals(value)) { select(i); return; }
        throw new IllegalArgumentException("Unknown selection: " + value);
    }
    public UiSelect onChange(Consumer<String> listener) { change = listener; return this; }
    private void select(int index) {
        if (selected == index) return;
        int previous = selected; selected = index;
        if (!WidgetSupport.changed(this)) { selected = previous; return; }
        if (popup != null) { popup.highlighted = selected; popup.reveal(); }
        if (change != null) change.accept(items[index]);
        ui.requestRendering();
    }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        if (isDisabled() || isOpen() || getStage() == null) return;
        popup = new Popup(getStage());
        getStage().addActor(popup);
        getStage().setKeyboardFocus(popup);
        getStage().setScrollFocus(popup);
        ui.requestRendering();
    }
    public void close() {
        if (popup == null) return;
        Popup closing = popup;
        Stage stage = closing.getStage();
        Actor previousScroll = closing.previousScroll;
        boolean restoreFocus = stage != null && stage.getKeyboardFocus() == closing;
        boolean restoreScroll = stage != null && stage.getScrollFocus() == closing;
        closing.remove(); popup = null;
        if (stage != null) {
            if (restoreFocus) stage.setKeyboardFocus(getStage() == stage && !isDisabled() && isVisible() ? this : null);
            if (restoreScroll) stage.setScrollFocus(previousScroll != null && previousScroll.getStage() == stage ? previousScroll : null);
        }
        ui.requestRendering();
    }
    @Override public void setDisabled(boolean disabled) { super.setDisabled(disabled); if (disabled) close(); }
    @Override public boolean remove() { close(); return super.remove(); }
    @Override protected void interactionCancelled() { close(); }
    @Override protected void activated() { if (isOpen()) close(); else open(); super.activated(); }
    @Override public float getPrefWidth() {
        long generation = ui.fonts().generation();
        if (preferredWidthGeneration != generation) {
            float width = 160;
            for (String item : items) width = Math.max(width, ui.fonts().width(this, item, UiTokens.FONT_BODY) + 48);
            preferredWidth = width; preferredWidthGeneration = generation; preferredWidthBuildCount++;
        }
        return preferredWidth;
    }
    long preferredWidthBuildCount() { return preferredWidthBuildCount; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL; }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_CONTROL, stateColor(ui.theme().control, ui.theme().hover, ui.theme().surfaceAlt), alpha);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_CONTROL, UiTokens.BORDER_WIDTH,
            isOpen() ? ui.theme().accent : interactionColor(ui.theme().border, ui.theme().muted, ui.theme().accent), alpha);
        ui.fonts().draw(batch, textFit.fit(ui, getSelected(), UiTokens.FONT_BODY, getWidth() - 44, false), getX() + 12,
            ui.fonts().centeredBaseline(getY(), getHeight(), UiTokens.FONT_BODY), UiTokens.FONT_BODY, ui.theme().text, alpha);
        ui.renderer().icon(batch, UiIcon.CHEVRON_DOWN, getX() + getWidth() - 27, getY() + (getHeight() - 14) / 2, 14, ui.theme().muted, alpha);
        drawFocus(batch, alpha, 7);
    }

    private final class Popup extends Widget implements UiKeyboardCapture, UiScrollTarget, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        private final Actor previousScroll;
        private float panelX, panelY, panelWidth, panelHeight;
        private int highlighted = selected;
        private int visible;
        private float scroll, downScroll, downX, downY, highlightY = Float.NaN, opening;
        private int activePointer = -1, pressedIndex = -1;
        private boolean dragged;
        private float anchorX, anchorY;
        private String typeAhead = "";
        private long typedAt;
        private static final float ROW = 44;
        Popup(Stage stage) {
            previousScroll = stage.getScrollFocus();
            position(stage);
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                    if (!insidePanel(x, y)) { close(); event.stop(); return true; }
                    activePointer = pointer;
                    pressedIndex = indexAt(x, y);
                    downX = x; downY = y; downScroll = scroll; dragged = false;
                    if (pressedIndex >= 0) highlighted = pressedIndex;
                    ui.requestRendering(); event.stop(); return true;
                }
                @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                    if (pointer != activePointer) return;
                    if (Math.abs(y - downY) > 6 || Math.abs(x - downX) > 6) dragged = true;
                    if (dragged) { scroll = MathUtils.clamp(downScroll + y - downY, 0, maxScroll()); ui.requestRendering(); }
                }
                @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                    if (pointer != activePointer) return;
                    activePointer = -1;
                    int releaseIndex = indexAt(x, y);
                    if (!dragged && !event.isTouchFocusCancel() && pressedIndex >= 0 && pressedIndex == releaseIndex) {
                        select(releaseIndex); close();
                    }
                    pressedIndex = -1;
                }
                @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                    int index = indexAt(x, y);
                    if (index >= 0 && highlighted != index) { highlighted = index; ui.requestRendering(); }
                    return true;
                }
                @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                    scroll = MathUtils.clamp(scroll + amountY * ROW, 0, maxScroll());
                    ui.requestRendering();
                    return true;
                }
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    switch (keycode) {
                        case Input.Keys.UP: highlighted = Math.max(0, highlighted - 1); reveal(); return true;
                        case Input.Keys.DOWN: highlighted = Math.min(items.length - 1, highlighted + 1); reveal(); return true;
                        case Input.Keys.HOME: highlighted = 0; reveal(); return true;
                        case Input.Keys.END: highlighted = items.length - 1; reveal(); return true;
                        case Input.Keys.PAGE_UP: highlighted = Math.max(0, highlighted - Math.max(1, visible - 1)); reveal(); return true;
                        case Input.Keys.PAGE_DOWN: highlighted = Math.min(items.length - 1, highlighted + Math.max(1, visible - 1)); reveal(); return true;
                        case Input.Keys.ENTER: case Input.Keys.SPACE: select(highlighted); close(); return true;
                        case Input.Keys.ESCAPE: close(); return true;
                        case Input.Keys.TAB:
                            Stage stage = getStage();
                            close();
                            if (stage instanceof UiStage) ((UiStage)stage).moveFocus(Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                            return true;
                        default: return false;
                    }
                }
                @Override public boolean keyTyped(InputEvent event, char character) {
                    if (Character.isISOControl(character)) return false;
                    long now = TimeUtils.millis();
                    String key = String.valueOf(character).toLowerCase(java.util.Locale.ROOT);
                    typeAhead = now - typedAt > 700 ? key : typeAhead + key;
                    typedAt = now;
                    if (!findPrefix(typeAhead)) {
                        // Repeated first letters cycle through matching options.
                        typeAhead = key;
                        findPrefix(typeAhead);
                    }
                    return true;
                }
            });
        }
        @Override public boolean capturesTab(boolean shiftDown) { return true; }
        @Override public Actor getScrollTarget() { return this; }
        private void position(Stage stage) {
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            Vector2 origin = UiSelect.this.localToStageCoordinates(new Vector2(0, 0));
            anchorX = origin.x; anchorY = origin.y;
            panelWidth = Math.max(1, Math.min(stage.getWidth() - 16, Math.max(UiSelect.this.getWidth(), UiSelect.this.getPrefWidth())));
            visible = Math.max(1, Math.min(Math.min(7, items.length), (int)((stage.getHeight() - 28) / ROW)));
            panelHeight = Math.min(visible * ROW + 8, Math.max(1, stage.getHeight() - 16));
            panelX = MathUtils.clamp(origin.x, 8, Math.max(8, stage.getWidth() - panelWidth - 8));
            panelY = origin.y - panelHeight - 5;
            if (panelY < 8) panelY = origin.y + UiSelect.this.getHeight() + 5;
            panelY = MathUtils.clamp(panelY, 8, Math.max(8, stage.getHeight() - panelHeight - 8));
            reveal();
        }
        private void reveal() {
            scroll = revealScroll(scroll, highlighted, items.length, ROW, viewportHeight());
            if (!Float.isNaN(highlightY) && Math.abs(highlightY - highlighted * ROW) > viewportHeight()) highlightY = highlighted * ROW;
            ui.requestRendering();
        }
        private boolean findPrefix(String prefix) {
            int start = prefix.length() > 1 ? highlighted : highlighted + 1;
            for (int i = 0; i < items.length; i++) {
                int index = (start + i) % items.length;
                if (items[index].toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                    highlighted = index; reveal(); return true;
                }
            }
            return false;
        }
        private float viewportHeight() { return Math.max(1, panelHeight - 8); }
        private float maxScroll() { return Math.max(0, items.length * ROW - viewportHeight()); }
        private boolean insidePanel(float x, float y) {
            return x >= panelX && x < panelX + panelWidth && y >= panelY && y < panelY + panelHeight;
        }
        private int indexAt(float x, float y) {
            if (x < panelX + 4 || x >= panelX + panelWidth - 4 || y < panelY + 4 || y >= panelY + panelHeight - 4) return -1;
            return rowAt(panelY + panelHeight - 4 - y, scroll, items.length, ROW);
        }
        @Override public void act(float delta) {
            super.act(delta);
            if (UiSelect.this.getStage() != getStage() || (getStage() != null && getStage().getKeyboardFocus() != this)) { close(); return; }
            if (getStage() != null) {
                Vector2 anchor = UiSelect.this.localToStageCoordinates(new Vector2(0, 0));
                if (getWidth() != getStage().getWidth() || getHeight() != getStage().getHeight()
                    || anchor.x != anchorX || anchor.y != anchorY) position(getStage());
            }
            float nextOpening = UiMotion.approach(opening, 1, delta, UiMotion.QUICK, ui.isReducedMotion());
            float target = highlighted * ROW;
            float nextHighlight = Float.isNaN(highlightY) || ui.isReducedMotion() ? target
                : UiMotion.approach(highlightY, target, delta, UiMotion.STANDARD, false);
            if (opening != nextOpening || highlightY != nextHighlight) ui.requestRendering();
            opening = nextOpening; highlightY = nextHighlight;
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = parentAlpha * opening;
            ui.renderer().shadow(batch, panelX, panelY - 2, panelWidth, panelHeight, 8, alpha * .18f);
            ui.renderer().roundRect(batch, panelX, panelY, panelWidth, panelHeight, 8, ui.theme().surface, alpha);
            ui.renderer().border(batch, panelX, panelY, panelWidth, panelHeight, 8, 1, ui.theme().border, alpha);
            batch.flush();
            if (!clipBegin(panelX + 4, panelY + 4, Math.max(1, panelWidth - 8), viewportHeight())) return;
            float highlightTop = Float.isNaN(highlightY) ? highlighted * ROW : highlightY;
            ui.renderer().roundRect(batch, panelX + 4, panelY + panelHeight - 4 - ROW - highlightTop + scroll,
                panelWidth - 8, ROW, 5, ui.theme().accentSoft, alpha);
            int first = Math.max(0, (int)(scroll / ROW));
            int last = Math.min(items.length, (int)Math.ceil((scroll + viewportHeight()) / ROW));
            for (int index = first; index < last; index++) {
                float rowY = panelY + panelHeight - 4 - (index + 1) * ROW + scroll;
                ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, items[index], 13, panelWidth - 48), panelX + 12,
                    ui.fonts().centeredBaseline(rowY, ROW, 13), 13, ui.theme().text, alpha);
                if (index == selected) ui.renderer().icon(batch, UiIcon.CHECK, panelX + panelWidth - 27, rowY + (ROW - 14) * .5f, 14, ui.theme().accent, alpha);
            }
            batch.flush(); clipEnd();
            if (maxScroll() > 0) {
                float thumbHeight = Math.max(20, (panelHeight - 12) * viewportHeight() / (items.length * ROW));
                float thumbY = panelY + panelHeight - 6 - thumbHeight - (panelHeight - 12 - thumbHeight) * scroll / maxScroll();
                ui.renderer().roundRect(batch, panelX + panelWidth - 5, thumbY, 2, thumbHeight, 1, ui.theme().muted, alpha * .5f);
            }
        }
    }

    /** Geometry shared by pixel scrolling and keyboard reveal; no graphics context needed. */
    static float revealScroll(float scroll, int index, int count, float rowHeight, float viewportHeight) {
        float top = index * rowHeight, bottom = top + rowHeight;
        if (top < scroll) scroll = top;
        else if (bottom > scroll + viewportHeight) scroll = bottom - viewportHeight;
        return MathUtils.clamp(scroll, 0, Math.max(0, count * rowHeight - viewportHeight));
    }

    static int rowAt(float offsetFromTop, float scroll, int count, float rowHeight) {
        if (offsetFromTop < 0 || rowHeight <= 0) return -1;
        int index = (int)((offsetFromTop + scroll) / rowHeight);
        return index >= 0 && index < count ? index : -1;
    }
}
