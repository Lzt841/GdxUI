package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.UiContext;

/** Overlapping layers with ordinary Scene2D z-order and per-layer alignment and insets. */
public final class UiStackLayout extends UiRetainedLayout {
    public UiStackLayout(UiContext ui) { super(ui); }
    /** Adds a fill layer; its normal Touchable setting still controls whether it receives input. */
    public UiStackLayout add(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        addActor(actor); return this;
    }
    /** Adds a naturally sized overlay at an Align constant such as Align.topRight. */
    public UiStackLayout add(Actor actor, int alignment) {
        checkAlignment(alignment); add(actor); Item item = item(actor); item.fill = false; item.alignment = alignment; changed(); return this;
    }
    public UiStackLayout alignment(Actor actor, int alignment) {
        checkAlignment(alignment); Item item = item(actor);
        if (item.alignment != alignment) { item.alignment = alignment; changed(); } return this;
    }
    public UiStackLayout fill(Actor actor, boolean value) {
        Item item = item(actor); if (item.fill != value) { item.fill = value; changed(); } return this;
    }
    public UiStackLayout insets(Actor actor, float all) { return insets(actor, all, all, all, all); }
    /** Insets follow top, right, bottom, left order and use the shared padding metrics. */
    public UiStackLayout insets(Actor actor, float top, float right, float bottom, float left) {
        nonnegative(top, "Inset"); nonnegative(right, "Inset"); nonnegative(bottom, "Inset"); nonnegative(left, "Inset");
        Item item = item(actor);
        if (item.top != top || item.right != right || item.bottom != bottom || item.left != left) {
            item.top = top; item.right = right; item.bottom = bottom; item.left = left; changed();
        }
        return this;
    }
    public int getLayerCount() { return getChildren().size; }

    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        prefWidth = prefHeight = minWidth = minHeight = 0;
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            readWidth(item);
            float horizontal = ui.metrics().padding(item.left + item.right);
            float vertical = ui.metrics().padding(item.top + item.bottom);
            prefWidth = Math.max(prefWidth, item.preferredWidth + horizontal);
            minWidth = Math.max(minWidth, item.minimumWidth + horizontal);
            float available = Math.max(0, getWidth() - horizontal);
            float width = getWidth() <= 0 ? item.preferredWidth : clampSize(item.fill ? available : Math.min(available, item.preferredWidth), item.minimumWidth, item.maximumWidth);
            setWidth(item, width); readHeight(item);
            prefHeight = Math.max(prefHeight, item.preferredHeight + vertical);
            minHeight = Math.max(minHeight, item.minimumHeight + vertical);
        }
        measured();
    }

    @Override public void layout() {
        beginLayout(); measure();
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            float left = ui.metrics().padding(item.left), right = ui.metrics().padding(item.right);
            float top = ui.metrics().padding(item.top), bottom = ui.metrics().padding(item.bottom);
            float availableWidth = Math.max(0, getWidth() - left - right), availableHeight = Math.max(0, getHeight() - top - bottom);
            float width = clampSize(item.fill ? availableWidth : Math.min(availableWidth, item.preferredWidth), item.minimumWidth, item.maximumWidth);
            float height = clampSize(item.fill ? availableHeight : Math.min(availableHeight, item.preferredHeight), item.minimumHeight, item.maximumHeight);
            float extraWidth = Math.max(0, availableWidth - width), extraHeight = Math.max(0, availableHeight - height);
            float x = left + ((item.alignment & Align.left) != 0 ? 0 : (item.alignment & Align.right) != 0 ? extraWidth : extraWidth * .5f);
            float y = bottom + ((item.alignment & Align.bottom) != 0 ? 0 : (item.alignment & Align.top) != 0 ? extraHeight : extraHeight * .5f);
            bounds(item, x, y, width, height);
        }
    }

    private static void checkAlignment(int value) {
        if ((value & ~(Align.center | Align.left | Align.right | Align.top | Align.bottom)) != 0
            || (value & Align.left) != 0 && (value & Align.right) != 0
            || (value & Align.top) != 0 && (value & Align.bottom) != 0)
            throw new IllegalArgumentException("Alignment must use non-conflicting Align constants");
    }
}
