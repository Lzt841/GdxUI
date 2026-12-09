# Changelog

## 1.5.0 — 2026-12-09

- Pack the regular FreeType font and its CJK fallback into shared texture pages within each font collection. Mixed text can stay in one draw batch while each face keeps its own metrics and kerning. See the [desktop and Android measurements](docs/PERFORMANCE_OPTIMIZATION_ROUND13_2026_12_09.md).
- Reuse unchanged wrapped paragraphs in multiline editors. Normal edits, newline changes and undo retain caret advances and selections; changes to available width or font metrics still trigger reflow.
- Let focused single-line and multiline editors stop requesting frames for a steady caret, a selection or a read-only field. Active pointer gestures and a blinking insertion caret still receive updates.
- Cache responsive grid row heights, preserve raw actors' natural heights across column changes, and append children to retained layouts without rebuilding the index on each append.
- Stop hidden SVG animations from requesting frames and redraw raster SVGs after a tint change. Tree selection now checks node ownership directly and removal remains consistent when selection listeners cancel or throw.
- See the [round twelve measurements and reproduction steps](docs/PERFORMANCE_OPTIMIZATION_ROUND12_2026_12_09.md) for the release-JAR comparison and remaining frame-time limits.

## 1.4.1

- Preserve the component gallery's complete scroll range with lightweight card slots while constructing card shells and previews only near the viewport. A direct jump to the bottom reaches the last component without building skipped virtual-list datasets.
- Keep existing preview cards in their actual catalog positions after filtering and ordinary breakpoint reflow, preserving edits, actor identity and exactly one Scene2D action update per frame. Filtered-out editors still retire their native input sessions.
- Keep a bottom scroll anchored while visible placeholders resolve to their measured heights, and exercise both bottom jumps and complete sequential catalog traversal in real OpenGL checks.
- Package release libraries with their Maven directory hierarchy and audit all 45 archived artifacts, including coordinates, checksums, sources, Javadoc and Android nested classes. The original 1.4.0 library ZIP contains flattened files; its tag and assets remain preserved.
- Retain the 1.4.0 font startup, high-DPI text/caret, wrapping, compact-window resize and split-pane improvements.

## 1.4.0 — 2026-12-08

- Defer Mono font creation to the render-thread update path, reduce its starter glyph set to printable ASCII, and preserve metrics, kerning behavior and native pixels for existing starter text.
- Build only the first visible component-gallery row before the first draw, append remaining cards in bounded viewport-driven batches, and verify complete catalog scrolling at desktop and phone-sized windows.
- Reuse a continuous monospace measurement cursor while wrapping `UiTextArea` lines, preserving exact kerning advances and falling back safely for dynamic glyphs, Emoji and controls.
- Make compact-window resize hit testing choose one valid edge when touch insets overlap, and reject non-finite or negative split-pane minimum widths.
- Record the tenth and eleventh performance and interaction-boundary passes in [PERFORMANCE_OPTIMIZATION_ROUND10_2026_12_08.md](docs/PERFORMANCE_OPTIMIZATION_ROUND10_2026_12_08.md) and [PERFORMANCE_OPTIMIZATION_ROUND11_2026_12_08.md](docs/PERFORMANCE_OPTIMIZATION_ROUND11_2026_12_08.md).

## 1.3.0 — 2026-12-08

- Add a platform-neutral `UiStage.back()` contract and `UiBackHandler` surfaces. Menus, dialogs and picker popups consume one back action at a time, discard unconfirmed drafts safely, preserve focus restoration and reject stale popup instances.
- Add `UiAndroidBackHandler` for Android API 21+, preserving the existing libGDX input chain and BACK catch setting. Android predictive-back callbacks are routed to the render thread before Scene2D state changes; unhandled events use an Android UI-thread fallback.
- Connect the Android showcase to system back and add bounded page history so an unhandled back action returns to the previous gallery page before leaving the Activity.
- Add JVM and Android instrumentation coverage for stacked transient UI, native editor precedence, focus vetoes, predictive-back thread routing, legacy hardware keys, fallback disposal and input-state restoration.
- Parse the bundled 4,025-entry emoji atlas index in one pass, avoiding per-line regex arrays and temporary field strings; reject integer and coordinate overflow while preserving every atlas key and position.
- Read and decode UI-owned Emoji index/PNG resources on a shared worker, retain one-em placeholders using the existing UI texture, upload ready managed textures within the baked CJK page budget, and release late CPU results without blocking disposal. Keep one prepared image per renderer and wake non-continuous rendering on completion. Standalone renderer instances and libGDX's GWT executor retain synchronous behavior.
- Retain failed portable CJK page requests for retry, avoid deferred font creation for empty/invisible operations, and copy existing CJK glyphs only into the newly created editor font.
- Use half-open multiline selection ranges across wrapped/newline boundaries, retain field selection only for its own context menu, and reuse wrapped line geometry during height-only resizing.
- Create medium and monospace fonts only on first use; share already-loaded portable CJK pages with late-created faces and preserve the monospace CJK baseline exactly once in independent editor fonts.
- Keep window content in sync through every size/minimize/restore path without duplicate layouts; ignore unchanged scroll-pane options and preserve unconsumed wheel input at scroll limits.
- Keep child-editor navigation keys out of splitter shortcuts, release splitter drag state on hide/disable/detach, reject non-finite native resize hit widths, and correct the code editor's native IME caret rectangle by one row.
- Ignore queued platform-back callbacks after Stage disposal and prevent disposed font collections from allocating deferred faces.
- Record sixth-round parser and actual-GL first-frame results, including the remaining later-frame decode/upload stalls. FreeType raster size, hinting, gamma and sampling parameters remain unchanged.

## 1.2.0 — 2026-12-07

- Reuse immutable candidate snapshots and navigation indices when a changed command/option query still matches every candidate, while preserving focus vetoes, input retirement and rollback.
- Roll back checkbox/radio group values and their visuals before propagating listener errors; retire cascader popups safely when focus callbacks close, hide or disable their owner.
- Compile all thirty new APIs from published artifacts in independent desktop/mobile consumers, resolve all eighteen documentation classifiers, and run real GL component, viewport and retained-gallery checks in CI.

- Build grapheme boundaries once per paragraph while wrapping, preserving kerning, Unicode clusters, punctuation and owner-aware glyph reflow; measure reduced first-layout CPU without changing font sampling.
- Retain command catalog key indices, use identity for complete matches, and allocate only exact enabled-navigation arrays; document persistent catalog memory, binary-search tradeoffs and query timing regressions.
- Reveal selected table rows using painted corner bounds through scaled/rotated nested panes; keep scroll-pane transforms enabled so clipping, children and inherited culling agree.
- Add Unicode wrap comparisons, transformed-selection framebuffer checks and optional startup JFR capture; record fifth-round results in [PERFORMANCE_OPTIMIZATION_ROUND5_2026_12_07.md](docs/PERFORMANCE_OPTIMIZATION_ROUND5_2026_12_07.md).
- Prepare and draw only viewport columns in wide data tables, preserve float positioning through nested/transformed panes, and retain horizontal scroll while revealing selected rows.
- Share internal immutable query snapshots with virtual lists and reuse results/navigation for equivalent token constraints, retaining focus vetoes and public defensive copies.
- Bound emoji cluster lookups, share the 20 existing procedural fallback appearances, retire standalone assets after flushing their Batch, and expose current/peak texture residency estimates.
- Extend startup probes with current-thread CPU time and serial repeated JVM runs; record fourth-round measurements and remaining startup/search limits in [PERFORMANCE_OPTIMIZATION_ROUND4_2026_12_07.md](docs/PERFORMANCE_OPTIMIZATION_ROUND4_2026_12_07.md).
- Add explicitly configured asynchronous file-picker reads, retaining directory/roots/breadcrumb snapshots and rejecting stale results after navigation or cancellation; preserve failed navigation intent for refresh and save-name drafts during loading.
- Configure the desktop gallery with an application-owned bounded file-read executor, keeping worker APIs out of shared core code and releasing picker sessions before executor shutdown.
- Retain scatter X-axis tick labels and measured widths across stable frames; invalidate for range, width, relevant glyph metrics and locale changes.
- Remove duplicate FreeType starter characters while preserving glyph coverage, font metrics, kerning and existing rasterization/sampling settings.
- Add actual-GL startup phase diagnostics, alternating FreeType starter comparisons and blocked file-read fixtures; document measurements and unresolved first-CJK initialization in [PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md](docs/PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md).
- Cache regional locale identifiers between locale changes, removing repeated language-tag conversion from localized captions' steady-frame path.
- Narrow command-palette and multi-select searches from previous matches only when the new tokens imply the old query; preserve full scans for broader queries and data replacement, with successful candidate-visit diagnostics.
- Reuse the emoji-index whitespace pattern instead of compiling it for every atlas row, and apply owner-aware font-layout refresh in native secondary windows and editor chrome.
- Add optional JFR allocation capture and a real-index parser comparison; record second-round measurements and remaining upstream editor allocations in [PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md](docs/PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md).
- Invalidate font geometry and short-caption metrics only for delivered code points; add owner-aware measurement to reflow affected layout branches and retain a conservative compatibility path for unscoped measurements.
- Preserve Latin spacing when loading bitmap CJK pages, skip control/emoji source requests, and retry failed font-upload batches before publishing metrics.
- Retire hidden/detached/replaced native input sessions, block unavailable focus targets, and roll back text-area edits when application listeners throw.
- Fix first-pass nested wrapping heights in flex and responsive grids; recognize every bundled emoji-atlas key, including keycaps and the previously omitted symbols.
- Reuse gallery previews across searches and ordinary breakpoint reflow, lazily construct visible previews, and retain rating/code-caption formatting.
- Add tree batch updates and exception recovery, cache visible tree labels and natural widths, reuse file-picker directory snapshots during searches, and size table text caches to the visible row window.
- Record the optimization scope, actual-GL regression checks and host performance observations in [PERFORMANCE_OPTIMIZATION_2026_12_06.md](docs/PERFORMANCE_OPTIMIZATION_2026_12_06.md).
- Add `UiCalendar` with 42 retained standard day buttons, date bounds, configurable week starts, keyboard focus navigation, range highlighting and repeat same-day activation callbacks.
- Add date-only `UiDateRangePicker` with inclusive endpoint drafts, explicit Confirm/Cancel, same-day intervals, cancellable atomic commits and focus-veto recovery.
- Add sequential `UiDockLayout` with repeated edges, remaining-rectangle allocation, non-consuming FILL overlays and width-aware retained measurements.
- Add `UiScaleBox` for fixed/natural design canvases with Fit/Fill/Stretch/None transforms, viewport clipping and correct inverse input coordinates; ordinary text pages should use native layouts.
- Expose `UiButton.fontSize` and `contentPadding` for compact standard controls while preserving all existing default sizes and insets.
- Add `UiTagInput` with a real single-line draft editor, removable standard buttons, IME protection, cancellable membership changes and retained wrapping measurements.
- Add keyed `UiCheckboxGroup` and `UiRadioGroup` with atomic cancellable values, disabled/read-only states and keyboard interaction.
- Add responsive `UiCard` heading/content/footer slots and `UiCollapse` for coordinated single/multiple accordion expansion.
- Add retained `UiBorderLayout`, spanning `UiGridLayout` and responsive shortest-column `UiMasonryLayout`.
- Add `UiSearchField` with a retained editor, standard clear/search buttons, exact-query submission and IME protection.
- Add `UiAvatarGroup` with original avatar actors, overlapping placement and an overflow action.
- Add retained `UiStateView` for content/loading/empty/error pages and an application-owned retry action.
- Add `UiAnchorLayout`, `UiConstrainedBox` and keyed `UiDeckLayout` for anchored geometry, bounded dimensions and input-isolated retained pages.
- Restore the text-edit snapshot before rethrowing listener failures, covering native IME updates and public clipboard edits as well as programmatic and keyboard input.
- Add `UiPasswordField` with a standard reveal action, retained selection, permanent password clipboard protections and automatic masking on blur, hiding, detachment and disable.
- Add generic `UiVirtualList<T>` with fixed-height pooled row actors, overscan, indexed scrolling, focus pinning and stale native-input isolation when recycling rows.
- Add `UiResponsiveLayout` for explicit width breakpoints with retained pages, cancellable switching and bounded retry behavior.
- Add `UiUniformGrid` for equal row/column cells, child size limits, aligned content and retained width-aware measurements.
- Add embeddable `UiCommandPalette` with stable command keys, cached token filtering, virtualized standard result buttons, IME-aware keyboard navigation and cancellable execution.
- Add `UiCascader` with virtualized hierarchical columns, compact level navigation and explicit standard Confirm/Cancel actions; browsing does not commit a value.
- Add retained `UiButtonBar` for adaptive horizontal/vertical action groups and `UiRadialLayout` for circular or arc placement of existing actors.
- Add generic `UiVirtualGrid<T>` with fixed-height pooled cards, responsive/fixed columns, row overscan, indexed scrolling, focus-preserving reflow and stale native-input isolation.
- Add searchable keyed `UiMultiSelect` with pooled standard option buttons, persistent draft selection across queries and explicit cancellable Confirm/Cancel transactions.
- Add retained `UiMultiSplitPane` with adjacent-only horizontal/vertical divider resizing, minimum/maximum bounds, keyboard controls and nested scroll gesture arbitration.
- Add retained `UiWeightedGrid` with explicit non-overlapping cells, row/column spans, independent track weights and width-aware wrapped measurement.
- Integrate English/Chinese gallery examples, JVM behavior tests and actual framebuffer/Stage input fixtures for all thirty additions, including 10,000-record list/grid galleries, 100,000-record list/grid fixtures and 10,000-command/option fixtures.

## 1.1.0 — 2026-12-05

### Components and layouts

- Add responsive `UiForm` and `UiFormItem` with required/custom validation, inline feedback, server errors and focus handling.
- Add `UiRangeSlider` with two stepped endpoints, cancellable changes and keyboard/touch support.
- Add `UiDropdown`, reusing `UiButton` and the existing action-menu overlay.
- Add responsive `UiDescriptions`, `UiStatistic` and `UiResult` for business details, metrics and result states.
- Add English/Chinese interactive gallery samples, behavior tests and actual GL regression fixtures for the new components. See [BUSINESS_COMPONENTS.md](docs/BUSINESS_COMPONENTS.md).
- Fix natural caption width for trailing-icon buttons and minimum-width constraints in gallery card headings and descriptions.
- Add `UiTreeSelect` with stable keyed hierarchy, virtualized tree navigation and explicit confirmation/cancellation.
- Add `UiTransfer` with keyed source/target membership, cancellable changes, independent virtualized scrolling and a stacked narrow layout.
- Add `UiFlexLayout`, `UiStackLayout` and `UiAspectRatio` for weighted rows/columns, layered content and ratio-preserving previews.

### Performance

- Retain bounded LRU font geometry and mixed-text runs; use absolute vertex positioning to avoid cumulative float drift.
- Retain document grapheme indexes for caret/word navigation and incrementally measure changed unwrapped text-area lines.
- Retain clipped table cells, tab metrics, chart-axis labels, picker captions and calendar cells; cache closed select widths and button ellipsis results.
- Cull timeline events/long descriptions and offscreen graph geometry conservatively, including transformed scroll ancestry.
- Stop redundant rendering requests from unchanged disabled states and persistent scrollbars while preserving active animations.
- Document measured before/after allocations, CPU work and exact pixel checks in [PERFORMANCE_1_1.md](docs/PERFORMANCE_1_1.md). Font rasterization and antialiasing settings are unchanged.

## 1.0.0 — 2026-12-05

First version of GdxUI, a self-drawn application UI framework for libGDX.

### Included

- Scene2D-based controls, layout and focus handling with shared light/dark themes, English/Chinese localization, UI scaling and reduced-motion support.
- Text fields and text areas with selection, clipboard editing, composition contracts, touch selection and platform input adapters.
- Color, date/time and file pickers with shared `UiButton` actions, consistent confirmation/cancellation layout, keyboard navigation and responsive popup layouts.
- Trees, tables, tabs, split panes, dialogs, toasts and application window layouts, plus charts, canvas, node graphs, flowcharts, workflows and mind maps.
- Optional code editor, CommonMark/GFM Markdown, desktop SVG and Android static SVG integrations.
- Incremental FreeType fonts, shared color emoji atlases and bounded rendering/layout caches.
- LWJGL3 native windows with self-drawn title bars and resize borders; Android input/window integration and a RoboVM/UIKit iOS input adapter.
- Nine separately consumable library modules, with Maven metadata, sources and Javadoc artifacts, for publication through JitPack under the `v1.0.0` tag.
- An interactive desktop/mobile showcase and reproducible unit, GL framebuffer and Android instrumentation fixtures.

### Platform scope

Desktop is the primary showcase target. Android has emulator/instrumentation coverage recorded in the platform and performance documents. Publishing `ui-ios` verifies Java compilation and packaging; native iOS execution still needs macOS/Xcode and device or simulator validation. GWT project descriptors are included, but the web toolchain and browser IME are separate integration work. SVG backends implement the documented subsets; chart widgets do not implement the complete ECharts API.

See [README.md](README.md) for dependency coordinates and setup, [docs/RELEASING.md](docs/RELEASING.md) for publication checks, and the linked component/platform QA documents for detailed validation scope.
