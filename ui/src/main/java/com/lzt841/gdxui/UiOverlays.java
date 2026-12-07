package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiSeparator;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.text.UiLineBreaker;
import java.util.function.Consumer;

/** Managed dialogs, focus traps, transient notifications and delayed tooltips. */
public final class UiOverlays {
    public enum Tone { INFO, SUCCESS, WARNING, ERROR }

    private final UiContext ui;
    private final Array<Dialog> dialogs = new Array<Dialog>();
    private final Array<Toast> toasts = new Array<Toast>();
    private final Array<ContextMenu> menus = new Array<ContextMenu>();
    private Tooltip tooltip;

    UiOverlays(UiContext ui) { this.ui = ui; }

    public Dialog confirm(String title, String message, String action, Runnable callback) {
        return dialog(title, message, null, action, callback);
    }

    /** Opens a modal. Content may be any Scene2D actor; the primary action runs after closing. */
    public Dialog dialog(String title, String message, Actor content, String action, final Runnable callback) {
        hideTooltip();
        while (menus.size > 0) menus.peek().close();
        final Dialog dialog = new Dialog(title, message, content, action, callback);
        dialogs.add(dialog);
        ui.stage().addActor(dialog);
        ui.stage().setFocusRoot(dialog);
        ui.stage().setKeyboardFocus(dialog.primary);
        resize();
        if (!ui.isReducedMotion()) {
            dialog.getColor().a = 0;
            dialog.addAction(Actions.fadeIn(0.15f));
        }
        return dialog;
    }

    /** Shows a keyboard-operable context menu at stage-space pointer coordinates. */
    public ContextMenu contextMenu(float stageX, float stageY, MenuItem... items) {
        return contextMenu(stageX, stageY, false, items);
    }

    /** Opens a context menu with its first enabled row focused for keyboard invocation. */
    public ContextMenu contextMenu(float stageX, float stageY, boolean keyboardOpened, MenuItem... items) {
        if (items == null || items.length == 0) throw new IllegalArgumentException("A context menu needs at least one item");
        hideTooltip();
        while (menus.size > 0) menus.peek().close();
        ContextMenu menu = new ContextMenu(stageX, stageY, keyboardOpened, items);
        menus.add(menu);
        ui.stage().addActor(menu);
        ui.stage().setFocusRoot(menu);
        if (keyboardOpened && menu.firstItem != null) {
            for (int i = 0; i < menu.itemRows.size; i++) {
                if (menu.itemRows.get(i) == menu.firstItem) { menu.keyboardIndex = i; break; }
            }
            ui.stage().setKeyboardFocus(menu.firstItem);
        }
        else ui.stage().setKeyboardFocus(menu);
        return menu;
    }

    /** True while a transient menu opened from an actor remains active. */
    public boolean hasContextMenuFrom(Actor owner) {
        if (owner == null) return false;
        for (ContextMenu menu : menus) {
            Actor source = menu.previousFocus;
            if (source == owner || source != null && source.isDescendantOf(owner)) return true;
        }
        return false;
    }

    public void toast(String message) { toast(message, Tone.SUCCESS); }
    public void toast(String message, Tone tone) {
        final Toast toast = new Toast(message, tone);
        toasts.add(toast);
        ui.stage().addActor(toast);
        // Keep an active dialog above notifications so pointer focus cannot leak.
        if (dialogs.size > 0) dialogs.peek().toFront();
        if (menus.size > 0) menus.peek().toFront();
        if (toasts.size > 4) removeToast(toasts.first());
        resize();
        if (!ui.isReducedMotion()) {
            toast.getColor().a = 0;
            toast.addAction(Actions.fadeIn(0.15f));
        }
        toast.addAction(Actions.sequence(Actions.delay(4.5f), Actions.fadeOut(ui.isReducedMotion() ? 0 : 0.2f),
            Actions.run(new Runnable() { @Override public void run() { removeToast(toast); } })));
    }

    private void removeToast(Toast toast) {
        toasts.removeValue(toast, true);
        toast.remove();
        resize();
    }

    public boolean dismissTop() {
        if (menus.size > 0) { menus.peek().close(); return true; }
        if (dialogs.size == 0) return false;
        dialogs.peek().close();
        return true;
    }

    public int dialogCount() { return dialogs.size; }
    public int toastCount() { return toasts.size; }
    public int contextMenuCount() { return menus.size; }

    public void resize() {
        float width = ui.stage().getWidth(), height = ui.stage().getHeight();
        Rectangle visible = ui.stage().getVisibleBounds();
        for (Dialog dialog : dialogs) { dialog.setBounds(0, 0, width, height); dialog.invalidate(); }
        for (ContextMenu menu : menus) menu.reposition();
        float y = visible.y + 24;
        for (int i = toasts.size - 1; i >= 0; i--) {
            Toast toast = toasts.get(i);
            float w = Math.max(1, Math.min(visible.width - 32, Math.max(280, Math.min(460, ui.fonts().width(toast.message, 13) + 80))));
            toast.setWidth(w);
            float h = toast.getPrefHeight();
            toast.setBounds(Math.max(visible.x + 8, visible.x + visible.width - w - 16), y, w, h);
            y += h + 10;
        }
        hideTooltip();
    }

    /** Attach a tooltip once; it follows the current theme and disappears on press/exit. */
    public void tooltip(final Actor actor, final String text) {
        actor.addListener(new InputListener() {
            private Action pending;
            private void cancelPending() {
                if (pending != null) { actor.removeAction(pending); pending = null; }
                hideTooltip();
            }
            @Override public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer != -1) return;
                cancelPending();
                pending = Actions.sequence(Actions.delay(0.65f), Actions.run(new Runnable() {
                    @Override public void run() {
                        if (actor.getStage() == null) return;
                        hideTooltip();
                        tooltip = new Tooltip(text);
                        Vector2 point = actor.localToStageCoordinates(new Vector2(actor.getWidth() / 2, -8));
                        float width = tooltip.getPrefWidth();
                        float height = tooltip.getPrefHeight();
                        Rectangle visible = ui.stage().getVisibleBounds();
                        tooltip.setBounds(Math.max(visible.x + 8, Math.min(visible.x + visible.width - width - 8, point.x - width / 2)),
                            Math.max(visible.y + 8, Math.min(visible.y + visible.height - height - 8, point.y - height)), width, height);
                        ui.stage().addActor(tooltip);
                    }
                }));
                actor.addAction(pending);
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1) cancelPending();
            }
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                cancelPending();
                return false;
            }
        });
    }

    private void hideTooltip() { if (tooltip != null) { tooltip.remove(); tooltip = null; } }

    private String fit(String value, float size, float width, boolean mono) {
        if (value == null || width <= 0) return "";
        if ((mono ? ui.fonts().monoWidth(value, size) : ui.fonts().mediumWidth(value, size)) <= width) return value;
        if ((mono ? ui.fonts().monoWidth("...", size) : ui.fonts().mediumWidth("...", size)) > width) return "";
        int end = value.length();
        while (end > 0) {
            end = UiTextBoundary.previous(value, end);
            String candidate = value.substring(0, end) + "...";
            if ((mono ? ui.fonts().monoWidth(candidate, size) : ui.fonts().mediumWidth(candidate, size)) <= width) return candidate;
        }
        return "...";
    }

    /** One context-menu row. Items may be actions or checkable toggles. */
    public static final class MenuItem {
        final String label;
        UiIcon icon;
        String shortcut;
        Runnable action;
        Consumer<Boolean> toggle;
        boolean checked, disabled, separator;
        private MenuItem(String label) { this.label = label; }
        public static MenuItem action(String label, Runnable action) { MenuItem item = new MenuItem(label); item.action = action; return item; }
        public static MenuItem separator() { MenuItem item = new MenuItem(""); item.separator = true; return item; }
        public static MenuItem toggle(String label, boolean checked, Consumer<Boolean> callback) {
            MenuItem item = new MenuItem(label); item.checked = checked; item.toggle = callback; return item;
        }
        public MenuItem icon(UiIcon icon) { this.icon = icon; return this; }
        public MenuItem shortcut(String shortcut) { this.shortcut = shortcut; return this; }
        public MenuItem disabled(boolean disabled) { this.disabled = disabled; return this; }
    }

    public final class ContextMenu extends WidgetGroup implements UiKeyboardCapture, UiBackHandler {
        @Override public boolean onBack() {
            if (closed || getStage() != ui.stage()) return false;
            close();
            return true;
        }

        private final Actor previousFocus;
        private final Actor previousFocusRoot;
        private final com.badlogic.gdx.scenes.scene2d.EventListener outside;
        private final float pointerX, pointerY;
        private float width, height;
        private final Table rows;
        private final UiScrollPane pane;
        private UiControl firstItem;
        private final Array<MenuRow> itemRows = new Array<MenuRow>();
        private int keyboardIndex = -1;
        private boolean closed;

        ContextMenu(float stageX, float stageY, boolean keyboardOpened, MenuItem... items) {
            pointerX = stageX;
            pointerY = stageY;
            previousFocus = ui.stage().getKeyboardFocus();
            previousFocusRoot = ui.stage().getFocusRoot();
            setName("gdxui-context-menu");
            setTransform(false);
            setTouchable(Touchable.childrenOnly);
            rows = new Table();
            rows.top().left();
            for (MenuItem item : items) {
                if (item == null) continue;
                if (item.separator) {
                    rows.add(new UiSeparator(ui)).growX().pad(5, 9, 5, 9);
                    rows.row();
                } else {
                    MenuRow row = new MenuRow(this, item);
                    itemRows.add(row);
                    if (firstItem == null && !item.disabled) firstItem = row;
                    rows.add(row).growX().minWidth(0);
                    rows.row();
                }
            }
            pane = new UiScrollPane(ui, rows);
            pane.setScrollingDisabled(true, false);
            addActor(pane);
            reposition();
            outside = new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (!event.getTarget().isDescendantOf(ContextMenu.this)) {
                        close();
                        event.stop();
                        return true;
                    }
                    return false;
                }
            };
            ui.stage().getRoot().addCaptureListener(outside);
            addListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.ESCAPE) { close(); return true; }
                    if (keycode == Input.Keys.UP || keycode == Input.Keys.DOWN || keycode == Input.Keys.TAB) {
                        moveKeyboardIndex(keycode == Input.Keys.UP || keycode == Input.Keys.TAB
                            && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)) ? -1 : 1);
                        return true;
                    }
                    if (keycode == Input.Keys.HOME || keycode == Input.Keys.END) {
                        keyboardIndex = keycode == Input.Keys.HOME ? -1 : 0;
                        moveKeyboardIndex(keycode == Input.Keys.HOME ? 1 : -1);
                        return true;
                    }
                    if ((keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE) && keyboardIndex >= 0) {
                        itemRows.get(keyboardIndex).invoke();
                        return true;
                    }
                    return false;
                }
            });
            if (!ui.isReducedMotion()) { getColor().a = 0; addAction(Actions.fadeIn(.10f)); }
        }

        private void moveKeyboardIndex(int direction) {
            if (itemRows.size == 0) return;
            int index = keyboardIndex < 0 && direction < 0 ? 0 : keyboardIndex;
            for (int i = 0; i < itemRows.size; i++) {
                index = (index + direction + itemRows.size) % itemRows.size;
                if (!itemRows.get(index).isDisabled()) {
                    keyboardIndex = index;
                    MenuRow row = itemRows.get(index);
                    ui.stage().setKeyboardFocus(row);
                    validate(); pane.validate();
                    pane.scrollTo(row.getX(), row.getY(), row.getWidth(), row.getHeight(), false, false);
                    pane.updateVisualScroll();
                    ui.requestRendering();
                    return;
                }
            }
        }

        private boolean isKeyboardActive(MenuRow row) {
            return keyboardIndex == itemRows.indexOf(row, true)
                && (ui.stage().getKeyboardFocus() == row || ui.stage().getKeyboardFocus() == this);
        }

        @Override public boolean capturesTab(boolean shiftDown) { return true; }

        private void reposition() {
            Rectangle visible = ui.stage().getVisibleBounds();
            float neededWidth = 196;
            for (MenuRow row : itemRows) {
                float needed = ui.fonts().mediumWidth(row.item.label, 12) + 74;
                if (row.item.shortcut != null) needed += ui.fonts().monoWidth(row.item.shortcut, 10) + 24;
                neededWidth = Math.max(neededWidth, needed);
            }
            width = Math.max(1, Math.min(neededWidth, visible.width - 16));
            height = Math.max(1, Math.min(14 + rows.getPrefHeight(), visible.height - 16));
            float x = Math.max(visible.x + 8, Math.min(pointerX, visible.x + visible.width - width - 8));
            float y = Math.max(visible.y + 8, Math.min(pointerY - height, visible.y + visible.height - height - 8));
            setBounds(x, y, width, height);
            pane.setBounds(7, 7, Math.max(1, width - 14), Math.max(1, height - 14));
        }

        @Override public void layout() { reposition(); }

        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = parentAlpha * getColor().a;
            ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 9, alpha * .15f);
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 9, ui.theme().surface, alpha);
            ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 9, 1, ui.theme().border, alpha);
            super.draw(batch, parentAlpha);
        }

        public void close() {
            if (closed) return;
            closed = true;
            ui.stage().getRoot().removeCaptureListener(outside);
            menus.removeValue(this, true);
            remove();
            Actor root = previousFocusRoot != null && previousFocusRoot.getStage() == ui.stage()
                ? previousFocusRoot : dialogs.size == 0 ? null : dialogs.peek();
            ui.stage().setFocusRoot(root);
            if (previousFocus != null && previousFocus.getStage() == ui.stage()
                && (root == null || previousFocus.isDescendantOf(root))) ui.stage().setKeyboardFocus(previousFocus);
            else ui.stage().setKeyboardFocus(root);
            ui.requestRendering();
        }
    }

    private final class MenuRow extends UiControl {
        private final ContextMenu owner;
        private final MenuItem item;
        MenuRow(ContextMenu owner, final MenuItem item) {
            super(UiOverlays.this.ui);
            this.owner = owner;
            this.item = item;
            accessibleName(item.label);
            setDisabled(item.disabled);
            onClick(this::invoke);
        }
        void invoke() {
            if (isDisabled()) return;
            if (item.toggle != null) {
                item.checked = !item.checked;
                item.toggle.accept(item.checked);
            }
            owner.close();
            if (item.action != null) item.action.run();
        }
        @Override public float getPrefHeight() { return Math.max(44, 12 * ui.fonts().getScaleMultiplier() * 1.45f + 16); }
        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = parentAlpha * getColor().a * (isDisabled() ? .48f : 1);
            // Pointer-opened menus deliberately start with no active row. Once
            // keyboard navigation chooses a row, keep that selection visible
            // even when the stage's global Tab-navigation flag is still false.
            boolean keyboardFocused = owner.isKeyboardActive(this);
            if (isHovered() || isPressed() || keyboardFocused)
                ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 5, ui.theme().hover, alpha);
            if (item.icon != null) ui.renderer().icon(batch, item.icon, getX() + 10, getY() + (getHeight() - 16) * .5f, 16, ui.theme().muted, alpha);
            else if (item.toggle != null && item.checked) ui.renderer().icon(batch, UiIcon.CHECK, getX() + 10, getY() + (getHeight() - 16) * .5f, 16, ui.theme().accent, alpha);
            String shortcut = item.shortcut == null ? "" : fit(item.shortcut, 10, Math.max(0, (getWidth() - 60) * .4f), true);
            float shortcutWidth = ui.fonts().monoWidth(shortcut, 10);
            String label = fit(item.label, 12, Math.max(0, getWidth() - 47 - (shortcutWidth > 0 ? shortcutWidth + 14 : 0)), false);
            ui.fonts().drawMedium(batch, label, getX() + 36,
                ui.fonts().centeredMediumBaseline(getY(), getHeight(), 12), 12, ui.theme().text, alpha);
            if (item.shortcut != null) {
                ui.fonts().drawMono(batch, shortcut, getX() + getWidth() - shortcutWidth - 11,
                    ui.fonts().centeredMonoBaseline(getY(), getHeight(), 10), 10, ui.theme().subtle, alpha);
            }
            drawFocus(batch, alpha, 5);
        }
    }

    public final class Dialog extends WidgetGroup implements UiBackHandler {
        @Override public boolean onBack() {
            if (closed || getStage() != ui.stage()) return false;
            close();
            return true;
        }

        private final Table card;
        private final UiLabel titleLabel;
        private final UiButton primary;
        private final UiScrollPane contentScroll;
        private final Cell<UiScrollPane> contentCell;
        private final UiLabel messageLabel;
        private final Table footer;
        private final Table header;
        private final Actor previousFocus;
        private float titleSize = -1;
        private boolean closed;

        Dialog(String title, String message, Actor content, String action, final Runnable callback) {
            previousFocus = ui.stage().getKeyboardFocus();
            setName("ui-dialog");
            setTouchable(Touchable.enabled);
            card = new Table() {
                @Override public void draw(Batch batch, float parentAlpha) {
                    float alpha = parentAlpha * getColor().a;
                    ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 14, alpha * 0.22f);
                    ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 14, ui.theme().surface, alpha);
                    ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 14, 1, ui.theme().border, alpha);
                    super.draw(batch, parentAlpha);
                }
            };
            card.pad(28);
            card.defaults().minWidth(0);
            UiButton close = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CLOSE);
            close.onClick(new Runnable() { @Override public void run() { close(); } });
            titleLabel = new UiLabel(ui, title, 20).medium().wrap(true);
            header = new Table();
            header.add(titleLabel).growX().minWidth(0).left().padRight(10);
            header.add(close).size(28).top();
            card.add(header).colspan(2).growX().minWidth(0);
            card.row();
            messageLabel = message != null && !message.isEmpty()
                ? new UiLabel(ui, message, 13).color(ui.theme().muted).wrap(true) : null;
            if (messageLabel != null) {
                card.add(messageLabel).colspan(2).left().growX().minWidth(0).padTop(14).padBottom(20);
                card.row();
            }
            if (content != null) {
                contentScroll = new UiScrollPane(ui, content);
                contentScroll.setName("dialog-content-scroll");
                contentScroll.setScrollingDisabled(true, false);
                contentScroll.setSmoothScrolling(true);
                contentScroll.setFadeScrollBars(false);
                contentCell = card.add(contentScroll).colspan(2).growX().minWidth(0).padBottom(24);
                card.row();
            } else {
                contentScroll = null;
                contentCell = null;
            }
            footer = new Table();
            footer.defaults().minWidth(0);
            footer.add().growX();
            UiButton cancel = new UiButton(ui, ui.tr("action.cancel"), UiButton.Variant.SECONDARY).localize("action.cancel");
            cancel.onClick(new Runnable() { @Override public void run() { close(); } });
            footer.add(cancel).padRight(10);
            primary = new UiButton(ui, action == null ? ui.tr("action.continue") : action, UiButton.Variant.PRIMARY);
            if (action == null) primary.localize("action.continue");
            primary.onClick(new Runnable() { @Override public void run() { close(); if (callback != null) callback.run(); } });
            footer.add(primary);
            card.add(footer).colspan(2).growX().minWidth(0);
            addActor(card);
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    // This actor is a full-screen backdrop. Do not take touch
                    // focus for controls inside the card: only an actual
                    // backdrop press can dismiss the dialog. This also keeps
                    // a transient context menu opened by a field from being
                    // interpreted as a dialog-background gesture.
                    return button == Input.Buttons.LEFT && event.getTarget() == Dialog.this;
                }
                @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() == Dialog.this && !event.isTouchFocusCancel()) close();
                }
            });
        }

        @Override public void layout() {
            Rectangle visible = ui.stage().getVisibleBounds();
            float width = Math.max(0, Math.min(500, visible.width - 32));
            float maxHeight = Math.max(0, visible.height - 32);
            float nextTitleSize = width < 380 ? 16 : 20;
            if (titleSize != nextTitleSize) {
                titleSize = nextTitleSize;
                titleLabel.size(titleSize);
            }
            float padding = width < 380 ? 18 : 28;
            card.pad(padding);
            float innerWidth = Math.max(0, width - padding * 2);
            titleLabel.setWidth(Math.max(1, innerWidth - 38));
            header.invalidate();
            float fixedHeight = padding * 2 + Math.max(28, titleLabel.getPrefHeight()) + footer.getPrefHeight();
            if (messageLabel != null) {
                messageLabel.setWidth(innerWidth);
                messageLabel.invalidateHierarchy();
                fixedHeight += messageLabel.getPrefHeight() + 34;
            }
            if (contentScroll != null) {
                Actor content = contentScroll.getActor();
                if (content != null) {
                    content.setWidth(innerWidth);
                    if (content instanceof com.badlogic.gdx.scenes.scene2d.utils.Layout) {
                        com.badlogic.gdx.scenes.scene2d.utils.Layout layout = (com.badlogic.gdx.scenes.scene2d.utils.Layout)content;
                        layout.invalidateHierarchy();
                        layout.validate();
                    }
                }
                float preferredContentHeight = contentScroll.getPrefHeight();
                float availableContentHeight = Math.max(0, maxHeight - fixedHeight - 24);
                float bodyHeight = Math.min(preferredContentHeight, availableContentHeight);
                contentCell.height(bodyHeight);
            }
            card.setWidth(width);
            card.invalidateHierarchy();
            float height = Math.min(maxHeight, card.getPrefHeight());
            card.setBounds(visible.x + (visible.width - width) / 2 - getX(),
                visible.y + (visible.height - height) / 2 - getY(), width, height);
            card.validate();
        }

        @Override public void draw(Batch batch, float parentAlpha) {
            ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().overlay, parentAlpha * getColor().a);
            super.draw(batch, parentAlpha);
        }

        public void close() {
            if (closed) return;
            closed = true;
            // Menus are stage siblings but remain owned by the dialog that
            // supplied their focus root. Remove them before that owner leaves.
            for (int i = menus.size - 1; i >= 0; i--) {
                ContextMenu menu = menus.get(i);
                if (menu.previousFocusRoot == this || menu.previousFocus != null && menu.previousFocus.isDescendantOf(this)) menu.close();
            }
            dialogs.removeValue(this, true);
            remove();
            Actor root = menus.size > 0 ? menus.peek() : dialogs.size == 0 ? null : dialogs.peek();
            ui.stage().setFocusRoot(root);
            Actor current = ui.stage().getKeyboardFocus();
            if (current != null && current.getStage() == ui.stage() && (root == null || current.isDescendantOf(root))) {
                // Closing a lower dialog must preserve focus in its live child.
            } else if (previousFocus != null && previousFocus.getStage() == ui.stage()
                && (root == null || previousFocus.isDescendantOf(root))) ui.stage().setKeyboardFocus(previousFocus);
            else ui.stage().setKeyboardFocus(root);
            ui.requestRendering();
        }
    }

    private final class Toast extends UiControl {
        private final String message;
        private final Tone tone;
        private String[] lines;
        private float linesWidth = -1;
        private long linesGeneration = -1;
        Toast(String message, Tone tone) {
            super(UiOverlays.this.ui);
            this.message = message;
            this.tone = tone;
            setFocusable(false);
        }
        private String[] lines() {
            float width = Math.max(1, getWidth() - 82);
            if (lines == null || linesWidth != width || linesGeneration != ui.fonts().generation()) {
                lines = UiLineBreaker.wrap(ui, message, 13, width, false);
                linesWidth = width; linesGeneration = ui.fonts().generation();
            }
            return lines;
        }
        @Override public float getPrefHeight() { return Math.max(52, lines().length * 13 * ui.fonts().getScaleMultiplier() * 1.45f + 24); }
        @Override protected void activated() { removeToast(this); }
        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = parentAlpha * getColor().a;
            ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 10, alpha * .15f);
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 10, ui.theme().surface, alpha);
            ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 10, 1, ui.theme().border, alpha);
            com.badlogic.gdx.graphics.Color color = tone == Tone.SUCCESS ? ui.theme().success
                : tone == Tone.ERROR ? ui.theme().danger : tone == Tone.WARNING ? ui.theme().warning : ui.theme().accent;
            ui.renderer().icon(batch, tone == Tone.SUCCESS ? UiIcon.CHECK : UiIcon.INFO,
                getX() + 16, getY() + (getHeight() - 18) * .5f, 18, color, alpha);
            float lineHeight = 13 * ui.fonts().getScaleMultiplier() * 1.45f;
            float y = getY() + (getHeight() + lines().length * lineHeight) * .5f - lineHeight;
            for (String line : lines()) {
                ui.fonts().draw(batch, line, getX() + 45, ui.fonts().centeredBaseline(y, lineHeight, 13), 13, ui.theme().text, alpha);
                y -= lineHeight;
            }
            ui.renderer().icon(batch, UiIcon.CLOSE, getX() + getWidth() - 28, getY() + (getHeight() - 12) * .5f, 12, ui.theme().muted, alpha);
        }
    }

    private final class Tooltip extends Actor {
        private final String text;
        private final String[] lines;
        Tooltip(String text) {
            this.text = text == null ? "" : text;
            lines = UiLineBreaker.wrap(ui, this.text, 11, Math.max(1, getPrefWidth() - 20), true);
            setTouchable(Touchable.disabled);
        }
        float getPrefWidth() { return Math.max(1, Math.min(ui.stage().getWidth() - 16, ui.fonts().mediumWidth(text, 11) + 20)); }
        float getPrefHeight() { return lines.length * 11 * ui.fonts().getScaleMultiplier() * 1.45f + 14; }
        @Override public void draw(Batch batch, float parentAlpha) {
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 6, ui.theme().text, parentAlpha);
            float lineHeight = 11 * ui.fonts().getScaleMultiplier() * 1.45f;
            float y = getY() + getHeight() - 7 - lineHeight;
            for (String line : lines) {
                ui.fonts().drawMedium(batch, line, getX() + 10,
                    ui.fonts().centeredMediumBaseline(y, lineHeight, 11), 11, ui.theme().surface, parentAlpha);
                y -= lineHeight;
            }
        }
    }
}
