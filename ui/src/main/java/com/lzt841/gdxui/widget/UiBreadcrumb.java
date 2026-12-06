package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** A compact path navigator whose last item represents the current location. */
public class UiBreadcrumb extends UiControl {
    private static final float SEPARATOR_SLOT = 20f;
    private static final float HORIZONTAL_PADDING = 4f;
    private String[] items;
    private float[] itemLeft = new float[0];
    private float[] itemWidth = new float[0];
    private float[] labelWidth = new float[0];
    private float separatorWidth;
    private float horizontalItemPadding = 4f;
    private int focusedIndex;
    private int hoveredIndex = -1;
    private int activePointer = -1;
    private int pressedItem = -1;
    private int releasedItem = -1;
    private boolean pointerReleaseReady;
    private boolean activationValid;
    private float cachedLayoutWidth = Float.NaN;
    private long cachedFontGeneration = Long.MIN_VALUE;
    private Consumer<String> navigate;
    private IntConsumer navigateIndex;

    public UiBreadcrumb(UiContext ui, String... items) {
        super(ui);
        setItems(items);
        setSize(getPrefWidth(), getPrefHeight());
        addCaptureListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || isDisabled() || activePointer != -1) return false;
                activePointer = pointer;
                pressedItem = indexAt(x);
                releasedItem = pressedItem;
                pointerReleaseReady = false;
                // Touch-up is delivered to registered touch-focus listeners,
                // not redispatched through the capture phase. Retain focus so
                // the release target is known before UiControl activates.
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer == activePointer) releasedItem = indexAt(x);
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                releasedItem = event.isTouchFocusCancel() ? -1 : indexAt(x);
                pointerReleaseReady = true;
            }
        });
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || isDisabled() || pointer != activePointer) return false;
                focusedIndex = indexAt(x);
                return true;
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                ensureItemLayout();
                int next = indexAt(x);
                if (hoveredIndex != next) { hoveredIndex = next; ui.requestRendering(); }
                return false;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                activePointer = -1;
                pressedItem = -1;
                releasedItem = -1;
                pointerReleaseReady = false;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, com.badlogic.gdx.scenes.scene2d.Actor toActor) {
                if (hoveredIndex != -1) { hoveredIndex = -1; ui.requestRendering(); }
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled()) return false;
                if (keycode == Input.Keys.LEFT || keycode == Input.Keys.UP) {
                    focusedIndex = Math.max(0, focusedIndex - 1); ui.requestRendering(); return true;
                }
                if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.DOWN) {
                    focusedIndex = Math.min(UiBreadcrumb.this.items.length - 1, focusedIndex + 1); ui.requestRendering(); return true;
                }
                if (keycode == Input.Keys.HOME) { focusedIndex = 0; ui.requestRendering(); return true; }
                if (keycode == Input.Keys.END) { focusedIndex = UiBreadcrumb.this.items.length - 1; ui.requestRendering(); return true; }
                return false;
            }
        });
    }

    /** Replaces the path. The last item is always treated as the current location. */
    public UiBreadcrumb setItems(String... items) {
        if (items == null || items.length == 0) throw new IllegalArgumentException("Breadcrumb requires at least one item");
        String[] copy = Arrays.copyOf(items, items.length);
        for (String item : copy) if (item == null) throw new IllegalArgumentException("Breadcrumb items cannot be null");
        this.items = copy;
        cachedLayoutWidth = Float.NaN;
        focusedIndex = copy.length - 1;
        hoveredIndex = -1;
        activePointer = -1;
        pressedItem = releasedItem = -1;
        pointerReleaseReady = activationValid = false;
        updateAccessibleName();
        invalidateHierarchy();
        ensureItemLayout();
        ui.requestRendering();
        return this;
    }

    public String[] getItems() { return Arrays.copyOf(items, items.length); }
    public String getCurrentItem() { return items[items.length - 1]; }
    public UiBreadcrumb onNavigate(Consumer<String> listener) { navigate = listener; return this; }
    /** Reports the exact ancestor segment, including paths with repeated names. */
    public UiBreadcrumb onNavigateIndex(IntConsumer listener) { navigateIndex = listener; return this; }

    private void updateAccessibleName() { accessibleName("Breadcrumb: " + items[items.length - 1]); }

    private void activateItem(int index) {
        if (index < 0 || index >= items.length - 1 || isDisabled()) return;
        if (navigateIndex != null) navigateIndex.accept(index);
        else if (navigate != null) navigate.accept(items[index]);
    }

    @Override protected void activated() {
        if (pointerReleaseReady) {
            int target = navigationTarget(pressedItem, releasedItem, items.length);
            activationValid = target >= 0 && !isDisabled();
            if (activationValid) activateItem(target);
        } else {
            activationValid = focusedIndex >= 0 && focusedIndex < items.length - 1 && !isDisabled();
            if (activationValid) activateItem(focusedIndex);
        }
    }
    @Override protected boolean shouldInvokeClickCallback() { return activationValid; }
    @Override protected boolean handlesActivationKey(int keycode) { return keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE; }
    @Override public void setDisabled(boolean disabled) {
        super.setDisabled(disabled);
        if (disabled) {
            hoveredIndex = -1;
            activePointer = -1;
            pressedItem = releasedItem = -1;
            pointerReleaseReady = activationValid = false;
        }
    }
    @Override protected void interactionCancelled() {
        hoveredIndex = -1; activePointer = -1; pressedItem = releasedItem = -1;
        pointerReleaseReady = activationValid = false;
    }

    @Override public float getMinWidth() { return Math.min(80, getPrefWidth()); }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL_COMPACT; }
    @Override public float getPrefWidth() {
        if (items == null) return 0;
        float width = HORIZONTAL_PADDING * 2;
        for (int i = 0; i < items.length; i++) {
            width += textWidth(items[i]);
            if (i < items.length - 1) width += SEPARATOR_SLOT;
        }
        return width;
    }

    private float textWidth(String text) { return ui.fonts().mediumWidth(this, text, UiTokens.FONT_LABEL) + 8; }

    private void ensureItemLayout() {
        if (items != null && (cachedLayoutWidth != getWidth() || cachedFontGeneration != ui.fonts().generation())) layoutItems(getWidth());
    }

    @Override protected void sizeChanged() {
        super.sizeChanged();
        if (items != null) layoutItems(getWidth());
    }

    private void layoutItems(float width) {
        if (items == null) return;
        int count = items.length;
        itemLeft = new float[count]; itemWidth = new float[count]; labelWidth = new float[count];
        float naturalLabels = 0;
        for (String item : items) naturalLabels += Math.max(0, textWidth(item) - 8);
        float innerWidth = Math.max(0, width - HORIZONTAL_PADDING * 2);
        float separator = count <= 1 ? 0 : Math.min(SEPARATOR_SLOT, innerWidth / (count - 1));
        separatorWidth = separator;
        float labelArea = Math.max(0, innerWidth - separator * (count - 1));
        horizontalItemPadding = Math.min(4, labelArea / Math.max(1, count * 2));
        float textSpace = Math.max(0, labelArea - horizontalItemPadding * 2 * count);
        float ratio = naturalLabels <= 0 ? 1 : Math.min(1, textSpace / naturalLabels);
        float x = HORIZONTAL_PADDING;
        for (int i = 0; i < count; i++) {
            float label = Math.max(0, textWidth(items[i]) - 8) * ratio;
            labelWidth[i] = label;
            itemLeft[i] = x;
            itemWidth[i] = label + horizontalItemPadding * 2;
            x += itemWidth[i] + (i < count - 1 ? separator : 0);
        }
        cachedLayoutWidth = width;
        cachedFontGeneration = ui.fonts().generation();
    }

    private int indexAt(float x) {
        ensureItemLayout();
        if (items == null || x < 0 || x >= getWidth()) return -1;
        return itemAt(x, itemLeft, itemWidth);
    }

    static int itemAt(float x, float[] left, float[] width) {
        if (left == null || width == null || left.length != width.length) return -1;
        for (int i = 0; i < left.length; i++) {
            if (width[i] > 0 && x >= left[i] && x < left[i] + width[i]) return i;
        }
        return -1;
    }

    static int navigationTarget(int pressed, int released, int itemCount) {
        return pressed >= 0 && pressed < itemCount - 1 && released == pressed ? pressed : -1;
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        ensureItemLayout();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float baseline = ui.fonts().centeredMediumBaseline(getY(), getHeight(), UiTokens.FONT_LABEL);
        for (int i = 0; i < items.length; i++) {
            float left = getX() + itemLeft[i];
            boolean current = i == items.length - 1;
            boolean interactive = !current && !isDisabled();
            boolean highlighted = interactive && (hoveredIndex == i || (isFocused() && focusedIndex == i)
                || (isPressed() && focusedIndex == i));
            if (highlighted) {
                ui.renderer().roundRect(batch, left, getY() + 2, itemWidth[i], getHeight() - 4,
                    5, ui.theme().hover, alpha);
            }
            String label = WidgetSupport.ellipsisMedium(ui, items[i], UiTokens.FONT_LABEL, labelWidth[i]);
            Color color = current ? ui.theme().text : interactive ? ui.theme().muted : ui.theme().subtle;
            ui.fonts().drawMedium(batch, label, left + horizontalItemPadding, baseline, UiTokens.FONT_LABEL, color, alpha);
            if (!current) {
                float iconSize = Math.max(0, Math.min(12, separatorWidth - 2));
                float iconX = left + itemWidth[i] + (separatorWidth - iconSize) * .5f;
                if (iconSize > 0) ui.renderer().icon(batch, UiIcon.CHEVRON_RIGHT, iconX, getY() + (getHeight() - iconSize) * .5f,
                    iconSize, ui.theme().subtle, alpha);
            }
        }
        drawFocus(batch, alpha, 6);
    }
}



