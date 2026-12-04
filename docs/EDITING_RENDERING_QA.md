# Editing and renderer verification — December 3–4, 2026

This record distinguishes the initial editing/animation pass from its structural-editing and renderer continuation. The code and screenshots can be reproduced with the commands in [VISUAL_QA.md](VISUAL_QA.md). All Gradle/GL runs were serialized in the shared workspace.

## Implemented behavior

- Node graph and flowchart: desktop blank-drag selection, Space/middle-button navigation, touch pan/pinch and long-press commands, four-sided connection ports, selected-node resize, node/edge property editing, copy/paste/duplicate/delete and undo/redo. Read-only editing retains navigation, selection and copying. Flowchart layout/insertion participates in the same history transaction.
- Workflow: editable steps and transition labels, transition selection/deletion, node-type creation, connect/layout/history commands, custom property-editor hooks, and retained execution/validation functions.
- Mind map: Tab adds and immediately edits a child; Enter adds and edits the next sibling. Branch movement includes descendants once, copy/paste uses a snapshot, and duplicate/undo/redo/selection survive ordinary editing and canceled pinch gestures. Ctrl+Tab leaves the editor focus.
- Text in shapes uses safe content bounds, real font baselines and grapheme-safe fitting. Bounded node-graph edge labels avoid all nodes; detached labels have a leader to the routed curve. When no safe placement exists, the editable label stays in the model instead of painting over nodes.
- Thirteen chart types have entry, data-update, visibility/removal and hover transitions. Render snapshots preserve application-owned values. Interrupted animation starts from displayed data. Financial multi-series charts occupy separate category slots and reflow as visibility changes.
- Markdown scans grapheme boundaries once per span, reuses token measurements during reflow, combines adjacent same-span text into line runs, and draws only visible cached lines. Reassigning identical text is a no-op.
- Desktop vector SVG caches unchanged scene branches, CPU tessellations and GPU path geometry; timeline changes are sampled when needed. Raster SVG resizing reuses its image until the new size settles rather than rerasterizing each intermediate layout size.
- The mobile graph gallery gives the canvas priority, with expandable editing/view tools. Collapsed accordion controls are excluded from hit testing and keyboard traversal. Existing desktop toolbar layout is retained.

API usage and customization boundaries are in [GRAPH_CANVAS.md](GRAPH_CANVAS.md), [CHARTS.md](CHARTS.md), [MARKDOWN.md](MARKDOWN.md) and [SVG.md](SVG.md).

## Continuation: structural editing and renderer updates

- Mind-map branch dragging now previews child adoption or before/after insertion, with matching insertion axes for both layouts. A complete drag is one undo entry; cancellation and pinch takeover restore the original state. Multi-selection moves topmost branches in tree order, rejects cycles and rechecks custom policies on release. Promote, indent, reorder and make-root commands are available through menus, keyboard and gallery controls. Model-change and branch-move hooks support application persistence and custom rules.
- Node graphs and inherited flowcharts expose two independent Bézier control handles plus a curve-offset midpoint. Drawing, edge hit testing and handles use the same route; endpoint ports remain anchored. Custom paths survive history, copying and framing. Reset is available through the real context menu and gallery; read-only changes and canceled gestures cannot leave partial path edits.
- Screenshot review also found overlapping workflow decision labels. Transition chips now avoid every step and earlier chips inside the canvas viewport, with curve leaders for detached labels. Per-frame obstacle data is reused and previous label positions are cleared, avoiding stale reservations after moving or editing. Labels with no safe visible position remain in the editable model. The gallery checks label/label and label/step intersections and viewport bounds.
- Markdown can parse a replacement source through an application-supplied executor while keeping the previous successful document usable. Worker results are immutable CPU snapshots; Stage.act applies only the latest successful request. Stale, failed and disposed-view results cannot replace the display. Exact semantic block identities reuse unchanged wrapped blocks when metrics and width remain compatible.
- Markdown global font scaling now participates in line boxes, baselines, inline-code padding, list markers and table geometry. Table headers are measured with their actual medium face. Lists and tables binary-search their first visible row instead of scanning every preceding item. Deferred image refresh, internal texture release and external texture ownership have dedicated regressions.
- SVG paint-only animation reuses full-path tessellation and stable GPU Mesh objects. Geometric animation updates existing buffers and expands their capacity as needed. Curve tolerance uses maximum screen-space stretch, including nonuniform scaling, rotation and shear. Repeated failed timeline samples remain errors rather than exposing partially recorded scenes; valid seeks can recover.
- The gallery exposes hierarchy/path commands while preserving its expandable touch tools. Actual screenshot inspection found that a fixed-width mind-map help cell pushed the entire 900-pixel page outside the viewport. Graph, mind-map and workflow help cells now shrink/wrap; the two mobile mind-map selects can shrink as well. The gallery fixture now asserts horizontal bounds for graph canvases, tabs and the project action before capture.

### Verified continuation results

| Fixture | Result |
| --- | --- |
| Unit tests (`ui`, SVG Batik, CommonMark adapter, editor) | **281 tests (251 + 19 + 6 + 5), zero failures/errors**; final Gradle command exited successfully |
| Graph editing | **104** real GL captures at 1000×720 / 360×640, light/dark; includes control-point/midpoint gestures, reset, cancellation, read-only assertions and displaced workflow-condition chip selection/edit/undo/redo |
| Mind-map branch editing | **88** real GL captures and **2,036 assertions**, zero failures; mouse/touch paths, both layouts, live previews, history, cycle/policy rejection and cancellation |
| Markdown updates | **64** real GL captures at 900×800 / 360×640, light/dark; worker handoff, block reuse, error preservation, normal/160% typography, 5,000-item list/table culling and image ownership |
| Desktop gallery | **146** captures at 900×960 plus **four** actual independent GLFW-window captures; regenerated after the toolbar fix, including horizontal-overflow assertions |
| Narrow gallery | **150** captures at 390×844; regenerated after the toolbar fix |
| Direct-vector / Markdown-SVG fixtures | **Four + four** GL captures; both final tasks exited successfully |
| Renderer workload | **Three** captures; 140 scrolling frames with zero full Markdown reflows, 140 moving-leaf uploads, **zero paint-only geometry uploads**, stable Mesh identities |

These commands produced or regenerated **567 distinct framebuffer capture paths** in the continuation. The index also retains older fixtures; its total is not a count of this pass. Representative new editing, desktop/narrow gallery, scaled-text, long-table, image and vector captures were opened for visual inspection. This is not a claim that every indexed historical image was manually reviewed again.

Final unit/gallery log: `build/continuation-workflow-final.log`. Other fixture logs: `build/graph-path-workflow-final-qa.log`, `build/mindmap-branch-qa.log`, `build/markdown-update-final-qa.log`, `build/renderer-continuation-qa.log` and `build/continuation-document-fixtures.log`. Per-fixture text reports remain alongside captures. Build JVM resources were reduced after a native-memory allocation failure; the final verification commands completed successfully. The application's existing running demo was left running.

At the bottom of the 5,000-item fixtures, visible-range iteration inspected 28 list items / 19 table rows on desktop and 22 / 15 on the phone-size viewport, including overscan. Inserting a heading above 2,400 code lines reused the three unchanged blocks and laid out only the inserted heading. These are correctness/culling checks, not universal timing thresholds.

### Local continuation performance sample

On Java 17, the 123,748-UTF-16-unit / 2,400-code-line document's last full layout took **27.664 ms**. The subsequent 140 scrolling frames performed zero full document reflows. Full application render CPU time was **6.712 ms median / 10.402 ms p95**, excluding PNG encoding. This workload includes an additional paint/opacity-only SVG scene, so it is not an equivalent timing comparison against the initial pass. Paint-only geometry uploads were zero and both SVG scenes retained their Mesh object identities. These measurements describe this machine and bounded workload, not mobile FPS.

## Initial-pass regression results (retained evidence)

| Fixture | Result |
| --- | --- |
| Unit tests (`ui`, SVG Batik, CommonMark adapter, editor) | 223 tests (198 + 14 + 6 + 5); zero failures/errors in the final pass |
| Graph editing | 52 real GL captures, both themes and desktop/phone sizes; zero failures |
| Chart animation | 91 real GL captures; 657 assertions, zero failures |
| Continuous BAR animation | 120 real GL frames / 4 seconds; source checks on all frames, 45 intermediate-state observations, 63 differing adjacent plot frames |
| Desktop gallery | 146 captures at 900×960 and four independent GLFW-window captures |
| Narrow gallery | 150 captures at 390×844, including expanded tools and scrolled workspace |
| Small touch interaction | 104 captures at 240×240 / 320×480 across both themes; zero failures |
| Markdown/SVG fixtures | Four document/raster captures and four direct-vector captures |
| Renderer workload | Three captures; zero full Markdown relayouts over 140 scrolling frames; 140 SVG leaf recordings and 140 path uploads, belonging to the moving shape |

The native-window fixture also verifies actual window dimensions after resizing. Screenshot fixtures use real OpenGL framebuffers and injected Scene2D events; they do not replace physical touch-device or operating-system IME testing. The combined index preserves earlier captures too, so its total is not the number generated by any single command. Each fixture's report/manifest identifies its own pass.

### Initial local performance sample

On this Java 17 desktop run, the 123,748-UTF-16-unit / 2,400-code-line document's final full layout took **39.350 ms**. During 140 subsequent scrolling frames, full application render CPU time was **5.408 ms median / 7.691 ms p95**, excluding PNG capture. Static SVG paths were neither rerecorded nor uploaded again. These numbers describe this bounded workload and machine, not universal FPS or a mobile performance guarantee.

The former Markdown tokenizer repeatedly recomputed grapheme boundaries for the entire span from its per-character walk. The diagnostic fixture retains that old algorithm only for comparison and verifies matching token counts/content against the single-scan replacement. Its local timing sample is included in `build/visual-qa/renderer-performance/performance-report.txt`; cache/correctness assertions, rather than a timing ratio, are the regression gates.

## Remaining scope

This is not yet feature parity with a dedicated diagram suite, ECharts or a browser document engine. Property editing currently uses dialogs; inline rich-text editing, orthogonal multi-waypoint editing, endpoint reconnection and obstacle-avoiding edge routing remain absent. The path editor currently uses one cubic per connection. Leader-line avoidance concerns labels, not full edge routing. Existing chart-animation captures are retained from the initial pass; chart animation was not changed or independently recaptured in this continuation.

Markdown asynchronous parsing is opt-in and the application owns its executor. Full wrapping, font requests and image decoding still run on the rendering thread; a changed width or large changed block can still cause a noticeable layout slice. Image-containing blocks are deliberately not reused. The direct-vector Batik backend is desktop-only and explicitly rejects unsupported filters, masks, patterns and isolated compositing; the documented raster path is separate. Complex scenes with many moving paths still incur geometry evaluation and drawing costs. Small viewport screenshots and injected touch events use the desktop backend; mobile OS keyboards, native IME and physical-device gesture behavior still require platform/device validation. Framing an entire large tree on a small viewport can make labels small; users can pan/pinch or use zoom controls to inspect details.
