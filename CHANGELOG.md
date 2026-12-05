# Changelog

## Unreleased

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
