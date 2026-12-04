package com.lzt841.gdxui.widget;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.util.ArrayList;
import java.util.List;

/** A compact, theme-aware identity marker for initials or short text. */
public final class UiAvatar extends Widget {
    public enum Tone { NEUTRAL, ACCENT, SUCCESS, WARNING, DANGER }
    public enum Shape { CIRCLE, SQUARE }
    public enum Status { NONE, ONLINE, AWAY, BUSY }

    private static final Color WARNING_TEXT = Color.valueOf("4B3514");

    private final UiContext ui;
    private String name;
    private String initials;
    private Tone tone = Tone.ACCENT;
    private Shape shape = Shape.CIRCLE;
    private Status status = Status.NONE;
    private float size = 36f;

    /** Uses the person's name to derive one or two initials. */
    public UiAvatar(UiContext ui, String name) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui;
        this.name = name == null ? "" : name;
        this.initials = initialsFrom(this.name);
        setName(this.name.isEmpty() ? this.initials : this.name);
        setTouchable(Touchable.disabled);
        setSize(size, size);
    }

    /** Uses the provided short text as the avatar contents and accessible name. */
    public static UiAvatar text(UiContext ui, String text) {
        UiAvatar avatar = new UiAvatar(ui, text);
        avatar.initials = text == null ? "" : text;
        avatar.setName(avatar.initials);
        avatar.invalidateHierarchy();
        return avatar;
    }

    public UiAvatar initials(String value) {
        initials = value == null ? "" : value;
        ui.requestRendering();
        return this;
    }

    public String getInitials() { return initials; }
    public String getName() { return name; }

    public UiAvatar tone(Tone value) {
        tone = value == null ? Tone.NEUTRAL : value;
        ui.requestRendering();
        return this;
    }

    public Tone getTone() { return tone; }

    public UiAvatar shape(Shape value) {
        shape = value == null ? Shape.CIRCLE : value;
        ui.requestRendering();
        return this;
    }

    public Shape getShape() { return shape; }

    public UiAvatar status(Status value) {
        status = value == null ? Status.NONE : value;
        ui.requestRendering();
        return this;
    }

    public Status getStatus() { return status; }

    public UiAvatar size(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) throw new IllegalArgumentException("Avatar size must be finite");
        size = Math.max(20f, value);
        setSize(size, size);
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    @Override public float getPrefWidth() { return size; }
    @Override public float getPrefHeight() { return size; }

    private Color background() {
        switch (tone) {
            case SUCCESS: return ui.theme().success;
            case WARNING: return ui.theme().warning;
            case DANGER: return ui.theme().danger;
            case NEUTRAL: return ui.theme().surfaceAlt;
            default: return ui.theme().accent;
        }
    }

    private Color foreground() {
        switch (tone) {
            case WARNING: return ui.theme().dark ? ui.theme().text : WARNING_TEXT;
            case NEUTRAL: return ui.theme().text;
            default: return Color.WHITE;
        }
    }

    private Color statusColor() {
        switch (status) {
            case ONLINE: return ui.theme().success;
            case AWAY: return ui.theme().warning;
            case BUSY: return ui.theme().danger;
            default: return ui.theme().muted;
        }
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = WidgetSupport.alpha(this, parentAlpha);
        float width = shape == Shape.CIRCLE ? Math.min(getWidth(), getHeight()) : getWidth();
        float height = shape == Shape.CIRCLE ? width : getHeight();
        float x = getX() + (getWidth() - width) * .5f, y = getY() + (getHeight() - height) * .5f;
        float radius = shape == Shape.CIRCLE ? width * .5f : Math.min(UiTokens.RADIUS_CONTROL, Math.min(width, height) * .5f);
        ui.renderer().roundRect(batch, x, y, width, height, radius, background(), alpha);
        if (tone == Tone.NEUTRAL)
            ui.renderer().border(batch, x, y, width, height, radius,
                UiTokens.BORDER_WIDTH, ui.theme().border, alpha);

        String content = visibleInitials(initials);
        float fontSize = Math.min(15f, Math.max(UiTokens.FONT_CAPTION, Math.min(width, height) * .36f));
        while (content.length() > 1 && ui.fonts().mediumWidth(content, fontSize) > width - 8f)
            content = previousCluster(content);
        float textWidth = ui.fonts().mediumWidth(content, fontSize);
        if (textWidth > Math.max(0, width - 8)) fontSize *= Math.max(0, width - 8) / textWidth;
        textWidth = ui.fonts().mediumWidth(content, fontSize);
        ui.fonts().drawMedium(batch, content, x + (width - textWidth) * .5f,
            ui.fonts().centeredMediumBaseline(y, height, fontSize), fontSize, foreground(), alpha);

        if (status != Status.NONE) {
            float dotSize = Math.max(8f, Math.min(12f, Math.min(width, height) * .28f));
            float dotX = x + width - dotSize + 1f;
            float dotY = y - 1f;
            ui.renderer().roundRect(batch, dotX - 1.5f, dotY - 1.5f, dotSize + 3f, dotSize + 3f,
                (dotSize + 3f) * .5f, ui.theme().surface, alpha);
            ui.renderer().roundRect(batch, dotX, dotY, dotSize, dotSize, dotSize * .5f, statusColor(), alpha);
        }
    }

    private static String visibleInitials(String value) {
        if (value == null || value.isEmpty()) return "";
        List<String> clusters = clusters(value.trim());
        if (clusters.size() <= 2) return value.trim();
        return clusters.get(0) + clusters.get(1);
    }

    private static String previousCluster(String value) {
        if (value.length() <= 1) return "";
        return value.substring(0, UiTextBoundary.previous(value, value.length()));
    }

    private static String initialsFrom(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) return "";
        String[] words = trimmed.split("\\s+");
        if (words.length == 1) {
            List<String> parts = clusters(words[0]);
            return parts.size() > 1 ? parts.get(0) + parts.get(1) : parts.isEmpty() ? "" : parts.get(0);
        }
        List<String> first = clusters(words[0]);
        List<String> last = clusters(words[words.length - 1]);
        return (first.isEmpty() ? "" : first.get(0)) + (last.isEmpty() ? "" : last.get(0));
    }

    private static List<String> clusters(String value) {
        List<String> result = new ArrayList<String>();
        int index = 0;
        while (index < value.length()) {
            int end = UiTextBoundary.next(value, index);
            result.add(value.substring(index, end));
            index = end;
        }
        return result;
    }
}
