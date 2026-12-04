package com.lzt841.gdxui.data;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiTokens;
import com.lzt841.gdxui.widget.UiScrollPane;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;

/** Sortable, selectable data table. Place in UiScrollPane for long datasets. */
public class UiDataTable extends UiControl {
    private final String[] columns;
    private String[][] rows = new String[0][];
    private float[] weights;
    private int selected = -1;
    private int sortedColumn = -1;
    private boolean ascending = true;
    private int hitColumn = -1;
    private int hitRow = -1;
    private int releasedColumn = -1, releasedRow = -1, activePointer = -1;
    private boolean pointerReleaseReady, activationValid;
    private int hoveredRow = -1;
    private Consumer<String[]> selection;
    private final Vector2 cullPoint = new Vector2();
    private static final float HEADER = UiTokens.HEIGHT_TOUCH_TARGET, ROW = UiTokens.HEIGHT_TOUCH_TARGET;

    public UiDataTable(UiContext ui, String... columns) {
        super(ui);
        if (columns == null || columns.length == 0) throw new IllegalArgumentException("Columns are required");
        this.columns = Arrays.copyOf(columns, columns.length);
        for (String column : this.columns) if (column == null) throw new IllegalArgumentException("Column labels cannot be null");
        weights = new float[columns.length];
        Arrays.fill(weights, 1f / columns.length);
        addCaptureListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (isDisabled() || button != Input.Buttons.LEFT || activePointer != -1) return false;
                activePointer = pointer;
                hitColumn = headerAt(x, y) ? columnAt(x) : -1;
                hitRow = rowAt(x, y);
                releasedColumn = releasedRow = -1;
                pointerReleaseReady = false;
                return true;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != activePointer) return;
                releasedColumn = !event.isTouchFocusCancel() && headerAt(x, y) ? columnAt(x) : -1;
                releasedRow = event.isTouchFocusCancel() ? -1 : rowAt(x, y);
                pointerReleaseReady = true;
            }
        });
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return !isDisabled() && button == Input.Buttons.LEFT && pointer == activePointer;
            }
            @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer == activePointer) clearPointer();
            }
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (isDisabled() || rows.length == 0) return false;
                if (keycode == Input.Keys.DOWN) { select(Math.min(rows.length - 1, selected + 1)); return true; }
                if (keycode == Input.Keys.UP) { select(Math.max(0, selected - 1)); return true; }
                if (keycode == Input.Keys.HOME) { select(0); return true; }
                if (keycode == Input.Keys.END) { select(rows.length - 1); return true; }
                return false;
            }
            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                int next = isDisabled() ? -1 : rowAt(x, y);
                if (hoveredRow != next) { hoveredRow = next; ui.requestRendering(); }
                return false;
            }
            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1 && hoveredRow != -1) { hoveredRow = -1; ui.requestRendering(); }
            }
        });
    }

    public UiDataTable weights(float... values) {
        if (values == null || values.length != columns.length) throw new IllegalArgumentException("One weight per column is required");
        float total = 0;
        for (float value : values) { if (value <= 0 || !Float.isFinite(value)) throw new IllegalArgumentException("Weights must be positive"); total += value; }
        if (!Float.isFinite(total)) throw new IllegalArgumentException("Total column weight must be finite");
        weights = Arrays.copyOf(values, values.length);
        for (int i = 0; i < weights.length; i++) weights[i] /= total;
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }

    public void setRows(String[][] values) {
        if (values == null) values = new String[0][];
        String[][] next = new String[values.length][];
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null || values[i].length != columns.length)
                throw new IllegalArgumentException("Every row must match the column count");
            next[i] = Arrays.copyOf(values[i], columns.length);
        }
        rows = next;
        selected = -1;
        sortedColumn = -1;
        hoveredRow = -1;
        clearPointer();
        invalidateHierarchy();
        ui.requestRendering();
    }
    public int getRowCount() { return rows.length; }
    public int getSelectedIndex() { return selected; }
    public String[] getSelectedRow() { return selected < 0 ? null : Arrays.copyOf(rows[selected], columns.length); }
    public UiDataTable onSelection(Consumer<String[]> callback) { selection = callback; return this; }

    private int columnAt(float x) {
        if (x < 0 || x >= getWidth()) return -1;
        float end = 0;
        for (int i = 0; i < weights.length; i++) { end += weights[i] * getWidth(); if (x < end) return i; }
        return weights.length - 1;
    }
    private boolean headerAt(float x, float y) { return x >= 0 && x < getWidth() && y >= getHeight() - headerHeight() && y < getHeight(); }
    private int rowAt(float x, float y) {
        return x < 0 || x >= getWidth() ? -1 : rowAt(y, getHeight(), headerHeight(), rowHeight(), rows.length);
    }
    static int rowAt(float y, float height, float header, float rowHeight, int count) {
        if (y < 0 || y >= height - header || rowHeight <= 0) return -1;
        int index = (int)Math.ceil((height - header - y) / rowHeight) - 1;
        return index >= 0 && index < count ? index : -1;
    }
    static boolean matchingRelease(int pressed, int released) { return pressed >= 0 && pressed == released; }
    private void clearPointer() {
        activePointer = -1;
        hitColumn = hitRow = releasedColumn = releasedRow = -1;
        pointerReleaseReady = false;
    }
    private float headerHeight() { return Math.max(HEADER, 11 * ui.fonts().getScaleMultiplier() * 1.45f + 18); }
    private float rowHeight() { return Math.max(ROW, 12 * ui.fonts().getScaleMultiplier() * 1.45f + 16); }
    private void select(int index) {
        if (index < 0 || index >= rows.length || selected == index) return;
        selected = index;
        for (Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (!(parent instanceof UiScrollPane)) continue;
            UiScrollPane pane = (UiScrollPane)parent;
            localToActorCoordinates(pane.getActor(), cullPoint.set(0, getHeight() - headerHeight() - (selected + 1) * rowHeight()));
            pane.scrollTo(cullPoint.x, cullPoint.y, getWidth(), rowHeight(), false, false);
            pane.updateVisualScroll();
        }
        if (selection != null) selection.accept(getSelectedRow());
        ui.requestRendering();
    }
    public void sort(final int column, boolean ascending) {
        if (column < 0 || column >= columns.length) throw new IllegalArgumentException("Invalid column");
        String[] previous = selected >= 0 ? rows[selected] : null;
        clearPointer();
        this.ascending = ascending;
        this.sortedColumn = column;
        final int direction = ascending ? 1 : -1;
        Arrays.sort(rows, new Comparator<String[]>() {
            @Override public int compare(String[] left, String[] right) {
                return direction * String.valueOf(left[column]).compareToIgnoreCase(String.valueOf(right[column]));
            }
        });
        if (previous != null) for (int i = 0; i < rows.length; i++) if (rows[i] == previous) selected = i;
        ui.requestRendering();
    }
    @Override protected boolean handlesActivationKey(int keycode) { return false; }
    @Override protected void activated() {
        activationValid = pointerReleaseReady && !isDisabled();
        if (activationValid && matchingRelease(hitColumn, releasedColumn)) sort(hitColumn, sortedColumn != hitColumn || !ascending);
        else if (activationValid && matchingRelease(hitRow, releasedRow)) select(hitRow);
        else activationValid = false;
    }
    @Override protected boolean shouldInvokeClickCallback() { return activationValid; }
    @Override protected void interactionCancelled() { clearPointer(); hoveredRow = -1; activationValid = false; }
    @Override public float getPrefWidth() { return 540; }
    @Override public float getMinWidth() { return 120; }
    @Override public float getPrefHeight() { return headerHeight() + rowHeight() * rows.length; }

    private float textWidth(String text, float size, boolean medium) { return medium ? ui.fonts().mediumWidth(text, size) : ui.fonts().width(text, size); }
    private String clip(String text, float width, float size, boolean medium) {
        if (text == null || width <= 0) return "";
        if (textWidth(text, size, medium) <= width) return text;
        if (textWidth("...", size, medium) > width) return "";
        int[] boundaries = UiTextBoundary.boundaries(text);
        int low = 0, high = boundaries.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (textWidth(text.substring(0, boundaries[middle]) + "...", size, medium) <= width) low = middle;
            else high = middle - 1;
        }
        return text.substring(0, boundaries[low]) + "...";
    }
    @Override public void draw(Batch batch, float parentAlpha) {
        float alpha = parentAlpha * getColor().a * (isDisabled() ? .45f : 1);
        float top = getY() + getHeight();
        float header = headerHeight(), rowHeight = rowHeight();
        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_SURFACE, ui.theme().surface, alpha);
        ui.renderer().roundRect(batch, getX(), top - header, getWidth(), header, UiTokens.RADIUS_SURFACE, ui.theme().surfaceAlt, alpha);
        ui.renderer().rect(batch, getX(), top - header, getWidth(), Math.min(header - 8, 8), ui.theme().surfaceAlt, alpha);
        float x = getX();
        for (int column = 0; column < columns.length; column++) {
            float width = getWidth() * weights[column];
            String caption = clip(columns[column], width - 40, 11, true);
            ui.fonts().drawMedium(batch, caption, x + 14, ui.fonts().centeredMediumBaseline(top - header, header, 11), 11, ui.theme().muted, alpha);
            if (sortedColumn == column && width >= 28) {
                float centerX = x + width - 18, centerY = top - header * .5f;
                float outerY = centerY + (ascending ? -2 : 2), tipY = centerY + (ascending ? 2 : -2);
                ui.renderer().line(batch, centerX - 4, outerY, centerX, tipY, 1.5f, ui.theme().accent, alpha);
                ui.renderer().line(batch, centerX, tipY, centerX + 4, outerY, 1.5f, ui.theme().accent, alpha);
            }
            x += width;
        }
        float visibleBottom = 0, visibleTop = getHeight();
        for (Actor parent = getParent(); parent != null; parent = parent.getParent()) {
            if (!(parent instanceof UiScrollPane)) continue;
            parent.localToActorCoordinates(this, cullPoint.set(0, 0));
            float bottom = cullPoint.y;
            parent.localToActorCoordinates(this, cullPoint.set(0, parent.getHeight()));
            visibleBottom = Math.max(visibleBottom, Math.min(bottom, cullPoint.y));
            visibleTop = Math.min(visibleTop, Math.max(bottom, cullPoint.y));
        }
        int firstRow = firstVisibleRow(getHeight(), header, rowHeight, visibleTop, rows.length);
        int lastRow = lastVisibleRow(getHeight(), header, rowHeight, visibleBottom, rows.length);
        for (int row = firstRow; row < lastRow; row++) {
            float y = top - header - (row + 1) * rowHeight;
            if (row == selected) {
                ui.renderer().rect(batch, getX(), y, getWidth(), rowHeight, ui.theme().accentSoft, alpha * .68f);
                ui.renderer().roundRect(batch, getX() + 1, y + 10, 2, rowHeight - 20, 1, ui.theme().accent, alpha);
            }
            else if (row == hoveredRow) ui.renderer().rect(batch, getX(), y, getWidth(), rowHeight, ui.theme().hover, alpha * .65f);
            ui.renderer().line(batch, getX(), y, getX() + getWidth(), y, 1, ui.theme().border, alpha * .55f);
            x = getX();
            for (int column = 0; column < columns.length; column++) {
                float width = getWidth() * weights[column];
                String value = rows[row][column];
                ui.fonts().draw(batch, clip(value, width - 28, 12, false), x + 14, ui.fonts().centeredBaseline(y, rowHeight, 12), 12,
                    "Ready".equals(value) ? ui.theme().success : column == 0 ? ui.theme().text : ui.theme().muted, alpha);
                x += width;
            }
        }
        ui.renderer().border(batch, getX(), getY(), getWidth(), getHeight(), UiTokens.RADIUS_SURFACE, UiTokens.BORDER_WIDTH, ui.theme().border, alpha);
        drawFocus(batch, alpha, UiTokens.RADIUS_SURFACE);
    }
    static int firstVisibleRow(float height, float header, float rowHeight, float visibleTop, int count) {
        if (rowHeight <= 0) return 0;
        return Math.max(0, Math.min(count, (int)Math.floor((height - header - visibleTop) / rowHeight)));
    }
    static int lastVisibleRow(float height, float header, float rowHeight, float visibleBottom, int count) {
        if (rowHeight <= 0) return 0;
        return Math.max(0, Math.min(count, (int)Math.ceil((height - header - visibleBottom) / rowHeight)));
    }
}
