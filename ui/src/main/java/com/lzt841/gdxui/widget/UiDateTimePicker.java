package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;

import java.util.function.Consumer;
import java.util.function.BiConsumer;

/** Modern calendar/time popover with touch, mouse and keyboard month navigation. */
public final class UiDateTimePicker extends UiButton {
    public enum Mode { DATE, TIME, DATE_TIME, MONTH, YEAR }
    /** Smallest editable/displayed unit. Values above the selected precision are normalised on commit. */
    public enum Precision { YEAR, MONTH, DAY, HOUR, MINUTE, SECOND }
    private UiDateTime value = UiDateTime.today();
    private Mode mode = Mode.DATE_TIME;
    private int minuteStep = 1;
    private Precision precision = Precision.MINUTE;
    /** Monday=0 through Sunday=6. */
    private int firstDayOfWeek;
    private UiDateTime minimum, maximum;
    private UiDateTime rangeStart, rangeEnd;
    private Consumer<UiDateTime> change;
    private BiConsumer<UiDateTime, UiDateTime> rangeChange;
    private boolean rangeSelection;
    private Popup popup;
    private UiDateTime captionValue, captionStart, captionEnd;
    private Mode captionMode;
    private Precision captionPrecision;
    private boolean captionRange;
    private String caption;

    public UiDateTimePicker(UiContext ui) {
        super(ui, "", UiButton.Variant.SECONDARY);
        setSize(224, UiTokens.HEIGHT_CONTROL);
        leftAligned(true).icon(UiIcon.GRID).trailingIcon(UiIcon.CHEVRON_DOWN);
        accessibleName(ui.tr("date.choose"));
    }
    public UiDateTimePicker(UiContext ui, UiDateTime initialValue) { this(ui); if (initialValue != null) value = initialValue; }
    public UiDateTimePicker mode(Mode mode) {
        Mode next = mode == null ? Mode.DATE_TIME : mode;
        if (this.mode != next && popup != null) close();
        this.mode = next;
        return this;
    }
    public Mode getMode() { return mode; }
    /** Sets the minute increment shared by the mouse, touch and keyboard steppers. */
    public UiDateTimePicker minuteStep(int minutes) {
        if (minutes < 1 || minutes > 60) throw new IllegalArgumentException("Minute step must be between 1 and 60");
        minuteStep = minutes;
        if (popup != null) popup.minuteEditor.setStep(minutes);
        ui.requestRendering();
        return this;
    }
    public int getMinuteStep() { return minuteStep; }
    public UiDateTimePicker precision(Precision value) {
        precision = value == null ? Precision.MINUTE : value;
        if (popup != null) close();
        setValue(this.value);
        return this;
    }
    public Precision getPrecision() { return precision; }
    /** Configures the selected range while keeping the picker value at the start. */
    public UiDateTimePicker selectionRange(UiDateTime start, UiDateTime end) {
        if (start != null && end != null && start.isAfter(end))
            throw new IllegalArgumentException("Range start must not be after range end");
        rangeStart = start == null ? null : normalize(clamp(start));
        rangeEnd = end == null ? null : normalize(clamp(end));
        if (rangeStart != null) setValue(rangeStart);
        return this;
    }
    public UiDateTime getRangeStart() { return rangeStart; }
    public UiDateTime getRangeEnd() { return rangeEnd; }
    public UiDateTimePicker clearSelectionRange() { rangeStart = rangeEnd = null; return this; }
    /** Turns the calendar into an interactive two-endpoint range selector. */
    public UiDateTimePicker rangeSelection(boolean enabled) { rangeSelection = enabled; return this; }
    public boolean isRangeSelection() { return rangeSelection; }
    public UiDateTimePicker onRangeChange(BiConsumer<UiDateTime, UiDateTime> listener) { rangeChange = listener; return this; }
    public int getFirstDayOfWeek() { return firstDayOfWeek; }
    public UiDateTimePicker firstDayOfWeek(int mondayBasedIndex) {
        if (mondayBasedIndex < 0 || mondayBasedIndex > 6)
            throw new IllegalArgumentException("First day must be Monday=0 through Sunday=6");
        if (firstDayOfWeek != mondayBasedIndex) {
            firstDayOfWeek = mondayBasedIndex;
            if (popup != null) { popup.hoveredDay = -1; popup.revealSelected(); }
        }
        return this;
    }
    public UiDateTime getValue() { return value; }
    public UiDateTimePicker setValue(UiDateTime value) {
        if (value == null) throw new IllegalArgumentException("Date/time value is required");
        this.value = normalize(clamp(value));
        if (popup != null) popup.syncValue(this.value);
        ui.requestRendering(); return this;
    }
    public UiDateTimePicker onChange(Consumer<UiDateTime> listener) { change = listener; return this; }
    /** Restricts accepted values. A null endpoint is unbounded. */
    public UiDateTimePicker range(UiDateTime minimum, UiDateTime maximum) {
        if (minimum != null && maximum != null && minimum.isAfter(maximum))
            throw new IllegalArgumentException("Minimum date/time must not be after maximum");
        this.minimum = minimum; this.maximum = maximum;
        setValue(clamp(value));
        return this;
    }
    public UiDateTime getMinimum() { return minimum; }
    public UiDateTime getMaximum() { return maximum; }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        if (isDisabled() || isOpen() || getStage() == null) return;
        popup = new Popup(getStage()); getStage().addActor(popup); getStage().setKeyboardFocus(popup);
        getStage().setScrollFocus(popup); ui.requestRendering();
    }
    public void close() {
        if (popup == null) return;
        Stage stage = popup.getStage();
        Actor previousScroll = popup.previousScroll;
        Actor focus = stage == null ? null : stage.getKeyboardFocus();
        boolean restore = stage != null && (focus == popup || focus != null && focus.isDescendantOf(popup));
        popup.remove(); popup = null;
        if (stage != null) {
            if (restore) stage.setKeyboardFocus(getStage() == stage ? this : null);
            stage.setScrollFocus(previousScroll != null && previousScroll.getStage() == stage ? previousScroll : null);
        }
        ui.requestRendering();
    }
    @Override protected void activated() { if (isOpen()) close(); else open(); super.activated(); }
    @Override public void setDisabled(boolean disabled) { super.setDisabled(disabled); if (disabled) close(); }
    @Override protected void interactionCancelled() { super.interactionCancelled(); close(); }
    @Override public boolean remove() { close(); return super.remove(); }

    private void commit(UiDateTime next) {
        next = normalize(clamp(next));
        if (next.equals(value)) return;
        value = next;
        if (change != null) change.accept(value);
        ui.requestRendering();
    }
    private UiDateTime clamp(UiDateTime candidate) {
        if (minimum != null && candidate.isBefore(minimum)) return minimum;
        if (maximum != null && candidate.isAfter(maximum)) return maximum;
        return candidate;
    }
    private UiDateTime normalize(UiDateTime candidate) {
        if (candidate == null) return null;
        if (mode == Mode.YEAR) return new UiDateTime(candidate.year, 1, 1, 0, 0, 0);
        if (mode == Mode.MONTH) return new UiDateTime(candidate.year, candidate.month, 1, 0, 0, 0);
        switch (precision) {
            case YEAR: return new UiDateTime(candidate.year, 1, 1, 0, 0, 0);
            case MONTH: return new UiDateTime(candidate.year, candidate.month, 1, 0, 0, 0);
            case DAY: return new UiDateTime(candidate.year, candidate.month, candidate.day, 0, 0, 0);
            case HOUR: return new UiDateTime(candidate.year, candidate.month, candidate.day, candidate.hour, 0, 0);
            case SECOND: return candidate;
            case MINUTE:
            default: return new UiDateTime(candidate.year, candidate.month, candidate.day, candidate.hour, candidate.minute, 0);
        }
    }
    private boolean hasTime() { return mode == Mode.TIME || mode == Mode.DATE_TIME; }
    private boolean dateAvailable(UiDateTime candidate) {
        if (candidate == null) return false;
        if (minimum != null && compareDate(candidate, minimum) < 0) return false;
        return maximum == null || compareDate(candidate, maximum) <= 0;
    }
    private static int compareDate(UiDateTime left, UiDateTime right) {
        if (left.year != right.year) return left.year < right.year ? -1 : 1;
        if (left.month != right.month) return left.month < right.month ? -1 : 1;
        return Integer.compare(left.day, right.day);
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        setText(caption());
        accessibleName(ui.tr(mode == Mode.DATE || mode == Mode.MONTH || mode == Mode.YEAR ? "date.chooseDate" : "date.choose"));
        selected(isOpen());
        super.draw(batch, parentAlpha);
    }

    String caption() {
        if (caption == null || captionMode != mode || captionPrecision != precision || captionRange != rangeSelection
            || !sameDate(captionValue, value) || !sameDate(captionStart, rangeStart) || !sameDate(captionEnd, rangeEnd)) {
            caption = rangeSelection && rangeStart != null && rangeEnd != null
                ? displayValue(rangeStart) + " – " + displayValue(rangeEnd) : displayValue(value);
            captionValue = value; captionStart = rangeStart; captionEnd = rangeEnd;
            captionMode = mode; captionPrecision = precision; captionRange = rangeSelection;
        }
        return caption;
    }
    private static boolean sameDate(UiDateTime left, UiDateTime right) {
        return left == right || left != null && left.equals(right);
    }
    private String displayValue(UiDateTime value) {
        if (mode == Mode.MONTH) return String.format(java.util.Locale.ROOT, "%04d-%02d", value.year, value.month);
        if (mode == Mode.YEAR) return String.format(java.util.Locale.ROOT, "%04d", value.year);
        return mode == Mode.TIME ? formattedTime(value) : mode == Mode.DATE ? dateText(value) : formatted(value);
    }
    @Override public float getPrefWidth() { return rangeSelection ? 300 : mode == Mode.DATE_TIME ? 224 : 176; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL; }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        private static final float DAY_HEIGHT = 44;
        private final float panelWidth = 340;
        private final float basePanelHeight = mode == Mode.TIME ? 260 : mode == Mode.DATE_TIME ? 504 : mode == Mode.MONTH || mode == Mode.YEAR ? 380 : 424;
        private float panelHeight = basePanelHeight, footerExtraHeight;
        private int year = value.year, month = value.month, day = value.day, hour = value.hour, minute = value.minute;
        private UiDateTime draftStart = rangeStart, draftEnd = rangeEnd;
        private final CalendarGrid calendarGrid = new CalendarGrid();
        private boolean activeRangeEnd;
        private final UiNumberField hourEditor = new UiNumberField(ui, 0, 23, 1, value.hour);
        private final UiNumberField minuteEditor = new UiNumberField(ui, 0, 59, 1, value.minute);
        private final UiNumberField secondEditor = new UiNumberField(ui, 0, 59, 1, value.second);
        private final UiButton previousButton = new UiButton(ui, "").icon(UiIcon.CHEVRON_LEFT).onClick(() -> month(-1));
        private final UiButton nextButton = new UiButton(ui, "").icon(UiIcon.CHEVRON_RIGHT).onClick(() -> month(1));
        private final UiButton todayButton = new UiButton(ui, "").localize("date.today").onClick(this::selectToday);
        private final UiButton rangeStartButton = new UiButton(ui, "").localize("date.rangeStart").onClick(() -> selectRangeEndpoint(false));
        private final UiButton rangeEndButton = new UiButton(ui, "").localize("date.rangeEnd").onClick(() -> selectRangeEndpoint(true));
        private final UiButton cancelButton = new UiButton(ui, "").localize("action.cancel").onClick(UiDateTimePicker.this::close);
        private final UiButton confirmButton = new UiButton(ui, "", Variant.PRIMARY).localize("action.confirm").onClick(this::confirm);
        private int secondDraft = value.second;
        private float x, y;
        private final PickerPopupLayout viewport = new PickerPopupLayout();
        private final Actor previousScroll;
        private int hoveredDay = -1, activePointer = -1;
        private int pressedAction;
        private float pressX, pressY, previousX, previousY;
        private boolean draggingViewport;
        private boolean syncingTimeFields;
        private boolean tabBackwards;
        private static final int ACTION_NONE = 0, ACTION_DAY_BASE = 100, ACTION_PERIOD_BASE = 200;
        private float openProgress;
        private float laidOutWidth = -1, laidOutHeight = -1;
        Popup(Stage stage) {
            previousScroll = stage.getScrollFocus();
            hourEditor.setVisible(hasTime() && precision.ordinal() >= Precision.HOUR.ordinal());
            minuteEditor.setVisible(hasTime() && precision.ordinal() >= Precision.MINUTE.ordinal());
            secondEditor.setVisible(hasTime() && precision == Precision.SECOND);
            // At second precision all three time fields share a 96px column.
            // Smaller steppers keep enough horizontal room for the two-digit value.
            if (precision == Precision.SECOND) {
                hourEditor.compactSteppers(true);
                minuteEditor.compactSteppers(true);
                secondEditor.compactSteppers(true);
            }
            minuteEditor.setStep(minuteStep);
            // A range always begins with a usable start draft. Keep the end
            // empty until the user chooses it so the first two calendar taps
            // naturally define start, then end.
            if (rangeSelection && draftStart == null && draftEnd == null) {
                draftStart = normalize(value);
            }
            for (UiNumberField field : new UiNumberField[] {hourEditor, minuteEditor, secondEditor}) {
                field.editor().maxLength(2).inputFilter(text -> text == null || text.isEmpty() || text.matches("[0-9]{0,2}"));
            }
            hourEditor.onChange(next -> { if (!syncingTimeFields) { hour = Math.round(next); updateActiveRangeTime(); ui.requestRendering(); } });
            minuteEditor.onChange(next -> { if (!syncingTimeFields) { minute = Math.round(next); updateActiveRangeTime(); ui.requestRendering(); } });
            secondEditor.onChange(next -> { if (!syncingTimeFields) { secondDraft = Math.round(next); updateActiveRangeTime(); ui.requestRendering(); } });
            hourEditor.editor().onSubmit(() -> getStage().setKeyboardFocus(minuteEditor.editor()));
            minuteEditor.editor().onSubmit(() -> getStage().setKeyboardFocus(precision == Precision.SECOND ? secondEditor.editor() : Popup.this));
            secondEditor.editor().onSubmit(() -> getStage().setKeyboardFocus(Popup.this));
            previousButton.setName("date-picker-previous");
            nextButton.setName("date-picker-next");
            todayButton.setName("date-picker-today");
            rangeStartButton.setName("date-picker-range-start");
            rangeEndButton.setName("date-picker-range-end");
            cancelButton.setName("date-picker-cancel");
            confirmButton.setName("date-picker-confirm");
            addActor(previousButton); addActor(nextButton);
            addActor(hourEditor); addActor(minuteEditor); addActor(secondEditor);
            addActor(todayButton); addActor(rangeStartButton); addActor(rangeEndButton);
            addActor(cancelButton); addActor(confirmButton);
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            layoutPopup(stage);
            getColor().a = ui.isReducedMotion() ? 1 : 0;
            addListener(new InputListener() {
                @Override public void enter(InputEvent event, float px, float py, int pointer, Actor fromActor) {
                    if (pointer == -1) updateHoveredDay(px, py);
                }
                @Override public void exit(InputEvent event, float px, float py, int pointer, Actor toActor) {
                    if (pointer == -1) { hoveredDay = -1; ui.requestRendering(); }
                }
                @Override public boolean mouseMoved(InputEvent event, float px, float py) {
                    updateHoveredDay(px, py); return false;
                }
                @Override public boolean touchDown(InputEvent event, float tx, float ty, int pointer, int button) {
                    if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                    if (PickerPopupSupport.isButtonTarget(event.getTarget())
                        || event.getTarget() == hourEditor || event.getTarget().isDescendantOf(hourEditor)
                        || event.getTarget() == minuteEditor || event.getTarget().isDescendantOf(minuteEditor)
                        || event.getTarget() == secondEditor || event.getTarget().isDescendantOf(secondEditor)) return false;
                    if (viewport.navigate(tx, ty)) { hoveredDay = -1; positionContent(); ui.requestRendering(); return true; }
                    if (!viewport.containsPanel(tx, ty)) { close(); return true; }
                    if (!viewport.containsView(tx, ty)) return true;
                    getStage().setKeyboardFocus(Popup.this);
                    activePointer = pointer;
                    pressX = previousX = tx; pressY = previousY = ty; draggingViewport = false;
                    float localX = tx - x, localY = ty - y;
                    pressedAction = actionAt(localX, localY);
                    return true;
                }
                @Override public void touchDragged(InputEvent event, float px, float py, int pointer) {
                    if (pointer != activePointer || !viewport.scrolling) return;
                    if (Math.abs(px - pressX) > 8 || Math.abs(py - pressY) > 8) draggingViewport = true;
                    if (draggingViewport) {
                        viewport.scroll(previousX - px, py - previousY);
                        hoveredDay = -1; positionContent(); ui.requestRendering();
                    }
                    previousX = px; previousY = py;
                }
                @Override public void touchUp(InputEvent event, float px, float py, int pointer, int button) {
                    if (pointer != activePointer) return;
                    int action = pressedAction;
                    pressedAction = ACTION_NONE;
                    activePointer = -1;
                    if (event.isTouchFocusCancel() || draggingViewport || !viewport.containsView(px, py)) return;
                    if (action != actionAt(px - x, py - y)) return;
                    if (action >= ACTION_PERIOD_BASE) {
                        choosePeriod(action - ACTION_PERIOD_BASE);
                    } else if (action >= ACTION_DAY_BASE) {
                        UiDateTime date = dateAtCell(action - ACTION_DAY_BASE);
                        if (date == null) return;
                        if (rangeSelection) {
                            chooseRangeEndpoint(date);
                            updateActiveRangeTime();
                            revealSelected(); ui.requestRendering();
                        } else {
                            setDraft(date);
                            if (shouldConfirmSelection(mode)) confirm();
                            else { revealSelected(); ui.requestRendering(); }
                        }
                    }
                }
                @Override public boolean scrolled(InputEvent event, float px, float py, float amountX, float amountY) {
                    viewport.scroll(amountX * 44, amountY * 44); hoveredDay = -1;
                    positionContent(); ui.requestRendering(); return true;
                }
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.ESCAPE) { close(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        PickerPopupSupport.focusNext(Popup.this, viewport, tabBackwards);
                        positionContent(); return true;
                    }
                    if (PickerPopupSupport.isButtonTarget(event.getTarget())) return false;
                    if (event.getTarget() == hourEditor || event.getTarget().isDescendantOf(hourEditor)
                        || event.getTarget() == minuteEditor || event.getTarget().isDescendantOf(minuteEditor)
                        || event.getTarget() == secondEditor || event.getTarget().isDescendantOf(secondEditor)) {
                        return false;
                    }
                    switch (keycode) {
                        case Input.Keys.LEFT: if (mode == Mode.TIME) { adjustMinute(-1); return true; } moveDate(-1); return true;
                        case Input.Keys.RIGHT: if (mode == Mode.TIME) { adjustMinute(1); return true; } moveDate(1); return true;
                        case Input.Keys.UP: if (mode == Mode.TIME) { adjustHour(-1); return true; } moveDate(-7); return true;
                        case Input.Keys.DOWN: if (mode == Mode.TIME) { adjustHour(1); return true; } moveDate(7); return true;
                        case Input.Keys.PAGE_UP: if (mode != Mode.TIME) month(-1); return true;
                        case Input.Keys.PAGE_DOWN: if (mode != Mode.TIME) month(1); return true;
                        case Input.Keys.HOME: day = 1; if (mode != Mode.TIME) revealSelected(); ui.requestRendering(); return true;
                        case Input.Keys.END: day = UiDateTime.daysInMonth(year, month); if (mode != Mode.TIME) revealSelected(); ui.requestRendering(); return true;
                        case Input.Keys.ENTER: confirm(); return true;
                        default: return false;
                    }
                }
            });
        }
        @Override public boolean capturesTab(boolean shiftDown) { tabBackwards = shiftDown; return true; }
        @Override public Actor hit(float px, float py, boolean touchable) {
            return viewport.containsView(px, py) ? super.hit(px, py, touchable) : this;
        }
        private void layoutPopup(Stage stage) {
            float nextExtraHeight = syncFooterButtons();
            boolean footerChanged = footerExtraHeight != nextExtraHeight;
            footerExtraHeight = nextExtraHeight;
            panelHeight = basePanelHeight + footerExtraHeight;
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            com.badlogic.gdx.math.Vector2 origin = UiDateTimePicker.this.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
            viewport.layout(stage.getWidth(), stage.getHeight(), panelWidth, panelHeight,
                origin.x, origin.y, UiDateTimePicker.this.getHeight(), false);
            positionContent();
            laidOutWidth = stage.getWidth(); laidOutHeight = stage.getHeight();
            if (footerChanged && PickerPopupSupport.revealFocusedControl(this, viewport)) positionContent();
        }
        private void positionContent() {
            float nextExtraHeight = syncFooterButtons();
            if (nextExtraHeight != footerExtraHeight && getStage() != null) {
                layoutPopup(getStage());
                return;
            }
            x = viewport.contentX(); y = viewport.contentY();
            previousButton.accessibleName(ui.tr("date.previous"));
            nextButton.accessibleName(ui.tr("date.next"));
            previousButton.setBounds(x + panelWidth - 112, y + panelHeight - 60, 44, 44);
            nextButton.setBounds(x + panelWidth - 60, y + panelHeight - 60, 44, 44);
            updateButton(previousButton, mode != Mode.TIME, !canNavigateMonth(-1));
            updateButton(nextButton, mode != Mode.TIME, !canNavigateMonth(1));
            if (rangeSelection)
                PickerPopupSupport.layoutFooter(x, y, panelWidth, cancelButton, confirmButton, rangeStartButton, rangeEndButton);
            else PickerPopupSupport.layoutFooter(x, y, panelWidth, cancelButton, confirmButton, todayButton);
            float timeBottom = (mode == Mode.TIME ? 104 : 76) + footerExtraHeight;
            if (precision == Precision.SECOND) {
                hourEditor.setBounds(x + 16, y + timeBottom, 96, 44);
                minuteEditor.setBounds(x + 122, y + timeBottom, 96, 44);
                secondEditor.setBounds(x + 228, y + timeBottom, 96, 44);
            } else {
                hourEditor.setBounds(x + 16, y + timeBottom, 148, 44);
                minuteEditor.setBounds(x + 176, y + timeBottom, 148, 44);
                secondEditor.setBounds(x + 228, y + timeBottom, 96, 44);
            }
        }
        private float syncFooterButtons() {
            todayButton.setText(ui.tr("date.today"));
            rangeStartButton.setText(ui.tr("date.rangeStart"));
            rangeEndButton.setText(ui.tr("date.rangeEnd"));
            cancelButton.setText(ui.tr("action.cancel"));
            confirmButton.setText(ui.tr("action.confirm"));
            updateButton(todayButton, !rangeSelection && mode != Mode.TIME, false);
            updateButton(rangeStartButton, rangeSelection, false);
            updateButton(rangeEndButton, rangeSelection, false);
            rangeStartButton.selected(!activeRangeEnd);
            rangeEndButton.selected(activeRangeEnd);
            return rangeSelection
                ? PickerPopupSupport.footerExtraHeight(panelWidth, cancelButton, confirmButton, rangeStartButton, rangeEndButton)
                : PickerPopupSupport.footerExtraHeight(panelWidth, cancelButton, confirmButton, todayButton);
        }
        private void updateButton(UiButton button, boolean visible, boolean disabled) {
            if ((!visible || disabled) && button.isFocused() && getStage() != null)
                getStage().setKeyboardFocus(this);
            button.setVisible(visible);
            if (button.isDisabled() != disabled) button.setDisabled(disabled);
        }
        private int dayAt(float localX, float localY) {
            return calendarCellAt(localX, localY, panelWidth, panelHeight);
        }
        private int actionAt(float localX, float localY) {
            if (mode == Mode.TIME) return ACTION_NONE;
            if (mode == Mode.MONTH || mode == Mode.YEAR) {
                int period = periodCellAt(localX, localY);
                return period < 0 ? ACTION_NONE : ACTION_PERIOD_BASE + period;
            }
            int cell = dayAt(localX, localY);
            return cell < 0 || !dateAvailable(dateAtCell(cell)) ? ACTION_NONE : ACTION_DAY_BASE + cell;
        }
        private void selectToday() {
            UiDateTime today = UiDateTime.today();
            setDraft(new UiDateTime(today.year, today.month, today.day, hour, minute));
            if (shouldConfirmSelection(mode)) confirm();
            else { revealSelected(); ui.requestRendering(); }
        }
        private UiDateTime dateAtCell(int cell) {
            return calendarGrid.dateAtCell(year, month, hour, minute, secondDraft, firstDayOfWeek, cell);
        }
        private int periodCellAt(float localX, float localY) {
            float top = panelHeight - 112;
            float cellHeight = 44;
            int columns = mode == Mode.MONTH ? 3 : 4;
            float cellWidth = (panelWidth - 32) / columns;
            int rows = mode == Mode.MONTH ? 4 : 3;
            int column = (int)((localX - 16) / cellWidth);
            int row = (int)((top - localY) / cellHeight);
            int index = row * columns + column;
            return localX < 16 || localX >= panelWidth - 16 || localY >= top || row < 0 || row >= rows
                || column < 0 || column >= columns ? -1 : index;
        }
        private int yearWindowStart() { return ((year - 1) / 12) * 12 + 1; }
        private void stagePeriod(UiDateTime candidate) {
            setDraft(candidate);
            if (shouldConfirmSelection(mode)) confirm();
            else { revealSelected(); ui.requestRendering(); }
        }
        private void choosePeriod(int index) {
            UiDateTime candidate;
            if (mode == Mode.MONTH) {
                int nextMonth = index + 1;
                if (nextMonth < 1 || nextMonth > 12 || !periodAvailable(year, nextMonth)) return;
                candidate = new UiDateTime(year, nextMonth, Math.min(day, UiDateTime.daysInMonth(year, nextMonth)), hour, minute, secondDraft);
            } else {
                int nextYear = yearWindowStart() + index;
                if (nextYear < 1 || nextYear > 9999 || !yearAvailable(nextYear)) return;
                candidate = new UiDateTime(nextYear, month, Math.min(day, UiDateTime.daysInMonth(nextYear, month)), hour, minute, secondDraft);
            }
            if (rangeSelection) {
                chooseRangeEndpoint(candidate);
                ui.requestRendering();
            } else stagePeriod(candidate);
        }
        private boolean periodAvailable(int targetYear, int targetMonth) {
            UiDateTime start = new UiDateTime(targetYear, targetMonth, 1, 0, 0, 0);
            UiDateTime end = new UiDateTime(targetYear, targetMonth, UiDateTime.daysInMonth(targetYear, targetMonth), 23, 59, 59);
            return (minimum == null || !end.isBefore(minimum)) && (maximum == null || !start.isAfter(maximum));
        }
        private boolean yearAvailable(int targetYear) {
            UiDateTime start = new UiDateTime(targetYear, 1, 1, 0, 0, 0);
            UiDateTime end = new UiDateTime(targetYear, 12, 31, 23, 59, 59);
            return (minimum == null || !end.isBefore(minimum)) && (maximum == null || !start.isAfter(maximum));
        }
        private void chooseRangeEndpoint(UiDateTime candidate) {
            if (activeRangeEnd) {
                if (draftStart == null) draftStart = candidate;
                else draftEnd = candidate;
            } else {
                boolean choosingNewStart = draftEnd == null;
                draftStart = candidate;
                if (choosingNewStart) activeRangeEnd = true;
            }
            setDraft(candidate);
        }
        private void selectRangeEndpoint(boolean end) {
            updateActiveRangeTime();
            activeRangeEnd = end;
            UiDateTime endpoint = end ? draftEnd : draftStart;
            if (endpoint == null) {
                endpoint = end ? (draftStart == null ? normalize(value) : draftStart) : normalize(value);
            }
            setDraft(endpoint);
            ui.requestRendering();
        }
        private void updateActiveRangeTime() {
            if (!rangeSelection || mode == Mode.DATE) return;
            UiDateTime edited = new UiDateTime(year, month, day, hour, minute, secondDraft);
            if (activeRangeEnd) draftEnd = edited;
            else draftStart = edited;
        }
        private void updateHoveredDay(float px, float py) {
            int next = mode == Mode.TIME || !viewport.containsView(px, py) ? -1 : dayAt(px - x, py - y);
            if (next != hoveredDay) { hoveredDay = next; ui.requestRendering(); }
        }
        private void moveDate(int days) {
            UiDateTime moved = clamp(new UiDateTime(year, month, day, hour, minute).plusDays(days));
            year = moved.year; month = moved.month; day = moved.day;
            revealSelected();
            ui.requestRendering();
        }
        private void revealSelected() {
            int cell = Math.floorMod(UiDateTime.weekdayMonday0(year, month, 1) - firstDayOfWeek, 7) + day - 1;
            viewport.reveal(16 + cell % 7 * 44, panelHeight - 92 - (cell / 7 + 1) * 44, 44, 44);
            positionContent();
        }
        private void adjustHour(int amount) { adjustTime(amount * 60); }
        private void adjustMinute(int amount) { adjustTime(amount * minuteStep); }
        private void adjustTime(int minuteDelta) {
            UiDateTime current = new UiDateTime(year, month, day, hour, minute, secondDraft);
            UiDateTime next = stepTime(current, mode, minuteDelta, minimum, maximum);
            if (next.equals(current)) return;
            year = next.year; month = next.month; day = next.day; hour = next.hour; minute = next.minute; secondDraft = next.second;
            syncTimeEditors();
            if (mode != Mode.TIME && mode != Mode.MONTH && mode != Mode.YEAR) revealSelected();
            ui.requestRendering();
        }
        private void setDraft(UiDateTime candidate) {
            UiDateTime next = clamp(candidate);
            year = next.year; month = next.month; day = next.day; hour = next.hour; minute = next.minute;
            secondDraft = next.second; syncTimeEditors();
        }
        private void syncTimeEditors() {
            syncingTimeFields = true;
            try {
                hourEditor.setValue(hour);
                minuteEditor.setValue(minute);
                secondEditor.setValue(secondDraft);
            } finally { syncingTimeFields = false; }
        }
        private void month(int delta) {
            if (!canNavigateMonth(delta)) return;
            if (mode == Mode.YEAR) {
                year = MathUtils.clamp(year + delta * 12, 1, 9999);
                ui.requestRendering(); return;
            }
            if (mode == Mode.MONTH) {
                year = MathUtils.clamp(year + delta, 1, 9999);
                ui.requestRendering(); return;
            }
            int index = MathUtils.clamp((year - 1) * 12 + month - 1 + delta, 0, 9999 * 12 - 1);
            year = index / 12 + 1;
            month = index % 12 + 1;
            day = Math.min(day, UiDateTime.daysInMonth(year, month));
            hoveredDay = -1;
            revealSelected(); ui.requestRendering();
        }
        private boolean canNavigateMonth(int delta) {
            if (mode == Mode.YEAR) {
                int next = MathUtils.clamp(year + delta * 12, 1, 9999);
                return next != year && yearAvailable(next);
            }
            if (mode == Mode.MONTH) {
                int next = MathUtils.clamp(year + delta, 1, 9999);
                return next != year && periodAvailable(next, month);
            }
            int index = MathUtils.clamp((year - 1) * 12 + month - 1 + delta, 0, 9999 * 12 - 1);
            int targetYear = index / 12 + 1, targetMonth = index % 12 + 1;
            UiDateTime start = new UiDateTime(targetYear, targetMonth, 1, 0, 0);
            UiDateTime end = new UiDateTime(targetYear, targetMonth, UiDateTime.daysInMonth(targetYear, targetMonth), 23, 59);
            return (minimum == null || !end.isBefore(minimum)) && (maximum == null || !start.isAfter(maximum));
        }
        private void confirm() {
            if (!validTimeEditors()) return;
            if (rangeSelection) {
                updateActiveRangeTime();
                if (draftStart == null || draftEnd == null) { ui.requestRendering(); return; }
                rangeStart = normalize(draftStart); rangeEnd = normalize(draftEnd);
                if (rangeStart.isAfter(rangeEnd)) {
                    UiDateTime swap = rangeStart; rangeStart = rangeEnd; rangeEnd = swap;
                }
                value = rangeStart;
                if (rangeChange != null) rangeChange.accept(rangeStart, rangeEnd);
                if (change != null) change.accept(value);
            } else {
                commit(new UiDateTime(year, month, day, hour, minute, secondDraft));
            }
            close();
        }
        private boolean validTimeEditors() {
            boolean validHour = !hourEditor.isVisible() || !hourEditor.editor().hasError();
            boolean validMinute = !minuteEditor.isVisible() || !minuteEditor.editor().hasError();
            boolean validSecond = !secondEditor.isVisible() || !secondEditor.editor().hasError();
            if (validHour && hourEditor.isVisible()) hour = Math.round(hourEditor.getValue());
            if (validMinute && minuteEditor.isVisible()) minute = Math.round(minuteEditor.getValue());
            if (validSecond && secondEditor.isVisible()) secondDraft = Math.round(secondEditor.getValue());
            if (!validHour) getStage().setKeyboardFocus(hourEditor.editor());
            else if (!validMinute) getStage().setKeyboardFocus(minuteEditor.editor());
            else if (!validSecond) getStage().setKeyboardFocus(secondEditor.editor());
            return validHour && validMinute && validSecond;
        }
        private void syncValue(UiDateTime next) {
            year = next.year; month = next.month; day = next.day;
            hour = next.hour; minute = next.minute; secondDraft = next.second; syncTimeEditors();
            hoveredDay = -1;
            if (mode != Mode.TIME && mode != Mode.MONTH && mode != Mode.YEAR) revealSelected();
        }
        @Override public void act(float delta) {
            super.act(delta);
            if (openProgress < 1) {
                openProgress = UiMotion.approach(openProgress, 1, delta, UiMotion.QUICK, ui.isReducedMotion());
                getColor().a = openProgress * (2 - openProgress); ui.requestRendering();
            }
            if (getStage() != null && (laidOutWidth != getStage().getWidth() || laidOutHeight != getStage().getHeight()))
                layoutPopup(getStage());
            else positionContent();
            Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
            if (getStage() == null || UiDateTimePicker.this.getStage() != getStage()
                || focus == null || (focus != this && !focus.isDescendantOf(this)
                    && !ui.overlays().hasContextMenuFrom(this))) close();
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            positionContent();
            float alpha = parentAlpha * getColor().a;
            ui.renderer().rect(batch, 0, 0, getWidth(), getHeight(), ui.theme().overlay, alpha * .68f);
            PickerPopupSupport.frame(ui, batch, viewport, alpha);
            batch.flush();
            if (!clipBegin(viewport.viewX, viewport.viewY, viewport.viewWidth, viewport.viewHeight)) return;
            try {
            if (mode == Mode.TIME) {
                drawHeaderTitle(batch, ui.tr("date.chooseTime"), alpha);
                if (precision.ordinal() >= Precision.HOUR.ordinal()) drawTimeControls(batch, 104 + footerExtraHeight, alpha);
                String help = ui.tr("date.keyboardHelp");
                ui.fonts().draw(batch, help, x + (panelWidth - ui.fonts().width(help, 11)) * .5f,
                    ui.fonts().centeredBaseline(y + 68 + footerExtraHeight, 24, 11), 11, ui.theme().muted, alpha);
                drawFooter(batch, alpha); super.draw(batch, parentAlpha); return;
            }
            if (mode == Mode.MONTH || mode == Mode.YEAR) {
                drawPeriodPicker(batch, alpha);
                drawFooter(batch, alpha); super.draw(batch, parentAlpha); return;
            }
            drawHeaderTitle(batch, ui.tr("date.month." + month) + " " + year, alpha);
            for (int col = 0; col < 7; col++) {
                float cx = x + 16 + (col + .5f) * ((panelWidth - 32) / 7);
                String weekday = ui.tr("date.weekday." + ((col + firstDayOfWeek) % 7));
                ui.fonts().drawMedium(batch, weekday, cx - ui.fonts().mediumWidth(weekday, 11) * .5f,
                    ui.fonts().centeredMediumBaseline(y + panelHeight - 92, 28, 11), 11, ui.theme().muted, alpha);
            }
            UiDateTime today = UiDateTime.today();
            for (int index = 0; index < 42; index++) {
                UiDateTime date = dateAtCell(index);
                if (date == null) continue;
                boolean inMonth = date.year == year && date.month == month;
                boolean selected = inMonth && date.day == day;
                boolean inRange = rangeSelection && draftStart != null && compareDate(date, draftStart) >= 0
                    && (draftEnd == null ? compareDate(date, draftStart) == 0 : compareDate(date, draftEnd) <= 0);
                int col = index % 7, row = index / 7;
                float cellWidth = (panelWidth - 32) / 7;
                float cellX = x + 16 + col * cellWidth, cellY = y + panelHeight - 92 - (row + 1) * DAY_HEIGHT;
                if (index == hoveredDay && !selected) ui.renderer().roundRect(batch, cellX + 3, cellY + 3,
                    cellWidth - 6, DAY_HEIGHT - 6, 8, ui.theme().surfaceAlt, alpha);
                if (rangeSelection && inRange) ui.renderer().roundRect(batch, cellX + 3, cellY + 3,
                    cellWidth - 6, DAY_HEIGHT - 6, 8, ui.theme().accent, alpha * .35f);
                if (selected && (!rangeSelection || date.equals(draftStart) || date.equals(draftEnd))) ui.renderer().roundRect(batch, cellX + 3, cellY + 3,
                    cellWidth - 6, DAY_HEIGHT - 6, 8, ui.theme().accent, alpha);
                else if (date.year == today.year && date.month == today.month && date.day == today.day)
                    ui.renderer().border(batch, cellX + 3, cellY + 3, cellWidth - 6, DAY_HEIGHT - 6, 8, 1.3f, ui.theme().accent, alpha);
                boolean available = dateAvailable(date);
                Color color = selected && (!rangeSelection || date.equals(draftStart) || date.equals(draftEnd)) ? Color.WHITE : inMonth && available ? ui.theme().text : ui.theme().subtle;
                String label = String.valueOf(date.day);
                ui.fonts().draw(batch, label, cellX + (cellWidth - ui.fonts().width(label, 12)) * .5f,
                    ui.fonts().centeredBaseline(cellY, DAY_HEIGHT, 12), 12, color, alpha * (available ? 1 : .35f));
            }
            if (mode == Mode.DATE_TIME) {
                ui.renderer().line(batch, x + 16, y + 146 + footerExtraHeight, x + panelWidth - 16, y + 146 + footerExtraHeight, 1, ui.theme().border, alpha);
                if (precision.ordinal() >= Precision.HOUR.ordinal()) drawTimeControls(batch, 76 + footerExtraHeight, alpha);
            }
            drawFooter(batch, alpha); super.draw(batch, parentAlpha);
            } finally { batch.flush(); clipEnd(); }
        }
        private void drawPeriodPicker(Batch batch, float alpha) {
            int startYear = yearWindowStart();
            String title = mode == Mode.MONTH ? String.valueOf(year)
                : startYear + " – " + Math.min(9999, startYear + 11);
            drawHeaderTitle(batch, title, alpha);
            int columns = mode == Mode.MONTH ? 3 : 4;
            int count = mode == Mode.MONTH ? 12 : 12;
            float cellWidth = (panelWidth - 32) / columns;
            float cellHeight = 44, top = panelHeight - 112;
            for (int index = 0; index < count; index++) {
                int item = mode == Mode.MONTH ? index + 1 : startYear + index;
                if (mode == Mode.YEAR && item > 9999) continue;
                boolean selected = mode == Mode.MONTH ? item == month : item == year;
                boolean available = mode == Mode.MONTH ? periodAvailable(year, item) : yearAvailable(item);
                boolean inRange = isInPeriodRange(item);
                int col = index % columns, row = index / columns;
                float cellX = x + 16 + col * cellWidth, cellY = y + top - (row + 1) * cellHeight;
                if (inRange) ui.renderer().roundRect(batch, cellX + 3, cellY + 3,
                    cellWidth - 6, cellHeight - 6, 7, ui.theme().accent, alpha * .35f);
                if (selected && (!rangeSelection || item == periodValue(draftStart) || item == periodValue(draftEnd)))
                    ui.renderer().roundRect(batch, cellX + 3, cellY + 3, cellWidth - 6, cellHeight - 6, 7, ui.theme().accent, alpha);
                String label = WidgetSupport.ellipsisMedium(ui,
                    mode == Mode.MONTH ? ui.tr("date.month." + item) : String.valueOf(item), 12, cellWidth - 10);
                ui.fonts().drawMedium(batch, label,
                    cellX + (cellWidth - ui.fonts().mediumWidth(label, 12)) * .5f,
                    ui.fonts().centeredMediumBaseline(cellY, cellHeight, 12), 12,
                    selected && (!rangeSelection || item == periodValue(draftStart) || item == periodValue(draftEnd))
                        ? Color.WHITE : ui.theme().text, alpha * (available ? 1 : .35f));
            }
        }
        private void drawHeaderTitle(Batch batch, String title, float alpha) {
            float right = previousButton.isVisible() ? previousButton.getX() - 8 : x + panelWidth - 16;
            String label = WidgetSupport.ellipsisMedium(ui, title, 16, right - x - 16);
            ui.fonts().drawMedium(batch, label, x + 16,
                ui.fonts().centeredMediumBaseline(y + panelHeight - 60, 44, 16), 16, ui.theme().text, alpha);
        }
        private int periodValue(UiDateTime date) {
            return date == null ? -1 : mode == Mode.MONTH ? date.month : date.year;
        }
        private boolean isInPeriodRange(int item) {
            if (!rangeSelection || draftStart == null) return false;
            int start = periodValue(draftStart), end = draftEnd == null ? start : periodValue(draftEnd);
            if (mode == Mode.MONTH) {
                start = draftStart.year * 12 + draftStart.month;
                end = (draftEnd == null ? draftStart.year : draftEnd.year) * 12 + (draftEnd == null ? draftStart.month : draftEnd.month);
                int current = year * 12 + item;
                return current >= Math.min(start, end) && current <= Math.max(start, end);
            }
            return item >= Math.min(start, end) && item <= Math.max(start, end);
        }
        private void drawTimeControls(Batch batch, float bottom, float alpha) {
            if (precision == Precision.SECOND) {
                timeGroup(batch, 16, bottom, 96, ui.tr("date.hour"), alpha);
                timeGroup(batch, 122, bottom, 96, ui.tr("date.minute"), alpha);
                timeGroup(batch, 228, bottom, 96, ui.tr("date.second"), alpha);
            } else {
                timeGroup(batch, 16, bottom, 148, ui.tr("date.hour"), alpha);
                if (precision.ordinal() >= Precision.MINUTE.ordinal())
                    timeGroup(batch, 176, bottom, 148, ui.tr("date.minute"), alpha);
            }
        }
        private void timeGroup(Batch batch, float left, float bottom, float width, String label, float alpha) {
            ui.fonts().draw(batch, label, x + left, ui.fonts().centeredBaseline(y + bottom + 46, 20, 11), 11, ui.theme().muted, alpha);
            if (width > 110) ui.renderer().line(batch, x + left + width + 6, y + bottom + 12,
                x + left + width + 6, y + bottom + 32, 1, ui.theme().border, alpha * .6f);
        }
        private void drawFooter(Batch batch, float alpha) {
            ui.renderer().line(batch, x + 16, y + 64 + footerExtraHeight, x + panelWidth - 16, y + 64 + footerExtraHeight, 1, ui.theme().border, alpha);
        }
    }

    static int calendarCellAt(float localX, float localY, float panelWidth, float panelHeight) {
        float top = panelHeight - 92;
        if (localX < 16 || localX >= panelWidth - 16 || localY <= top - 6 * 44 || localY >= top) return -1;
        int col = (int)((localX - 16) / ((panelWidth - 32) / 7));
        int row = (int)((top - localY) / 44);
        return col < 0 || col >= 7 || row < 0 || row >= 6 ? -1 : row * 7 + col;
    }
    /** Date taps commit directly; month/year and date-time choices remain drafts until confirmed. */
    static boolean shouldConfirmSelection(Mode mode) { return mode == Mode.DATE; }

    /** Fixed-size retained calendar; changing the draft time also refreshes cell values. */
    static final class CalendarGrid {
        private long signature = Long.MIN_VALUE;
        private final UiDateTime[] cells = new UiDateTime[42];

        UiDateTime dateAtCell(int year, int month, int hour, int minute, int second, int firstDayOfWeek, int cell) {
            if (cell < 0 || cell >= cells.length) throw new IllegalArgumentException("Calendar cell must be between 0 and 41");
            if (firstDayOfWeek < 0 || firstDayOfWeek > 6) throw new IllegalArgumentException("First day must be Monday=0 through Sunday=6");
            long key = (((((year * 12L + month) * 24 + hour) * 60 + minute) * 60 + second) * 7 + firstDayOfWeek);
            if (signature != key) {
                UiDateTime first = new UiDateTime(year, month, 1, hour, minute, second);
                for (int i = 0; i < cells.length; i++) cells[i] = calendarDateAtCell(first, i, firstDayOfWeek);
                signature = key;
            }
            return cells[cell];
        }
    }

    static UiDateTime calendarDateAtCell(UiDateTime month, int cell) {
        return calendarDateAtCell(month, cell, 0);
    }
    static UiDateTime calendarDateAtCell(UiDateTime month, int cell, int firstDayOfWeek) {
        if (cell < 0 || cell >= 42) throw new IllegalArgumentException("Calendar cell must be between 0 and 41");
        if (firstDayOfWeek < 0 || firstDayOfWeek > 6) throw new IllegalArgumentException("First day must be Monday=0 through Sunday=6");
        int offset = cell - Math.floorMod(UiDateTime.weekdayMonday0(month.year, month.month, 1) - firstDayOfWeek, 7);
        if (month.year == 1 && month.month == 1 && offset < 0 || month.year == 9999 && month.month == 12 && offset > 30) return null;
        return new UiDateTime(month.year, month.month, 1, month.hour, month.minute, month.second).plusDays(offset);
    }

    /** Applies a time step consistently for mouse, touch and keyboard controls. */
    static UiDateTime stepTime(UiDateTime value, Mode mode, int minuteDelta,
                               UiDateTime minimum, UiDateTime maximum) {
        if (value == null) throw new IllegalArgumentException("Date/time value is required");
        Mode effectiveMode = mode == null ? Mode.DATE_TIME : mode;
        UiDateTime candidate;
        if (effectiveMode == Mode.TIME) {
            int minuteOfDay = Math.floorMod(value.hour * 60 + value.minute + minuteDelta, 24 * 60);
            candidate = value.withTime(minuteOfDay / 60, minuteOfDay % 60);
        } else candidate = value.plusMinutes(minuteDelta);
        if (minimum != null && maximum != null && minimum.isAfter(maximum))
            throw new IllegalArgumentException("Minimum date/time must not be after maximum");
        if (minimum != null && candidate.isBefore(minimum)) return minimum;
        if (maximum != null && candidate.isAfter(maximum)) return maximum;
        return candidate;
    }

    private static String dateText(UiDateTime value) {
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", value.year, value.month, value.day);
    }
    private static String timeText(UiDateTime value) {
        return value.second == 0 ? String.format(java.util.Locale.ROOT, "%02d:%02d", value.hour, value.minute)
            : String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", value.hour, value.minute, value.second);
    }
    private String formatted(UiDateTime value) {
        switch (precision) {
            case YEAR: return String.format(java.util.Locale.ROOT, "%04d", value.year);
            case MONTH: return String.format(java.util.Locale.ROOT, "%04d-%02d", value.year, value.month);
            case DAY: return dateText(value);
            case HOUR: return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d", value.year, value.month, value.day, value.hour);
            case SECOND: return value.toString();
            case MINUTE:
            default: return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d:%02d", value.year, value.month, value.day, value.hour, value.minute);
        }
    }
    private String formattedTime(UiDateTime value) {
        switch (precision) {
            case YEAR: case MONTH: case DAY: return "";
            case HOUR: return String.format(java.util.Locale.ROOT, "%02d", value.hour);
            case SECOND: return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", value.hour, value.minute, value.second);
            case MINUTE:
            default: return String.format(java.util.Locale.ROOT, "%02d:%02d", value.hour, value.minute);
        }
    }
}
