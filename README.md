# GdxUI

A self-drawn application UI toolkit for libGDX. GdxUI uses Scene2D for input routing, layout, scrolling and accessibility naming, while drawing its own controls, themes, surfaces, icons and keyboard feedback. It does not use libGDX's default widget styles or require Skin JSON files.

The runnable project is an interactive, responsive showcase. Nine reusable modules cover the core toolkit, code editor, incremental fonts, desktop and mobile platform integration, CommonMark/GFM parsing and SVG rendering. Library sources target Java 8; the release build uses JDK 17. See [CHANGELOG.md](CHANGELOG.md) for version 1.5.0 and [RELEASING.md](docs/RELEASING.md) for the publication process.

## Run the showcase

```powershell
.\gradlew.bat :lwjgl3:run -PdesktopOnly=true
```

The starter opens at a comfortable desktop size. Use the left navigation to explore components, the code editor, resizable layouts, theme studio and keyboard guide. Light/dark theme and reduced-motion preferences are saved locally. Click component samples to use them; sortable table headings, search, toggles, sliders, keyboard navigation, dialogs, toasts and the editor are functional.

## Add the library to an existing libGDX project

```gradle
repositories {
    google() // Android adapters and AndroidX, when used.
    mavenCentral()
    maven {
        url 'https://jitpack.io'
        metadataSources {
            mavenPom()
            artifact()
            ignoreGradleMetadataRedirection()
        }
    }
}

dependencies {
    implementation 'com.github.Lzt841.GdxUI:ui:v1.5.0'
    // Optional: themed, keyboard-ready host for gdx-code-editor.
    implementation 'com.github.Lzt841.GdxUI:ui-editor:v1.5.0'
    // Optional: self-rendered title bar controls for an undecorated LWJGL3 window.
    implementation 'com.github.Lzt841.GdxUI:ui-lwjgl3:v1.5.0'
}
```

When repositories are managed centrally, put the repository declarations in `dependencyResolutionManagement.repositories` in `settings.gradle`. The version includes the Git tag's `v` prefix. Select the modules required by each platform; adding every platform adapter to a shared module mixes incompatible platform dependencies.

Keep the `metadataSources` block: JitPack currently rewrites the source/Javadoc file names in generated Gradle module metadata. Reading the Maven POM avoids those incorrect documentation URLs. The main JAR/AAR files, source JARs and Javadoc JARs are published and verified separately. See [the release notes](https://github.com/Lzt841/GdxUI/releases/tag/v1.5.0) for the remote verification results.

| Artifact | Packaging | Purpose |
| --- | --- | --- |
| `com.github.Lzt841.GdxUI:ui:v1.5.0` | JAR | Core controls, themes, layout, charts, canvas, graph and text input contracts. |
| `com.github.Lzt841.GdxUI:ui-editor:v1.5.0` | JAR | Optional gdx-code-editor adapter. |
| `com.github.Lzt841.GdxUI:ui-freetype:v1.5.0` | JAR | Incremental glyph generation; add the target platform's FreeType natives. |
| `com.github.Lzt841.GdxUI:ui-lwjgl3:v1.5.0` | JAR | LWJGL3 native windows, custom window chrome and Windows caret bridge. |
| `com.github.Lzt841.GdxUI:ui-markdown-commonmark:v1.5.0` | JAR | CommonMark parser with GFM tables, strikethrough and task lists. |
| `com.github.Lzt841.GdxUI:ui-svg-batik:v1.5.0` | JAR | Desktop Batik SVG backend. |
| `com.github.Lzt841.GdxUI:ui-android:v1.5.0` | AAR | Android input composition, keyboard and window insets integration; API 21+. |
| `com.github.Lzt841.GdxUI:ui-svg-android:v1.5.0` | AAR | Android static SVG backend; API 21+. |
| `com.github.Lzt841.GdxUI:ui-ios:v1.5.0` | JAR | RoboVM/UIKit input composition, keyboard and safe area integration. |

Every adapter depends transitively on `ui`. `ui-editor` also exports the upstream `com.github.Lzt841:gdx-code-editor:v1.5.2` dependency. Core `ui` has only libGDX core as a runtime library dependency. All published library modules include sources and Javadoc artifacts. The showcase modules `core`, `lwjgl3`, `android`, `ios` and `html` are applications and are not library artifacts.

For source integration as Gradle subprojects, include the required library directories in `settings.gradle` and use `implementation project(':ui')` and other project dependencies. A separate local composite build can instead use `includeBuild(...)` with dependency substitution for the published coordinates.

### Desktop, Android and iOS dependencies

Add FreeType and native libraries to the platform launcher rather than a platform-independent shared module. Match the libGDX version to GdxUI's `1.14.0`:

```gradle
// LWJGL3 launcher build.gradle, alongside your existing libGDX backend setup.
dependencies {
    implementation 'com.github.Lzt841.GdxUI:ui-freetype:v1.5.0'
    implementation 'com.github.Lzt841.GdxUI:ui-lwjgl3:v1.5.0'
    runtimeOnly 'com.badlogicgames.gdx:gdx-platform:1.14.0:natives-desktop'
    runtimeOnly 'com.badlogicgames.gdx:gdx-freetype-platform:1.14.0:natives-desktop'
}
```

Call `com.lzt841.gdxui.freetype.UiFreeType.installDefault()` before constructing any `UiContext`. The desktop SVG backend is optional: add `com.github.Lzt841.GdxUI:ui-svg-batik:v1.5.0` to a desktop launcher when needed. The Markdown module can be used on desktop and Android; install `CommonMarkBackend.installDefault()` before creating Markdown controls.

```gradle
// Android launcher build.gradle, alongside your existing libGDX native-copy setup.
dependencies {
    implementation 'com.github.Lzt841.GdxUI:ui-android:v1.5.0'
    implementation 'com.github.Lzt841.GdxUI:ui-freetype:v1.5.0'
    // Optional:
    implementation 'com.github.Lzt841.GdxUI:ui-svg-android:v1.5.0'
    implementation 'com.github.Lzt841.GdxUI:ui-markdown-commonmark:v1.5.0'
    // Add each ABI that your application ships to its existing natives configuration.
    natives 'com.badlogicgames.gdx:gdx-platform:1.14.0:natives-arm64-v8a'
    natives 'com.badlogicgames.gdx:gdx-freetype-platform:1.14.0:natives-arm64-v8a'
}
```

The `natives` configuration above is supplied by the application's libGDX Android build. Copy its `.so` files into the matching ABI's `jniLibs` directory, as in this repository's [android/build.gradle](android/build.gradle); add the corresponding classifiers for other supported ABIs. The AAR adapters do not replace the libGDX Android backend or package the application's native libraries. Compile the application with Android SDK 35 or newer and configure its own desugaring as required by its shared Java dependencies. See [MOBILE_INPUT.md](docs/MOBILE_INPUT.md) to install `UiAndroidTextInputAdapter` and `UiAndroidWindow`, and [ui-svg-android/README.md](ui-svg-android/README.md) for the SVG subset.

```gradle
// RoboVM iOS launcher build.gradle, alongside your existing RoboVM plugin setup.
dependencies {
    implementation 'com.github.Lzt841.GdxUI:ui-ios:v1.5.0'
    implementation 'com.github.Lzt841.GdxUI:ui-freetype:v1.5.0'
    implementation 'com.badlogicgames.gdx:gdx-platform:1.14.0:natives-ios'
    implementation 'com.badlogicgames.gdx:gdx-freetype-platform:1.14.0:natives-ios'
}
```

`ui-ios` uses the libGDX MetalANGLE RoboVM backend and RoboVM `2.3.23`. Building a native iOS application still requires macOS, Xcode and the application's RoboVM configuration; publishing the Java adapter does not compile an IPA. Install `UiIosTextInputAdapter` after libGDX initialization and call `updateWindow()` from the render loop, as shown in [MOBILE_INPUT.md](docs/MOBILE_INPUT.md).

### Minimal application

```java
public final class MyApp extends UiApplication {
    @Override
    protected void build(UiContext ui, UiStage stage) {
        UiPanel panel = new UiPanel(ui);
        panel.setFillParent(true);

        UiTextField name = new UiTextField(ui, "Your name");
        UiButton save = new UiButton(ui, "Save", UiButton.Variant.PRIMARY);
        save.onClick(() -> ui.overlays().toast("Saved"));

        panel.add(name).width(260).height(38).padRight(12);
        panel.add(save);
        stage.addActor(panel);
    }
}
```

`UiApplication` owns a `UiContext` and `UiStage`, installs the input processor, updates and draws the stage, resizes its viewport and disposes owned resources. Subclasses compose the view in `build`. `UiStage` provides Tab/Shift+Tab focus traversal, keyboard focus rings, native cursors, wheel focus, Escape dismissal, Ctrl/Cmd shortcuts, and modal focus management.

### App-wide localization and scaling

`UiContext.localization()` is the shared message catalog. It contains English and Simplified Chinese defaults, supports runtime locale changes and application-provided catalogs, and falls back to English for missing messages:

```java
ui.setLocale("zh-CN");
String title = ui.tr("window.defaultTitle");
```

`ui.metrics().setUiScale(1.15f)` scales the `ScreenViewport` uniformly, including text, layout geometry and touch targets. `setFontScale(...)` adjusts all `UiFonts` measurement and draw calls separately. Use `ui.metrics().padding(...)`, `margin(...)` and `gap(...)` for application-authored layout spacing.

Short control transitions share `UiMotion` timings and settle independently of frame rate. `UiContext.setReducedMotion(true)` resolves those transitions immediately; determinate `UiProgressBar` values animate by default and can use `.animated(false)` when values are updated continuously.

## Included controls

`UiLabel`, `UiButton`, `UiTextField`, `UiTextArea`, `UiCheckbox`, `UiSwitch`, `UiRadioButton`, `UiSlider`, `UiNumberField`, `UiSelect`, `UiTabs`, `UiSegmentedControl`, `UiChip`, `UiAccordion`, `UiProgressBar`, `UiBadge`, `UiPanel`, `UiSeparator`, `UiScrollPane`, `UiTreeView`, `UiDataTable`, `UiSplitPane`, `UiColorPicker`, `UiFilePicker`, `UiDateTimePicker`, `UiBreadcrumb`, `UiPagination`, `UiAlert`, `UiAvatar`, `UiEmpty`, `UiSkeleton`, `UiSteps` and `UiTimeline` are built around `UiContext`. Numeric steppers are integrated into the input surface. Picker popovers support keyboard navigation, pointer capture and small viewports; nested scroll panes lock touch gestures to an axis and pass remaining movement to their parents. The tree view and data table provide themed scrollbars; the data table sorts and selects rows; `UiTreeView` can lazily display a filesystem folder. Custom controls can reuse the renderer, font and theme, and stock `Table` remains available as the layout engine.

See [COMPONENT_COVERAGE.md](docs/COMPONENT_COVERAGE.md) for a category-by-category inventory and possible follow-on components.

Version 1.1.0 adds `UiForm`, `UiFormItem`, `UiRangeSlider`, `UiDropdown`, `UiDescriptions`, `UiStatistic`, `UiResult`, `UiTreeSelect` and `UiTransfer`, plus `UiFlexLayout`, `UiStackLayout` and `UiAspectRatio`. These twelve additions share the existing theme, typography and input system. See [BUSINESS_COMPONENTS.md](docs/BUSINESS_COMPONENTS.md), [TREE_SELECT.md](docs/TREE_SELECT.md), [TRANSFER.md](docs/TRANSFER.md) and [LAYOUT_COMPONENTS.md](docs/LAYOUT_COMPONENTS.md) for APIs and boundaries.

Version 1.2.0 added thirty APIs: sixteen widgets and fourteen layouts. They remain included in the `v1.5.0` core library and interactive gallery. The sixth batch adds [UiCalendar](docs/CALENDAR.md), [UiDateRangePicker](docs/DATE_RANGE_PICKER.md), [UiDockLayout](docs/DOCK_LAYOUT.md) and [UiScaleBox](docs/SCALE_BOX.md). The calendar retains 42 standard date buttons; the date-only range picker previews endpoints and requires explicit confirmation. Standard buttons expose font size and content padding while preserving their existing defaults. Scale boxes are intended for design canvases and previews; use native responsive layouts for ordinary text pages to preserve font clarity. See [COMPONENT_EXPANSION.md](docs/COMPONENT_EXPANSION.md) for the full inventory and API guides, and [the 1.2 release verification](docs/RELEASE_1_2.md) for the prior release evidence.

Version 1.3.0 adds platform back navigation. `UiStage.back()` handles the top visible menu, dialog or picker popup, retires a native editor, then invokes the application callback. `UiAndroidBackHandler` connects Android hardware and predictive back to that same route on the render thread, with an Activity fallback for an unhandled action. See [MOBILE_INPUT.md](docs/MOBILE_INPUT.md) and [the 1.3 release verification](docs/RELEASE_1_3.md) for startup/text fixes, CI and remote dependency checks, and platform limits.

Version 1.5.0 shares FreeType texture pages for mixed Latin/CJK text and reflows only the affected paragraphs when editing wrapped text. See the [1.5.0 release notes](docs/RELEASE_1_5.md) for measurements and compatibility.

Version 1.4.0 reduces first-use Mono font work, reuses continuous monospace measurement for text-area wrapping, and hardens compact-window resize and split-pane input boundaries. See the [round ten](docs/PERFORMANCE_OPTIMIZATION_ROUND10_2026_12_08.md) and [round eleven](docs/PERFORMANCE_OPTIMIZATION_ROUND11_2026_12_08.md) performance records. Version 1.4.1 fixes retained gallery actions and direct bottom scrolling using lightweight catalog slots, and preserves the Maven directory hierarchy in downloadable library ZIPs. See the [1.4.1 verification record](docs/RELEASE_1_4_1.md) for checks and remaining platform limits.

The same release creates medium/monospace faces on first use and defers UI-owned Emoji atlas uploads through `UiContext.updateFonts()`. Custom render loops must call that method before Stage act/draw; `UiApplication` already does so. The first Emoji frame uses a lightweight placeholder and keeps the same layout width. A shared worker reads the index and decodes one pending image per renderer, while the render thread uploads ready textures within the CJK/Emoji page budget. Non-continuous rendering wakes when results are ready; disposal releases unfinished CPU resources without waiting. libGDX's GWT executor emulation remains synchronous. GL upload/wait stalls and device validation remain open; see [the latest startup measurements](docs/PERFORMANCE_OPTIMIZATION_ROUND7_2026_12_08.md).

The current interaction audit covers control cancellation, nested scrolling, live localization/200% typography, collection navigation, modal ownership, canvas/editor lifecycle and responsive picker behavior. The showcase includes explicit simulated-touch switches for text fields, text areas and trees. See [COMPONENT_EXPERIENCE_QA.md](docs/COMPONENT_EXPERIENCE_QA.md) for the implemented fixes, 381 passing unit tests, 260 new specialized GL captures and remaining device-validation scope.

The December 5 performance pass adds bounded font/geometry caches, shared renderer texture pages, offscreen culling without scroll relayout, retained graph/editor layouts, coalesced Android IME updates, and elapsed-time long presses during slow frames. The same desktop/Android EGL fixture reduces draw calls from 393 to 40 with identical visible pixels when culling is enabled. This pass passed 449 JVM tests, 26 Android instrumentation tests and 486 interaction captures; see [UI_PERFORMANCE.md](docs/UI_PERFORMANCE.md) for counters, cache budgets, logs, reproduction and physical-device validation limits.

The 1.1 performance review additionally retains glyph geometry, grapheme indexes, changed text-area line measurements, table captions, axis labels and timeline offsets, and conservatively culls graph/timeline content. The controlled desktop table workload reduced steady-frame allocation from 770611 bytes to zero; those measurements are workload-specific. See [PERFORMANCE_1_1.md](docs/PERFORMANCE_1_1.md) for reproducible comparisons, remaining allocations and platform-validation limits.

The subsequent [allocation-profile review](docs/PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md) removes repeated regional-locale conversion from steady caption lookup, narrows progressive command/option queries from previous matches when safe, and reduces first-use emoji-index parsing. It includes optional JFR capture and documents remaining allocations inside the external code-editor dependency.

The [third performance pass](docs/PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md) adds scatter-axis caption retention, deduplicates FreeType starter characters, and measures first-use startup phases in separate GL processes. File pickers can explicitly use an application-owned read executor for directories, roots and breadcrumbs; the desktop gallery enables it with bounded workers. See [FILE_PICKER_ASYNC.md](docs/FILE_PICKER_ASYNC.md) for threading, cancellation and retry behavior. First-CJK native initialization and physical mobile validation remain open.

The [fourth performance pass](docs/PERFORMANCE_OPTIMIZATION_ROUND4_2026_12_07.md) limits wide-table text work to visible columns, shares immutable query snapshots and reuses equivalent filters. The 256-column desktop fixture retains identical pixels while reducing screen-external text work; first large queries remain synchronous. Unknown emoji share the existing procedural artwork with bounded cluster lookups and safe standalone-asset retirement; see [EMOJI_RESIDENCY.md](docs/EMOJI_RESIDENCY.md) for resource counters and limits. Repeated startup probes now report thread CPU alongside wall time, and still expose significant first-use work.

The [fifth performance pass](docs/PERFORMANCE_OPTIMIZATION_ROUND5_2026_12_07.md) uses startup stack profiles to remove repeated whole-paragraph grapheme indexing from line wrapping, preserving exact line results and the existing font settings. It reduces query index allocation, records both gains and slower query cases, and fixes transformed table row reveal plus inconsistent nested scroll matrices. Scroll panes now retain their required drawing transform even when callers request `setTransform(false)`; ordinary structural groups can still disable transforms. The report includes saved-class comparisons, real GL interaction checks and the remaining startup/search costs.

The [tenth performance pass](docs/PERFORMANCE_OPTIMIZATION_ROUND10_2026_12_08.md) trims first-use Mono font generation, defers the face request to the render-thread update path, and builds only the first visible component-gallery row before the first draw. Later gallery cards are appended in bounded batches as the viewport approaches the catalog end; real GL probes confirm complete desktop and phone-sized catalog scrolling. The remaining synchronous content-build cost and device-specific window/driver startup limits are recorded in the report.

`ChartView` includes line, area, bar, stacked bar, pie, donut, scatter, radar, gauge, funnel, heatmap, candlestick and box plot views, with theme-aware axes, legends and pointer inspection. These are thirteen dashboard chart families, not the complete ECharts API or example catalog. `UiCanvas`, `UiNodeGraph`, `UiFlowChart`, `UiWorkflow` and `UiMindMap` provide canvas navigation, node editing, connection previews, selection alignment and distribution, and basic workflow and mind-map editing. Desktop zoom uses Ctrl/Cmd+wheel while ordinary wheel movement remains available to enclosing scroll panes; touch surfaces support pinch zoom. See [GRAPH_CANVAS.md](docs/GRAPH_CANVAS.md), [SVG.md](docs/SVG.md) and [MARKDOWN.md](docs/MARKDOWN.md) for API details and explicit feature boundaries.

The dialog and toast service is available as `ui.overlays()`. For example:

```java
ui.overlays().confirm("Publish?", "This makes the project available to your team.", "Publish",
    () -> publish());
ui.overlays().toast("Changes saved");
```

## Editor integration

`UiCodeEditor` wraps the upstream `com.lzt841.editor.CodeEditor` and supplies themed file/status bars, independent monospace metrics, Java/Kotlin/JavaScript/Python/JSON/XML highlighting, bracket editing, word wrapping, keyboard-ready undo/redo, and find/replace. Save it via `onSave(...)` and call `markSaved()` only once persistence succeeds. Use `getEditor()` for the upstream editor API and dispose the adapter before its owning `UiContext`.

The adapter is isolated in `:ui-editor`, so applications that do not need an IDE-like surface can keep the core dependency small. `:ui-lwjgl3` is also optional and adds native title-bar actions without pulling LWJGL3 into the core UI module. The upstream editor is Apache-2.0 licensed. GdxUI's Inter, JetBrains Mono and Noto Sans SC resources are distributed under their included SIL Open Font License notices.

## Desktop windowing

Use `UiWindows.open(...)` with the optional `UiLwjgl3WindowHost` to create independent operating-system windows with GdxUI-rendered title bars and resize grips. Platforms without a native host fall back to a modal dialog. `UiDesktop` remains available for intentional in-app MDI layouts. See [WINDOWS.md](docs/WINDOWS.md) for setup and limitations.

## Typography, input and platform behavior

The desktop launcher installs `UiFreeType.installDefault()` **before creating any `UiContext`**. This selects runtime, per-code-point glyph generation from Inter, JetBrains Mono and Noto Sans SC TTF sources. The large Noto source is opened only when text contains a glyph missing from its Latin face. Chinese text is requested from the actual document or input value, queued, generated in bounded batches and uploaded to growing atlas pages. There is no predeclared Chinese UI string used as a font repertoire. Dynamic glyphs use 32px source rasters, close to the bundled atlas scale, to limit minification at common UI sizes; glyph atlases use linear filtering without mipmaps. A slight grayscale edge-coverage adjustment softens stair-stepping while preserving the full-resolution atlas. A 2px transparent gap protects neighboring glyphs during linear sampling while keeping incremental atlas pages compact. Glyph quads retain fractional positioning and dimensions.

For another desktop/mobile launcher, add `implementation project(':ui-freetype')`, the appropriate `gdx-freetype-platform` natives, and call `UiFreeType.installDefault()` before constructing UI resources. `ui.fonts().maxGlyphsPerUpdate` controls the per-update glyph budget (default eight); `pendingGlyphCount()` exposes pending work. The provider currently covers BMP code points present in its source fonts, not supplementary-plane CJK or color emoji. The core-only fallback can lazily load bundled bitmap glyph pages and is useful where FreeType is unavailable; it does not generate new glyphs from TTF. Applications can also supply a `UiFontProvider`, or use `new UiFonts(BitmapFont regular, BitmapFont medium, BitmapFont mono, float referenceSize, boolean ownsFonts)` for explicit font ownership.

Incremental delivery now keeps unrelated text geometry intact. Custom `Layout` controls can measure with `fonts.width(this, text, size)` (also `mediumWidth`, `monoWidth` and `advance` variants) to reflow only their ancestor branch when missing glyphs arrive. Use the owner overload with `null` only for draw-time measurements that cannot affect preferred sizes; the original overloads preserve conservative automatic layout refresh. `textGeneration(text)` provides a bounded caption-specific revision for retained text measurements; `generation()` remains the collection-wide revision. Custom providers must append atlas pages and preserve existing glyph metrics/UVs and textures until disposal. See [the optimization report](docs/PERFORMANCE_OPTIMIZATION_2026_12_06.md) for validation and remaining startup/platform limits.

`UiTextField` and `UiTextArea` draw their own selection and caret. On libGDX 1.14.0 Android and RoboVM/iOS backends, `requestNativeInput()` uses `NativeInputConfiguration` and `TextInputWrapper` to open the backend-managed native editor and keyboard. Those backends synchronize the final text and caret when the native editor closes; the core wrapper does not expose live marked-text updates or a reliable native cancel callback. This native editor is separate from the custom Scene2D control. Desktop and other backends use `Gdx.input.getTextInput`, which is a platform dialog where implemented. The GWT 1.14.0 `openTextInputField` implementation is empty; web editing therefore uses browser keyboard events and libGDX `keyTyped` input, not that native-field path. Actual browser IME behavior depends on the GWT/browser integration.

The Android showcase installs the dedicated `UiAndroidTextInputAdapter` and `UiAndroidWindow`, providing live native editing/composition and window insets while GdxUI draws the visible text and controls. Its SVG & Markdown page uses `:ui-svg-android` and `:ui-markdown-commonmark`. The static Android vector backend's supported subset is documented in [ui-svg-android/README.md](ui-svg-android/README.md); mobile input setup, validation and remaining keyboard scope are in [MOBILE_INPUT.md](docs/MOBILE_INPUT.md).

Applications can provide a platform bridge through `ui.setTextInputAdapter(...)`. Implement `UiTextInputAdapter` to open/focus a native editor, mirror its value and UTF-16 selection through `Session.update(...)`, signal `submit()` or `cancel()` when available, and use `updateCaret(owner, bounds)` to track the insertion point. Desktop windows install `UiLwjgl3TextInputAdapter`; on Windows it reports the focused field, area or code-editor caret to IMM candidate/composition positioning functions. Modern TSF input methods can choose their own placement, and this bridge does not provide live marked-text composition. A successful native call is not a guarantee about every IME's candidate window. macOS/Linux still need their own native caret integration.

On mobile, `UiContext` observes the soft-keyboard height and scrolls ancestor `ScrollPane`s to keep the focused caret visible; controls outside a scroll pane cannot be repositioned without changing the app's layout. The portable `GdxTextInputAdapter` is the core default; Android/iOS/Web integrations can replace it when they need live IME composition or reliable cancellation. Widgets also support direct Scene2D key events, Unicode surrogate pairs, clipboard shortcuts, click/drag selection, double-click word selection and touch long-press selection. Desktop narrow-viewport screenshots and injected Scene2D gestures are regression evidence, not Android/iOS device or system-IME certification.

The controls, theme and editor adapter are shared Java code. Desktop is the primary, verified target for this showcase. The GWT descriptor is present; the GWT toolchain is separate. This generated project originally included Android, iOS, web and GLTF sample modules, but the gallery targets the desktop experience and the current core module no longer depends on the GLTF example libraries.

## Build and checks

```powershell
.\gradlew.bat :ui:test :ui-editor:test :ui-freetype:test :ui-markdown-commonmark:test :ui-svg-batik:test :ui-lwjgl3:test -PdesktopOnly=true
.\gradlew.bat :lwjgl3:classes -PdesktopOnly=true
.\gradlew.bat :lwjgl3:visualQa :lwjgl3:visualQaTouch -PdesktopOnly=true
.\gradlew.bat -I tools/svg-vector-qa.gradle :lwjgl3:svgVectorQa -PdesktopOnly=true
.\gradlew.bat -I tools/markdown-svg-qa.gradle :lwjgl3:markdownSvgQa -PdesktopOnly=true
```

`-PdesktopOnly=true` avoids configuring Android/Robovm/GWT plugins for a fast desktop/library build. Omitting it includes the generated platform projects as before. Library assets in `ui/src/main/resources/gdxui` are synchronized into `assets/gdxui` and the shared asset list before builds, so they are available on desktop and Android.

For a complete library publication without configuring the showcase applications, use JDK 17 and an Android SDK containing platform 35:

```powershell
.\gradlew.bat publishToMavenLocal -PlibraryOnly=true `
  '-Pgroup=com.github.Lzt841.GdxUI' '-Pversion=v1.5.0' --max-workers=1
```

This builds all nine libraries, including the two release AARs and the RoboVM Java adapter. JitPack runs the checked-in release configuration for the Git tag. Publication and dependency resolution must succeed before a release is considered available; see [RELEASING.md](docs/RELEASING.md).

Run Gradle verification tasks sequentially against this workspace. The visual fixtures capture actual GL framebuffers into `build/visual-qa`, including open controls and independent native windows. `tools/visual_gallery.py` builds a searchable local `index.html` from those PNGs. See [VISUAL_QA.md](docs/VISUAL_QA.md) for the current run and verification limits.
