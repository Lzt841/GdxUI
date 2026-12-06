# 更多应用布局（开发中）

`UiBorderLayout`、`UiGridLayout`、`UiMasonryLayout` 位于 `com.lzt841.gdxui.layout`，自 `v1.2.0` 起提供。

三个容器均使用真实 Scene2D 子 Actor，支持普通输入命中、原生移除/排序、子元素显隐、共享字体与间距变化。容器本身采用 `Touchable.childrenOnly`。稳定帧保留测量和放置结果，可通过 `getMeasurementCount()` / `getLayoutCount()` 检查；普通布局子元素的内容变化应调用其 `invalidateHierarchy()`。

## 边框布局

```java
UiBorderLayout workspace = new UiBorderLayout(ui)
    .gap(8)
    .pad(12)
    .top(toolbar)
    .bottom(statusBar)
    .left(navigation)
    .right(inspector)
    .center(editor);
```

上下区域占据全宽；左右区域及中心位于中间一行。边缘首先保留自然尺寸，中心获得剩余空间。空间不足时先让中心减至最小尺寸，再按边缘各自的可收缩容量压缩边缘，避免中间内容把标题栏、状态栏直接挤没。`Layout` 子元素的正数最大尺寸仍生效，剩余空间居中留白。

`top` / `right` / `bottom` / `left` / `center` 替换对应区域；传入 `null` 清除。`set(Region, Actor)` / `get(Region)` 提供枚举形式。将已有 Actor 移到另一区域，会清除它的原区域。原生 `addActor` 默认占用空的中心；中心已有内容时拒绝第二次原生添加，应显式调用 `center(newActor)` 替换。隐藏区域不占空间，也不产生多余间距。

`getMinWidth/Height()` 汇总五个区域的约束。父容器若强制分配小于最小尺寸的空间，子内容会保持最小尺寸并向外延伸；应用应提供滚动或响应式切换，容器不会以负尺寸隐藏边缘。

## 跨列网格

```java
UiGridLayout dashboard = new UiGridLayout(ui, 3)
    .gap(12, 16)
    .pad(12)
    .add(summary, 3)
    .add(revenue, 2)
    .add(visitors)
    .add(activity, 3);
```

列宽相等，行高由该行最高的可见子元素决定。按原生子元素顺序从左向右排列；当前行放不下完整跨度时换到下一行，不向先前的空洞回填。子元素先获得实际跨列宽度，再读取首选高度，因此长文本和表单可以换行。

- `columns(n)` 修改列数，`getColumnCount()` 读取配置。
- `add(actor, span)` 设置跨度，默认跨度为 1；`span(actor, n)` 修改，`getColumnSpan(actor)` 读取原始配置。
- 大于当前列数的跨度按整行显示；配置保留，列数增加时恢复相应跨度。
- `getRowCount()`、`getRow(actor)`、`getColumn(actor)` 查询当前布局。隐藏子元素的行列为 -1；非子元素抛出 `IllegalArgumentException`。
- 最小宽度汇总所有跨度所要求的等宽列约束。空间小于最小宽度时保留约束并向右延伸；此布局不自动改变列数。需要断点列数时由应用调用 `columns`，或使用 `UiResponsiveGrid`。
- 每行从上向下布局，子元素靠左上对齐；填充单元格时仍遵守子元素正数最大宽高，因此较小的最大尺寸可以留下空白。
- 当分配高度低于自然总高度时，行高按各行 `pref - min` 的容量比例收缩，间距与 padding 保持不变。分配高度达到 `getMinHeight()` 时可以完整容纳最小行高；只有再低于该值时才会向下延伸。更高的容器不会额外拉长自然行高。仅高度改变不会重新测量子元素的宽度和换行高度。

## 瀑布流

```java
UiMasonryLayout feed = new UiMasonryLayout(ui)
    .minColumnWidth(180)
    .maxColumns(4)
    .gap(12)
    .pad(12);
for (Actor card : cards) feed.add(card);
```

根据可用宽度和最小列宽选择列数，再按插入顺序把下一个子元素放入当前最短列。列高相同时选择最左列，保证确定性。列宽相等，每个子元素先按列宽测量其首选高度；适合长度不同的卡片和信息块。

`getColumnCount()` 返回实际列数，`getColumn(actor)` 返回当前列，隐藏子元素为 -1。正数子元素最大宽度可以让其在列内靠左留白；子元素最小宽度也会参与响应式列数计算，避免选出实际放不下的多列。窄于一个子元素最小宽度时仍保留该最小约束。

当分配高度较小时，每列独立按其中子元素 `pref - min` 的容量收缩，并重新累计该列的纵向位置，保留固定行距。`getMinHeight()` 为各列最小总高的最大值，达到该高度时所有列都可容纳；更宽裕的列无需与最长列使用相同的压缩比例。仅高度变化会保留之前的列分配及宽度测量缓存。

这是内容布局容器，**不虚拟化数据**。大量数据应结合分页、数据源窗口或其他虚拟化控件；放入 `UiScrollPane` 可提供滚动，但不会自动减少子 Actor 数量。原生键盘焦点顺序继续使用 Actor 插入顺序，瀑布流的视觉行不是表格行。

## 共同间距与检查

`gap(all)` / `gap(horizontal, vertical)` 使用共享 gap metrics。`pad(all)` / `pad(top, right, bottom, left)` 使用共享 padding metrics；瀑布流的 `minColumnWidth` 同样随 padding scale 缩放。对原生 Actor，首次 authored 宽高作为自然尺寸保存，不会被容器的拉伸尺寸覆盖；应用之后的显式 `setSize` 会成为新的自然尺寸。

新测试位于 `UiAdditionalLayoutsTest`，覆盖区域替换/移除、最小/最大约束、跨列打包、窄屏重排、换行测量、显隐与原生排序、输入命中和 120 帧稳定缓存。

```powershell
.\gradlew.bat :ui:test --tests '*UiAdditionalLayoutsTest' -PdesktopOnly=true --max-workers=1
```
