package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiMotion;

import java.util.function.Consumer;

/** Collapsible section with a touch-sized header, keyboard activation and animated content reveal. */
public final class UiAccordion extends WidgetGroup implements Layout {
    private static final float HEADER_HEIGHT = 44;
    private final UiContext ui;
    private final String title;
    private final UiButton header;
    private Actor content;
    private boolean expanded;
    private float expansion;
    private Consumer<Boolean> listener;
    private Consumer<Boolean> managedExpandedListener;
    private Actor expansionKeyboardFocus, expansionScrollFocus;

    public UiAccordion(UiContext ui, String title, Actor content) { this(ui, title, content, false); }
    public UiAccordion(UiContext ui, String title, Actor content, boolean expanded) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.title = title == null ? "" : title;
        this.content = content;
        this.expanded = expanded;
        this.expansion = expanded ? 1 : 0;
        setTouchable(Touchable.childrenOnly);
        header = new UiButton(ui, this.title, UiButton.Variant.GHOST).icon(expanded ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT);
        header.onClick(() -> setExpanded(!this.expanded));
        addActor(header);
        if (content != null) { addActor(content); content.setVisible(expanded); }
        setSize(getPrefWidth(), getPrefHeight());
    }

    public String getTitle() { return title; }
    public Actor getContent() { return content; }
    public boolean isExpanded() { return expanded; }
    public UiAccordion onExpandedChanged(Consumer<Boolean> callback) { listener = callback; return this; }
    /** A managed collection retains its observer independently of application callbacks. */
    void managedExpandedListener(Consumer<Boolean> callback) { managedExpandedListener = callback; }
    void notifyExpandedChanged(boolean value) { if (listener != null) listener.accept(value); }
    void copyExpandedListenerTo(UiAccordion target) { target.listener = listener; }
    Actor expansionKeyboardFocus() { return expansionKeyboardFocus; }
    Actor expansionScrollFocus() { return expansionScrollFocus; }
    public UiAccordion setContent(Actor actor) {
        if (content != null) content.remove();
        content = actor;
        if (content != null) { addActor(content); content.setVisible(expanded); }
        invalidateHierarchy();
        return this;
    }
    public UiAccordion setExpanded(boolean value) {
        if (expanded == value) return this;
        expansionKeyboardFocus = getStage() == null ? null : getStage().getKeyboardFocus();
        expansionScrollFocus = getStage() == null ? null : getStage().getScrollFocus();
        expanded = value;
        if (!value && content != null && getStage() != null) {
            Actor focus = getStage().getKeyboardFocus();
            boolean restoreHeader = focus != null && (focus == content || focus.isDescendantOf(content));
            getStage().unfocus(content);
            cancelDescendantTouches(content);
            if (restoreHeader) getStage().setKeyboardFocus(header);
        }
        if (content != null) content.setVisible(value);
        header.icon(value ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT);
        invalidateHierarchy();
        try {
            if (managedExpandedListener != null) managedExpandedListener.accept(value);
            else notifyExpandedChanged(value);
        } finally { expansionKeyboardFocus = null; expansionScrollFocus = null; }
        ui.requestRendering();
        return this;
    }

    private float contentHeight() {
        if (content == null) return 0;
        return content instanceof Layout ? ((Layout)content).getPrefHeight() : content.getHeight();
    }
    private void cancelDescendantTouches(Actor actor) {
        // Stage.unfocus(Group) removes descendant keyboard focus, but its
        // touch cancellation only matches the exact listener actor.
        if (!(actor instanceof Group) || getStage() == null) return;
        for (Actor child : ((Group)actor).getChildren()) {
            getStage().cancelTouchFocus(child);
            cancelDescendantTouches(child);
        }
    }
    private float headerHeight() { return Math.max(HEADER_HEIGHT, 13 * ui.fonts().getScaleMultiplier() * 1.45f + 18); }

    @Override public void layout() {
        float headerY = Math.max(0, getHeight() - headerHeight());
        header.setBounds(0, headerY, getWidth(), headerHeight());
        if (content != null) {
            content.setWidth(getWidth());
            if (content instanceof Layout) ((Layout)content).validate();
            float full = contentHeight();
            content.setVisible(expanded && expansion > 0);
            content.setBounds(0, headerY - full, getWidth(), full);
            if (content instanceof Layout) ((Layout)content).validate();
        }
    }

    @Override public void act(float delta) {
        super.act(delta);
        float target = expanded ? 1 : 0;
        float next = UiMotion.approach(expansion, target, delta, UiMotion.EMPHASIZED, ui.isReducedMotion());
        if (next != expansion) {
            expansion = next;
            invalidateHierarchy();
            ui.requestRendering();
        }
    }

    @Override public float getPrefWidth() {
        float childWidth = content instanceof Layout ? ((Layout)content).getPrefWidth() : content == null ? 0 : content.getWidth();
        return Math.max(220, childWidth);
    }
    @Override public float getPrefHeight() { return headerHeight() + contentHeight() * expansion; }
    @Override public float getMinWidth() { return 120; }
    @Override public float getMinHeight() { return headerHeight(); }

    @Override public Actor hit(float x, float y, boolean touchable) {
        validate();
        // Group.hit normally visits children even outside the parent's bounds.
        // Clipped/collapsed controls must not steal a canvas gesture below us.
        if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return null;
        float headerY = Math.max(0, getHeight() - headerHeight());
        float shown = Math.min(contentHeight() * expansion, headerY);
        if (y < headerY && (!expanded || y < headerY - shown)) return null;
        return super.hit(x, y, touchable);
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        float alpha = parentAlpha * getColor().a;
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 8, ui.theme().surface, alpha);
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 8, 1, ui.theme().border, alpha);
        applyTransform(batch, computeTransform());
        float headerY = Math.max(0, getHeight() - headerHeight());
        float shown = Math.min(contentHeight() * expansion, headerY);
        if (content != null && shown > 0) {
            batch.flush();
            if (clipBegin(0, headerY - shown, getWidth(), shown)) {
                content.draw(batch, parentAlpha * getColor().a);
                batch.flush(); clipEnd();
            }
        }
        header.draw(batch, parentAlpha);
        resetTransform(batch);
    }
}
