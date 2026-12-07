package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Searchable keyed multiple selection. Popup toggles are drafts until explicit confirmation. */
public final class UiMultiSelect extends UiButton {
    /** Immutable item metadata. Labels may repeat; keys must be unique within the complete data set. */
    public static final class Option {
        private final String key, label, searchable;
        private final boolean disabled;
        private final List<String> keywords;
        public Option(String key, String label) { this(key, label, false); }
        public Option(String key, String label, boolean disabled) { this(key, label, disabled, Collections.<String>emptyList()); }
        private Option(String key, String label, boolean disabled, List<String> keywords) {
            if (key == null || key.trim().isEmpty() || label == null) throw new IllegalArgumentException("An option needs a nonblank key and a label");
            this.key = key; this.label = label; this.disabled = disabled;
            List<String> copy = new ArrayList<String>(keywords.size()); StringBuilder text = new StringBuilder(key).append('\n').append(label);
            for (String word : keywords) { if (word == null) throw new IllegalArgumentException("Keywords cannot be null"); copy.add(word); text.append('\n').append(word); }
            this.keywords = Collections.unmodifiableList(copy); searchable = text.toString().toLowerCase(Locale.ROOT);
        }
        public Option disabled(boolean value) { return value == disabled ? this : new Option(key, label, value, keywords); }
        public Option keywords(String... words) {
            if (words == null) throw new IllegalArgumentException("Keywords are required"); return new Option(key, label, disabled, Arrays.asList(words.clone()));
        }
        public String getKey() { return key; }
        public String getLabel() { return label; }
        public boolean isDisabled() { return disabled; }
        public List<String> getKeywords() { return keywords; }
    }

    private List<Option> items = Collections.emptyList(), selectedOptions = Collections.emptyList();
    private Map<String, Option> byKey = Collections.emptyMap();
    private Set<String> selectedKeys = Collections.emptySet();
    private List<String> selectedSnapshot = Collections.emptyList();
    private Consumer<List<String>> change;
    private String placeholderKey = "multiSelect.placeholder", placeholder;
    private float popupWidth = 360, popupHeight = 360;
    private boolean changing, configuring, closing;
    private Popup popup;

    public UiMultiSelect(UiContext ui, Option... options) {
        super(ui, ""); leftAligned(true); trailingIcon(UiIcon.CHEVRON_DOWN); items(options);
        addListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (!isDisabled() && (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP)) { open(); return true; }
                return false;
            }
        });
        setSize(getPrefWidth(), getPrefHeight());
    }
    public UiMultiSelect items(Option... options) {
        if (options == null) throw new IllegalArgumentException("Options are required"); return items(Arrays.asList(options.clone()));
    }
    /** Validates the replacement first; surviving keys retain selection without a value event. */
    public UiMultiSelect items(List<? extends Option> options) {
        requireMutable(); if (options == null) throw new IllegalArgumentException("Options are required");
        List<Option> copy = new ArrayList<Option>(options.size()); Map<String, Option> map = new HashMap<String, Option>();
        for (Option option : options) {
            if (option == null || map.put(option.key, option) != null) throw new IllegalArgumentException("Options need unique non-null keys"); copy.add(option);
        }
        if (!close()) throw new IllegalStateException("A popup control vetoed focus loss; option data has not changed");
        items = Collections.unmodifiableList(copy); byKey = map;
        Set<String> surviving = new LinkedHashSet<String>(selectedKeys); surviving.retainAll(map.keySet());
        applyValue(surviving); refreshCaption(); ui.requestRendering(); return this;
    }
    public List<Option> getItems() { return items; }
    public List<String> getSelectedKeys() { return selectedSnapshot; }
    public List<Option> getSelectedOptions() { return selectedOptions; }
    public UiMultiSelect selectedKeys(String... keys) { setSelectedKeys(keys); return this; }
    public boolean setSelectedKeys(String... keys) {
        if (keys == null) throw new IllegalArgumentException("Selected keys are required"); return setSelectedKeys(Arrays.asList(keys));
    }
    /** Programmatic selection may include disabled options. Unknown keys fail atomically. */
    public boolean setSelectedKeys(Collection<String> keys) {
        requireMutable(); if (keys == null) throw new IllegalArgumentException("Selected keys are required");
        Set<String> next = new LinkedHashSet<String>();
        for (String key : keys) { if (!byKey.containsKey(key)) throw new IllegalArgumentException("Unknown multi-select key: " + key); next.add(key); }
        boolean changed = !selectedKeys.equals(next);
        Popup current = popup; FocusSnapshot focus = current == null ? null : current.prepareClose();
        if (current != null && focus == null) return false;
        boolean accepted;
        try { accepted = commit(next); }
        catch (RuntimeException | Error failure) { if (current != null && popup == current) current.restore(focus); throw failure; }
        if (!accepted) { if (current != null && popup == current) current.restore(focus); return false; }
        if (current != null && popup == current) forceClose(false);
        if (changed && change != null) change.accept(selectedSnapshot); return true;
    }
    public UiMultiSelect onChange(Consumer<List<String>> listener) { change = listener; return this; }
    public UiMultiSelect placeholder(String text) {
        requireMutable(); if (text == null) throw new IllegalArgumentException("Placeholder is required"); placeholderKey = null; placeholder = text; refreshCaption(); return this;
    }
    @Override public UiMultiSelect localize(String key) { requireMutable(); placeholderKey = key; if (key != null) placeholder = ui.tr(key); refreshCaption(); return this; }
    public UiMultiSelect popupSize(float width, float height) {
        requireMutable(); positive(width); positive(height); popupWidth = width; popupHeight = height; if (popup != null) popup.position(); return this;
    }
    private static void positive(float value) { if (!Float.isFinite(value) || value <= 0) throw new IllegalArgumentException("Popup dimensions must be finite and positive"); }
    private void requireMutable() {
        if (changing || configuring || closing || popup != null && (popup.dispatchingQuery || popup.filtering || popup.preparingClose))
            throw new IllegalStateException("Do not mutate a multi-select while dispatching or retiring its selection");
    }
    private void applyValue(Set<String> keys) {
        Set<String> ordered = new LinkedHashSet<String>(); List<Option> options = new ArrayList<Option>();
        for (Option item : items) if (keys.contains(item.key)) { ordered.add(item.key); options.add(item); }
        selectedKeys = Collections.unmodifiableSet(ordered); selectedSnapshot = Collections.unmodifiableList(new ArrayList<String>(ordered)); selectedOptions = Collections.unmodifiableList(options);
    }
    private boolean commit(Set<String> keys) {
        if (selectedKeys.equals(keys)) return true;
        Set<String> previous = selectedKeys; boolean accepted = false; changing = true;
        try { applyValue(keys); refreshCaption(); accepted = WidgetSupport.changed(this); }
        finally { if (!accepted) { applyValue(previous); refreshCaption(); } changing = false; ui.requestRendering(); }
        return accepted;
    }
    private void refreshCaption() {
        if (placeholderKey != null) placeholder = ui.tr(placeholderKey);
        StringBuilder text = new StringBuilder();
        for (Option option : selectedOptions) { if (text.length() > 0) text.append(", "); text.append(option.label); }
        super.setText(selectedOptions.isEmpty() ? placeholder == null ? "" : placeholder : text.toString());
    }

    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        requireMutable(); Stage stage = getStage();
        if (isOpen() || stage == null || isDisabled() || !ownerVisible()) return;
        Popup opening = new Popup(stage); popup = opening;
        configuring = true;
        try { stage.addActor(opening); opening.initialize(); }
        catch (RuntimeException | Error failure) { forceClose(true); throw failure; }
        finally { configuring = false; }
        if (!stage.setKeyboardFocus(opening.query) || !stage.setScrollFocus(opening.list.getScrollPane())) { forceClose(true); return; }
        selected(true); ui.requestRendering();
    }
    /** Cancels the draft. A focus-loss veto keeps the popup open and returns false. */
    public boolean close() {
        requireMutable(); if (popup == null) return true;
        if (popup.prepareClose() == null) return false;
        forceClose(false); return true;
    }
    private void forceClose(boolean restore) {
        if (popup == null || closing) return;
        Popup current = popup; popup = null; closing = true;
        try {
            Stage stage = current.getStage(); boolean keyboard = stage != null && inside(stage.getKeyboardFocus(), current), scroll = stage != null && inside(stage.getScrollFocus(), current);
            if (stage != null) cancelTouches(stage, current);
            current.query.setVisible(false); current.list.setVisible(false); current.remove(); selected(false);
            if (restore && stage != null) {
                if (keyboard) stage.setKeyboardFocus(current.returnKeyboard());
                if (scroll) stage.setScrollFocus(validFocus(current.previousScroll, stage) ? current.previousScroll : null);
            }
        } finally { closing = false; ui.requestRendering(); }
    }
    /** Confirms exactly one draft transaction. Cancellation or dispatch failure leaves the draft open. */
    public boolean confirmSelection() {
        requireMutable(); if (!isOpen() || isDisabled() || !ownerVisible() || popup.query.getComposingStart() >= 0) return false;
        Popup current = popup; FocusSnapshot focus = current.prepareClose(); if (focus == null) return false;
        boolean changed = !selectedKeys.equals(current.draft); boolean accepted;
        try { accepted = commit(new LinkedHashSet<String>(current.draft)); }
        catch (RuntimeException | Error failure) { if (popup == current) current.restore(focus); throw failure; }
        if (!accepted) { if (popup == current) current.restore(focus); return false; }
        if (popup == current) forceClose(false);
        if (changed && change != null) change.accept(selectedSnapshot); return true;
    }
    /** Draft changes never emit the committed value event. Disabled entries cannot be toggled. */
    public boolean toggleDraft(String key) {
        requireMutable(); Option option = byKey.get(key);
        if (!isOpen() || isDisabled() || !ownerVisible() || option == null || option.disabled || popup.query.getComposingStart() >= 0) return false;
        if (!popup.draft.remove(key)) popup.draft.add(key); popup.syncRows(); ui.requestRendering(); return true;
    }
    public List<String> getDraftKeys() {
        if (popup == null) return selectedSnapshot;
        List<String> keys = new ArrayList<String>(); for (Option item : items) if (popup.draft.contains(item.key)) keys.add(item.key); return Collections.unmodifiableList(keys);
    }
    public UiMultiSelect query(String text) {
        requireMutable(); if (popup == null) throw new IllegalStateException("Open the popup before changing its query"); popup.query.setText(text); return this;
    }
    public String getQuery() { return popup == null ? "" : popup.query.getText(); }
    public List<Option> getFilteredItems() { if (popup == null) return items; popup.syncFilter(); return popup.matches; }
    public UiTextField getQueryField() { return popup == null ? null : popup.query; }
    public UiVirtualList<Option> getList() { return popup == null ? null : popup.list; }
    public UiButton getConfirmButton() { return popup == null ? null : popup.confirm; }
    public UiButton getCancelButton() { return popup == null ? null : popup.cancel; }
    public UiButton getClearButton() { return popup == null ? null : popup.clear; }
    public String getActiveKey() { if (popup == null) return null; popup.syncFilter(); return popup.active < 0 ? null : popup.matches.get(popup.active).key; }
    public long getFilterCount() { return popup == null ? 0 : popup.filterCount; }
    /** Candidate visits of successful filters in the current popup; zero while closed. */
    public long getFilterCandidateCount() { return popup == null ? 0 : popup.filterCandidateCount; }
    private static boolean refines(String[] previous, String[] next) {
        for (String old : previous) {
            boolean covered = false;
            for (String token : next) if (token.contains(old)) { covered = true; break; }
            if (!covered) return false;
        }
        return true;
    }
    private boolean ownerVisible() { for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true; }
    private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
    private static boolean validFocus(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage || actor.getParent() == null && actor != stage.getRoot() || actor instanceof UiControl && !((UiControl)actor).isFocusable()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false; return true;
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        stage.cancelTouchFocus(actor); if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) cancelTouches(stage, child);
    }
    @Override protected void activated() { if (isOpen()) close(); else open(); }
    @Override protected void interactionCancelled() { forceClose(true); super.interactionCancelled(); }
    @Override public boolean remove() { forceClose(true); return super.remove(); }
    @Override public void act(float delta) {
        super.act(delta);
        if (selectedOptions.isEmpty() && placeholderKey != null && !ui.tr(placeholderKey).equals(placeholder)) refreshCaption();
    }
    @Override public UiMultiSelect icon(UiIcon icon) { super.icon(icon); return this; }
    @Override public UiMultiSelect variant(Variant variant) { super.variant(variant); return this; }
    @Override public UiMultiSelect onClick(Runnable callback) { super.onClick(callback); return this; }
    private static final class FocusSnapshot {
        final Actor keyboard, scroll;
        FocusSnapshot(Actor keyboard, Actor scroll) { this.keyboard = keyboard; this.scroll = scroll; }
    }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            // Consume this back action even when a focus listener vetoes the
            // close; it must not fall through and dismiss an owner dialog.
            close();
            return true;
        }

        final Stage ownerStage;
        final Actor previousFocus, previousScroll;
        final Group ownerParent;
        final UiPanel panel = new UiPanel(ui);
        final QueryEditor query = new QueryEditor();
        final UiButton clear = new UiButton(ui, "", Variant.GHOST).icon(UiIcon.CLOSE);
        final UiButton cancel = new UiButton(ui, ui.tr("action.cancel")).localize("action.cancel");
        final UiButton confirm = new UiButton(ui, ui.tr("action.confirm"), Variant.PRIMARY).localize("action.confirm");
        final UiLabel empty = new UiLabel(ui, ui.tr("multiSelect.empty"), 13).localize("multiSelect.empty").wrap(true);
        final UiVirtualList<Option> list;
        final Set<String> draft = new LinkedHashSet<String>(selectedKeys);
        final PickerPopupLayout placement = new PickerPopupLayout();
        final Vector2 anchor = new Vector2();
        List<Option> matches = Collections.emptyList();
        int[] enabled = new int[0];
        int active = -1;
        String filteredQuery = null, locale;
        String[] filteredTokens;
        boolean filtering, dispatchingQuery, preparingClose, shift, toggleDown;
        long filterCount, filterCandidateCount;
        float anchorX, anchorY, stageWidth, stageHeight, ownerWidth, ownerHeight, fontScale, spacing, padding;
        Popup(Stage stage) {
            ownerStage = stage; previousFocus = stage.getKeyboardFocus(); previousScroll = stage.getScrollFocus(); ownerParent = UiMultiSelect.this.getParent();
            setName("multi-select-popup"); setTransform(false); setTouchable(Touchable.enabled);
            query.setName("multi-select-query"); clear.setName("multi-select-clear"); cancel.setName("multi-select-cancel"); confirm.setName("multi-select-confirm");
            list = new UiVirtualList<Option>(ui, 44, OptionButton::new, (actor, option) -> ((OptionButton)actor).bind(option)); list.setName("multi-select-list");
            clear.onClick(() -> { if (query.getComposingStart() < 0) { query.setText(""); ownerStage.setKeyboardFocus(query); } });
            cancel.onClick(UiMultiSelect.this::close); confirm.onClick(UiMultiSelect.this::confirmSelection);
            panel.pad(0); panel.setTouchable(Touchable.enabled); panel.addActor(query); panel.addActor(clear); panel.addActor(list); panel.addActor(empty); panel.addActor(cancel); panel.addActor(confirm); addActor(panel);
            addCaptureListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (popup != Popup.this || isDisabled() || !ownerVisible()) { event.cancel(); return true; }
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = true;
                    if (keycode == Input.Keys.ESCAPE && query.getComposingStart() < 0) { close(); event.stop(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        nextFocus(shift || Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT))); event.stop(); return true;
                    }
                    Actor target = event.getTarget(); if (target != query && target != list && target != Popup.this) return false;
                    if (keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE && target != query) {
                        if (!toggleDown) { toggleDown = true; if (query.getComposingStart() < 0 && active >= 0) toggleDraft(matches.get(active).key); }
                        event.stop(); return true;
                    }
                    if (query.getComposingStart() >= 0) return false;
                    if (keycode == Input.Keys.DOWN || keycode == Input.Keys.UP || keycode == Input.Keys.HOME || keycode == Input.Keys.END) {
                        navigate(keycode); event.stop(); return true;
                    }
                    return false;
                }
                @Override public boolean keyUp(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) shift = false;
                    if (keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE) toggleDown = false; return false;
                }
            });
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (event.getTarget() != Popup.this || button != Input.Buttons.LEFT && button != Input.Buttons.RIGHT) return false;
                    close(); event.stop(); return true;
                }
            });
        }
        void initialize() { syncFilter(); position(); }
        @Override public boolean capturesTab(boolean backwards) { return true; }
        void syncFilter() { if (!filtering && !dispatchingQuery && !query.getText().equals(filteredQuery)) filter(query.getText()); }
        void filter(String text) {
            if (filtering) return;
            String previous = active < 0 ? null : matches.get(active).key;
            String normalized = text.trim().toLowerCase(Locale.ROOT); String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
            // The catalog is immutable throughout a popup session. A refined query
            // can only remove matches; broadening must revisit the complete catalog.
            boolean refinement = filteredTokens != null && refines(filteredTokens, tokens);
            boolean equivalent = refinement && refines(tokens, filteredTokens);
            List<Option> candidates = refinement ? matches : items;
            List<Option> snapshot; int[] indices; int nextActive = -1, visited;
            if (equivalent) {
                snapshot = matches; indices = enabled;
                nextActive = active >= 0 ? active : enabled.length == 0 ? -1 : enabled[0]; visited = 0;
            } else {
                // An additional constraint may still accept every immutable
                // candidate. Delay the copy until an exclusion actually occurs.
                List<Option> next = null;
                int matchingCount = 0, enabledCount = 0;
                for (int i = 0; i < candidates.size(); i++) {
                    Option option = candidates.get(i);
                    boolean match = true; for (String token : tokens) if (!option.searchable.contains(token)) { match = false; break; }
                    if (match) {
                        if (!option.disabled) {
                            if (option.key.equals(previous)) nextActive = matchingCount;
                            enabledCount++;
                        }
                        if (next != null) next.add(option);
                        matchingCount++;
                    } else if (next == null) {
                        next = i == 0 ? new ArrayList<Option>() : new ArrayList<Option>(i);
                        for (int prefix = 0; prefix < i; prefix++) next.add(candidates.get(prefix));
                    }
                }
                snapshot = next == null ? candidates : Collections.unmodifiableList(next);
                if (snapshot == matches) indices = enabled;
                else {
                    indices = new int[enabledCount]; int enabledPosition = 0;
                    for (int i = 0; i < snapshot.size(); i++) if (!snapshot.get(i).disabled) indices[enabledPosition++] = i;
                }
                if (nextActive < 0 && enabledCount > 0) nextActive = indices[0];
                visited = candidates.size();
            }
            filtering = true;
            try {
                list.itemsSnapshot(snapshot); matches = snapshot; enabled = indices;
                active = nextActive; filteredQuery = text; filteredTokens = tokens; filterCount++; filterCandidateCount += visited; clear.setDisabled(text.isEmpty());
                list.setVisible(!matches.isEmpty()); empty.setVisible(matches.isEmpty());
                list.getScrollPane().setScrollY(0); list.getScrollPane().updateVisualScroll();
            } finally { filtering = false; }
            ui.requestRendering();
        }
        void navigate(int key) {
            syncFilter(); if (enabled.length == 0) return;
            if (key == Input.Keys.HOME) active = enabled[0]; else if (key == Input.Keys.END) active = enabled[enabled.length - 1];
            else { int rank = active < 0 ? key == Input.Keys.UP ? enabled.length : -1 : Math.max(-1, Arrays.binarySearch(enabled, active)); active = enabled[Math.max(0, Math.min(enabled.length - 1, rank + (key == Input.Keys.UP ? -1 : 1)))]; }
            syncRows(); list.scrollToIndex(active); ui.requestRendering();
        }
        void syncRows() {
            Actor content = list.getScrollPane().getActor(); if (!(content instanceof Group)) return;
            for (Actor wrapper : ((Group)content).getChildren()) if (wrapper instanceof Group && ((Group)wrapper).getChildren().size > 0) {
                Actor actor = ((Group)wrapper).getChildren().first(); if (actor instanceof UiMultiSelect.OptionButton) ((OptionButton)actor).syncState();
            }
        }
        Actor returnKeyboard() { return validFocus(previousFocus, ownerStage) ? previousFocus : validFocus(UiMultiSelect.this, ownerStage) ? UiMultiSelect.this : null; }
        FocusSnapshot prepareClose() {
            FocusSnapshot previous = new FocusSnapshot(ownerStage.getKeyboardFocus(), ownerStage.getScrollFocus()); boolean accepted = false;
            preparingClose = true;
            try {
                if (inside(previous.keyboard, this) && !ownerStage.setKeyboardFocus(returnKeyboard())) return null;
                if (inside(previous.scroll, this) && !ownerStage.setScrollFocus(validFocus(previousScroll, ownerStage) ? previousScroll : null)) return null;
                if (inside(ownerStage.getKeyboardFocus(), this) || inside(ownerStage.getScrollFocus(), this)) return null;
                accepted = true; return previous;
            } finally { try { if (!accepted) restore(previous); } finally { preparingClose = false; } }
        }
        void restore(FocusSnapshot focus) {
            if (focus == null) return;
            ownerStage.setKeyboardFocus(validFocus(focus.keyboard, ownerStage) ? focus.keyboard : null);
            ownerStage.setScrollFocus(validFocus(focus.scroll, ownerStage) ? focus.scroll : null);
        }
        void nextFocus(boolean backwards) {
            List<Actor> order = new ArrayList<Actor>(); order.add(query); if (!matches.isEmpty()) order.add(list); if (!clear.isDisabled()) order.add(clear); order.add(cancel); order.add(confirm);
            int index = order.indexOf(ownerStage.getKeyboardFocus()); index = index < 0 ? 0 : (index + (backwards ? order.size() - 1 : 1)) % order.size(); ownerStage.setKeyboardFocus(order.get(index));
        }
        void position() {
            stageWidth = Math.max(0, ownerStage.getWidth()); stageHeight = Math.max(0, ownerStage.getHeight()); ownerWidth = UiMultiSelect.this.getWidth(); ownerHeight = UiMultiSelect.this.getHeight(); setBounds(0, 0, stageWidth, stageHeight);
            UiMultiSelect.this.localToStageCoordinates(anchor.set(0, 0)); anchorX = anchor.x; anchorY = anchor.y;
            float width = Math.min(Math.max(ownerWidth, popupWidth), Math.max(0, stageWidth - 16));
            float height = Math.min(popupHeight * Math.max(1, ui.fonts().getScaleMultiplier()), Math.max(0, stageHeight - 16));
            placement.layout(stageWidth, stageHeight, width, height, anchorX, anchorY, ownerHeight, false);
            panel.setBounds(Math.max(0, Math.min(placement.panelX, stageWidth - width)), Math.max(0, Math.min(placement.panelY, stageHeight - height)), width, height);
            fontScale = ui.fonts().getScaleMultiplier(); spacing = ui.metrics().getSpacingScale(); padding = ui.metrics().getPaddingScale(); locale = ui.localization().getLocale().toLanguageTag();
            query.placeholder(ui.tr("multiSelect.search")); query.accessibleName(ui.tr("multiSelect.search")); clear.accessibleName(ui.tr("input.clear")); cancel.getPrefWidth(); confirm.getPrefWidth();
            float inset = Math.min(ui.metrics().padding(8), Math.min(width, height) / 4), innerWidth = Math.max(0, width - 2 * inset), innerHeight = Math.max(0, height - 2 * inset);
            float row = Math.max(44, 13 * fontScale + 18), header = Math.min(row, innerHeight / 2), footer = Math.min(row, Math.max(0, innerHeight - header));
            float gap = Math.min(ui.metrics().gap(8), Math.max(0, innerHeight - header - footer) / 2), xGap = Math.min(ui.metrics().gap(8), innerWidth / 4);
            float clearWidth = Math.min(row, Math.max(0, innerWidth - xGap)), queryWidth = Math.max(0, innerWidth - xGap - clearWidth);
            query.setBounds(inset, height - inset - header, queryWidth, header); clear.setBounds(inset + queryWidth + xGap, height - inset - header, clearWidth, header);
            float actionGap = Math.min(xGap, innerWidth), actionWidth = Math.max(0, (innerWidth - actionGap) / 2);
            cancel.setBounds(inset, inset, actionWidth, footer); confirm.setBounds(inset + actionWidth + actionGap, inset, actionWidth, footer);
            float bodyHeight = Math.max(0, innerHeight - header - footer - 2 * gap);
            list.setBounds(inset, inset + footer + gap, innerWidth, bodyHeight); empty.setBounds(inset, inset + footer + gap, innerWidth, bodyHeight); list.validate(); panel.invalidate();
        }
        @Override public void act(float delta) {
            super.act(delta); if (popup != this) return;
            UiMultiSelect.this.localToStageCoordinates(anchor.set(0, 0));
            if (UiMultiSelect.this.getStage() != ownerStage || UiMultiSelect.this.getParent() != ownerParent || isDisabled() || !ownerVisible() || !isVisible()
                || stageWidth != ownerStage.getWidth() || stageHeight != ownerStage.getHeight() || ownerWidth != UiMultiSelect.this.getWidth() || ownerHeight != UiMultiSelect.this.getHeight()
                || Math.abs(anchor.x - anchorX) > .5f || Math.abs(anchor.y - anchorY) > .5f || !inside(ownerStage.getKeyboardFocus(), this)) { forceClose(true); return; }
            syncFilter();
            if (fontScale != ui.fonts().getScaleMultiplier() || spacing != ui.metrics().getSpacingScale() || padding != ui.metrics().getPaddingScale() || !locale.equals(ui.localization().getLocale().toLanguageTag())) position();
        }
        private final class QueryEditor extends UiTextField {
            private Consumer<String> observer;
            QueryEditor() {
                super(UiMultiSelect.this.ui);
                super.onChange(text -> {
                    dispatchingQuery = true;
                    try { if (observer != null) observer.accept(text); }
                    finally { dispatchingQuery = false; }
                    filter(getText());
                });
            }
            @Override public UiTextField onChange(Consumer<String> listener) { observer = listener; return this; }
            @Override public void setText(String value) { requireMutable(); syncFilter(); super.setText(value); }
            @Override public boolean fire(Event event) {
                if (!(event instanceof ChangeListener.ChangeEvent)) return super.fire(event);
                dispatchingQuery = true; try { return super.fire(event); } finally { dispatchingQuery = false; }
            }
            @Override public void requestNativeInput() { if (popup == Popup.this && !isDisabled() && ownerVisible() && !UiMultiSelect.this.isDisabled()) super.requestNativeInput(); }
        }
    }
    private final class OptionButton extends UiButton {
        Option option;
        OptionButton() { super(UiMultiSelect.this.ui, "", Variant.GHOST); leftAligned(true); setFocusable(false); onClick(() -> { if (option != null) toggleDraft(option.key); }); }
        void bind(Option value) { option = value; setText(value.label); syncState(); }
        void syncState() {
            boolean checked = option != null && popup != null && popup.draft.contains(option.key);
            boolean active = option != null && popup != null && popup.active >= 0 && popup.matches.get(popup.active) == option;
            setDisabled(UiMultiSelect.this.isDisabled() || option == null || option.disabled); icon(checked ? UiIcon.CHECK : null);
            selected(checked); variant(checked || active ? Variant.SECONDARY : Variant.GHOST);
        }
        @Override public void act(float delta) { super.act(delta); }
    }
}
