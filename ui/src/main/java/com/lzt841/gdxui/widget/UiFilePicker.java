package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Touch and mouse friendly file/directory chooser; file access is supplied by an adapter.
 * Directory searches and filters use a snapshot. Navigation, reopening, {@link #refresh()}
 * or F5 read the directory again. Applications can opt into asynchronous reads with
 * {@link #readExecutor(ReadExecutor)} when their file-system adapter is worker-safe.
 */
public final class UiFilePicker extends UiButton {
    public enum Mode { OPEN_FILE, SAVE_FILE, DIRECTORY }
    /** Arrangement used by the chooser's browser area. */
    public enum ViewMode { LIST, GRID }
    /**
     * Runs a complete CPU-only directory read. The application owns this executor
     * and must keep the adapter safe for its worker threads. Results are consumed
     * by the popup's next {@code act}; workers never mutate Scene2D actors.
     * A parallel executor can overlap an obsolete blocked read with its successor,
     * so the adapter must also support concurrent calls in that configuration.
     */
    public interface ReadExecutor { void execute(Runnable read); }
    private final UiFileSystemAdapter fileSystem;
    private ReadExecutor readExecutor;
    private Mode mode = Mode.OPEN_FILE;
    private String value = "";
    private String[] extensions = new String[0];
    private boolean showHiddenFiles;
    private Consumer<String> selection;
    private Popup popup;
    private ViewMode viewMode = ViewMode.LIST;
    private String searchQuery = "";
    private final LinkedHashSet<String> favoritePaths = new LinkedHashSet<String>();

    public UiFilePicker(UiContext ui) { this(ui, new com.lzt841.gdxui.GdxLocalFileSystemAdapter()); }

    public UiFilePicker(UiContext ui, UiFileSystemAdapter fileSystem) {
        super(ui, "", UiButton.Variant.SECONDARY);
        if (fileSystem == null) throw new IllegalArgumentException("A file system adapter is required");
        this.fileSystem = fileSystem;
        leftAligned(true).icon(UiIcon.FOLDER).trailingIcon(UiIcon.CHEVRON_DOWN);
        loadFavorites();
        setSize(240, UiTokens.HEIGHT_CONTROL);
        accessibleName(ui.tr("file.choose"));
    }

    public UiFilePicker mode(Mode mode) {
        Mode next = mode == null ? Mode.OPEN_FILE : mode;
        if (this.mode != next && popup != null) close();
        this.mode = next; return this;
    }
    public Mode getMode() { return mode; }
    public String getValue() { return value; }
    public UiFilePicker setValue(String path) { value = path == null ? "" : path; ui.requestRendering(); return this; }
    public UiFilePicker onSelect(Consumer<String> listener) { selection = listener; return this; }
    /**
     * Opts into background directory, roots and breadcrumb reads. A null executor
     * preserves synchronous adapter calls. Changing executors closes an open popup.
     * Closing or navigating discards pending results; it does not interrupt an
     * adapter call already executing. Call on the UI thread.
     * Executor rejection is presented as an unavailable directory and can be retried
     * with {@link #refresh()}. Use a bounded queue and avoid executors that run rejected
     * tasks on the caller's UI thread.
     */
    public UiFilePicker readExecutor(ReadExecutor executor) {
        if (readExecutor != executor) { close(); readExecutor = executor; }
        return this;
    }
    /** Whether the open popup is waiting for its current directory read. */
    public boolean isLoading() { return isOpen() && popup.loading; }
    /** Limits listed files to the supplied extensions; directories remain navigable. An empty list means all files. */
    public UiFilePicker extensions(String... values) {
        if (values == null || values.length == 0) extensions = new String[0];
        else {
            List<String> clean = new ArrayList<String>();
            for (String value : values) {
                if (value == null) continue;
                String extension = value.trim().toLowerCase(Locale.ROOT);
                while (extension.startsWith(".")) extension = extension.substring(1);
                if (!extension.isEmpty() && !clean.contains(extension)) clean.add(extension);
            }
            extensions = clean.toArray(new String[clean.size()]);
        }
        if (popup != null) popup.refilter();
        return this;
    }
    public UiFilePicker showHiddenFiles(boolean show) {
        showHiddenFiles = show;
        if (popup != null) popup.refilter();
        return this;
    }
    /** Selects the browser arrangement. The setting is retained between popup openings. */
    public UiFilePicker viewMode(ViewMode mode) {
        ViewMode next = mode == null ? ViewMode.LIST : mode;
        if (viewMode != next) { viewMode = next; if (popup != null) popup.resetScroll(); ui.requestRendering(); }
        return this;
    }
    public ViewMode getViewMode() { return viewMode; }
    public UiFilePicker gridView(boolean enabled) { return viewMode(enabled ? ViewMode.GRID : ViewMode.LIST); }
    public UiFilePicker listView() { return viewMode(ViewMode.LIST); }
    /** Changes the case-insensitive name/path filter used by the chooser. */
    public UiFilePicker search(String query) {
        String next = query == null ? "" : query.trim();
        if (searchQuery.equals(next)) return this;
        searchQuery = next;
        if (popup != null) popup.refilter();
        return this;
    }
    public String getSearchQuery() { return searchQuery; }
    /** Re-enumerates the open browser. Searching and changing filters otherwise reuse its current directory snapshot. */
    public UiFilePicker refresh() {
        if (popup != null) {
            if (popup.pendingRead != null) popup.startRead(popup.pendingRead.kind, popup.pendingRead.path);
            else if (popup.failedReadKind != null) popup.startRead(popup.failedReadKind, popup.failedReadPath);
            else if (popup.locationsView) popup.showRoots(); else popup.reload();
        }
        return this;
    }
    /** Pins a directory in the Locations view. Paths are opaque to the picker. */
    public UiFilePicker favorite(String path) {
        if (path != null && !path.trim().isEmpty() && favoritePaths.add(path)) saveFavorites();
        if (popup != null && popup.locationsView) popup.filterRootSnapshot();
        ui.requestRendering();
        return this;
    }
    public UiFilePicker unfavorite(String path) {
        if (path != null && favoritePaths.remove(path)) saveFavorites();
        if (popup != null && popup.locationsView) popup.filterRootSnapshot();
        ui.requestRendering();
        return this;
    }
    public boolean isFavorite(String path) { return path != null && favoritePaths.contains(path); }
    public Set<String> favorites() { return Collections.unmodifiableSet(new LinkedHashSet<String>(favoritePaths)); }
    private void loadFavorites() {
        if (Gdx.app == null) return;
        try {
            String saved = Gdx.app.getPreferences("gdxui.filepicker").getString("favorites", "");
            if (!saved.isEmpty()) for (String path : saved.split("\n")) if (!path.isEmpty()) favoritePaths.add(path);
        } catch (RuntimeException ignored) { /* A backend may not expose persistent preferences. */ }
    }
    private void saveFavorites() {
        if (Gdx.app == null) return;
        try {
            StringBuilder saved = new StringBuilder();
            for (String path : favoritePaths) { if (saved.length() > 0) saved.append('\n'); saved.append(path); }
            Gdx.app.getPreferences("gdxui.filepicker").putString("favorites", saved.toString()).flush();
        } catch (RuntimeException ignored) { /* Keep in-memory pins if persistence is unavailable. */ }
    }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        if (isDisabled() || isOpen() || getStage() == null) return;
        popup = new Popup(getStage());
        getStage().addActor(popup);
        getStage().setKeyboardFocus(popup);
        getStage().setScrollFocus(popup);
        popup.startRead(ReadKind.INITIAL, null);
        ui.requestRendering();
    }
    public void close() {
        if (popup == null) return;
        Stage stage = popup.getStage();
        Actor previousScroll = popup.previousScroll;
        boolean restore = stage != null && stage.getKeyboardFocus() != null
            && (stage.getKeyboardFocus() == popup || stage.getKeyboardFocus().isDescendantOf(popup));
        popup.cancelRead(); popup.remove(); popup = null;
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
    @Override public float getPrefWidth() { return 240; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL; }

    @Override public void draw(Batch batch, float parentAlpha) {
        String label = value.isEmpty() ? ui.tr(mode == Mode.DIRECTORY ? "file.chooseFolder" : "file.choose") : value;
        setText(label);
        accessibleName(ui.tr(mode == Mode.DIRECTORY ? "file.chooseFolder" : "file.choose"));
        selected(isOpen());
        super.draw(batch, parentAlpha);
    }

    private void select(String path) {
        if (path == null) return;
        value = path;
        if (selection != null) selection.accept(path);
        close();
        ui.requestRendering();
    }

    private final class Popup extends WidgetGroup implements UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        private static final float ROW = 44;
        private static final float GRID_CELL_WIDTH = 132;
        private static final float GRID_TARGET_HEIGHT = 68;
        private final Actor previousScroll;
        private final List<UiFileSystemAdapter.Entry> entries = new ArrayList<UiFileSystemAdapter.Entry>();
        private final List<SnapshotEntry> directorySnapshot = new ArrayList<SnapshotEntry>();
        private final List<UiFileSystemAdapter.Entry> rootSnapshot = new ArrayList<UiFileSystemAdapter.Entry>();
        private boolean snapshotAvailable;
        private boolean loading;
        private ReadRequest pendingRead;
        private ReadKind failedReadKind;
        private String failedReadPath;
        private final UiTextField fileName;
        private final UiTextField searchField;
        private final UiBreadcrumb breadcrumb;
        private final UiButton locationsButton, gridButton, listButton;
        private final UiButton upButton, cancelButton, confirmButton;
        private final List<String> breadcrumbPaths = new ArrayList<String>();
        private final PickerPopupLayout viewport = new PickerPopupLayout();
        private String directory;
        private String error;
        private int first, selected = -1;
        private float panelX, panelY, panelWidth, panelHeight, footerExtraHeight;
        private String lastTapPath;
        private long lastTapAt;
        private int activePointer = -1, pressedRow = -1, hoveredRow = -1;
        private float pressY, previousY, dragRemainder, openProgress;
        private float scrollbarStartY, scrollbarStartFirst;
        private boolean draggingList, draggingScrollbar, locationsView, fileNameFocused, tabBackwards;

        Popup(Stage stage) {
            previousScroll = stage.getScrollFocus();
            fileName = mode == Mode.SAVE_FILE ? new UiTextField(ui, ui.tr("file.filename")) : null;
            if (fileName != null) {
                fileName.setName("file-picker-filename");
                addActor(fileName);
                if (value.length() > 0) {
                    String normalizedPath = value.replace('\\', '/');
                    fileName.setText(normalizedPath.substring(normalizedPath.lastIndexOf('/') + 1));
                }
                fileName.onChange(text -> fileName.error(false));
                fileName.onSubmit(new Runnable() { @Override public void run() { confirm(); } });
            }
            searchField = new UiTextField(ui, ui.tr("file.search"));
            searchField.setName("file-picker-search");
            searchField.setText(searchQuery);
            searchField.icon(UiIcon.SEARCH).onChange(text -> {
                searchQuery = text == null ? "" : text.trim();
                refilter();
            });
            addActor(searchField);
            breadcrumb = new UiBreadcrumb(ui, ui.tr("file.currentFolder"));
            breadcrumb.setName("file-picker-breadcrumb");
            breadcrumb.onNavigateIndex(index -> {
                if (index >= 0 && index < breadcrumbPaths.size()) {
                    directory = breadcrumbPaths.get(index);
                    reload();
                }
            });
            addActor(breadcrumb);
            locationsButton = new UiButton(ui, "").icon(UiIcon.FOLDER).onClick(this::showRoots);
            locationsButton.setName("file-picker-locations");
            gridButton = new UiButton(ui, "").icon(UiIcon.GRID).onClick(() -> viewMode(ViewMode.GRID));
            gridButton.setName("file-picker-grid");
            listButton = new UiButton(ui, "").icon(UiIcon.LAYOUT).onClick(() -> viewMode(ViewMode.LIST));
            listButton.setName("file-picker-list");
            upButton = new UiButton(ui, "").localize("file.up").onClick(this::navigateParent);
            upButton.setName("file-picker-up");
            cancelButton = new UiButton(ui, "").localize("action.cancel").onClick(UiFilePicker.this::close);
            cancelButton.setName("file-picker-cancel");
            confirmButton = new UiButton(ui, "", UiButton.Variant.PRIMARY)
                .localize(mode == Mode.DIRECTORY ? "file.chooseAction" : mode == Mode.SAVE_FILE ? "file.saveAction" : "file.openAction")
                .onClick(this::confirm);
            confirmButton.setName("file-picker-confirm");
            addActor(locationsButton); addActor(gridButton); addActor(listButton);
            addActor(upButton); addActor(cancelButton); addActor(confirmButton);
            position(stage);
            setTransform(false);
            getColor().a = ui.isReducedMotion() ? 1 : 0;
            addListener(new InputListener() {
                @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                    int row = viewport.containsView(x, y) && x >= panelX + 12 && x < panelX + panelWidth - 12 ? rowAt(x, y) : -1;
                    if (row != hoveredRow) { hoveredRow = row; ui.requestRendering(); }
                    return false;
                }
                @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                    if (pointer == -1 && hoveredRow != -1) { hoveredRow = -1; ui.requestRendering(); }
                }
                @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                    if ((fileName != null && (event.getTarget() == fileName || event.getTarget().isDescendantOf(fileName)))
                        || event.getTarget() == searchField || event.getTarget().isDescendantOf(searchField)
                        || event.getTarget() == breadcrumb || event.getTarget().isDescendantOf(breadcrumb)
                        || PickerPopupSupport.isButtonTarget(event.getTarget())) return false;
                    if (viewport.navigate(x, y)) { hoveredRow = -1; positionContent(); ui.requestRendering(); return true; }
                    if (!viewport.containsPanel(x, y)) {
                        close(); event.stop(); return true;
                    }
                    if (!viewport.containsView(x, y)) return true;
                    activePointer = pointer;
                    getStage().setKeyboardFocus(Popup.this);
                    if (entries.size() > visibleRows() && x >= panelX + panelWidth - 20
                        && y <= listTop() && y >= listBottom()) {
                        draggingScrollbar = true; scrollbarStartY = y;
                        scrollbarStartFirst = viewMode == ViewMode.GRID ? first / gridColumns() : first;
                        return true;
                    }
                    pressedRow = x >= panelX + 12 && x < panelX + panelWidth - 12 ? rowAt(x, y) : -1;
                    pressY = previousY = y; dragRemainder = 0; draggingList = false;
                    return true;
                }
                @Override public void touchDragged(InputEvent event, float x, float y, int pointer) {
                    if (pointer != activePointer) return;
                    if (draggingScrollbar) {
                        float viewportSpan = listTop() - listBottom();
                        float unit = viewMode == ViewMode.GRID ? gridCellHeight() : listRowHeight();
                        int totalUnits = viewMode == ViewMode.GRID ? Math.max(1, (entries.size() + gridColumns() - 1) / gridColumns()) : entries.size();
                        int visibleUnits = viewMode == ViewMode.GRID ? gridRows() : visibleRows();
                        float travel = Math.max(1, viewportSpan - Math.max(24, viewportSpan * visibleUnits / totalUnits));
                        float delta = (scrollbarStartY - y) * Math.max(1, totalUnits - visibleUnits) / travel;
                        int nextUnit = MathUtils.clamp(Math.round(scrollbarStartFirst + delta), 0, Math.max(0, totalUnits - visibleUnits));
                        first = viewMode == ViewMode.GRID ? nextUnit * gridColumns() : nextUnit;
                        hoveredRow = -1; ui.requestRendering(); return;
                    }
                    if (pressedRow < 0) return;
                    if (Math.abs(y - pressY) > 8) { draggingList = true; lastTapPath = null; }
                    if (draggingList) {
                        dragRemainder += y - previousY;
                        float unit = viewMode == ViewMode.GRID ? gridCellHeight() : listRowHeight();
                        int rows = (int)(dragRemainder / unit);
                        if (rows != 0) { scroll(rows); dragRemainder -= rows * unit; }
                    }
                    previousY = y;
                }
                @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                    if (pointer != activePointer) return;
                    activePointer = -1;
                    if (draggingScrollbar) { draggingScrollbar = false; return; }
                    if (!event.isTouchFocusCancel() && viewport.containsView(x, y) && !draggingList && pressedRow >= 0 && rowAt(x, y) == pressedRow
                        && x >= panelX + 12 && x < panelX + panelWidth - 12) {
                        UiFileSystemAdapter.Entry entry = entries.get(pressedRow);
                        if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY && isFavoriteButton(pressedRow, x, y)) {
                            toggleFavorite(entry.path);
                            event.stop(); ui.requestRendering();
                        } else selectRow(pressedRow, true, event);
                    }
                    pressedRow = -1; draggingList = false; draggingScrollbar = false;
                }
                @Override public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                    if (viewport.scrolling) {
                        viewport.scroll(amountX * 44, amountY * 44); hoveredRow = -1;
                        positionContent(); ui.requestRendering();
                    } else scroll((int)Math.signum(amountY));
                    return true;
                }
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.ESCAPE) { close(); return true; }
                    if (keycode == Input.Keys.F5) { refresh(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        PickerPopupSupport.focusNext(Popup.this, viewport, tabBackwards);
                        positionContent(); ui.requestRendering();
                        return true;
                    }
                    if ((fileName != null && (event.getTarget() == fileName || event.getTarget().isDescendantOf(fileName)))
                        || event.getTarget() == searchField || event.getTarget().isDescendantOf(searchField)
                        || event.getTarget() == breadcrumb || event.getTarget().isDescendantOf(breadcrumb)
                        || PickerPopupSupport.isButtonTarget(event.getTarget())) return false;
                    if (keycode == Input.Keys.BACKSPACE && (fileName == null || getStage().getKeyboardFocus() != fileName)) { navigateParent(); return true; }
                    if (keycode == Input.Keys.UP || keycode == Input.Keys.DOWN
                        || viewMode == ViewMode.GRID && (keycode == Input.Keys.LEFT || keycode == Input.Keys.RIGHT)) {
                        if (!entries.isEmpty()) {
                            selected = arrowSelection(selected, entries.size(), viewMode == ViewMode.GRID ? gridColumns() : 1, keycode);
                            reveal();
                        }
                        return true;
                    }
                    if (keycode == Input.Keys.HOME) {
                        if (!entries.isEmpty()) { selected = 0; reveal(); }
                        return true;
                    }
                    if (keycode == Input.Keys.END) {
                        if (!entries.isEmpty()) { selected = entries.size() - 1; reveal(); }
                        return true;
                    }
                    if (keycode == Input.Keys.F && selected >= 0 && selected < entries.size()
                        && entries.get(selected).kind == UiFileSystemAdapter.Kind.DIRECTORY) {
                        toggleFavorite(entries.get(selected).path); return true;
                    }
                    if (keycode == Input.Keys.PAGE_UP || keycode == Input.Keys.PAGE_DOWN) {
                        if (!entries.isEmpty()) {
                            int direction = keycode == Input.Keys.PAGE_UP ? -1 : 1;
                            int current = selected < 0 ? (direction < 0 ? entries.size() - 1 : 0) : selected;
                            selected = MathUtils.clamp(current + direction * Math.max(1, visibleRows() - 1), 0, entries.size() - 1);
                            reveal();
                        }
                        return true;
                    }
                    if (keycode == Input.Keys.ENTER && (fileName == null || getStage().getKeyboardFocus() != fileName)) {
                        if (selected >= 0 && selected < entries.size()) activateEntry(entries.get(selected)); else confirm();
                        return true;
                    }
                    return false;
                }
            });
        }

        @Override public boolean capturesTab(boolean shiftDown) { tabBackwards = shiftDown; return true; }
        @Override public Actor hit(float x, float y, boolean touchable) {
            return viewport.containsView(x, y) ? super.hit(x, y, touchable) : this;
        }
        private void position(Stage stage) {
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            panelWidth = Math.min(560, Math.max(300, stage.getWidth() - 32));
            float nextExtraHeight = PickerPopupSupport.footerExtraHeight(panelWidth, cancelButton, confirmButton, upButton);
            boolean footerChanged = footerExtraHeight != nextExtraHeight;
            footerExtraHeight = nextExtraHeight;
            panelHeight = Math.min(480, Math.max(300, stage.getHeight() - 32)) + footerExtraHeight;
            viewport.layout(stage.getWidth(), stage.getHeight(), panelWidth, panelHeight, 0, 0, 0, true);
            positionContent();
            if (footerChanged && PickerPopupSupport.revealFocusedControl(this, viewport)) positionContent();
        }
        private void updateLayout() {
            Stage stage = getStage();
            if (stage != null && (getWidth() != stage.getWidth() || getHeight() != stage.getHeight()
                || footerExtraHeight != PickerPopupSupport.footerExtraHeight(panelWidth, cancelButton, confirmButton, upButton))) {
                position(stage);
            } else positionContent();
        }
        private void positionContent() {
            panelX = viewport.contentX(); panelY = viewport.contentY();
            // Keep the search field between the location button and the view
            // switcher. A fixed 80px minimum overlaps those controls in a
            // constrained popup viewport.
            float searchWidth = Math.max(40, panelWidth - 188);
            searchField.setBounds(panelX + 68, panelY + panelHeight - 110, searchWidth, 44);
            locationsButton.setBounds(panelX + 16, panelY + panelHeight - 110, 44, 44);
            gridButton.setBounds(panelX + panelWidth - 112, panelY + panelHeight - 110, 44, 44);
            listButton.setBounds(panelX + panelWidth - 60, panelY + panelHeight - 110, 44, 44);
            breadcrumb.setBounds(panelX + 16, panelY + panelHeight - 65, Math.max(72, panelWidth - 132), 22);
            if (fileName != null) fileName.setBounds(panelX + 16, panelY + 72 + footerExtraHeight, panelWidth - 32, 44);
            locationsButton.accessibleName(ui.tr("file.locations"));
            gridButton.accessibleName(ui.tr("file.gridView"));
            listButton.accessibleName(ui.tr("file.listView"));
            locationsButton.selected(locationsView);
            gridButton.selected(viewMode == ViewMode.GRID);
            listButton.selected(viewMode == ViewMode.LIST);
            boolean upDisabled = locationsView || loading;
            if (upButton.isDisabled() != upDisabled) {
                if (upDisabled && upButton.isFocused() && getStage() != null) getStage().setKeyboardFocus(this);
                upButton.setDisabled(upDisabled);
            }
            confirmButton.setDisabled(loading || !snapshotAvailable);
            upButton.localize("file.up");
            cancelButton.localize("action.cancel");
            confirmButton.localize(mode == Mode.DIRECTORY ? "file.chooseAction" : mode == Mode.SAVE_FILE ? "file.saveAction" : "file.openAction");
            PickerPopupSupport.layoutFooter(panelX, panelY, panelWidth, cancelButton, confirmButton, upButton);
        }
        private void resetScroll() {
            first = 0;
            hoveredRow = -1;
            if (selected >= 0 && selected < entries.size()) reveal();
            ui.requestRendering();
        }
        private void reload() {
            startRead(ReadKind.DIRECTORY, directory);
        }
        private void cancelRead() {
            if (pendingRead != null) { pendingRead.cancelled = true; pendingRead.ready = null; pendingRead = null; }
            failedReadKind = null; failedReadPath = null;
            loading = false;
        }
        private void startRead(ReadKind kind, String path) {
            cancelRead();
            final ReadRequest request = new ReadRequest(kind, path, value, mode, showHiddenFiles);
            pendingRead = request;
            loading = true;
            locationsView = kind == ReadKind.ROOTS;
            snapshotAvailable = false;
            directorySnapshot.clear(); rootSnapshot.clear(); entries.clear(); breadcrumbPaths.clear();
            selected = -1; first = 0; hoveredRow = -1; pressedRow = -1; lastTapPath = null;
            draggingList = draggingScrollbar = false; activePointer = -1;
            error = ui.tr("state.loading");
            breadcrumb.setItems(error); breadcrumb.setDisabled(true);
            positionContent();
            Runnable read = new Runnable() {
                @Override public void run() {
                    if (request.cancelled) return;
                    ReadResult result;
                    try { result = readSnapshot(fileSystem, request); }
                    catch (RuntimeException failure) { result = ReadResult.unavailable(request); }
                    if (request.cancelled) return;
                    request.ready = result;
                    ui.requestRendering();
                }
            };
            if (readExecutor == null) {
                read.run();
                consumeRead();
            } else {
                try { readExecutor.execute(read); }
                catch (RuntimeException rejected) {
                    request.ready = ReadResult.unavailable(request);
                    consumeRead();
                }
            }
            ui.requestRendering();
        }
        private void consumeRead() {
            ReadRequest request = pendingRead;
            if (request == null || request.cancelled || request.ready == null) return;
            ReadResult ready = request.ready;
            pendingRead = null;
            loading = false;
            failedReadKind = ready.available ? null : request.kind;
            failedReadPath = ready.available ? null : request.path;
            directory = ready.directory;
            locationsView = ready.locations;
            snapshotAvailable = ready.available;
            directorySnapshot.addAll(ready.entries);
            rootSnapshot.addAll(ready.roots);
            applyBreadcrumb(ready.breadcrumbs);
            if (locationsView) filterRootSnapshot(); else filterDirectorySnapshot();
            if (ready.parentUnavailable) error = ui.tr("file.parentUnavailable");
            positionContent();
        }
        private void refilter() {
            if (loading) { ui.requestRendering(); return; }
            if (locationsView) filterRootSnapshot(); else filterDirectorySnapshot();
        }
        private void filterDirectorySnapshot() {
            if (loading) { ui.requestRendering(); return; }
            entries.clear();
            String needle = searchQuery.toLowerCase(Locale.ROOT);
            for (SnapshotEntry listed : directorySnapshot) {
                if (listed.visible(extensions, showHiddenFiles) && listed.matches(needle)) entries.add(listed.entry);
            }
            first = 0; selected = -1;
            hoveredRow = -1; lastTapPath = null;
            error = !snapshotAvailable ? ui.tr("file.unavailable")
                : entries.isEmpty() ? ui.tr(searchQuery.isEmpty() ? "file.empty" : "file.noFiles") : null;
            restoreSelectionFromValue();
            ui.requestRendering();
        }
        private void restoreSelectionFromValue() {
            if (value == null || value.isEmpty() || mode == Mode.DIRECTORY) return;
            for (int i = 0; i < entries.size(); i++) {
                if (value.equals(entries.get(i).path)) {
                    selected = i;
                    // Restoring a highlighted value must not replace a save-name
                    // draft typed while the directory was loading or filtering.
                    reveal(false);
                    return;
                }
            }
        }
        private void applyBreadcrumb(List<UiFileSystemAdapter.Entry> items) {
            breadcrumbPaths.clear();
            if (locationsView || directory == null || directory.isEmpty()) {
                breadcrumbPaths.add("");
                breadcrumb.setItems(ui.tr("file.availableLocations"));
                breadcrumb.setDisabled(true);
                return;
            }
            breadcrumb.setDisabled(false);
            List<String> labels = new ArrayList<String>();
            for (UiFileSystemAdapter.Entry item : items) {
                breadcrumbPaths.add(item.path);
                labels.add(item.name);
            }
            if (labels.isEmpty()) { breadcrumbPaths.add(directory); labels.add(ui.tr("file.currentFolder")); }
            breadcrumb.setItems(labels.toArray(new String[labels.size()]));
        }
        private boolean matchesSearch(UiFileSystemAdapter.Entry entry, String query) {
            if (query == null || query.trim().isEmpty()) return true;
            String needle = query.trim().toLowerCase(Locale.ROOT);
            return (entry.name != null && entry.name.toLowerCase(Locale.ROOT).contains(needle))
                || (entry.path != null && entry.path.toLowerCase(Locale.ROOT).contains(needle));
        }
        private void sortEntries() {
            java.util.Collections.sort(entries, new java.util.Comparator<UiFileSystemAdapter.Entry>() {
                @Override public int compare(UiFileSystemAdapter.Entry left, UiFileSystemAdapter.Entry right) {
                    return compareEntries(left, right);
                }
            });
        }
        private void showRoots() {
            startRead(ReadKind.ROOTS, "");
        }
        private void filterRootSnapshot() {
            if (loading) { ui.requestRendering(); return; }
            entries.clear();
            for (UiFileSystemAdapter.Entry root : rootSnapshot)
                if (isVisibleEntry(root, null, showHiddenFiles)) entries.add(root);
            sortEntries(); directory = "";
            // Favorites are kept ahead of platform roots and de-duplicated by path.
            if (!favoritePaths.isEmpty()) {
                List<UiFileSystemAdapter.Entry> pinned = new ArrayList<UiFileSystemAdapter.Entry>();
                for (String path : favoritePaths) {
                    if (path == null || path.length() == 0) continue;
                    boolean duplicate = false;
                    for (UiFileSystemAdapter.Entry entry : entries) if (path.equals(entry.path)) { duplicate = true; break; }
                    if (!duplicate) {
                        String normalized = path.replace('\\', '/');
                        int slash = normalized.lastIndexOf('/');
                        String name = slash >= 0 && slash + 1 < normalized.length() ? normalized.substring(slash + 1) : normalized;
                        pinned.add(new UiFileSystemAdapter.Entry(name, path, UiFileSystemAdapter.Kind.DIRECTORY));
                    }
                }
                entries.addAll(0, pinned);
            }
            if (!searchQuery.isEmpty()) {
                List<UiFileSystemAdapter.Entry> filtered = new ArrayList<UiFileSystemAdapter.Entry>();
                for (UiFileSystemAdapter.Entry entry : entries) if (matchesSearch(entry, searchQuery)) filtered.add(entry);
                entries.clear(); entries.addAll(filtered);
            }
            locationsView = true;
            selected = -1; first = 0;
            applyBreadcrumb(Collections.<UiFileSystemAdapter.Entry>emptyList());
            error = !snapshotAvailable ? ui.tr("file.unavailable")
                : entries.isEmpty() ? ui.tr(searchQuery.isEmpty() ? "file.noLocations" : "file.noFiles") : null;
            ui.requestRendering();
        }
        private void navigateParent() {
            if (!locationsView && !loading) startRead(ReadKind.PARENT, directory);
        }
        private int rowAt(float x, float y) {
            float listTop = listTop();
            float listBottom = listBottom();
            if (y > listTop || y < listBottom) return -1;
            if (viewMode == ViewMode.GRID) {
                int row = (int)((listTop - y) / gridCellHeight());
                int column = MathUtils.clamp((int)((x - panelX - 12) / Math.max(1, gridCellWidth())), 0, gridColumns() - 1);
                int index = first + row * gridColumns() + column;
                return index >= 0 && index < entries.size() && index < first + visibleRows() ? index : -1;
            }
            int row = (int)((listTop - y) / listRowHeight());
            int index = first + row;
            return index >= first && index < entries.size() && index < first + visibleRows() ? index : -1;
        }

        private int gridColumns() {
            return Math.max(1, (int)((panelWidth - 24) / GRID_CELL_WIDTH));
        }
        private int gridRows() {
            return Math.max(1, (int)((listTop() - listBottom()) / GRID_TARGET_HEIGHT));
        }
        private float gridCellHeight() { return Math.max(1, (listTop() - listBottom()) / gridRows()); }
        private int listRows() { return Math.max(1, (int)((listTop() - listBottom()) / ROW)); }
        private float listRowHeight() { return Math.max(1, (listTop() - listBottom()) / listRows()); }
        private float gridCellX(int column) { return panelX + 12 + column * ((panelWidth - 24) / gridColumns()); }
        private float gridCellWidth() { return (panelWidth - 24) / gridColumns(); }
        private float gridCellY(int row) { return listTop() - (row + 1) * gridCellHeight(); }
        private void viewMode(ViewMode next) {
            if (UiFilePicker.this.viewMode != next) { UiFilePicker.this.viewMode = next; resetScroll(); }
        }
        private void toggleFavorite(String path) {
            if (favoritePaths.contains(path)) unfavorite(path); else favorite(path);
        }
        private boolean isFavoriteButton(int index, float x, float y) {
            if (viewMode == ViewMode.GRID) {
                int relative = index - first;
                int column = relative % gridColumns(), row = relative / gridColumns();
                float centerX = gridCellX(column) + 3 + gridCellWidth() - 6 - 26;
                float centerY = gridCellY(row) + 3 + gridCellHeight() - 6 - 26;
                return x >= centerX - 22 && x <= centerX + 22
                    && y >= centerY - 22 && y <= centerY + 22;
            }
            float rowY = listTop() - (index - first + 1) * listRowHeight();
            float centerX = panelX + panelWidth - 38, centerY = rowY + listRowHeight() * .5f;
            return x >= centerX - 22 && x <= centerX + 22
                && y >= centerY - 22 && y <= centerY + 22;
        }
        private void selectRow(int index, boolean enterDirectory, InputEvent event) {
            if (index < 0 || index >= entries.size()) return;
            selected = index;
            UiFileSystemAdapter.Entry entry = entries.get(index);
            long now = TimeUtils.millis();
            boolean doubleTap = entry.path.equals(lastTapPath) && now - lastTapAt <= 450;
            lastTapPath = entry.path; lastTapAt = now;
            if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY) {
                // Directory navigation follows native file pickers: a single click/tap enters.
                directory = entry.path; reload(); lastTapPath = null;
            } else if (entry.kind == UiFileSystemAdapter.Kind.FILE) {
                if (mode == Mode.SAVE_FILE) { if (fileName != null) fileName.setText(entry.name); }
                else if (mode == Mode.OPEN_FILE && doubleTap) select(entry.path);
            }
            event.stop(); ui.requestRendering();
        }
        private void activateEntry(UiFileSystemAdapter.Entry entry) {
            if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY) { directory = entry.path; reload(); }
            else if (mode == Mode.OPEN_FILE && entry.kind == UiFileSystemAdapter.Kind.FILE) select(entry.path);
        }
        private void confirm() {
            if (loading || !snapshotAvailable) return;
            if (mode == Mode.DIRECTORY) {
                if (selected >= 0 && selected < entries.size()
                    && entries.get(selected).kind == UiFileSystemAdapter.Kind.DIRECTORY) select(entries.get(selected).path);
                else if (!locationsView) select(directory);
                else { error = ui.tr("file.chooseFolderFirst"); ui.requestRendering(); }
                return;
            }
            if (locationsView) {
                if (selected >= 0 && selected < entries.size()) activateEntry(entries.get(selected));
                return;
            }
            if (mode == Mode.SAVE_FILE && fileName != null) {
                String name = fileName.getText().trim();
                if (!isValidFileName(name)) {
                    fileName.error(true); getStage().setKeyboardFocus(fileName); ui.requestRendering(); return;
                }
                name = applyDefaultExtension(name, extensions);
                if (name == null) {
                    fileName.error(true); getStage().setKeyboardFocus(fileName); ui.requestRendering(); return;
                }
                fileName.setText(name);
                select(joinPath(directory, name));
                return;
            }
            if (selected >= 0 && selected < entries.size()) {
                UiFileSystemAdapter.Entry entry = entries.get(selected);
                if (entry.kind == UiFileSystemAdapter.Kind.FILE) select(entry.path);
                else { directory = entry.path; reload(); }
            }
        }
        private void scroll(int rows) {
            int step = viewMode == ViewMode.GRID ? Math.max(1, gridColumns()) : 1;
            int visible = visibleRows();
            first = MathUtils.clamp(first + rows * step, 0, maxFirst());
            hoveredRow = -1; ui.requestRendering();
        }
        private void reveal() {
            reveal(true);
        }
        private void reveal(boolean updateFileName) {
            if (selected < first) first = viewMode == ViewMode.GRID ? selected / gridColumns() * gridColumns() : selected;
            if (selected >= first + visibleRows()) {
                first = viewMode == ViewMode.GRID
                    ? Math.max(0, (selected / gridColumns() - gridRows() + 1) * gridColumns())
                    : selected - visibleRows() + 1;
            }
            if (updateFileName && mode == Mode.SAVE_FILE && fileName != null && selected >= 0 && selected < entries.size()
                && entries.get(selected).kind == UiFileSystemAdapter.Kind.FILE) fileName.setText(entries.get(selected).name);
            ui.requestRendering();
        }
        private int visibleRows() {
            return viewMode == ViewMode.GRID
                ? Math.max(1, gridRows() * gridColumns())
                : listRows();
        }
        private int maxFirst() {
            if (viewMode == ViewMode.GRID)
                return Math.max(0, ((entries.size() + gridColumns() - 1) / gridColumns() - gridRows()) * gridColumns());
            return Math.max(0, entries.size() - visibleRows());
        }
        private float listBottom() { return panelY + (fileName == null ? 68 : 140) + footerExtraHeight; }
        private float listTop() {
            // Keep drawing, pointer hit-testing and scrolling on the exact same
            // row grid. The old hit-test began 47px above the rendered list,
            // so users selected the row under the pointer only by accident.
            // Both arrangements begin immediately below the toolbar. The old
            // grid-only offset left a conspicuous empty strip above the tiles.
            return panelY + panelHeight - 116;
        }
        @Override public void act(float delta) {
            if (UiFilePicker.this.popup != this) { cancelRead(); remove(); return; }
            super.act(delta);
            if (openProgress < 1) {
                openProgress = UiMotion.approach(openProgress, 1, delta, UiMotion.QUICK, ui.isReducedMotion());
                getColor().a = openProgress * (2 - openProgress); ui.requestRendering();
            }
            if (getStage() == null || UiFilePicker.this.getStage() != getStage()
                || !UiFilePicker.this.ascendantsVisible() || UiFilePicker.this.isDisabled()) { close(); return; }
            Actor focus = getStage().getKeyboardFocus();
            if (focus != null && !focus.isDescendantOf(this) && focus != this
                && !ui.overlays().hasContextMenuFrom(this)) { close(); return; }
            consumeRead();
            updateLayout();
            if (fileName != null && focus == fileName && !fileNameFocused) {
                viewport.reveal(16, 72 + footerExtraHeight, panelWidth - 32, 44); positionContent(); ui.requestRendering();
            }
            fileNameFocused = focus == fileName;
        }
        @Override protected void setStage(Stage stage) {
            if (stage == null) cancelRead();
            super.setStage(stage);
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            updateLayout();
            float alpha = parentAlpha * getColor().a;
            ui.renderer().rect(batch, 0, 0, getWidth(), getHeight(), ui.theme().overlay, alpha * .78f);
            PickerPopupSupport.frame(ui, batch, viewport, alpha);
            batch.flush();
            if (!clipBegin(viewport.viewX, viewport.viewY, viewport.viewWidth, viewport.viewHeight)) return;
            try {
            ui.fonts().drawMedium(batch, ui.tr(mode == Mode.DIRECTORY ? "file.folderTitle" : mode == Mode.SAVE_FILE ? "file.saveTitle" : "file.openTitle"),
                panelX + 17, panelY + panelHeight - 29, 16, ui.theme().text, alpha);
            String countText = loading ? ui.tr("state.loading")
                : ui.tr(entries.size() == 1 ? "file.itemCount.one" : "file.itemCount", entries.size());
            // Caption widths position paint inside fixed popup bounds and do not change preferred geometry.
            ui.fonts().draw(batch, countText, panelX + panelWidth - 16 - ui.fonts().width(null, countText, 11),
                panelY + panelHeight - 52, 11, ui.theme().muted, alpha);
            if (fileName != null) {
                ui.fonts().draw(batch, ui.tr("file.filename"), panelX + 16, ui.fonts().centeredBaseline(panelY + 118 + footerExtraHeight, 20, 10), 10, ui.theme().muted, alpha);
            }
            float listTop = listTop();
            if (viewMode == ViewMode.GRID) drawGrid(batch, alpha, listTop);
            else drawList(batch, alpha, listTop);
            if (error != null) ui.fonts().draw(batch, error, panelX + (panelWidth - ui.fonts().width(null, error, 12)) * .5f,
                ui.fonts().centeredBaseline(listBottom(), Math.max(44, listTop() - listBottom()), 12), 12, ui.theme().muted, alpha);
            if (entries.size() > visibleRows()) {
                float trackTop = listTop(), trackBottom = listTop() - visibleRows() * listRowHeight();
                int totalUnits = viewMode == ViewMode.GRID ? Math.max(1, (entries.size() + gridColumns() - 1) / gridColumns()) : entries.size();
                int visibleUnits = viewMode == ViewMode.GRID ? gridRows() : visibleRows();
                trackBottom = listTop() - visibleUnits * (viewMode == ViewMode.GRID ? gridCellHeight() : listRowHeight());
                float thumbHeight = Math.max(24, (trackTop - trackBottom) * visibleUnits / totalUnits);
                int firstUnit = viewMode == ViewMode.GRID ? first / gridColumns() : first;
                float thumbY = trackTop - thumbHeight - (trackTop - trackBottom - thumbHeight) * firstUnit / Math.max(1, totalUnits - visibleUnits);
                ui.renderer().roundRect(batch, panelX + panelWidth - 8, thumbY, 3, thumbHeight, 1.5f, ui.theme().border, alpha);
            }
            ui.renderer().line(batch, panelX + 16, panelY + 64 + footerExtraHeight,
                panelX + panelWidth - 16, panelY + 64 + footerExtraHeight, 1, ui.theme().border, alpha);
            super.draw(batch, parentAlpha);
            } finally { batch.flush(); clipEnd(); }
        }
        private void drawList(Batch batch, float alpha, float listTop) {
            for (int row = 0; row < visibleRows() && first + row < entries.size(); row++) {
                int index = first + row;
                float rowHeight = listRowHeight();
                float rowY = listTop - (row + 1) * rowHeight;
                if (index == selected) ui.renderer().roundRect(batch, panelX + 12, rowY + 1, panelWidth - 24, rowHeight - 2, 5, ui.theme().accentSoft, alpha);
                else if (index == hoveredRow) ui.renderer().roundRect(batch, panelX + 12, rowY + 1, panelWidth - 24, rowHeight - 2, 5, ui.theme().surfaceAlt, alpha);
                UiFileSystemAdapter.Entry entry = entries.get(index);
                ui.renderer().icon(batch, entry.kind == UiFileSystemAdapter.Kind.DIRECTORY ? UiIcon.FOLDER : UiIcon.FILE,
                    panelX + 22, rowY + (rowHeight - 16) * .5f, 16, entry.kind == UiFileSystemAdapter.Kind.DIRECTORY ? ui.theme().accent : ui.theme().muted, alpha);
                ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, entry.name, 12, panelWidth - 104),
                    panelX + 48, ui.fonts().centeredBaseline(rowY, rowHeight, 12), 12, ui.theme().text, alpha);
                if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY || favoritePaths.contains(entry.path)) {
                    ui.renderer().icon(batch, UiIcon.CHEVRON_RIGHT, panelX + panelWidth - 70,
                        rowY + (rowHeight - 14) * .5f, 14, ui.theme().muted, alpha);
                    drawFavorite(batch, entry.path, panelX + panelWidth - 38, rowY + rowHeight * .5f, alpha);
                }
            }
        }
        private void drawGrid(Batch batch, float alpha, float listTop) {
            int columns = gridColumns();
            int rows = gridRows();
            float width = gridCellWidth();
            for (int row = 0; row < rows; row++) for (int column = 0; column < columns; column++) {
                int index = first + row * columns + column;
                if (index >= entries.size()) return;
                float x = gridCellX(column) + 3, y = listTop - (row + 1) * gridCellHeight() + 3;
                float w = width - 6, h = gridCellHeight() - 6;
                UiFileSystemAdapter.Entry entry = entries.get(index);
                if (index == selected) ui.renderer().roundRect(batch, x, y, w, h, 7, ui.theme().accentSoft, alpha);
                else if (index == hoveredRow) ui.renderer().roundRect(batch, x, y, w, h, 7, ui.theme().surfaceAlt, alpha);
                ui.renderer().icon(batch, entry.kind == UiFileSystemAdapter.Kind.DIRECTORY ? UiIcon.FOLDER : UiIcon.FILE,
                    x + 12, y + h - 29, 18, entry.kind == UiFileSystemAdapter.Kind.DIRECTORY ? ui.theme().accent : ui.theme().muted, alpha);
                ui.fonts().draw(batch, WidgetSupport.ellipsis(ui, entry.name, 11, w - 42),
                    x + 38, ui.fonts().centeredBaseline(y + h - 38, 28, 11), 11, ui.theme().text, alpha);
                ui.fonts().draw(batch, entry.kind == UiFileSystemAdapter.Kind.DIRECTORY ? ui.tr("file.folder") : ui.tr("file.file"),
                    x + 12, y + 14, 10, ui.theme().muted, alpha);
                if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY || favoritePaths.contains(entry.path)) {
                    drawFavorite(batch, entry.path, x + w - 26, y + h - 26, alpha);
                    ui.renderer().icon(batch, UiIcon.CHEVRON_RIGHT, x + w - 22, y + 10, 12, ui.theme().muted, alpha);
                }
            }
        }
        private void drawFavorite(Batch batch, String path, float x, float y, float alpha) {
            boolean pinned = favoritePaths.contains(path);
            ui.renderer().icon(batch, pinned ? UiIcon.STAR_FILLED : UiIcon.STAR,
                x - 10, y - 10, 20, pinned ? ui.theme().accent : ui.theme().muted, alpha);
        }
    }

    private enum ReadKind { INITIAL, DIRECTORY, ROOTS, PARENT }

    private static final class ReadRequest {
        final ReadKind kind;
        final String path, value;
        final Mode mode;
        final boolean showHidden;
        volatile boolean cancelled;
        volatile ReadResult ready;
        ReadRequest(ReadKind kind, String path, String value, Mode mode, boolean showHidden) {
            this.kind = kind; this.path = path; this.value = value; this.mode = mode; this.showHidden = showHidden;
        }
    }

    /** Prepared off-thread, then published through ReadRequest.ready without further mutation. */
    private static final class ReadResult {
        final String directory;
        final boolean locations, available, parentUnavailable;
        final List<SnapshotEntry> entries;
        final List<UiFileSystemAdapter.Entry> roots, breadcrumbs;
        ReadResult(String directory, boolean locations, boolean available, boolean parentUnavailable,
            List<SnapshotEntry> entries, List<UiFileSystemAdapter.Entry> roots, List<UiFileSystemAdapter.Entry> breadcrumbs) {
            this.directory = directory == null ? "" : directory;
            this.locations = locations; this.available = available; this.parentUnavailable = parentUnavailable;
            this.entries = entries; this.roots = roots; this.breadcrumbs = breadcrumbs;
        }
        static ReadResult unavailable(ReadRequest request) {
            return new ReadResult(request.path, request.kind == ReadKind.ROOTS, false, false, Collections.<SnapshotEntry>emptyList(),
                Collections.<UiFileSystemAdapter.Entry>emptyList(), Collections.<UiFileSystemAdapter.Entry>emptyList());
        }
    }

    /** Adapter calls, case folding, sorting and breadcrumb traversal all stay on the chosen executor. */
    private static ReadResult readSnapshot(UiFileSystemAdapter fileSystem, ReadRequest request) {
        List<UiFileSystemAdapter.Entry> roots = new ArrayList<UiFileSystemAdapter.Entry>();
        boolean rootsAvailable = true;
        if (request.cancelled) return null;
        try {
            List<UiFileSystemAdapter.Entry> listedRoots = fileSystem.roots();
            if (listedRoots != null) for (UiFileSystemAdapter.Entry root : listedRoots) {
                if (request.cancelled) return null;
                if (root != null) roots.add(root);
            }
        } catch (RuntimeException ignored) {
            roots.clear(); rootsAvailable = false;
            // Roots are optional for an explicit directory, but not for the Locations view.
        }
        boolean locations = request.kind == ReadKind.ROOTS;
        String directory = request.path;
        if (request.cancelled) return null;
        if (request.kind == ReadKind.INITIAL) {
            if (!request.value.isEmpty()) {
                try { directory = request.mode == Mode.DIRECTORY ? request.value : fileSystem.parent(request.value); }
                catch (RuntimeException ignored) { directory = null; }
            }
            if (directory == null) {
                if (!rootsAvailable) return ReadResult.unavailable(request);
                directory = "";
                for (UiFileSystemAdapter.Entry root : roots) {
                    if (isVisibleEntry(root, null, request.showHidden)) { directory = root.path; break; }
                }
            }
        } else if (request.kind == ReadKind.PARENT) {
            try {
                String parent = fileSystem.parent(directory);
                if (parent == null || parent.equals(directory)) { directory = ""; locations = true; }
                else directory = parent;
            } catch (RuntimeException failure) {
                return new ReadResult(directory, false, false, true, Collections.<SnapshotEntry>emptyList(), roots,
                    Collections.<UiFileSystemAdapter.Entry>emptyList());
            }
        }
        if (request.cancelled) return null;
        if (locations) return new ReadResult("", true, rootsAvailable, false, Collections.<SnapshotEntry>emptyList(), roots,
            Collections.<UiFileSystemAdapter.Entry>emptyList());
        List<SnapshotEntry> entries = new ArrayList<SnapshotEntry>();
        boolean available;
        try {
            List<UiFileSystemAdapter.Entry> listed = fileSystem.list(directory);
            if (listed != null) for (UiFileSystemAdapter.Entry entry : listed) {
                if (request.cancelled) return null;
                if (entry != null) entries.add(new SnapshotEntry(entry));
            }
            Collections.sort(entries, (left, right) -> compareEntries(left.entry, right.entry));
            available = true;
        } catch (RuntimeException failure) { entries.clear(); available = false; }
        List<String> reversedPaths = new ArrayList<String>();
        String current = directory;
        for (int depth = 0; current != null && !current.isEmpty() && depth < 64; depth++) {
            if (request.cancelled) return null;
            if (reversedPaths.contains(current)) break;
            reversedPaths.add(current);
            String parent;
            try { parent = fileSystem.parent(current); }
            catch (RuntimeException ignored) { parent = null; }
            if (parent == null || parent.equals(current)) break;
            current = parent;
        }
        Collections.reverse(reversedPaths);
        List<UiFileSystemAdapter.Entry> breadcrumbs = new ArrayList<UiFileSystemAdapter.Entry>();
        for (String path : reversedPaths) {
            if (request.cancelled) return null;
            String label = null;
            for (UiFileSystemAdapter.Entry root : roots) if (path.equals(root.path)) { label = root.name; break; }
            if (label == null) {
                String normalized = path.replace('\\', '/');
                while (normalized.endsWith("/") && normalized.length() > 1) normalized = normalized.substring(0, normalized.length() - 1);
                int slash = normalized.lastIndexOf('/');
                label = slash >= 0 ? normalized.substring(slash + 1) : normalized;
                if (label.isEmpty()) label = "/";
            }
            breadcrumbs.add(new UiFileSystemAdapter.Entry(label, path, UiFileSystemAdapter.Kind.DIRECTORY));
        }
        return new ReadResult(directory, false, available, false, entries, roots, breadcrumbs);
    }

    private static int compareEntries(UiFileSystemAdapter.Entry left, UiFileSystemAdapter.Entry right) {
        if (left.kind != right.kind) return left.kind == UiFileSystemAdapter.Kind.DIRECTORY ? -1 : 1;
        return left.name.compareToIgnoreCase(right.name);
    }

    private static final class SnapshotEntry {
        final UiFileSystemAdapter.Entry entry;
        final String name, path, extension;
        final boolean hidden;
        SnapshotEntry(UiFileSystemAdapter.Entry entry) {
            this.entry = entry;
            name = entry.name.toLowerCase(Locale.ROOT); path = entry.path.toLowerCase(Locale.ROOT);
            hidden = entry.name.startsWith(".") && !entry.name.equals(".");
            int dot = entry.name.lastIndexOf('.');
            extension = dot > 0 && dot < entry.name.length() - 1 ? entry.name.substring(dot + 1).toLowerCase(Locale.ROOT) : null;
        }
        boolean visible(String[] extensions, boolean showHidden) {
            if (hidden && !showHidden) return false;
            if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY || extensions.length == 0) return true;
            if (extension != null) for (String allowed : extensions) if (extension.equals(allowed)) return true;
            return false;
        }
        boolean matches(String needle) { return needle.isEmpty() || name.contains(needle) || path.contains(needle); }
    }
    /** The keyboard follows the displayed row/column geometry, including incomplete final rows. */
    static int arrowSelection(int current, int itemCount, int columns, int keycode) {
        if (itemCount <= 0) return -1;
        int direction = keycode == Input.Keys.UP || keycode == Input.Keys.LEFT ? -1 : 1;
        if (current < 0) return direction < 0 ? itemCount - 1 : 0;
        int step = keycode == Input.Keys.UP || keycode == Input.Keys.DOWN ? Math.max(1, columns) : 1;
        return MathUtils.clamp(current + direction * step, 0, itemCount - 1);
    }
    static boolean isValidFileName(String name) {
        if (name == null || name.trim().isEmpty() || name.equals(".") || name.equals("..")) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '/' || c == '\\' || c < 32) return false;
        }
        return true;
    }
    static boolean isVisibleEntry(UiFileSystemAdapter.Entry entry, String[] extensions, boolean showHiddenFiles) {
        if (entry == null || entry.name == null || entry.path == null) return false;
        if (!showHiddenFiles && entry.name.startsWith(".") && !entry.name.equals(".")) return false;
        if (entry.kind == UiFileSystemAdapter.Kind.DIRECTORY || extensions == null || extensions.length == 0) return true;
        int dot = entry.name.lastIndexOf('.');
        if (dot <= 0 || dot == entry.name.length() - 1) return false;
        String suffix = entry.name.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (String extension : extensions) if (extension != null && suffix.equals(extension.toLowerCase(Locale.ROOT))) return true;
        return false;
    }
    static String applyDefaultExtension(String name, String[] extensions) {
        if (!isValidFileName(name)) return null;
        if (extensions == null || extensions.length == 0) return name;
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            String suffix = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            for (String extension : extensions) if (extension != null && suffix.equals(extension.toLowerCase(Locale.ROOT))) return name;
            return null;
        }
        if (extensions.length == 1 && extensions[0] != null && !extensions[0].isEmpty()) return name + "." + extensions[0];
        return name;
    }
    static String joinPath(String directory, String name) {
        if (!isValidFileName(name)) throw new IllegalArgumentException("A single file name is required");
        String parent = directory == null ? "" : directory;
        String separator = parent.isEmpty() || parent.endsWith("/") || parent.endsWith("\\") ? "" : "/";
        return parent + separator + name;
    }
}
