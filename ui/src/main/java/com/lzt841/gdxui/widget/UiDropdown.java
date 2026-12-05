package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiStage;

/**
 * A standard {@link UiButton} that opens the shared action menu below its surface.
 * Enter/Space toggle it, Down opens with keyboard focus, and the menu handles
 * arrow navigation, Home/End, Escape, disabled actions and focus restoration.
 * Items are actions rather than the selected value of a {@link UiSelect}.
 */
public class UiDropdown extends UiButton {
    private UiOverlays.MenuItem[] items = new UiOverlays.MenuItem[0];
    private UiOverlays.ContextMenu menu;
    private final Vector2 anchor = new Vector2();
    private float anchorX, anchorY, stageWidth, stageHeight;

    public UiDropdown(UiContext ui, String text, UiOverlays.MenuItem... items) {
        super(ui, text);
        trailingIcon(UiIcon.CHEVRON_DOWN);
        items(items);
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled()) return false;
                if (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP) {
                    openMenu(true);
                    if (keycode == Input.Keys.UP && isOpen()) {
                        InputEvent end = new InputEvent();
                        end.setType(InputEvent.Type.keyDown);
                        end.setKeyCode(Input.Keys.END);
                        menu.fire(end);
                    }
                    return true;
                }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }

    /** Replaces the actions and closes any previous menu. Null items are rejected. */
    public UiDropdown items(UiOverlays.MenuItem... values) {
        if (values == null) throw new IllegalArgumentException("Dropdown items are required");
        for (UiOverlays.MenuItem value : values)
            if (value == null) throw new IllegalArgumentException("Dropdown items cannot be null");
        close();
        items = values.clone();
        return this;
    }

    /** Returns a copy of the item array; toggle item state is retained between openings. */
    public UiOverlays.MenuItem[] getItems() { return items.clone(); }
    public boolean isOpen() { return menu != null && menu.getStage() != null; }
    public void open() { openMenu(false); }

    protected void openMenu(boolean keyboardOpened) {
        if (isDisabled() || !isOwnerVisible() || items.length == 0 || isOpen()
            || getStage() == null || getStage() != ui.stage()) return;
        Stage stage = getStage();
        // Dismissing an old menu restores its owner. Do this before focusing
        // this button so a replacement menu records the correct return target.
        while (ui.overlays().contextMenuCount() > 0) ui.overlays().dismissTop();
        // The shared overlay records its source to restore focus on dismissal.
        if (!stage.setKeyboardFocus(this)) return;
        localToStageCoordinates(anchor.set(0, -5));
        anchorX = anchor.x; anchorY = anchor.y;
        stageWidth = stage.getWidth(); stageHeight = stage.getHeight();
        menu = ui.overlays().contextMenu(anchor.x, anchor.y, keyboardOpened, items);
        selected(true);
        ui.requestRendering();
    }

    public void close() {
        if (menu != null) { menu.close(); menu = null; }
        selected(false);
        if (getStage() != null && getStage().getKeyboardFocus() == this && (isDisabled() || !isOwnerVisible()))
            getStage().setKeyboardFocus(null);
    }

    private boolean isOwnerVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent())
            if (!actor.isVisible()) return false;
        return true;
    }

    @Override protected void activated() {
        if (isOpen()) close();
        else openMenu(getStage() instanceof UiStage && ((UiStage)getStage()).isKeyboardNavigation());
    }
    @Override protected void interactionCancelled() { close(); }
    @Override public boolean remove() { close(); return super.remove(); }

    @Override public void act(float delta) {
        super.act(delta);
        if (menu == null) return;
        if (!isOpen()) { menu = null; selected(false); return; }
        Stage stage = getStage();
        localToStageCoordinates(anchor.set(0, -5));
        // Moving/scrolling/removing the owner must not leave a detached menu
        // blocking input at its old position. It can be reopened at the new one.
        if (stage == null || menu.getStage() != stage || isDisabled() || !isOwnerVisible()
            || Math.abs(anchor.x - anchorX) > .5f || Math.abs(anchor.y - anchorY) > .5f
            || stage.getWidth() != stageWidth || stage.getHeight() != stageHeight) close();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        selected(isOpen());
        super.draw(batch, parentAlpha);
    }
    @Override public UiDropdown icon(UiIcon icon) { super.icon(icon); return this; }
    @Override public UiDropdown variant(Variant variant) { super.variant(variant); return this; }
    @Override public UiDropdown localize(String key) { super.localize(key); return this; }
    @Override public UiDropdown onClick(Runnable callback) { super.onClick(callback); return this; }
}
