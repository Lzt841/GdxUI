package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * An embedded Gregorian month calendar with 42 retained standard day buttons.
 * Keyboard navigation moves focus without selecting; pointer activation or Enter/Space commits
 * one cancellable ChangeEvent. Values, bounds and highlighted endpoints use day precision.
 */
public final class UiCalendar extends WidgetGroup {
    private static final String[] MONTH_KEYS = {"date.month.1", "date.month.2", "date.month.3", "date.month.4", "date.month.5", "date.month.6",
        "date.month.7", "date.month.8", "date.month.9", "date.month.10", "date.month.11", "date.month.12"};
    private static final String[] WEEKDAY_KEYS = {"date.weekday.0", "date.weekday.1", "date.weekday.2", "date.weekday.3", "date.weekday.4", "date.weekday.5", "date.weekday.6"};
    private final UiContext ui;
    private final DayButton[] days = new DayButton[42];
    private final UiDateTime[] dates = new UiDateTime[42];
    private final UiLabel[] weekdays = new UiLabel[7];
    private final List<UiButton> dayButtons;
    private final UiButton previousButton, nextButton;
    private final UiLabel monthLabel;
    private int displayedYear, displayedMonth, firstDayOfWeek;
    private UiDateTime value, minimum, maximum, rangeStart, rangeEnd, cursor;
    private Consumer<UiDateTime> change, dateActivated;
    private boolean adjacent = true, disabled, changing, configuring, syncingContent, mappingDirty = true, contentDirty = true, measureDirty = true;
    private boolean lastEffectiveVisible = true;
    private long fontGeneration = Long.MIN_VALUE, bindCount, layoutCount, measurementCount;
    private float spacingScale = Float.NaN, paddingScale = Float.NaN;
    private Locale locale;
    private String monthCaption, previousCaption, nextCaption;
    private final String[] weekdayCaptions = new String[7];
    private float prefWidth, prefHeight, headerHeight, weekdayHeight, dayHeight, padding, headerGap;

    public UiCalendar(UiContext ui) { this(ui, UiDateTime.today()); }
    public UiCalendar(UiContext ui, UiDateTime initial) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; UiDateTime today = day(initial == null ? UiDateTime.today() : initial);
        displayedYear = today.year; displayedMonth = today.month; value = day(initial); cursor = today;
        setTransform(false); setTouchable(Touchable.childrenOnly);
        previousButton = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CHEVRON_LEFT).onClick(() -> shiftMonth(-1));
        nextButton = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CHEVRON_RIGHT).onClick(() -> shiftMonth(1));
        previousButton.setName("calendar-previous-month"); nextButton.setName("calendar-next-month");
        monthLabel = new UiLabel(ui, "", 14).medium(); monthLabel.setName("calendar-month");
        addActor(previousButton); addActor(monthLabel); addActor(nextButton);
        for (int i = 0; i < weekdays.length; i++) { weekdays[i] = new UiLabel(ui, "", 11); weekdays[i].setName("calendar-weekday-" + i); addActor(weekdays[i]); }
        List<UiButton> snapshot = new ArrayList<UiButton>(42);
        for (int i = 0; i < days.length; i++) { days[i] = new DayButton(i); snapshot.add(days[i]); addActor(days[i]); }
        dayButtons = Collections.unmodifiableList(snapshot);
        addCaptureListener(event -> {
            if (!(event instanceof InputEvent) && !(event instanceof FocusListener.FocusEvent)) return false;
            if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
            if (!disabled && allVisible() && (event.getStage() == null || event.getStage() == getStage())) return false;
            event.cancel(); return true;
        });
        addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (disabled || !allVisible() || !(event.getTarget() instanceof DayButton) && event.getTarget() != UiCalendar.this) return false;
                UiDateTime current = event.getTarget() instanceof DayButton ? dates[((DayButton)event.getTarget()).index] : cursor;
                if (current == null) current = firstAvailable();
                if (current == null) return false;
                UiDateTime target;
                switch (keycode) {
                    case Input.Keys.LEFT: target = current.plusDays(-1); break;
                    case Input.Keys.RIGHT: target = current.plusDays(1); break;
                    case Input.Keys.UP: target = current.plusDays(-7); break;
                    case Input.Keys.DOWN: target = current.plusDays(7); break;
                    case Input.Keys.PAGE_UP: target = current.plusMonths(-1); break;
                    case Input.Keys.PAGE_DOWN: target = current.plusMonths(1); break;
                    case Input.Keys.HOME: target = current.plusDays(-Math.floorMod(UiDateTime.weekdayMonday0(current.year, current.month, current.day) - firstDayOfWeek, 7)); break;
                    case Input.Keys.END: target = current.plusDays(6 - Math.floorMod(UiDateTime.weekdayMonday0(current.year, current.month, current.day) - firstDayOfWeek, 7)); break;
                    default: return false;
                }
                focusDate(clamp(target)); event.stop(); return true;
            }
        });
        syncContent();
    }

    /** Selected day at 00:00:00, or null. Changing it does not change the browsed month. */
    public UiDateTime getValue() { return value; }
    public UiCalendar value(UiDateTime date) { setValue(date); return this; }
    public UiCalendar onChange(Consumer<UiDateTime> listener) { change = listener; return this; }
    /**
     * Called after an accepted day-button activation, including activation of the
     * already selected day. Programmatic setValue does not invoke this callback.
     * Callback failures propagate without rolling back the accepted selection.
     */
    public UiCalendar onDateActivated(Consumer<UiDateTime> listener) { dateActivated = listener; return this; }
    /** Null clears. Out-of-bounds dates are rejected rather than silently clamped. */
    public boolean setValue(UiDateTime date) {
        requireMutable(); UiDateTime candidate = day(date);
        if (candidate != null && !allowed(candidate)) throw new IllegalArgumentException("Date is outside the configured bounds");
        if (same(value, candidate)) return false;
        UiDateTime previous = value; boolean accepted = false; changing = true;
        try {
            value = candidate; contentDirty = true; syncContent();
            accepted = WidgetSupport.changed(this);
        } finally {
            try { if (!accepted) { value = previous; contentDirty = true; syncContent(); } }
            finally { changing = false; }
        }
        if (!accepted) return false;
        ui.requestRendering(); if (change != null) change.accept(value); return true;
    }
    public int getDisplayedYear() { return displayedYear; }
    public int getDisplayedMonth() { return displayedMonth; }
    public UiCalendar month(int year, int month) { showMonth(year, month); return this; }
    /** Browses without selecting. A vetoed day-focus transition leaves the previous view intact. */
    public boolean showMonth(int year, int month) {
        requireMutable(); checkMonth(year, month);
        if (displayedYear == year && displayedMonth == month) return false;
        UiDateTime focused = currentFocusedDate();
        UiDateTime target = focused == null ? null : new UiDateTime(year, month, Math.min(focused.day, UiDateTime.daysInMonth(year, month)), 0, 0);
        if (target != null && !allowed(target)) target = availableInMonth(year, month);
        return configureView(year, month, firstDayOfWeek, adjacent, target, false);
    }
    private void shiftMonth(int amount) {
        if (disabled || !allVisible()) return;
        UiDateTime next = new UiDateTime(displayedYear, displayedMonth, 1, 0, 0).plusMonths(amount);
        if (availableInMonth(next.year, next.month) != null) showMonth(next.year, next.month);
    }
    public int getFirstDayOfWeek() { return firstDayOfWeek; }
    /** Monday=0 through Sunday=6. */
    public UiCalendar firstDayOfWeek(int value) {
        requireMutable(); if (value < 0 || value > 6) throw new IllegalArgumentException("First day must be Monday=0 through Sunday=6");
        if (firstDayOfWeek != value) configureView(displayedYear, displayedMonth, value, adjacent, currentFocusedDate(), false); return this;
    }
    public boolean isShowingAdjacentDays() { return adjacent; }
    public UiCalendar showAdjacentDays(boolean value) {
        requireMutable(); if (adjacent == value) return this;
        UiDateTime target = currentFocusedDate();
        if (!value && target != null && (target.year != displayedYear || target.month != displayedMonth)) target = availableInMonth(displayedYear, displayedMonth);
        configureView(displayedYear, displayedMonth, firstDayOfWeek, value, target, false); return this;
    }
    /** Restricts accepted days inclusively. Configuration may clear an out-of-range value, without a change event. */
    public UiCalendar range(UiDateTime minimum, UiDateTime maximum) { setRange(minimum, maximum); return this; }
    public boolean setRange(UiDateTime minimum, UiDateTime maximum) {
        requireMutable(); UiDateTime min = day(minimum), max = day(maximum);
        if (min != null && max != null && min.isAfter(max)) throw new IllegalArgumentException("Minimum date must not follow maximum date");
        if (same(this.minimum, min) && same(this.maximum, max)) return false;
        Stage stage = getStage(); UiDateTime focused = currentFocusedDate(); Actor keyboard = stage == null ? null : stage.getKeyboardFocus();
        UiDateTime oldMin = this.minimum, oldMax = this.maximum, oldValue = value, oldCursor = cursor;
        boolean accepted = false; configuring = true;
        try {
            if (stage != null && focused != null && !within(focused, min, max) && !stage.setKeyboardFocus(this)) return false;
            this.minimum = min; this.maximum = max;
            if (value != null && !allowed(value)) value = null;
            if (cursor != null) cursor = clamp(cursor);
            contentDirty = true; syncContent(); accepted = true; return true;
        } finally {
            try {
                if (!accepted) {
                    this.minimum = oldMin; this.maximum = oldMax; value = oldValue; cursor = oldCursor; contentDirty = true; syncContent();
                    if (stage != null) {
                        Actor restore = validFocus(keyboard, stage) ? keyboard : null;
                        if (stage.getKeyboardFocus() != restore) stage.setKeyboardFocus(restore);
                    }
                }
            } finally { configuring = false; ui.requestRendering(); }
        }
    }
    public UiDateTime getMinimum() { return minimum; }
    public UiDateTime getMaximum() { return maximum; }
    /** Display-only inclusive highlighting; does not select, move focus or emit a change event. */
    public UiCalendar selectedRange(UiDateTime start, UiDateTime end) {
        requireMutable(); UiDateTime first = day(start), last = day(end);
        if (first != null && last != null && first.isAfter(last)) throw new IllegalArgumentException("Range start must not follow range end");
        if (same(rangeStart, first) && same(rangeEnd, last)) return this;
        rangeStart = first; rangeEnd = last; contentDirty = true; syncContent(); ui.requestRendering(); return this;
    }
    public UiDateTime getRangeStart() { return rangeStart; }
    public UiDateTime getRangeEnd() { return rangeEnd; }
    /** Returns the actual focused day when one exists, otherwise the retained keyboard cursor. */
    public UiDateTime getFocusedDate() { UiDateTime focused = currentFocusedDate(); if (focused != null) cursor = focused; return cursor; }
    /** Requests real Stage focus. Unattached, hidden, disabled, out-of-range or vetoed requests return false. */
    public boolean focusDate(UiDateTime date) {
        requireMutable(); UiDateTime candidate = day(date);
        if (candidate == null || disabled || !allVisible() || !allowed(candidate) || getStage() == null) return false;
        return configureView(candidate.year, candidate.month, firstDayOfWeek, adjacent, candidate, true);
    }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireMutable(); if (disabled == value) return; disabled = value;
        if (value) retireInput(); contentDirty = true; syncContent(); ui.requestRendering();
    }
    public UiButton getPreviousButton() { return previousButton; }
    public UiButton getNextButton() { return nextButton; }
    public UiLabel getMonthLabel() { syncContent(); return monthLabel; }
    /** Fixed, immutable list of the 42 retained cell actors. Some may be blank/disabled. */
    public List<UiButton> getDayButtons() { syncContent(); return dayButtons; }
    public UiButton getDateButton(UiDateTime date) {
        syncContent(); UiDateTime target = day(date); if (target == null) return null;
        for (int i = 0; i < dates.length; i++) if (same(dates[i], target) && days[i].isVisible()) return days[i]; return null;
    }
    /** Date currently bound to this calendar's button, or null for a blank/non-day actor. */
    public UiDateTime dateForButton(UiButton button) {
        syncContent(); return button instanceof DayButton && ((DayButton)button).owner() == this ? dates[((DayButton)button).index] : null;
    }
    /** Completed binding/measurement/placement passes, for retained-frame diagnostics. */
    public long getBindCount() { return bindCount; }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }

    private boolean configureView(int year, int month, int firstDay, boolean showAdjacent, UiDateTime target, boolean requestFocus) {
        syncContent(); Stage stage = getStage(); Actor keyboard = stage == null ? null : stage.getKeyboardFocus();
        boolean movingFocusedDay = keyboard instanceof DayButton && ((DayButton)keyboard).owner() == this;
        boolean mappingChanges = displayedYear != year || displayedMonth != month || firstDayOfWeek != firstDay || adjacent != showAdjacent;
        if (!mappingChanges && !requestFocus) return false;
        int oldYear = displayedYear, oldMonth = displayedMonth, oldFirst = firstDayOfWeek; boolean oldAdjacent = adjacent;
        UiDateTime oldCursor = cursor; boolean accepted = false; configuring = true;
        try {
            if (stage != null && (movingFocusedDay || requestFocus) && !stage.setKeyboardFocus(this)) return false;
            displayedYear = year; displayedMonth = month; firstDayOfWeek = firstDay; adjacent = showAdjacent;
            if (mappingChanges) mappingDirty = true;
            contentDirty = true; syncContent();
            if (stage != null && (movingFocusedDay || requestFocus)) {
                UiButton button = target == null ? null : getDateButton(target);
                if (button != null && !button.isDisabled()) { if (!stage.setKeyboardFocus(button)) return false; }
                else if (requestFocus) return false;
            }
            if (target != null) cursor = target; accepted = true; return true;
        } finally {
            try {
                if (!accepted) {
                    displayedYear = oldYear; displayedMonth = oldMonth; firstDayOfWeek = oldFirst; adjacent = oldAdjacent; cursor = oldCursor;
                    mappingDirty = contentDirty = true; syncContent();
                    if (stage != null) {
                        Actor restore = validFocus(keyboard, stage) ? keyboard : null;
                        if (stage.getKeyboardFocus() != restore) stage.setKeyboardFocus(restore);
                    }
                }
            } finally { configuring = false; ui.requestRendering(); }
        }
    }
    private void requireMutable() { if (changing || configuring) throw new IllegalStateException("Do not mutate a calendar during a value event or focus/view transition"); }
    private static void checkMonth(int year, int month) { if (year < 1 || year > 9999 || month < 1 || month > 12) throw new IllegalArgumentException("Supported months are 0001-01 through 9999-12"); }
    private static UiDateTime day(UiDateTime date) { return date == null ? null : new UiDateTime(date.year, date.month, date.day, 0, 0, 0); }
    private static boolean same(UiDateTime left, UiDateTime right) { return left == right || left != null && left.equals(right); }
    private static boolean within(UiDateTime date, UiDateTime min, UiDateTime max) { return date != null && (min == null || !date.isBefore(min)) && (max == null || !date.isAfter(max)); }
    private boolean allowed(UiDateTime date) { return within(date, minimum, maximum); }
    private UiDateTime clamp(UiDateTime date) { return minimum != null && date.isBefore(minimum) ? minimum : maximum != null && date.isAfter(maximum) ? maximum : date; }
    private UiDateTime availableInMonth(int year, int month) {
        UiDateTime first = new UiDateTime(year, month, 1, 0, 0), last = new UiDateTime(year, month, UiDateTime.daysInMonth(year, month), 0, 0);
        if (minimum != null && last.isBefore(minimum) || maximum != null && first.isAfter(maximum)) return null;
        return minimum != null && first.isBefore(minimum) ? minimum : first;
    }
    private UiDateTime firstAvailable() { return availableInMonth(displayedYear, displayedMonth); }
    private UiDateTime currentFocusedDate() {
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        return focus instanceof DayButton && ((DayButton)focus).owner() == this ? dates[((DayButton)focus).index] : null;
    }
    private boolean highlighted(UiDateTime date) {
        return date != null && (rangeStart != null && rangeEnd != null ? within(date, rangeStart, rangeEnd) : same(date, rangeStart) || same(date, rangeEnd));
    }
    private static UiDateTime cellDate(int year, int month, int firstDay, int cell) {
        int offset = Math.floorMod(UiDateTime.weekdayMonday0(year, month, 1) - firstDay, 7), date = cell - offset + 1;
        int count = UiDateTime.daysInMonth(year, month);
        if (date >= 1 && date <= count) return new UiDateTime(year, month, date, 0, 0);
        UiDateTime first = new UiDateTime(year, month, 1, 0, 0);
        if (date < 1) {
            if (year == 1 && month == 1) return null;
            UiDateTime previous = first.plusMonths(-1); return new UiDateTime(previous.year, previous.month, UiDateTime.daysInMonth(previous.year, previous.month) + date, 0, 0);
        }
        if (year == 9999 && month == 12) return null;
        UiDateTime next = first.plusMonths(1); return new UiDateTime(next.year, next.month, date - count, 0, 0);
    }
    private void syncMetrics() {
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale(), padding = ui.metrics().getPaddingScale(); Locale next = ui.localization().getLocale();
        if (fontGeneration != generation || spacingScale != spacing || paddingScale != padding) {
            fontGeneration = generation; spacingScale = spacing; paddingScale = padding; measureDirty = true; invalidateHierarchy();
        }
        if (locale == null || !locale.equals(next)) { locale = next; contentDirty = true; measureDirty = true; invalidateHierarchy(); }
        String translated = ui.tr(MONTH_KEYS[displayedMonth - 1]);
        if (!translated.equals(monthCaption)) { monthCaption = translated; contentDirty = true; }
        translated = ui.tr("calendar.previousMonth");
        if (!translated.equals(previousCaption)) { previousCaption = translated; contentDirty = true; }
        translated = ui.tr("calendar.nextMonth");
        if (!translated.equals(nextCaption)) { nextCaption = translated; contentDirty = true; }
        for (int i = 0; i < weekdayCaptions.length; i++) {
            translated = ui.tr(WEEKDAY_KEYS[i]);
            if (!translated.equals(weekdayCaptions[i])) { weekdayCaptions[i] = translated; contentDirty = true; }
        }
        boolean visible = allVisible(); if (visible != lastEffectiveVisible) { lastEffectiveVisible = visible; if (!visible) retireInput(); }
    }
    private void syncContent() {
        if (syncingContent) return;
        syncMetrics(); if (!contentDirty && !mappingDirty) return;
        syncingContent = true;
        try {
        if (mappingDirty) {
            cancelDayPresses();
            for (int i = 0; i < dates.length; i++) dates[i] = cellDate(displayedYear, displayedMonth, firstDayOfWeek, i);
            mappingDirty = false;
        }
        monthLabel.setText(monthCaption + " " + displayedYear);
        previousButton.accessibleName(previousCaption); nextButton.accessibleName(nextCaption);
        for (int i = 0; i < weekdays.length; i++) weekdays[i].setText(weekdayCaptions[(firstDayOfWeek + i) % 7]);
        UiDateTime first = new UiDateTime(displayedYear, displayedMonth, 1, 0, 0), previous = first.plusMonths(-1), next = first.plusMonths(1);
        previousButton.setDisabled(disabled || same(first, previous) || availableInMonth(previous.year, previous.month) == null);
        nextButton.setDisabled(disabled || same(first, next) || availableInMonth(next.year, next.month) == null);
        for (int i = 0; i < days.length; i++) {
            DayButton button = days[i]; UiDateTime date = dates[i]; boolean inMonth = date != null && date.year == displayedYear && date.month == displayedMonth;
            boolean present = date != null && (adjacent || inMonth);
            button.setText(present ? Integer.toString(date.day) : ""); button.setVisible(present);
            button.setDisabled(disabled || !present || !allowed(date));
            boolean selected = same(value, date), highlight = highlighted(date);
            button.variant(selected ? UiButton.Variant.PRIMARY : highlight ? UiButton.Variant.SECONDARY : UiButton.Variant.GHOST).selected(selected || highlight);
            button.accessibleName(date == null ? "" : String.format(Locale.ROOT, "%04d-%02d-%02d", date.year, date.month, date.day));
        }
        contentDirty = false; bindCount++;
        } finally { syncingContent = false; }
    }
    private void measure() {
        syncContent(); if (!measureDirty) return;
        float scale = ui.fonts().getScaleMultiplier(); padding = ui.metrics().padding(4); headerGap = ui.metrics().gap(4);
        headerHeight = Math.max(36, 14 * scale + 18); weekdayHeight = Math.max(22, 11 * scale * 1.45f + 4);
        dayHeight = Math.max(36, 12 * scale + 16) * Math.max(1, ui.metrics().getSpacingScale());
        prefWidth = 336 * Math.max(1, scale) + 2 * padding;
        prefHeight = 2 * padding + headerHeight + weekdayHeight + headerGap + 6 * dayHeight;
        measureDirty = false; measurementCount++;
    }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override public void validate() { syncContent(); super.validate(); }
    @Override public void act(float delta) { syncContent(); super.act(delta); }
    @Override public void draw(Batch batch, float parentAlpha) { validate(); super.draw(batch, parentAlpha); }
    @Override public Actor hit(float x, float y, boolean touchable) { validate(); if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return null; return super.hit(x, y, touchable); }
    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }
    @Override public float getPrefWidth() { measure(); return prefWidth; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public void layout() {
        measure(); layoutCount++;
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight()), pad = Math.min(padding, Math.min(width, height) / 2);
        float innerWidth = Math.max(0, width - 2 * pad), innerHeight = Math.max(0, height - 2 * pad), desired = headerHeight + weekdayHeight + headerGap + 6 * dayHeight;
        float factor = desired == 0 ? 0 : Math.min(1, innerHeight / desired), header = headerHeight * factor, week = weekdayHeight * factor, gap = headerGap * factor, row = dayHeight * factor;
        float navigationWidth = Math.min(headerHeight, innerWidth / 3), top = height - pad;
        previousButton.setBounds(pad, top - header, navigationWidth, header); nextButton.setBounds(width - pad - navigationWidth, top - header, navigationWidth, header);
        monthLabel.setBounds(pad + navigationWidth, top - header, Math.max(0, innerWidth - 2 * navigationWidth), header);
        float column = innerWidth / 7, weekdaysY = top - header - gap - week, daysTop = weekdaysY;
        for (int i = 0; i < 7; i++) weekdays[i].setBounds(pad + i * column + Math.min(column / 3, 10), weekdaysY, Math.max(0, column - Math.min(column / 3, 10)), week);
        for (int i = 0; i < days.length; i++) { days[i].setBounds(pad + (i % 7) * column, daysTop - (i / 7 + 1) * row, column, row); days[i].validate(); }
        previousButton.validate(); nextButton.validate(); monthLabel.validate();
    }
    private boolean allVisible() { for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true; }
    private static boolean validFocus(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage || actor.getParent() == null && actor != stage.getRoot()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false; return true;
    }
    private void cancelDayPresses() {
        Stage stage = getStage();
        for (DayButton button : days) if (button != null) { if (stage != null) stage.cancelTouchFocus(button); button.setDisabled(true); }
    }
    private void retireInput() {
        cancelDayPresses(); Stage stage = getStage();
        if (previousButton != null) { boolean visible = previousButton.isVisible(); previousButton.setVisible(false); if (visible) previousButton.setVisible(true); }
        if (nextButton != null) { boolean visible = nextButton.isVisible(); nextButton.setVisible(false); if (visible) nextButton.setVisible(true); }
        if (stage != null) {
            Actor keyboard = stage.getKeyboardFocus(), scroll = stage.getScrollFocus();
            if (keyboard == this || keyboard != null && keyboard.isDescendantOf(this)) stage.setKeyboardFocus(null);
            if (scroll == this || scroll != null && scroll.isDescendantOf(this)) stage.setScrollFocus(null);
        }
        contentDirty = true;
    }
    @Override public void setVisible(boolean visible) { if (!visible && ui != null) retireInput(); super.setVisible(visible); if (ui != null) ui.requestRendering(); }
    @Override protected void setStage(Stage stage) { if (getStage() != stage && ui != null) retireInput(); super.setStage(stage); }

    private final class DayButton extends UiButton {
        final int index;
        DayButton(int index) {
            super(UiCalendar.this.ui, "", Variant.GHOST); this.index = index; contentPadding(2).fontSize(12); setName("calendar-day-" + index);
            addListener(new FocusListener() {
                @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                    // Incoming focus is still cancellable by later listeners. Only
                    // retain an outgoing day that actually owned Stage focus.
                    if (!focused && actor == DayButton.this && getStage() != null && getStage().getKeyboardFocus() == DayButton.this && dates[index] != null) cursor = dates[index];
                }
            });
        }
        UiCalendar owner() { return UiCalendar.this; }
        @Override protected void activated() {
            UiDateTime date = dates[index];
            if (date == null || disabled || !allVisible() || !allowed(date)) return;
            boolean accepted = same(value, date) || setValue(date);
            if (accepted && dateActivated != null) dateActivated.accept(date);
        }
        @Override public boolean fire(Event event) {
            if ((event instanceof InputEvent || event instanceof FocusListener.FocusEvent && ((FocusListener.FocusEvent)event).isFocused())
                && (disabled || !allVisible() || dates[index] == null || isDisabled())) { event.cancel(); return true; }
            return super.fire(event);
        }
    }
}
