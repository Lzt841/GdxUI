# Changelog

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
