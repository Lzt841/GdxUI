package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;
import java.util.ArrayList;
import java.util.List;

/** Responsive, wrapping key/value details. Keys identify entries and retain insertion order. */
public final class UiDescriptions extends WidgetGroup {
    private final UiContext ui;
    private final List<Entry> entries = new ArrayList<Entry>();
    private int maximumColumns = 2;
    private float minimumColumnWidth = 260, labelWidth = 92, horizontalGap = 24, verticalGap = 16, padding;
    private float measuredHeight;

    public UiDescriptions(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTransform(false);
        setTouchable(Touchable.childrenOnly);
        setWidth(getPrefWidth());
        setHeight(getPrefHeight());
    }

    /** Adds a key or updates its value without changing the entry's position. */
    public UiDescriptions put(String key, String value) {
        String name = clean(key);
        Entry entry = find(name);
        if (entry == null) {
            entry = new Entry(name, clean(value));
            entries.add(entry);
            addActor(entry);
        } else entry.value.setText(value);
        changed();
        return this;
    }

    public UiDescriptions setValue(String key, String value) { return put(key, value); }
    public String getValue(String key) { Entry entry = find(clean(key)); return entry == null ? null : entry.value.getText(); }
    public String getKey(int index) { return entries.get(index).key; }
    public int size() { return entries.size(); }

    /** Returns whether an entry was removed. */
    public boolean remove(String key) {
        Entry entry = find(clean(key));
        if (entry == null) return false;
        entries.remove(entry);
        entry.remove();
        changed();
        return true;
    }

    public UiDescriptions clearEntries() {
        clearChildren();
        return this;
    }

    @Override public boolean removeActor(Actor actor, boolean unfocus) {
        boolean removed = super.removeActor(actor, unfocus);
        if (removed && entries.remove(actor)) changed();
        return removed;
    }
    @Override public void clearChildren(boolean unfocus) {
        super.clearChildren(unfocus);
        entries.clear();
        changed();
    }

    /** Maximum number of columns. The actual count shrinks to fit the available width. */
    public UiDescriptions columns(int value) {
        if (value < 1) throw new IllegalArgumentException("At least one column is required");
        maximumColumns = value; changed(); return this;
    }
    public UiDescriptions minColumnWidth(float value) { minimumColumnWidth = positive(value); changed(); return this; }
    public UiDescriptions labelWidth(float value) { labelWidth = positive(value); changed(); return this; }
    public UiDescriptions gap(float horizontal, float vertical) {
        nonnegative(horizontal); nonnegative(vertical);
        horizontalGap = horizontal; verticalGap = vertical; changed(); return this;
    }
    public UiDescriptions pad(float value) { padding = nonnegative(value); changed(); return this; }
    public int getColumnCount() { return columnsFor(availableWidth()); }
    public int getRowCount() { return (entries.size() + getColumnCount() - 1) / getColumnCount(); }

    private Entry find(String key) {
        for (Entry entry : entries) if (entry.key.equals(key)) return entry;
        return null;
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private float availableWidth() { return Math.max(0, getWidth() - ui.metrics().padding(padding) * 2); }
    private int columnsFor(float width) {
        float gap = ui.metrics().gap(horizontalGap);
        return Math.max(1, Math.min(Math.min(maximumColumns, Math.max(1, entries.size())),
            (int)Math.floor((width + gap) / (minimumColumnWidth + gap))));
    }

    private float measure(boolean place) {
        float pad = ui.metrics().padding(padding), gx = ui.metrics().gap(horizontalGap), gy = ui.metrics().gap(verticalGap);
        float width = availableWidth();
        int columns = columnsFor(width);
        float cellWidth = Math.max(0, (width - gx * (columns - 1)) / columns);
        float top = getHeight() - pad, total = pad * 2;
        for (int first = 0; first < entries.size(); first += columns) {
            float height = 0;
            for (int col = 0; col < columns && first + col < entries.size(); col++) {
                Entry entry = entries.get(first + col);
                entry.setWidth(cellWidth);
                height = Math.max(height, entry.getPrefHeight());
            }
            if (place) for (int col = 0; col < columns && first + col < entries.size(); col++) {
                Entry entry = entries.get(first + col);
                entry.setBounds(pad + col * (cellWidth + gx), top - height, cellWidth, height);
                entry.validate();
            }
            top -= height + gy;
            total += height + (first == 0 ? 0 : gy);
        }
        return total;
    }

    @Override public float getMinWidth() { return 0; }
    @Override public float getPrefWidth() {
        int columns = Math.min(maximumColumns, Math.max(1, entries.size()));
        return minimumColumnWidth * columns + ui.metrics().gap(horizontalGap) * (columns - 1) + ui.metrics().padding(padding) * 2;
    }
    @Override public float getPrefHeight() { return measure(false); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() {
        float height = measure(true);
        if (Math.abs(height - measuredHeight) > .01f) {
            measuredHeight = height;
            if (getParent() instanceof Layout) ((Layout)getParent()).invalidateHierarchy();
        }
    }

    private final class Entry extends WidgetGroup {
        final String key;
        final UiLabel label, value;
        Entry(String key, String text) {
            this.key = key;
            setTransform(false);
            setTouchable(Touchable.disabled);
            label = new UiLabel(ui, key, UiTokens.FONT_LABEL) {
                @Override public void draw(Batch batch, float parentAlpha) { color(ui.theme().muted); super.draw(batch, parentAlpha); }
            }.wrap(true);
            value = new UiLabel(ui, text, UiTokens.FONT_BODY).wrap(true);
            addActor(label); addActor(value);
        }
        private boolean stacked() { return getWidth() < labelWidth + 136 * ui.fonts().getScaleMultiplier(); }
        private float measureEntry(boolean place) {
            float gap = ui.metrics().gap(stacked() ? 4 : 12);
            float keyWidth = stacked() ? getWidth() : Math.min(labelWidth, Math.max(0, getWidth() - gap));
            label.setWidth(Math.max(0, keyWidth));
            value.setWidth(stacked() ? getWidth() : Math.max(0, getWidth() - keyWidth - gap));
            float keyHeight = label.getPrefHeight(), valueHeight = value.getPrefHeight();
            float height = stacked() ? keyHeight + gap + valueHeight : Math.max(keyHeight, valueHeight);
            if (place) {
                label.setBounds(0, getHeight() - keyHeight, label.getWidth(), keyHeight);
                value.setBounds(stacked() ? 0 : keyWidth + gap,
                    getHeight() - (stacked() ? keyHeight + gap : 0) - valueHeight, value.getWidth(), valueHeight);
                label.validate(); value.validate();
            }
            return height;
        }
        @Override public float getMinWidth() { return 0; }
        @Override public float getPrefHeight() { return measureEntry(false); }
        @Override public void layout() { measureEntry(true); }
        @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    }

    private static String clean(String text) { return text == null ? "" : text; }
    private static float positive(float value) {
        if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException("Size must be finite and positive");
        return value;
    }
    private static float nonnegative(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Spacing must be finite and nonnegative");
        return value;
    }
}
