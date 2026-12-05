# Application layouts — 1.1.0

`UiFlexLayout`, `UiStackLayout`, and `UiAspectRatio` are application layout actors in the `ui` module, under `com.lzt841.gdxui.layout`. They are new in **1.1.0**, and are not present in the published 1.0.0 artifacts.

All three use native Scene2D children, drawing, z-order and input routing. Their container is `Touchable.childrenOnly`: it does not add a pointer-catching background. A child's own `Touchable` setting continues to apply. Padding, insets and gaps use `UiContext.metrics()`; changes to font or spacing metrics invalidate retained measurements.

## Flex: one horizontal or vertical line

```java
UiFlexLayout actions = new UiFlexLayout(ui)
    .horizontal()
    .align(UiFlexLayout.Align.CENTER)
    .gap(8)
    .pad(8)
    .add(new UiButton(ui, "A"), 1)
    .add(new UiButton(ui, "B"), 2);
```

The default direction is `HORIZONTAL`; `vertical()` or `direction(Direction.VERTICAL)` places children from top to bottom. The default cross-axis alignment is `STRETCH`. `START`, `CENTER` and `END` instead use the child's natural cross-axis size, constrained by the available size and the child's minimum/maximum. `START` means top for a horizontal line and left for a vertical line.

- `add(actor)` uses grow weight zero. `add(actor, weight)` and `grow(actor, weight)` divide surplus main-axis space by weight. `getGrow(actor)` reads that setting.
- Growth respects each `Layout` child's positive maximum size. When one child reaches its maximum, its unused share goes to remaining eligible children.
- When space is below the preferred total, children shrink proportionally to their available `pref - min` capacity. Minimum sizes are retained. `getMinWidth/Height()` report the aggregate constraints, padding and gaps.
- This is a **single-line** layout. If a parent supplies less than the aggregate minimum, content can extend past the supplied bounds. Use `UiWrapLayout` for wrapping actions, or a scrolling parent when the minimum content must remain usable.
- `pad(all)` and `pad(top, right, bottom, left)` configure padding. `gap(value)` separates visible children only.
- Horizontal flex assigns each child its width before reading its preferred height, so wrapping text can increase the line's height. Vertical flex does the same before summing child heights.

The two short button captions in the example are safe for narrow gallery previews and enlarged typography. Applications with longer localized actions should use a wrapping layout or honor the advertised minimum width.

## Stack: a fill surface with positioned overlays

```java
UiPanel surface = new UiPanel(ui);
surface.add(new UiLabel(ui, "Preview")).expand().center();
UiButton information = new UiButton(ui, "Info");

UiStackLayout preview = new UiStackLayout(ui)
    .add(surface)
    .add(information, Align.topRight)
    .insets(information, 8);
```

`add(actor)` adds a fill layer. `add(actor, alignment)` adds a naturally sized overlay using native `Align` constants, such as `Align.topRight`, `Align.bottomLeft` or `Align.center`. Children draw in native order, with the last child on top.

- `fill(actor, boolean)` switches a layer between fill and natural sizing. Fill still respects positive child maximums and minimums.
- `alignment(actor, alignment)` changes its position without changing fill mode. Opposing left/right or top/bottom flags are rejected.
- `insets(actor, all)` and `insets(actor, top, right, bottom, left)` reserve that layer's inner margins.
- Preferred and minimum sizes are the maximum size required by any visible layer, including its insets. Wrapped children are measured at the actual available width.
- Input goes to the topmost eligible child under the pointer. An overlay button is interactive in its own bounds; the exposed surface receives input elsewhere. Decorative overlays should use `Touchable.disabled` or `Touchable.childrenOnly` as appropriate.
- Native `toFront()`, `toBack()`, actor removal and `clearChildren()` work normally; reordering retains the layer's configuration.

## Aspect ratio: centered contain sizing

```java
UiPanel surface = new UiPanel(ui);
surface.add(new UiLabel(ui, "16:9")).expand().center();

UiAspectRatio media = new UiAspectRatio(ui, surface, 16f / 9f).pad(8);
// Alternatively: new UiAspectRatio(ui, 16f / 9f).actor(surface)
```

The ratio is **width divided by height**. The child is centered inside the padded area, and its width and height preserve that ratio while fitting the available area. The container does not crop or stretch the child disproportionately.

- `ratio(value)` changes the ratio; `getRatio()` reads it. Zero, negative and non-finite ratios are rejected.
- `getActor()`, `setActor(actor)` and fluent `actor(actor)` manage the single child. Passing null to `setActor` clears it. Native removal also updates the container. Native addition of a second child is rejected; use `setActor` to replace it.
- The natural preferred width encloses both of the child's preferred dimensions at the requested ratio. Once a container width is assigned, the preferred height follows that width and the ratio, without dropping below the ratio-corrected minimum height. This supports width-constrained tables and scrolling layouts.
- The minimum size advertises enough space for both child minimum dimensions. If a parent nevertheless supplies less, strict containment takes priority and the child can shrink below its minimum.
- Positive child maximum sizes also limit the contained rectangle. Letterboxing space stays centered.
- `pad(all)` and the four-sided `pad(...)` use the shared padding metrics. Hidden or absent children contribute only padding to the preferred/minimum size.

## Retained layout and diagnostics

Repeated stable `act`, `validate`, preferred-size queries and drawing retain completed child measurements. No new measurement arrays or vectors are created on these stable paths. The layouts detect child visibility, native additions/removals/reordering, raw Actor size changes, font generation and spacing/padding scales. Ordinary `Layout.invalidateHierarchy()` propagates content changes in custom child widgets.

For raw actors, the original authored size remains their preferred size after the layout stretches them. An application's subsequent direct `setSize` changes become the new authored size; the layout's own assigned bounds do not.

Each component exposes:

```java
long measurements = layout.getMeasurementCount();
long placements = layout.getLayoutCount();
// After unchanged frames both counts should remain unchanged.
```

These counters measure completed child-measurement passes and placement passes, not elapsed time or GPU work. Actual changes can legitimately require more than one settling pass, particularly when a width-dependent child reports a new height. The 20 unit tests in `UiApplicationLayoutsTest` cover geometry, min/pref/max behavior, weighted growth, wrapping, metrics, visibility, native structure/input, narrow containment, raw actor sizing, and stable measurement/placement counts.
