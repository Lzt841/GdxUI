# 缩放画布容器

`UiScaleBox` 位于 `com.lzt841.gdxui.layout`，自 `v1.2.0` 起由 `:ui` 提供。它保留一个真实 Actor，通过私有 Scene2D 变换容器将固定设计画布或自然尺寸内容缩放到可用视口。

这个组件适合界面预览、设计画布、缩略图和固定尺寸的图形面板。Scene2D 缩放会重新采样已经栅格化的位图文字，非整数缩放时可能出现模糊或不均匀的笔画。普通表单、编辑器和以阅读为主的页面应优先使用原生尺寸的响应式布局。`UiScaleBox` 不修改字体加载、字形栅格化、过滤、抗锯齿或文字基线。

```java
UiScaleBox preview = new UiScaleBox(ui, designCanvas)
    .contentSize(1280, 720)
    .mode(UiScaleBox.Mode.FIT)
    .allowUpscale(false)
    .align(Align.center)
    .pad(8)
    .clip(true);
```

## 尺寸与缩放

`contentSize(width, height)` 指定缩放前的逻辑设计尺寸，两个值必须有限且大于零。子 Actor 分配为这个设计尺寸；不读取其首选尺寸。`naturalSize()` 回到自然测量：Layout 子项按最小/首选/最大尺寸求逻辑尺寸，先分配逻辑宽度，再读取可能换行的首选高度；普通 Actor 使用其接入容器前的尺寸，或应用后续显式修改的尺寸。

自然尺寸模式下，父视口宽度不参与文字重排：子项的自然设计画布保持稳定，视口尺寸变化由变换解决。需要按可用宽度重排内容时，请使用其它布局。

| 模式 | 行为 |
| --- | --- |
| `FIT`（默认） | 等比缩放到完整容纳内容，可能留白 |
| `FILL` | 等比缩放到覆盖视口，内容可能超出视口并被裁剪 |
| `STRETCH` | 横纵方向独立缩放到视口，可能改变宽高比 |
| `NONE` | 保留 1:1 的逻辑尺寸，只按 alignment 放置 |

`allowUpscale(false)` 将横纵倍率分别限制在不超过 1；缩小仍然允许。对于 FILL，限制放大后可能无法覆盖整个视口，这是显式限制的结果。没有内容、自然宽高为零或可用视口任一方向为零时，内容倍率为零，拒绝命中，避免除零和非有限坐标。

## 对齐、边距和裁剪

`pad(all)`、`pad(top, right, bottom, left)` 使用共享 padding 指标，随 spacingScale 和 paddingScale 调整。padding 定义可用视口，其自身不参与内容缩放。被分配尺寸小于 padding 时，视口收缩为零。

`align(Align.center)` 默认为居中，支持 Scene2D 的 left/right/top/bottom 组合。留白或超出部分以该对齐为支点；例如 FILL + topRight 会优先保留内容右上区域。冲突的左右或上下标志会被拒绝。

默认 `clip(true)`，仅绘制内视口；关闭后允许视觉内容超出，但输入仍限制在内视口，避免预览覆盖相邻控件的交互区域。矩形裁剪沿用 Scene2D 的 scissor 行为，在旋转祖先下是屏幕轴对齐包围裁剪，不能作为任意旋转形状的遮罩。

绘制在容器自身的变换下裁剪，并在结束或子项绘制抛错时恢复 Batch 变换；成功压入的裁剪区域始终与 `clipEnd` 配对。

## Actor 和输入

子项保持原对象、文本模型、选区和已有 Stage 焦点。缩放写在私有 wrapper 上，保留子项自己设置的 origin、rotation、scale、visible 和 Touchable。容器管理子项的逻辑位置/尺寸；子项自己的额外变换仍会叠加，尺寸测量不包含这个额外变换的外接矩形。

输入命中先检查内视口，再通过 Scene2D 的标准逆变换进入设计坐标。实际 InputListener 收到的是缩放前的逻辑坐标，点击和拖动共享同一个坐标变换。缩放不会复制编辑器或重建焦点持有者。原生平台编辑器的像素位置仍依赖宿主适配器使用真实 Actor 的 stage 坐标。

自身隐藏和跨 Stage 移除立即结束子树按压与原生编辑会话；祖先隐藏在下一次 `act` 或验证时处理。隐藏子树同时阻断旧键盘和获焦事件。正常的非零视口缩放、对齐和尺寸调整保留编辑焦点与模型。如果宿主暂停整个子树更新，应显式隐藏容器以立即结束原生输入。

`getActor()` 返回应用的内容 Actor。这个 Actor 的直接 parent 是私有变换容器；使用 `actor(...)`、`setActor(...)`、`getActor()` 管理内容，不应修改私有 wrapper。

- `setActor` 替换内容；null 清空。内容、纹理和其它外部资源始终由应用拥有，容器不会 dispose 它们。
- 原生 `addActor`/`addActorAt(0, ...)` 在已有内容时拒绝第二个 Actor，并在拒绝前保留它原来的 parent。
- `addActorBefore`/`addActorAfter` 不支持单内容替换；使用 `setActor`。
- `clearChildren()`、`removeActor(content)` 和 `removeActorAt(0, ...)` 清空内容并保留 wrapper，容器可以复用。
- 子项被外部移走后，容器在同步时清除引用；自身、祖先和内部 wrapper 不能成为内容，避免父子环。

## 测量缓存与诊断

自然测量跟踪内容失效、显隐、普通 Actor 显式尺寸、字体 generation 及间距/padding 指标。固定设计尺寸直接读取声明值，子项布局失效只安排放置/验证，不读取自然尺寸。

父尺寸或模式、对齐、放大策略变化只重新放置已测得的设计画布，不重新读取自然尺寸。静态帧保留测量和放置结果。隐藏子项不贡献设计画布首选尺寸，容器仅报告 padding；重新显示后按原配置恢复。可缩放容器的最小尺寸仅为 padding，允许父布局继续缩小视口。

固定模式下，应用直接修改子项逻辑尺寸后，下一次验证会重新分配声明的设计尺寸，只触发放置，不读取自然尺寸。

| 读取接口 | 返回值 |
| --- | --- |
| `getContentWidth()` / `getContentHeight()` | 当前缩放前的逻辑尺寸 |
| `getContentScaleX()` / `getContentScaleY()` | 当前 wrapper 缩放倍率 |
| `getViewportBounds(Rectangle out)` | 容器本地坐标的 padding 内视口 |
| `getMeasurementCount()` / `getLayoutCount()` | 完成的测量和放置次数 |
| `isContentSizeFixed()` | 是否使用显式设计尺寸 |

所有读取和修改都应在渲染线程执行。`getViewportBounds` 复用调用者提供的 Rectangle，不创建每帧临时对象。

## 检查

```powershell
.\gradlew.bat :ui:test --tests '*UiScaleBoxTest' -PdesktopOnly=true --max-workers=1
```

专项覆盖四种模式、放大限制、对齐与 padding、固定/自然尺寸、换行测量顺序、父尺寸变化复用、字体/指标/显隐失效、普通 Actor 原始尺寸、子项变换保留、输入逆变换、实际点击/拖动坐标、真实编辑器状态和焦点保留、原生增删与环检查、零视口及异常绘制时 Batch 变换恢复。真实 OpenGL 裁剪画面由画廊 QA 另外检查。
