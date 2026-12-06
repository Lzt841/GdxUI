# 锚点和尺寸约束布局（开发中）

`UiAnchorLayout` 和 `UiConstrainedBox` 位于 `com.lzt841.gdxui.layout`，自 `v1.2.0` 起提供。

两者均保留真实 Scene2D 子 Actor、普通绘制与输入路由，容器采用 `Touchable.childrenOnly`。字体 generation、共享 spacing/padding metrics、显隐、原生移除或重排会使相关测量失效。原生 Actor 的自然宽高在同一个布局中保留；应用后续显式 `setSize` 可以更新它。把原生 Actor 交给另一个布局时，新布局以当时的实际宽高作为新的自然尺寸。

## 锚点布局

```java
UiAnchorLayout preview = new UiAnchorLayout(ui).pad(12);
preview.add(background, 0, 0, 1, 1);
preview.add(leftBadge, 0, 1, 0, 1)
    .align(leftBadge, Align.topLeft).offset(leftBadge, 8, -8);
preview.add(rightBadge, 1, 1, 1, 1)
    .align(rightBadge, Align.topRight).offset(rightBadge, -8, -8);
```

`anchors(actor, left, bottom, right, top)` 的四个值处于 `[0, 1]`，并且左不大于右、下不大于上。坐标相对于容器去除 padding 后的矩形。`add(actor)` 默认使用中心点锚 `(0.5, 0.5, 0.5, 0.5)` 和 `Align.center` pivot。`add(actor, left, bottom, right, top)` 同时添加并配置锚点。

`offsets(actor, left, bottom, right, top)` 是四个端点的**有符号位移**，不是四边正数内边距；正值往右/上移动，负值往左/下移动。例如全伸展背景的 `.offsets(background, 8, 12, -8, -12)` 在左右内缩 8、上下内缩 12。`offset(actor, x, y)` 给左右端点同样的 x 位移，给上下端点同样的 y 位移。所有 offset 跟随共享 padding metrics 缩放。

每个方向独立决定尺寸：

- 左右锚不同，宽度匹配两个端点之间的距离；上下锚不同，高度匹配对应距离。
- 同一方向两个锚相同，保留子元素的自然首选尺寸。`align(actor, Align...)` 指定 pivot，例如右上点配 `Align.topRight` 会让子元素右上角附着到锚点。
- 有正数最大宽高时，子元素仍受其限制；在更大的端点矩形中按 pivot 对齐。
- **伸展方向允许缩至零，即使子元素声明了更大的最小尺寸。** 端点顺序因 offset 反转时，该方向为零尺寸。此时仍按所选 pivot 放置，不会产生负宽高。
- **点锚方向保留自然首选尺寸，允许越出容器边界。** 应用应选择合理的锚点、pivot 和 offset；此布局不负责裁剪，也不保证任意锚点/位移组合都能容纳在父区域内。

点锚方向的最小尺寸报告保留的自然首选尺寸，伸展方向仅报告 padding。首选尺寸按子元素需要的自然跨度估算，例如横向锚为 `0.25–0.75`，需要两倍子元素自然宽度来提供该跨度；它不是对任意 offset/pivot 的完整边界包含保证。

容器先计算子元素的最终宽度，再读取换行首选高度。仅父高度改变时，纵向锚点会重新放置，但宽度及文本换行测量保持缓存。`toFront()`、`toBack()` 保留现有锚点配置；原生移除再添加作为新的中心点子元素处理。

## 尺寸约束盒

```java
UiConstrainedBox article = new UiConstrainedBox(ui)
    .maxWidth(280)
    .pad(8)
    .actor(new UiLabel(ui, "Long content wraps at the final child width.").wrap(true));

UiConstrainedBox thumbnail = new UiConstrainedBox(ui, image)
    .minSize(120, 90)
    .maxSize(240, 180)
    .fill(false)
    .align(Align.topRight);
```

`minSize(width, height)` / `maxSize(width, height)` 配置**包括 padding 在内的外部尺寸**。`minWidth`、`minHeight`、`maxWidth`、`maxHeight` 提供单轴形式。显式 min/max 使用舞台逻辑单位；padding 通过共享 metrics 缩放。最大值为零表示不设上限。负值、非有限值，以及显式 min 大于相应非零 max 的组合会在修改前抛出异常。

`width(value)` / `height(value)` 同时设置对应显式 min/max，从而固定该方向外部尺寸；传零清除该方向显式限制。`getMinWidth/Height()` 汇总当前可见子元素与盒子的限制，`getMaxWidth/Height()` 返回配置的最大值（零表示无限制）。子元素最大尺寸只限制该子元素，不会限制外部盒子的最大值。

默认 `fill(true, true)` 填充可用内区。`fill(false)` 保留自然首选大小，`fill(horizontal, vertical)` 可以分别配置。`align(Align...)` 同时控制子元素在内区的对齐，以及超过最大值或不足最小值时整个约束区在父分配尺寸内的对齐。

- 父分配小于报告的最小尺寸时，保留该最小尺寸，按照 alignment **向外溢出**，不假装已放下。例如居中时可能出现负位置；左下对齐则从 padding 开始向右/上延伸。
- 父分配大于显式最大尺寸时，只使用最大尺寸范围，在父分配范围内对齐，不会把子内容拉到上限之外。
- **显式最大尺寸与子元素最小尺寸冲突时，显式最大值优先。** 子元素可以缩小到其自身最小尺寸以下。这与无显式最大值时保留子元素最小尺寸的行为不同。
- 在没有冲突的情况下，普通子元素 min/max 均生效。先扣除 padding 并计算最终子宽度，再测量其换行高度。
- 隐藏或缺失子元素时仅保留盒子的配置和 padding；没有额外空内容高度。

`actor(actor)` / `setActor(actor)` 替换单个子元素，传 `null` 清除；`getActor()` 查询。原生 `addActor` 只接受空盒子或当前同一个 Actor；已有其他子元素时需显式替换。所有添加路径均拒绝自包含和祖先循环。

## 缓存与验证

两者沿用 `UiRetainedLayout` 的 `getMeasurementCount()` / `getLayoutCount()`。未改变的 `act`、首选尺寸查询、`validate` 不重复测量或放置，不新建布局数组。高度变化且横向几何未变时仅重新放置。子元素自身的内容改变应使用常规 `Layout.invalidateHierarchy()` 传播；容器无需逐帧扫描子元素文本。

`UiAnchorConstrainedLayoutTest` 覆盖实际几何、不同 pivot、伸展与零尺寸、min/max 冲突、换行、父尺寸不足时溢出、共享 metrics、字号变化、原生顺序与命中、移除/reparent、循环拒绝、原生 Actor 自然尺寸和 120 帧缓存稳定性。

```powershell
.\gradlew.bat :ui:test --tests '*UiAnchorConstrainedLayoutTest' -PdesktopOnly=true --max-workers=1
```
