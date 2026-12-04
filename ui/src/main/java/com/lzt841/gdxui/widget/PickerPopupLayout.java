package com.lzt841.gdxui.widget;

/** Scrollable popup geometry kept independent of a Stage or graphics context. */
final class PickerPopupLayout {
    static final float TOUCH = 44, MARGIN = 8, NAV_HEIGHT = 52;
    float panelX, panelY, panelWidth, panelHeight;
    float viewX, viewY, viewWidth, viewHeight;
    float contentWidth, contentHeight, scrollX, scrollY;
    boolean scrolling;

    void layout(float stageWidth, float stageHeight, float width, float height,
                float anchorX, float anchorY, float anchorHeight, boolean centered) {
        contentWidth = Math.max(1, width); contentHeight = Math.max(1, height);
        panelWidth = Math.min(contentWidth, Math.max(1, stageWidth - MARGIN * 2));
        float availableHeight = Math.max(1, stageHeight - MARGIN * 2);
        scrolling = contentWidth > panelWidth || contentHeight > availableHeight;
        panelHeight = Math.min(contentHeight + (scrolling ? NAV_HEIGHT : 0), availableHeight);
        panelX = centered ? (stageWidth - panelWidth) * .5f
            : clamp(anchorX, MARGIN, Math.max(MARGIN, stageWidth - panelWidth - MARGIN));
        float below = anchorY - panelHeight - 7;
        panelY = centered ? (stageHeight - panelHeight) * .5f
            : clamp(below >= MARGIN ? below : anchorY + anchorHeight + 7,
                MARGIN, Math.max(MARGIN, stageHeight - panelHeight - MARGIN));
        viewX = panelX; viewY = panelY + (scrolling ? NAV_HEIGHT : 0);
        viewWidth = panelWidth; viewHeight = Math.max(1, panelHeight - (scrolling ? NAV_HEIGHT : 0));
        scroll(0, 0);
    }

    float contentX() { return viewX - scrollX; }
    float contentY() { return viewY + viewHeight - contentHeight + scrollY; }
    float maxScrollX() { return Math.max(0, contentWidth - viewWidth); }
    float maxScrollY() { return Math.max(0, contentHeight - viewHeight); }
    boolean containsPanel(float x, float y) {
        return x >= panelX && x < panelX + panelWidth && y >= panelY && y < panelY + panelHeight;
    }
    boolean containsView(float x, float y) {
        return x >= viewX && x < viewX + viewWidth && y >= viewY && y < viewY + viewHeight;
    }
    void scroll(float dx, float dy) {
        scrollX = clamp(scrollX + dx, 0, maxScrollX());
        scrollY = clamp(scrollY + dy, 0, maxScrollY());
    }
    /** Returns true for the fixed navigation strip, including its inactive gaps. */
    boolean navigate(float x, float y) {
        if (!scrolling || x < panelX || x >= panelX + panelWidth || y < panelY || y >= viewY) return false;
        int action = (int)((x - panelX - (panelWidth - 4 * TOUCH) * .5f) / TOUCH);
        if (x >= panelX + (panelWidth - 4 * TOUCH) * .5f && action >= 0 && action < 4) {
            float verticalPage = Math.max(TOUCH, viewHeight - TOUCH);
            float horizontalPage = Math.max(TOUCH, viewWidth - TOUCH);
            if (action == 0) scroll(-horizontalPage, 0);
            else if (action == 1) scroll(0, -verticalPage);
            else if (action == 2) scroll(0, verticalPage);
            else scroll(horizontalPage, 0);
        }
        return true;
    }
    void reveal(float left, float bottom, float width, float height) {
        if (left < scrollX) scrollX = left;
        else if (left + width > scrollX + viewWidth) scrollX = left + width - viewWidth;
        float visibleBottom = contentHeight - scrollY - viewHeight;
        if (bottom < visibleBottom) scrollY = contentHeight - viewHeight - bottom;
        else if (bottom + height > contentHeight - scrollY) scrollY = contentHeight - bottom - height;
        scroll(0, 0);
    }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}
