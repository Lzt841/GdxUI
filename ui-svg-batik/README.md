# Desktop SVG module

`ui-svg-batik` supplies `BatikSvgTextureCache`, a desktop Java implementation
of the shared `ui` SVG rasterizer interface. Add this module as a dependency on
desktop builds, create its cache after the libGDX application has initialized,
and share the cache among `UiSvgImage` actors. Dispose the cache before closing
the application.

```java
BatikSvgTextureCache svgCache = new BatikSvgTextureCache();
UiSvgImage logo = new UiSvgImage(svgCache, Gdx.files.internal("icons/logo.svg"));
logo.setSize(96, 48);
stage.addActor(logo);
// On application shutdown: svgCache.dispose();
```

The shared `ui` module has no SVG parser dependency. Its `SvgRasterizer` SPI
lets each target ship a renderer for its environment; `SvgTextureCache` handles
GL texture creation and sharing, and `UiSvgImage` is the Scene2D view. The
desktop implementation uses Apache Batik and supports the static SVG content
it implements (including paths, CSS, transforms, gradients, patterns, clipping,
masks, text and filter effects). Scripts and external resources are disabled;
embed permitted images as data URIs. SMIL animations can be sampled explicitly
with `new BatikSvgRasterizer().rasterize(markup, width, height, seconds)` when a
frame snapshot is needed. This produces one PNG frame per call; it is not an
automatic GPU animation player, and applications should manage frame rate and
texture reuse themselves. Scripts, links and untrusted external fetches are
not executed.

`UiSvgImage` rasterizes at a configurable pixel density (2x by default) and
shares the resulting linear-filtered texture by source and dimensions. For
sharp output on high-density displays, raise its pixel density or size the
actor to its final layout before first draw. The Batik adapter is desktop-only;
Android, iOS and GWT need their own `SvgRasterizer` implementations.

Do not include this Batik module in Android/iOS/GWT application classpaths.

## Live vector scenes

`BatikSvgVectorDocument` and the core `UiSvgVector` actor provide a separate GPU
path renderer. Batik resolves the document into path commands, and OpenGL fills
the paths through stencil winding and cover passes. Curves are flattened to the
current pixel scale, so enlarging a view produces additional path geometry rather
than enlarging a document bitmap. Solid fills, linear/radial gradients, strokes
(including caps, joins and dashes), CSS, transforms, concave paths, holes, vector
clips and text outlines use this path. A gradient uses a shared 1024-sample color
ramp texture; the SVG shape itself remains geometry.

```java
// Set this on the LWJGL3 configuration before creating the application:
configuration.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);

BatikSvgVectorDocument document = new BatikSvgVectorDocument(
    Gdx.files.internal("icons/animated.svg").readString("UTF-8"));
UiSvgVector vector = new UiSvgVector(document, true); // actor owns the document
vector.setSize(480, 320);
stage.addActor(vector);
// SMIL runs from Scene2D act(); there is no rasterize/upload loop.
vector.pause().seek(1.25f);
vector.play().speed(.5f);
// At shutdown: vector.dispose();
```

SMIL `animate`, `animateTransform`, `animateMotion` and `set` are evaluated by
Batik's timeline. The actor supplies play/pause/seek/speed and requests rendering
while playing. Static scenes retain their parsed paths and flattened geometry;
seeking a dynamic scene refreshes its path commands. Each document instance owns
its timeline. The renderer temporarily flushes the Scene2D batch and restores its
shader, blending, stencil settings, texture binding and color mask before later
actors draw. Parent scissor clips remain active.

This renderer requires an eight-bit stencil attachment. Multisampling supplies
edge antialiasing; a framebuffer without MSAA will not have equivalent edge
quality. Rendering inside an already active stencil clip is rejected. It is a
desktop backend and does not implement raster images, patterns, filters, masks,
non-source-over compositing, or isolated group opacity below one. Unsupported
operations raise a descriptive exception during scene recording. Choose the
cached `UiSvgImage` renderer explicitly for those documents. There is no silent
bitmap substitution, and this API does not claim complete SVG conformance.

`tools/fixtures/vector-qa.svg` exercises concavity, an even-odd hole, focal radial
and linear gradients, rounded clipping, dashed strokes and live SMIL geometry.
