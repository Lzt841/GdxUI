package com.lzt841.gdxui;

import com.badlogic.gdx.math.Rectangle;

/** Pixels obscured inside the actual rendering surface, not the enclosing native window. */
public final class UiWindowInsets {
    public static final UiWindowInsets NONE = new UiWindowInsets(0, 0, 0, 0, 0);
    public final int left, top, right, bottom, keyboardBottom;

    public UiWindowInsets(int left, int top, int right, int bottom, int keyboardBottom) {
        this.left = Math.max(0, left); this.top = Math.max(0, top);
        this.right = Math.max(0, right); this.bottom = Math.max(0, bottom);
        this.keyboardBottom = Math.max(0, keyboardBottom);
    }

    /** Bottom-left pixel bounds; navigation bars and the IME overlap rather than add. */
    public Rectangle bounds(int width, int height, boolean includeKeyboard, Rectangle out) {
        float x = Math.min(Math.max(0, width), left);
        float y = Math.min(Math.max(0, height), includeKeyboard ? Math.max(bottom, keyboardBottom) : bottom);
        float endX = Math.max(x, Math.max(0, width) - right);
        float endY = Math.max(y, Math.max(0, height) - top);
        return out.set(x, y, endX - x, endY - y);
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof UiWindowInsets)) return false;
        UiWindowInsets value = (UiWindowInsets)other;
        return left == value.left && top == value.top && right == value.right
            && bottom == value.bottom && keyboardBottom == value.keyboardBottom;
    }

    @Override public int hashCode() {
        int result = left; result = result * 31 + top; result = result * 31 + right;
        result = result * 31 + bottom; return result * 31 + keyboardBottom;
    }
}
