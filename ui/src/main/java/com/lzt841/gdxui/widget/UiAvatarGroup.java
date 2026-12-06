package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** Retained overlapping native avatars with an optional standard overflow action. */
public final class UiAvatarGroup extends WidgetGroup {
    private final UiContext ui;
    private final ArrayList<UiAvatar> avatars = new ArrayList<UiAvatar>();
    private final ArrayList<UiAvatar> shown = new ArrayList<UiAvatar>();
    private final UiButton overflow;
    private final Vector2 hitPoint = new Vector2();
    private boolean[] visibility = new boolean[0];
    private IntConsumer overflowListener;
    private float avatarSize = 36, overlap = 12, prefWidth, prefHeight, counterWidth;
    private int maximumVisible = 5, overflowCount;
    private boolean measureDirty = true;
    private long fontGeneration = Long.MIN_VALUE, measurementCount, layoutCount;

    public UiAvatarGroup(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(true); setTouchable(Touchable.childrenOnly);
        overflow = new UiButton(ui, "", UiButton.Variant.SECONDARY).onClick(() -> {
            int count = getOverflowCount(); if (count > 0 && overflowListener != null) overflowListener.accept(count);
        });
        overflow.setVisible(false); overflow.setDisabled(true); super.addActor(overflow);
    }

    /** Takes the actual actor into this group; it never clones an avatar or owns disposable resources. */
    public UiAvatarGroup add(UiAvatar avatar) { addActor(avatar); return this; }
    public boolean remove(UiAvatar avatar) { return avatar != null && avatar.getParent() == this && removeActor(avatar); }
    public UiAvatarGroup clearAvatars() {
        while (!avatars.isEmpty()) removeActor(avatars.get(avatars.size() - 1)); return this;
    }
    /** Includes application-hidden avatars; returned actor identities remain the originals. */
    public List<UiAvatar> getAvatars() { syncState(); return Collections.unmodifiableList(new ArrayList<UiAvatar>(avatars)); }
    public UiAvatarGroup maxVisible(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one avatar must be allowed");
        if (maximumVisible != value) { maximumVisible = value; changed(); } return this;
    }
    public int getMaxVisible() { return maximumVisible; }
    /** Controls the layout size of every avatar; individual avatar content and styling remain untouched. */
    public UiAvatarGroup size(float value) {
        if (!Float.isFinite(value) || value < 20 || value <= overlap) throw new IllegalArgumentException("Size must be finite, at least 20 and larger than overlap");
        if (avatarSize != value) { avatarSize = value; changed(); } return this;
    }
    public float getAvatarSize() { return avatarSize; }
    public UiAvatarGroup overlap(float value) {
        if (!Float.isFinite(value) || value < 0 || value >= avatarSize) throw new IllegalArgumentException("Overlap must be finite, nonnegative and smaller than size");
        if (overlap != value) { overlap = value; changed(); } return this;
    }
    public float getOverlap() { return overlap; }
    public UiAvatarGroup onOverflow(IntConsumer listener) {
        overflowListener = listener; overflow.setDisabled(listener == null); return this;
    }
    public UiButton getOverflowButton() { return overflow; }
    public int getVisibleCount() { measure(); return shown.size(); }
    public int getOverflowCount() { measure(); return overflowCount; }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }

    private void requireAvatar(Actor actor) {
        if (!(actor instanceof UiAvatar)) throw new IllegalArgumentException("Avatar groups accept UiAvatar actors only");
    }
    @Override public void addActor(Actor actor) { requireAvatar(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { requireAvatar(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { requireAvatar(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { requireAvatar(actor); super.addActorAfter(after, actor); }
    /** Clears public avatar children while retaining the component's internal overflow control. */
    @Override public void clearChildren(boolean unfocus) {
        super.clearChildren(unfocus);
        if (overflow != null) super.addActor(overflow);
    }
    @Override protected void childrenChanged() {
        super.childrenChanged();
        if (avatars == null) return;
        rebuildAvatarOrder();
        measureDirty = true; if (ui != null) ui.requestRendering();
    }
    private void rebuildAvatarOrder() {
        avatars.clear();
        for (int i = 0; i < getChildren().size; i++) if (getChildren().get(i) instanceof UiAvatar) avatars.add((UiAvatar)getChildren().get(i));
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void syncState() {
        int found = 0; boolean changed = false;
        for (int i = 0; i < getChildren().size; i++) if (getChildren().get(i) instanceof UiAvatar) {
            if (found >= avatars.size() || avatars.get(found) != getChildren().get(i)) { changed = true; break; }
            found++;
        }
        if (changed || found != avatars.size()) { rebuildAvatarOrder(); changed = true; }
        changed |= visibility.length != avatars.size();
        if (changed) visibility = new boolean[avatars.size()];
        for (int i = 0; i < avatars.size(); i++) {
            boolean visible = avatars.get(i).isVisible();
            if (visibility[i] != visible) { visibility[i] = visible; changed = true; }
        }
        long generation = ui.fonts().generation();
        if (fontGeneration != generation) { fontGeneration = generation; changed = true; }
        if (changed) invalidateHierarchy();
    }
    private void measure() {
        syncState(); if (!measureDirty) return;
        shown.clear(); int visibleCount = 0;
        for (int i = 0; i < avatars.size(); i++) if (avatars.get(i).isVisible()) {
            if (shown.size() < maximumVisible) shown.add(avatars.get(i)); visibleCount++;
        }
        overflowCount = Math.max(0, visibleCount - shown.size());
        if (overflowCount > 0) {
            String text = "+" + overflowCount;
            if (!text.equals(overflow.getText())) overflow.setText(text);
            counterWidth = Math.max(avatarSize, overflow.getPrefWidth());
        } else counterWidth = 0;
        overflow.setVisible(overflowCount > 0);
        float step = avatarSize - overlap;
        prefWidth = shown.isEmpty() ? 0 : overflowCount > 0 ? shown.size() * step + counterWidth : (shown.size() - 1) * step + avatarSize;
        prefHeight = shown.isEmpty() ? 0 : Math.max(avatarSize, overflowCount > 0 ? 13 * ui.fonts().getScaleMultiplier() + 18 : 0);
        measureDirty = false; measurementCount++;
    }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override public void act(float delta) { syncState(); super.act(delta); }
    @Override public void validate() { syncState(); super.validate(); }
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { return getPrefWidth(); }
    @Override public float getMinHeight() { return getPrefHeight(); }
    @Override public void layout() {
        measure(); layoutCount++; float step = avatarSize - overlap;
        for (int i = 0; i < shown.size(); i++) {
            UiAvatar avatar = shown.get(i); avatar.setBounds(i * step, Math.max(0, (getHeight() - avatarSize) * .5f), avatarSize, avatarSize); avatar.validate();
        }
        if (overflowCount > 0) {
            overflow.setBounds(shown.size() * step, 0, counterWidth, Math.max(0, getHeight())); overflow.validate();
        }
    }
    @Override protected void drawChildren(Batch batch, float parentAlpha) {
        float alpha = parentAlpha * getColor().a;
        for (int i = 0; i < shown.size(); i++) shown.get(i).draw(batch, alpha);
        if (overflowCount > 0 && overflow.isVisible() && overflow.getParent() == this) overflow.draw(batch, alpha);
    }
    @Override public Actor hit(float x, float y, boolean touchable) {
        if (!isVisible() || touchable && getTouchable() == Touchable.disabled) return null;
        validate();
        if (overflowCount > 0 && overflow.getParent() == this) {
            overflow.parentToLocalCoordinates(hitPoint.set(x, y)); Actor found = overflow.hit(hitPoint.x, hitPoint.y, touchable); if (found != null) return found;
        }
        for (int i = shown.size() - 1; i >= 0; i--) {
            UiAvatar avatar = shown.get(i); avatar.parentToLocalCoordinates(hitPoint.set(x, y));
            Actor found = avatar.hit(hitPoint.x, hitPoint.y, touchable); if (found != null) return found;
        }
        return null;
    }
}
