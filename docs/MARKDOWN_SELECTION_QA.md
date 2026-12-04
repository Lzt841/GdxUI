# Markdown text selection verification — December 4, 2026

This continuation implements read-only selection in the rendered Markdown surface. It does not overlay a native text field or use libGDX Label/TextField. Production API and interaction rules are documented in [MARKDOWN.md](MARKDOWN.md).

## Implemented and checked

- Mouse forward/reverse dragging, Shift-click extension, double-click word selection, triple-click logical paragraph selection, unit-based drag extension, and navigation/copy shortcuts.
- Touch swipe scrolling, 500 ms long press, two selection handles with enlarged hit targets, handle crossing with a fixed opposite endpoint, a local Copy/Select all toolbar, and inner-pane edge auto-scrolling. Cancellation and a second pointer suppress pending link activation.
- The shared desktop context menu preserves an existing range on right-click inside it. Links retain normal activation and offer link commands; selecting across a link does not activate it.
- The plain-text projection uses rendered labels rather than Markdown delimiters. It includes list/task prefixes, table cell tabs and row newlines, original code whitespace and image alt text. Soft wrapping adds no copied newline.
- Global UTF-16 selection endpoints snap to cached grapheme boundaries, including CJK, combining marks and emoji sequences. Regular, medium and monospace caret measurements use the face actually drawn. Code tabs display as four spaces while remaining a single tab in copied text.
- Block layout caches store relative text offsets. Repeated identical blocks and a heading inserted above them keep separate global hit/caret/selection positions. Font scaling and width reflow retain selection; successful document replacement resets it, while a pending or failed asynchronous replacement preserves it.
- Selection backgrounds are painted with the existing visible-range culling. Caret arrays are cached lazily per rendered run. Link hit testing uses the same cached geometry rather than rebuilding link rectangles every frame.
- The desktop showcase exposes Select all, Copy and a touch-mode switch. Its help and controls use the shared localization catalog, and Copy availability follows the current range.

## Screenshot-discovered layout defect

The initial interaction assertions passed, but visual inspection of `360x640/light/width-reflow-selection.png` revealed a cropped first heading row after reducing width at 160% font scale. `UiScrollPane` positioned newly wrapped content using its pre-wrap height.

The scroll pane now reads the content's resolved preferred size after width-dependent layout, then uses that size for its scroll range and placement. Additional GL assertions check that the first heading remains inside the viewport at scroll zero and the final code line remains reachable at the bottom. Both themes and viewport sizes passed after the fix. This change also received the full gallery and small-viewport touch regression runs below.

## Final results

All tasks were run serially in the shared checkout. The final Gradle process completed successfully; see `build/markdown-selection-reflow-final-qa.log`.

| Check | Final result |
| --- | --- |
| Unit suites: UI / SVG / CommonMark / editor | **279 + 19 + 6 + 6 = 310** tests; zero failures, errors or skips |
| New selection model / text-projection unit coverage | **16 + 9** tests, included above |
| Markdown selection GL fixture | **112** captures: 28 states × two themes × 900×800 / 360×640 |
| Markdown update regression | **64** captures; async stale/error/success behavior, block reuse, 5,000-item list/table culling, image lifetime and 160% text |
| Small-viewport touch regression | **104** captures: 240×240 / 320×480 in both themes; picker, scrolling and graph gesture assertions |
| Desktop gallery | **148** gallery captures plus **4** independent GLFW-window captures |
| Narrow gallery | **152** captures at 390×844, including real showcase Select all / Copy / touch-mode switch actions |
| Renderer workload | **3** captures; 140 scrolling frames with **zero full Markdown relayouts**, zero geometry uploads for the paint-only SVG scene, stable Mesh identities |

The final command produced or regenerated **587 distinct framebuffer capture paths**. This is separate from the historical image count in `build/visual-qa/index.html`. Selection captures have `selection-report.txt` and `capture-manifest.tsv` beside each viewport directory. Contact sheets and representative full-resolution images were inspected for selection alignment, menu/handle placement, narrow layouts, code whitespace and reflow clipping. Screenshots do not establish physical device behavior.

The final local renderer sample used 123,748 UTF-16 units / 2,400 code lines: last full layout **27.493 ms**, steady application-render CPU median/p95 **5.769 / 11.859 ms**. These are one-machine diagnostics, excluding PNG encoding, rather than an end-to-end or mobile FPS guarantee. The cache assertions are the regression gates.

## Reproduce

```powershell
.\gradlew.bat -I tools/markdown-selection-qa.gradle :lwjgl3:markdownSelectionQa -PdesktopOnly=true --console=plain
```

The complete final pass also used `tools/markdown-update-qa.gradle`, `tools/renderer-performance-qa.gradle` and `tools/touch-interaction-qa.gradle`, plus `:lwjgl3:visualQa` and `:lwjgl3:visualQaTouch`. On this memory-constrained Windows host it used `--max-workers=1` and `'-Dorg.gradle.jvmargs=-Xms96m -Xmx512m -XX:ActiveProcessorCount=2 -XX:ReservedCodeCacheSize=96m -Dfile.encoding=UTF-8'`.

## Remaining platform scope

Touch cases inject real Scene2D events on the desktop GL backend; actual Android/iOS touch dispatch and clipboard integration still require device verification. `AUTO` selects touch rules on Android/iOS and mouse rules elsewhere; hybrid desktop apps can explicitly set the mode. Selection is read-only, so it does not invoke an IME or soft keyboard. Word selection uses portable Latin runs and individual CJK/emoji graphemes rather than a platform linguistic segmenter. Image alt text is copied, but images are hit as an object rather than as independently laid-out alt-text glyphs. This does not add editable Markdown, browser DOM/HTML/CSS layout or code syntax highlighting.
