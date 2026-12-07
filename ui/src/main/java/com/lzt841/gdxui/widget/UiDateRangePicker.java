package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** A date-only range picker with explicit start/end drafts and one cancellable confirmation. */
public final class UiDateRangePicker extends UiButton {
    public enum Endpoint { START, END }

    /** Immutable inclusive Gregorian date interval. Times are normalized to midnight. */
    public static final class Range {
        private final UiDateTime start, end;
        public Range(UiDateTime start, UiDateTime end) {
            if (start == null || end == null) throw new IllegalArgumentException("Both range endpoints are required");
            this.start = date(start); this.end = date(end);
            if (this.start.isAfter(this.end)) throw new IllegalArgumentException("Range start must not follow its end");
        }
        public UiDateTime getStart() { return start; }
        public UiDateTime getEnd() { return end; }
        @Override public boolean equals(Object other) { return other instanceof Range && start.equals(((Range)other).start) && end.equals(((Range)other).end); }
        @Override public int hashCode() { return start.hashCode() * 31 + end.hashCode(); }
        @Override public String toString() { return format(start) + " – " + format(end); }
    }

    private Range value;
    private UiDateTime minimum, maximum;
    private Consumer<Range> change;
    private Popup popup;
    private int firstDayOfWeek;
    private String placeholderKey = "dateRange.placeholder", placeholder;
    private boolean changing, configuring, closing;

    public UiDateRangePicker(UiContext ui) {
        super(ui, ""); leftAligned(true); trailingIcon(UiIcon.CHEVRON_DOWN); refreshCaption();
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (!isDisabled() && (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP)) { open(); return true; }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }
    public Range getValue() { return value; }
    public UiDateTime getStart() { return value == null ? null : value.start; }
    public UiDateTime getEnd() { return value == null ? null : value.end; }
    public UiDateRangePicker value(UiDateTime start, UiDateTime end) { setValue(start, end); return this; }
    public boolean setValue(UiDateTime start, UiDateTime end) { return setValue(start == null && end == null ? null : new Range(start, end)); }
    /** A null value clears the selection. Invalid or vetoed replacements leave the draft intact. */
    public boolean setValue(Range next) {
        requireMutable(); checkRange(next);
        Popup current = popup; FocusSnapshot focus = current == null ? null : current.prepareClose();
        if (current != null && focus == null) return false;
        if (current != null && (popup != current || isDisabled() || !ownerVisible())) return false;
        boolean different = !same(value, next), accepted;
        try { accepted = commit(next); }
        catch (RuntimeException | Error failure) { if (popup == current && current != null) current.restore(focus); throw failure; }
        if (!accepted) { if (popup == current && current != null) current.restore(focus); return false; }
        if (popup == current && current != null) forceClose(false);
        if (different && change != null) change.accept(value);
        return true;
    }
    public UiDateRangePicker onChange(Consumer<Range> listener) { change = listener; return this; }
    /** Inclusive date bounds; an existing value outside the proposed bounds is rejected atomically. */
    public UiDateRangePicker bounds(UiDateTime min, UiDateTime max) {
        requireMutable(); UiDateTime low = date(min), high = date(max);
        if (low != null && high != null && low.isAfter(high)) throw new IllegalArgumentException("Minimum must not follow maximum");
        if (value != null && (!available(value.start, low, high) || !available(value.end, low, high)))
            throw new IllegalArgumentException("The selected range lies outside the proposed bounds");
        if (!close()) throw new IllegalStateException("A popup control vetoed focus loss; bounds have not changed");
        minimum = low; maximum = high; ui.requestRendering(); return this;
    }
    public UiDateTime getMinimum() { return minimum; }
    public UiDateTime getMaximum() { return maximum; }
    public UiDateRangePicker firstDayOfWeek(int value) {
        requireMutable(); if (value < 0 || value > 6) throw new IllegalArgumentException("First day must be Monday=0 through Sunday=6");
        if (firstDayOfWeek != value) { if (!close()) throw new IllegalStateException("A popup control vetoed focus loss"); firstDayOfWeek = value; }
        return this;
    }
    public int getFirstDayOfWeek() { return firstDayOfWeek; }
    public UiDateRangePicker placeholder(String text) {
        requireMutable(); if (text == null) throw new IllegalArgumentException("Placeholder is required");
        placeholderKey = null; placeholder = text; refreshCaption(); return this;
    }
    @Override public UiDateRangePicker localize(String key) { requireMutable(); placeholderKey = key; refreshCaption(); return this; }
    private void refreshCaption() {
        if (placeholderKey != null) placeholder = ui.tr(placeholderKey);
        super.setText(value == null ? placeholder == null ? "" : placeholder : value.toString());
    }
    private boolean commit(Range next) {
        if (same(value, next)) return true;
        Range previous = value; boolean accepted = false; changing = true;
        try { value = next; refreshCaption(); accepted = WidgetSupport.changed(this); }
        finally { if (!accepted) { value = previous; refreshCaption(); } changing = false; ui.requestRendering(); }
        return accepted;
    }
    private void requireMutable() {
        if (changing || configuring || closing || popup != null && popup.preparingClose)
            throw new IllegalStateException("Do not mutate a date range while dispatching or retiring its selection");
    }
    private void checkRange(Range candidate) {
        if (candidate != null && (!available(candidate.start, minimum, maximum) || !available(candidate.end, minimum, maximum)))
            throw new IllegalArgumentException("Range endpoints must lie within the date bounds");
    }
    private static boolean same(Range left, Range right) { return left == right || left != null && left.equals(right); }
    private static UiDateTime date(UiDateTime value) { return value == null ? null : new UiDateTime(value.year, value.month, value.day, 0, 0); }
    private static String format(UiDateTime value) { return String.format(Locale.ROOT, "%04d-%02d-%02d", value.year, value.month, value.day); }
    private static boolean available(UiDateTime candidate, UiDateTime low, UiDateTime high) { return (low == null || !candidate.isBefore(low)) && (high == null || !candidate.isAfter(high)); }
    private UiDateTime initialDate() {
        UiDateTime initial = value == null ? date(UiDateTime.today()) : value.start;
        if (minimum != null && initial.isBefore(minimum)) initial = minimum;
        if (maximum != null && initial.isAfter(maximum)) initial = maximum;
        return initial;
    }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        requireMutable(); Stage stage = getStage();
        if (isOpen() || stage == null || isDisabled() || !ownerVisible()) return;
        Popup opening = new Popup(stage); popup = opening; configuring = true;
        try {
            stage.addActor(opening); opening.position(); opening.syncDraft();
            if (!opening.calendar.focusDate(initialDate()) || popup != opening || isDisabled() || !ownerVisible() || getStage() != stage || getParent() != opening.ownerParent
                || !stage.setScrollFocus(opening.scroll) || popup != opening || isDisabled() || !ownerVisible() || getStage() != stage || getParent() != opening.ownerParent) { forceClose(true); return; }
            opening.revealFocus(); selected(true); ui.requestRendering();
        }
        catch (RuntimeException | Error failure) { forceClose(true); throw failure; }
        finally { configuring = false; }
    }
    /** Discards the draft. A focus-loss veto keeps the popup open. */
    public boolean close() {
        requireMutable(); if (popup == null) return true;
        if (popup.prepareClose() == null) return false;
        forceClose(false); return true;
    }
    public UiDateTime getDraftStart() { return popup == null ? getStart() : popup.start; }
    public UiDateTime getDraftEnd() { return popup == null ? getEnd() : popup.end; }
    public Range getDraftValue() { return popup == null ? value : popup.start == null || popup.end == null ? null : new Range(popup.start, popup.end); }
    public Endpoint getActiveEndpoint() { return popup == null ? Endpoint.START : popup.endpoint; }
    public boolean selectEndpoint(Endpoint endpoint) {
        requireMutable(); if (endpoint == null) throw new IllegalArgumentException("Endpoint is required");
        if (!isOpen() || isDisabled() || !ownerVisible()) return false;
        Popup current = popup; UiDateTime target = endpoint == Endpoint.START ? current.start : current.end; configuring = true;
        try {
            if (target != null && (current.calendar.getDisplayedYear() != target.year || current.calendar.getDisplayedMonth() != target.month)
                && !current.calendar.showMonth(target.year, target.month)) return false;
            if (popup != current || isDisabled() || !ownerVisible()) return false;
            current.endpoint = endpoint; current.syncDraft(); return true;
        } finally { configuring = false; }
    }
    /** Selects a day into the current draft. An end before the start begins a new interval. */
    public boolean previewDate(UiDateTime candidate) {
        requireMutable(); if (candidate == null || !isOpen() || isDisabled() || !ownerVisible()) return false;
        UiDateTime next = date(candidate); if (!available(next, minimum, maximum)) return false;
        if (popup.endpoint == Endpoint.START || popup.start == null || next.isBefore(popup.start)) {
            popup.start = next; if (popup.end != null && popup.end.isBefore(next)) popup.end = null; popup.endpoint = Endpoint.END;
        } else popup.end = next;
        popup.syncDraft(); ui.requestRendering(); return true;
    }
    /** Confirm is the sole popup commit action; date clicks and Enter in the calendar only preview. */
    public boolean confirmSelection() {
        requireMutable(); Range candidate = getDraftValue();
        if (!isOpen() || isDisabled() || !ownerVisible() || candidate == null) return false;
        Popup current = popup; FocusSnapshot focus = current.prepareClose(); if (focus == null) return false;
        if (popup != current || isDisabled() || !ownerVisible()) return false;
        boolean different = !same(value, candidate), accepted;
        try { accepted = commit(candidate); }
        catch (RuntimeException | Error failure) { if (popup == current) current.restore(focus); throw failure; }
        if (!accepted) { if (popup == current) current.restore(focus); return false; }
        if (popup == current) forceClose(false);
        if (different && change != null) change.accept(value); return true;
    }
    public UiCalendar getCalendar() { return popup == null ? null : popup.calendar; }
    public UiScrollPane getCalendarScrollPane() { return popup == null ? null : popup.scroll; }
    public UiButton getStartButton() { return popup == null ? null : popup.startButton; }
    public UiButton getEndButton() { return popup == null ? null : popup.endButton; }
    public UiButton getConfirmButton() { return popup == null ? null : popup.confirm; }
    public UiButton getCancelButton() { return popup == null ? null : popup.cancel; }
    private boolean ownerVisible() { for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true; }
    private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
    private static boolean valid(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage || actor.getParent() == null && actor != stage.getRoot()
            || actor instanceof UiControl && !((UiControl)actor).isFocusable()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false;
        return true;
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        stage.cancelTouchFocus(actor); if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) cancelTouches(stage, child);
    }
    private void forceClose(boolean restore) {
        if (popup == null || closing) return;
        Popup current = popup; popup = null; closing = true;
        try {
            Stage stage = current.getStage(); boolean keyboard = stage != null && inside(stage.getKeyboardFocus(), current), scroll = stage != null && inside(stage.getScrollFocus(), current);
            if (stage != null) cancelTouches(stage, current);
            current.calendar.setVisible(false); current.remove(); selected(false);
            if (restore && stage != null) {
                if (keyboard) stage.setKeyboardFocus(current.returnKeyboard());
                if (scroll) stage.setScrollFocus(valid(current.previousScroll, stage) ? current.previousScroll : null);
            }
        } finally { closing = false; ui.requestRendering(); }
    }
    @Override protected void activated() { if (isOpen()) close(); else open(); }
    @Override protected void interactionCancelled() { forceClose(true); super.interactionCancelled(); }
    @Override public boolean remove() { forceClose(true); return super.remove(); }
    @Override public void act(float delta) {
        super.act(delta);
        if (value == null && placeholderKey != null && !ui.tr(placeholderKey).equals(placeholder)) refreshCaption();
    }
    @Override public UiDateRangePicker icon(UiIcon icon) { super.icon(icon); return this; }
    @Override public UiDateRangePicker variant(Variant variant) { super.variant(variant); return this; }
    private static final class FocusSnapshot {
        final Actor keyboard, scroll;
        FocusSnapshot(Actor keyboard, Actor scroll) { this.keyboard = keyboard; this.scroll = scroll; }
    }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            // A focus-loss veto keeps this popup and draft alive, while still
            // consuming back so an underlying dialog does not close.
            close();
            return true;
        }

        @Override public boolean capturesTab(boolean backwards) { return true; }
        final Stage ownerStage;
        final Group ownerParent;
        final Actor previousKeyboard, previousScroll;
        final UiPanel panel = new UiPanel(ui);
        final UiCalendar calendar = new UiCalendar(ui, initialDate()).range(minimum, maximum).firstDayOfWeek(firstDayOfWeek);
        final UiScrollPane scroll = new UiScrollPane(ui, calendar);
        final UiButton startButton = new UiButton(ui, "").fontSize(12).contentPadding(4), endButton = new UiButton(ui, "").fontSize(12).contentPadding(4);
        final UiButton cancel = new UiButton(ui, ui.tr("action.cancel")).localize("action.cancel");
        final UiButton confirm = new UiButton(ui, ui.tr("action.confirm"), Variant.PRIMARY).localize("action.confirm");
        final UiLabel startLabel = new UiLabel(ui, ui.tr("date.rangeStart"), 12).localize("date.rangeStart"), endLabel = new UiLabel(ui, ui.tr("date.rangeEnd"), 12).localize("date.rangeEnd");
        final Vector2 anchor = new Vector2();
        final PickerPopupLayout placement = new PickerPopupLayout();
        UiDateTime start = getStart(), end = getEnd();
        Endpoint endpoint = Endpoint.START;
        boolean preparingClose, shift;
        float anchorX, anchorY, ownerWidth, ownerHeight, stageWidth, stageHeight, spacing, padding;
        long fontGeneration;
        String locale, startWord, endWord;
        Actor lastFocus;
        Popup(Stage stage) {
            ownerStage = stage; ownerParent = UiDateRangePicker.this.getParent(); previousKeyboard = stage.getKeyboardFocus(); previousScroll = stage.getScrollFocus();
            setName("date-range-popup"); setTransform(false); setTouchable(Touchable.enabled);
            panel.pad(0); panel.setTouchable(Touchable.enabled); addActor(panel);
            panel.addActor(startLabel); panel.addActor(endLabel); panel.addActor(startButton); panel.addActor(endButton); panel.addActor(scroll); panel.addActor(cancel); panel.addActor(confirm);
            startButton.setName("date-range-start"); endButton.setName("date-range-end"); cancel.setName("date-range-cancel"); confirm.setName("date-range-confirm");
            startButton.onClick(() -> selectEndpoint(Endpoint.START)); endButton.onClick(() -> selectEndpoint(Endpoint.END));
            cancel.onClick(UiDateRangePicker.this::close); confirm.onClick(UiDateRangePicker.this::confirmSelection);
            calendar.onDateActivated(UiDateRangePicker.this::previewDate); scroll.setScrollingDisabled(true, false); scroll.setSmoothScrolling(false);
            addCaptureListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (popup != Popup.this || isDisabled() || !ownerVisible()) { event.cancel(); return true; }
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = true;
                    if (keycode == Input.Keys.ESCAPE) { close(); event.stop(); return true; }
                    if (keycode != Input.Keys.TAB) return false;
                    nextFocus(shift || Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)));
                    event.stop(); return true;
                }
                @Override public boolean keyUp(InputEvent event, int keycode) { if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = false; return false; }
            });
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() != Popup.this) return false; close(); event.stop(); return true;
                }
            });
        }
        void syncDraft() {
            startWord = ui.tr("date.rangeStart"); endWord = ui.tr("date.rangeEnd");
            startButton.setText(start == null ? startWord : format(start)); endButton.setText(end == null ? endWord : format(end));
            startButton.accessibleName(startWord + " " + startButton.getText()); endButton.accessibleName(endWord + " " + endButton.getText());
            startButton.selected(endpoint == Endpoint.START); endButton.selected(endpoint == Endpoint.END);
            calendar.selectedRange(start, end); confirm.setDisabled(start == null || end == null);
        }
        Actor returnKeyboard() { return valid(previousKeyboard, ownerStage) ? previousKeyboard : valid(UiDateRangePicker.this, ownerStage) ? UiDateRangePicker.this : null; }
        FocusSnapshot prepareClose() {
            FocusSnapshot previous = new FocusSnapshot(ownerStage.getKeyboardFocus(), ownerStage.getScrollFocus()); boolean accepted = false; preparingClose = true;
            try {
                if (inside(previous.keyboard, this) && !ownerStage.setKeyboardFocus(returnKeyboard())) return null;
                if (inside(previous.scroll, this) && !ownerStage.setScrollFocus(valid(previousScroll, ownerStage) ? previousScroll : null)) return null;
                if (popup != this || isDisabled() || !ownerVisible() || inside(ownerStage.getKeyboardFocus(), this) || inside(ownerStage.getScrollFocus(), this)) return null;
                accepted = true; return previous;
            } finally { try { if (!accepted) restore(previous); } finally { preparingClose = false; } }
        }
        void restore(FocusSnapshot snapshot) {
            if (snapshot == null || popup != this || getStage() != ownerStage) return;
            ownerStage.setKeyboardFocus(valid(snapshot.keyboard, ownerStage) ? snapshot.keyboard : null); ownerStage.setScrollFocus(valid(snapshot.scroll, ownerStage) ? snapshot.scroll : null);
        }
        void nextFocus(boolean backwards) {
            List<Actor> order = new ArrayList<Actor>(); collect(this, order);
            if (order.isEmpty()) return; int index = order.indexOf(ownerStage.getKeyboardFocus());
            index = index < 0 ? 0 : (index + (backwards ? order.size() - 1 : 1)) % order.size(); Actor next = order.get(index);
            if (ownerStage.setKeyboardFocus(next)) revealFocus();
        }
        void revealFocus() {
            Actor focus = ownerStage.getKeyboardFocus(); if (focus == lastFocus) return; lastFocus = focus;
            if (focus != null && focus.isDescendantOf(calendar)) {
                scroll.validate(); Vector2 at = calendar.stageToLocalCoordinates(focus.localToStageCoordinates(anchor.set(0, 0)));
                scroll.scrollTo(at.x, at.y, focus.getWidth(), focus.getHeight(), false, false); scroll.updateVisualScroll();
            }
        }
        void collect(Group group, List<Actor> order) {
            for (Actor child : group.getChildren()) if (child.isVisible()) {
                if (child instanceof UiControl && ((UiControl)child).isFocusable()) order.add(child);
                if (child instanceof Group) collect((Group)child, order);
            }
        }
        void position() {
            stageWidth = Math.max(0, ownerStage.getWidth()); stageHeight = Math.max(0, ownerStage.getHeight()); ownerWidth = UiDateRangePicker.this.getWidth(); ownerHeight = UiDateRangePicker.this.getHeight(); setBounds(0, 0, stageWidth, stageHeight);
            UiDateRangePicker.this.localToStageCoordinates(anchor.set(0, 0)); anchorX = anchor.x; anchorY = anchor.y;
            fontGeneration = ui.fonts().generation(); spacing = ui.metrics().getSpacingScale(); padding = ui.metrics().getPaddingScale(); locale = ui.localization().getLocale().toLanguageTag();
            float width = Math.min(Math.max(360, ownerWidth), Math.max(0, stageWidth - 16));
            float inset = Math.min(ui.metrics().padding(8), width / 4), inner = Math.max(0, width - inset * 2), gap = Math.min(ui.metrics().gap(8), inner / 4);
            float label = Math.max(20, 12 * ui.fonts().getScaleMultiplier() + 6), control = Math.max(44, 13 * ui.fonts().getScaleMultiplier() + 18);
            calendar.setWidth(inner); float body = calendar.getPrefHeight();
            float desiredHeight = label + control * 2 + body + gap * 2 + inset * 2, height = Math.min(desiredHeight, Math.max(0, stageHeight - 16));
            placement.layout(stageWidth, stageHeight, width, height, anchorX, anchorY, ownerHeight, false);
            panel.setBounds(Math.max(0, Math.min(placement.panelX, stageWidth - width)), Math.max(0, Math.min(placement.panelY, stageHeight - height)), width, height);
            float available = Math.max(0, height - inset * 2), labelHeight = Math.min(label, available / 6), row = Math.min(control, Math.max(0, (available - labelHeight) / 3));
            float actualGap = Math.min(gap, Math.max(0, available - labelHeight - row * 2) / 2), half = Math.max(0, (inner - gap) / 2), right = inset + half + gap;
            startLabel.setBounds(inset, height - inset - labelHeight, half, labelHeight); endLabel.setBounds(right, height - inset - labelHeight, half, labelHeight);
            startButton.setBounds(inset, height - inset - labelHeight - row, half, row); endButton.setBounds(right, height - inset - labelHeight - row, half, row);
            cancel.setBounds(inset, inset, half, row); confirm.setBounds(right, inset, half, row);
            scroll.setBounds(inset, inset + row + actualGap, inner, Math.max(0, available - labelHeight - row * 2 - actualGap * 2)); scroll.validate(); lastFocus = null; panel.invalidate();
        }
        @Override public void act(float delta) {
            super.act(delta); if (popup != this) return;
            if (UiDateRangePicker.this.getStage() != ownerStage || UiDateRangePicker.this.getParent() != ownerParent || isDisabled() || !ownerVisible() || !isVisible()
                || !inside(ownerStage.getKeyboardFocus(), this)) { forceClose(true); return; }
            UiDateRangePicker.this.localToStageCoordinates(anchor.set(0, 0));
            if (anchor.x != anchorX || anchor.y != anchorY || ownerWidth != UiDateRangePicker.this.getWidth() || ownerHeight != UiDateRangePicker.this.getHeight()
                || stageWidth != ownerStage.getWidth() || stageHeight != ownerStage.getHeight() || fontGeneration != ui.fonts().generation()
                || spacing != ui.metrics().getSpacingScale() || padding != ui.metrics().getPaddingScale() || !locale.equals(ui.localization().getLocale().toLanguageTag())) { position(); syncDraft(); }
            else if (!ui.tr("date.rangeStart").equals(startWord) || !ui.tr("date.rangeEnd").equals(endWord)) syncDraft();
            revealFocus();
        }
    }
}
