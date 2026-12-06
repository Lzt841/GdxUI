# UiWeightedGrid：权重与跨行列网格

`UiWeightedGrid` 自 `v1.2.0` 起在核心 `:ui` 提供。它适合有明确区域的仪表盘、信息面板和工具界面，支持两个方向的跨度、独立轨道权重、最小尺寸、间距、padding 和单项对齐。

```java
UiWeightedGrid dashboard = new UiWeightedGrid(ui, 2, 3)
    .gap(8).pad(12)
    .columnWeight(0, 2).columnWeight(1, 1)
    .rowWeight(0, 0).rowWeight(1, 1).rowWeight(2, 1);

dashboard.add(header, 0, 0, 2, 1); // column, row, columnSpan, rowSpan
dashboard.add(workspace, 0, 1, 1, 2);
dashboard.add(activity, 1, 1);
dashboard.add(actions, 1, 2);
```

行列索引从左上角的 `0` 开始，纵向按上到下排列。每轴允许 1–256 个轨道。`add(actor)` 选取按行扫描的首个空单元格；原生 `addActor`/`addActorAt` 也遵守此规则。没有空位时抛出异常。`add(actor,column,row,...)` 和 `cell(actor,...)` 在改变父级或配置前检查边界与重叠。隐藏子项保留自己的单元格，但不参与尺寸测量；移除子项会释放单元格。重排 Actor 不改变明确指定的行列。

正权重分配轨道自然尺寸之外的剩余空间。例如两列权重 `2`、`1`，会将**额外**空间按 2:1 分配；轨道最终宽度不一定为 2:1。权重 `0` 保持自然尺寸；所有权重为 `0` 时，内容占据左上角的自然区域。`columnMinWidth`/`rowMinHeight` 为逻辑最小尺寸，随 spacing scale 缩放。子控件的最小尺寸也参与轨道约束。

跨度尺寸包含内部间距。组件先满足跨度较小的约束，再按跨度内的正权重分摊所需尺寸；该跨度内权重全为零时均分。它提供确定、可保留的布局，不求解全局最小面积。分配空间低于自然尺寸时，各轨道按可收缩容量向最小尺寸收缩。低于最小尺寸时保留子最小尺寸，允许向右/向下溢出；宿主可使用滚动或断点切页来处理。

默认子控件填满其单元格，仍尊重子项 `getMaxWidth/getMaxHeight`：

```java
dashboard.fill(activity, false, false).align(activity, Align.topRight);
activity.remove();
dashboard.cell(actions, 1, 1, 1, 2); // 先释放上方单元格，再扩为两行
```

`pad(top,right,bottom,left)` 使用上下文 padding scale；`gap(horizontal,vertical)` 使用 spacing scale。布局保留真实 Actor 实例与编辑状态，先分配宽度再测换行高度。内容、结构、显隐、字体 generation、宽度、间距或配置变化时才重新测量；仅高度变化时复用测量结果，重新分配行高。`getMeasurementCount/getLayoutCount` 用于检查稳定帧是否重复工作，`getColumnWidth/getRowHeight` 返回验证后的实际轨道尺寸。

此布局不提供数据虚拟化、覆盖单元格、隐式扩展行列、动态断点或滚动。大量资源卡片应使用 [UiVirtualGrid](VIRTUAL_GRID.md)，插入顺序自动打包与单向列跨度可使用 `UiGridLayout`。

画廊的 Components 和 Layouts 页面均提供“权重网格布局”，名称为 `demo-weighted-grid`。专项测试：`UiWeightedGridTest`；实际桌面 GL 与 Stage 操作夹具见 [COMPONENT_EXPANSION.md](COMPONENT_EXPANSION.md)。
