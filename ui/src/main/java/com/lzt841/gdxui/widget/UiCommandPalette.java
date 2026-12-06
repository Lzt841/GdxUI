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
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * An embeddable command picker with a real query editor and virtualized standard
 * buttons. Applications can place this actor in the existing UiOverlays.dialog;
 * this component never creates another focus root or owns a global shortcut.
 */
public final class UiCommandPalette extends WidgetGroup {
    /** Immutable command metadata. Builder methods return a new value and retain the stable key. */
    public static final class Command {
        private final String key, label, group, searchText, caption;
        private final List<String> keywords;
        private final boolean disabled;
        private final Runnable action;

        public Command(String key, String label, Runnable action) { this(key, label, "", Collections.<String>emptyList(), false, action); }
        private Command(String key, String label, String group, List<String> keywords, boolean disabled, Runnable action) {
            if (key == null || key.trim().isEmpty() || label == null || label.trim().isEmpty() || action == null)
                throw new IllegalArgumentException("A command needs a nonblank key and label, and an action");
            this.key = key; this.label = label; this.group = group == null ? "" : group;
            this.keywords = Collections.unmodifiableList(new ArrayList<String>(keywords)); this.disabled = disabled; this.action = action;
            StringBuilder search = new StringBuilder(key).append('\n').append(label).append('\n').append(this.group);
            for (String keyword : keywords) {
                if (keyword == null) throw new IllegalArgumentException("Command keywords cannot be null");
                search.append('\n').append(keyword);
            }
            searchText = search.toString().toLowerCase(Locale.ROOT);
            caption = this.group.isEmpty() ? label : this.group + " · " + label;
        }
        public static Command action(String key, String label, Runnable action) { return new Command(key, label, action); }
        public Command group(String value) { return new Command(key, label, value, keywords, disabled, action); }
        public Command keywords(String... values) {
            if (values == null) throw new IllegalArgumentException("Command keywords are required");
            return new Command(key, label, group, Arrays.asList(values.clone()), disabled, action);
        }
        public Command disabled(boolean value) { return value == disabled ? this : new Command(key, label, group, keywords, value, action); }
        public String getKey() { return key; }
        public String getLabel() { return label; }
        public String getGroup() { return group; }
        public List<String> getKeywords() { return keywords; }
        public boolean isDisabled() { return disabled; }
    }

    /** Cancel this event to prevent the action. Ordinary query ChangeEvents target the query editor. */
    public static final class ExecutionEvent extends ChangeListener.ChangeEvent {
        private final Command command;
        private ExecutionEvent(Command command) { this.command = command; }
        public Command getCommand() { return command; }
    }

    private final UiContext ui;
    private final QueryEditor queryField;
    private final UiButton clearButton;
    private final UiVirtualList<Command> results;
    private final UiLabel emptyLabel;
    private List<Command> commands = Collections.emptyList(), filtered = Collections.emptyList();
    // Stable catalog ordinals are indexed once per commands() replacement. A
    // filtered snapshot keeps only its ordered ordinals, avoiding another map
    // node and boxed integer for every matching command on every query.
    private Map<String, Integer> commandIndex = Collections.emptyMap();
    // Null ordinals represent the complete catalog in its original order.
    private int[] filteredOrdinals = new int[0], enabled = new int[0];
    private String[] filteredTokens = new String[0];
    private int selectedIndex = -1, visibleRows = 6;
    private String filteredQuery = "", placeholder, emptyText;
    private Consumer<Command> executed;
    private boolean disabled, updating, dispatching, runningAction, enterDown, revealPending, measureDirty = true;
    private boolean lastEffectiveVisible = true, retiringInput;
    private boolean restoreQuerySelection;
    private String restoreQuery, restoreSelectedKey;
    private Actor observedKeyboardFocus;
    private long fontGeneration = Long.MIN_VALUE, filterCount, filterCandidateCount, measurementCount, layoutCount;
    private float spacingScale = Float.NaN, prefHeight, headerHeight, actualGap;
    private String localizedPlaceholder, localizedEmpty, localizedClear;

    public UiCommandPalette(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly);
        queryField = new QueryEditor();
        clearButton = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.CLOSE).onClick(this::clearQuery);
        results = new UiVirtualList<Command>(ui, 40, CommandButton::new, (actor, command) -> ((CommandButton)actor).bind(command));
        emptyLabel = new UiLabel(ui, "", 13).wrap(true);
        addActor(queryField); addActor(clearButton); addActor(results); addActor(emptyLabel);
        results.setVisible(false); clearButton.setDisabled(true); syncMetrics();
        addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (disabled || !allVisible()) { event.cancel(); return true; }
                if (event.getTarget() == clearButton) return false;
                if (keycode == Input.Keys.ENTER) {
                    if (!enterDown) { enterDown = true; executeSelected(); }
                    event.stop(); return true;
                }
                if (queryField.getComposingStart() >= 0) return false;
                int direction = keycode == Input.Keys.DOWN ? 1 : keycode == Input.Keys.UP ? -1 : 0;
                if (direction != 0 || keycode == Input.Keys.HOME || keycode == Input.Keys.END) {
                    if (focusQuery()) {
                        if (direction != 0) moveSelection(direction);
                        else selectEndpoint(keycode == Input.Keys.END);
                    }
                    event.stop(); return true;
                }
                return false;
            }
            @Override public boolean keyUp(InputEvent event, int keycode) {
                if (keycode != Input.Keys.ENTER) return false;
                enterDown = false;
                if (event.getTarget() == clearButton) return false;
                event.stop(); return true;
            }
        });
        addCaptureListener(event -> {
            if (!(event instanceof InputEvent) && !(event instanceof FocusListener.FocusEvent)) return false;
            if (!disabled && allVisible()) return false;
            if (event instanceof FocusListener.FocusEvent && !((FocusListener.FocusEvent)event).isFocused()) return false;
            event.cancel(); return true;
        });
        addListener(new FocusListener() {
            @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                if (!focused && !inside(event.getRelatedActor())) enterDown = false;
            }
        });
    }

    /** Validates the whole snapshot before retiring any current rows; duplicate keys and nulls are rejected. */
    public UiCommandPalette commands(List<? extends Command> values) {
        requireMutable();
        if (values == null) throw new IllegalArgumentException("Commands are required");
        List<Command> snapshot = new ArrayList<Command>(values.size()); Map<String, Integer> indices = new HashMap<String, Integer>();
        for (Command command : values) {
            if (command == null || indices.put(command.key, snapshot.size()) != null) throw new IllegalArgumentException("Commands require unique non-null stable keys");
            snapshot.add(command);
        }
        replaceFilter(Collections.unmodifiableList(snapshot), indices, queryField.getText()); return this;
    }
    public List<Command> getCommands() { return commands; }
    /** Immutable matching snapshot, including disabled matches in original data order. */
    public List<Command> getFilteredCommands() { syncFilter(); return filtered; }
    public UiCommandPalette query(String value) { requireMutable(); queryField.setText(value); return this; }
    public String getQuery() { return queryField.getText(); }
    public UiTextField getQueryField() { return queryField; }
    /** The list owns its rows and item snapshot. Use it for scrolling and diagnostics, not items()/refresh(). */
    public UiVirtualList<Command> getResults() { syncFilter(); return results; }
    public UiButton getClearButton() { return clearButton; }
    public UiLabel getEmptyLabel() { return emptyLabel; }
    public UiCommandPalette placeholder(String value) {
        requireMutable(); placeholder = value == null ? "" : value; syncMetrics(); return this;
    }
    public UiCommandPalette emptyText(String value) {
        requireMutable(); emptyText = value == null ? "" : value; syncMetrics(); return this;
    }
    public UiCommandPalette visibleRows(int count) {
        requireMutable(); if (count < 1 || count > 50) throw new IllegalArgumentException("Visible rows must be between 1 and 50");
        if (visibleRows != count) { visibleRows = count; changed(); } return this;
    }
    public int getVisibleRows() { return visibleRows; }
    public UiCommandPalette onExecute(Consumer<Command> listener) { executed = listener; return this; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean value) {
        requireMutable(); if (disabled == value) return;
        disabled = value; enterDown = false; queryField.setDisabled(value); clearButton.setDisabled(value || getQuery().isEmpty());
        syncButtons(); ui.requestRendering();
    }
    public String getSelectedKey() { syncFilter(); syncFocusedSelection(); return selectedIndex < 0 ? null : filtered.get(selectedIndex).key; }
    public Command getSelectedCommand() { syncFilter(); syncFocusedSelection(); return selectedIndex < 0 ? null : filtered.get(selectedIndex); }
    /** Selects an enabled match; null clears selection. Unknown, filtered-out and disabled keys return false. */
    public boolean select(String key) {
        requireMutable(); syncFilter();
        int index = indexOfKey(key);
        if (key != null && (index < 0 || filtered.get(index).disabled)) return false;
        return selectIndex(index);
    }
    public boolean executeSelected() { Command command = getSelectedCommand(); return command != null && execute(command.key); }
    /** Executes only an enabled current match; cancellation and an IME composition return false. */
    public boolean execute(String key) {
        requireMutable();
        if (runningAction) throw new IllegalStateException("Do not recursively execute a command from its action");
        syncFilter(); int index = indexOfKey(key);
        if (disabled || !allVisible() || queryField.getComposingStart() >= 0 || index < 0) return false;
        Command command = filtered.get(index); if (command.disabled) return false;
        boolean accepted;
        dispatching = true;
        try { accepted = !fire(new ExecutionEvent(command)); }
        finally { dispatching = false; }
        if (!accepted) return false;
        runningAction = true;
        try { command.action.run(); }
        finally { runningAction = false; }
        if (executed != null) executed.accept(command);
        return true;
    }
    public boolean focusQuery() {
        if (disabled || !allVisible()) return false;
        Stage stage = getStage(); return stage == null || stage.setKeyboardFocus(queryField);
    }
    public boolean clearQuery() {
        requireMutable(); if (disabled || !allVisible() || getQuery().isEmpty() || queryField.getComposingStart() >= 0) return false;
        queryField.setText(""); boolean cleared = getQuery().isEmpty(); if (cleared) focusQuery(); return cleared;
    }
    public long getFilterCount() { return filterCount; }
    /** Cumulative candidate visits of successful filters, including the initial data snapshot. */
    public long getFilterCandidateCount() { return filterCandidateCount; }
    public long getMeasurementCount() { return measurementCount; }
    public long getLayoutCount() { return layoutCount; }

    private void requireMutable() {
        if (updating || dispatching) throw new IllegalStateException("Do not mutate a command palette while filtering or dispatching its cancellable event");
    }
    private boolean inside(Actor actor) { return actor != null && (actor == this || actor.isDescendantOf(this)); }
    private boolean allVisible() {
        for (Actor actor = this; actor != null; actor = actor.getParent()) if (!actor.isVisible()) return false; return true;
    }
    private void syncFilter() {
        String query = queryField.getText();
        if (!updating && !dispatching && !query.equals(filteredQuery)) {
            boolean restore = restoreQuerySelection && query.equals(restoreQuery);
            String key = restoreSelectedKey;
            replaceFilter(commands, commandIndex, query);
            if (restore) {
                int index = indexOfKey(key);
                if (key == null || index >= 0 && !filtered.get(index).disabled) selectIndex(index);
            }
            restoreQuerySelection = false;
        }
    }
    private void syncFocusedSelection() {
        if (updating || dispatching) return;
        Stage stage = getStage(); Actor focus = stage == null ? null : stage.getKeyboardFocus();
        if (focus == observedKeyboardFocus) return;
        observedKeyboardFocus = focus;
        // A focused=true event is only a proposal. Stage commits its owner after
        // every listener accepts, so synchronize from Stage rather than that event.
        if (focus instanceof UiCommandPalette.CommandButton && focus.isDescendantOf(results)) {
            Command command = ((CommandButton)focus).command;
            int index = command == null ? -1 : indexOfKey(command.key);
            if (index >= 0 && !command.disabled && !disabled) selectIndex(index);
        }
    }
    private int indexOfKey(String key) { return indexOfKey(commandIndex, filteredOrdinals, key); }
    private static int indexOfKey(Map<String, Integer> indices, int[] ordinals, String key) {
        Integer ordinal = key == null ? null : indices.get(key);
        if (ordinal == null) return -1;
        if (ordinals == null) return ordinal;
        int index = Arrays.binarySearch(ordinals, ordinal);
        return index < 0 ? -1 : index;
    }
    private void replaceFilter(List<Command> source, Map<String, Integer> sourceIndex, String query) {
        requireMutable();
        String previousKey = selectedIndex < 0 ? null : filtered.get(selectedIndex).key;
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        // Immutable metadata makes a refinement a subset of the preceding result.
        // Backspace, unrelated tokens and data replacement still start from all commands.
        boolean refinement = source == commands && refines(filteredTokens, tokens);
        boolean equivalent = refinement && refines(tokens, filteredTokens);
        List<Command> candidates = refinement ? filtered : source;
        List<Command> snapshot;
        int[] nextEnabled, nextOrdinals;
        int visited;
        if (equivalent) {
            // Case, whitespace, token order and redundant substrings can change
            // the editor text without changing the conjunction of constraints.
            snapshot = filtered; nextEnabled = enabled; nextOrdinals = filteredOrdinals; visited = 0;
        } else {
            // Keep the immutable candidate snapshot when every candidate matches.
            // Many first queries (for example "item") still match the whole
            // catalog. Only create a new list after the first exclusion, copying
            // the previously matched prefix once.
            List<Command> matches = null;
            int enabledCount = 0;
            for (int i = 0; i < candidates.size(); i++) {
                Command command = candidates.get(i);
                boolean match = true;
                for (String token : tokens) if (!command.searchText.contains(token)) { match = false; break; }
                if (match) {
                    if (!command.disabled) enabledCount++;
                    if (matches != null) matches.add(command);
                } else if (matches == null) {
                    matches = i == 0 ? new ArrayList<Command>() : new ArrayList<Command>(i);
                    for (int prefix = 0; prefix < i; prefix++) matches.add(candidates.get(prefix));
                }
            }
            snapshot = matches == null ? candidates : Collections.unmodifiableList(matches);
            if (snapshot == filtered && source == commands) {
                nextEnabled = enabled; nextOrdinals = filteredOrdinals;
            } else {
                nextEnabled = new int[enabledCount];
                nextOrdinals = snapshot.size() == source.size() ? null : new int[snapshot.size()];
                int enabledPosition = 0;
                for (int i = 0; i < snapshot.size(); i++) {
                    Command command = snapshot.get(i);
                    // Both full scans and refinements preserve catalog order, so
                    // these ordinals remain strictly increasing for binary search.
                    if (nextOrdinals != null) nextOrdinals[i] = sourceIndex.get(command.key);
                    if (!command.disabled) nextEnabled[enabledPosition++] = i;
                }
            }
            visited = candidates.size();
        }
        int previousIndex = indexOfKey(sourceIndex, nextOrdinals, previousKey);
        int nextSelected = previousIndex >= 0 && !snapshot.get(previousIndex).disabled ? previousIndex : nextEnabled.length == 0 ? -1 : nextEnabled[0];
        updating = true;
        try {
            // UiVirtualList performs focus-loss preflight before replacing its data.
            // No palette model state is committed until that operation succeeds.
            results.itemsSnapshot(snapshot);
            commands = source; commandIndex = sourceIndex; filtered = snapshot; filteredOrdinals = nextOrdinals; enabled = nextEnabled;
            selectedIndex = nextSelected; filteredQuery = query; filteredTokens = tokens; filterCount++; filterCandidateCount += visited; revealPending = selectedIndex >= 0;
            results.setVisible(!filtered.isEmpty()); emptyLabel.setVisible(filtered.isEmpty());
            clearButton.setDisabled(disabled || query.isEmpty()); results.getScrollPane().setScrollY(0); results.getScrollPane().updateVisualScroll();
            changed();
        } finally { updating = false; }
    }
    private static boolean refines(String[] previous, String[] next) {
        for (String old : previous) {
            boolean covered = false;
            for (String token : next) if (token.contains(old)) { covered = true; break; }
            if (!covered) return false;
        }
        return true;
    }
    private boolean selectIndex(int index) {
        if (selectedIndex == index) return false;
        selectedIndex = index; revealPending = index >= 0; syncButtons(); revealSelection(); ui.requestRendering(); return true;
    }
    private void moveSelection(int direction) {
        syncFilter(); if (enabled.length == 0) return;
        int rank = selectedIndex < 0 ? direction > 0 ? -1 : enabled.length : Math.max(-1, Arrays.binarySearch(enabled, selectedIndex));
        selectIndex(enabled[Math.max(0, Math.min(enabled.length - 1, rank + direction))]);
    }
    private void selectEndpoint(boolean end) { syncFilter(); if (enabled.length > 0) selectIndex(enabled[end ? enabled.length - 1 : 0]); }
    private void revealSelection() {
        if (revealPending && selectedIndex >= 0 && results.getWidth() > 0 && results.getHeight() > 0) {
            results.scrollToIndex(selectedIndex); revealPending = false;
        }
    }
    private void syncButtons() {
        Actor content = results.getScrollPane().getActor(); if (!(content instanceof Group)) return;
        Group group = (Group)content;
        for (int i = 0; i < group.getChildren().size; i++) {
            Actor row = group.getChildren().get(i); if (!(row instanceof Group)) continue;
            Group wrapper = (Group)row;
            if (wrapper.getChildren().size > 0 && wrapper.getChildren().first() instanceof UiCommandPalette.CommandButton)
                ((CommandButton)wrapper.getChildren().first()).syncState();
        }
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void syncMetrics() {
        String nextPlaceholder = placeholder == null ? ui.tr("command.placeholder") : placeholder;
        if (!nextPlaceholder.equals(localizedPlaceholder)) {
            localizedPlaceholder = nextPlaceholder; queryField.placeholder(nextPlaceholder); queryField.accessibleName(nextPlaceholder);
        }
        String nextEmpty = emptyText == null ? ui.tr("command.empty") : emptyText;
        if (!nextEmpty.equals(localizedEmpty)) { localizedEmpty = nextEmpty; emptyLabel.setText(nextEmpty); }
        String nextClear = ui.tr("input.clear");
        if (!nextClear.equals(localizedClear)) { localizedClear = nextClear; clearButton.accessibleName(nextClear); }
        long generation = ui.fonts().generation(); float spacing = ui.metrics().getSpacingScale();
        if (generation != fontGeneration || spacing != spacingScale) {
            fontGeneration = generation; spacingScale = spacing; invalidateHierarchy();
        }
        boolean visible = allVisible();
        if (visible != lastEffectiveVisible) {
            lastEffectiveVisible = visible;
            if (!visible) retireInput();
        }
    }
    private void measure() {
        syncFilter(); syncMetrics(); if (!measureDirty) return;
        headerHeight = Math.max(queryField.getPrefHeight(), clearButton.getPrefHeight()); actualGap = ui.metrics().gap(8);
        prefHeight = headerHeight + actualGap + Math.max(1, Math.min(visibleRows, filtered.size())) * results.getEffectiveRowHeight();
        measureDirty = false; measurementCount++;
    }
    @Override public void invalidate() { super.invalidate(); measureDirty = true; }
    @Override public void validate() { if (updating) return; syncFilter(); syncMetrics(); super.validate(); syncFocusedSelection(); revealSelection(); }
    @Override public void act(float delta) { syncFilter(); syncMetrics(); super.act(delta); syncFocusedSelection(); }
    @Override public void draw(Batch batch, float parentAlpha) { validate(); super.draw(batch, parentAlpha); }
    @Override public float getPrefWidth() { return 440; }
    @Override public float getPrefHeight() { measure(); return prefHeight; }
    @Override public float getMinWidth() { return 0; }
    @Override public float getMinHeight() { return 0; }
    private void retireInput() {
        if (retiringInput || queryField == null) return;
        retiringInput = true;
        try {
            enterDown = false;
            boolean visible = queryField.isVisible();
            try { queryField.setVisible(false); }
            finally { if (visible) queryField.setVisible(true); }
            if (clearButton != null) {
                visible = clearButton.isVisible();
                try { clearButton.setVisible(false); }
                finally { if (visible) clearButton.setVisible(true); }
            }
            if (results != null) results.getScrollPane().cancel();
        } finally { retiringInput = false; }
    }
    @Override public void setVisible(boolean value) {
        if (!value) retireInput(); super.setVisible(value);
        if (ui != null) ui.requestRendering();
    }
    @Override protected void setStage(Stage stage) { if (getStage() != stage) { enterDown = false; observedKeyboardFocus = null; } super.setStage(stage); }
    @Override public void layout() {
        measure(); layoutCount++;
        float width = Math.max(0, getWidth()), height = Math.max(0, getHeight()), header = Math.min(headerHeight, height);
        float xGap = Math.min(actualGap, width / 4), button = Math.min(headerHeight, Math.max(0, width - xGap));
        float editor = Math.max(0, width - xGap - button), yGap = Math.min(actualGap, Math.max(0, height - header));
        queryField.setBounds(0, height - header, editor, header); clearButton.setBounds(editor + xGap, height - header, button, header);
        results.setBounds(0, 0, width, Math.max(0, height - header - yGap)); emptyLabel.setBounds(0, 0, width, Math.max(0, height - header - yGap));
        queryField.validate(); clearButton.validate(); results.validate(); emptyLabel.validate();
    }

    private final class QueryEditor extends UiTextField {
        private Consumer<String> observer;
        private QuerySnapshot pending;
        QueryEditor() {
            super(UiCommandPalette.this.ui);
            super.onSubmit(() -> { if (!enterDown) executeSelected(); });
            super.onChange(value -> {
                QuerySnapshot transaction = pending; pending = null;
                try { if (observer != null) observer.accept(value); }
                catch (RuntimeException | Error failure) {
                    if (transaction != null) {
                        restoreQuerySelection = true; restoreQuery = transaction.query; restoreSelectedKey = transaction.selectedKey;
                    }
                    throw failure;
                }
            });
        }
        @Override public UiTextField onChange(Consumer<String> listener) { observer = listener; return this; }
        @Override public void setText(String value) { requireMutable(); syncFilter(); super.setText(value); }
        @Override public void requestNativeInput() {
            if (!UiCommandPalette.this.disabled && !isDisabled() && !isReadOnly() && isVisible() && allVisible()) super.requestNativeInput();
        }
        @Override public boolean fire(Event event) {
            if (event instanceof ChangeListener.ChangeEvent) {
                requireMutable();
                boolean cancelled;
                dispatching = true;
                try { cancelled = super.fire(event); }
                finally { dispatching = false; }
                if (!cancelled) {
                    QuerySnapshot transaction = new QuerySnapshot(filteredQuery, selectedIndex < 0 ? null : filtered.get(selectedIndex).key);
                    replaceFilter(commands, commandIndex, getText()); pending = transaction;
                }
                return cancelled;
            }
            return super.fire(event);
        }
    }
    private static final class QuerySnapshot {
        final String query, selectedKey;
        QuerySnapshot(String query, String selectedKey) { this.query = query; this.selectedKey = selectedKey; }
    }
    private final class CommandButton extends UiButton {
        private Command command;
        CommandButton() {
            super(UiCommandPalette.this.ui, "", Variant.GHOST); leftAligned(true);
            onClick(() -> { if (command != null) execute(command.key); });
        }
        void bind(Command value) { command = value; setText(value.caption); syncState(); }
        void syncState() {
            setDisabled(UiCommandPalette.this.disabled || command == null || command.disabled);
            boolean current = command != null && selectedIndex >= 0 && command == filtered.get(selectedIndex);
            selected(current);
            variant(current ? Variant.SECONDARY : Variant.GHOST);
        }
        @Override public void act(float delta) { syncState(); super.act(delta); }
        @Override public void draw(Batch batch, float alpha) { syncState(); super.draw(batch, alpha); }
    }
}
