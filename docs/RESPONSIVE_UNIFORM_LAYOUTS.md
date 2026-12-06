# 按宽度切页与等尺寸网格

这些 API 位于 `:ui` 的 `com.lzt841.gdxui.layout` 包，自 `v1.2.0` 起提供。它们沿用现有字体与主题，没有修改字体过滤或文字基线。

## UiResponsiveLayout

为宽窄窗口准备不同的真实 Actor 页面，并按当前外部宽度选择布局：

```java
UiResponsiveLayout responsive = new UiResponsiveLayout(ui)
    .add("compact", 0, compactPage)
    .add("regular", 480, regularPage)
    .add("wide", 900, widePage)
    .pad(12)
    .onChange(key -> System.out.println("Layout: " + key));
```

- `add(key, minWidth, actor)` 按唯一 key 保存页面；断点必须有限、非负且互不重复。`add(key, actor)` 表示 `minWidth=0`。
- 选取 `minWidth <= getWidth()` 的最大断点；比所有断点都窄时选最小断点。添加顺序不影响选择。
- 断点使用 Stage 逻辑单位，比较容器的**外部宽度**；padding、字体倍率和 spacing 倍率不另行缩放断点。全局 UI 缩放通过 Stage 的逻辑宽度自然生效。
- 页面实例一直保留；非当前页面不测量、不执行内容 `act`、不绘制、不命中，且拒绝键盘/滚动焦点。各页面应使用不同 Actor；需要跨页面共享的业务数据应由应用模型同步。
- 切换复用 `UiDeckLayout` 的标准可取消 `ChangeEvent`、焦点释放事务及输入隔离。监听器看到的目标就是 `UiResponsiveLayout`。取消或原焦点拒绝释放时保留原页面及其焦点。
- 同一宽度与配置下，被取消的自动切换不会逐帧重复发送事件。宽度/断点/页面集合变化后重试；应用也可调用 `refresh()` 主动重试。`refresh()` 仅在实际切换成功时返回 `true`。
- `breakpoint(key, value)` 修改断点；`getBreakpoint(key)`、`getActiveKey()`、`getActivePage()`、`getPage(key)`、`getKeys()` 查询状态。
- 继承的 `show(key)` 可临时手动选择页面（`null` 隐藏全部），直到下次宽度/配置变化或 `refresh()`。`removePage`、`clearPages` 仍可被取消；主动删除当前页时只向适合剩余断点的页面进行一次切换。
- 从外部移走页面 Actor 后，其 key/断点自动清理，下次同步选择其余适合的页面。不要在 `ChangeEvent` 中修改页面/断点，接受后的修改放到 `onChange`。

响应式切页保留的是各页面实例，不是同一个编辑器在多个父容器间移动。只给控件改变排布而不需要两套页面时，优先选 `UiFlexLayout`、`UiWrapLayout` 或 `UiResponsiveGrid`。

## UiUniformGrid

适合库存格子、数字键盘、同规格入口和尺寸一致的卡片。与各行保留不同自然高度的 `UiGridLayout` 不同，它的所有行具有相同高度：

```java
UiUniformGrid inventory = new UiUniformGrid(ui, 3)
    .gap(8, 10)
    .pad(12)
    .fill(true)
    .align(Align.center);
inventory.add(first).add(second).add(third).add(fourth);
```

- 固定 `columns`，按添加顺序从左到右、从上到下填格；行数由可见子项决定，末行空格保留。没有可见子项时只保留 padding，不预留空列/空行间距。
- 隐藏子项不占格；原生 Actor 重排、删除、重新挂载均会同步。`getRow(actor)`、`getColumn(actor)` 对隐藏子项返回 `-1`，对非子项抛错。
- 横向使用等宽单元格；先确定子项最终宽度，再测量换行高度。首选行高取所有可见子项首选高度的最大值，最小行高同理。
- 布局时，扣除 padding/间距后的可用高度在各行间均分。所有格子的宽高相同；子项的正值最大尺寸仍然生效，因此子项本身可比格子小。
- 默认 `.fill(true, true)`；`.fill(false)` 保留自然尺寸，`.fill(horizontal, vertical)` 分轴控制。`.align(Align...)` 控制较小子项在格内的位置。
- 保留子项最小尺寸；父容器小于网格报告的最小尺寸时，格子可向右/下溢出。此时由应用提供滚动或减少列数。不会隐式压扁文字或改变字体。
- `gap` 使用 spacing 倍率；`pad(top,right,bottom,left)` 使用现有 padding 倍率。
- 这是 Actor 网格，不提供数据虚拟化。大批量数据应分页或使用虚拟列表。
- 两种布局都保留测量结果。`getMeasurementCount()` / `getLayoutCount()` 可观察稳定帧计数；网格仅高度变化时复用横向与换行测量结果。

自动验证覆盖 `UiResponsiveUniformLayoutTest`，包括宽度边界、断点取消不重试、焦点否决与恢复、隐藏页输入隔离、外部重新挂载、等格尺寸、最大值、换行高度、字体/spacing 更新和 120 个静态帧的计数稳定性。
