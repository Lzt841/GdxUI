# 操作栏与径向布局

这两个布局自 `v1.2.0` 起在核心 `:ui` 模块的 `com.lzt841.gdxui.layout` 包中提供。它们使用现有 Actor，不引入字体、纹理或绘制后端。

## UiButtonBar

适合确认/取消栏、表单提交区和自适应操作组。默认按添加顺序横向排列并靠右，空间不够时将**整栏**改成从上到下的纵排：

```java
UiButtonBar actions = new UiButtonBar(ui)
    .gap(8)
    .pad(12)
    .equalWidth(true)
    .add(new UiButton(ui, "Cancel"))
    .add(new UiButton(ui, "Save", UiButton.Variant.PRIMARY));
```

- `.mode(Mode.AUTO)` 是默认值：实际宽度低于横排首选宽度与 padding/间距之和时纵排，临界宽度相等时仍横排。`.mode(HORIZONTAL)` 或 `.mode(VERTICAL)` 可固定方向。
- `.isStacked()` 查询当前方向。`.equalWidth(true)` 统一横排单元格宽度；子项正值最大宽度仍生效，因此某些子项可能小于格子。
- `.fillStacked(true)` 默认让纵排子项填满可用宽度（尊重各自最大值）；设为 false 时保留自然宽度，或在 equalWidth 模式下使用同一自然宽度。
- `.align(Align...)` 控制整组及较小子项的对齐，默认 `Align.topRight`。横排不足最小宽度或纵排不足最小高度时仍保留子项最小值，因此可以按对齐方向溢出；应用应提供足够区域或滚动。
- `.gap(value)` 使用 spacing 倍率，`.pad(top,right,bottom,left)` 使用现有 padding 倍率。
- 纵排先分配最终宽度，再测量换行高度。横排分配不足时可在首选与最小尺寸间收缩；多余横向空间不自动扩张自然按钮。
- 子 Actor 不被复制、重新挂载或替换，横纵切换不产生值变更，不主动修改焦点、草稿、光标和选区。也可添加非按钮 Actor，但交互与语义由这些 Actor 本身负责。
- 隐藏子项不占位；原生重排、移除、重新挂载后跟随新的 Actor 顺序。空栏只保留 padding。

`UiWrapLayout` 适合多行自然折行，`UiButtonBar` 适合整组在“一行”和“一列”之间切换的操作区。

## UiRadialLayout

围绕中心排列快捷工具、圆形入口或部分圆弧上的 Actor，不旋转或缩放子项文字：

```java
UiRadialLayout tools = new UiRadialLayout(ui)
    .startAngle(180)
    .sweepAngle(-180)
    .radius(0) // 自动根据可用宽高计算半径
    .pad(12)
    .add(firstTool)
    .add(secondTool)
    .add(thirdTool);
```

- 默认从上方 `90°` 开始，按 `-360°` 顺时针排列。`0°` 指右，`90°` 指上；正 sweep 逆时针、负 sweep 顺时针。
- `.startAngle(value)` 接受有限角度并归一化到 `[0,360)`；`.sweepAngle(value)` 接受 `[-360,360]`。零 sweep 表示有意重叠。
- 完整圆按 N 等分，首尾不重复；不足一圈的圆弧按 N-1 等分并包括两端。单项始终放在 startAngle 方向。隐藏子项不占角度。
- `.radius(0)` 自动选择能放进 padding 内区的保守半径，并预留最大子项的边界。它以完整圆的范围估算空间，部分圆弧不会自动挤满非对称区域，也不提供碰撞消解。
- `.radius(positive)` 使用显式半径，随 spacing 倍率缩放；父容器过小会出现有意溢出。自动模式的自然首选半径为 48 个 spacing 单位；最小尺寸允许半径降至零。
- 子项采用自然尺寸并尊重最小/最大值；宽度受可用内区限制后再测量换行高度。父尺寸低于子项最小尺寸时仍可溢出。
- `.align(Align...)` 设置子项相对于圆弧点的锚定边：默认中心；`Align.left` 把子项左边放在该点，`Align.top` 把上边放在该点。边锚定会预留对称余量，自动半径因此可能更小。
- `.getActualRadius()` 返回最近布局的实际半径；`.getChildAngle(actor)` 返回该可见子项的当前角度，隐藏项返回 NaN，非子项抛错。`getRadius()` 返回配置值（0 表示自动）。
- 布局没有另建弹窗、键盘选择、点击处理或资源所有权；直接使用各子控件自身的行为。显式溢出时如需裁剪应由外层滚动/裁剪容器负责。

两种布局都继承 `UiRetainedLayout` 的测量/放置计数与字体 generation、spacing、padding 和子项结构同步。稳定帧不重新测量/放置，仅高度变化复用横向测量；径向布局只更新半径与位置。

回归测试为 `UiButtonBarRadialLayoutTest`，包括横纵临界宽度、换行、最小/最大值、圆弧端点、单项/空/零尺寸、隐藏/重排/重新挂载、焦点保留、度量刷新及 120 个静态帧计数。
