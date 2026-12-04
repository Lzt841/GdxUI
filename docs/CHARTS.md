# GdxUI charts

`com.lzt841.gdxui.chart.ChartView` is a custom Scene2D widget with a small renderer aimed at compact application dashboards. It uses the active `UiTheme`, `UiFonts` and the batched primitives in `UiRenderer`; legend clicks and mouse/touch pointer position are handled inside the widget.

```java
ChartView chart = new ChartView(ui)
    .type(ChartType.LINE)
    .title("Weekly activity")
    .categories("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun");
chart.addSeries("Current", 12, 19, 14, 24, 21, 29, 26);
chart.addSeries("Previous", 8, 12, 11, 17, 18, 21, 19).color(Color.valueOf("23A477"));
chart.setBounds(24, 24, 620, 340);
stage.addActor(chart);
```

Built-in geometries are `LINE`, `AREA`, `BAR`, `STACKED_BAR`, `PIE`, `DONUT`, `SCATTER`, `RADAR`, `GAUGE`, `FUNNEL`, `HEATMAP`, `CANDLESTICK`, and `BOXPLOT`. Use value arrays for line, area, bar, pie and funnel; scatter rows are `[x, y]`; radar uses one row of values per series (one dimension per category); heatmap rows are `[column, row, value]`; candlesticks are `[open, close, low, high]`; box plots are `[min, q1, median, q3, max]`; gauge's optional range is `[value, min, max]`.

The visible palette, grid, legend, values, stacking, and tooltip formatting are configurable with the fluent API. Series can be toggled from the legend, and tooltips follow mouse or touch position. `ChartSeries.setValue`, `setValues`, `setRows` and visibility changes increment the series revision and request rendering.

All thirteen built-in chart types use independent render snapshots for entry, data update, legend visibility and series removal transitions. New updates begin at the currently displayed values; animation never overwrites application-owned data. Axes are based on the target model and transition independently, so a growing bar/area is not canceled by a simultaneously rescaled range. Heatmap coordinates and gauge bounds remain structural rather than animating as magnitudes. Hover markers, emphasis and tooltips have short state transitions as well.

```java
chart.animations(true).animationDuration(.45f); // seconds; enabled by default
chart.getSeries().first().setValue(0, 0, 32);  // interpolates from the current drawing
chart.replayAnimation();                     // replay entry without changing data
chart.removeSeries(previous);                // retained only until its exit finishes
ui.setReducedMotion(true);                   // publish final state immediately
```

Use `animations(false)` or `animationDuration(0)` for immediate updates. `isAnimating()` reports an active data/range transition. Updates belong on the render thread. Stable frames reuse snapshots and cached legend/range calculations. Run `gradlew -I tools/chart-animation-qa.gradle :lwjgl3:chartAnimationQa -PdesktopOnly=true` for deterministic real-GL entry/update/legend/hover captures for all chart types and their assertion report.

The renderer is optimized for compact UI charts, not ECharts' full option/event/animation system: it does not include data zoom, multiple axes, visual maps, datasets/transforms, SVG/Canvas export, accessibility descriptions, or high-density canvas tiling. Large datasets should be downsampled before being presented.

`ChartMath` exposes tested, context-free range helpers for applications that need consistent tick calculations outside the built-in widget.
