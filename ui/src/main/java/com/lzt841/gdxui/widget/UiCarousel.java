package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiMotion;
import java.util.function.IntConsumer;

/** Custom actor pages with accessible navigation, horizontal swipe and optional paused autoplay. */
public final class UiCarousel extends WidgetGroup implements UiGestureTarget {
    private final UiContext ui;
    private final Group pages = new Group();
    private final UiButton previous, next;
    private final UiLabel position;
    private final Group dots = new Group();
    private final ObjectMap<Actor, Touchable> pageTouchability = new ObjectMap<Actor, Touchable>();
    private int selected, pointer = -1;
    private float offset, downX, downY, downOffset, elapsed, autoplaySeconds;
    private boolean dragging, hovered, disabled, loop;
    private IntConsumer change;
    private Actor gestureTarget;

    public UiCarousel(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly); pages.setTransform(false); dots.setTransform(false);
        addActor(pages); addActor(dots);
        previous = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CHEVRON_LEFT).onClick(() -> previous());
        next = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CHEVRON_RIGHT).onClick(() -> next());
        previous.setName("carousel-previous"); next.setName("carousel-next");
        addActor(previous); addActor(next);
        position = new UiLabel(ui, "", 12); position.setTouchable(Touchable.disabled); addActor(position);
        setSize(360, 220);
        addCaptureListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int index, int button) {
                if (disabled || pointer != -1 || button != Input.Buttons.LEFT || y < navigationHeight() || getPageCount() < 2) return false;
                pointer = index; downX = x; downY = y; downOffset = offset; dragging = false; elapsed = 0; gestureTarget = event.getTarget(); return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int index) {
                if (pointer != index || disabled) return;
                float dx = x - downX, dy = y - downY;
                if (!dragging && descendantClaims(dx, dy)) return;
                if (!dragging && Math.abs(dx) > 8 && Math.abs(dx) > Math.abs(dy) && canMove(dx)) {
                    dragging = true;
                    if (getStage() != null) getStage().cancelTouchFocusExcept(this, UiCarousel.this);
                }
                if (dragging) { offset = MathUtils.clamp(downOffset - dx / Math.max(1, getWidth()), 0, getPageCount() - 1); invalidate(); ui.requestRendering(); }
            }
            @Override public void touchUp(InputEvent event, float x, float y, int index, int button) {
                if (pointer != index) return;
                pointer = -1;
                if (dragging && !event.isTouchFocusCancel()) {
                    float dx = x - downX;
                    if (Math.abs(dx) >= Math.max(24, getWidth() * .16f)) { if (dx < 0) next(); else previous(); }
                }
                dragging = false; invalidate(); ui.requestRendering();
            }
            @Override public void enter(InputEvent event, float x, float y, int index, Actor fromActor) { if (index == -1) hovered = true; }
            @Override public void exit(InputEvent event, float x, float y, int index, Actor toActor) { if (index == -1 && (toActor == null || !toActor.isDescendantOf(UiCarousel.this))) hovered = false; }
            @Override public boolean keyDown(InputEvent event, int key) {
                if (disabled) return false;
                // Editable controls inside a custom slide retain their own arrow keys.
                if (event.getTarget() != previous && event.getTarget() != next && !event.getTarget().isDescendantOf(dots)) return false;
                if (key == Input.Keys.LEFT) { previous(); return true; }
                if (key == Input.Keys.RIGHT) { next(); return true; }
                if (key == Input.Keys.HOME) { setSelectedIndex(0); return true; }
                if (key == Input.Keys.END) { setSelectedIndex(getPageCount() - 1); return true; }
                return false;
            }
        });
    }
    public UiCarousel addPage(Actor content) {
        if (content == null) throw new IllegalArgumentException("Page content is required");
        pageTouchability.put(content, content.getTouchable());
        pages.addActor(content); rebuildDots(); invalidateHierarchy(); return this;
    }
    public void clearPages() { pages.clearChildren(); dots.clearChildren(); pageTouchability.clear(); selected = 0; offset = 0; resetGesture(); invalidateHierarchy(); }
    public Actor getPage(int index) { return pages.getChildren().get(index); }
    public int getPageCount() { return pages.getChildren().size; }
    public int getSelectedIndex() { return selected; }
    public UiCarousel selected(int index) { setSelectedIndex(index); return this; }
    public void setSelectedIndex(int index) {
        if (getPageCount() == 0) return;
        index = MathUtils.clamp(index, 0, getPageCount() - 1); elapsed = 0;
        if (index == selected) return;
        int old = selected; selected = index;
        if (!WidgetSupport.changed(this)) { selected = old; return; }
        Actor focused = getStage() == null ? null : getStage().getKeyboardFocus();
        if (focused != null && focused.isDescendantOf(getPage(old))) getStage().setKeyboardFocus(next);
        if (ui.isReducedMotion() || Math.abs(index - old) > 1) offset = selected;
        if (change != null) change.accept(selected);
        invalidate(); ui.requestRendering();
    }
    public UiCarousel onChange(IntConsumer listener) { change = listener; return this; }
    public UiCarousel loop(boolean enabled) { loop = enabled; invalidate(); return this; }
    public UiCarousel autoplay(float seconds) { if (!Float.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Autoplay interval must be nonnegative"); autoplaySeconds = seconds; elapsed = 0; return this; }
    public void previous() { if (!disabled && getPageCount() > 0) setSelectedIndex(selected == 0 && loop ? getPageCount() - 1 : selected - 1); }
    public void next() { if (!disabled && getPageCount() > 0) setSelectedIndex(selected == getPageCount() - 1 && loop ? 0 : selected + 1); }
    public void setDisabled(boolean value) { disabled = value; if (value) resetGesture(); invalidate(); }
    public boolean isDisabled() { return disabled; }
    private boolean canMove(float dx) { return loop || (dx < 0 ? selected < getPageCount() - 1 : selected > 0); }
    private void resetGesture() { pointer = -1; gestureTarget = null; dragging = hovered = false; elapsed = 0; }
    @Override public void setVisible(boolean visible) { if (!visible) resetGesture(); super.setVisible(visible); }
    @Override protected void setStage(com.badlogic.gdx.scenes.scene2d.Stage stage) { if (stage != getStage()) resetGesture(); super.setStage(stage); }
    @Override public boolean capturesPointerGesture(float x, float y, int button, float dx, float dy) { return !disabled && pointer != -1 && y >= navigationHeight() && !descendantClaims(dx, dy) && Math.abs(dx) > Math.abs(dy) && (dragging || canMove(dx)); }
    private boolean descendantClaims(float dx, float dy) {
        for (Actor target = gestureTarget; target != null && target != this; target = target.getParent()) {
            if (target instanceof UiGestureTarget) {
                Vector2 point = localToActorCoordinates(target, new Vector2(downX, downY));
                if (((UiGestureTarget)target).capturesPointerGesture(point.x, point.y, Input.Buttons.LEFT, dx, dy)) return true;
            }
            if (target instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane)target;
                if (Math.abs(dx) > Math.abs(dy) && (dx < 0 ? pane.getScrollX() < pane.getMaxX() : pane.getScrollX() > 0)) return true;
            }
        }
        return false;
    }
    private float navigationHeight() { return Math.max(48, 16 * ui.fonts().getScaleMultiplier() + 24); }
    private void rebuildDots() {
        dots.clearChildren();
        for (int i = 0; i < getPageCount(); i++) {
            final int index = i;
            UiButton dot = new UiButton(ui, "", UiButton.Variant.GHOST) {
                @Override public void draw(Batch batch, float parentAlpha) {
                    float size = selected == index ? 8 : 6;
                    if (isHovered() || isPressed()) ui.renderer().roundRect(batch, getX() + (getWidth() - 28) / 2, getY() + (getHeight() - 28) / 2, 28, 28, 14,
                        stateColor(ui.theme().surface, ui.theme().hover, ui.theme().accentSoft), parentAlpha);
                    ui.renderer().roundRect(batch, getX() + (getWidth() - size) / 2, getY() + (getHeight() - size) / 2,
                        size, size, size / 2, selected == index ? ui.theme().accent : ui.theme().muted, parentAlpha * (isDisabled() ? .4f : 1));
                    drawFocus(batch, parentAlpha, 5);
                }
            };
            dot.onClick(() -> setSelectedIndex(index)); dots.addActor(dot);
        }
    }
    @Override public void layout() {
        float nav = navigationHeight(), bodyHeight = Math.max(0, getHeight() - nav - ui.metrics().gap(8));
        pages.setBounds(0, nav + ui.metrics().gap(8), getWidth(), bodyHeight);
        for (int i = 0; i < getPageCount(); i++) {
            Actor page = getPage(i); page.setBounds((i - offset) * getWidth(), 0, getWidth(), bodyHeight);
            boolean visible = Math.abs(i - offset) < 1.001f; page.setVisible(visible); page.setTouchable(i == selected && !dragging && !disabled ? pageTouchability.get(page, Touchable.enabled) : Touchable.disabled);
            if (visible && page instanceof Layout) ((Layout)page).validate();
        }
        previous.setBounds(0, 0, 44, nav); next.setBounds(Math.max(0, getWidth() - 44), 0, 44, nav);
        previous.setDisabled(disabled || getPageCount() <= 1 || !loop && selected == 0);
        next.setDisabled(disabled || getPageCount() <= 1 || !loop && selected == getPageCount() - 1);
        previous.accessibleName(ui.tr("carousel.previous")); next.accessibleName(ui.tr("carousel.next"));
        boolean showDots = getPageCount() <= 7 && getPageCount() * 44 <= getWidth() - 104;
        dots.setVisible(showDots); position.setVisible(!showDots);
        dots.setBounds((getWidth() - getPageCount() * 44) * .5f, 0, getPageCount() * 44, nav);
        for (int i = 0; i < dots.getChildren().size; i++) {
            UiButton dot = (UiButton)dots.getChildren().get(i); dot.setBounds(i * 44, 0, 44, nav); dot.setDisabled(disabled);
            dot.accessibleName(ui.tr("carousel.page", i + 1, getPageCount()));
        }
        position.setText(ui.tr("carousel.page", getPageCount() == 0 ? 0 : selected + 1, getPageCount()));
        float labelWidth = Math.min(Math.max(0, getWidth() - 104), position.getPrefWidth());
        position.setBounds((getWidth() - labelWidth) * .5f, (nav - position.getPrefHeight()) * .5f, labelWidth, position.getPrefHeight());
    }
    @Override public void act(float delta) {
        super.act(delta);
        float previousOffset = offset;
        if (!dragging) offset = UiMotion.approach(offset, selected, delta, UiMotion.STANDARD, ui.isReducedMotion());
        if (offset != previousOffset) { invalidate(); ui.requestRendering(); }
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        if (!disabled && isVisible() && ancestorsVisible() && !hovered && pointer == -1 && (focus == null || !focus.isDescendantOf(this)) && autoplaySeconds > 0 && getPageCount() > 1) {
            elapsed += Math.max(0, delta);
            if (elapsed >= autoplaySeconds) { elapsed = 0; if (selected < getPageCount() - 1 || loop) next(); }
            if (selected < getPageCount() - 1 || loop) ui.requestRendering();
        } else elapsed = 0;
        // Locale/font/spacing changes invalidate this group via UiContext.
        validate();
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate(); batch.flush();
        if (clipBegin(getX(), getY(), getWidth(), getHeight())) { super.draw(batch, parentAlpha); batch.flush(); clipEnd(); }
    }
    @Override public float getMinWidth() { return 140; }
    @Override public float getPrefWidth() { return 360; }
    @Override public float getPrefHeight() { return 220; }
}
