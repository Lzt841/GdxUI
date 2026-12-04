# SVG rendering

GdxUI offers two explicit SVG pipelines. Both share core Scene2D actors, while
their desktop document implementation lives in the optional `ui-svg-batik`
module. Choose a pipeline by the document's features and rendering needs; the
vector actor does not silently replace unsupported content with a raster image.

| Pipeline | Actor and desktop backend | Rendering and animation |
| --- | --- | --- |
| Live vector | `UiSvgVector` + `BatikSvgVectorDocument` | Stencil-filled GPU path geometry, analytic gradient coordinates, SMIL play/pause/seek driven by Scene2D |
| Cached raster | `UiSvgImage` + `BatikSvgTextureCache` | Batik rasterization to a shared texture, one batched image draw after caching; optional explicit SMIL frame snapshots |

## Live GPU vector scenes

The vector backend parses the SVG once with Batik. It records resolved path,
paint and stroke operations from the vector scene, preserving SVG coordinates,
CSS, transforms and vector clipping. OpenGL stencil winding and cover passes
fill concave and compound paths, including holes and both nonzero and even-odd
fill rules. Curves are flattened to the current pixel scale and retained until
the geometry or rendering scale changes. Enlarging an actor therefore refines
its path geometry instead of magnifying a document bitmap.

Solid fills, linear and radial gradients, focal radial gradients, gradient
transforms and spread modes, caps/joins/dashes, vector clipping and text outlines
use this pipeline. Gradients use a reusable one-dimensional color-stop texture;
the SVG's spatial shape remains path geometry. Text is converted into outlines
by the desktop Java font system; it is not selectable text and does not use
`UiFonts`' incremental atlas.

```java
// Set before constructing the LWJGL3 application. Stencil is required;
// multisampling supplies antialiasing at vector edges.
configuration.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);

BatikSvgVectorDocument scene = new BatikSvgVectorDocument(
    Gdx.files.internal("icons/animated.svg").readString("UTF-8"));
UiSvgVector view = new UiSvgVector(scene, true); // the actor owns this document
view.setSize(480, 320);
stage.addActor(view);

view.pause().seek(1.25f);
view.play().speed(.5f);
// On screen/application shutdown:
view.dispose();
```

`UiSvgVector` contains the document inside its bounds while preserving aspect
ratio. Animated documents play by default; static documents retain their vector
commands and flattened geometry. The actor schedules SMIL time during `act(delta)`
and requests a frame while playing. The desktop backend evaluates the latest
time when drawing or when geometry diagnostics are explicitly read, coalescing
several off-screen seeks into one evaluation. `animate`,
`animateTransform`, `animateMotion` and `set` use Batik's supported semantics;
`seek()` can move the timeline forwards or backwards. Batik change events
invalidate the affected subtree and its ancestors' draw lists; unrelated leaves
keep their recorded commands, flattened paths and GPU vertex buffers. Zoom
tolerances are bucketed and finer geometry is reused on zoom-out. This avoids a
whole-scene record/tessellate/upload loop for a small animated leaf. An animated
parent transform or clip still invalidates its affected descendants, and complex
animated scenes incur CPU scene evaluation and geometry work. There is no claim
of constant-cost animation for arbitrary documents. `getRecordedLeafCount()`
and `getGeometryUploadCount()` expose profiling counters on the desktop document.

Each document instance has one independent timeline and owns its GPU resources.
When several actors deliberately share a document, construct them without actor
ownership and dispose the shared document once. A shared animated document should
also be advanced by one owner, rather than by several playing actors. Parsing
and seeking can be tested without GL; drawing and disposal after drawing belong
to the render thread.

The vector renderer flushes the current batch and restores its shader, blending,
texture binding, color mask and stencil configuration before later Scene2D
actors draw. Parent scissor clips remain active. It requires an eight-bit stencil
attachment, and rejects rendering inside an already active stencil clip. Use
MSAA on the window or target framebuffer for antialiased geometry; without MSAA,
path edges have lower coverage quality.

The vector backend is desktop-only and is not a complete SVG implementation.
Raster images, patterns, filters, masks, non-source-over composites and isolated
group opacity below one are unsupported and raise descriptive exceptions. Shape
opacity that would need isolation across overlapping fill/stroke operations is
also rejected. Use the raster path explicitly when a document needs those
features. Scripts and external resources are disabled in both pipelines.

## Cached SVG textures

The portable `SvgRasterizer` SPI converts SVG markup to transparent PNG bytes;
`SvgTextureCache` creates and shares GL textures, and `UiSvgImage` draws one
cached texture in Scene2D. Applications can supply a backend-compatible
`SvgRasterizer`; the core module has no dependency on Batik or Java2D.

```java
SvgTextureCache cache = new BatikSvgTextureCache(); // desktop backend
UiSvgImage logo = new UiSvgImage(cache, Gdx.files.internal("icons/logo.svg"));
logo.setPixelsPerUnit(3f);
logo.setSize(96, 96);
stage.addActor(logo);
// Dispose the shared cache when its owning screen/application is disposed.
```

Batik's raster pipeline supports the static SVG features that Batik implements,
including paths, CSS, gradients, clipping, masks, patterns and filter effects.
Fonts and embedded resources available to the runtime affect the result.
External resources and script execution are disabled. Android, iOS and GWT need
their own compatible implementations; do not include Batik in those targets.

`BatikSvgRasterizer.rasterize(svg, width, height, timeSeconds)` produces one raster
snapshot at a requested SMIL time. This method is separate from live vector
playback. Sampling a sequence repeatedly rasterizes and uploads frames, so callers
should budget and reuse those frames explicitly.

The texture cache is keyed by exact markup and output pixel dimensions. Reuse
one cache across repeated assets. `clear()` invalidates returned regions;
`UiSvgImage` sees its generation change and acquires a fresh region on its next
draw. Cache creation, clearing after use, and disposal belong to the GL thread.
Raster image layout no longer invokes Batik for every intermediate size. The
first draw acquires a raster; later resizes reuse it until dimensions remain
stable for 80 ms. A cleared cache bypasses that delay because its old region has
already been disposed. Sampling still happens synchronously when a new raster
is actually needed, and the shared cache retains its textures until cleared.

`gradlew -I tools/renderer-performance-qa.gradle :lwjgl3:rendererPerformanceQa
-PdesktopOnly=true` captures a 240-static-path scene with one moving shape while
scrolling a large Markdown document. It asserts that only the moving leaf is
recorded/uploaded during steady frames and writes local CPU measurements under
`build/visual-qa/renderer-performance/`. This is a bounded regression workload,
not a guarantee for documents with thousands of simultaneously animated paths.

The vector cache separates a recorded leaf's geometry from its current paint.
Fill/opacity-only animation compares full path segments and reuses unchanged
tessellations, including curves with identical bounds. Each recorded draw slot
retains its GPU Mesh: a real deformation updates vertices, expanding capacity
only when needed, instead of creating and destroying a Mesh every frame.
Flattening tolerance uses the maximum document-to-screen stretch, including
nonuniform parent scaling, rotation and shear. This preserves curve precision
when the layout stretches vertically rather than only horizontally. MSAA/stencil
requirements and the unsupported-feature limits remain unchanged.

The performance fixture also animates a separate fill/opacity scene for 140
frames. It checks zero geometry uploads for those paint-only frames and stable
GPU Mesh object identities for both paint and moving-geometry scenes. Failed
timeline samples remain explicit errors on repeated access; seeking back to a
valid sample can recover instead of drawing a partial failed scene.

## Reproducible checks

`BatikSvgVectorDocumentTest` checks vector clips/gradients, forward and backward
SMIL seeking, concave/compound winding and explicit unsupported-feature errors.
The fixture `tools/fixtures/vector-qa.svg` covers concavity, an even-odd hole,
linear and focal radial gradients, clipping, dashed strokes and moving geometry.

```powershell
.\gradlew.bat :ui-svg-batik:test -PdesktopOnly=true
.\gradlew.bat -I tools/svg-vector-qa.gradle :lwjgl3:svgVectorQa -PdesktopOnly=true
```

The second command creates actual GL framebuffer captures in
`build/visual-qa/svg-vector`: two sizes, a ScrollPane clip, later Scene2D actors,
light/dark palettes, timeline positions and active playback. These screenshots
validate those fixture states; they are not a conformance claim for all SVGs.
