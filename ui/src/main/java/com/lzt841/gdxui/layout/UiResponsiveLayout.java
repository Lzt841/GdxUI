package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import java.util.List;
import java.util.function.Consumer;

/**
 * Retained pages selected by the highest minimum-width breakpoint that fits.
 * Breakpoints use this actor's outer width in logical Stage units, independent
 * of spacing and font scale. The narrowest page is used below all breakpoints.
 * A cancelled switch is retried only after width/configuration changes or refresh().
 */
public final class UiResponsiveLayout extends UiDeckLayout {
    private final ObjectMap<String, Float> breakpoints = new ObjectMap<String, Float>();
    private List<String> knownKeys;
    private long configuration, attemptedConfiguration = Long.MIN_VALUE;
    private float attemptedWidth = Float.NaN;
    private boolean selecting, previewing;

    public UiResponsiveLayout(UiContext ui) { super(ui); }

    /** Adds a retained page. Minimum widths must be finite, nonnegative and distinct. */
    public UiResponsiveLayout add(String key, float minimumWidth, Actor actor) {
        requireConfigurationMutable(); validMinimum(minimumWidth); synchronizeConfiguration();
        checkDistinct(key, minimumWidth);
        super.add(key, actor);
        breakpoints.put(key, minimumWidth); knownKeys = super.getKeys(); configuration++;
        return this;
    }
    /** Convenience for the zero-width (smallest) page. */
    @Override public UiResponsiveLayout add(String key, Actor actor) { return add(key, 0, actor); }

    public UiResponsiveLayout breakpoint(String key, float minimumWidth) {
        requireConfigurationMutable(); validMinimum(minimumWidth); synchronizeConfiguration();
        Float previous = breakpoints.get(key);
        if (previous == null) throw new IllegalArgumentException("Unknown responsive page key: " + key);
        checkDistinct(key, minimumWidth);
        if (previous != minimumWidth) { breakpoints.put(key, minimumWidth); configuration++; invalidateHierarchy(); ui.requestRendering(); }
        return this;
    }
    public float getBreakpoint(String key) {
        synchronizeConfiguration(); Float value = breakpoints.get(key);
        if (value == null) throw new IllegalArgumentException("Unknown responsive page key: " + key);
        return value;
    }

    /** Re-evaluates even after a previous veto. Returns true only if the active page changed. */
    public boolean refresh() {
        requireConfigurationMutable(); configuration++; return selectPage();
    }
    @Override public UiResponsiveLayout onChange(Consumer<String> listener) { super.onChange(listener); return this; }
    @Override public UiResponsiveLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding affects the page's area, not the outer-width breakpoint. */
    @Override public UiResponsiveLayout pad(float top, float right, float bottom, float left) { super.pad(top, right, bottom, left); return this; }
    @Override public boolean removePage(String key) {
        requireConfigurationMutable(); synchronizeConfiguration();
        if (!breakpoints.containsKey(key)) return false;
        if (key.equals(super.getActiveKey()) && !super.show(bestPage(key))) return false;
        boolean removed = super.removePage(key);
        if (removed) { breakpoints.remove(key); knownKeys = super.getKeys(); configuration++; }
        return removed;
    }
    @Override public boolean clearPages() {
        requireConfigurationMutable();
        boolean cleared = super.clearPages();
        if (cleared) { breakpoints.clear(); knownKeys = super.getKeys(); configuration++; }
        return cleared;
    }

    private void requireConfigurationMutable() {
        if (previewing) throw new IllegalStateException("Do not change breakpoints during ChangeEvent; use onChange after acceptance");
    }
    private static void validMinimum(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Minimum width must be finite and nonnegative");
    }
    private void checkDistinct(String key, float value) {
        for (ObjectMap.Entry<String, Float> entry : breakpoints) {
            if (!entry.key.equals(key) && entry.value == value) throw new IllegalArgumentException("Responsive minimum widths must be distinct");
        }
    }
    private void synchronizeConfiguration() {
        if (breakpoints == null) return;
        List<String> keys = super.getKeys();
        if (keys == knownKeys) return;
        ObjectMap.Keys<String> iterator = breakpoints.keys();
        while (iterator.hasNext) if (!keys.contains(iterator.next())) iterator.remove();
        knownKeys = keys; configuration++;
    }
    private boolean selectPage() {
        if (selecting || breakpoints == null) return false;
        selecting = true;
        try {
            synchronizeConfiguration();
            if (attemptedWidth == getWidth() && attemptedConfiguration == configuration) return false;
            attemptedWidth = getWidth(); attemptedConfiguration = configuration;
            String target = bestPage(null);
            return target != null && super.show(target);
        } finally { selecting = false; }
    }
    private String bestPage(String excluded) {
        String smallest = null, best = null; float lowest = Float.POSITIVE_INFINITY, highest = -1;
        for (ObjectMap.Entry<String, Float> entry : breakpoints) {
            if (entry.key.equals(excluded)) continue;
            float threshold = entry.value;
            if (threshold < lowest) { lowest = threshold; smallest = entry.key; }
            if (threshold <= getWidth() && threshold > highest) { highest = threshold; best = entry.key; }
        }
        return best == null ? smallest : best;
    }

    @Override public boolean fire(Event event) {
        // The inherited deck itself is the public actor, so ancestors see exactly
        // one correctly targeted event and the original focus rollback transaction.
        if (!(event instanceof ChangeListener.ChangeEvent) || event.getTarget() != null && event.getTarget() != this) return super.fire(event);
        boolean previous = previewing; previewing = true;
        try { return super.fire(event); } finally { previewing = previous; }
    }
    @Override public String getActiveKey() { selectPage(); return super.getActiveKey(); }
    @Override public Actor getActivePage() { selectPage(); return super.getActivePage(); }
    @Override public void validate() { selectPage(); super.validate(); }
    @Override public void act(float delta) { selectPage(); super.act(delta); }
    @Override protected void measure() { selectPage(); super.measure(); }
    @Override public void layout() { selectPage(); super.layout(); }
}
