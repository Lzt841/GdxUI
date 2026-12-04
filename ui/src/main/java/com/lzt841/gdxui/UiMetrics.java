package com.lzt841.gdxui;

import com.badlogic.gdx.scenes.scene2d.ui.Table;

/**
 * Application-wide UI scale settings. The stage scale changes the logical pixel
 * density for every control, layout, hit target and canvas; font scale can be
 * tuned independently. Spacing helpers are provided for application layouts.
 */
public final class UiMetrics {
    interface Listener {
        void uiScaleChanged(float scale);
        void fontScaleChanged(float scale);
        void spacingChanged();
    }

    private final Listener listener;
    private float uiScale = 1f;
    private float fontScale = 1f;
    private float spacingScale = 1f;
    private float paddingScale = 1f;
    private float marginScale = 1f;

    UiMetrics(Listener listener) {
        this.listener = listener;
    }

    /** Uniformly scales controls, typography, spacing, gestures and hit targets. */
    public float getUiScale() { return uiScale; }
    public float getScale() { return uiScale; }
    public void setScale(float value) { setUiScale(value); }
    public void setUiScale(float value) {
        float next = clamp(value, .65f, 2.5f);
        if (Math.abs(next - uiScale) < .0001f) return;
        uiScale = next;
        if (listener != null) listener.uiScaleChanged(next);
    }

    /** Additional font-only multiplier, applied to all UiFonts measurements and draws. */
    public float getFontScale() { return fontScale; }
    public void setFontScale(float value) {
        float next = clamp(value, .75f, 2f);
        if (Math.abs(next - fontScale) < .0001f) return;
        fontScale = next;
        if (listener != null) listener.fontScaleChanged(next);
    }

    /** Independent multiplier for application-authored Table padding and control insets. */
    public float getPaddingScale() { return paddingScale; }
    public void setPaddingScale(float value) {
        float next = clamp(value, .5f, 2.5f);
        if (Math.abs(next - paddingScale) < .0001f) return;
        paddingScale = next;
        if (listener != null) listener.spacingChanged();
    }

    /** Independent multiplier for application-authored outer margins. */
    public float getMarginScale() { return marginScale; }
    public void setMarginScale(float value) {
        float next = clamp(value, .5f, 2.5f);
        if (Math.abs(next - marginScale) < .0001f) return;
        marginScale = next;
        if (listener != null) listener.spacingChanged();
    }

    /** Spacing multiplier for application-authored Table padding and gaps. */
    public float getSpacingScale() { return spacingScale; }
    public void setSpacingScale(float value) {
        float next = clamp(value, .5f, 2.5f);
        if (Math.abs(next - spacingScale) < .0001f) return;
        spacingScale = next;
        if (listener != null) listener.spacingChanged();
    }
    public void setDensity(float value) { setSpacingScale(value); }
    public float space(float value) { return value * spacingScale; }
    public float padding(float value) { return value * spacingScale * paddingScale; }
    public float margin(float value) { return value * spacingScale * marginScale; }
    public float gap(float value) { return space(value); }

    /** Applies the shared spacing token to all four sides of an application layout. */
    public Table padding(Table table, float all) {
        if (table == null) throw new IllegalArgumentException("Table is required");
        table.pad(padding(all));
        return table;
    }

    /** Applies shared spacing tokens to the four layout edges in top/right/bottom/left order. */
    public Table padding(Table table, float top, float right, float bottom, float left) {
        if (table == null) throw new IllegalArgumentException("Table is required");
        table.pad(padding(top), padding(right), padding(bottom), padding(left));
        return table;
    }

    /** Adds a shared horizontal gap to a row and returns its layout for chaining. */
    public Table gapAfter(Table table, float value) {
        if (table == null) throw new IllegalArgumentException("Table is required");
        table.add().width(gap(value));
        return table;
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) throw new IllegalArgumentException("Scale must be finite");
        return Math.max(min, Math.min(max, value));
    }
}
