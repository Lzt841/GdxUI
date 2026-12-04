# MarkdownView

`MarkdownView` is a Scene2D document widget in `com.lzt841.gdxui.markdown`. It uses the same `UiFonts`, `UiRenderer`, theme colors and `UiScrollPane` as the rest of GdxUI, so it works with touch scrolling and a mouse wheel without a second UI stack.

```java
MarkdownView document = new MarkdownView(ui, "# Welcome\n\n**GdxUI** supports [links](https://example.com).")
    .onLink(target -> Gdx.app.log("link", target));
stage.addActor(document);
document.setBounds(24, 24, 620, 520);
```

## Selecting and copying text

Selection is enabled by default. `MarkdownView` is read-only: selecting text does not edit the document, request IME composition or open the soft keyboard. It shares the rendered text's layout rather than putting an invisible text field over the document.

- **Mouse:** click to place the selection caret, drag to select, or Shift-click to extend the current selection. Double-click selects a word and triple-click selects a logical paragraph; dragging after either gesture extends by that unit. Wheel and trackpad scrolling remain available. Right-click opens Copy and Select all; a link also offers Open link and Copy link address. Right-clicking inside a selection preserves it. A normal link click invokes `onLink`; dragging over a link selects text without activating it.
- **Keyboard:** Ctrl/Cmd+A selects all and Ctrl/Cmd+C copies. Ctrl+Insert also copies. Arrow keys move the caret, Shift extends the selection, and Ctrl/Cmd+Left/Right moves by word. Home/End moves to the visual line boundary; Ctrl/Cmd+Home/End moves to the document boundary. Up/Down and Page Up/Down preserve the preferred horizontal caret position. Escape clears the selection; the Menu key or Shift+F10 opens the context menu.
- **Touch:** ordinary swipes scroll. Long-press selects a word, then drag either selection handle to adjust the range; the handles can cross without losing the fixed endpoint. Copy and Select all appear in a floating toolbar after selection. Dragging near a viewport edge scrolls while extending the selection. A second touch cancels the current selection gesture and pending link activation.

Selection endpoints snap to grapheme boundaries, so combining marks, emoji sequences and surrogate pairs are not split. Latin words are selected as runs; CJK characters and emoji are individually selectable graphemes. These are portable rules, rather than a platform-specific linguistic word segmenter.

`getPlainText()` and `getSelectedText()` return the displayed document's plain text, not Markdown source. They retain logical newlines, code whitespace, list markers and task prefixes; table cells are separated by tabs and rows by newlines. Image alt text and visible link labels are included. Formatting delimiters and link targets are excluded, and soft wrapping does not introduce copied newlines. `copySelection()` writes this selected text to libGDX's application clipboard and returns false when there is no selection or no running libGDX application.

Code tabs are displayed as four spaces, with selection coordinates mapped back to the original tab. The desktop document showcase includes Select all, Copy and a simulated-touch switch; its help follows live language changes without replacing the Markdown source or discarding a selection. See [MARKDOWN_SELECTION_QA.md](MARKDOWN_SELECTION_QA.md) for the verified interaction and rendering scope.

```java
document.selectable(true)
    .interactionMode(MarkdownView.InteractionMode.AUTO)
    .onSelectionChanged(view -> {
        String selected = view.getSelectedText();
        // Update an application-owned selection status or toolbar.
    });

document.selectAll();
document.copySelection();
document.clearSelection();

// Offsets refer to UTF-16 positions in getPlainText(), not Markdown source.
document.select(anchorOffset, caretOffset);
int offset = document.hitText(localX, localY);
Rectangle caret = document.getTextCaretBounds(offset);
```

`getSelectionStart()`/`getSelectionEnd()` return ordered endpoints, while `getSelectionAnchor()`/`getSelectionCaret()` preserve selection direction. `select(anchor, caret)` clamps and snaps its endpoints and has no effect while selection is disabled. `selectable(false)` cancels a gesture and clears the current range. `clearSelection()` collapses the range at its current caret.

Hit testing, caret bounds and `getSelectionHandleBounds(boolean start)` use view-local coordinates and the current visual scroll position. A caret rectangle may lie outside the viewport; a handle rectangle is empty when that touch handle is not displayed or its endpoint is offscreen. Layout may wrap differently after a resize or font-scale change, but the plain-text selection is preserved through reflow and scrolling. A successfully applied source replacement resets it. While an asynchronous replacement is pending, or if parsing fails, the previous displayed document and its selection remain available. Reapplying identical source without a document change keeps the selection.

`AUTO` uses touch interaction on Android/iOS backends and mouse interaction on other backends. Applications with hybrid input can choose `MOUSE` or `TOUCH` explicitly. Forcing `TOUCH` in the desktop showcase exercises long-press, handles and the touch toolbar with desktop pointer events; it is a simulation and does not certify Android/iOS device behavior. Clipboard access, actual multi-touch dispatch and gesture arbitration should also be checked on the application's target devices.

## Parsing, layout and loading

The built-in parser is a lightweight UI subset, not a complete CommonMark or GitHub Flavored Markdown implementation. It renders headings, paragraphs, hard line breaks, fenced code blocks (plain monospace, without syntax highlighting), contiguous block quotes, ordered and unordered lists, static task checkboxes, thematic rules, simple equal-width tables, emphasis, strong emphasis, inline code, strike-through, links and images. Fenced blocks close only on a matching marker with a run at least as long as the opener, so shorter or mismatched fence lines remain code.

For native Java backends, add `implementation project(':ui-markdown-commonmark')` and call `CommonMarkBackend.installDefault()` before constructing your document views. The desktop launcher installs it. This optional Java 8 adapter uses commonmark-java 0.21.0 and its GFM tables, strikethrough and task-list extensions. Its AST conversion retains nested emphasis/strong/strike combinations, reference-link destinations, balanced link/image destinations, standard escapes/entities, setext headings, nested list depth and ordered-list starting numbers, task states, and table column alignment. The renderer draws italic text with a small geometric oblique transform; it does not include a separate italic font face.

The adapter improves parsing without making the widget a complete browser document renderer. Nested quotes share the quote surface, complex list item blocks are flattened into text runs, tables keep equal column widths, task markers are currently static, image titles are not tooltips, and code blocks have no syntax highlighting. Raw HTML is displayed literally and never executed. Footnotes, arbitrary plug-ins and a complete HTML/CSS layout engine are not provided. The portable core/GWT fallback remains dependency-free and retains its documented limited parsing behavior; the optional adapter is not included in GWT source paths.

Markdown is parsed when its source changes; repeated `setMarkdown` calls with identical text do no parsing or invalidation. Wrapping, block placement and image resolution are cached until the width, source or image resolver changes, and CJK glyph requests flow through the normal incremental `UiFonts` queue. The view reflows once after that queue settles so final glyph metrics replace placeholder widths, without rewrapping on every glyph upload. Tokenization scans grapheme boundaries once per span instead of rescanning the entire span for each character. Measurement results for repeated tokens are reused during a reflow and released afterwards. Adjacent text from the same span is merged into one draw run per wrapped line, including CJK and emoji; inline code keeps one padded background per wrapped span rather than adding padding between words.

Rendering skips off-screen blocks and binary-searches cached wrapped-line offsets inside long text blocks. Lists and tables also binary-search their first visible item/row, and table cells cull wrapped lines, so reaching the end of a large list/table does not scan all preceding rows every frame. Culling follows the visual scroll position during smooth scrolling. Global font scaling participates in line heights, baselines, list markers, inline-code padding and table rows. Plain table headings are both measured and drawn with the medium face.

When the source changes without a width/font/image-resolver change, exact semantic block keys reuse unchanged wrapped text, list and table layouts. Keys include inline targets, combined styles, task states and table alignment, not only visible text. Removed blocks leave the cache on the next layout; it retains the current document rather than an unbounded history. Blocks containing images are laid out afresh. Replacing one heading above a long code block therefore reuses the code block instead of wrapping it again. A changed width or font metrics still requires a full reflow; this is not a time-sliced layout engine.

For threaded platforms the application can move block and inline parsing off the render thread:

```java
ExecutorService parserWorker = Executors.newSingleThreadExecutor(); // owned by the application
document.setMarkdownAsync(largeSource, parserWorker::execute);
// Keep calling Stage.act(): it applies the latest successful result on the UI thread.
// Shutdown parserWorker with its owning screen/application.
```

`ParseExecutor` has no thread-library dependency in the portable core; callers supply the execution strategy. A deferred same-thread queue on GWT defers work but does not make it parallel. Custom parser backends must support the supplied executor's threading model. Requests capture their backend, superseded queued work is skipped, and results from older running work cannot replace a newer document. While loading, the previous document remains usable. `getMarkdown()` returns the requested source; `getDisplayedMarkdown()` returns the successful source currently shown. `isLoading()`, `getLastParseFailure()` and `getLastParseNanos()` expose state. Errors preserve the displayed document, synchronous `setMarkdown` cancels pending publication, and disposal discards later results. All view setters and disposal still belong to the rendering/UI thread. Wrapping, font requests and image decoding remain on that thread, and large changed blocks can still take a noticeable full-layout slice.

`getLayoutCount()`, `getLastLayoutNanos()`, `getLastDrawTextRuns()`, `getParsedBlockCount()`, `getLastLaidOutBlockCount()`, `getLastReusedBlockCount()`, `getLastDrawListItems()` and `getLastDrawTableRows()` expose profiling counters. Run `gradlew -I tools/renderer-performance-qa.gradle :lwjgl3:rendererPerformanceQa -PdesktopOnly=true` for the scrolling/vector workload, or `gradlew -I tools/markdown-update-qa.gradle :lwjgl3:markdownUpdateQa -PdesktopOnly=true` for worker handoff, stale/error results, cached source insertion, 5,000-row list/table culling, image ownership and normal/160% typography at desktop/phone sizes in both themes. Timings are local diagnostics, not mobile FPS guarantees.

Images are loaded from internal or local libGDX files when the source is a relative path. Applications that use a remote cache or an asset manager can provide an `ImageResolver`:

```java
document.imageResolver(source -> atlas.findRegion(source));
```

If a resolver initially returns `null`, call `document.refreshImages()` on the rendering thread when the image becomes available. It also reloads modified files when using the built-in resolver. External resolver textures remain owned by the application; the widget does not dispose them. Built-in image textures no longer referenced by the current document are disposed after its next layout, and the remaining owned textures are released on `dispose()`.

The built-in parser intentionally keeps the UI module dependency-free and GWT-safe. Link activation is delegated to the application through `LinkListener`; the widget never opens a browser or performs network I/O itself. Applications can also provide a `MarkdownParser.Backend` or restore the built-in parser with `MarkdownParser.setDefaultBackend(null)`.
