# Android GPU SVG

`AndroidSvgVectorDocument` implements the shared `SvgVectorDocument` interface
using AndroidSVG 1.4 and cached OpenGL stencil-and-cover path geometry. There is
no native overlay view and no bitmap of the complete document, so Scene2D
clipping, transform order and modal layering remain consistent with other UI.

```java
configuration.stencil = 8;
configuration.numSamples = 4;
// On the libGDX render thread:
UiSvgVector vector = new UiSvgVector(new AndroidSvgVectorDocument(source), true);
```

The parser resolves SVG/CSS, viewBox/transform, concave paths, holes, vector
clips, text outlines, expanded strokes, joins/caps/dashes, gradients and vector
patterns. Android Canvas shaders provide sampled fill textures (up to 512 pixels
on either axis); the silhouette remains scale-sensitive GPU geometry. Paths and
meshes are cached. Increasing display scale only retessellates curves when the
previous approximation is too coarse. MSAA quality depends on device EGL support.

Every fill/stroke uses two draws: stencil winding, then paint plus stencil clear
in one cover pass. All cover rectangles share a single immutable mesh uploaded
once per document. Stable frames do not resample paints, rebuild paths or upload
meshes. Curve refinement grows/reuses existing mesh storage. Paint samples use a
bulk buffer transfer rather than a JNI call per pixel. The document's cumulative
draw, mesh-allocation, geometry-upload, cover-upload and paint-upload counters can
verify this behavior without timing guesses or synchronous GL profiling queries.
External GL state is still read and restored per document draw so embedding SVG
cannot corrupt another renderer's scissor, stencil, blend, mask or texture state.

This backend is **static**. It explicitly rejects SMIL animation, scripts,
external resources, raster images, filters, masks, textPath and isolated opacity
layers. Use `fill-opacity` / `stroke-opacity` for translucent individual fills.
It does not claim complete SVG support. AndroidSVG's own support is described at
https://bigbadaboom.github.io/androidsvg/ .

Android's native XML/path/shader APIs are required (API21+). The document owns
its recordings, native shader samples and GL resources; dispose it before
destroying the rendering context. `UiSvgVector(document, true)` transfers this
ownership to the widget. A currently enabled stencil clip cannot wrap this
renderer; normal Scene2D scissor clips are preserved.
