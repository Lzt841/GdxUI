package com.lzt841.gdxui.markdown;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiCursorTarget;
import com.lzt841.gdxui.UiGestureTarget;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiPanel;
import com.lzt841.gdxui.widget.UiScrollPane;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Theme-aware, cached Markdown document view with touch/mouse scrolling.
 * Supports CommonMark-style blocks and a practical set of GFM additions.
 * Images resolve from libGDX internal assets by default; remote URLs require an app resolver.
 */
public final class MarkdownView extends WidgetGroup implements Disposable {
    public interface LinkListener { void open(String target); }
    public interface ImageResolver { TextureRegion resolve(String source); }
    /** Supply an application worker executor on threaded platforms, or a deferred task queue on GWT. */
    public interface ParseExecutor { void execute(Runnable task); }
    public interface SelectionListener { void changed(MarkdownView view); }
    /** AUTO uses the application backend; hybrid-device applications may override it per view. */
    public enum InteractionMode { AUTO, MOUSE, TOUCH }

    private final UiContext ui;
    private final MarkdownContent content;
    private final UiScrollPane scrollPane;
    private String markdown = "";
    private String displayedMarkdown = "";
    private final MarkdownLoadQueue loadQueue = new MarkdownLoadQueue();
    private RuntimeException lastParseFailure;
    private long lastParseNanos;
    private boolean disposed;
    private LinkListener linkListener;
    private ImageResolver imageResolver;
    private final MarkdownSelectionModel selection = new MarkdownSelectionModel();
    private MarkdownSelectionText selectionText;
    private final MarkdownSelectionInput selectionInput;
    private boolean selectable = true;
    private InteractionMode interactionMode = InteractionMode.AUTO;
    private SelectionListener selectionListener;
    private long selectionRevision;
    private UiOverlays.ContextMenu selectionMenu;
    private UiPanel selectionToolbar;
    private String toolbarLocale;

    public MarkdownView(UiContext ui) { this(ui, ""); }

    public MarkdownView(UiContext ui, String markdown) {
        if (ui == null) throw new IllegalArgumentException("ui cannot be null");
        this.ui = ui;
        this.markdown = markdown == null ? "" : markdown;
        content = new MarkdownContent();
        selectionInput = new MarkdownSelectionInput(this, ui, content);
        scrollPane = new UiScrollPane(ui, content);
        scrollPane.setScrollingDisabled(true, false);
        scrollPane.setFadeScrollBars(true);
        addActor(scrollPane);
        content.addListener(selectionInput);
        setSize(480, 320);
        applyDocument(MarkdownDocument.parse(this.markdown, MarkdownParser.getDefaultBackend()));
    }

    public String getMarkdown() { return markdown; }
    public MarkdownView setMarkdown(String markdown) {
        String next = markdown == null ? "" : markdown;
        requireActive();
        if (this.markdown.equals(next) && displayedMarkdown.equals(next) && !isLoading()) return this;
        // Parse before replacing the current source: a failed custom parser keeps the old document intact.
        MarkdownDocument document = MarkdownDocument.parse(next, MarkdownParser.getDefaultBackend());
        loadQueue.cancel();
        this.markdown = next;
        applyDocument(document);
        return this;
    }
    /**
     * Parses without touching the render thread. Results are applied in act(); stale jobs are discarded.
     * Until a successful result arrives, the previous document remains scrollable and clickable.
     * The supplied parser backend must support the executor's threading model.
     */
    public MarkdownView setMarkdownAsync(String markdown, ParseExecutor executor) {
        requireActive();
        if (executor == null) throw new IllegalArgumentException("executor cannot be null");
        String next = markdown == null ? "" : markdown;
        if (this.markdown.equals(next) && (isLoading() || displayedMarkdown.equals(next))) return this;
        this.markdown = next;
        lastParseFailure = null;
        loadQueue.submit(next, MarkdownParser.getDefaultBackend(), executor::execute, ui::requestRendering);
        ui.requestRendering();
        return this;
    }
    public boolean isLoading() { return loadQueue.isLoading(); }
    public String getDisplayedMarkdown() { return displayedMarkdown; }
    public RuntimeException getLastParseFailure() { return lastParseFailure; }
    public long getLastParseNanos() { return lastParseNanos; }

    private void requireActive() { if (disposed) throw new IllegalStateException("Markdown view has been disposed"); }
    private void applyDocument(MarkdownDocument document) {
        cancelSelectionGesture();
        selectionText = MarkdownSelectionText.create(document.blocks);
        selection.setText(selectionText.text);
        displayedMarkdown = document.source;
        lastParseNanos = document.parseNanos;
        lastParseFailure = null;
        content.setDocument(document);
        selectionChanged();
        invalidateHierarchy();
        ui.requestRendering();
    }
    @Override public void act(float delta) {
        MarkdownLoadQueue.Result result = loadQueue.poll();
        if (result != null) {
            if (result.error != null) lastParseFailure = result.error;
            else applyDocument(result.document);
        }
        super.act(delta);
        selectionInput.update(delta);
        positionSelectionToolbar();
    }
    public MarkdownView selectable(boolean enabled) {
        if (selectable != enabled) { selectable = enabled; cancelSelectionGesture(); clearSelection(); }
        return this;
    }
    public boolean isSelectable() { return selectable; }
    public MarkdownView interactionMode(InteractionMode mode) {
        interactionMode = mode == null ? InteractionMode.AUTO : mode;
        cancelSelectionGesture(); ui.requestRendering(); return this;
    }
    public InteractionMode getInteractionMode() { return interactionMode; }
    public String getPlainText() { return selection.text(); }
    public String getSelectedText() { return selection.selectedText(); }
    public int getSelectionStart() { return selection.start(); }
    public int getSelectionEnd() { return selection.end(); }
    public int getSelectionAnchor() { return selection.anchor(); }
    public int getSelectionCaret() { return selection.caret(); }
    public MarkdownView select(int anchor, int caret) {
        requireActive(); if (selectable) { selection.select(anchor, caret); selectionChanged(); } return this;
    }
    public MarkdownView selectAll() { return select(0, selection.text().length()); }
    public MarkdownView clearSelection() {
        selection.collapse(selection.caret()); hideSelectionToolbar(); selectionChanged(); return this;
    }
    public MarkdownView onSelectionChanged(SelectionListener listener) { selectionListener = listener; return this; }
    /** Copies rendered plain text, preserving logical newlines, list markers and table tabs. */
    public boolean copySelection() {
        if (!selection.hasSelection() || Gdx.app == null) return false;
        Gdx.app.getClipboard().setContents(selection.selectedText()); return true;
    }
    /** View-local coordinates, including the current visual scroll position. */
    public int hitText(float x, float y) {
        validate(); Vector2 p = localToDescendantCoordinates(content, new Vector2(x, y));
        return content.indexAt(p.x, p.y);
    }
    /** View-local caret geometry; it may lie outside the viewport when its text is scrolled away. */
    public Rectangle getTextCaretBounds(int offset) {
        validate(); Rectangle caret = content.caretBounds(offset);
        Vector2 p = content.localToActorCoordinates(this, new Vector2(caret.x, caret.y));
        return new Rectangle(p.x, p.y, caret.width, caret.height);
    }
    /** Visible view-local touch-handle circle, or an empty rectangle when the endpoint is offscreen. */
    public Rectangle getSelectionHandleBounds(boolean start) {
        if (!showTouchHandles()) return new Rectangle();
        Rectangle caret = getTextCaretBounds(start ? selection.start() : selection.end());
        float cx = caret.x, cy = caret.y - 7;
        if (cx < 8 || cx > getWidth() - 8 || cy < 7 || cy > getHeight() - 7) return new Rectangle();
        return new Rectangle(cx - 6, cy - 6, 12, 12);
    }
    public MarkdownView onLink(LinkListener listener) { linkListener = listener; return this; }
    public MarkdownView imageResolver(ImageResolver resolver) {
        imageResolver = resolver;
        content.invalidateLayout();
        invalidateHierarchy();
        ui.requestRendering();
        return this;
    }
    /** Call on the rendering thread when a deferred resolver becomes ready or an image file changes. */
    public MarkdownView refreshImages() {
        requireActive();
        content.reloadImages = true;
        content.invalidateLayout();
        invalidateHierarchy(); ui.requestRendering(); return this;
    }
    public UiScrollPane getScrollPane() { return scrollPane; }
    public void setScrollingEnabled(boolean enabled) { scrollPane.setScrollingDisabled(true, !enabled); }
    public boolean isScrollingEnabled() { return !scrollPane.isScrollingDisabledY(); }

    /** Diagnostics for profiling real documents without timing framebuffer capture or font uploads. */
    public long getLayoutCount() { return content.layoutCount; }
    public long getLastLayoutNanos() { return content.lastLayoutNanos; }
    public int getLastDrawTextRuns() { return content.lastDrawTextRuns; }
    public int getParsedBlockCount() { return content.parsed.size(); }
    public int getLastLaidOutBlockCount() { return content.lastLaidOutBlockCount; }
    public int getLastReusedBlockCount() { return content.lastReusedBlockCount; }
    public int getLastDrawListItems() { return content.lastDrawListItems; }
    public int getLastDrawTableRows() { return content.lastDrawTableRows; }

    @Override public void layout() {
        scrollPane.setBounds(0, 0, getWidth(), getHeight());
        scrollPane.validate();
        positionSelectionToolbar();
    }
    @Override public float getPrefWidth() { return 480; }
    @Override public float getPrefHeight() { return 320; }

    @Override public void dispose() {
        if (disposed) return;
        cancelSelectionGesture();
        disposed = true; loadQueue.dispose(); content.dispose();
    }

    MarkdownSelectionModel selectionModel() { return selection; }
    boolean touchInteraction() {
        return interactionMode == InteractionMode.TOUCH || interactionMode == InteractionMode.AUTO
            && Gdx.app != null && (Gdx.app.getType() == Application.ApplicationType.Android
            || Gdx.app.getType() == Application.ApplicationType.iOS);
    }
    void selectionChanged() {
        if (!selection.hasSelection()) hideSelectionToolbar();
        if (selectionRevision != selection.revision()) {
            selectionRevision = selection.revision();
            ui.requestRendering();
            if (selectionListener != null) selectionListener.changed(this);
        }
    }
    private void cancelSelectionGesture() {
        selectionInput.cancel();
        hideSelectionToolbar();
        if (selectionMenu != null) { selectionMenu.close(); selectionMenu = null; }
    }
    String linkAtStage(float stageX, float stageY) {
        Vector2 p = content.stageToLocalCoordinates(new Vector2(stageX, stageY));
        return content.linkAt(p.x, p.y);
    }
    void openLink(String target) { if (target != null && linkListener != null) linkListener.open(target); }
    void showSelectionMenu(float stageX, float stageY, boolean keyboard) {
        if (content.getStage() == null || !selectable) return;
        hideSelectionToolbar();
        if (selectionMenu != null) selectionMenu.close();
        content.getStage().setKeyboardFocus(content);
        List<UiOverlays.MenuItem> items = new ArrayList<UiOverlays.MenuItem>();
        items.add(UiOverlays.MenuItem.action(ui.tr("input.copy"), this::copySelection)
            .shortcut("Ctrl+C").disabled(!selection.hasSelection()));
        items.add(UiOverlays.MenuItem.action(ui.tr("input.selectAll"), this::selectAll).shortcut("Ctrl+A"));
        final String target = linkAtStage(stageX, stageY);
        if (target != null) {
            items.add(UiOverlays.MenuItem.separator());
            items.add(UiOverlays.MenuItem.action(ui.tr("markdown.openLink"), () -> openLink(target)));
            items.add(UiOverlays.MenuItem.action(ui.tr("markdown.copyLink"), () -> {
                if (Gdx.app != null) Gdx.app.getClipboard().setContents(target);
            }));
        }
        selectionMenu = ui.overlays().contextMenu(stageX, stageY, keyboard,
            items.toArray(new UiOverlays.MenuItem[items.size()]));
    }
    boolean touchHandlesVisible() { return showTouchHandles(); }
    private boolean showTouchHandles() {
        if (!selectable || !touchInteraction() || !selection.hasSelection() || !selectionInput.touchHandlesVisible()) return false;
        if (content.getStage() == null) return false;
        Actor focus = content.getStage().getKeyboardFocus();
        return focus == content || selectionToolbar != null && focus != null && focus.isDescendantOf(selectionToolbar)
            || ui.overlays().hasContextMenuFrom(content);
    }
    void hideSelectionToolbar() {
        if (selectionToolbar != null) { selectionToolbar.remove(); selectionToolbar = null; }
    }
    void showSelectionToolbar() {
        if (!selectable || !selection.hasSelection() || content.getStage() == null) return;
        hideSelectionToolbar();
        toolbarLocale = ui.localization().getLocale().toLanguageTag();
        selectionToolbar = new UiPanel(ui).pad(4).radius(8);
        selectionToolbar.setName("markdown-selection-toolbar");
        UiButton copy = new UiButton(ui, ui.tr("input.copy"), UiButton.Variant.GHOST);
        copy.setName("markdown-selection-copy");
        copy.onClick(() -> { copySelection(); hideSelectionToolbar(); if (content.getStage() != null) content.getStage().setKeyboardFocus(content); });
        UiButton all = new UiButton(ui, ui.tr("input.selectAll"), UiButton.Variant.GHOST);
        all.setName("markdown-selection-all");
        all.onClick(() -> { selectAll(); if (content.getStage() != null) content.getStage().setKeyboardFocus(content); positionSelectionToolbar(); });
        selectionToolbar.add(copy).minWidth(0).growX().height(Math.max(40, copy.getPrefHeight()));
        selectionToolbar.add(all).minWidth(0).growX().height(Math.max(40, all.getPrefHeight()));
        addActor(selectionToolbar);
        positionSelectionToolbar();
        ui.requestRendering();
    }
    private void positionSelectionToolbar() {
        if (selectionToolbar == null) return;
        if (!toolbarLocale.equals(ui.localization().getLocale().toLanguageTag())) { showSelectionToolbar(); return; }
        float width = Math.min(Math.max(0, getWidth() - 16), selectionToolbar.getPrefWidth());
        float height = selectionToolbar.getPrefHeight();
        Rectangle caret = content.caretBounds(selection.caret());
        Vector2 p = content.localToActorCoordinates(this, new Vector2(caret.x, caret.y));
        float x = Math.max(8, Math.min(getWidth() - width - 8, p.x - width * .5f));
        float y = p.y + caret.height + 10;
        if (y + height > getHeight() - 8) y = p.y - height - 24;
        y = Math.max(8, Math.min(getHeight() - height - 8, y));
        selectionToolbar.setBounds(x, y, width, height);
        selectionToolbar.setVisible(p.y + caret.height >= 0 && p.y <= getHeight());
        selectionToolbar.validate();
    }

    private final class MarkdownContent extends Widget implements UiGestureTarget, UiCursorTarget {
        private static final float BODY_SIZE = 14f;
        private static final float CODE_SIZE = 12f;
        private static final float HORIZONTAL_PADDING = 16f;
        private final ObjectMap<String, Texture> imageCache = new ObjectMap<String, Texture>();
        private final List<MarkdownParser.Block> parsed = new ArrayList<MarkdownParser.Block>();
        private final List<PlacedBlock> placed = new ArrayList<PlacedBlock>();
        private List<String> blockKeys = java.util.Collections.emptyList();
        private Map<String, PlacedBlock> layoutCache = new HashMap<String, PlacedBlock>();
        private final List<SelectionLine> selectionLines = new ArrayList<SelectionLine>();
        private final List<SelectionLine> spatialLines = new ArrayList<SelectionLine>();
        private float maximumLineHeight;
        private int drawTextBase;
        private final ObjectMap<Integer, ObjectMap<String, Float>> advanceCache = new ObjectMap<Integer, ObjectMap<String, Float>>();
        private final Matrix4 savedTransform = new Matrix4();
        private final Matrix4 italicTransform = new Matrix4();
        private boolean dirty = true;
        private boolean reuseLayout;
        private boolean reloadImages;
        private long fontGeneration = -1;
        private float fontScale = -1;
        private float measuredWidth = -1;
        private float contentHeight = 1;
        private long layoutCount, lastLayoutNanos;
        private int lastDrawTextRuns, lastLaidOutBlockCount, lastReusedBlockCount, lastDrawListItems, lastDrawTableRows;

        private MarkdownContent() { setTouchable(Touchable.enabled); }

        private void setDocument(MarkdownDocument document) {
            parsed.clear();
            parsed.addAll(document.blocks);
            blockKeys = document.keys;
            dirty = true;
            invalidateHierarchy();
        }

        private void invalidateLayout() { dirty = true; reuseLayout = false; invalidateHierarchy(); }

        @Override public void setWidth(float width) {
            if (Math.abs(getWidth() - width) >= .25f) dirty = true;
            super.setWidth(width);
        }

        @Override public float getPrefWidth() { return 480; }

        @Override public float getPrefHeight() {
            ensureLayout(getWidth() > 0 ? getWidth() : 480);
            return contentHeight;
        }

        @Override public void layout() { ensureLayout(getWidth() > 0 ? getWidth() : 480); }

        private void ensureLayout(float width) {
            long currentFontGeneration = ui.fonts().generation();
            float currentScale = ui.fonts().getScaleMultiplier();
            if (currentScale != fontScale) {
                fontScale = currentScale;
                dirty = true; reuseLayout = false;
            }
            // Keep a stable layout while a batch is being rasterized, then reflow
            // once with final metrics instead of wrapping the document every frame.
            if (currentFontGeneration != fontGeneration && ui.fonts().pendingGlyphCount() == 0
                && ui.fonts().pendingPageCount() == 0) {
                fontGeneration = currentFontGeneration;
                dirty = true; reuseLayout = false;
                invalidateHierarchy();
            }
            if (!dirty && Math.abs(width - measuredWidth) < .25f) return;
            long started = System.nanoTime();
            dirty = false;
            if (Math.abs(width - measuredWidth) >= .25f) reuseLayout = false;
            measuredWidth = Math.max(1, width);
            placed.clear();
            if (reloadImages) {
                for (Texture texture : imageCache.values()) texture.dispose();
                imageCache.clear(); reloadImages = false;
            }
            advanceCache.clear();
            Map<String, PlacedBlock> previous = reuseLayout ? layoutCache : java.util.Collections.emptyMap();
            Map<String, PlacedBlock> next = new HashMap<String, PlacedBlock>();
            lastLaidOutBlockCount = lastReusedBlockCount = 0;
            float top = 12;
            float innerWidth = Math.max(32, measuredWidth - HORIZONTAL_PADDING * 2);
            for (int index = 0; index < parsed.size(); index++) {
                MarkdownParser.Block block = parsed.get(index);
                String key = blockKeys.get(index);
                PlacedBlock cached = previous.get(key);
                // Blocks containing images may resolve to different sizes even with identical text.
                if (cached != null && !hasImages(block)) lastReusedBlockCount++;
                else { cached = layoutBlock(block, innerWidth, selectionText.blocks.get(index)); lastLaidOutBlockCount++; }
                if (!hasImages(block)) next.put(key, cached);
                float before = block.kind == MarkdownParser.Kind.RULE ? 5 :
                    block.kind == MarkdownParser.Kind.HEADING ? 9 : block.kind == MarkdownParser.Kind.QUOTE ? 2 : 0;
                top += before;
                placed.add(cached.at(top, selectionText.blocks.get(index).start));
                top += cached.height + blockGap(block.kind);
            }
            top += 14;
            contentHeight = Math.max(1, top);
            setHeight(contentHeight);
            indexSelectionLines();
            // The layout owns merged lines rather than all temporary tokens.
            // Release measurement keys after a reflow, retaining no document
            // sized cache during ordinary scrolling.
            advanceCache.clear();
            layoutCache = next;
            reuseLayout = true;
            releaseUnusedImages();
            layoutCount++;
            lastLayoutNanos = System.nanoTime() - started;
        }

        private float scaled(float value) { return value * fontScale; }
        private float lineHeight(float size) { return scaled(size) * 1.52f; }
        private float linesHeight(List<VisualLine> lines, float size) {
            if (lines.isEmpty()) return lineHeight(size);
            VisualLine last = lines.get(lines.size() - 1);
            return last.top + Math.max(lineHeight(size), last.height);
        }
        private float blockGap(MarkdownParser.Kind kind) {
            switch (kind) {
                case RULE: return 13;
                case TABLE: return 15;
                case CODE: return 12;
                case LIST: case QUOTE: return 10;
                case HEADING: return 7;
                default: return 8;
            }
        }
        private PlacedBlock layoutBlock(MarkdownParser.Block block, float width, MarkdownSelectionText.BlockText text) {
            if (block.kind == MarkdownParser.Kind.RULE) return new PlacedBlock(block, 0, 8, 0, null, null);
            if (block.kind == MarkdownParser.Kind.TABLE) return layoutTable(block, 0, width, text);
            if (block.kind == MarkdownParser.Kind.LIST) {
                List<ListItemLayout> items = new ArrayList<ListItemLayout>();
                float current = 0;
                for (int itemIndex = 0; itemIndex < block.items.size(); itemIndex++) {
                    MarkdownParser.ListItem item = block.items.get(itemIndex);
                    float indent = Math.min(scaled(72), item.indent * scaled(5.5f));
                    float markerSpace = scaled(item.task ? 23 : 21);
                    List<VisualLine> lines = wrap(item.spans == null ? MarkdownParser.inline(item.text) : item.spans,
                        BODY_SIZE, Math.max(24, width - indent - markerSpace), false,
                        text.flowStarts[itemIndex] - text.start);
                    float height = linesHeight(lines, BODY_SIZE);
                    items.add(new ListItemLayout(item, current, height, indent, markerSpace, lines));
                    current += height + 4;
                }
                return new PlacedBlock(block, 0, Math.max(0, current - 4), 0, null, items);
            }
            boolean code = block.kind == MarkdownParser.Kind.CODE;
            float size = code ? CODE_SIZE : fontSize(block);
            float padding = code || block.kind == MarkdownParser.Kind.QUOTE ? 12 : 0;
            List<MarkdownParser.Span> spans = code ? java.util.Collections.singletonList(
                new MarkdownParser.Span(MarkdownParser.InlineKind.TEXT, block.text, null)) :
                block.spans == null ? MarkdownParser.inline(block.text) : block.spans;
            List<VisualLine> lines = wrap(spans, size, Math.max(24, width - padding * 2), code, 0);
            return new PlacedBlock(block, 0, linesHeight(lines, size) + padding * 2, padding, lines, null);
        }

        private PlacedBlock layoutTable(MarkdownParser.Block block, float top, float width, MarkdownSelectionText.BlockText text) {
            int columns = 1;
            for (List<String> row : block.rows) columns = Math.max(columns, row.size());
            float columnWidth = width / columns;
            List<TableRowLayout> rows = new ArrayList<TableRowLayout>();
            float current = top;
            for (int r = 0; r < block.rows.size(); r++) {
                List<String> cells = block.rows.get(r);
                List<List<VisualLine>> cellLines = new ArrayList<List<VisualLine>>(columns);
                float rowContentHeight = lineHeight(BODY_SIZE);
                for (int c = 0; c < columns; c++) {
                    String value = c < cells.size() ? cells.get(c) : "";
                    List<MarkdownParser.Span> spans = block.cellSpans != null && r < block.cellSpans.size()
                        && c < block.cellSpans.get(r).size() ? block.cellSpans.get(r).get(c) : MarkdownParser.inline(value);
                    if (r == 0) {
                        List<MarkdownParser.Span> heading = new ArrayList<MarkdownParser.Span>(spans.size());
                        for (MarkdownParser.Span span : spans) heading.add(isPlainTableHeaderSpan(span)
                            ? new MarkdownParser.Span(span.kind, span.text, span.target, true, false, false) : span);
                        spans = heading;
                    }
                    List<VisualLine> lines = wrap(spans, BODY_SIZE,
                        Math.max(16, columnWidth - 18), false, text.flowStarts[r * columns + c] - text.start);
                    cellLines.add(lines);
                    rowContentHeight = Math.max(rowContentHeight, linesHeight(lines, BODY_SIZE));
                }
                float rowHeight = Math.max(34, rowContentHeight + 16);
                rows.add(new TableRowLayout(cellLines, current, rowHeight, r == 0));
                current += rowHeight;
            }
            return new PlacedBlock(block, top, current - top, 0, null, null, rows, columnWidth);
        }

        private float fontSize(MarkdownParser.Block block) {
            if (block.kind == MarkdownParser.Kind.HEADING) {
                switch (block.level) {
                    case 1: return 26;
                    case 2: return 22;
                    case 3: return 19;
                    case 4: return 17;
                    case 5: return 15;
                    default: return 14;
                }
            }
            return BODY_SIZE;
        }

        private List<VisualLine> wrap(List<MarkdownParser.Span> spans, float size, float maxWidth, boolean forceMono, int textStart) {
            List<VisualLine> lines = new ArrayList<VisualLine>();
            float textHeight = scaled(size) * 1.35f;
            float rowHeight = lineHeight(size);
            int cursor = textStart;
            VisualLine line = new VisualLine(rowHeight, cursor);
            lines.add(line);
            for (MarkdownParser.Span span : spans) {
                int spanStart = cursor;
                if (span.kind == MarkdownParser.InlineKind.IMAGE) {
                    TextureRegion image = resolveImage(span.target);
                    float imageWidth = image == null ? Math.min(maxWidth, Math.max(scaled(size) * 5, span.text.length() * scaled(size) * .55f))
                        : Math.min(maxWidth, Math.min(320, image.getRegionWidth()));
                    float imageHeight = image == null ? textHeight
                        : imageWidth * image.getRegionHeight() / Math.max(1, image.getRegionWidth());
                    if (line.width > 0 && line.width + imageWidth + 5 > maxWidth) { line = new VisualLine(rowHeight, cursor); lines.add(line); }
                    line.add(new Part(span, span.text, line.width, imageWidth, imageHeight, image, forceMono, cursor));
                    cursor += span.text.length();
                    line.width += imageWidth + 5;
                    line.height = Math.max(line.height, imageHeight + 4);
                    continue;
                }
                for (String piece : MarkdownTextRuns.pieces(span.text)) {
                    int pieceStart = cursor;
                    cursor += piece.length();
                    if ("\n".equals(piece)) {
                        int sourceOffset = pieceStart - spanStart;
                        if (sourceOffset < span.text.length() && span.text.charAt(sourceOffset) == '\r'
                            && sourceOffset + 1 < span.text.length() && span.text.charAt(sourceOffset + 1) == '\n') cursor++;
                        line.end = pieceStart;
                        line = new VisualLine(rowHeight, cursor);
                        lines.add(line);
                        continue;
                    }
                    float textWidth = measure(span, piece, size, forceMono);
                    float pieceWidth = textWidth + codePadding(line, span);
                    boolean preserveWhitespace = forceMono || span.kind == MarkdownParser.InlineKind.CODE;
                    if (piece.trim().isEmpty() && line.width == 0 && !preserveWhitespace) {
                        line.start = line.end = cursor; continue;
                    }
                    if (line.width > 0 && line.width + pieceWidth > maxWidth
                        && (!piece.trim().isEmpty() || preserveWhitespace)) {
                        line = new VisualLine(rowHeight, pieceStart); lines.add(line);
                        pieceWidth = textWidth + codePadding(line, span);
                        if (pieceWidth <= maxWidth) {
                            line.add(new Part(span, piece, 0, pieceWidth, textHeight, null, forceMono, pieceStart));
                            line.width = pieceWidth;
                            continue;
                        }
                    }
                    if (pieceWidth <= maxWidth) {
                        line.add(new Part(span, piece, line.width, pieceWidth, textHeight, null, forceMono, pieceStart));
                        line.width += pieceWidth;
                    } else {
                        int[] boundaries = UiTextBoundary.boundaries(piece);
                        for (int cluster = 0; cluster + 1 < boundaries.length; cluster++) {
                            int offset = boundaries[cluster], next = boundaries[cluster + 1];
                            String character = piece.substring(offset, next);
                            float textCharacterWidth = measure(span, character, size, forceMono);
                            float characterWidth = textCharacterWidth + codePadding(line, span);
                            if (line.width > 0 && line.width + characterWidth > maxWidth) {
                                line = new VisualLine(rowHeight, pieceStart + offset); lines.add(line);
                                characterWidth = textCharacterWidth + codePadding(line, span);
                            }
                            line.add(new Part(span, character, line.width, characterWidth, textHeight, null, forceMono, pieceStart + offset));
                            line.width += characterWidth;
                        }
                    }
                }
            }
            while (lines.size() > 1 && lines.get(lines.size() - 1).parts.isEmpty()) lines.remove(lines.size() - 1);
            float lineTop = 0;
            for (VisualLine visualLine : lines) {
                visualLine.top = lineTop;
                lineTop += Math.max(rowHeight, visualLine.height);
            }
            return lines;
        }

        private void indexSelectionLines() {
            selectionLines.clear(); spatialLines.clear(); maximumLineHeight = 1;
            for (PlacedBlock block : placed) {
                float left = HORIZONTAL_PADDING;
                if (block.lines != null) {
                    float size = block.source.kind == MarkdownParser.Kind.CODE ? CODE_SIZE : fontSize(block.source);
                    indexLines(block.lines, block.textBase,
                        left + block.padding + (block.source.kind == MarkdownParser.Kind.CODE ? 3 : 0),
                        block.top + block.padding, size);
                } else if (block.listItems != null) {
                    for (ListItemLayout item : block.listItems) indexLines(item.lines, block.textBase,
                        left + item.indent + item.markerSpace, block.top + item.top, BODY_SIZE);
                } else if (block.tableRows != null) {
                    for (TableRowLayout row : block.tableRows) for (int c = 0; c < row.cells.size(); c++) {
                        for (VisualLine line : row.cells.get(c)) {
                            float x = left + c * block.columnWidth + 9 + tableAlignment(block, c, line);
                            addSelectionLine(line, block.textBase, x, block.top + row.top + 8 + line.top, BODY_SIZE);
                        }
                    }
                }
            }
            spatialLines.addAll(selectionLines);
            java.util.Collections.sort(spatialLines, (a, b) -> {
                int top = Float.compare(a.top, b.top);
                return top != 0 ? top : Float.compare(a.x, b.x);
            });
        }
        private void indexLines(List<VisualLine> lines, int base, float x, float top, float size) {
            for (VisualLine line : lines) addSelectionLine(line, base, x, top + line.top, size);
        }
        private void addSelectionLine(VisualLine line, int base, float x, float top, float size) {
            float height = Math.max(lineHeight(size), line.height);
            selectionLines.add(new SelectionLine(line, base, x, top, height, size));
            maximumLineHeight = Math.max(maximumLineHeight, height);
        }
        private float tableAlignment(PlacedBlock block, int column, VisualLine line) {
            if (block.source.alignments == null || column >= block.source.alignments.size()) return 0;
            int align = block.source.alignments.get(column);
            float remaining = Math.max(0, block.columnWidth - 18 - line.width);
            return align == 0 ? remaining * .5f : align > 0 ? remaining : 0;
        }
        private void prepareCaretAdvances(Part part, float size) {
            if (part.advances != null) return;
            part.boundaries = UiTextBoundary.boundaries(part.text());
            int[] displayBoundaries = part.boundaries;
            if (part.text().indexOf('\t') >= 0) {
                displayBoundaries = part.boundaries.clone();
                int source = 0, extra = 0;
                for (int i = 0; i < displayBoundaries.length; i++) {
                    while (source < part.boundaries[i]) if (part.text().charAt(source++) == '\t') extra += 3;
                    displayBoundaries[i] += extra;
                }
            }
            part.advances = mono(part.span, part.forceMono)
                ? ui.fonts().monoCaretAdvances(part.renderText(), displayBoundaries, size)
                : part.span.bold ? ui.fonts().mediumCaretAdvances(part.renderText(), displayBoundaries, size)
                : ui.fonts().caretAdvances(part.renderText(), displayBoundaries, size);
        }
        private float partCaretX(Part part, int offset, float size) {
            if (part.span.kind == MarkdownParser.InlineKind.IMAGE)
                return offset <= 0 ? 0 : part.width;
            prepareCaretAdvances(part, size);
            int boundary = java.util.Arrays.binarySearch(part.boundaries, Math.max(0, Math.min(part.text().length(), offset)));
            if (boundary < 0) boundary = Math.max(0, -boundary - 2);
            return (part.span.kind == MarkdownParser.InlineKind.CODE ? scaled(4) : 0) + part.advances[boundary];
        }
        private int partIndexAt(Part part, float x, float size) {
            if (part.span.kind == MarkdownParser.InlineKind.IMAGE)
                return x < part.width * .5f ? part.offset : part.offset + part.text().length();
            prepareCaretAdvances(part, size);
            x -= part.span.kind == MarkdownParser.InlineKind.CODE ? scaled(4) : 0;
            int low = 0, high = part.advances.length - 1;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if ((part.advances[middle] + part.advances[middle + 1]) * .5f < x) low = middle + 1;
                else high = middle;
            }
            return part.offset + part.boundaries[low];
        }
        private SelectionLine nearestLine(float x, float documentY) {
            if (spatialLines.isEmpty()) return null;
            int low = 0, high = spatialLines.size();
            float from = documentY - maximumLineHeight;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (spatialLines.get(middle).top < from) low = middle + 1; else high = middle;
            }
            // Include the preceding row when the pointer lies in a block gap.
            int first = Math.max(0, Math.min(low, spatialLines.size() - 1) - 1);
            float previousTop = spatialLines.get(first).top;
            while (first > 0 && spatialLines.get(first - 1).top == previousTop) first--;
            SelectionLine best = null;
            float bestY = Float.MAX_VALUE, bestX = Float.MAX_VALUE;
            for (int i = first; i < spatialLines.size(); i++) {
                SelectionLine line = spatialLines.get(i);
                if (best != null && line.top > documentY + bestY + .01f) break;
                float dy = Math.max(0, Math.max(line.top - documentY, documentY - line.top - line.height));
                float dx = Math.max(0, Math.max(line.x - x, x - line.x - line.line.width));
                if (dy < bestY - .01f || Math.abs(dy - bestY) <= .01f && dx < bestX) {
                    best = line; bestY = dy; bestX = dx;
                }
            }
            return best;
        }
        private int indexAt(float x, float y) {
            ensureLayout(getWidth() > 0 ? getWidth() : 480);
            SelectionLine row = nearestLine(x, getHeight() - y);
            if (row == null) return 0;
            if (row.line.parts.isEmpty()) return row.start;
            float localX = x - row.x;
            Part closest = row.line.parts.get(0);
            for (Part part : row.line.parts) {
                closest = part;
                if (localX <= part.x + part.width) break;
            }
            return selection.floor(row.base + partIndexAt(closest, localX - closest.x, row.size));
        }
        private Rectangle caretBounds(int offset) {
            ensureLayout(getWidth() > 0 ? getWidth() : 480);
            if (selectionLines.isEmpty()) return new Rectangle(HORIZONTAL_PADDING, getHeight() - 34, 1, lineHeight(BODY_SIZE));
            offset = selection.floor(offset);
            int low = 0, high = selectionLines.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (selectionLines.get(middle).start <= offset) low = middle + 1; else high = middle;
            }
            SelectionLine row = selectionLines.get(Math.max(0, low - 1));
            if (offset > row.end && low < selectionLines.size()) row = selectionLines.get(low);
            float x = row.x;
            for (Part part : row.line.parts) {
                x = row.x + part.x + partCaretX(part, offset - row.base - part.offset, row.size);
                if (offset <= row.base + part.offset + part.text().length()) break;
            }
            return new Rectangle(x, getHeight() - row.top - lineHeight(row.size), 1, lineHeight(row.size));
        }

        @Override public boolean capturesPointerGesture(float x, float y, int button, float dx, float dy) {
            return selectionInput.capturesPointerGesture(dx, dy);
        }
        @Override public Cursor.SystemCursor getCursor(Actor hovered) {
            Vector2 p = new Vector2();
            if (getStage() != null && Gdx.input != null)
                stageToLocalCoordinates(getStage().screenToStageCoordinates(p.set(Gdx.input.getX(), Gdx.input.getY())));
            return selectionInput.cursor(p.x, p.y);
        }

        private float measure(MarkdownParser.Span span, String text, float size, boolean forceMono) {
            if (text.isEmpty()) return 0;
            int key = Float.floatToIntBits(size) * 31 + (mono(span, forceMono) ? 2 : span.bold ? 1 : 0);
            ObjectMap<String, Float> cache = advanceCache.get(key);
            if (cache == null) { cache = new ObjectMap<String, Float>(); advanceCache.put(key, cache); }
            Float cached = cache.get(text);
            if (cached != null) return cached;
            String rendered = text.indexOf('\t') < 0 ? text : text.replace("\t", "    ");
            float measured = mono(span, forceMono) ? ui.fonts().monoAdvance(MarkdownView.this, rendered, size) :
                span.bold ? ui.fonts().mediumAdvance(MarkdownView.this, rendered, size) : ui.fonts().advance(MarkdownView.this, rendered, size);
            if (cache.size < 4096) cache.put(text, measured);
            return measured;
        }

        private float codePadding(VisualLine line, MarkdownParser.Span span) {
            if (span.kind != MarkdownParser.InlineKind.CODE) return 0;
            return !line.parts.isEmpty() && line.parts.get(line.parts.size() - 1).span == span ? 0 : scaled(8);
        }

        private boolean mono(MarkdownParser.Span span, boolean forceMono) {
            return forceMono || span.kind == MarkdownParser.InlineKind.CODE;
        }

        private boolean hasImages(MarkdownParser.Block block) {
            if (containsImage(block.spans)) return true;
            if (block.items != null) for (MarkdownParser.ListItem item : block.items)
                if (containsImage(item.spans)) return true;
            if (block.cellSpans != null) for (List<List<MarkdownParser.Span>> row : block.cellSpans)
                for (List<MarkdownParser.Span> cell : row) if (containsImage(cell)) return true;
            return false;
        }
        private boolean containsImage(List<MarkdownParser.Span> spans) {
            if (spans != null) for (MarkdownParser.Span span : spans)
                if (span.kind == MarkdownParser.InlineKind.IMAGE) return true;
            return false;
        }
        private void collectImages(List<MarkdownParser.Span> spans, Set<String> sources) {
            if (spans != null) for (MarkdownParser.Span span : spans)
                if (span.kind == MarkdownParser.InlineKind.IMAGE) sources.add(span.target);
        }
        private void releaseUnusedImages() {
            if (imageCache.size == 0) return;
            Set<String> sources = new HashSet<String>();
            for (MarkdownParser.Block block : parsed) {
                collectImages(block.spans, sources);
                if (block.items != null) for (MarkdownParser.ListItem item : block.items) collectImages(item.spans, sources);
                if (block.cellSpans != null) for (List<List<MarkdownParser.Span>> row : block.cellSpans)
                    for (List<MarkdownParser.Span> cell : row) collectImages(cell, sources);
            }
            ObjectMap.Entries<String, Texture> images = imageCache.entries();
            while (images.hasNext()) {
                ObjectMap.Entry<String, Texture> image = images.next();
                if (!sources.contains(image.key)) { image.value.dispose(); images.remove(); }
            }
        }

        private TextureRegion resolveImage(String source) {
            if (imageResolver != null) {
                try { return imageResolver.resolve(source); } catch (RuntimeException ignored) { return null; }
            }
            if (source == null || source.isEmpty() || Gdx.files == null) return null;
            Texture cached = imageCache.get(source);
            if (cached != null) return new TextureRegion(cached);
            try {
                FileHandle file = Gdx.files.internal(source);
                if (!file.exists()) file = Gdx.files.local(source);
                if (!file.exists()) return null;
                Texture texture = new Texture(file);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                imageCache.put(source, texture);
                return new TextureRegion(texture);
            } catch (RuntimeException ignored) { return null; }
        }

        @Override public void draw(Batch batch, float parentAlpha) {
            validate();
            ensureLayout(getWidth() > 0 ? getWidth() : 480);
            lastDrawTextRuns = 0;
            lastDrawListItems = lastDrawTableRows = 0;
            float alpha = parentAlpha * getColor().a;
            Color textColor = ui.theme().text;
            float left = HORIZONTAL_PADDING;
            float visibleTop = visibleDocumentTop();
            float visibleBottom = visibleDocumentBottom();
            int first = firstVisibleBlock(visibleTop);
            for (int blockIndex = first; blockIndex < placed.size(); blockIndex++) {
                PlacedBlock block = placed.get(blockIndex);
                if (block.top > visibleBottom) break;
                if (block.top + block.height < visibleTop) continue;
                float top = block.top;
                drawTextBase = block.textBase;
                switch (block.source.kind) {
                    case RULE:
                        ui.renderer().line(batch, getX() + left, getY() + getHeight() - top - 4,
                            getX() + getWidth() - left, getY() + getHeight() - top - 4, 1,
                            ui.theme().border, alpha);
                        break;
                    case CODE:
                        ui.renderer().roundRect(batch, getX() + left, getY() + getHeight() - top - block.height,
                            getWidth() - left * 2, block.height, 7, ui.theme().surfaceAlt, alpha);
                        ui.renderer().roundRect(batch, getX() + left + 7, getY() + getHeight() - top - block.height + 10,
                            2, block.height - 20, 1, ui.theme().accent, alpha);
                        drawLines(batch, block.lines, getX() + left + block.padding + 3, top + block.padding,
                            CODE_SIZE, alpha, true, textColor);
                        break;
                    case QUOTE:
                        ui.renderer().roundRect(batch, getX() + left, getY() + getHeight() - top - block.height,
                            getWidth() - left * 2, block.height, 6, ui.theme().surfaceAlt, alpha);
                        ui.renderer().roundRect(batch, getX() + left + 7, getY() + getHeight() - top - block.height + 9,
                            2, block.height - 18, 1, ui.theme().accent, alpha * .8f);
                        drawLines(batch, block.lines, getX() + left + block.padding, top + block.padding,
                            BODY_SIZE, alpha, false, textColor);
                        break;
                    case LIST:
                        drawList(batch, block, alpha, textColor, left);
                        break;
                    case TABLE:
                        drawTable(batch, block, alpha, textColor, left);
                        break;
                    default:
                        drawLines(batch, block.lines, getX() + left, top, fontSize(block.source), alpha, false, textColor);
                        break;
                }
            }
            drawSelectionHandles(batch, alpha);
        }

        private float visibleDocumentTop() {
            return Math.max(0, scrollPane.getVisualScrollY() - 72);
        }

        private float visibleDocumentBottom() {
            return scrollPane.getVisualScrollY() + scrollPane.getHeight() + 72;
        }

        private int firstVisibleBlock(float documentTop) {
            int low = 0, high = placed.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                PlacedBlock block = placed.get(middle);
                if (block.top + block.height < documentTop) low = middle + 1;
                else high = middle;
            }
            return low;
        }

        private void drawLines(Batch batch, List<VisualLine> lines, float x, float top,
                               float size, float alpha, boolean forceMono, Color textColor) {
            if (lines.isEmpty()) return;
            float visibleBottom = visibleDocumentBottom() + Math.max(lineHeight(size), 4);
            int firstLine = firstVisibleLine(lines, top, size);
            for (int row = firstLine; row < lines.size(); row++) {
                VisualLine line = lines.get(row);
                float rowTop = top + line.top;
                if (rowTop > visibleBottom) break;
                for (Part part : line.parts) drawPart(batch, part, x + part.x, rowTop, size, alpha, forceMono, textColor);
            }
        }

        private int firstVisibleLine(List<VisualLine> lines, float top, float size) {
            float visibleTop = visibleDocumentTop() - Math.max(lineHeight(size), 4);
            int low = 0, high = lines.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                VisualLine line = lines.get(middle);
                float lineBottom = top + line.top + Math.max(lineHeight(size), line.height);
                if (lineBottom < visibleTop) low = middle + 1;
                else high = middle;
            }
            return low;
        }

        private void drawPart(Batch batch, Part part, float x, float top, float size,
                              float alpha, boolean forceMono, Color textColor) {
            if (part.image != null) {
                float y = getY() + getHeight() - top - part.imageHeight;
                float old = batch.getPackedColor();
                batch.setColor(1, 1, 1, alpha);
                batch.draw(part.image, x, y, part.width, part.imageHeight);
                batch.setPackedColor(old);
                drawSelectionHighlight(batch, part, x, top, size, alpha);
                return;
            }
            float effectiveSize = scaled(size);
            float visualCenter = getY() + getHeight() - top - lineHeight(size) * .5f;
            lastDrawTextRuns++;
            boolean isMono = forceMono || part.span.kind == MarkdownParser.InlineKind.CODE;
            float baseline = isMono ? ui.fonts().centeredMonoBaseline(visualCenter, 0, size)
                : part.span.bold ? ui.fonts().centeredMediumBaseline(visualCenter, 0, size)
                : ui.fonts().centeredBaseline(visualCenter, 0, size);
            boolean linked = part.span.target != null && part.span.kind != MarkdownParser.InlineKind.IMAGE;
            Color color = linked ? ui.theme().accent :
                part.span.kind == MarkdownParser.InlineKind.CODE ? ui.theme().text : textColor;
            if (part.span.kind == MarkdownParser.InlineKind.CODE) {
                ui.renderer().roundRect(batch, x, visualCenter - effectiveSize * .65f,
                    part.width, effectiveSize * 1.3f, 3, ui.theme().surfaceAlt, alpha);
            }
            drawSelectionHighlight(batch, part, x, top, size, alpha);
            if (part.span.kind == MarkdownParser.InlineKind.CODE) x += scaled(4);
            if (part.span.italic && !isMono) {
                savedTransform.set(batch.getTransformMatrix());
                italicTransform.idt();
                italicTransform.val[Matrix4.M01] = .16f;
                italicTransform.val[Matrix4.M03] = -.16f * baseline;
                italicTransform.mulLeft(savedTransform);
                batch.setTransformMatrix(italicTransform);
            }
            try {
                if (isMono) ui.fonts().drawMono(batch, part.renderText(), x, baseline, size, color, alpha);
                else if (part.span.bold) ui.fonts().drawMedium(batch, part.renderText(), x, baseline, size, color, alpha);
                else ui.fonts().draw(batch, part.renderText(), x, baseline, size, color, alpha);
            } finally {
                if (part.span.italic && !isMono) batch.setTransformMatrix(savedTransform);
            }
            if (linked) {
                float y = visualCenter - effectiveSize * .45f;
                ui.renderer().line(batch, x, y, x + part.width, y, .8f, color, alpha);
            }
            if (part.span.strike) {
                float y = visualCenter;
                ui.renderer().line(batch, x, y, x + part.width, y, .8f, color, alpha);
            }
        }

        private void drawSelectionHighlight(Batch batch, Part part, float x, float top, float size, float alpha) {
            if (!selectable || !selection.hasSelection()) return;
            int start = drawTextBase + part.offset, end = start + part.text().length();
            if (selection.end() <= start || selection.start() >= end) return;
            float from = selection.start() <= start ? 0 : partCaretX(part, selection.start() - start, size);
            float to = selection.end() >= end ? part.width : partCaretX(part, selection.end() - start, size);
            ui.renderer().rect(batch, x + from, getY() + getHeight() - top - lineHeight(size),
                Math.max(1, to - from), lineHeight(size), ui.theme().accent, alpha * .23f);
        }
        private void drawSelectionHandles(Batch batch, float alpha) {
            if (!showTouchHandles()) return;
            for (int index = 0; index < 2; index++) {
                Rectangle bounds = getSelectionHandleBounds(index == 0);
                if (bounds.width <= 0) continue;
                Vector2 p = MarkdownView.this.localToDescendantCoordinates(MarkdownContent.this,
                    new Vector2(bounds.x + bounds.width * .5f, bounds.y + bounds.height * .5f));
                // The public geometry is view-local; the content draw uses its parent coordinates.
                Rectangle caret = caretBounds(index == 0 ? selection.start() : selection.end());
                float x = getX() + p.x, y = getY() + p.y;
                ui.renderer().rect(batch, getX() + caret.x - .7f, getY() + caret.y - 7,
                    1.4f, caret.height + 7, ui.theme().accent, alpha);
                ui.renderer().roundRect(batch, x - 6, y - 6, 12, 12, 6, ui.theme().accent, alpha);
            }
        }

        private void drawList(Batch batch, PlacedBlock block, float alpha, Color textColor, float left) {
            float visibleTop = visibleDocumentTop() - block.top;
            int low = 0, high = block.listItems.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                ListItemLayout item = block.listItems.get(middle);
                if (item.top + item.height < visibleTop) low = middle + 1;
                else high = middle;
            }
            for (int index = low; index < block.listItems.size(); index++) {
                ListItemLayout item = block.listItems.get(index);
                float itemTop = block.top + item.top;
                if (itemTop > visibleDocumentBottom()) break;
                lastDrawListItems++;
                float textX = getX() + left + item.indent + item.markerSpace;
                float visualCenter = getY() + getHeight() - itemTop - lineHeight(BODY_SIZE) * .5f;
                float baseline = ui.fonts().centeredBaseline(visualCenter, 0, BODY_SIZE);
                if (item.source.task) {
                    float boxY = visualCenter - scaled(6.5f);
                    ui.renderer().border(batch, getX() + left + item.indent, boxY, scaled(13), scaled(13), 3, 1,
                        item.source.checked ? ui.theme().accent : ui.theme().border, alpha);
                    if (item.source.checked) ui.renderer().icon(batch, com.lzt841.gdxui.UiIcon.CHECK,
                        getX() + left + item.indent + scaled(1), boxY + scaled(1), scaled(11), ui.theme().accent, alpha);
                } else if (Character.isDigit(item.source.marker.charAt(0))) {
                    ui.fonts().draw(batch, item.source.marker, getX() + left + item.indent, baseline,
                        BODY_SIZE, ui.theme().muted, alpha);
                } else {
                    ui.renderer().roundRect(batch, getX() + left + item.indent + 5, visualCenter - 2,
                        4, 4, 2, ui.theme().accent, alpha);
                }
                drawLines(batch, item.lines, textX, itemTop, BODY_SIZE, alpha, false, textColor);
            }
        }

        private void drawTable(Batch batch, PlacedBlock block, float alpha, Color textColor, float left) {
            float x = getX() + left;
            float width = getWidth() - left * 2;
            int columns = block.tableRows.isEmpty() ? 0 : block.tableRows.get(0).cells.size();
            float visibleTop = visibleDocumentTop() - block.top;
            int low = 0, high = block.tableRows.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                TableRowLayout row = block.tableRows.get(middle);
                if (row.top + row.height < visibleTop) low = middle + 1;
                else high = middle;
            }
            for (int r = low; r < block.tableRows.size(); r++) {
                TableRowLayout row = block.tableRows.get(r);
                float rowTop = block.top + row.top;
                if (rowTop > visibleDocumentBottom()) break;
                lastDrawTableRows++;
                float y = getY() + getHeight() - rowTop - row.height;
                if (row.header) ui.renderer().roundRect(batch, x, y, width, row.height, 5, ui.theme().surfaceAlt, alpha);
                else if (r % 2 == 0) ui.renderer().rect(batch, x, y, width, row.height, ui.theme().surfaceAlt, alpha * .25f);
                for (int c = 0; c < columns; c++) {
                    float cellX = x + c * block.columnWidth + 9;
                    List<VisualLine> lines = row.cells.get(c);
                    int firstLine = firstVisibleLine(lines, rowTop + 8, BODY_SIZE);
                    for (int l = firstLine; l < lines.size(); l++) {
                        float lineTop = rowTop + 8 + lines.get(l).top;
                        if (lineTop > visibleDocumentBottom() + lineHeight(BODY_SIZE)) break;
                        float alignOffset = 0;
                        if (block.source.alignments != null && c < block.source.alignments.size()) {
                            int alignment = block.source.alignments.get(c);
                            float remaining = Math.max(0, block.columnWidth - 18 - lines.get(l).width);
                            if (alignment == 0) alignOffset = remaining * .5f;
                            else if (alignment > 0) alignOffset = remaining;
                        }
                        for (Part part : lines.get(l).parts) {
                            drawPart(batch, part, cellX + alignOffset + part.x, lineTop, BODY_SIZE, alpha, false, textColor);
                        }
                    }
                }
                ui.renderer().line(batch, x, y, x + width, y, 1, ui.theme().border, alpha);
            }
            float bottom = getY() + getHeight() - block.top - block.height;
            ui.renderer().line(batch, x, bottom, x + width, bottom, 1, ui.theme().border, alpha);
        }

        private String linkAt(float x, float y) {
            ensureLayout(getWidth() > 0 ? getWidth() : 480);
            SelectionLine row = nearestLine(x, getHeight() - y);
            if (row == null || getHeight() - y < row.top || getHeight() - y > row.top + row.height) return null;
            for (Part part : row.line.parts) if (x >= row.x + part.x && x <= row.x + part.x + part.width
                && part.span.kind != MarkdownParser.InlineKind.IMAGE && part.span.target != null) return part.span.target;
            return null;
        }

        public void dispose() {
            for (Texture texture : imageCache.values()) texture.dispose();
            imageCache.clear();
            layoutCache.clear(); placed.clear(); parsed.clear(); advanceCache.clear();
            selectionLines.clear(); spatialLines.clear();
            blockKeys = java.util.Collections.emptyList();
        }
    }

    static boolean isPlainTableHeaderSpan(MarkdownParser.Span span) {
        return span != null && span.kind == MarkdownParser.InlineKind.TEXT
            && !span.italic && !span.strike && !span.bold && span.target == null;
    }

    private static final class PlacedBlock {
        final MarkdownParser.Block source;
        final float top, height, padding, columnWidth;
        final List<VisualLine> lines;
        final List<ListItemLayout> listItems;
        final List<TableRowLayout> tableRows;
        int textBase;
        PlacedBlock(MarkdownParser.Block source, float top, float height, float padding,
                    List<VisualLine> lines, List<ListItemLayout> listItems) {
            this(source, top, height, padding, lines, listItems, null, 0);
        }
        PlacedBlock(MarkdownParser.Block source, float top, float height, float padding,
                    List<VisualLine> lines, List<ListItemLayout> listItems,
                    List<TableRowLayout> tableRows, float columnWidth) {
            this.source = source; this.top = top; this.height = height; this.padding = padding;
            this.lines = lines; this.listItems = listItems; this.tableRows = tableRows;
            this.columnWidth = columnWidth;
        }
        PlacedBlock at(float top, int textBase) {
            PlacedBlock placed = new PlacedBlock(source, top, height, padding, lines, listItems, tableRows, columnWidth);
            placed.textBase = textBase;
            return placed;
        }
    }
    private static final class VisualLine {
        final List<Part> parts = new ArrayList<Part>();
        float width, height, top;
        int start, end;
        VisualLine(float height, int start) { this.height = height; this.start = this.end = start; }
        void add(Part part) {
            end = part.offset + part.length;
            // A CJK paragraph previously emitted one font draw per character;
            // merge every adjacent run of the same span, not just inline code.
            if (!parts.isEmpty() && part.image == null) {
                Part previous = parts.get(parts.size() - 1);
                if (previous.span == part.span && previous.image == null
                    && previous.offset + previous.length == part.offset) {
                    previous.append(part);
                    return;
                }
            }
            parts.add(part);
        }
    }
    private static final class Part {
        final MarkdownParser.Span span;
        private String text;
        private String renderedText;
        private StringBuilder textBuilder;
        private int length;
        final float x, imageHeight;
        float width;
        final TextureRegion image;
        final boolean forceMono;
        final int offset;
        private int[] boundaries;
        private float[] advances;
        Part(MarkdownParser.Span span, String text, float x, float width, float imageHeight,
             TextureRegion image, boolean forceMono, int offset) {
            this.span = span; this.text = text; this.x = x; this.width = width;
            this.imageHeight = imageHeight; this.image = image; this.forceMono = forceMono;
            this.offset = offset;
            this.length = text.length();
        }
        String text() {
            if (text == null) text = textBuilder.toString();
            return text;
        }
        String renderText() {
            if (renderedText == null) {
                String source = text();
                renderedText = source.indexOf('\t') < 0 ? source : source.replace("\t", "    ");
            }
            return renderedText;
        }
        void append(Part next) {
            if (textBuilder == null) textBuilder = new StringBuilder(text);
            textBuilder.append(next.text());
            text = null;
            renderedText = null;
            length += next.length;
            width += next.width;
        }
    }
    /** One rendered line, with offsets independent from reusable block layout objects. */
    private static final class SelectionLine {
        final VisualLine line;
        final int base, start, end;
        final float x, top, height, size;
        SelectionLine(VisualLine line, int base, float x, float top, float height, float size) {
            this.line = line; this.base = base; this.start = base + line.start; this.end = base + line.end;
            this.x = x; this.top = top; this.height = height; this.size = size;
        }
    }
    private static final class ListItemLayout {
        final MarkdownParser.ListItem source;
        final float top, height, indent, markerSpace;
        final List<VisualLine> lines;
        ListItemLayout(MarkdownParser.ListItem source, float top, float height, float indent,
                       float markerSpace, List<VisualLine> lines) {
            this.source = source; this.top = top; this.height = height; this.indent = indent;
            this.markerSpace = markerSpace; this.lines = lines;
        }
    }
    private static final class TableRowLayout {
        final List<List<VisualLine>> cells;
        final float top, height;
        final boolean header;
        TableRowLayout(List<List<VisualLine>> cells, float top, float height, boolean header) {
            this.cells = cells; this.top = top; this.height = height; this.header = header;
        }
    }
}
