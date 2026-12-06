package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiGestureTarget;
import java.util.function.Consumer;

/**
 * Weighted horizontal or vertical panes with directly draggable divider gaps.
 * Only the adjacent allocations change during a divider move. Accepted moves
 * retain the resulting proportions for later resizes. Child minimums win over
 * an undersized parent; bounded maxima may leave unused trailing space.
 */
public final class UiMultiSplitPane extends UiRetainedLayout implements UiCursorTarget, UiGestureTarget {
    public enum Orientation { HORIZONTAL, VERTICAL }
    private static final class Pane {
        final Actor actor;
        Item item;
        float weight = 1, minimum, measuredMinimum, measuredMaximum, preferred, allocated, dividerPosition;
        Pane(Actor actor) { this.actor = actor; }
    }
    private final ObjectMap<Actor, Pane> panes = new ObjectMap<Actor, Pane>();
    private final Array<Pane> visible = new Array<Pane>();
    private Orientation orientation = Orientation.HORIZONTAL;
    private float dividerSize = 8, keyboardStep = 10, measuredWidth = Float.NaN;
    private boolean hasAssignedWidth, changing, disabled, gesturePending, dragging;
    private int selectedDivider = -1, hoveredDivider = -1, activePointer = -1;
    private Pane dragFirst, dragSecond;
    private float downX, downY, dragInitialSize;
    private boolean[] fixed = new boolean[0];
    private Consumer<UiMultiSplitPane> change;

    public UiMultiSplitPane(UiContext ui) { this(ui, Orientation.HORIZONTAL); }
    public UiMultiSplitPane(UiContext ui, Orientation orientation) {
        super(ui); orientation(orientation);
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (event.getTarget() != UiMultiSplitPane.this || disabled || !allVisible() || activePointer != -1 || button != Input.Buttons.LEFT) return false;
                int divider = dividerAt(x, y); if (divider < 0) return false;
                selectedDivider = divider; activePointer = pointer; gesturePending = true; dragging = false;
                dragFirst = visible.get(divider); dragSecond = visible.get(divider + 1);
                downX = x; downY = y; dragInitialSize = dragFirst.allocated;
                if (getStage() != null) getStage().setKeyboardFocus(UiMultiSplitPane.this);
                ui.requestRendering(); return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                if (!allVisible() || disabled) { cancelDrag(true); return; }
                float dx = x - downX, dy = y - downY;
                if (gesturePending) {
                    if (dx * dx + dy * dy < 36) return;
                    if (!axisGesture(dx, dy)) { cancelDrag(true); return; }
                    gesturePending = false; dragging = true;
                }
                if (!dragging) return;
                validate(); int index = visible.indexOf(dragFirst, true);
                if (index < 0 || index + 1 >= visible.size || visible.get(index + 1) != dragSecond) { cancelDrag(true); return; }
                float delta = UiMultiSplitPane.this.orientation == Orientation.HORIZONTAL ? dx : -dy;
                moveDivider(index, dragInitialSize + delta - dragFirst.allocated);
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer == activePointer) cancelDrag(false);
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                int next = disabled ? -1 : dividerAt(x, y);
                if (hoveredDivider != next) { hoveredDivider = next; ui.requestRendering(); } return false;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1 && hoveredDivider != -1) { hoveredDivider = -1; ui.requestRendering(); }
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (event.getTarget() != UiMultiSplitPane.this || disabled || !allVisible()) return false;
                validate(); if (getDividerCount() == 0) return false;
                if (selectedDivider < 0) selectedDivider = 0;
                if (keycode == Input.Keys.PAGE_UP || keycode == Input.Keys.PAGE_DOWN) {
                    selectDivider(Math.max(0, Math.min(getDividerCount() - 1, selectedDivider + (keycode == Input.Keys.PAGE_UP ? -1 : 1)))); return true;
                }
                int direction = UiMultiSplitPane.this.orientation == Orientation.HORIZONTAL ? keycode == Input.Keys.LEFT ? -1 : keycode == Input.Keys.RIGHT ? 1 : 0
                    : keycode == Input.Keys.UP ? -1 : keycode == Input.Keys.DOWN ? 1 : 0;
                if (direction != 0) { moveDivider(selectedDivider, ui.metrics().gap(keyboardStep) * direction); return true; }
                if (keycode == Input.Keys.HOME || keycode == Input.Keys.END) {
                    Pane a = visible.get(selectedDivider), b = visible.get(selectedDivider + 1);
                    float target = keycode == Input.Keys.HOME ? lower(a, b) : upper(a, b);
                    moveDivider(selectedDivider, target - a.allocated); return true;
                }
                return false;
            }
        });
    }

    public UiMultiSplitPane orientation(Orientation value) {
        requireMutable(); if (value == null) throw new IllegalArgumentException("Orientation is required");
        if (orientation != value) { cancelDrag(true); orientation = value; hoveredDivider = -1; changed(); } return this;
    }
    public Orientation getOrientation() { return orientation; }
    public UiMultiSplitPane add(Actor actor) { return add(actor, 1); }
    /** Shares surplus after minimums. Zero is permitted; all-zero weights share surplus equally. */
    public UiMultiSplitPane add(Actor actor, float weight) {
        requireMutable(); nonnegative(weight, "Pane weight"); checkChild(actor);
        addActor(actor); return weight(actor, weight);
    }
    public UiMultiSplitPane weight(Actor actor, float value) {
        requireMutable(); nonnegative(value, "Pane weight"); item(actor); Pane pane = pane(actor);
        if (pane.weight != value) { cancelDrag(true); pane.weight = value; changed(); } return this;
    }
    public float getWeight(Actor actor) { syncState(); item(actor); return pane(actor).weight; }
    /** Main-axis minimum in logical spacing units, combined with the child's own minimum. */
    public UiMultiSplitPane minimum(Actor actor, float value) {
        requireMutable(); nonnegative(value, "Pane minimum"); item(actor); Pane pane = pane(actor);
        if (pane.minimum != value) { cancelDrag(true); pane.minimum = value; changed(); } return this;
    }
    public float getMinimum(Actor actor) { syncState(); item(actor); return pane(actor).minimum; }
    public float getPaneSize(Actor actor) { validate(); item(actor); return actor.isVisible() ? pane(actor).allocated : 0; }
    public int getVisiblePaneCount() { measure(); return visible.size; }
    public int getDividerCount() { measure(); return Math.max(0, visible.size - 1); }
    /** Center of a divider in this actor's local x (horizontal) or y (vertical) coordinates. */
    public float getDividerPosition(int divider) { validate(); return checkedDivider(divider).dividerPosition; }
    public UiMultiSplitPane dividerSize(float value) {
        requireMutable(); nonnegative(value, "Divider size");
        if (dividerSize != value) { cancelDrag(true); dividerSize = value; changed(); } return this;
    }
    public float getDividerSize() { return dividerSize; }
    public UiMultiSplitPane keyboardStep(float value) { requireMutable(); positive(value, "Keyboard step"); keyboardStep = value; return this; }
    public float getKeyboardStep() { return keyboardStep; }
    public UiMultiSplitPane pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiMultiSplitPane pad(float top, float right, float bottom, float left) {
        requireMutable(); padding(top, right, bottom, left); return this;
    }
    public UiMultiSplitPane onChange(Consumer<UiMultiSplitPane> listener) { change = listener; return this; }
    public int getSelectedDivider() { measure(); return selectedDivider; }
    /** Selects a divider for keyboard resizing without moving focus automatically. */
    public boolean selectDivider(int index) {
        requireMutable(); measure(); checkedDivider(index); if (selectedDivider == index) return false;
        selectedDivider = index; ui.requestRendering(); return true;
    }
    public boolean isDragging() { return dragging; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireMutable(); if (disabled == value) return; disabled = value;
        if (value) { cancelDrag(true); hoveredDivider = -1; if (getStage() != null && getStage().getKeyboardFocus() == this) getStage().setKeyboardFocus(null); }
        ui.requestRendering();
    }

    /**
     * Moves only the adjacent allocations. Positive delta moves right in horizontal
     * orientation or down in vertical orientation. A veto or throwing ChangeEvent
     * listener restores all original weights. Accepted callbacks run afterwards.
     */
    public boolean moveDivider(int divider, float delta) {
        requireMutable(); if (!Float.isFinite(delta)) throw new IllegalArgumentException("Divider movement must be finite");
        validate(); Pane a = checkedDivider(divider), b = visible.get(divider + 1);
        if (disabled || delta == 0) return false;
        float target = Math.max(lower(a, b), Math.min(upper(a, b), a.allocated + delta));
        if (Math.abs(target - a.allocated) < .0001f) return false;
        float pair = a.allocated + b.allocated;
        Pane[] snapshot = new Pane[visible.size]; float[] previous = new float[visible.size];
        for (int i = 0; i < visible.size; i++) {
            Pane pane = visible.get(i); snapshot[i] = pane; previous[i] = pane.weight;
            float allocation = pane == a ? target : pane == b ? pair - target : pane.allocated;
            pane.weight = Math.max(0, allocation - pane.measuredMinimum);
        }
        boolean accepted = false; changing = true; changed();
        try { accepted = !fire(new ChangeListener.ChangeEvent()); }
        finally {
            changing = false;
            if (!accepted) for (int i = 0; i < snapshot.length; i++) snapshot[i].weight = previous[i];
            changed();
        }
        validate(); if (accepted && change != null) change.accept(this); return accepted;
    }
    private static float lower(Pane a, Pane b) {
        return Math.max(a.measuredMinimum, b.measuredMaximum > 0 ? a.allocated + b.allocated - b.measuredMaximum : 0);
    }
    private static float upper(Pane a, Pane b) {
        float available = a.allocated + b.allocated - b.measuredMinimum;
        return a.measuredMaximum > 0 ? Math.min(a.measuredMaximum, available) : available;
    }
    private Pane checkedDivider(int index) {
        if (index < 0 || index + 1 >= visible.size) throw new IndexOutOfBoundsException("Divider index: " + index);
        return visible.get(index);
    }
    private Pane pane(Actor actor) {
        Pane pane = panes.get(actor); if (pane == null) { pane = new Pane(actor); panes.put(actor, pane); } return pane;
    }
    private void requireMutable() { if (changing) throw new IllegalStateException("Do not mutate split panes during ChangeEvent; use onChange after acceptance"); }
    private void checkChild(Actor actor) {
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid pane actor is required");
    }
    @Override public void addActor(Actor actor) { requireMutable(); checkChild(actor); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { requireMutable(); checkChild(actor); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { requireMutable(); checkChild(actor); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { requireMutable(); checkChild(actor); super.addActorAfter(after, actor); }
    @Override public boolean removeActor(Actor actor) { requireMutable(); return super.removeActor(actor); }
    @Override public boolean removeActor(Actor actor, boolean unfocus) { requireMutable(); return super.removeActor(actor, unfocus); }
    @Override public void clearChildren() { requireMutable(); super.clearChildren(); }
    @Override public void clearChildren(boolean unfocus) { requireMutable(); super.clearChildren(unfocus); }
    @Override protected void childrenChanged() {
        super.childrenChanged(); cancelDrag(true);
        if (panes != null) {
            ObjectMap.Keys<Actor> keys = panes.keys(); while (keys.hasNext) if (keys.next().getParent() != this) keys.remove();
        }
    }

    @Override protected void measure() {
        syncState(); if (!measureDirty) return;
        boolean horizontal = orientation == Orientation.HORIZONTAL;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        float preferredMain = 0, minimumMain = 0, preferredCross = 0, minimumCross = 0;
        visible.clear();
        for (int i = 0; i < items.size; i++) {
            Item item = items.get(i); if (!item.visible) continue;
            Pane pane = pane(item.actor); pane.item = item; visible.add(pane); readWidth(item);
            if (!horizontal) {
                preferredCross = Math.max(preferredCross, item.preferredWidth); minimumCross = Math.max(minimumCross, item.minimumWidth);
                setWidth(item, clampSize(hasAssignedWidth ? Math.max(0, getWidth() - px) : item.preferredWidth, item.minimumWidth, item.maximumWidth)); readHeight(item);
            }
            pane.measuredMinimum = Math.max(ui.metrics().gap(pane.minimum), horizontal ? item.minimumWidth : item.minimumHeight);
            float maximum = horizontal ? item.maximumWidth : item.maximumHeight;
            pane.measuredMaximum = maximum > 0 ? Math.max(pane.measuredMinimum, maximum) : 0;
            pane.preferred = clampSize(horizontal ? item.preferredWidth : item.preferredHeight, pane.measuredMinimum, pane.measuredMaximum);
            preferredMain += pane.preferred; minimumMain += pane.measuredMinimum;
        }
        float gaps = Math.max(0, visible.size - 1) * ui.metrics().gap(dividerSize);
        if (horizontal) {
            allocate(hasAssignedWidth ? Math.max(0, getWidth() - px - gaps) : preferredMain);
            for (int i = 0; i < visible.size; i++) {
                Pane pane = visible.get(i); setWidth(pane.item, pane.allocated); readHeight(pane.item);
                preferredCross = Math.max(preferredCross, pane.item.preferredHeight); minimumCross = Math.max(minimumCross, pane.item.minimumHeight);
            }
        }
        prefWidth = (horizontal ? preferredMain + gaps : preferredCross) + px;
        minWidth = (horizontal ? minimumMain + gaps : minimumCross) + px;
        prefHeight = (horizontal ? preferredCross : preferredMain + gaps) + py;
        minHeight = (horizontal ? minimumCross : minimumMain + gaps) + py;
        if (selectedDivider >= visible.size - 1) selectedDivider = visible.size > 1 ? visible.size - 2 : -1;
        if (hoveredDivider >= visible.size - 1) hoveredDivider = -1;
        if (activePointer != -1) {
            int index = visible.indexOf(dragFirst, true);
            if (index < 0 || index + 1 >= visible.size || visible.get(index + 1) != dragSecond) cancelDrag(true);
        }
        measuredWidth = getWidth(); measured();
    }
    private void allocate(float available) {
        if (fixed.length < visible.size) fixed = new boolean[visible.size];
        double minimum = 0;
        for (int i = 0; i < visible.size; i++) { Pane pane = visible.get(i); pane.allocated = pane.measuredMinimum; minimum += pane.measuredMinimum; fixed[i] = false; }
        if (available <= minimum) return;
        double remaining = available - minimum; int unfixed = visible.size;
        while (unfixed > 0) {
            double weights = 0; for (int i = 0; i < visible.size; i++) if (!fixed[i]) weights += visible.get(i).weight;
            boolean equal = weights == 0, clamped = false; double budget = remaining; int count = unfixed;
            for (int i = 0; i < visible.size; i++) {
                if (fixed[i]) continue; Pane pane = visible.get(i);
                double extra = equal ? budget / count : budget * (pane.weight / weights);
                if (pane.measuredMaximum > 0 && extra > pane.measuredMaximum - pane.measuredMinimum) {
                    pane.allocated = pane.measuredMaximum;
                    fixed[i] = true; unfixed--; remaining -= pane.measuredMaximum - pane.measuredMinimum; clamped = true;
                }
            }
            if (!clamped) {
                for (int i = 0; i < visible.size; i++) if (!fixed[i]) {
                    Pane pane = visible.get(i); pane.allocated = pane.measuredMinimum + (float)(equal ? budget / count : budget * (pane.weight / weights));
                }
                break;
            }
        }
    }
    @Override protected void sizeChanged() {
        boolean dirty = measureDirty, widthChanged = measuredWidth != getWidth(); super.sizeChanged(); cancelDrag(true);
        if (!dirty && !widthChanged) measureDirty = false;
    }
    @Override public void setWidth(float value) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setWidth(value); if (first) invalidateHierarchy(); }
    @Override public void setSize(float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setSize(width, height); if (first) invalidateHierarchy(); }
    @Override public void setBounds(float x, float y, float width, float height) { boolean first = !hasAssignedWidth; hasAssignedWidth = true; super.setBounds(x, y, width, height); if (first) invalidateHierarchy(); }
    @Override public void layout() {
        if (!hasAssignedWidth) { hasAssignedWidth = true; measureDirty = true; }
        beginLayout(); measure(); boolean horizontal = orientation == Orientation.HORIZONTAL;
        float gap = ui.metrics().gap(dividerSize), px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        allocate(Math.max(0, (horizontal ? getWidth() - px : getHeight() - py) - Math.max(0, visible.size - 1) * gap));
        float position = horizontal ? leftPadding() : getHeight() - topPadding();
        for (int i = 0; i < visible.size; i++) {
            Pane pane = visible.get(i); Item item = pane.item;
            if (horizontal) {
                float height = clampSize(Math.max(0, getHeight() - py), item.minimumHeight, item.maximumHeight);
                bounds(item, position, bottomPadding(), pane.allocated, height);
                position += pane.allocated; pane.dividerPosition = position + gap * .5f; position += gap;
            } else {
                float width = clampSize(Math.max(0, getWidth() - px), item.minimumWidth, item.maximumWidth);
                bounds(item, leftPadding(), position - pane.allocated, width, pane.allocated);
                position -= pane.allocated; pane.dividerPosition = position - gap * .5f; position -= gap;
            }
        }
    }

    private int dividerAt(float x, float y) {
        validate(); float gap = ui.metrics().gap(dividerSize); if (gap <= 0) return -1;
        if (x < leftPadding() || x >= getWidth() - rightPadding() || y < bottomPadding() || y >= getHeight() - topPadding()) return -1;
        float coordinate = orientation == Orientation.HORIZONTAL ? x : y;
        for (int i = 0; i + 1 < visible.size; i++) if (Math.abs(coordinate - visible.get(i).dividerPosition) <= gap * .5f) return i;
        return -1;
    }
    private boolean axisGesture(float dx, float dy) {
        float main = Math.abs(orientation == Orientation.HORIZONTAL ? dx : dy), cross = Math.abs(orientation == Orientation.HORIZONTAL ? dy : dx);
        return main >= 6 && main > cross * 1.12f;
    }
    @Override public boolean capturesPointerGesture(float localX, float localY, int button, float deltaX, float deltaY) {
        if (disabled || !allVisible() || button != Input.Buttons.LEFT) return false;
        return dragging && activePointer != -1 || dividerAt(localX, localY) >= 0 && axisGesture(deltaX, deltaY);
    }
    @Override public Actor hit(float x, float y, boolean touchable) {
        if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight() || !isVisible() || touchable && getTouchable() == Touchable.disabled) return null;
        if (!disabled && dividerAt(x, y) >= 0) return this;
        return super.hit(x, y, touchable);
    }
    private boolean allVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true;
    }
    private void cancelDrag(boolean cancelTouchFocus) {
        boolean active = activePointer != -1; activePointer = -1; gesturePending = dragging = false; dragFirst = dragSecond = null;
        if (active && cancelTouchFocus && getStage() != null) getStage().cancelTouchFocus(this);
        if (active && ui != null) ui.requestRendering();
    }
    @Override public void setVisible(boolean value) { if (!value) { cancelDrag(true); hoveredDivider = -1; } super.setVisible(value); }
    @Override protected void setStage(Stage stage) { if (getStage() != stage) { cancelDrag(true); hoveredDivider = -1; } super.setStage(stage); }
    @Override protected void setParent(Group parent) { if (getParent() != parent) { cancelDrag(true); hoveredDivider = -1; } super.setParent(parent); }
    @Override public void act(float delta) { if (!allVisible()) cancelDrag(true); super.act(delta); }
    @Override public Cursor.SystemCursor getCursor(Actor hoveredActor) {
        return !disabled && (dragging || hoveredActor == this && hoveredDivider >= 0)
            ? orientation == Orientation.HORIZONTAL ? Cursor.SystemCursor.HorizontalResize : Cursor.SystemCursor.VerticalResize : Cursor.SystemCursor.Arrow;
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        validate(); super.draw(batch, parentAlpha); float alpha = parentAlpha * getColor().a;
        boolean focused = getStage() != null && getStage().getKeyboardFocus() == this;
        for (int i = 0; i + 1 < visible.size; i++) {
            float coordinate = visible.get(i).dividerPosition, thickness = !disabled && (dragging && i == selectedDivider || focused && i == selectedDivider) ? 3 : hoveredDivider == i ? 2 : 1;
            if (orientation == Orientation.HORIZONTAL) ui.renderer().roundRect(batch, getX() + coordinate - thickness * .5f, getY() + bottomPadding(), thickness,
                Math.max(0, getHeight() - topPadding() - bottomPadding()), thickness * .5f, !disabled && focused && i == selectedDivider ? ui.theme().accent : ui.theme().border, alpha);
            else ui.renderer().roundRect(batch, getX() + leftPadding(), getY() + coordinate - thickness * .5f,
                Math.max(0, getWidth() - leftPadding() - rightPadding()), thickness, thickness * .5f, !disabled && focused && i == selectedDivider ? ui.theme().accent : ui.theme().border, alpha);
        }
    }
}
