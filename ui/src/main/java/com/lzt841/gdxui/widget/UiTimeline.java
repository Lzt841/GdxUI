package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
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

    private static String clean(String text) { return text == null ? "" : text; }

    private float contentWidth() { return Math.max(1, (getWidth() > 0 ? getWidth() : getPrefWidth()) - CONTENT_X - 4); }
    private float titleHeight() { return Math.max(18, TITLE_SIZE * ui.fonts().getScaleMultiplier() * 1.45f); }
    private float detailHeight() { return Math.max(15, DETAIL_SIZE * ui.fonts().getScaleMultiplier() * 1.4f); }
    private void ensureEventLayout() {
        float width = contentWidth();
        long generation = ui.fonts().generation();
        if (!layoutDirty && cachedWidth == width && cachedFontGeneration == generation) return;
        cachedHeight = 0;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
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
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        float top = getY() + getHeight();
        float markerCenterX = getX() + MARKER_X;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            float height = event.height;
            float eventTop = top;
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
                for (String line : lines) {
                    float lineBoxY = cursorTop - detailHeight();
                    ui.fonts().draw(batch, line, textX,
                        ui.fonts().centeredBaseline(lineBoxY, detailHeight(), DETAIL_SIZE),
                        DETAIL_SIZE, ui.theme().muted, alpha);
                    cursorTop = lineBoxY;
                }
            }
            top -= height + EVENT_GAP;
        }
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
