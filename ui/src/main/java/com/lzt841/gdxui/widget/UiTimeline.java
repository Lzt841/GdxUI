package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.text.UiLineBreaker;

import java.util.ArrayList;
import java.util.List;

/** A vertical event history with optional time and semantic status colors. */
public final class UiTimeline extends Widget {
    private static final float MARKER_X = 10;
    private static final float CONTENT_X = 29;
    private static final float TITLE_SIZE = UiTokens.FONT_BODY;
    private static final float DETAIL_SIZE = UiTokens.FONT_CAPTION;
    private static final float EVENT_GAP = 18;
    private final UiContext ui;
    private final List<Event> events = new ArrayList<Event>();
    private float cachedWidth = -1, cachedHeight;
    private long cachedFontGeneration = Long.MIN_VALUE;
    private boolean layoutDirty = true;
    private float[] eventOffsets = new float[0];
    private final Vector2 cullPoint = new Vector2();
    private boolean viewportCullingEnabled = true;

    public UiTimeline(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        setTouchable(Touchable.disabled);
        setSize(getPrefWidth(), getPrefHeight());
    }

    public UiTimeline addEvent(String title) { return addEvent(null, title, null, UiBadge.Tone.ACCENT); }
    public UiTimeline addEvent(String time, String title) { return addEvent(time, title, null, UiBadge.Tone.ACCENT); }

    /** Appends a dated event. A null time or description leaves that line out. */
    public UiTimeline addEvent(String time, String title, String description, UiBadge.Tone tone) {
        events.add(new Event(clean(time), clean(title), clean(description), tone == null ? UiBadge.Tone.ACCENT : tone));
        layoutDirty = true;
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    public int getEventCount() { return events.size(); }
    public UiTimeline clearEvents() { events.clear(); layoutDirty = true; invalidateHierarchy(); ui.requestRendering(); return this; }
    /** Disables viewport optimization for custom overflow drawing or diagnostic comparisons. */
    public void setViewportCullingEnabled(boolean enabled) {
        if (viewportCullingEnabled == enabled) return;
        viewportCullingEnabled = enabled; ui.requestRendering();
    }
    public boolean isViewportCullingEnabled() { return viewportCullingEnabled; }

    private static String clean(String text) { return text == null ? "" : text; }

    private float contentWidth() { return Math.max(1, (getWidth() > 0 ? getWidth() : getPrefWidth()) - CONTENT_X - 4); }
    private float titleHeight() { return Math.max(18, TITLE_SIZE * ui.fonts().getScaleMultiplier() * 1.45f); }
    private float detailHeight() { return Math.max(15, DETAIL_SIZE * ui.fonts().getScaleMultiplier() * 1.4f); }
    private void ensureEventLayout() {
        float width = contentWidth();
        long generation = ui.fonts().generation();
        if (!layoutDirty && cachedWidth == width && cachedFontGeneration == generation) return;
        if (eventOffsets.length != events.size()) eventOffsets = new float[events.size()];
        cachedHeight = 0;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            eventOffsets[i] = cachedHeight;
            event.lines = event.description.isEmpty() ? new String[0]
                : UiLineBreaker.wrap(ui, event.description, DETAIL_SIZE, width, false);
            event.height = titleHeight() + (event.time.isEmpty() ? 0 : detailHeight())
                + (event.lines.length == 0 ? 0 : 4 + event.lines.length * detailHeight());
            cachedHeight += event.height;
            if (i < events.size() - 1) cachedHeight += EVENT_GAP;
        }
        cachedWidth = width;
        cachedFontGeneration = ui.fonts().generation();
        layoutDirty = false;
    }

    @Override public float getPrefWidth() { return 280; }
    @Override public float getPrefHeight() { ensureEventLayout(); return Math.max(24, cachedHeight); }
    @Override protected void sizeChanged() {
        super.sizeChanged();
        // A Table can assign width after caching our old wrapped height.
        // Notify its hierarchy only for width changes, never height changes.
        if (cachedWidth != contentWidth()) { layoutDirty = true; invalidateHierarchy(); }
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        if (events.isEmpty()) return;
        ensureEventLayout();
        float visibleBottom = 0, visibleTop = getHeight();
        boolean constrained = false;
        for (Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (!viewportCullingEnabled || !(parent instanceof UiScrollPane)) continue;
            constrained = true;
            float bottom = Float.POSITIVE_INFINITY, top = Float.NEGATIVE_INFINITY;
            // All four corners keep this conservative for rotated/scaled
            // content as well as the usual translation-only UI hierarchy.
            for (int corner = 0; corner < 4; corner++) {
                parent.localToActorCoordinates(this, cullPoint.set((corner & 1) == 0 ? 0 : parent.getWidth(),
                    (corner & 2) == 0 ? 0 : parent.getHeight()));
                bottom = Math.min(bottom, cullPoint.y); top = Math.max(top, cullPoint.y);
            }
            visibleBottom = Math.max(visibleBottom, bottom);
            visibleTop = Math.min(visibleTop, top);
        }
        if (visibleBottom > visibleTop) return;
        int firstEvent = constrained ? firstVisibleEvent(visibleTop) : 0;
        int lastEvent = constrained ? lastVisibleEvent(visibleBottom) : events.size();
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        float markerCenterX = getX() + MARKER_X;
        for (int i = firstEvent; i < lastEvent; i++) {
            Event event = events.get(i);
            float height = event.height;
            // Use the same retained coordinate with culling on and off. A
            // running subtraction accumulates frame-position-dependent error
            // before reaching a distant viewport in a very long timeline.
            float eventTop = getY() + getHeight() - eventOffsets[i];
            float centerY = eventTop - titleHeight() * .5f;
            if (i < events.size() - 1) {
                float nextCenterY = eventTop - height - EVENT_GAP - titleHeight() * .5f;
                ui.renderer().line(batch, markerCenterX, centerY - 6, markerCenterX, nextCenterY + 6,
                    1, ui.theme().border, alpha);
            }
            Color tone = toneColor(event.tone);
            ui.renderer().roundRect(batch, markerCenterX - 6, centerY - 6, 12, 12, 6, ui.theme().surface, alpha);
            ui.renderer().border(batch, markerCenterX - 6, centerY - 6, 12, 12, 6, 2, tone, alpha);
            ui.renderer().roundRect(batch, markerCenterX - 2, centerY - 2, 4, 4, 2, tone, alpha);

            float textX = getX() + CONTENT_X;
            float titleBoxY = eventTop - titleHeight();
            ui.fonts().drawMedium(batch, WidgetSupport.ellipsisMedium(ui, event.title, TITLE_SIZE, contentWidth()),
                textX, ui.fonts().centeredMediumBaseline(titleBoxY, titleHeight(), TITLE_SIZE),
                TITLE_SIZE, ui.theme().text, alpha);
            float cursorTop = titleBoxY;
            if (!event.time.isEmpty()) {
                float timeBoxY = cursorTop - detailHeight();
                ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, event.time, DETAIL_SIZE, contentWidth()),
                    textX, ui.fonts().centeredBaseline(timeBoxY, detailHeight(), DETAIL_SIZE),
                    DETAIL_SIZE, ui.theme().muted, alpha);
                cursorTop = timeBoxY;
            }
            String[] lines = event.lines;
            if (lines.length > 0) {
                cursorTop -= 4;
                float lineHeight = detailHeight();
                // One line of overscan preserves tall glyphs and the sampled
                // edge pixels of rotated/minified text at a scissor boundary.
                int firstLine = constrained ? Math.max(0, Math.min(lines.length, (int)Math.floor((cursorTop - getY() - visibleTop) / lineHeight) - 1)) : 0;
                int lastLine = constrained ? Math.max(firstLine, Math.min(lines.length, (int)Math.ceil((cursorTop - getY() - visibleBottom) / lineHeight) + 1)) : lines.length;
                for (int line = firstLine; line < lastLine; line++) {
                    float lineBoxY = cursorTop - (line + 1) * lineHeight;
                    ui.fonts().draw(batch, lines[line], textX,
                        ui.fonts().centeredBaseline(lineBoxY, detailHeight(), DETAIL_SIZE),
                        DETAIL_SIZE, ui.theme().muted, alpha);
                }
            }
        }
    }

    // Retain the preceding event because its connector can extend through the
    // visible gap. Offset searches make scrolling independent of event count.
    int firstVisibleEvent(float visibleTop) {
        ensureEventLayout();
        float distance = getHeight() - visibleTop;
        int low = 0, high = eventOffsets.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (eventOffsets[middle] < distance) low = middle + 1; else high = middle;
        }
        return Math.max(0, low - 1);
    }

    int lastVisibleEvent(float visibleBottom) {
        ensureEventLayout();
        float distance = getHeight() - visibleBottom;
        int low = 0, high = eventOffsets.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (eventOffsets[middle] <= distance) low = middle + 1; else high = middle;
        }
        return low;
    }

    private Color toneColor(UiBadge.Tone tone) {
        switch (tone) {
            case SUCCESS: return ui.theme().success;
            case WARNING: return ui.theme().warning;
            case DANGER: return ui.theme().danger;
            case NEUTRAL: return ui.theme().muted;
            default: return ui.theme().accent;
        }
    }

    private static final class Event {
        final String time, title, description;
        final UiBadge.Tone tone;
        String[] lines = new String[0];
        float height;
        Event(String time, String title, String description, UiBadge.Tone tone) {
            this.time = time;
            this.title = title;
            this.description = description;
            this.tone = tone;
        }
    }
}
