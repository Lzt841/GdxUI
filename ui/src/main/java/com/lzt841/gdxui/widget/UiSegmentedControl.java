package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Compact, keyboard-accessible, pointer and touch friendly single choice group. */
public final class UiSegmentedControl extends UiControl {
    private final List<String> items = new ArrayList<String>();
    private int selected = -1;
    private float indicatorIndex;
    private boolean indicatorReady;
    private int pressedIndex = -1;
    private int pressedPointer = -1;
    private Consumer<Integer> change;
    private final com.badlogic.gdx.math.Vector2 pointerPoint = new com.badlogic.gdx.math.Vector2();

    public UiSegmentedControl(UiContext ui, String... values) {
        super(ui);
        if (values != null) for (String value : values) items.add(value == null ? "" : value);
        if (!items.isEmpty()) { selected = 0; indicatorReady = true; }
        accessibleName("Segmented control");
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || isDisabled() || pressedPointer != -1) return false;
                pressedPointer = pointer;
                pressedIndex = indexAt(x, y);
                // Keep touch focus so touchUp is delivered to this listener on
                // Android/iOS as well as on desktop pointer input.
                return true;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != pressedPointer) return;
                int index = indexAt(x, y);
                if (!event.isTouchFocusCancel() && !isDisabled() && index >= 0 && pressedIndex == index) select(index);
                pressedIndex = -1;
                pressedPointer = -1;
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (items.isEmpty() || isDisabled()) return false;
                if (keycode == Input.Keys.LEFT || keycode == Input.Keys.DOWN) { select(Math.max(0, selected - 1)); return true; }
                if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.UP) { select(Math.min(items.size() - 1, selected + 1)); return true; }
                if (keycode == Input.Keys.HOME) { select(0); return true; }
                if (keycode == Input.Keys.END) { select(items.size() - 1); return true; }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    private int indexAt(float x, float y) {
        return segmentAt(x, y, getWidth(), getHeight(), items.size());
    }

    static int segmentAt(float x, float y, float width, float height, int count) {
        if (count <= 0 || width <= 0 || x < 0 || y < 0 || x >= width || y >= height) return -1;
        return Math.min(count - 1, (int)(x / width * count));
    }

    @Override protected void interactionCancelled() {
        pressedIndex = -1;
        pressedPointer = -1;
    }

    private void select(int index) {
        if (index < 0 || index >= items.size() || index == selected) return;
        int previous = selected;
        selected = index;
        if (!WidgetSupport.changed(this)) selected = previous;
        else if (change != null) change.accept(selected);
        ui.requestRendering();
    }

    public int getSelectedIndex() { return selected; }
    public String getSelectedValue() { return selected >= 0 && selected < items.size() ? items.get(selected) : null; }
    public int size() { return items.size(); }
    public String getItem(int index) { return items.get(index); }
    public UiSegmentedControl selectIndex(int index) { select(index); return this; }
    public UiSegmentedControl onChange(Consumer<Integer> listener) { change = listener; return this; }
    public UiSegmentedControl addItem(String label) {
        items.add(label == null ? "" : label);
        if (selected < 0) { selected = 0; indicatorIndex = 0; indicatorReady = true; }
        invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public UiSegmentedControl removeItem(int index) {
        if (index < 0 || index >= items.size()) return this;
        items.remove(index);
        if (items.isEmpty()) { selected = -1; indicatorIndex = 0; indicatorReady = false; }
        else if (selected >= items.size()) selected = items.size() - 1;
        else if (selected > index) selected--;
        if (selected >= 0 && !indicatorReady) { indicatorIndex = selected; indicatorReady = true; }
        invalidateHierarchy(); ui.requestRendering(); return this;
    }

    @Override public float getPrefWidth() {
        float total = Math.max(0, items.size() - 1) * 2;
        for (String item : items) total += Math.max(72, ui.fonts().mediumWidth(item, 12) + 28);
        return total;
    }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_TOUCH_TARGET; }
    @Override public void act(float delta) {
        super.act(delta);
        if (selected < 0) return;
        float next = UiMotion.approach(indicatorIndex, selected, delta, UiMotion.STANDARD, ui.isReducedMotion());
        if (next != indicatorIndex) {
            indicatorIndex = next;
            ui.requestRendering();
        }
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .45f : 1);
        float radius = Math.min(9, getHeight() * .25f);
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), radius,
            interactionColor(ui.theme().control, ui.theme().hover, ui.theme().surfaceAlt), alpha);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), radius, 1, ui.theme().border, alpha);
        if (!items.isEmpty()) {
            float segmentWidth = getWidth() / items.size();
            if (selected >= 0) {
                float inset = Math.min(3, getHeight() * .08f);
                float indicatorX = MathUtils.clamp(indicatorReady ? indicatorIndex : selected, 0, items.size() - 1) * segmentWidth;
                ui.renderer().roundRect(batch, getX() + indicatorX + inset, getY() + inset,
                    Math.max(0, segmentWidth - inset * 2), Math.max(0, getHeight() - inset * 2), radius - 1,
                    ui.theme().surface, alpha);
                ui.renderer().border(batch, getX() + indicatorX + inset, getY() + inset,
                    Math.max(0, segmentWidth - inset * 2), Math.max(0, getHeight() - inset * 2), radius - 1,
                    1, ui.theme().border, alpha);
            }
            int hoveredIndex = isHovered() ? indexAt(pointerLocalX(), getHeight() * .5f) : -1;
            for (int i = 0; i < items.size(); i++) {
                float left = getX() + i * segmentWidth;
                if (i != selected && hoveredIndex == i) {
                    ui.renderer().roundRect(batch, left + 3, getY() + 3, Math.max(0, segmentWidth - 6),
                        Math.max(0, getHeight() - 6), radius - 1, ui.theme().hover, alpha * .6f);
                }
                if (i > 0) ui.renderer().line(batch, left, getY() + 8, left, getY() + getHeight() - 8, 1, ui.theme().border, alpha * .7f);
                String label = items.get(i);
                float width = ui.fonts().mediumWidth(label, 12);
                Color color = i == selected ? ui.theme().text : ui.theme().muted;
                ui.fonts().drawMedium(batch, WidgetSupport.ellipsis(ui, label, 12, segmentWidth - 18),
                    left + (segmentWidth - Math.min(width, segmentWidth - 18)) * .5f,
                    ui.fonts().centeredMediumBaseline(getY(), getHeight(), 12), 12, color, alpha);
            }
        }
        drawFocus(batch, alpha, radius);
    }
    private float pointerLocalX() {
        if (getStage() == null || com.badlogic.gdx.Gdx.input == null) return -1;
        com.badlogic.gdx.math.Vector2 point = getStage().screenToStageCoordinates(pointerPoint.set(com.badlogic.gdx.Gdx.input.getX(), com.badlogic.gdx.Gdx.input.getY()));
        return stageToLocalCoordinates(point).x;
    }
}
