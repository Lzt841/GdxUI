package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;

/** A themed card with a wrapping heading, an extra action, body and footer. */
public final class UiCard extends UiPanel {
    private final UiContext context;
    private final Header header;
    private final UiLabel title, description;
    private Actor body, footer;
    private float sectionGap = 16;
    private long fontGeneration = Long.MIN_VALUE;
    private float spacingScale = Float.NaN, paddingScale = Float.NaN;

    public UiCard(UiContext ui) { this(ui, ""); }
    public UiCard(UiContext ui, String title) {
        super(requireContext(ui)); context = ui;
        this.title = new UiLabel(ui, title, UiTokens.FONT_TITLE).medium().wrap(true);
        description = new UiLabel(ui, "", UiTokens.FONT_BODY) {
            @Override public void draw(Batch batch, float parentAlpha) {
                color(context.theme().muted); super.draw(batch, parentAlpha);
            }
        }.wrap(true);
        header = new Header(); top(); rebuild();
    }
    private static UiContext requireContext(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required"); return ui;
    }
    public String getTitle() { return title.getText(); }
    public String getDescription() { return description.getText(); }
    public UiLabel getTitleLabel() { return title; }
    public UiLabel getDescriptionLabel() { return description; }
    public Actor getBody() { return body != null && body.getParent() == this ? body : null; }
    public Actor getFooter() { return footer != null && footer.getParent() == this ? footer : null; }
    public Actor getExtra() { return header.extra != null && header.extra.getParent() == header ? header.extra : null; }
    public UiCard title(String value) {
        if (title.getText().equals(value == null ? "" : value)) return this;
        title.setText(value); rebuild(); return this;
    }
    public UiCard description(String value) {
        if (description.getText().equals(value == null ? "" : value)) return this;
        description.setText(value); rebuild(); return this;
    }
    public UiCard body(Actor actor) {
        discardDetachedSlots();
        if (body == actor && (actor == null || actor.getParent() == this)) return this;
        checkSlotActor(actor); body = actor; if (actor != null) addActor(actor); rebuild(); return this;
    }
    public UiCard footer(Actor actor) {
        discardDetachedSlots();
        if (footer == actor && (actor == null || actor.getParent() == this)) return this;
        checkSlotActor(actor); footer = actor; if (actor != null) addActor(actor); rebuild(); return this;
    }
    public UiCard extra(Actor actor) {
        discardDetachedSlots();
        if (header.extra == actor) return this;
        checkSlotActor(actor);
        if (header.extra != null) header.extra.remove(); header.extra = actor;
        if (actor != null) header.addActor(actor);
        rebuild(); return this;
    }
    public UiCard gap(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Gap must be finite and nonnegative");
        if (sectionGap != value) { sectionGap = value; rebuild(); } return this;
    }
    @Override public UiCard pad(float value) { super.pad(value); return this; }
    @Override public UiCard pad(float top, float left, float bottom, float right) { super.pad(top, left, bottom, right); return this; }
    @Override public UiCard bordered(boolean value) { super.bordered(value); return this; }
    @Override public UiCard radius(float value) { super.radius(value); return this; }
    private void checkSlotActor(Actor actor) {
        if (actor == this || actor == header || actor == title || actor == description
            || actor != null && isDescendantOf(actor)) throw new IllegalArgumentException("Card slots require an independent child actor");
        if (actor != null && (actor == body || actor == footer || actor == header.extra))
            throw new IllegalArgumentException("Each card slot requires a distinct actor");
    }
    private void rebuild() {
        // Rebuild only when the API changes content, never during stable frames.
        discardDetachedSlots();
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        clearChildren();
        title.setVisible(!title.getText().isEmpty()); description.setVisible(!description.getText().isEmpty());
        header.texts.clearChildren();
        if (title.isVisible()) { header.texts.add(title).growX().minWidth(0); header.texts.row(); }
        if (description.isVisible()) header.texts.add(description).growX().minWidth(0).padTop(title.isVisible() ? context.metrics().gap(4) : 0);
        boolean hasHeading = title.isVisible() || description.isVisible() || header.extra != null;
        float gap = context.metrics().gap(sectionGap);
        if (hasHeading) { add(header).growX().minWidth(0).padBottom(body != null || footer != null ? gap : 0); row(); }
        if (body != null) { add(body).growX().minWidth(0).padBottom(footer != null ? gap : 0); row(); }
        if (footer != null) { add(footer).growX().minWidth(0); row(); }
        if (focus != null && focus.getStage() == getStage() && getStage() != null) getStage().setKeyboardFocus(focus);
        invalidateHierarchy(); context.requestRendering();
    }
    private boolean discardDetachedSlots() {
        boolean changed = false;
        if (body != null && body.getParent() != this) { body = null; changed = true; }
        if (footer != null && footer.getParent() != this) { footer = null; changed = true; }
        if (header.extra != null && header.extra.getParent() != header) { header.extra = null; changed = true; }
        return changed;
    }
    private void syncMetrics() {
        long generation = context.fonts().generation();
        float spacing = context.metrics().getSpacingScale(), padding = context.metrics().getPaddingScale();
        boolean slotsChanged = discardDetachedSlots();
        if (generation != fontGeneration || spacing != spacingScale || padding != paddingScale || slotsChanged) {
            fontGeneration = generation; spacingScale = spacing; paddingScale = padding;
            refreshMetrics(); rebuild();
        }
    }
    @Override public void act(float delta) { syncMetrics(); super.act(delta); }
    @Override public void validate() { syncMetrics(); super.validate(); }
    @Override public float getPrefWidth() { if (context != null) syncMetrics(); return super.getPrefWidth(); }
    @Override public float getPrefHeight() {
        if (context != null) { syncMetrics(); prepareWidths(); }
        return super.getPrefHeight();
    }
    @Override public float getMinWidth() { return getPadLeft() + getPadRight(); }
    private void prepareWidths() {
        if (getWidth() <= 0) return;
        float available = Math.max(0, getWidth() - getPadLeft() - getPadRight());
        header.setWidth(available);
        if (body != null) body.setWidth(available);
        if (footer != null) footer.setWidth(available);
    }
    @Override public void layout() { prepareWidths(); super.layout(); }

    private final class Header extends WidgetGroup {
        final Table texts = new Table();
        Actor extra;
        float naturalExtraWidth, naturalExtraHeight, assignedExtraWidth, assignedExtraHeight;
        Header() { setTransform(false); setTouchable(Touchable.childrenOnly); addActor(texts); }
        private boolean hasExtra() { return extra != null && extra.getParent() == this && extra.isVisible(); }
        private boolean hasText() { return title.isVisible() || description.isVisible(); }
        private float extraWidth() {
            if (!hasExtra()) return 0;
            if (extra instanceof Layout) return ((Layout)extra).getPrefWidth();
            if (extra.getWidth() != assignedExtraWidth) naturalExtraWidth = extra.getWidth();
            return naturalExtraWidth;
        }
        private float extraHeight() {
            if (!hasExtra()) return 0;
            if (extra instanceof Layout) return ((Layout)extra).getPrefHeight();
            if (extra.getHeight() != assignedExtraHeight) naturalExtraHeight = extra.getHeight();
            return naturalExtraHeight;
        }
        private float measure(boolean place) {
            float width = Math.max(0, getWidth()), gap = context.metrics().gap(12);
            float ew = Math.min(width, Math.max(0, extraWidth()));
            boolean stacked = hasText() && hasExtra() && width < ew + gap + 140 * context.fonts().getScaleMultiplier();
            float tw = hasText() ? Math.max(0, width - (hasExtra() && !stacked ? ew + gap : 0)) : 0;
            texts.setWidth(tw); float th = hasText() ? texts.getPrefHeight() : 0;
            if (hasExtra()) { extra.setWidth(ew); assignedExtraWidth = ew; }
            float eh = Math.max(0, extraHeight());
            float height = stacked ? th + gap + eh : Math.max(th, eh);
            if (place) {
                texts.setBounds(0, getHeight() - th, tw, th); texts.validate();
                if (hasExtra()) {
                    extra.setBounds(stacked || !hasText() ? 0 : width - ew, stacked ? 0 : getHeight() - eh, ew, eh);
                    assignedExtraWidth = ew; assignedExtraHeight = eh;
                    if (extra instanceof Layout) ((Layout)extra).validate();
                }
            }
            return height;
        }
        @Override public float getMinWidth() { return 0; }
        @Override public float getPrefWidth() { return (hasText() ? texts.getPrefWidth() : 0) + (hasText() && hasExtra() ? context.metrics().gap(12) : 0) + extraWidth(); }
        @Override public float getPrefHeight() { return measure(false); }
        @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
        @Override public void layout() { measure(true); }
    }
}
