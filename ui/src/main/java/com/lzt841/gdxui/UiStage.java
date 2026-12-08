package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextField;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicBoolean;

/** UI stage with consistent Tab traversal, focus visibility, cursors and shortcuts. */
public class UiStage extends Stage {
    private final UiContext ui;
    private final Thread renderThread = Thread.currentThread();
    private final AtomicBoolean backDispatchPending = new AtomicBoolean();
    private volatile boolean disposed;
    private final Array<UiControl> focusOrder = new Array<UiControl>();
    private final Array<Shortcut> shortcuts = new Array<Shortcut>();
    private final Vector2 pointer = new Vector2();
    private final Rectangle contentBounds = new Rectangle();
    private final Vector2 boundsLower = new Vector2(), boundsUpper = new Vector2();
    private boolean keyboardNavigation;
    private boolean shiftDown;
    private boolean controlDown;
    private boolean metaDown;
    private Cursor.SystemCursor cursor;
    private Actor focusRoot;
    private float uiScale = 1f;
    private float pixelDensity = 1f;
    private WidgetGroup safeContent;
    // Viewports and cameras expose mutable public state. Check their actual
    // projection inputs as well as explicit invalidation, so direct viewport
    // updates do not leave the safe area at a previous size or position.
    private final ContentBoundsState contentBoundsState = new ContentBoundsState();
    private boolean contentBoundsDirty = true;
    private boolean adjustingForKeyboard;
    private Actor unavailableKeyboardFocus;
    private BooleanSupplier backAction;

    /** Content host protected from system bars and cutouts; overlay scrims still cover the whole stage. */
    public WidgetGroup content() {
        if (safeContent == null) {
            safeContent = new WidgetGroup();
            safeContent.setName("safe-area-content");
            safeContent.setTransform(false);
            safeContent.setTouchable(Touchable.childrenOnly);
            addActor(safeContent);
            safeContent.toBack();
            contentBoundsDirty = true;
            updateContentBounds();
        }
        return safeContent;
    }

    /** Safe app area, excluding status/navigation bars and display cutouts. */
    public Rectangle getSafeBounds() { return windowBounds(false, new Rectangle()); }
    public Rectangle getSafeBounds(Rectangle out) { return windowBounds(false, out); }
    /** Usable overlay/caret area, also excluding the portion covered by the soft keyboard. */
    public Rectangle getVisibleBounds() { return windowBounds(true, new Rectangle()); }
    public Rectangle getVisibleBounds(Rectangle out) { return windowBounds(true, out); }

    private Rectangle windowBounds(boolean includeKeyboard, Rectangle out) {
        int width = Gdx.graphics == null ? getViewport().getScreenWidth() : Gdx.graphics.getWidth();
        int height = Gdx.graphics == null ? getViewport().getScreenHeight() : Gdx.graphics.getHeight();
        UiWindowInsets insets = ui.windowInsets();
        if (insets == null) insets = UiWindowInsets.NONE;
        insets.bounds(width, height, includeKeyboard, out);
        Vector2 lower = screenToStageCoordinates(boundsLower.set(out.x, height - out.y));
        Vector2 upper = screenToStageCoordinates(boundsUpper.set(out.x + out.width, height - out.y - out.height));
        float left = Math.max(0, Math.min(lower.x, upper.x));
        float bottom = Math.max(0, Math.min(lower.y, upper.y));
        float right = Math.max(left, Math.min(getWidth(), Math.max(lower.x, upper.x)));
        float top = Math.max(bottom, Math.min(getHeight(), Math.max(lower.y, upper.y)));
        return out.set(left, bottom, right - left, top - bottom);
    }

    private void updateContentBounds() {
        if (safeContent == null) return;
        Viewport viewport = getViewport();
        int width = Gdx.graphics == null ? viewport.getScreenWidth() : Gdx.graphics.getWidth();
        int height = Gdx.graphics == null ? viewport.getScreenHeight() : Gdx.graphics.getHeight();
        UiWindowInsets insets = ui.windowInsets();
        if (contentBoundsDirty || !contentBoundsState.matches(viewport, width, height, insets)) {
            getSafeBounds(contentBounds);
            contentBoundsState.capture(viewport, width, height, insets);
            contentBoundsDirty = false;
        }
        // Reuse the projected rectangle on idle frames. Also restore the
        // framework-owned host if application code changed its bounds directly.
        if (safeContent.getX() == contentBounds.x && safeContent.getY() == contentBounds.y
            && safeContent.getWidth() == contentBounds.width && safeContent.getHeight() == contentBounds.height) return;
        safeContent.setBounds(contentBounds.x, contentBounds.y, contentBounds.width, contentBounds.height);
        safeContent.validate();
    }

    /** Snapshot of the state used by Viewport.unproject and windowBounds. */
    private static final class ContentBoundsState {
        private Viewport viewport;
        private Camera camera;
        private UiWindowInsets insets;
        private int surfaceWidth, surfaceHeight, screenX, screenY, screenWidth, screenHeight;
        private float worldWidth, worldHeight;
        private final float[] inverseProjection = new float[16];

        boolean matches(Viewport value, int width, int height, UiWindowInsets valueInsets) {
            if (viewport != value || camera != value.getCamera() || insets != valueInsets
                || surfaceWidth != width || surfaceHeight != height
                || screenX != value.getScreenX() || screenY != value.getScreenY()
                || screenWidth != value.getScreenWidth() || screenHeight != value.getScreenHeight()
                || worldWidth != value.getWorldWidth() || worldHeight != value.getWorldHeight()) return false;
            float[] current = camera.invProjectionView.val;
            for (int i = 0; i < inverseProjection.length; i++)
                if (inverseProjection[i] != current[i]) return false;
            return true;
        }

        void capture(Viewport value, int width, int height, UiWindowInsets valueInsets) {
            viewport = value; camera = value.getCamera(); insets = valueInsets;
            surfaceWidth = width; surfaceHeight = height;
            screenX = value.getScreenX(); screenY = value.getScreenY();
            screenWidth = value.getScreenWidth(); screenHeight = value.getScreenHeight();
            worldWidth = value.getWorldWidth(); worldHeight = value.getWorldHeight();
            System.arraycopy(camera.invProjectionView.val, 0, inverseProjection, 0, inverseProjection.length);
        }
    }

    void windowInsetsChanged() {
        contentBoundsDirty = true;
        updateContentBounds();
        ui.overlays().resize();
        ensureFocusedControlVisible(ui.keyboardHeight());
    }

    @Override public void act(float delta) {
        ui.refreshPlatformInsets();
        updateContentBounds();
        clearUnavailableFocus();
        super.act(delta);
        // An Action or an application's act() can hide an ordinary ancestor.
        clearUnavailableFocus();
    }

    public UiStage(UiContext ui) { this(ui, new ScreenViewport()); }
    public UiStage(UiContext ui, Viewport viewport) {
        super(viewport);
        this.ui = ui;
        ui.attach(this);
    }

    /**
     * Creates a stage using a caller-owned batch, which this stage does not
     * dispose. The context has the same single-stage lifetime as other constructors.
     */
    public UiStage(UiContext ui, Viewport viewport, Batch batch) {
        super(viewport, batch);
        this.ui = ui;
        ui.attach(this);
    }

    public UiContext context() { return ui; }
    public boolean isKeyboardNavigation() { return keyboardNavigation; }

    /** Sets an application-level back action, reached after visible transient UI and native editing. */
    public UiStage onBack(BooleanSupplier action) { backAction = action; return this; }

    /** Handles one Android system-back or platform-neutral BACK key action. */
    public boolean back() {
        if (disposed) return false;
        // libGDX 1.14's Android predictive-back callback calls the input
        // processor directly from Android's UI thread. Stage and widget state
        // belong to the render thread, so defer that one callback safely.
        if (Thread.currentThread() != renderThread && Gdx.app != null) {
            if (backDispatchPending.compareAndSet(false, true)) {
                Gdx.app.postRunnable(() -> {
                    try { if (!disposed) handleBack(); }
                    finally { backDispatchPending.set(false); }
                });
            }
            return true;
        }
        return handleBack();
    }

    private boolean handleBack() {
        if (disposed) return false;
        clearUnavailableFocus();
        Actor handler = topBackHandler(getRoot());
        if (handler instanceof UiBackHandler && ((UiBackHandler)handler).onBack()) {
            ui.requestRendering();
            return true;
        }
        if (ui.overlays().dismissTop()) return true;
        Actor focus = getKeyboardFocus();
        if (focus != null && ui.textInputAdapter() != null && ui.textInputAdapter().isOpenFor(focus)) {
            ui.closeTextInput(false, null);
            setKeyboardFocus(null);
            ui.requestRendering();
            return true;
        }
        BooleanSupplier action = backAction;
        if (action != null && action.getAsBoolean()) {
            ui.requestRendering();
            return true;
        }
        return false;
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        backAction = null;
        backDispatchPending.set(false);
        super.dispose();
    }

    private static Actor topBackHandler(Actor actor) {
        if (!actor.isVisible()) return null;
        if (actor instanceof Group) {
            Array<Actor> children = ((Group)actor).getChildren();
            for (int i = children.size - 1; i >= 0; i--) {
                Actor match = topBackHandler(children.get(i));
                if (match != null) return match;
            }
        }
        return actor instanceof UiBackHandler ? actor : null;
    }
    public float getUiScale() { return uiScale; }
    /** Physical surface pixels per logical UI unit, independent of the user's UI scale. */
    public float getPixelDensity() { return pixelDensity; }
    public void setPixelDensity(float density) {
        if (!Float.isFinite(density) || density <= 0) throw new IllegalArgumentException("Pixel density must be finite and positive");
        if (pixelDensity == density) return;
        pixelDensity = density;
        setUiScale(uiScale);
    }

    /**
     * Applies a uniform density scale to a ScreenViewport. Screen coordinates,
     * hit testing and widget layout continue to use the same Stage coordinate
     * conversions after resize.
     */
    void setUiScale(float scale) {
        uiScale = scale;
        if (!(getViewport() instanceof ScreenViewport)) return;
        ScreenViewport viewport = (ScreenViewport)getViewport();
        viewport.setUnitsPerPixel(1f / (scale * pixelDensity));
        if (viewport.getScreenWidth() > 0 && viewport.getScreenHeight() > 0) {
            viewport.update(viewport.getScreenWidth(), viewport.getScreenHeight(), true);
            // Modal surfaces are sized in stage units and paint both the card
            // and its dimming mask. Reposition every live overlay against the
            // newly scaled viewport immediately, not on the next OS resize.
            if (ui.overlays() != null) ui.overlays().resize();
            contentBoundsDirty = true;
            updateContentBounds();
        }
        ui.requestRendering();
    }

    @Override public boolean setKeyboardFocus(Actor actor) {
        if (actor != null && !availableFocus(actor)) return false;
        Actor previous = getKeyboardFocus();
        boolean changed = previous != actor;
        boolean accepted = super.setKeyboardFocus(actor);
        if (changed && accepted) ui.closeTextInput(false, actor);
        return accepted;
    }

    private boolean availableFocus(Actor actor) {
        return actor.getStage() == this && actor.ascendantsVisible();
    }

    private void clearUnavailableFocus() {
        Actor keyboard = getKeyboardFocus();
        if (keyboard == null || availableFocus(keyboard)) unavailableKeyboardFocus = null;
        else {
            if (unavailableKeyboardFocus != keyboard) {
                unavailableKeyboardFocus = keyboard;
                if (keyboard instanceof UiControl) ((UiControl)keyboard).cancelInteractionState();
                Actor current = getKeyboardFocus();
                ui.closeTextInput(false, current != keyboard ? current : null);
                cancelTouchFocus(keyboard);
            }
            // Keep the ordinary cancellable focus contract. If a listener
            // vetoes blur, input dispatch below still excludes this actor.
            if (getKeyboardFocus() == keyboard) setKeyboardFocus(null);
        }
        Actor scroll = getScrollFocus();
        if (scroll != null && !availableFocus(scroll)) setScrollFocus(null);
    }

    private boolean keyboardFocusAvailable() {
        Actor focus = getKeyboardFocus();
        return focus == null || availableFocus(focus);
    }

    /** Registers a Ctrl/Cmd shortcut. Return true from callbacks by simply handling here. */
    public void shortcut(int keycode, boolean command, Runnable action) {
        shortcuts.add(new Shortcut(keycode, command, action));
    }

    void setFocusRoot(Actor root) {
        focusRoot = root;
        Actor scroll = getScrollFocus();
        if (scroll != null && root != null && !scroll.isDescendantOf(root)) setScrollFocus(null);
    }
    Actor getFocusRoot() { return focusRoot; }

    @Override public boolean keyDown(int keycode) {
        if (keycode == Input.Keys.BACK) return back();
        clearUnavailableFocus();
        if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shiftDown = true;
        if (keycode == Input.Keys.CONTROL_LEFT || keycode == Input.Keys.CONTROL_RIGHT) controlDown = true;
        if (keycode == Input.Keys.SYM) metaDown = true;
        if (!keyboardFocusAvailable()) return false;
        if (keycode == Input.Keys.TAB) {
            if (!controlDown && !metaDown) {
                for (Actor actor = getKeyboardFocus(); actor != null; actor = actor.getParent()) {
                    if (actor instanceof UiKeyboardCapture && ((UiKeyboardCapture) actor).capturesTab(shiftDown)) {
                        Actor previousFocus = getKeyboardFocus();
                        boolean handled = super.keyDown(keycode);
                        // Captured Tab may move between popup controls or insert editor text.
                        if (getKeyboardFocus() != previousFocus) {
                            keyboardNavigation = true;
                            ui.requestRendering();
                        }
                        return handled;
                    }
                }
            }
            keyboardNavigation = true;
            moveFocus(shiftDown);
            return true;
        }
        // Focused editors get first opportunity to handle their own shortcuts.
        if (super.keyDown(keycode)) return true;
        if (keycode == Input.Keys.ESCAPE && ui.overlays().dismissTop()) return true;
        for (Shortcut shortcut : shortcuts) {
            if (shortcut.key == keycode && shortcut.command == (controlDown || metaDown)) {
                shortcut.action.run();
                return true;
            }
        }
        return false;
    }

    @Override public boolean keyUp(int keycode) {
        clearUnavailableFocus();
        if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shiftDown = false;
        if (keycode == Input.Keys.CONTROL_LEFT || keycode == Input.Keys.CONTROL_RIGHT) controlDown = false;
        if (keycode == Input.Keys.SYM) metaDown = false;
        return keyboardFocusAvailable() && super.keyUp(keycode);
    }

    @Override public boolean keyTyped(char character) {
        clearUnavailableFocus();
        return keyboardFocusAvailable() && super.keyTyped(character);
    }

    public void moveFocus(boolean backwards) {
        focusOrder.clear();
        collect(focusRoot == null ? getRoot() : focusRoot);
        if (focusOrder.size == 0) return;
        int current = focusOrder.indexOf((getKeyboardFocus() instanceof UiControl) ? (UiControl) getKeyboardFocus() : null, true);
        int next = current == -1 ? (backwards ? focusOrder.size - 1 : 0)
            : (current + (backwards ? -1 : 1) + focusOrder.size) % focusOrder.size;
        UiControl target = focusOrder.get(next);
        setKeyboardFocus(target);
        Vector2 point = new Vector2(0, 0);
        for (Actor ancestor = target.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (ancestor instanceof UiScrollPane) {
                UiScrollPane pane = (UiScrollPane) ancestor;
                target.localToActorCoordinates(pane.getActor(), point.set(0, 0));
                pane.scrollTo(point.x, point.y, target.getWidth(), target.getHeight(), false, false);
                pane.updateVisualScroll();
            }
        }
    }

    /** Scrolls nested panes enough to keep the focused text caret above the soft keyboard. */
    void ensureFocusedControlVisible(int keyboardHeightPixels) {
        if (Gdx.graphics == null || adjustingForKeyboard) return;
        if (keyboardHeightPixels <= 0 && !ui.hasPlatformWindowInsets()) return;
        Actor focus = getKeyboardFocus();
        if (!(focus instanceof UiCaretTarget) || !availableFocus(focus)) return;
        adjustingForKeyboard = true;
        try {
            Rectangle visible = getVisibleBounds();
            float safeBottom = visible.y + Math.min(8, visible.height * .1f);
            float revealBottom = focusRevealBottom(focus, visible.height);
            for (Actor ancestor = focus.getParent(); ancestor != null && revealBottom < safeBottom; ancestor = ancestor.getParent()) {
                if (!(ancestor instanceof UiScrollPane)) continue;
                UiScrollPane pane = (UiScrollPane) ancestor;
                pane.validate();
                Vector2 origin = pane.localToStageCoordinates(new Vector2(0, 0));
                Vector2 unitUp = pane.localToStageCoordinates(new Vector2(0, 1));
                float stagePerLocal = Math.max(.0001f, unitUp.dst(origin));
                float overlap = safeBottom - revealBottom;
                float oldScroll = pane.getScrollY();
                pane.setScrollY(oldScroll + overlap / stagePerLocal);
                pane.updateVisualScroll();
                float moved = (pane.getScrollY() - oldScroll) * stagePerLocal;
                if (moved > 0) {
                    revealBottom = focusRevealBottom(focus, visible.height);
                    ui.requestRendering();
                }
            }
        } finally { adjustingForKeyboard = false; }
    }

    private float focusRevealBottom(Actor focus, float visibleHeight) {
        float bottom = ((UiCaretTarget) focus).getCaretBounds().y;
        if (focus instanceof UiTextField) {
            Vector2 lower = focus.localToStageCoordinates(new Vector2(0, 0));
            Vector2 upper = focus.localToStageCoordinates(new Vector2(0, focus.getHeight()));
            // Reveal the complete single-line editor, including its lower
            // border. Very tall custom editors still use caret-only avoidance.
            if (Math.abs(upper.y - lower.y) <= visibleHeight * .5f)
                bottom = Math.min(bottom, Math.min(lower.y, upper.y));
        }
        return bottom;
    }

    /** Call after an intentional caret move or edit, rather than during an ordinary document pan. */
    public void ensureFocusedControlVisible() { ensureFocusedControlVisible(ui.keyboardHeight()); }

    private void collect(Actor actor) {
        if (!actor.isVisible() || actor.getTouchable() == Touchable.disabled) return;
        if (actor instanceof UiControl && ((UiControl) actor).isFocusable()) focusOrder.add((UiControl) actor);
        if (actor instanceof Group) for (Actor child : ((Group) actor).getChildren()) collect(child);
    }

    @Override public boolean touchDown(int screenX, int screenY, int pointerIndex, int button) {
        keyboardNavigation = false;
        screenToStageCoordinates(pointer.set(screenX, screenY));
        updateScrollFocus(hit(pointer.x, pointer.y, true));
        return super.touchDown(screenX, screenY, pointerIndex, button);
    }

    @Override public boolean mouseMoved(int screenX, int screenY) {
        boolean handled = super.mouseMoved(screenX, screenY);
        screenToStageCoordinates(pointer.set(screenX, screenY));
        Actor hovered = hit(pointer.x, pointer.y, true);
        Cursor.SystemCursor next = Cursor.SystemCursor.Arrow;
        for (Actor actor = hovered; actor != null; actor = actor.getParent()) {
            if (actor instanceof UiCursorTarget) { next = ((UiCursorTarget) actor).getCursor(hovered); break; }
            if (actor instanceof UiControl) { next = ((UiControl) actor).getCursor(); break; }
        }
        if (next != cursor) {
            cursor = next;
            try { Gdx.graphics.setSystemCursor(next); } catch (UnsupportedOperationException ignored) { }
        }
        updateScrollFocus(hovered);
        return handled;
    }

    private void updateScrollFocus(Actor hovered) {
        Actor target = null;
        // An empty backdrop or an unrelated control clears the old wheel
        // owner; retaining it can scroll a document behind an open dialog.
        for (Actor actor = hovered; actor != null; actor = actor.getParent()) {
            if (actor instanceof UiScrollTarget) { target = ((UiScrollTarget) actor).getScrollTarget(); break; }
            if (actor instanceof UiScrollPane) { target = actor; break; }
        }
        setScrollFocus(target);
    }

    /** Clears sticky modifier/pressed state when the operating system suspends the window. */
    public void cancelInteraction() {
        shiftDown = controlDown = metaDown = false;
        cancelTouchFocus();
        setKeyboardFocus(null);
    }

    private static final class Shortcut {
        final int key;
        final boolean command;
        final Runnable action;
        Shortcut(int key, boolean command, Runnable action) { this.key = key; this.command = command; this.action = action; }
    }
}
