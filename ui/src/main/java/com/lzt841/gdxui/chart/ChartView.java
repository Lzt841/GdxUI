package com.lzt841.gdxui.chart;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.text.UiTextBoundary;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight, immediate-mode Scene2D charts styled to match GdxUI.
 * All geometry is batched through {@link com.lzt841.gdxui.UiRenderer}. Change
 * chart data on the render thread.
 */
public class ChartView extends Widget {
    public interface TooltipFormatter {
        String format(ChartView chart, int categoryIndex, String category, String series, float value);
    }

    private static final Color[] PALETTE = {
        Color.valueOf("7357E8"), Color.valueOf("23A477"), Color.valueOf("E05664"),
        Color.valueOf("D89627"), Color.valueOf("2587C8"), Color.valueOf("C34D91"),
        Color.valueOf("46AAB1"), Color.valueOf("858C9A")
    };
    // SpriteBatch stores four vertices per indexed quad. A triangle is encoded
    // as one degenerate quad by repeating the third vertex; passing 15 floats
    // shifts every following draw out of alignment with SpriteBatch's indices.
    private static final float[] SECTOR_VERTICES = new float[20];

    private final UiContext ui;
    private final Array<ChartSeries> series = new Array<ChartSeries>();
    private final ChartAnimation animation = new ChartAnimation();
    private final Array<ChartSeries> renderSeries = animation.series();
    private boolean animations = true;
    private float animationDuration = .42f;
    private ChartMath.Range animatedYRange, animatedXRange;
    private ChartMath.Range targetYRange, targetXRange;
    private long axisSignature = Long.MIN_VALUE;
    private long legendSignature = Long.MIN_VALUE;
    private long categoryRevision;
    private boolean rangeAnimating;
    private float hoverEmphasis;
    private float tooltipOpacity;
    private int emphasisIndex = -1;
    private float[] radarX = new float[0], radarY = new float[0];
    private final Color heatColor = new Color();
    private final Array<LegendHit> legendHits = new Array<LegendHit>();
    private final Array<LegendEntry> legendEntries = new Array<LegendEntry>();
    private final TextMeasure labelMeasure;
    private final TextMeasure legendMeasure;
    private final TextMeasure titleMeasure;
    private final TextMeasure tooltipHeadingMeasure;
    private final ChartAxisLabels axisLabels;
    private String[] titleLines = new String[0];
    private String laidOutTitle = "";
    private float titleLayoutWidth = -1;
    private int titleLayoutLimit = -1;
    private long titleFontGeneration = -1;
    private int laidOutLegendRows;
    private float[] positiveStack = new float[0], negativeStack = new float[0];
    private String[] categories = new String[0];
    private String[] rowCategories = new String[0];
    private ChartType type = ChartType.LINE;
    private String title = "";
    private boolean legendVisible = true;
    private boolean gridVisible = true;
    private boolean valuesVisible;
    private boolean stacked;
    private int hoverIndex = -1;
    private int hoverSeriesIndex = -1;
    private float pointerX = -1, pointerY = -1;
    private int activePointer = -1;
    private ChartSeries pressedLegend;
    private float pressX, pressY;
    private boolean gestureMoved;
    private float plotX, plotY, plotWidth, plotHeight;
    private TooltipFormatter tooltipFormatter;

    public ChartView(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("ui cannot be null");
        this.ui = ui;
        labelMeasure = text -> ui.fonts().width(null, text, 9);
        legendMeasure = text -> ui.fonts().width(null, text, 10);
        titleMeasure = text -> ui.fonts().mediumWidth(null, text, 14);
        tooltipHeadingMeasure = text -> ui.fonts().mediumWidth(null, text, 10);
        axisLabels = new ChartAxisLabels(labelMeasure, ChartView::compact, this::category);
        setTouchable(Touchable.enabled);
        setSize(getPrefWidth(), getPrefHeight());
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                activePointer = pointer;
                pressX = x; pressY = y; gestureMoved = false;
                pressedLegend = null;
                for (LegendHit hit : legendHits) if (hit.contains(x, y)) { pressedLegend = hit.series; break; }
                pointerX = x; pointerY = y;
                updateHover(x, y);
                ui.requestRendering();
                return true;
            }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != activePointer) return;
                if (Math.abs(x - pressX) > 8 || Math.abs(y - pressY) > 8) gestureMoved = true;
                pointerX = x; pointerY = y;
                updateHover(x, y);
                ui.requestRendering();
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                activePointer = -1;
                if (event.isTouchFocusCancel()) {
                    pressedLegend = null;
                    pointerX = pointerY = -1;
                    hoverIndex = hoverSeriesIndex = -1;
                    ui.requestRendering();
                    return;
                }
                pointerX = x; pointerY = y;
                for (LegendHit hit : legendHits) if (!gestureMoved && hit.series == pressedLegend && hit.contains(x, y)) {
                    hit.series.visible(!hit.series.isVisible());
                    pressedLegend = null;
                    updateHover(x, y);
                    ui.requestRendering();
                    return;
                }
                pressedLegend = null;
                updateHover(x, y);
                ui.requestRendering();
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                if (activePointer != -1) return false;
                pointerX = x; pointerY = y;
                updateHover(x, y);
                ui.requestRendering();
                return true;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, com.badlogic.gdx.scenes.scene2d.Actor toActor) {
                if (pointer < 0 && activePointer == -1) { pointerX = pointerY = -1; hoverIndex = -1; ui.requestRendering(); }
            }
        });
    }

    public ChartType getType() { return type; }
    public ChartView type(ChartType type) { this.type = type == null ? ChartType.LINE : type; invalidate(); ui.requestRendering(); return this; }
    public String getTitle() { return title; }
    public ChartView title(String title) { this.title = title == null ? "" : title; invalidateHierarchy(); ui.requestRendering(); return this; }
    public ChartView categories(String... categories) {
        this.categories = categories == null ? new String[0] : categories.clone();
        categoryRevision++;
        invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public String category(int index) {
        return index >= 0 && index < categories.length ? categories[index] : Integer.toString(index + 1);
    }
    /** Labels the rows of a heatmap from bottom to top. */
    public ChartView rowCategories(String... labels) {
        rowCategories = labels == null ? new String[0] : labels.clone();
        invalidate(); ui.requestRendering(); return this;
    }
    public ChartView addSeries(ChartSeries item) {
        if (item == null) throw new IllegalArgumentException("series cannot be null");
        series.add(item); invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public ChartSeries addSeries(String name, float... values) {
        ChartSeries item = new ChartSeries(name, values);
        addSeries(item);
        return item;
    }
    public ChartSeries addSeries(String name, float[][] rows) {
        ChartSeries item = new ChartSeries(name, rows);
        addSeries(item);
        return item;
    }
    public ChartView clearSeries() { series.clear(); invalidateHierarchy(); ui.requestRendering(); return this; }
    /** Removes a series after playing its exit transition. */
    public boolean removeSeries(ChartSeries item) {
        boolean removed = series.removeValue(item, true);
        if (removed) { invalidateHierarchy(); ui.requestRendering(); }
        return removed;
    }
    public Array<ChartSeries> getSeries() { return series; }
    public ChartView legendVisible(boolean visible) { legendVisible = visible; invalidate(); ui.requestRendering(); return this; }
    public ChartView gridVisible(boolean visible) { gridVisible = visible; ui.requestRendering(); return this; }
    public ChartView valuesVisible(boolean visible) { valuesVisible = visible; ui.requestRendering(); return this; }
    public ChartView stacked(boolean value) { stacked = value; invalidate(); ui.requestRendering(); return this; }
    public ChartView tooltip(TooltipFormatter formatter) { tooltipFormatter = formatter; ui.requestRendering(); return this; }
    /** Enables data, entry/exit, legend and pointer-state transitions. */
    public ChartView animations(boolean enabled) { animations = enabled; ui.requestRendering(); return this; }
    public boolean isAnimationsEnabled() { return animations; }
    /** Duration in seconds; zero publishes updates immediately. */
    public ChartView animationDuration(float seconds) {
        if (!ChartMath.finite(seconds) || seconds < 0) throw new IllegalArgumentException("Animation duration must be finite and non-negative");
        animationDuration = seconds; ui.requestRendering(); return this;
    }
    public float getAnimationDuration() { return animationDuration; }
    /** Replays entry geometry without mutating application data. */
    public void replayAnimation() { animation.replay(); ui.requestRendering(); }
    public boolean isAnimating() { return animation.isActive() || rangeAnimating; }
    public int getHoveredIndex() { return hoverIndex; }
    /** Tick formatting and fitting work; unchanged frames reuse the retained labels. */
    public long getAxisLabelLayoutCount() { return axisLabels.layoutCount(); }

    @Override public void act(float delta) {
        super.act(delta);
        if (!isVisible()) return;
        synchronizeAnimation(delta);
        float hoverTarget = hoverIndex >= 0 ? 1 : 0;
        if (hoverIndex >= 0 && emphasisIndex != hoverIndex) {
            emphasisIndex = hoverIndex;
            hoverEmphasis = 0;
        }
        boolean immediate = !animations || ui.isReducedMotion();
        float nextHover = UiMotion.approach(hoverEmphasis, hoverTarget, delta, UiMotion.QUICK, immediate);
        float nextTooltip = UiMotion.approach(tooltipOpacity, hoverTarget, delta, UiMotion.STANDARD, immediate);
        if (nextHover != hoverEmphasis || nextTooltip != tooltipOpacity) ui.requestRendering();
        hoverEmphasis = nextHover; tooltipOpacity = nextTooltip;
        if (animation.isActive()) ui.requestRendering();
    }

    private void synchronizeAnimation(float delta) {
        boolean enabled = animations && !ui.isReducedMotion() && animationDuration > 0;
        if (animation.advance(series, type, delta, animationDuration, enabled)) ui.requestRendering();
        long signature = type.ordinal() * 31L + (stacked ? 1 : 0);
        for (ChartSeries item : series) signature = signature * 31 + System.identityHashCode(item) * 31L + item.revision();
        if (signature != axisSignature) {
            targetYRange = calculateValueRange(series);
            targetXRange = ChartMath.dimensionRange(series, 0, false, 4);
            axisSignature = signature;
        }
        rangeAnimating = false;
        animatedYRange = approachRange(animatedYRange, targetYRange, delta, !enabled);
        animatedXRange = approachRange(animatedXRange, targetXRange, delta, !enabled);
    }

    private ChartMath.Range approachRange(ChartMath.Range current, ChartMath.Range target, float delta, boolean immediate) {
        if (current == null || immediate || current.min == target.min && current.max == target.max) return target;
        float min = approachAxis(current.min, target.min, delta);
        float max = approachAxis(current.max, target.max, delta);
        if (min != target.min || max != target.max) { rangeAnimating = true; ui.requestRendering(); }
        return new ChartMath.Range(min, max, target.step);
    }

    private float approachAxis(float current, float target, float delta) {
        if (!(delta > 0) || !ChartMath.finite(delta)) return current;
        float factor = 1 - (float)Math.exp(-4 * Math.min(.25f, delta) / animationDuration);
        float next = ChartAnimation.interpolate(current, target, factor);
        return Math.abs((double)target - next) <= Math.max(.001, Math.abs((double)target) * .00001) ? target : next;
    }

    private float seriesAlpha(ChartSeries item, float alpha) { return alpha * animation.opacity(item); }
    private float pointEmphasis(int index) { return emphasisIndex == index ? hoverEmphasis : 0; }
    private void drawCategoryEmphasis(Batch batch, float alpha, int index, float center,
                                      float band, float bottom, float height) {
        float emphasis = pointEmphasis(index);
        if (emphasis > 0) ui.renderer().roundRect(batch,
            getX() + center - band * .4f, getY() + bottom, band * .8f, height, 3,
            ui.theme().accentSoft, alpha * .5f * emphasis);
    }
    @Override public void invalidate() {
        super.invalidate();
        legendSignature = Long.MIN_VALUE;
        // Also honors explicit invalidate() after subclass-provided category
        // labels change, without reading every label again on stable frames.
        categoryRevision++;
    }
    public float getPrefWidth() { return 400; }
    public float getPrefHeight() { return 260; }
    public float getMinWidth() { return 190; }
    public float getMinHeight() { return 150; }

    @Override public void draw(Batch batch, float parentAlpha) {
        validate();
        synchronizeAnimation(0);
        float alpha = MathUtils.clamp(parentAlpha * getColor().a, 0, 1);
        float x = getX(), y = getY(), width = getWidth(), height = getHeight();
        Color surface = ui.theme().surface;
        ui.renderer().roundRect(batch, x, y, width, height, 9, surface, alpha);
        ui.renderer().border(batch, x, y, width, height, 9, 1, ui.theme().border, alpha);
        legendHits.clear();
        if (width <= 2 || height <= 2) return;
        // Keep every chart-owned pixel inside its card, including custom tooltip
        // text, data labels and shadows. Text is also fitted before drawing so
        // clipping is a safety boundary rather than the normal layout strategy.
        boolean clipped = getStage() != null;
        batch.flush();
        if (clipped && !clipBegin(x + 1, y + 1, width - 2, height - 2)) return;
        try {
            prepareLegend(width, height);
            float bottomInset = legendVisible && laidOutLegendRows > 0 ? Math.max(39, laidOutLegendRows * 18 + 21) : 18;
            int maxTitleLines = Math.max(1, Math.min(3, (int)((height - bottomInset - 54) / 18)));
            layoutTitle(Math.max(0, width - 30), maxTitleLines);
            for (int i = 0; i < titleLines.length; i++)
                ui.fonts().drawMedium(batch, titleLines[i], x + 15, y + height - 15 - i * 18, 14, ui.theme().text, alpha);

            float topInset = titleLines.length == 0 ? 14 : 18 + titleLines.length * 18;
            float leftInset = type == ChartType.HEATMAP ? Math.min(74, Math.max(44, width * .24f)) : usesAxes() ? 42 : 16;
            float rightInset = 15;
            plotX = leftInset;
            plotY = bottomInset;
            plotWidth = Math.max(1, width - leftInset - rightInset);
            plotHeight = Math.max(1, height - topInset - bottomInset);
            if (type == ChartType.PIE || type == ChartType.DONUT || type == ChartType.GAUGE) {
                drawCircular(batch, alpha, plotX, plotY, plotWidth, plotHeight);
            } else if (type == ChartType.RADAR) {
                drawRadar(batch, alpha, plotX, plotY, plotWidth, plotHeight);
            } else if (type == ChartType.HEATMAP) {
                drawHeatmap(batch, alpha, plotX, plotY, plotWidth, plotHeight);
            } else if (type == ChartType.FUNNEL) {
                drawFunnel(batch, alpha, plotX, plotY, plotWidth, plotHeight);
            } else {
                drawCartesian(batch, alpha, plotX, plotY, plotWidth, plotHeight);
            }
            if (legendVisible) drawLegend(batch, alpha, x, y, width, height);
            if (hoverIndex >= 0 && pointerX >= 0 && pointerY >= 0) drawTooltip(batch, alpha * tooltipOpacity);
        } finally {
            if (clipped) { batch.flush(); clipEnd(); }
        }
    }

    private void layoutTitle(float width, int maxLines) {
        long generation = ui.fonts().generation();
        if (title.equals(laidOutTitle) && width == titleLayoutWidth && maxLines == titleLayoutLimit
            && generation == titleFontGeneration) return;
        titleLines = wrapText(title, width, maxLines, titleMeasure);
        laidOutTitle = title;
        titleLayoutWidth = width;
        titleLayoutLimit = maxLines;
        titleFontGeneration = generation;
    }

    private boolean usesAxes() {
        return type != ChartType.PIE && type != ChartType.DONUT && type != ChartType.GAUGE && type != ChartType.RADAR;
    }

    private void drawCartesian(Batch batch, float alpha, float x, float y, float width, float height) {
        ChartMath.Range range = valueRange();
        long textContext = ui.fonts().generation() * 31 + ui.localization().getLocale().hashCode();
        if (gridVisible) {
            axisLabels.numbers(range, Math.max(0, x - 14), textContext);
            int intervals = axisLabels.numberCount() - 1;
            for (int i = 0; i <= intervals; i++) {
                float ratio = i / (float)intervals;
                float gy = y + ratio * height;
                ui.renderer().line(batch, getX() + x, getY() + gy, getX() + x + width, getY() + gy,
                    1, ui.theme().border, alpha * .68f);
                ui.fonts().draw(batch, axisLabels.numberLabel(i), getX() + x - axisLabels.numberWidth(i) - 7,
                    getY() + gy + 3, 9, ui.theme().subtle, alpha);
            }
        }
        ui.renderer().line(batch, getX() + x, getY() + y, getX() + x, getY() + y + height, 1, ui.theme().border, alpha);
        int count = maxPointCount();
        if (count <= 0) return;
        if (type != ChartType.SCATTER) {
            axisLabels.categories(count, width, categoryRevision, textContext);
            for (int i = 0; i < axisLabels.categoryCount(); i++) {
                ui.fonts().draw(batch, axisLabels.categoryLabel(i), getX() + x + axisLabels.categoryStart(i),
                    getY() + y - 4, 9, ui.theme().muted, alpha);
            }
        }
        if (type == ChartType.BAR || type == ChartType.STACKED_BAR) drawBars(batch, alpha, x, y, width, height, range, count);
        else if (type == ChartType.CANDLESTICK) drawCandles(batch, alpha, x, y, width, height, range, count);
        else if (type == ChartType.BOXPLOT) drawBoxes(batch, alpha, x, y, width, height, range, count);
        else if (type == ChartType.SCATTER) drawScatter(batch, alpha, x, y, width, height, range, count);
        else drawLines(batch, alpha, x, y, width, height, range, count);
    }

    private ChartMath.Range valueRange() {
        return animatedYRange == null ? calculateValueRange(series) : animatedYRange;
    }

    private ChartMath.Range calculateValueRange(Array<ChartSeries> data) {
        if (isStacked()) {
            int count = 0;
            for (ChartSeries item : data) count = Math.max(count, item.size());
            return ChartMath.stackedRange(data, 0, count);
        }
        if (type == ChartType.SCATTER) return ChartMath.dimensionRange(data, 1, false, 4);
        float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        for (ChartSeries item : data) {
            if (!item.isVisible()) continue;
            for (int i = 0; i < item.size(); i++) {
                if (type == ChartType.CANDLESTICK && item.dimensions(i) >= 4) {
                    float low = item.value(i, 2), high = item.value(i, 3);
                    if (ChartMath.finite(low) && ChartMath.finite(high)) { min = Math.min(min, low); max = Math.max(max, high); }
                } else if (type == ChartType.BOXPLOT && item.dimensions(i) >= 5) {
                    float low = item.value(i, 0), high = item.value(i, 4);
                    if (ChartMath.finite(low) && ChartMath.finite(high)) { min = Math.min(min, low); max = Math.max(max, high); }
                } else {
                    float value = item.value(i);
                    if (ChartMath.finite(value)) { min = Math.min(min, value); max = Math.max(max, value); }
                }
            }
        }
        return ChartMath.range(min, max, type == ChartType.BAR || type == ChartType.STACKED_BAR || type == ChartType.AREA, 4);
    }

    private void drawLines(Batch batch, float alpha, float x, float y, float width, float height,
                           ChartMath.Range range, int count) {
        if (isStacked()) {
            if (positiveStack.length < count) {
                positiveStack = new float[count];
                negativeStack = new float[count];
            }
            Arrays.fill(positiveStack, 0, count, 0);
            Arrays.fill(negativeStack, 0, count, 0);
        }
        for (int s = 0; s < renderSeries.size; s++) {
            ChartSeries item = renderSeries.get(s);
            if (!item.isVisible()) continue;
            float itemAlpha = seriesAlpha(item, alpha);
            Color color = color(s, item);
            float lastX = 0, lastY = 0;
            boolean hasLast = false;
            float lastBaseY = y + height * range.normalize(0);
            for (int i = 0; i < item.size(); i++) {
                float raw = item.value(i);
                if (!ChartMath.finite(raw)) { hasLast = false; continue; }
                float start = 0;
                if (isStacked()) {
                    if (raw >= 0) { start = positiveStack[i]; positiveStack[i] += raw; }
                    else { start = negativeStack[i]; negativeStack[i] += raw; }
                }
                float value = start + raw;
                float baseY = y + range.normalize(start) * height;
                float px = x + indexX(i, count, width);
                float entry = type == ChartType.LINE ? animation.opacity(item) : 1;
                float py = y + range.normalize(value) * height * entry;
                if (type == ChartType.AREA && hasLast) {
                    // Two batched triangles form a trapezoid between the curve and zero.
                    drawTriangle(batch, getX() + lastX, getY() + lastBaseY,
                        getX() + lastX, getY() + lastY, getX() + px, getY() + py, color, itemAlpha * .15f);
                    drawTriangle(batch, getX() + lastX, getY() + lastBaseY,
                        getX() + px, getY() + py, getX() + px, getY() + baseY, color, itemAlpha * .15f);
                }
                if (hasLast) ui.renderer().line(batch, getX() + lastX, getY() + lastY,
                    getX() + px, getY() + py, 2, color, itemAlpha);
                float marker = 3 + 2 * pointEmphasis(i);
                ui.renderer().roundRect(batch, getX() + px - marker, getY() + py - marker, marker * 2, marker * 2, marker,
                    ui.theme().surface, itemAlpha);
                ui.renderer().roundRect(batch, getX() + px - 2, getY() + py - 2, 4, 4, 2, color, itemAlpha);
                if (valuesVisible) ui.fonts().draw(batch, compact(value), getX() + px - 9,
                    getY() + py + 9, 9, ui.theme().muted, itemAlpha);
                lastX = px; lastY = py; lastBaseY = baseY; hasLast = true;
            }
        }
        updateIndexHover(count, x, width);
    }

    private void drawBars(Batch batch, float alpha, float x, float y, float width, float height,
                         ChartMath.Range range, int count) {
        int visible = visibleSeriesCount();
        if (visible == 0 || count == 0) return;
        float band = width / count;
        float groupWidth = band * .72f;
        boolean isStacked = isStacked();
        float totalWeight = 0;
        for (ChartSeries item : renderSeries) if (item.isVisible()) totalWeight += animation.opacity(item);
        float barWidth = isStacked ? groupWidth : groupWidth / Math.max(.001f, totalWeight);
        if (isStacked) {
            if (positiveStack.length < count) { positiveStack = new float[count]; negativeStack = new float[count]; }
            Arrays.fill(positiveStack, 0, count, 0);
            Arrays.fill(negativeStack, 0, count, 0);
        }
        float visibleIndex = 0;
        for (int s = 0; s < renderSeries.size; s++) {
            ChartSeries item = renderSeries.get(s);
            if (!item.isVisible()) continue;
            float itemAlpha = seriesAlpha(item, alpha);
            float itemWeight = animation.opacity(item);
            Color color = color(s, item);
            for (int i = 0; i < item.size(); i++) {
                float value = item.value(i);
                if (!ChartMath.finite(value)) continue;
                float start = 0;
                if (isStacked) {
                    if (value >= 0) { start = positiveStack[i]; positiveStack[i] += value; }
                    else { start = negativeStack[i]; negativeStack[i] += value; }
                }
                float base = y + range.normalize(start) * height;
                float end = y + range.normalize(start + value) * height;
                float groupStart = x + indexX(i, count, width) - groupWidth * .5f;
                float bx = isStacked ? groupStart : groupStart + visibleIndex * barWidth;
                float itemWidth = isStacked ? barWidth : barWidth * itemWeight;
                float bh = Math.max(1, Math.abs(end - base));
                ui.renderer().roundRect(batch, getX() + bx + 1, getY() + Math.min(base, end),
                    Math.max(1, itemWidth - 2), bh, Math.min(4, itemWidth * .18f), color, itemAlpha);
                if (pointEmphasis(i) > 0) ui.renderer().roundRect(batch,
                    getX() + bx + 1, getY() + Math.min(base, end), Math.max(1, itemWidth - 2), bh,
                    Math.min(4, itemWidth * .18f), Color.WHITE, itemAlpha * .2f * pointEmphasis(i));
                if (valuesVisible) ui.fonts().draw(batch, compact(value), getX() + bx,
                    getY() + Math.max(base, end) + 9, 9, ui.theme().muted, itemAlpha);
            }
            visibleIndex += itemWeight;
        }
        updateIndexHover(count, x, width);
    }

    private void drawScatter(Batch batch, float alpha, float x, float y, float width, float height,
                             ChartMath.Range range, int count) {
        ChartMath.Range xRange = animatedXRange == null ? ChartMath.dimensionRange(series, 0, false, 4) : animatedXRange;
        // compact()/fitText() use only these characters. Unrelated CJK or emoji
        // delivery must not restart the numeric-axis formatter on stable frames.
        long textContext = ui.fonts().textGeneration("-.0123456789Mk–…") * 31
            + ui.localization().getLocale().hashCode();
        axisLabels.horizontalNumbers(xRange, width, textContext);
        int ticks = axisLabels.horizontalNumberCount();
        for (int i = 0; i < ticks; i++) {
            float ratio = ticks == 1 ? .5f : i / (float)(ticks - 1);
            float interval = ticks == 1 ? width : width / (ticks - 1);
            float slotStart = i == 0 ? 0 : ratio * width - interval * .5f;
            float slotEnd = i == ticks - 1 ? width : ratio * width + interval * .5f;
            String label = axisLabels.horizontalNumberLabel(i);
            float labelWidth = axisLabels.horizontalNumberWidth(i);
            float px = getX() + x + ratio * width;
            ui.fonts().draw(batch, label,
                getX() + x + boundedStart(px - getX() - x - labelWidth * .5f,
                    labelWidth, slotStart + 3, Math.max(0, slotEnd - slotStart - 6)),
                getY() + y - 4, 9, ui.theme().muted, alpha);
        }
        for (int s=0;s<renderSeries.size;s++) {
            ChartSeries item=renderSeries.get(s); if(!item.isVisible()) continue;
            float itemAlpha = seriesAlpha(item, alpha);
            Color color=color(s,item);
            for(int i=0;i<item.size();i++) if(item.dimensions(i)>1) {
                float vx=item.value(i,0), vy=item.value(i,1);
                if(!ChartMath.finite(vx)||!ChartMath.finite(vy)) continue;
                float entry = animation.opacity(item);
                float px=x+xRange.normalize(vx)*width, py=y+range.normalize(vy)*height*entry;
                float radius = (4 + (hoverSeriesIndex == s ? pointEmphasis(i) * 2 : 0)) * (.35f + .65f * entry);
                ui.renderer().roundRect(batch,getX()+px-radius,getY()+py-radius,radius*2,radius*2,radius,color,itemAlpha*.82f);
            }
        }
        updateScatterHover(pointerX, pointerY, x, y, width, height, xRange, range);
    }

    private void drawCandles(Batch batch,float alpha,float x,float y,float width,float height,ChartMath.Range range,int count) {
        int countItems=maxPointCount(); if(countItems==0)return;
        float band=width/countItems, totalWeight = financialWeight(4), precedingWeight = 0;
        if (emphasisIndex >= 0 && emphasisIndex < count)
            drawCategoryEmphasis(batch, alpha, emphasisIndex, x + indexX(emphasisIndex, count, width), band, y, height);
        for (ChartSeries item : renderSeries) {
            if (!item.isVisible() || !hasTuple(item, 4)) continue;
            float itemAlpha = seriesAlpha(item, alpha);
            float weight = animation.opacity(item);
            float offset = financialSeriesOffset(band, precedingWeight, weight, totalWeight);
            float candle = financialSeriesWidth(band, weight, totalWeight, 18);
            for(int i=0;i<item.size();i++) if(item.dimensions(i)>=4) {
                float open=item.value(i,0),close=item.value(i,1),low=item.value(i,2),high=item.value(i,3);
                if(!ChartMath.finite(open)||!ChartMath.finite(close)||!ChartMath.finite(low)||!ChartMath.finite(high))continue;
                float px=x+indexX(i,count,width)+offset, yLow=y+range.normalize(low)*height,yHigh=y+range.normalize(high)*height;
                float yOpen=y+range.normalize(open)*height,yClose=y+range.normalize(close)*height;
                Color color=close>=open?ui.theme().success:ui.theme().danger;
                ui.renderer().line(batch,getX()+px,getY()+yLow,getX()+px,getY()+yHigh,1,color,itemAlpha);
                ui.renderer().rect(batch,getX()+px-candle*.5f,getY()+Math.min(yOpen,yClose),candle,Math.max(2,Math.abs(yClose-yOpen)),color,itemAlpha);
            }
            precedingWeight += weight;
        }
        updateFinancialHover(pointerX, pointerY);
    }

    private void drawBoxes(Batch batch,float alpha,float x,float y,float width,float height,ChartMath.Range range,int count) {
        if (count == 0) return;
        float band=width/count, totalWeight = financialWeight(5), precedingWeight = 0;
        if (emphasisIndex >= 0 && emphasisIndex < count)
            drawCategoryEmphasis(batch, alpha, emphasisIndex, x + indexX(emphasisIndex, count, width), band, y, height);
        for(int s=0;s<renderSeries.size;s++) {
            ChartSeries item=renderSeries.get(s);if(!item.isVisible() || !hasTuple(item, 5))continue;
            float itemAlpha = seriesAlpha(item, alpha), weight = animation.opacity(item);
            float offset = financialSeriesOffset(band, precedingWeight, weight, totalWeight);
            float box = financialSeriesWidth(band, weight, totalWeight, 26);
            Color color=color(s,item);
            for(int i=0;i<item.size();i++) if(item.dimensions(i)>=5) {
                float min=item.value(i,0),q1=item.value(i,1),med=item.value(i,2),q3=item.value(i,3),max=item.value(i,4);
                if (!ChartMath.finite(min) || !ChartMath.finite(q1) || !ChartMath.finite(med)
                    || !ChartMath.finite(q3) || !ChartMath.finite(max)) continue;
                float px=x+indexX(i,count,width)+offset;float a=y+range.normalize(min)*height,b=y+range.normalize(q1)*height,
                    c=y+range.normalize(med)*height,d=y+range.normalize(q3)*height,e=y+range.normalize(max)*height;
                ui.renderer().line(batch,getX()+px,getY()+a,getX()+px,getY()+b,1,color,itemAlpha);
                ui.renderer().line(batch,getX()+px,getY()+d,getX()+px,getY()+e,1,color,itemAlpha);
                ui.renderer().rect(batch,getX()+px-box*.5f,getY()+Math.min(b,d),box,Math.max(2,Math.abs(d-b)),color,itemAlpha*.26f);
                ui.renderer().border(batch,getX()+px-box*.5f,getY()+Math.min(b,d),box,Math.max(2,Math.abs(d-b)),2,1,color,itemAlpha);
                ui.renderer().line(batch,getX()+px-box*.5f,getY()+c,getX()+px+box*.5f,getY()+c,1.5f,color,itemAlpha);
                ui.renderer().line(batch,getX()+px-box*.35f,getY()+a,getX()+px+box*.35f,getY()+a,1,color,itemAlpha);
                ui.renderer().line(batch,getX()+px-box*.35f,getY()+e,getX()+px+box*.35f,getY()+e,1,color,itemAlpha);
            }
            precedingWeight += weight;
        }
        updateFinancialHover(pointerX, pointerY);
    }

    /** Group financial series within each category instead of overpainting identical tuples. */
    static float financialSeriesOffset(float band, float precedingWeight, float weight, float totalWeight) {
        if (!(totalWeight > 0)) return 0;
        return Math.max(0, band) * .72f * ((precedingWeight + weight * .5f) / totalWeight - .5f);
    }

    static float financialSeriesWidth(float band, float weight, float totalWeight, float maximum) {
        if (!(totalWeight > 0) || !(weight > 0)) return 0;
        return Math.max(0, Math.min(maximum, Math.max(0, band) * .72f * weight / totalWeight * .64f));
    }

    private float financialWeight(int dimensions) {
        float result = 0;
        for (ChartSeries item : renderSeries) if (item.isVisible() && hasTuple(item, dimensions)) result += animation.opacity(item);
        return result;
    }

    private static boolean hasTuple(ChartSeries item, int dimensions) {
        for (int i = 0; i < item.size(); i++) if (item.dimensions(i) >= dimensions) return true;
        return false;
    }

    private void drawCircular(Batch batch, float alpha, float x, float y, float width, float height) {
        ChartSeries item = firstVisible();
        if (item == null || item.size() == 0) return;
        alpha = seriesAlpha(item, alpha);
        float cx = getX() + x + width * .5f;
        float cy = getY() + y + height * .5f;
        float radius = Math.max(1, Math.min(width, height) * .42f);
        if (type == ChartType.GAUGE) radius *= 1 + .025f * pointEmphasis(0);
        if (type == ChartType.GAUGE) {
            float min = item.value(0, 1), max = item.value(0, 2);
            if (!ChartMath.finite(min)) min = 0;
            if (!ChartMath.finite(max) || max <= min) max = 100;
            float value = item.value(0);
            float ratio = MathUtils.clamp((value-min)/(max-min),0,1);
            drawSector(batch,cx,cy,radius,radius*.72f,180,180-180*ratio,color(0,item),alpha);
            drawSector(batch,cx,cy,radius,radius*.72f,180-180*ratio,0,ui.theme().border,alpha*.75f);
            String label=compact(value);
            float lw=ui.fonts().mediumWidth(null, label,20);
            ui.fonts().drawMedium(batch,label,cx-lw*.5f,cy+5,20,ui.theme().text,alpha);
            ui.fonts().draw(batch,compact(min)+" - "+compact(max),cx-ui.fonts().width(null, compact(min)+" - "+compact(max),9)*.5f,cy-radius*.2f,9,ui.theme().muted,alpha);
            updateHover(pointerX, pointerY); return;
        }
        double total = ChartMath.positiveTotalDouble(item);
        if (total <= 0) return;
        float angle = 90;
        for (int i=0;i<item.size();i++) {
            float value=item.value(i); if(!ChartMath.finite(value)||value<=0) continue;
            float sweep=(float)(value/total*360d) * animation.opacity(item);
            float outer = radius * (1 + .045f * pointEmphasis(i));
            drawSector(batch,cx,cy,outer,type==ChartType.DONUT?radius*.56f:0,angle,angle-sweep,color(i,item),alpha);
            if(valuesVisible) {
                float middle=(angle-sweep*.5f)*MathUtils.degreesToRadians;
                float tx=cx+MathUtils.cos(middle)*radius*.72f,ty=cy+MathUtils.sin(middle)*radius*.72f;
                String label=trim((float)(value / total * 100d)) + "%";
                ui.fonts().draw(batch,label,tx-ui.fonts().width(null, label,9)*.5f,ty+3,9,Color.WHITE,alpha);
            }
            angle-=sweep;
        }
        if (pointerX >= 0 && pointerY >= 0) updateHover(pointerX, pointerY);
    }

    private void drawSector(Batch batch,float cx,float cy,float outer,float inner,float start,float end,Color color,float alpha) {
        int count=Math.max(1,Math.min(96,(int)Math.ceil(Math.abs(end-start)/5)));
        for(int i=0;i<count;i++) {
            float a=start+(end-start)*i/count,b=start+(end-start)*(i+1)/count;
            float ax=cx+MathUtils.cosDeg(a)*outer,ay=cy+MathUtils.sinDeg(a)*outer;
            float bx=cx+MathUtils.cosDeg(b)*outer,by=cy+MathUtils.sinDeg(b)*outer;
            float ix=cx+MathUtils.cosDeg(b)*inner,iy=cy+MathUtils.sinDeg(b)*inner;
            if(inner>0) {
                float ia=cx+MathUtils.cosDeg(a)*inner,ja=cy+MathUtils.sinDeg(a)*inner;
                drawTriangle(batch,ax,ay,bx,by,ix,iy,color,alpha);
                drawTriangle(batch,ax,ay,ix,iy,ia,ja,color,alpha);
            } else drawTriangle(batch,cx,cy,ax,ay,bx,by,color,alpha);
        }
    }

    private void drawTriangle(Batch batch,float x1,float y1,float x2,float y2,float x3,float y3,Color color,float alpha) {
        float packed=Color.toFloatBits(color.r,color.g,color.b,color.a*alpha);
        TextureRegion white=ui.renderer().white();
        float u=white.getU(),v=white.getV();
        SECTOR_VERTICES[0]=x1;SECTOR_VERTICES[1]=y1;SECTOR_VERTICES[2]=packed;SECTOR_VERTICES[3]=u;SECTOR_VERTICES[4]=v;
        SECTOR_VERTICES[5]=x2;SECTOR_VERTICES[6]=y2;SECTOR_VERTICES[7]=packed;SECTOR_VERTICES[8]=u;SECTOR_VERTICES[9]=v;
        SECTOR_VERTICES[10]=x3;SECTOR_VERTICES[11]=y3;SECTOR_VERTICES[12]=packed;SECTOR_VERTICES[13]=u;SECTOR_VERTICES[14]=v;
        SECTOR_VERTICES[15]=x3;SECTOR_VERTICES[16]=y3;SECTOR_VERTICES[17]=packed;SECTOR_VERTICES[18]=u;SECTOR_VERTICES[19]=v;
        batch.draw(white.getTexture(),SECTOR_VERTICES,0,SECTOR_VERTICES.length);
    }

    private void drawRadar(Batch batch,float alpha,float x,float y,float width,float height) {
        ChartSeries first=firstVisible(); if(first==null||first.size()==0)return;
        int dimensions=first.dimensions(0);if(dimensions<3)return;
        float cx=getX()+x+width*.5f,cy=getY()+y+height*.5f,radius=Math.min(width,height)*.35f;
        for(int ring=1;ring<=4;ring++) {
            float r=radius*ring/4f;
            for(int i=0;i<dimensions;i++) {
                float a=-MathUtils.PI/2+MathUtils.PI2*i/dimensions;
                float b=-MathUtils.PI/2+MathUtils.PI2*(i+1)/dimensions;
                ui.renderer().line(batch,cx+MathUtils.cos(a)*r,cy+MathUtils.sin(a)*r,
                    cx+MathUtils.cos(b)*r,cy+MathUtils.sin(b)*r,1,ui.theme().border,alpha);
                if(ring==4) {
                    ui.renderer().line(batch,cx,cy,cx+MathUtils.cos(a)*r,cy+MathUtils.sin(a)*r,1,ui.theme().border,alpha);
                    String label=fitText(category(i), Math.max(0, Math.min(90, width * .34f)), labelMeasure);
                    float lw = ui.fonts().width(null, label, 9);
                    float lx = boundedStart(cx + MathUtils.cos(a) * (r + 13) - lw * .5f, lw, getX() + 8, getWidth() - 16);
                    float ly = boundedStart(cy + MathUtils.sin(a) * (r + 13) + 3 - 9, 9, getY() + y, height) + 9;
                    ui.fonts().draw(batch,label,lx,ly,9,ui.theme().muted,alpha);
                }
            }
        }
        for(int s=0;s<renderSeries.size;s++) {
            ChartSeries item=renderSeries.get(s);if(!item.isVisible()||item.size()==0)continue;
            int n=Math.min(dimensions,item.dimensions(0));float itemAlpha = seriesAlpha(item, alpha);
            Color color=color(s,item);
            if (radarX.length < n) { radarX = new float[n]; radarY = new float[n]; }
            float[] px=radarX,py=radarY;
            for(int i=0;i<n;i++) {float ratio=MathUtils.clamp(item.value(0,i),0,100)/100f;float a=-MathUtils.PI/2+MathUtils.PI2*i/n;
                px[i]=cx+MathUtils.cos(a)*radius*ratio;py[i]=cy+MathUtils.sin(a)*radius*ratio;}
            for(int i=0;i<n;i++) {
                int j=(i+1)%n;ui.renderer().line(batch,px[i],py[i],px[j],py[j],2,color,itemAlpha);
                drawTriangle(batch,cx,cy,px[i],py[i],px[j],py[j],color,itemAlpha*.12f);
                float marker = 3 + pointEmphasis(i) * 2;
                ui.renderer().roundRect(batch,px[i]-marker,py[i]-marker,marker*2,marker*2,marker,color,itemAlpha);
            }
        }
        updateRadarHover(pointerX, pointerY);
    }

    private void drawFunnel(Batch batch,float alpha,float x,float y,float width,float height) {
        ChartSeries item=firstVisible();if(item==null||item.size()==0)return;
        alpha = seriesAlpha(item, alpha);
        int count=item.size();float max=0;for(int i=0;i<count;i++) if(ChartMath.finite(item.value(i)))max=Math.max(max,item.value(i));
        if(max<=0)return;
        float row=height/count;
        for(int i=0;i<count;i++) {
            float value=item.value(i);if(!ChartMath.finite(value))continue;
            float ratio=MathUtils.clamp(value/max,0,1);
            float nextValue=i+1<count?item.value(i+1):0;
            float next=i+1==count?ratio*.65f:ChartMath.finite(nextValue)?MathUtils.clamp(nextValue/max,0,1):0;
            float entry = animation.opacity(item);
            float upper=width*ratio*.82f*entry, lower=width*next*.82f*entry;
            float left=getX()+x+(width-upper)*.5f, right=getX()+x+(width+upper)*.5f;
            float bottom=getY()+y+height-(i+1)*row+2, top=getY()+y+height-i*row-2;
            float lowerLeft=getX()+x+(width-lower)*.5f,lowerRight=getX()+x+(width+lower)*.5f;
            Color c=color(i,item);float mid=(left+right)*.5f;
            // The previous stage's value determines this row's top edge, and
            // the next stage determines its bottom edge. Two triangles cover
            // the whole trapezoid without a central crack or inverted taper.
            drawTriangle(batch,left,top,lowerLeft,bottom,lowerRight,bottom,c,alpha);
            drawTriangle(batch,left,top,lowerRight,bottom,right,top,c,alpha);
            if (pointEmphasis(i) > 0) {
                drawTriangle(batch,left,top,lowerLeft,bottom,lowerRight,bottom,Color.WHITE,alpha*.18f*pointEmphasis(i));
                drawTriangle(batch,left,top,lowerRight,bottom,right,top,Color.WHITE,alpha*.18f*pointEmphasis(i));
            }
            // Use the narrowest trapezoid width under the entire text line.
            // If the stage is too narrow, move its label into the card's
            // right-side gutter instead of reducing it to an unreadable stub.
            float labelWidthLimit = funnelLabelWidth(upper, lower, Math.max(0, top - bottom), 10, 8);
            String fullLabel = category(i) + "  " + compact(value);
            float textWidth = ui.fonts().mediumWidth(null, fullLabel, 10);
            float baseline = (bottom + top) * .5f + 5;
            if (top - bottom >= 12 && textWidth <= labelWidthLimit) {
                ui.fonts().drawMedium(batch, fullLabel, mid - textWidth * .5f, baseline, 10, Color.WHITE, alpha);
            } else if (top - bottom >= 12) {
                float rightEdge = x + (width + upper) * .5f;
                float textBudget = funnelSideLabelBudget(rightEdge, getWidth() - 8, 6, 5, 4);
                String sideLabel = fitText(fullLabel, textBudget, tooltipHeadingMeasure);
                if (!sideLabel.isEmpty()) {
                    float markerX = getX() + rightEdge + 5;
                    ui.renderer().roundRect(batch, markerX, baseline - 7, 6, 6, 3, c, alpha);
                    ui.fonts().drawMedium(batch, sideLabel, markerX + 10, baseline, 10, ui.theme().text, alpha);
                }
            }
        }
        updateFunnelHover(pointerX,pointerY);
    }

    private void drawHeatmap(Batch batch,float alpha,float x,float y,float width,float height) {
        ChartSeries item=firstVisible();if(item==null||item.size()==0)return;
        alpha = seriesAlpha(item, alpha);
        float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY;
        ChartSeries target = animation.source(item);
        for (int i = 0; i < target.size(); i++) if (target.dimensions(i) >= 3
            && ChartMath.validHeatmapCell(target.value(i, 0), target.value(i, 1), target.value(i, 2))) {
            min = Math.min(min, target.value(i, 2)); max = Math.max(max, target.value(i, 2));
        }
        if (!ChartMath.finite(min) || !ChartMath.finite(max)) return;
        if(min==max){min=0;max=1;}
        int rows=0,cols=0;
        for (int i = 0; i < item.size(); i++) if (item.dimensions(i) >= 3
            && ChartMath.validHeatmapCell(item.value(i, 0), item.value(i, 1), item.value(i, 2))) {
            cols = Math.max(cols, (int)item.value(i, 0) + 1);
            rows = Math.max(rows, (int)item.value(i, 1) + 1);
        }
        if(rows==0||cols==0)return;
        float cw=width/cols,ch=height/rows;
        int[] ticks = axisTickIndices(cols, width, 58);
        for (int tick = 0; tick < ticks.length; tick++) {
            int column = ticks[tick];
            LabelSlot slot = categoryLabelSlot(ticks, tick, cols, width, 6);
            String label = fitText(category(column), slot.width, labelMeasure);
            float lw = ui.fonts().width(null, label, 9);
            float lx = boundedStart((column + .5f) * cw - lw * .5f, lw, slot.start, slot.width);
            ui.fonts().draw(batch,label,getX()+x+lx,getY()+y-4,9,ui.theme().muted,alpha);
        }
        int[] rowTicks = axisTickIndices(rows, height, 38);
        for (int rowIndex : rowTicks) {
            int row = rowIndex;
            String raw = row < rowCategories.length ? rowCategories[row] : Integer.toString(row + 1);
            String label = fitText(raw, Math.max(0, x - 16), labelMeasure);
            if (ch >= 12) ui.fonts().draw(batch,label,getX()+x-ui.fonts().width(null, label,9)-8,
                getY()+y+(row+.5f)*ch+3,9,ui.theme().muted,alpha);
        }
        for (int i = 0; i < item.size(); i++) if (item.dimensions(i) >= 3
            && ChartMath.validHeatmapCell(item.value(i, 0), item.value(i, 1), item.value(i, 2))) {
            int column = (int)item.value(i, 0), row = (int)item.value(i, 1);
            float ratio = MathUtils.clamp((item.value(i, 2) - min) / (max - min), 0, 1);
            Color low=ui.theme().accentSoft,high=ui.theme().accent;Color c=heatColor.set(low).lerp(high,ratio);
            float bx=getX()+x+column*cw+1,by=getY()+y+row*ch+1;
            float inset = (1 - animation.opacity(item)) * Math.min(cw, ch) * .2f;
            ui.renderer().roundRect(batch,bx+inset,by+inset,Math.max(1,cw-2-inset*2),Math.max(1,ch-2-inset*2),Math.min(3,cw*.1f),c,alpha);
            if (pointEmphasis(i) > 0) ui.renderer().border(batch,bx,by,Math.max(1,cw-2),Math.max(1,ch-2),
                Math.min(3,cw*.1f),1.5f,ui.theme().text,alpha*pointEmphasis(i));
            if (valuesVisible && cw > 28 && ch > 20) {
                String label = fitText(compact(item.value(i,2)), Math.max(0, cw - 8), legendMeasure);
                Color textColor = c.r*.299f+c.g*.587f+c.b*.114f > .62f ? ui.theme().text : Color.WHITE;
                ui.fonts().draw(batch,label,bx+(cw-2-ui.fonts().width(null, label,10))*.5f,by+ch*.5f+3,10,textColor,alpha);
            }
        }
        updateHeatmapHover(pointerX, pointerY);
    }

    private void drawLegend(Batch batch, float alpha, float x, float y, float width, float height) {
        legendHits.clear();
        for (LegendEntry entry : legendEntries) {
            float rowY = y + 18 + entry.row * 18;
            if (entry.item == null) {
                ui.fonts().draw(batch, entry.label, x + entry.x, rowY + 2, 10, ui.theme().subtle, alpha);
                continue;
            }
            ChartSeries item = entry.item;
            float visibility = animation.sourceOpacity(item);
            float a = alpha * (.35f + .65f * visibility);
            ui.renderer().roundRect(batch, x + entry.x, rowY - 8, 8, 8, 4, color(entry.index, item), a);
            ui.fonts().draw(batch, entry.label, x + entry.x + 13, rowY + 2, 10,
                item.isVisible() ? ui.theme().muted : ui.theme().subtle, alpha);
            if (entry.interactive) legendHits.add(entry.hit);
        }
    }

    private void prepareLegend(float width, float height) {
        long signature = axisSignature * 31 + categoryRevision;
        signature = signature * 31 + Float.floatToIntBits(width);
        signature = signature * 31 + Float.floatToIntBits(height);
        signature = signature * 31 + ui.fonts().generation();
        signature = signature * 31 + ui.localization().getLocale().hashCode();
        signature = signature * 31 + (legendVisible ? 1 : 0);
        if (signature == legendSignature) return;
        legendSignature = signature;
        legendEntries.clear();
        laidOutLegendRows = 0;
        if (!legendVisible || series.size == 0 || width <= 40) return;
        int rowLimit = Math.max(1, (int)(height * .28f / 18));
        int row = 0;
        float cursorX = 14;
        boolean slices = type == ChartType.PIE || type == ChartType.DONUT;
        ChartSeries sliceSeries = null;
        for (ChartSeries item : series) if (item.isVisible()) { sliceSeries = item; break; }
        int count = slices ? sliceSeries == null ? 0 : sliceSeries.size() : series.size;
        for (int i = 0; i < count; i++) {
            ChartSeries item = slices ? sliceSeries : series.get(i);
            String name = slices ? category(i) : item.getName().isEmpty() ? ui.tr("chart.series", i + 1) : item.getName();
            name = fitText(name, Math.max(0, width - 58), legendMeasure);
            float itemWidth = 30 + ui.fonts().width(null, name, 10);
            if (cursorX > 14 && cursorX + itemWidth > width - 14) { row++; cursorX = 14; }
            if (row >= rowLimit) {
                // A huge legend must not consume the plot or draw through its
                // title. Reserve the final row for an honest overflow count.
                int firstHidden = i;
                while (legendEntries.size > 0 && legendEntries.peek().row == rowLimit - 1)
                    firstHidden = legendEntries.pop().index;
                String more = fitText(ui.tr("chart.more", count - firstHidden), width - 28, legendMeasure);
                legendEntries.add(new LegendEntry(null, firstHidden, more, 14, width - 28, rowLimit - 1, false));
                laidOutLegendRows = rowLimit;
                return;
            }
            legendEntries.add(new LegendEntry(item, i, name, cursorX, itemWidth, row, !slices));
            cursorX += itemWidth;
        }
        laidOutLegendRows = count == 0 ? 0 : row + 1;
    }

    private void drawTooltip(Batch batch,float alpha) {
        String category = type == ChartType.HEATMAP && hoverSeriesIndex >= 0 && hoverSeriesIndex < renderSeries.size
            && hoverIndex < renderSeries.get(hoverSeriesIndex).size()
            ? ui.tr("chart.cell", compact(renderSeries.get(hoverSeriesIndex).value(hoverIndex, 0)),
                compact(renderSeries.get(hoverSeriesIndex).value(hoverIndex, 1)))
            : category(hoverIndex);
        String value="";
        ChartSeries selected=null;
        if (type == ChartType.SCATTER && hoverSeriesIndex >= 0 && hoverSeriesIndex < renderSeries.size) {
            selected = renderSeries.get(hoverSeriesIndex);
            if (selected.isVisible() && hoverIndex < selected.size() && selected.dimensions(hoverIndex) > 1) {
                value = selected.getName() + ":  x " + compact(selected.value(hoverIndex, 0))
                    + " · y " + compact(selected.value(hoverIndex, 1));
            }
        } else if(type==ChartType.PIE||type==ChartType.DONUT||type==ChartType.RADAR) selected=firstVisible();
        else if((type==ChartType.HEATMAP || type==ChartType.CANDLESTICK || type==ChartType.BOXPLOT)
            &&hoverSeriesIndex>=0&&hoverSeriesIndex<renderSeries.size) selected=renderSeries.get(hoverSeriesIndex);
        else for(ChartSeries item:renderSeries) if(item.isVisible()&&hoverIndex<item.size()){selected=item;break;}
        if (type == ChartType.RADAR && selected != null && selected.size() > 0
            && hoverIndex < selected.dimensions(0)) {
            value = selected.getName() + ": " + compact(selected.value(0, hoverIndex));
        } else if (type == ChartType.HEATMAP && selected != null && hoverIndex < selected.size()) {
            value = selected.getName() + ": " + compact(selected.value(hoverIndex, 2));
        } else if (type == ChartType.BOXPLOT && selected != null && hoverIndex < selected.size()
            && selected.dimensions(hoverIndex) >= 5) {
            value = selected.getName() + ": " + compact(selected.value(hoverIndex, 0)) + " / "
                + compact(selected.value(hoverIndex, 1)) + " / " + compact(selected.value(hoverIndex, 2))
                + " / " + compact(selected.value(hoverIndex, 3)) + " / " + compact(selected.value(hoverIndex, 4));
        } else if (type == ChartType.CANDLESTICK && selected != null && hoverIndex < selected.size()
            && selected.dimensions(hoverIndex) >= 4) {
            value = selected.getName() + ": O " + compact(selected.value(hoverIndex, 0)) + " · H "
                + compact(selected.value(hoverIndex, 3)) + " · L " + compact(selected.value(hoverIndex, 2))
                + " · C " + compact(selected.value(hoverIndex, 1));
        } else if (value.isEmpty() && selected!=null&&hoverIndex<selected.size()) {
            float amount=selected.value(hoverIndex);
            value=tooltipFormatter==null?selected.getName()+": "+compact(amount):tooltipFormatter.format(this,hoverIndex,category,selected.getName(),amount);
        }
        if(value==null||value.isEmpty())value=category;
        float availableWidth = Math.max(0, getWidth() - 16);
        if (availableWidth < 32 || getHeight() < 42) return;
        float naturalWidth = Math.max(ui.fonts().mediumWidth(null, category,10),ui.fonts().width(null, value,10)) + 20;
        float w = Math.min(availableWidth, Math.max(90, Math.min(300, naturalWidth)));
        int lineLimit = Math.max(2, (int)((getHeight() - 30) / 13));
        String[] heading = wrapText(category, w - 20, Math.min(2, lineLimit - 1), tooltipHeadingMeasure);
        String[] detail = wrapText(value, w - 20, Math.min(4, lineLimit - heading.length), legendMeasure);
        float h = 16 + (heading.length + detail.length) * 13;
        float tx=boundedStart(getX()+pointerX+13,w,getX()+8,getWidth()-16);
        float ty=boundedStart(getY()+pointerY+15,h,getY()+8,getHeight()-16);
        ui.renderer().shadow(batch,tx,ty,w,h,6,alpha);
        ui.renderer().roundRect(batch,tx,ty,w,h,6,ui.theme().overlay,alpha);
        float top = ty + h - 8;
        for (String line : heading) {
            ui.fonts().drawMedium(batch,line,tx+10,top,10,Color.WHITE,alpha);
            top -= 13;
        }
        for (String line : detail) {
            ui.fonts().draw(batch,line,tx+10,top,10,Color.WHITE,alpha*.84f);
            top -= 13;
        }
    }

    private void updateHover(float x,float y) {
        for(LegendHit hit:legendHits)if(hit.contains(x,y)){hoverIndex=-1;return;}
        if(x<plotX||x>plotX+plotWidth||y<plotY||y>plotY+plotHeight){hoverIndex=-1;hoverSeriesIndex=-1;return;}
        if (type == ChartType.RADAR) { updateRadarHover(x, y); return; }
        if (type == ChartType.HEATMAP) { updateHeatmapHover(x, y); return; }
        if (type == ChartType.FUNNEL) { updateFunnelHover(x, y); return; }
        if (type == ChartType.CANDLESTICK || type == ChartType.BOXPLOT) { updateFinancialHover(x, y); return; }
        if (type == ChartType.SCATTER) {
            ChartMath.Range xRange = animatedXRange == null ? ChartMath.dimensionRange(series, 0, false, 4) : animatedXRange;
            updateScatterHover(x, y, plotX, plotY, plotWidth, plotHeight, xRange, valueRange());
            return;
        }
        int count=maxPointCount();if(count<=0){hoverIndex=-1;return;}
        if(type==ChartType.PIE||type==ChartType.DONUT||type==ChartType.GAUGE) {
            ChartSeries item=firstVisible();if(item==null){hoverIndex=-1;return;}
            float cx=plotX+plotWidth*.5f,cy=plotY+plotHeight*.5f;
            float dx=x-cx,dy=y-cy,r=(float)Math.sqrt(dx*dx+dy*dy),angle=(float)Math.toDegrees(Math.atan2(dy,dx));
            if(type==ChartType.GAUGE){
                float outer=Math.min(plotWidth,plotHeight)*.42f;
                hoverIndex=dy>=0&&r<=outer&&r>=outer*.72f?0:-1;
                return;
            }
            float radius=Math.min(plotWidth,plotHeight)*.42f;
            if(r>radius||type==ChartType.DONUT&&r<radius*.56f){hoverIndex=-1;return;}
            // The sectors are drawn clockwise starting at twelve o'clock.
            // Convert the pointer angle to that convention before hit testing.
            float clockwise = (90f - angle) % 360;
            if (clockwise < 0) clockwise += 360;
            hoverIndex = clockwise > 360 * animation.opacity(item) ? -1 : ChartMath.pieSliceAt(item, clockwise);
            return;
        }
        hoverIndex=ChartMath.categoryAt(x-plotX,count,plotWidth);
    }

    private void updateIndexHover(int count,float x,float width) {
        if(pointerX<0||pointerY<0)return;
        if(pointerX<x||pointerX>x+width||pointerY<plotY||pointerY>plotY+plotHeight){hoverIndex=-1;return;}
        hoverIndex=ChartMath.categoryAt(pointerX-x,count,width);
    }

    private void updateFinancialHover(float x, float y) {
        hoverIndex = hoverSeriesIndex = -1;
        int count = maxPointCount();
        if (count == 0 || x < plotX || x > plotX + plotWidth || y < plotY || y > plotY + plotHeight) return;
        int category = ChartMath.categoryAt(x - plotX, count, plotWidth);
        boolean candle = type == ChartType.CANDLESTICK;
        int dimensions = candle ? 4 : 5;
        float band = plotWidth / count, total = financialWeight(dimensions), preceding = 0, best = Float.POSITIVE_INFINITY;
        ChartMath.Range range = valueRange();
        for (int s = 0; s < renderSeries.size; s++) {
            ChartSeries item = renderSeries.get(s);
            if (!item.isVisible() || !hasTuple(item, dimensions)) continue;
            float weight = animation.opacity(item);
            float center = plotX + indexX(category, count, plotWidth) + financialSeriesOffset(band, preceding, weight, total);
            float halfWidth = financialSeriesWidth(band, weight, total, candle ? 18 : 26) * .5f + 7;
            preceding += weight;
            if (weight <= .01f || category >= item.size() || item.dimensions(category) < dimensions) continue;
            float low = item.value(category, candle ? 2 : 0), high = item.value(category, candle ? 3 : 4);
            if (!ChartMath.finite(low) || !ChartMath.finite(high)) continue;
            float bottom = plotY + range.normalize(low) * plotHeight, top = plotY + range.normalize(high) * plotHeight;
            float distance = Math.abs(x - center);
            if (distance <= halfWidth && y >= Math.min(bottom, top) - 7 && y <= Math.max(bottom, top) + 7 && distance < best) {
                best = distance; hoverIndex = category; hoverSeriesIndex = s;
            }
        }
    }

    private void updateFunnelHover(float x, float y) {
        hoverIndex = -1;
        hoverSeriesIndex = -1;
        ChartSeries item = firstVisible();
        if (item == null || item.size() == 0 || y < plotY || y >= plotY + plotHeight) return;
        float max = 0;
        for (int i = 0; i < item.size(); i++) if (ChartMath.finite(item.value(i))) max = Math.max(max, item.value(i));
        if (max <= 0) return;
        float rowHeight = plotHeight / item.size();
        int index = MathUtils.clamp((int)((plotY + plotHeight - y) / rowHeight), 0, item.size() - 1);
        float value = item.value(index), next = index + 1 < item.size() ? item.value(index + 1) : value*.65f;
        if (!ChartMath.finite(value) || !ChartMath.finite(next)) return;
        float top = plotY + plotHeight - index * rowHeight - 2;
        float bottom = plotY + plotHeight - (index + 1) * rowHeight + 2;
        if (y < bottom || y > top || top <= bottom) return;
        float progress = (top - y) / (top - bottom);
        float halfWidth = plotWidth * .41f * animation.opacity(item) * MathUtils.lerp(MathUtils.clamp(value / max, 0, 1),
            MathUtils.clamp(next / max, 0, 1), progress);
        if (Math.abs(x - plotX - plotWidth * .5f) <= halfWidth) {
            hoverIndex = index;
            hoverSeriesIndex = renderSeries.indexOf(item, true);
        }
    }

    private void updateScatterHover(float localX, float localY, float x, float y, float width, float height,
                                    ChartMath.Range xRange, ChartMath.Range yRange) {
        hoverIndex = -1;
        hoverSeriesIndex = -1;
        if (localX < 0 || localY < 0 || width <= 0 || height <= 0) return;
        float bestDistance2 = 14 * 14;
        for (int s = 0; s < renderSeries.size; s++) {
            ChartSeries item = renderSeries.get(s);
            if (!item.isVisible()) continue;
            for (int i = 0; i < item.size(); i++) {
                if (item.dimensions(i) < 2) continue;
                float vx = item.value(i, 0), vy = item.value(i, 1);
                if (!ChartMath.finite(vx) || !ChartMath.finite(vy)) continue;
                float px = x + xRange.normalize(vx) * width;
                float py = y + yRange.normalize(vy) * height * animation.opacity(item);
                float dx = localX - px, dy = localY - py;
                float distance2 = dx * dx + dy * dy;
                if (distance2 <= bestDistance2) {
                    bestDistance2 = distance2;
                    hoverSeriesIndex = s;
                    hoverIndex = i;
                }
            }
        }
    }

    private void updateRadarHover(float x, float y) {
        ChartSeries item = firstVisible();
        hoverIndex = -1;
        hoverSeriesIndex = -1;
        if (item == null || item.size() == 0) return;
        int dimensions = item.dimensions(0);
        if (dimensions < 3) return;
        float cx = plotX + plotWidth * .5f, cy = plotY + plotHeight * .5f;
        float dx = x - cx, dy = y - cy;
        float radius = (float)Math.sqrt(dx * dx + dy * dy);
        if (radius > Math.min(plotWidth, plotHeight) * .43f) return;
        float angle = (float)Math.atan2(dy, dx) + MathUtils.PI * .5f;
        if (angle < 0) angle += MathUtils.PI2;
        hoverIndex = MathUtils.floor(angle / MathUtils.PI2 * dimensions + .5f) % dimensions;
        hoverSeriesIndex = renderSeries.indexOf(item, true);
    }

    private void updateHeatmapHover(float x, float y) {
        hoverIndex = -1;
        hoverSeriesIndex = -1;
        if (x < plotX || x > plotX + plotWidth || y < plotY || y > plotY + plotHeight) return;
        ChartSeries item = firstVisible();
        if (item == null) return;
        int columns = 0, rows = 0;
        for (ChartSeries current : renderSeries) if (current.isVisible()) for (int i = 0; i < current.size(); i++) if (current.dimensions(i) >= 3
            && ChartMath.validHeatmapCell(current.value(i, 0), current.value(i, 1), current.value(i, 2))) {
            columns = Math.max(columns, (int)current.value(i, 0) + 1);
            rows = Math.max(rows, (int)current.value(i, 1) + 1);
        }
        if (columns == 0 || rows == 0) return;
        int column = MathUtils.clamp((int)((x - plotX) / plotWidth * columns), 0, columns - 1);
        int row = MathUtils.clamp((int)((y - plotY) / plotHeight * rows), 0, rows - 1);
        for (int s = 0; s < renderSeries.size; s++) {
            ChartSeries current = renderSeries.get(s);
            if (!current.isVisible()) continue;
            for (int i = 0; i < current.size(); i++) if (current.dimensions(i) >= 3
                && ChartMath.validHeatmapCell(current.value(i, 0), current.value(i, 1), current.value(i, 2))
                && (int)current.value(i, 0) == column && (int)current.value(i, 1) == row) {
                hoverSeriesIndex = s;
                hoverIndex = i;
                return;
            }
        }
    }

    private int maxPointCount() { int count=categories.length;for(ChartSeries item:renderSeries)if(item.size()>count)count=item.size();return count; }
    private int visibleSeriesCount() { int count=0;for(ChartSeries item:renderSeries)if(item.isVisible())count++;return count; }
    private ChartSeries firstVisible() { for(ChartSeries item:renderSeries)if(item.isVisible())return item;return null; }
    private boolean isStacked() {
        return type == ChartType.STACKED_BAR || stacked
            && (type == ChartType.BAR || type == ChartType.LINE || type == ChartType.AREA);
    }
    private float indexX(int index,int count,float width) { return ChartMath.categoryCenter(index,count,width); }
    private Color color(int index,ChartSeries item) { return item.getColor()==null?PALETTE[index%PALETTE.length]:item.getColor(); }
    private static String compact(float value) {
        if(!ChartMath.finite(value))return "–";
        float absolute=Math.abs(value);
        if(absolute>=1_000_000)return trim(value/1_000_000)+"M";
        if(absolute>=10_000)return trim(value/1_000)+"k";
        return trim(value);
    }
    private static String trim(float value) {
        if(value==(int)value)return Integer.toString((int)value);
        return String.format(java.util.Locale.ROOT,"%.1f",value);
    }

    // These layout helpers deliberately take a measurement function rather
    // than a font/GL context, so narrow-screen invariants can be tested with
    // proportional or CJK metrics without creating a graphics application.
    interface TextMeasure { float width(String text); }

    static String fitText(String text, float width, TextMeasure measure) {
        if (text == null || text.isEmpty() || !ChartMath.finite(width) || width <= 0) return "";
        String value = singleLine(text);
        if (measure.width(value) <= width) return value;
        String ellipsis = "…";
        if (measure.width(ellipsis) > width) return "";
        int[] boundaries = UiTextBoundary.boundaries(value);
        int low = 0, high = boundaries.length - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            int end = boundaries[mid];
            if (measure.width(value.substring(0, end) + ellipsis) <= width) low = mid;
            else high = mid - 1;
        }
        return value.substring(0, boundaries[low]).trim() + ellipsis;
    }

    static String[] wrapText(String text, float width, int maxLines, TextMeasure measure) {
        if (text == null || text.isEmpty() || width <= 0 || !ChartMath.finite(width) || maxLines <= 0) return new String[0];
        List<String> lines = new ArrayList<String>(maxLines);
        String remaining = text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        while (!remaining.isEmpty() && lines.size() < maxLines) {
            if (lines.size() == maxLines - 1) {
                lines.add(fitText(remaining, width, measure));
                break;
            }
            int newline = remaining.indexOf('\n');
            String paragraph = newline < 0 ? remaining : remaining.substring(0, newline);
            if (measure.width(paragraph) <= width) {
                lines.add(paragraph);
                remaining = newline < 0 ? "" : remaining.substring(newline + 1);
                continue;
            }
            int[] boundaries = UiTextBoundary.boundaries(paragraph);
            int low = 0, high = boundaries.length - 1;
            while (low < high) {
                int mid = (low + high + 1) >>> 1;
                if (measure.width(paragraph.substring(0, boundaries[mid])) <= width) low = mid;
                else high = mid - 1;
            }
            if (low == 0) {
                lines.add(fitText(paragraph, width, measure));
                break;
            }
            int end = boundaries[low];
            int wordBreak = -1;
            for (int i = 0; i < end;) {
                int codePoint = paragraph.codePointAt(i);
                if (Character.isWhitespace(codePoint)) wordBreak = i;
                i += Character.charCount(codePoint);
            }
            if (wordBreak > 0 && end < paragraph.length() && !Character.isWhitespace(paragraph.codePointAt(end)))
                end = wordBreak;
            lines.add(paragraph.substring(0, end).trim());
            remaining = remaining.substring(end);
            while (!remaining.isEmpty() && remaining.charAt(0) != '\n' && Character.isWhitespace(remaining.charAt(0)))
                remaining = remaining.substring(1);
        }
        return lines.toArray(new String[lines.size()]);
    }

    private static String singleLine(String text) {
        return text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    static float boundedStart(float desired, float contentSize, float start, float availableSize) {
        return Math.max(start, Math.min(desired, start + Math.max(0, availableSize - contentSize)));
    }

    static int[] axisTickIndices(int categories, float width, float minimumSpacing) {
        if (categories <= 0 || width <= 0 || !ChartMath.finite(width)) return new int[0];
        float band = width / categories;
        int step = Math.max(1, (int)Math.ceil(Math.max(1, minimumSpacing) / band));
        int count = 1 + (categories - 1) / step;
        int[] indices = new int[count];
        if (count == 1) { indices[0] = categories / 2; return indices; }
        for (int i = 0; i < count; i++) indices[i] = Math.round(i * (categories - 1f) / (count - 1));
        return indices;
    }

    static LabelSlot categoryLabelSlot(int[] ticks, int index, int categories, float width, float gap) {
        float center = ChartMath.categoryCenter(ticks[index], categories, width);
        float start = index == 0 ? 0 : (ChartMath.categoryCenter(ticks[index - 1], categories, width) + center) * .5f;
        float end = index == ticks.length - 1 ? width : (ChartMath.categoryCenter(ticks[index + 1], categories, width) + center) * .5f;
        float inset = Math.min(Math.max(0, gap) * .5f, (end - start) * .5f);
        return new LabelSlot(start + inset, Math.max(0, end - start - inset * 2));
    }

    static float funnelLabelWidth(float upper, float lower, float rowHeight, float textHeight, float padding) {
        if (rowHeight <= 0) return 0;
        float widthAtTextEdge = (upper + lower) * .5f
            - Math.abs(upper - lower) * Math.min(.5f, Math.max(0, textHeight) / (2 * rowHeight));
        return Math.max(0, widthAtTextEdge - Math.max(0, padding) * 2);
    }

    static float funnelSideLabelBudget(float segmentRightEdge, float cardRightEdge,
                                       float markerWidth, float markerGap, float edgePadding) {
        if (!ChartMath.finite(segmentRightEdge) || !ChartMath.finite(cardRightEdge)
            || !ChartMath.finite(markerWidth) || !ChartMath.finite(markerGap) || !ChartMath.finite(edgePadding)) return 0;
        return Math.max(0, cardRightEdge - segmentRightEdge - Math.max(0, markerWidth)
            - Math.max(0, markerGap) * 2 - Math.max(0, edgePadding));
    }

    static final class LabelSlot {
        final float start, width;
        LabelSlot(float start, float width) { this.start = start; this.width = width; }
    }

    private static final class LegendEntry {
        final ChartSeries item;
        final int index, row;
        final String label;
        final float x, width;
        final boolean interactive;
        final LegendHit hit;
        LegendEntry(ChartSeries item, int index, String label, float x, float width, int row, boolean interactive) {
            this.item = item; this.index = index; this.label = label; this.x = x;
            this.width = width; this.row = row; this.interactive = interactive;
            hit = interactive ? new LegendHit(item, x - 3, 7 + row * 18, width, 17) : null;
        }
    }

    private static final class LegendHit {
        final ChartSeries series;final float x,y,width,height;
        LegendHit(ChartSeries series,float x,float y,float width,float height){this.series=series;this.x=x;this.y=y;this.width=width;this.height=height;}
        boolean contains(float px,float py){return px>=x&&px<=x+width&&py>=y&&py<=y+height;}
    }
}
