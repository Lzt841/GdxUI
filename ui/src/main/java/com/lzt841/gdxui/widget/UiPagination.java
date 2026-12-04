package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import java.util.function.Consumer;

/** Compact page navigation with previous/next buttons and collapsed page ranges. */
public class UiPagination extends UiControl {
    private static final int ELLIPSIS = -1;
    private static final int PREVIOUS = -2;
    private static final int NEXT = -3;
    private static final float BUTTON_WIDTH = 32f;
    private static final float BUTTON_HEIGHT = UiTokens.HEIGHT_CONTROL_COMPACT;
    private static final float GAP = 4f;

    private int pageCount;
    private int currentPage;
    private int activePointer = -1;
    private int pressedTarget;
    private int releasedTarget;
    private boolean pointerReleaseReady;
    private boolean activationValid;
    private int hoveredTarget;
    private float[] targetLeft = new float[0];
    private float[] targetWidth = new float[0];
    private int[] targets = new int[0];
    private float cachedLayoutWidth = Float.NaN;
    private long cachedFontGeneration = Long.MIN_VALUE;
    private int cachedPageCount = -1, cachedCurrentPage = -1;
    private Consumer<Integer> change;

    public UiPagination(UiContext ui, int pageCount) {
        super(ui);
        if (pageCount < 0) throw new IllegalArgumentException("Page count cannot be negative");
        this.pageCount = pageCount;
        currentPage = pageCount == 0 ? 0 : 1;
        updateAccessibleName();
        setSize(getPrefWidth(), getPrefHeight());
        layoutTargets();
        addCaptureListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || isDisabled() || activePointer != -1) return false;
                activePointer = pointer;
                pressedTarget = targetAt(x);
                releasedTarget = pressedTarget;
                pointerReleaseReady = false;
                // Keep capture touch focus: Stage delivers touch-up directly
                // to its listeners, without another capture/bubble traversal.
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer == activePointer) releasedTarget = targetAt(x);
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                releasedTarget = event.isTouchFocusCancel() ? 0 : targetAt(x);
                pointerReleaseReady = true;
            }
        });
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                // Register cleanup even for a gap, disabled arrow or current
                // page, where activation does not change the page layout.
                return !isDisabled() && button == Input.Buttons.LEFT && pointer == activePointer;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                activePointer = -1;
                pressedTarget = releasedTarget = 0;
                pointerReleaseReady = false;
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                int next = targetAt(x);
                if (hoveredTarget != next) { hoveredTarget = next; ui.requestRendering(); }
                return false;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (hoveredTarget != 0) { hoveredTarget = 0; ui.requestRendering(); }
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled() || pageCount <= 0 || !isFocused()) return false;
                if (keycode == Input.Keys.LEFT || keycode == Input.Keys.PAGE_UP) { stepPage(-1); return true; }
                if (keycode == Input.Keys.RIGHT || keycode == Input.Keys.PAGE_DOWN) { stepPage(1); return true; }
                if (keycode == Input.Keys.HOME) { setCurrentPage(1); return true; }
                if (keycode == Input.Keys.END) { setCurrentPage(pageCount); return true; }
                return false;
            }
            @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                if (isDisabled() || pageCount <= 0 || !isFocused()) return false;
                float amount = Math.abs(amountX) > Math.abs(amountY) ? amountX : amountY;
                if (amount == 0) return false;
                int next = pageAfterStep(currentPage, pageCount, amount > 0 ? 1 : -1);
                if (next == currentPage) return false;
                setCurrentPage(next);
                event.cancel();
                return true;
            }
        });
    }

    public int getPageCount() { return pageCount; }
    public int getCurrentPage() { return currentPage; }
    public UiPagination onChange(Consumer<Integer> listener) { change = listener; return this; }

    /** Sets the page count. A current page beyond the new end is clamped automatically. */
    public UiPagination setPageCount(int count) {
        if (count < 0) throw new IllegalArgumentException("Page count cannot be negative");
        cancelPointerGesture();
        int previous = currentPage;
        pageCount = count;
        currentPage = count == 0 ? 0 : MathUtils.clamp(currentPage == 0 ? 1 : currentPage, 1, count);
        if (previous != currentPage && change != null) change.accept(currentPage);
        updateAccessibleName();
        activationValid = false;
        invalidateHierarchy();
        layoutTargets();
        ui.requestRendering();
        return this;
    }

    /** Selects a one-based page, or page zero when the page count is zero. */
    public UiPagination setCurrentPage(int page) {
        if (pageCount == 0) {
            if (page != 0) throw new IllegalArgumentException("There are no pages to select");
            return this;
        }
        if (page < 1 || page > pageCount) throw new IllegalArgumentException("Page must be between 1 and " + pageCount);
        int previous = currentPage;
        currentPage = page;
        updateAfterChange(previous);
        return this;
    }

    private void updateAfterChange(int previous) {
        if (previous == currentPage) return;
        cancelPointerGesture();
        if (change != null) change.accept(currentPage);
        updateAccessibleName();
        layoutTargets();
        invalidateHierarchy();
        ui.requestRendering();
    }

    private void updateAccessibleName() {
        accessibleName(pageCount == 0 ? "Pagination, no pages" : "Pagination, page " + currentPage + " of " + pageCount);
    }

    private void activateTarget(int target) {
        if (!isClickableTarget(target, currentPage, pageCount) || isDisabled()) return;
        if (target == PREVIOUS) setCurrentPage(currentPage - 1);
        else if (target == NEXT) setCurrentPage(currentPage + 1);
        else if (target > 0) setCurrentPage(target);
        activationValid = !isDisabled();
    }

    private void stepPage(int direction) {
        int next = pageAfterStep(currentPage, pageCount, direction);
        if (next != currentPage) setCurrentPage(next);
    }

    private void cancelPointerGesture() {
        activePointer = -1;
        pressedTarget = releasedTarget = 0;
        pointerReleaseReady = false;
    }

    @Override protected void activated() {
        activationValid = false;
        if (pointerReleaseReady) activateTarget(targetAfterRelease(pressedTarget, releasedTarget, currentPage, pageCount));
    }
    @Override protected boolean shouldInvokeClickCallback() { return activationValid; }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override public void setDisabled(boolean disabled) {
        super.setDisabled(disabled);
        if (disabled) {
            cancelPointerGesture();
            activationValid = false;
            hoveredTarget = 0;
        }
    }
    @Override protected void interactionCancelled() { cancelPointerGesture(); activationValid = false; hoveredTarget = 0; }
    @Override public float getMinWidth() { return BUTTON_WIDTH * 3 + GAP * 2; }
    @Override public float getPrefHeight() { return buttonHeight(); }
    private float buttonHeight() { return Math.max(BUTTON_HEIGHT, UiTokens.FONT_LABEL * ui.fonts().getScaleMultiplier() * 1.45f + 10); }
    @Override public float getPrefWidth() {
        int count = pageTargets(currentPage, pageCount).length + 2;
        return count * preferredButtonWidth() + (count - 1) * GAP;
    }
    @Override protected void sizeChanged() { super.sizeChanged(); layoutTargets(); }

    private float preferredButtonWidth() {
        float width = BUTTON_WIDTH;
        for (int page : pageTargets(currentPage, pageCount)) {
            if (page > 0) width = Math.max(width, ui.fonts().mediumWidth(Integer.toString(page), UiTokens.FONT_LABEL) + 12);
            else if (page == ELLIPSIS) width = Math.max(width, ui.fonts().width("…", UiTokens.FONT_BODY) + 12);
        }
        return width;
    }

    private void layoutTargets() {
        if (cachedLayoutWidth == getWidth() && cachedFontGeneration == ui.fonts().generation()
            && cachedPageCount == pageCount && cachedCurrentPage == currentPage) return;
        float preferredWidth = preferredButtonWidth();
        int[] pages = compactPageTargets(currentPage, pageCount, getWidth(), preferredWidth);
        int count = pages.length + 2;
        targets = new int[count]; targetLeft = new float[count]; targetWidth = new float[count];
        targets[0] = PREVIOUS;
        System.arraycopy(pages, 0, targets, 1, pages.length);
        targets[count - 1] = NEXT;
        float gap = Math.min(GAP, count <= 1 ? 0 : getWidth() / (count - 1));
        float unit = Math.max(0, Math.min(preferredWidth, (getWidth() - gap * (count - 1)) / Math.max(1, count)));
        float x = 0;
        for (int i = 0; i < count; i++) { targetLeft[i] = x; targetWidth[i] = unit; x += unit + gap; }
        cachedLayoutWidth = getWidth(); cachedFontGeneration = ui.fonts().generation();
        cachedPageCount = pageCount; cachedCurrentPage = currentPage;
    }

    private int targetAt(float x) {
        layoutTargets();
        return targetAt(x, targetLeft, targetWidth, targets, currentPage, pageCount);
    }

    static int targetAt(float x, float[] left, float[] width, int[] targets, int currentPage, int pageCount) {
        if (left == null || width == null || targets == null || left.length != width.length || left.length != targets.length)
            return 0;
        for (int i = 0; i < left.length; i++) {
            if (width[i] > 0 && x >= left[i] && x < left[i] + width[i]) {
                return isClickableTarget(targets[i], currentPage, pageCount) ? targets[i] : 0;
            }
        }
        return 0;
    }

    static boolean isClickableTarget(int target, int currentPage, int pageCount) {
        if (target > 0) return pageCount > 0 && target <= pageCount;
        if (target == PREVIOUS) return pageCount > 0 && currentPage > 1;
        if (target == NEXT) return pageCount > 0 && currentPage < pageCount;
        return false;
    }

    static int targetAfterRelease(int pressed, int released, int currentPage, int pageCount) {
        return pressed == released && isClickableTarget(released, currentPage, pageCount) ? released : 0;
    }

    static int pageAfterStep(int currentPage, int pageCount, int direction) {
        if (pageCount <= 0) return 0;
        int current = MathUtils.clamp(currentPage, 1, pageCount);
        if (direction == 0) return current;
        return MathUtils.clamp(current + (direction > 0 ? 1 : -1), 1, pageCount);
    }

    static int[] pageTargets(int currentPage, int pageCount) {
        if (pageCount <= 0) return new int[0];
        int current = MathUtils.clamp(currentPage, 1, pageCount);
        if (pageCount <= 7) {
            int[] pages = new int[pageCount];
            for (int i = 0; i < pageCount; i++) pages[i] = i + 1;
            return pages;
        }
        if (current <= 4) return new int[] {1, 2, 3, 4, 5, ELLIPSIS, pageCount};
        if (current >= pageCount - 3) return new int[] {1, ELLIPSIS, pageCount - 4, pageCount - 3, pageCount - 2, pageCount - 1, pageCount};
        return new int[] {1, ELLIPSIS, current - 1, current, current + 1, ELLIPSIS, pageCount};
    }

    /** Retains usable previous/current/next targets instead of crushing every page into a narrow strip. */
    static int[] compactPageTargets(int currentPage, int pageCount, float width, float buttonWidth) {
        int[] full = pageTargets(currentPage, pageCount);
        if (pageCount <= 0 || width >= (full.length + 2) * buttonWidth + (full.length + 1) * GAP) return full;
        int current = MathUtils.clamp(currentPage, 1, pageCount);
        if (width < 7 * buttonWidth + 6 * GAP) return new int[] {current};
        java.util.ArrayList<Integer> pages = new java.util.ArrayList<Integer>();
        pages.add(1);
        if (current > 2) pages.add(ELLIPSIS);
        if (current > 1 && current < pageCount) pages.add(current);
        if (current < pageCount - 1) pages.add(ELLIPSIS);
        if (pageCount > 1) pages.add(pageCount);
        int[] result = new int[pages.size()];
        for (int i = 0; i < result.length; i++) result[i] = pages.get(i);
        return result;
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        layoutTargets();
        float alpha = WidgetSupport.alpha(this, parentAlpha) * (isDisabled() ? .43f : 1);
        float buttonHeight = Math.min(getHeight(), buttonHeight());
        float y = getY() + (getHeight() - buttonHeight) * .5f;
        for (int i = 0; i < targets.length; i++) {
            int target = targets[i];
            float x = getX() + targetLeft[i], width = targetWidth[i];
            boolean current = target > 0 && target == currentPage;
            boolean unavailable = !isClickableTarget(target, currentPage, pageCount)
                && (target == PREVIOUS || target == NEXT);
            boolean highlighted = target != ELLIPSIS && (hoveredTarget == target || (pointerReleaseReady && pressedTarget == target));
            if (current) {
                ui.renderer().roundRect(batch, x, y, width, buttonHeight, 6, ui.theme().accent, alpha);
            } else if (highlighted && !unavailable && !isDisabled()) {
                ui.renderer().roundRect(batch, x, y, width, buttonHeight, 6, ui.theme().hover, alpha);
            }
            if (target == PREVIOUS || target == NEXT) {
                UiIcon icon = target == PREVIOUS ? UiIcon.CHEVRON_LEFT : UiIcon.CHEVRON_RIGHT;
                Color color = unavailable ? ui.theme().subtle : current ? Color.WHITE : ui.theme().muted;
                float iconSize = Math.max(0, Math.min(16, Math.min(width - 4, buttonHeight - 4)));
                if (iconSize > 0) ui.renderer().icon(batch, icon, x + (width - iconSize) * .5f, y + (buttonHeight - iconSize) * .5f, iconSize, color, alpha);
            } else if (target == ELLIPSIS) {
                float textWidth = ui.fonts().width("…", UiTokens.FONT_BODY);
                ui.fonts().draw(batch, "…", x + (width - textWidth) * .5f,
                    ui.fonts().centeredBaseline(y, buttonHeight, UiTokens.FONT_BODY), UiTokens.FONT_BODY, ui.theme().muted, alpha);
            } else {
                String label = WidgetSupport.ellipsisMedium(ui, Integer.toString(target), UiTokens.FONT_LABEL, Math.max(0, width - 4));
                Color color = current ? Color.WHITE : ui.theme().text;
                float textWidth = ui.fonts().mediumWidth(label, UiTokens.FONT_LABEL);
                ui.fonts().drawMedium(batch, label, x + (width - textWidth) * .5f,
                    ui.fonts().centeredMediumBaseline(y, buttonHeight, UiTokens.FONT_LABEL), UiTokens.FONT_LABEL, color, alpha);
            }
        }
        drawFocus(batch, alpha, 6);
    }
}
