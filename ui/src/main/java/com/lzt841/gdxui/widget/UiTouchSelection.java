package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTextHandleStyle;

/** Shared touch editing chrome, drawn outside editor/scroll-pane clips without moving keyboard focus. */
final class UiTouchSelection {
    static final int START = UiTextHandleStyle.START, END = UiTextHandleStyle.END, INSERTION = UiTextHandleStyle.INSERTION;
    static final float DIAMETER = UiTextHandleStyle.DIAMETER, HIT_RADIUS = UiTextHandleStyle.HIT_RADIUS;
    interface Host {
        boolean enabled();
        boolean hasSelection();
        int start();
        int end();
        int caret();
        boolean endpointVisible(int index);
        void marker(int index, Rectangle out);
        void selectionAnchor(Rectangle out);
        boolean beginHandle(int handle, float x, float y, int pointer);
        void dragHandle(float x, float y);
        void endHandle(boolean cancelled);
        Action[] actions();
        boolean canMagnify();
        void drawMagnifier(Batch batch, float x, float y, float width, float height, float zoom, float alpha);
    }
    static final class Action {
        final String key;
        final Runnable run;
        Action(String key, Runnable run) { this.key = key; this.run = run; }
    }

    private final UiContext ui;
    private final UiControl owner;
    private final Host host;
    private final Rectangle marker = new Rectangle(), otherMarker = new Rectangle();
    private final Vector2 point = new Vector2(), upper = new Vector2();
    private Layer layer;
    private Table toolbar;
    private boolean insertionVisible, magnifierVisible;
    private int activeHandle, overlayPointer = -1;
    private float pressAmount, toolbarAmount;
    private float toolbarFontScale = -1;
    private float toolbarViewportWidth = -1;
    private String toolbarLanguage;

    UiTouchSelection(UiContext ui, UiControl owner, Host host) {
        this.ui = ui; this.owner = owner; this.host = host;
    }

    boolean isToolbarVisible() { return toolbar != null && usable(); }
    boolean isInsertionVisible() { return insertionVisible; }
    int activeHandle() { return activeHandle; }

    void showInsertion() { insertionVisible = true; syncLayer(); ui.requestRendering(); }
    void begin(int handle) {
        hideToolbar(); activeHandle = handle;
        magnifierVisible = host.canMagnify();
        insertionVisible = handle == INSERTION;
        syncLayer(); ui.requestRendering();
    }
    void movingHandle(int side) { activeHandle = side; ui.requestRendering(); }
    void finish(boolean cancelled, boolean showMenu) {
        boolean insertionDrag = activeHandle == INSERTION;
        activeHandle = 0; overlayPointer = -1; magnifierVisible = false;
        if (!host.hasSelection() && (showMenu || insertionDrag)) insertionVisible = !cancelled;
        if (!cancelled && showMenu) showToolbar();
        ui.requestRendering();
    }
    void hideToolbar() {
        boolean changed = toolbar != null || toolbarAmount != 0;
        if (toolbar != null) { toolbar.remove(); toolbar = null; }
        toolbarAmount = 0;
        if (changed) ui.requestRendering();
    }
    void hideInsertion() {
        if (insertionVisible) ui.requestRendering();
        insertionVisible = false; hideToolbar();
    }
    void cancel() {
        hideToolbar(); insertionVisible = magnifierVisible = false; activeHandle = 0; overlayPointer = -1;
        if (layer != null) {
            if (layer.getStage() != null) layer.getStage().getRoot().removeCaptureListener(layer.outside);
            layer.remove(); layer = null;
        }
    }

    void update(float delta) {
        if (!usable()) { cancel(); return; }
        syncLayer();
        pressAmount = UiMotion.approach(pressAmount, activeHandle == 0 ? 0 : 1, delta, UiMotion.QUICK, ui.isReducedMotion());
        toolbarAmount = UiMotion.approach(toolbarAmount, toolbar == null ? 0 : 1, delta, UiMotion.QUICK, ui.isReducedMotion());
        if (toolbar != null && (toolbarFontScale != ui.fonts().getScaleMultiplier()
            || toolbarViewportWidth != visibleBounds().width
            || !ui.localization().getLocale().toLanguageTag().equals(toolbarLanguage))) showToolbar();
        if (activeHandle != 0 || pressAmount != 0 || toolbar != null && toolbarAmount < 1) ui.requestRendering();
    }

    private boolean usable() {
        if (owner.getStage() == null || !owner.isFocused() || owner.isDisabled() || !host.enabled()) return false;
        for (Actor actor = owner; actor != null; actor = actor.getParent())
            if (!actor.isVisible() || actor.getTouchable() == Touchable.disabled) return false;
        return true;
    }
    private void syncLayer() {
        if (!usable()) return;
        if (layer == null || layer.getStage() != owner.getStage()) {
            cancelLayer(); layer = new Layer(); owner.getStage().addActor(layer);
            owner.getStage().getRoot().addCaptureListener(layer.outside);
        }
        layer.setBounds(0, 0, owner.getStage().getWidth(), owner.getStage().getHeight());
        layer.toFront();
    }
    private void cancelLayer() {
        if (layer != null) {
            if (layer.getStage() != null) layer.getStage().getRoot().removeCaptureListener(layer.outside);
            layer.remove();
        }
        toolbar = null;
    }

    void showToolbar() {
        if (!usable()) return;
        syncLayer(); hideToolbar();
        final Action[] actions = host.actions();
        if (actions.length == 0) return;
        toolbar = new Table() {
            @Override public void draw(Batch batch, float parentAlpha) {
                float alpha = parentAlpha * getColor().a;
                ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 10, alpha);
                ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 10, ui.theme().surface, alpha);
                ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), 10, 1, ui.theme().border, alpha);
                super.draw(batch, parentAlpha);
            }
        };
        toolbar.setName("touch-selection-toolbar"); toolbar.pad(4);
        float maxWidth = Math.max(1, visibleBounds().width - 16), totalWidth = 8;
        UiButton[] buttons = new UiButton[actions.length];
        float[] widths = new float[actions.length];
        for (int i = 0; i < actions.length; i++) {
            final Action action = actions[i];
            UiButton button = new UiButton(ui, ui.tr(action.key), UiButton.Variant.GHOST).localize(action.key);
            button.setName("touch-selection-" + action.key.substring(action.key.lastIndexOf('.') + 1));
            button.setFocusable(false);
            button.onClick(() -> { hideToolbar(); action.run.run(); });
            buttons[i] = button; widths[i] = Math.max(48, button.getPrefWidth()); totalWidth += widths[i];
        }
        int rows = Math.max(1, (int)Math.ceil(totalWidth / maxWidth));
        int columns = Math.max(1, (actions.length + rows - 1) / rows), rowItems = 0;
        float rowWidth = 8;
        for (int i = 0; i < buttons.length; i++) {
            if (rowItems >= columns || rowWidth + widths[i] > maxWidth && rowItems > 0) {
                toolbar.row(); rowWidth = 8; rowItems = 0;
            }
            toolbar.add(buttons[i]).left().width(Math.min(widths[i], Math.max(1, maxWidth - 8)))
                .height(Math.max(44, 13 * ui.fonts().getScaleMultiplier() * 1.4f + 16));
            rowWidth += widths[i]; rowItems++;
        }
        toolbar.pack(); layer.addActor(toolbar);
        toolbarFontScale = ui.fonts().getScaleMultiplier();
        toolbarViewportWidth = visibleBounds().width;
        toolbarLanguage = ui.localization().getLocale().toLanguageTag();
        toolbarAmount = ui.isReducedMotion() ? 1 : 0;
        positionToolbar(); ui.requestRendering();
    }

    private void stageMarker(int index, Rectangle out) {
        host.marker(index, out);
        stageRectangle(out);
    }
    private void stageRectangle(Rectangle out) {
        point.set(out.x, out.y); upper.set(out.x + out.width, out.y + out.height);
        owner.localToStageCoordinates(point); owner.localToStageCoordinates(upper);
        out.set(Math.min(point.x, upper.x), Math.min(point.y, upper.y),
            Math.max(1, Math.abs(upper.x - point.x)), Math.max(1, Math.abs(upper.y - point.y)));
    }
    private boolean visible(int index) {
        if (!host.endpointVisible(index)) return false;
        host.marker(index, marker);
        return markerVisible(marker);
    }
    private boolean markerVisible(Rectangle localMarker) {
        point.set(localMarker.x, localMarker.y + localMarker.height * .5f); owner.localToStageCoordinates(point);
        float stageX = point.x, stageY = point.y;
        for (Actor ancestor = owner.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (!(ancestor instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane)ancestor;
            pane.stageToLocalCoordinates(point.set(stageX, stageY));
            if (!pane.isPointInViewport(point.x, point.y)) return false;
        }
        return visibleBounds().contains(stageX, stageY);
    }
    private Rectangle visibleBounds() {
        return owner.getStage() instanceof UiStage ? ((UiStage)owner.getStage()).getVisibleBounds()
            : new Rectangle(0, 0, owner.getStage().getWidth(), owner.getStage().getHeight());
    }
    int handleAt(float localX, float localY) {
        if (!host.enabled()) return 0;
        if (!host.hasSelection()) {
            if (!insertionVisible || !host.endpointVisible(host.caret())) return 0;
            host.marker(host.caret(), marker);
            return hit(localX, localY, marker, INSERTION) ? INSERTION : 0;
        }
        host.marker(host.start(), marker); host.marker(host.end(), otherMarker);
        boolean a = host.endpointVisible(host.start()) && hit(localX, localY, marker, START);
        boolean b = host.endpointVisible(host.end()) && hit(localX, localY, otherMarker, END);
        if (a && b) return distance(localX, localY, marker, START) <= distance(localX, localY, otherMarker, END) ? START : END;
        return a ? START : b ? END : 0;
    }
    static float knobX(float markerX, int handle) { return UiTextHandleStyle.knobX(markerX, handle); }
    static float knobY(float markerY) { return UiTextHandleStyle.knobY(markerY); }
    private static boolean hit(float x, float y, Rectangle marker, int handle) {
        return UiTextHandleStyle.hit(x, y, marker.x, marker.y, handle);
    }
    private static float distance(float x, float y, Rectangle marker, int handle) {
        return UiTextHandleStyle.distanceSquared(x, y, marker.x, marker.y, handle);
    }
    static int nonEmptyEndpoint(String text, int hit, int fixed, int side) {
        return UiTextHandleStyle.nonEmptyEndpoint(text, hit, fixed, side);
    }
    /** Pixels/second; holding still in the edge band keeps selecting at any input event rate. */
    static float edgeVelocity(float position, float minimum, float maximum, float band, float speed) {
        return UiTextHandleStyle.edgeVelocity(position, minimum, maximum, band, speed);
    }
    private void positionToolbar() {
        if (toolbar == null || !usable()) return;
        int start = host.hasSelection() ? host.start() : host.caret(), end = host.hasSelection() ? host.end() : host.caret();
        boolean first = visible(start), last = visible(end);
        if (!first && !last) {
            // A large selection can extend above and below a scrolled editor.
            // Keep both handles hidden, but anchor actions to the visible text
            // where the user held instead of losing the selected range/menu.
            host.selectionAnchor(marker);
            if (!markerVisible(marker)) { toolbar.setVisible(false); return; }
            stageRectangle(marker); otherMarker.set(marker);
        } else {
            stageMarker(first ? start : end, marker); stageMarker(last ? end : start, otherMarker);
        }
        toolbar.setVisible(true);
        float center = (marker.x + otherMarker.x) * .5f;
        float above = Math.max(marker.y + marker.height, otherMarker.y + otherMarker.height) + 12;
        float below = Math.min(marker.y, otherMarker.y) - DIAMETER - toolbar.getHeight() - 12;
        Rectangle visible = visibleBounds();
        float y = above + toolbar.getHeight() <= visible.y + visible.height - 8 ? above : below;
        float x = MathUtils.clamp(center - toolbar.getWidth() * .5f, visible.x + 8,
            Math.max(visible.x + 8, visible.x + visible.width - toolbar.getWidth() - 8));
        y = MathUtils.clamp(y, visible.y + 8, Math.max(visible.y + 8, visible.y + visible.height - toolbar.getHeight() - 8));
        toolbar.setPosition(x, y); toolbar.getColor().a = toolbarAmount;
    }

    private final class Layer extends Group {
        final InputListener outside;
        Layer() {
            setName("touch-text-selection-layer"); setTransform(false); setTouchable(Touchable.childrenOnly);
            outside = new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    Actor target = event.getTarget();
                    if (target != Layer.this && target != owner && !target.isDescendantOf(Layer.this)) hideToolbar();
                    return false;
                }
                @Override public boolean scrolled(InputEvent event, float x, float y, float ax, float ay) {
                    hideToolbar(); insertionVisible = false; return false;
                }
            };
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() != Layer.this || overlayPointer != -1 || button != Input.Buttons.LEFT) return false;
                    owner.stageToLocalCoordinates(point.set(event.getStageX(), event.getStageY()));
                    int handle = handleAt(point.x, point.y);
                    if (handle == 0 || !host.beginHandle(handle, point.x, point.y, pointer)) return false;
                    overlayPointer = pointer; event.stop(); return true;
                }
                @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                    if (pointer != overlayPointer) return;
                    owner.stageToLocalCoordinates(point.set(event.getStageX(), event.getStageY()));
                    host.dragHandle(point.x, point.y); event.stop();
                }
                @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                    if (pointer != overlayPointer) return;
                    host.endHandle(event.isTouchFocusCancel()); event.stop();
                }
            });
        }
        @Override public Actor hit(float x, float y, boolean touchable) {
            if (!usable()) return null;
            Actor child = super.hit(x, y, touchable);
            if (child != null) return child;
            if (overlayPointer != -1) return null;
            owner.stageToLocalCoordinates(point.set(x, y));
            int handle = handleAt(point.x, point.y);
            int index = handle == START ? host.start() : handle == END ? host.end() : host.caret();
            return handle != 0 && visible(index) ? this : null;
        }
        @Override public void act(float delta) {
            super.act(delta);
            if (!usable()) { cancel(); return; }
            positionToolbar();
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            if (!usable()) return;
            float alpha = parentAlpha;
            for (Actor actor = owner; actor != null; actor = actor.getParent()) alpha *= actor.getColor().a;
            if (host.hasSelection()) { drawHandle(batch, host.start(), START, alpha); drawHandle(batch, host.end(), END, alpha); }
            else if (insertionVisible) drawHandle(batch, host.caret(), INSERTION, alpha);
            if (magnifierVisible && activeHandle != 0 && visible(host.caret())) drawMagnifier(batch, alpha);
            positionToolbar(); super.draw(batch, alpha);
        }
        private void drawHandle(Batch batch, int index, int side, float alpha) {
            if (!visible(index)) return;
            stageMarker(index, marker);
            float diameter = DIAMETER + (activeHandle == side ? pressAmount * (UiTextHandleStyle.PRESSED_DIAMETER - DIAMETER) : 0);
            ui.renderer().rect(batch, marker.x - 1, marker.y, 2, marker.height, ui.theme().accent, alpha);
            ui.renderer().textHandle(batch, marker.x, marker.y, diameter, side == START ? -1 : side == END ? 1 : 0, ui.theme().accent, alpha);
        }
        private void drawMagnifier(Batch batch, float alpha) {
            stageMarker(host.caret(), marker);
            Rectangle visible = visibleBounds();
            float w = Math.min(148, visible.width - 16), h = Math.max(48, Math.min(72, marker.height * 1.5f + 16));
            float x = MathUtils.clamp(marker.x - w * .5f, visible.x + 8, Math.max(visible.x + 8, visible.x + visible.width - w - 8));
            float y = marker.y + marker.height + 28;
            if (y + h > visible.y + visible.height - 8) y = marker.y - DIAMETER - h - 28;
            y = MathUtils.clamp(y, visible.y + 8, Math.max(visible.y + 8, visible.y + visible.height - h - 8));
            ui.renderer().shadow(batch, x, y, w, h, h * .5f, alpha);
            ui.renderer().roundRect(batch, x, y, w, h, h * .5f, ui.theme().surface, alpha);
            batch.flush();
            if (clipBegin(x + 16, y + 8, Math.max(1, w - 32), h - 16)) {
                host.drawMagnifier(batch, x, y, w, h, 1.45f, alpha);
                batch.flush(); clipEnd();
            }
            ui.renderer().border(batch, x, y, w, h, h * .5f, 1, ui.theme().border, alpha);
        }
    }
}
