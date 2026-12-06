# 顺序停靠布局

`UiDockLayout` 自 `v1.2.0` 起由核心 `:ui` 的 `com.lzt841.gdxui.layout` 包提供。它按实际 Actor 顺序，从上一步剩余矩形的边缘停靠子项。同一侧可以有多个子项，适合叠加工具条、页脚、侧栏和主体。

```java
UiDockLayout screen = new UiDockLayout(ui)
    .pad(12)
    .gap(8)
    .add(mainToolbar, UiDockLayout.Edge.TOP)
    .add(filterToolbar, UiDockLayout.Edge.TOP)
    .add(statusBar, UiDockLayout.Edge.BOTTOM)
    .add(sidebar, UiDockLayout.Edge.LEFT)
    .add(document, UiDockLayout.Edge.FILL);
```

## 顺序与 FILL

- `TOP`、`BOTTOM`、`LEFT`、`RIGHT` 从当前剩余矩形切下自己的单元格。后一个子项只看到这次消费之后的空间，因此把侧栏放在工具条前后会产生不同结果。
- `FILL` **叠加当前剩余矩形，但不消费它**。后续边缘仍可继续停靠，后续 FILL 可以覆盖同一区域，绘制和命中依照 Scene2D 原 Actor 顺序。通常把正文 FILL 放最后；把背景 FILL 放最前可以给后续工具条/正文绘制统一底面。
- 不自动隐藏后面的 Actor，不复制或重新挂载子项，也不创建新的输入/资源所有权。
- `.add(actor, edge)` 添加并配置；`.add(actor)` 和原生 `addActor`/`addActorAt`/`addActorBefore`/`addActorAfter` 默认使用 FILL。
- `.dock(actor, edge)` 改边但不改变 Actor 顺序。原生重排保留 edge/fill/alignment；移除、重新挂载或 clear 后会清理旧配置，再加入从默认 FILL 开始。
- 隐藏子项不测量、不消费空间，也不产生间距，重新显示恢复它自己的配置。

## 尺寸与换行

边缘主轴采用子项的自然尺寸，上下边缘使用自然高度，左右边缘使用自然宽度。空间不足时在首选和最小之间收缩，并预留后续布局需要的最小尺寸。FILL 与边缘的横跨方向默认填满剩余区域，仍遵守子项正值最大尺寸；最小尺寸与最大值冲突时沿用库的最小值优先规则。

布局先按顺序分配实际宽度，再读取换行后的高度。剩余区域的最小/首选需求按相反顺序累积：左右停靠相加宽度并取最大高度，上下停靠相加高度并取最大宽度，FILL 与后续区域在两轴取最大值。padding 最后计入报告尺寸。

父容器小于报告的最小尺寸时保留子项最小值，允许相应 Actor 越出区域；应用应提供滚动、减少内容或切换布局。布局不隐式缩放字体。裸 Actor 以应用手动设置的尺寸作为自然大小，布局自身分配尺寸不会把它永久改成新的自然尺寸。

`.fill(actor, false)` 在边缘的横跨方向保留自然大小，FILL 两轴均保留自然大小。`.align(actor, Align...)` 控制较小子项在单元格里的位置，默认居中；可设置 `Align.topLeft`、`Align.right` 等非冲突的 libGDX 对齐常量。

```java
screen.fill(mainToolbar, false).align(mainToolbar, Align.left);
screen.align(document, Align.topLeft);
UiDockLayout.Edge edge = screen.getEdge(sidebar);
boolean fillsCrossAxis = screen.isFill(sidebar);
```

## 间距与缓存

`.gap(horizontal, vertical)` 分别控制消费左右/上下边缘时的间距，`.gap(value)` 设置两者。只有边缘之后还有可见子项时才添加间距；FILL 本身不产生间距。间距沿用 spacing 倍率。

`.pad(top,right,bottom,left)` 使用现有 padding 倍率，`.pad(value)` 设置四边。空布局只报告 padding。

继承 `UiRetainedLayout`，字体 generation、宽度、子项 invalidation、显隐、顺序或 spacing/padding 改变后更新测量；稳定帧复用测量与放置。仅高度变化时复用之前分配的宽度和换行测量，只重新计算纵向停靠与放置。`getMeasurementCount()`、`getLayoutCount()` 可用于诊断。

`UiDockLayoutTest` 覆盖五种边缘、重复边缘、FILL 叠加顺序、最小/最大值与对齐、分配不足、换行测量、显隐/原生增删重排/重新挂载、空/零尺寸、字体与度量更新及 120 个稳定帧计数。
