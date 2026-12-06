package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.UiScrollTarget;
import java.util.Arrays;
import java.util.function.Consumer;

/** Compact segmented navigation with Left/Right keyboard selection. */
public class UiTabs extends UiControl implements UiScrollTarget {
    private final String[] items;
    private int selected;
    private int pressedIndex = -1;
    private int activePointer = -1;
    private float downX, downY, downScroll, scroll, targetScroll;
    private float indicatorX, indicatorWidth;
    private boolean dragged, indicatorReady;
    private float[] itemWidths, itemOffsets;
    private float preferredWidth;
    private long measuredGeneration = Long.MIN_VALUE;
    private Consumer<String> change;
    public UiTabs(UiContext ui, String... items) {
        super(ui);
        if (items == null || items.length == 0) throw new IllegalArgumentException("Tabs require at least one item");
        this.items = Arrays.copyOf(items, items.length);
        for (String item : this.items) if (item == null) throw new IllegalArgumentException("Tab labels cannot be null");
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled() || button != Input.Buttons.LEFT || (activePointer != -1 && activePointer != pointer)) return false;
                activePointer = pointer;
                pressedIndex = indexAt(x); downX = x; downY = y; downScroll = scroll; dragged = false;
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer || isDisabled()) return;
                if (!dragged && maxScroll() > 0 && Math.abs(x - downX) > 6 && Math.abs(x - downX) > Math.abs(y - downY)) {
                    dragged = true;
                    // Once the horizontal swipe is owned by the strip, cancel
                    // its generic button click and competing parent pan focus.
                    if (getStage() != null) getStage().cancelTouchFocusExcept(this, UiTabs.this);
                }
                if (dragged) {
                    scroll = targetScroll = MathUtils.clamp(downScroll + downX - x, 0, maxScroll());
                    ui.requestRendering();
                }
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                activePointer = -1;
                if (!isDisabled() && !dragged && !event.isTouchFocusCancel() && y >= 0 && y < getHeight()
                    && pressedIndex >= 0 && pressedIndex == indexAt(x)) select(pressedIndex);
                pressedIndex = -1;
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (isDisabled() || maxScroll() <= 0) return false;
                float amount = Math.abs(amountX) > Math.abs(amountY) ? amountX : amountY;
                float before = targetScroll;
                targetScroll = MathUtils.clamp(targetScroll + amount * 42, 0, maxScroll());
                if (before == targetScroll) return false;
                event.cancel();
                ui.requestRendering();
                return true;
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled()) return false;
                if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.DOWN) { select((selected + 1) % items.length); return true; }
                if (keycode == Input.Keys.LEFT || keycode == Input.Keys.UP) { select((selected + items.length - 1) % items.length); return true; }
                if (keycode == Input.Keys.HOME) { select(0); return true; }
                if (keycode == Input.Keys.END) { select(items.length - 1); return true; }
                return false;
            }
        });
    }
    private void measureItems() {
        long generation = ui.fonts().generation();
        if (itemWidths != null && measuredGeneration == generation) return;
        if (itemWidths == null) { itemWidths = new float[items.length]; itemOffsets = new float[items.length]; }
        float width = 8;
        for (int i = 0; i < items.length; i++) {
            itemOffsets[i] = width - 4;
            itemWidths[i] = ui.fonts().mediumWidth(this, items[i], UiTokens.FONT_LABEL) + 26;
            width += itemWidths[i];
        }
        preferredWidth = width;
        measuredGeneration = generation;
    }
    private float itemWidth(int i) { measureItems(); return itemWidths[i]; }
    private float extraWidth() { return Math.max(0, (getWidth() - getPrefWidth()) / items.length); }
    private float maxScroll() { return Math.max(0, getPrefWidth() - getWidth()); }
    private float itemLeft(int index) {
        measureItems();
        return itemOffsets[index] + index * extraWidth();
    }
    private int indexAt(float x) {
        if (x < 0 || x >= getWidth()) return -1;
        x += scroll;
        float extra = extraWidth();
        float edge = 4;
        for (int i = 0; i < items.length; i++) { edge += itemWidth(i) + extra; if (x < edge) return i; }
        return items.length - 1;
    }
    private void select(int index) {
        if (selected == index) { reveal(); return; }
        int previous = selected; selected = index;
        if (!WidgetSupport.changed(this)) { selected = previous; return; }
        reveal();
        if (change != null) change.accept(items[index]);
        ui.requestRendering();
    }
    public String getSelected() { return items[selected]; }
    public int getSelectedIndex() { return selected; }
    public void setSelected(String item) { for (int i = 0; i < items.length; i++) if (items[i].equals(item)) { select(i); return; } throw new IllegalArgumentException("Unknown tab: " + item); }
    public UiTabs onChange(Consumer<String> listener) { change = listener; return this; }
    @Override public Actor getScrollTarget() { return this; }
    private void reveal() {
        float left = itemLeft(selected), right = left + itemWidth(selected) + extraWidth();
        if (left < targetScroll + 4) targetScroll = left - 4;
        else if (right > targetScroll + getWidth() - 4) targetScroll = right - getWidth() + 4;
        targetScroll = MathUtils.clamp(targetScroll, 0, maxScroll());
        ui.requestRendering();
    }
    // The local listener commits only a same-tab press/release; a horizontal
    // swipe still uses UiControl's focus and pressed-state bookkeeping.
    @Override protected void activated() { }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override public void setDisabled(boolean disabled) {
        super.setDisabled(disabled);
        if (disabled) { activePointer = -1; pressedIndex = -1; dragged = false; }
    }
    @Override protected void interactionCancelled() { activePointer = -1; pressedIndex = -1; dragged = false; }
    @Override protected void sizeChanged() { super.sizeChanged(); if (items != null) reveal(); }
    @Override public float getMinWidth() { return 44; }
    @Override public float getPrefWidth() { measureItems(); return preferredWidth; }
    @Override public float getPrefHeight() { return 44; }
    @Override public void act(float delta) {
        super.act(delta);
        float max = maxScroll();
        targetScroll = MathUtils.clamp(targetScroll, 0, max);
        float old = scroll;
        scroll = activePointer != -1 && dragged ? MathUtils.clamp(scroll, 0, max)
            : UiMotion.approach(scroll, targetScroll, delta, UiMotion.STANDARD, ui.isReducedMotion());
        float left = itemLeft(selected), width = itemWidth(selected) + extraWidth();
        float oldX = indicatorX, oldWidth = indicatorWidth;
        if (!indicatorReady) { indicatorX = left; indicatorWidth = width; indicatorReady = true; }
        else {
            indicatorX = UiMotion.approach(indicatorX, left, delta, UiMotion.STANDARD, ui.isReducedMotion());
            indicatorWidth = UiMotion.approach(indicatorWidth, width, delta, UiMotion.STANDARD, ui.isReducedMotion());
        }
        if (old != scroll || oldX != indicatorX || oldWidth != indicatorWidth) ui.requestRendering();
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 7, ui.theme().surfaceAlt, alpha);
        float left = getX() + 4 - scroll;
        float extra = extraWidth();
        batch.flush();
        if (!clipBegin(getX(), getY(), getWidth(), getHeight())) { drawFocus(batch, alpha, 7); return; }
        float selectedLeft = indicatorReady ? indicatorX : itemLeft(selected);
        float selectedWidth = indicatorReady ? indicatorWidth : itemWidth(selected) + extra;
        ui.renderer().roundRect(batch, getX() + selectedLeft - scroll, getY() + 4, selectedWidth, getHeight() - 8, 5, ui.theme().surface, alpha);
        for (int i = 0; i < items.length; i++) {
            float width = itemWidth(i) + extra;
            if (left + width >= getX() && left <= getX() + getWidth()) ui.fonts().drawMedium(batch, items[i], left + (width - (itemWidths[i] - 26)) / 2,
                ui.fonts().centeredMediumBaseline(getY(), getHeight(), UiTokens.FONT_LABEL), UiTokens.FONT_LABEL,
                i == selected ? ui.theme().text : ui.theme().muted, alpha);
            left += width;
        }
        if (maxScroll() > 0) {
            float track = Math.max(1, getWidth() - 8), thumb = Math.max(24, track * getWidth() / getPrefWidth());
            ui.renderer().roundRect(batch, getX() + 4 + (track - thumb) * scroll / maxScroll(), getY() + 1,
                thumb, 2, 1, ui.theme().muted, alpha * .45f);
        }
        batch.flush(); clipEnd();
        drawFocus(batch, alpha, 7);
    }
}
