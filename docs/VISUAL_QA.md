# Visual and interaction QA

The project captures actual OpenGL framebuffers from the widgets and windows it runs. It does not use image mockups or OS-level mouse automation.

## Touch caret and selection handles

```powershell
.\gradlew.bat -I tools/touch-text-selection-qa.gradle :lwjgl3:touchTextSelectionQa -PdesktopOnly=true --console=plain --max-workers=1
```

Runs actual Stage gestures in 900×800, 390×844 and 320×640 framebuffers, in both themes. It verifies insertion and directional selection handles, grab offsets, held-edge autoscroll, whole emoji graphemes, preservation of an existing selection during a subsequent hold, and automatic floating actions on release. It includes 200% typography, selections with both endpoints scrolled out, and copying from an editor in a modal without dismissing it or transferring keyboard focus. Captures and assertions are under `build/visual-qa/touch-text-selection/<size>/`. See [touch text editing](TOUCH_TEXT_EDITING.md) for the interaction contract and the device-validation boundary.

## Mobile safe areas and native input

```powershell
.\gradlew.bat -I tools/mobile-input-qa.gradle :lwjgl3:mobileInputQa -PdesktopOnly=true --console=plain --max-workers=1
```

The mobile GL fixture passed **40 captures** at 390×844/320×640, in both themes. It checks surface-pixel safe insets, independent device density and user scaling, secure password masking/reveal, directed selection, composition underlines, changing keyboard overlap, nested scrolling, complete single-line editor avoidance, responsive touch toolbars, modal layout and full-window scrims. Its shaded regions are explicitly labelled geometry tests; they do not represent an Android/iOS system keyboard. All 40 captures were reviewed in the generated contact sheets, including the enlarged narrow dialog and its wrapped Chinese text.

The December 4 mobile pass also reran **402 unit tests**, **144 touch-selection captures** and **108 picker/input captures**, with zero failures/errors/skips. Android debug app/test APK packaging and both iOS Java compile tasks passed in the same serial run. The build log is `build/mobile-final-qa.log`; per-fixture assertions and manifests are under `build/visual-qa/mobile-input/`, `touch-text-selection/` and `picker-input-experience/`.

Native Android `Editable`/`InputConnection` tests and actual device screenshots are documented separately in [mobile input integration and results](MOBILE_INPUT.md). iOS Java compilation is not an iOS runtime or device test.

## Desktop gallery and native windows

```powershell
.\gradlew.bat :lwjgl3:visualQa -PdesktopOnly=true --console=plain
```

The desktop fixture captures light and dark versions of the component gallery, all 13 chart families, the node graph, flowchart, canvas, editor, document preview, open pickers and dialogs. Graph-page captures assert that the canvas, mode tabs and project action fit horizontally in the viewport, including after glyphs settle. Use `-PvisualQaWidth=900 -PvisualQaHeight=960` to exercise the compact desktop shell. It also creates two hidden real GLFW child windows, resizes them, verifies their resulting dimensions and captures both sizes. The resize scenario verifies the lower-right pointer path; the other resize edges are covered by pure geometry and edge-hit tests.

## Narrow gallery viewport

```powershell
.\gradlew.bat :lwjgl3:visualQaTouch -PdesktopOnly=true --console=plain
```

This renders the same full gallery in a 390×844 desktop framebuffer, in both themes. It is a narrow-layout regression check, not a mobile OS or device test.

The program-injected interaction fixture runs the picker and touch behavior at two very small logical viewports:

```powershell
.\gradlew.bat -I tools/touch-interaction-qa.gradle :lwjgl3:touchInteractionQa -PdesktopOnly=true --console=plain
```

It emits 240×240 and 320×480 light/dark screenshots and checks Scene2D touch/key events for horizontally scrolling tabs, dropdown drag scrolling and selection, picker navigation, cancel/close behavior, popup clipping and full-size touch targets. Passing these assertions does not establish actual Android/iOS soft-keyboard or touchscreen behavior.

Picker button layout and confirmation behavior have a focused fixture:

```powershell
.\gradlew.bat -I tools/picker-buttons-qa.gradle :lwjgl3:pickerButtonsQa -PdesktopOnly=true --console=plain
```

It runs 800×640, 240×240 and 320×480 serially, with English/Chinese captions and both themes. The fixture checks real `UiButton` actions, shared footer alignment, Tab/Shift+Tab traversal, keyboard cancellation, month/year drafts, second precision and file view/save/open/directory actions through Stage input. At 160% text size it verifies that complete English/Chinese footer captions fit and that auxiliary actions move to a separate row when needed, keeping the same spacing. Live changes from 100% to 200% and back verify that the focused action and its keyboard focus feedback remain visible when the footer changes rows. It also tests releasing a partially clipped button outside the visible popup. Screenshots and `interaction-report.txt` are saved under `build/visual-qa/picker-buttons/<size>/`.

## SVG and Markdown

```powershell
.\gradlew.bat -I tools/svg-vector-qa.gradle :lwjgl3:svgVectorQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/markdown-svg-qa.gradle :lwjgl3:markdownSvgQa -PdesktopOnly=true --console=plain
```

Each command renders its actual GL fixtures into `build/visual-qa/svg-vector` or `build/visual-qa/markdown-svg`, including vector timeline frames, clipping, text following the vector actor, CJK generation, document scrolling and cache clearing.

## Graph editing and chart motion

```powershell
.\gradlew.bat -I tools/graph-editing-qa.gradle :lwjgl3:graphEditingQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/mindmap-branch-qa.gradle :lwjgl3:mindMapBranchQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/markdown-update-qa.gradle :lwjgl3:markdownUpdateQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/chart-animation-qa.gradle :lwjgl3:chartAnimationQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/chart-motion-qa.gradle :lwjgl3:chartMotionQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/renderer-performance-qa.gradle :lwjgl3:rendererPerformanceQa -PdesktopOnly=true --console=plain
```

The graph fixture produces 104 light/dark captures at 1000×720 and 360×640. It sends Scene2D events to open and commit real node/edge editors, undo/redo, drag connection ports, resize a node, select a region, pan over a node, create/edit a mind-map child with Tab, and open a touch long-press menu. It also drags both Bézier controls and the curve midpoint, checks anchored ports, resets through the real context menu, and verifies read-only protection. Workflow conditions are checked for overlapping chips/steps; an actual click on the displaced chip selects the correct transition, opens its editor, commits a Chinese label and verifies undo/redo. Reports live below `build/visual-qa/editing/`. The narrow gallery additionally checks that collapsed editor tools neither intercept canvas gestures nor push the whole canvas outside the initial viewport, and captures their expanded state.

The dedicated mind-map branch fixture produces 88 captures at those same two sizes. It records live CHILD/BEFORE/AFTER targets, commits reparent/order edits, verifies keyboard hierarchy commands, menu root conversion, atomic history, policy rejection/recheck, cycle rejection and pinch cancellation. It waits for incremental CJK glyph/page queues to settle and checks model, selection, pixel changes and visible bounds. Reports live under `build/visual-qa/mindmap-branches/`.

The Markdown update fixture exercises exact block reuse above a 2,400-line code block, application-supplied background parsing, stale results and error preservation, normal/160% typography, 5,000 list items and 5,000 table rows at the bottom viewport, medium-font header measurement, local image cache release and deferred image refresh/ownership. It captures 900×800 and 360×640 light/dark images under `build/visual-qa/markdown-update/`. Generated image input assets in its `fixtures/` subfolders are explicitly excluded from the screenshot review index.

The deterministic chart fixture advances `Stage.act(1/60)` and captures seven states for each of the 13 types: entry start/middle/settled, data-update middle/settled, legend transition and hover. Its assertions include actual plot pixel differences, intermediate geometry, source data preservation, disabled/reduced motion, and separate grouped-financial-series hit targets. `build/visual-qa/chart-animation/animation-report.txt` records the results.

The continuous BAR fixture saves 120 actual 800×540 framebuffers at 30 fps, covering four seconds of entry, data update, a Stage legend click and Stage hover. Source values and visibility are checked for every frame. `frames.json` records the phase/time and plot hash. The gallery script encodes these frames to `chart-motion/chart-motion.gif` using a common palette; it does not paint or interpolate frames. Original PNGs and the frame index remain available for inspection.

The renderer fixture scrolls 2,400 code lines while animating one SVG shape among 240 static paths, plus a separate fill/opacity-only scene. It asserts zero full Markdown relayouts, no static vector recording/upload churn, zero paint-only geometry uploads and stable GPU Mesh identities during 140 steady scrolling frames. CPU timings exclude screenshot encoding, are local diagnostics, and do not establish device FPS. The report distinguishes cheap timeline scheduling from the full application render; lazy SVG sampling occurs inside the latter.

The results and remaining scope for the December 3–4, 2026 pass are recorded in [EDITING_RENDERING_QA.md](EDITING_RENDERING_QA.md).

## Shared component behavior, typography and lifecycle

```powershell
.\gradlew.bat -I tools/component-experience-qa.gradle :lwjgl3:componentExperienceQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/component-lifecycle-qa.gradle :lwjgl3:componentLifecycleQa -PdesktopOnly=true --console=plain
.\gradlew.bat -I tools/picker-input-experience-qa.gradle :lwjgl3:pickerInputExperienceQa -PdesktopOnly=true --console=plain
```

These three fixtures produce **260 actual GL captures**: 112 shared-control states at 900×800/390×844, 40 canvas/editor lifecycle states at 900×800/320×640, and 108 input/picker states at 900×800/390×844, all in both themes. They exercise keyboard/pointer cancellation, disabled focus subtrees, live language and 200% font changes, data-table and tree navigation, menu End/reveal, dialog/menu ownership, modal wheel blocking, wrapped notifications, resize-safe avatars, touch selection handles, partial nested-scroll handoff, file grid keyboard navigation and complete RGBA palette editing.

Screenshot review found and fixed shared vertical `scrollTo` coordinate conversion, width-dependent wrapped-height invalidation and offscreen text-selection handles. The latter includes actual framebuffer comparison: clearing a scrolled-out selection must change zero pixels outside the editor, and hidden handles must have no hit target. The input fixture's filesystem is in memory. Desktop and narrow gallery runs also click the actual single-line, multiline and tree simulated-touch controls; the tree's expand/collapse actions are checked with their visible results.

The December 4 pass finished with **381 unit tests, zero failures/errors/skips**, alongside the gallery, native-window, graph, chart-animation, Markdown-selection and renderer regressions. Reproduction commands, category-by-category changes, screenshot counts and remaining device scope are recorded in [COMPONENT_EXPERIENCE_QA.md](COMPONENT_EXPERIENCE_QA.md).

### Markdown mouse and touch selection

```powershell
.\gradlew.bat -I tools/markdown-selection-qa.gradle :lwjgl3:markdownSelectionQa -PdesktopOnly=true --console=plain
```

This runs real GL/Stage fixtures at 900×800 and 360×640, with 28 states in each theme (**112 captures**). It checks rendered plain-text copying, forward/reverse/Shift selection, word/paragraph gestures, CJK/emoji caret boundaries, repeated-block cache offsets, list/table/code ranges, right-click actions, touch long press/handles/crossing/toolbar, nested edge scrolling, source replacement and selected long-document scroll caching. Width reflow at 160% font size checks both the visible first row and reachable final row, covering the scroll-pane height defect found during screenshot inspection. Reports and capture manifests are under `build/visual-qa/markdown-selection/`.

The showcase's actual Select all, Copy and simulated-touch switch are also exercised by both gallery tasks. Full results and remaining device-validation scope are in [MARKDOWN_SELECTION_QA.md](MARKDOWN_SELECTION_QA.md).

## Review the captures

The December 5 performance pass uses the same 48-card scene on desktop GL and Android EGL. Both runs check six light/dark viewport frames against culling disabled, assert identical pixels, and record 90 scrolling frames without pane relayout or rounded-geometry rebuild. Reports and original captures are in `ui-performance/` and `android-ui-performance/`. The latter contains actual Android EGL framebuffer captures, without synthetic system bars or keyboards. Six additional graph/editor states are under `complex-component-performance/`; each checks 120 steady frames and direct public-model edits. The four `ui-touch-latency/` frames verify elapsed-time long presses after a 650ms stall with only one 1/60s act step. See [UI_PERFORMANCE.md](UI_PERFORMANCE.md) for measured counts, the 449 JVM / 26 Android test results, and remaining device scope.

```powershell
$py = 'C:\Program Files\WindowsApps\OpenAI.CodexPrimaryRuntime.v26-1201-1055-0_26.1201.1055.0_x64__3k8sg7r9htsxt\dependencies\python\python.exe'
& $py tools/visual_gallery.py
```

Open `build/visual-qa/index.html` to filter and inspect original captures. Contact sheets are split into pages so their full content remains readable. Failed diagnostic PNGs and generated contact sheets are excluded from accepted capture indexing. The dedicated `rounded-corners.png` captures exercise small controls, pill tracks, circles, thick outlines, low radii and large surfaces in both themes.

Run Gradle checks sequentially in a shared checkout. The fixture tasks share build outputs and screenshot destinations, so separate concurrent builds may invalidate their evidence.

On memory-constrained Windows hosts, the verified continuation used `--max-workers=1` and `'-Dorg.gradle.jvmargs=-Xms96m -Xmx512m -XX:ActiveProcessorCount=2 -XX:ReservedCodeCacheSize=96m -Dfile.encoding=UTF-8'` to limit the build JVM. This does not change rendering or test assertions.
