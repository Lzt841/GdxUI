# 多区域拖动分隔布局

`UiMultiSplitPane` 位于 `com.lzt841.gdxui.layout`，自 `v1.2.0` 起由核心 `:ui` 提供。它保留多个真实 Actor，以多个分隔条调整相邻面板的尺寸。

```java
UiMultiSplitPane workspace = new UiMultiSplitPane(ui)
    .dividerSize(8)
    .pad(8)
    .add(navigation, 1)
    .add(editor, 3)
    .add(inspector, 1)
    .minimum(navigation, 100)
    .minimum(editor, 160)
    .minimum(inspector, 100);
```

## 分配和尺寸

- 默认 `Orientation.HORIZONTAL`，按添加顺序从左到右；`.orientation(VERTICAL)` 按上到下。构造器也可传入方向。
- `.add(actor, weight)`、`.weight(actor, value)` 设置非负权重。先满足各可见子项最小尺寸，再按权重分配剩余空间；所有可见权重为零时均分剩余空间。
- `.minimum(actor, value)` 是主轴额外最小值，随 spacing 倍率缩放，并与子项本身的最小尺寸取较大值。子项正值最大尺寸限制上限；冲突时最小尺寸优先。
- 达到最大尺寸的面板将剩余份额分配给其他面板。全部达到最大值后保留末端空白；不会为填满空间突破最大值。
- 父尺寸小于总最小尺寸、padding 和分隔条之和时，面板保留最小尺寸并向右或下溢出。应用应减少面板数量、调整最小值，或提供外部滚动/响应式切换。
- `.dividerSize(value)` 是实际分隔间隔与命中宽度，默认 8；不在子项区域内额外扩大命中带。0 隐藏分隔间隔并关闭指针命中，但仍可用键盘/API调整。
- `.pad(top,right,bottom,left)` 使用现有 padding 度量；分隔宽度、显式 minimum、keyboardStep 使用 spacing 度量。没有新字体或纹理依赖。
- 隐藏面板不占尺寸与分隔条，保留配置；原生重排保留各 Actor 的权重/最小值。移出布局后配置清理，再添加时恢复默认配置。
- 横向先给面板最终宽度再测量换行高度；纵向先给可用横向宽度再测量各面板自然高度。仅高度变化复用横向测量结果。

## 拖动与滚动仲裁

按住实际分隔间隔后，沿主轴移动超过 6 个逻辑单位才开始拖动。横分隔的左右拖动归分隔布局，上下手势留给外层滚动；纵分隔正好相反。`UiGestureTarget` 与现有 `UiScrollPane` 的仲裁协作，不修改旧分隔组件或滚动组件。

确定拖动后，即使指针移出分隔条或手势方向改变，仍保持当前拖动所有权直到松开/取消。另一个触点或右键不会替换活动指针。隐藏、移除、结构变化、方向/尺寸变化或禁用会结束拖动，后续陈旧移动不会继续修改面板。

每次有效拖动仅改变分隔两侧当前的实际分配，不移动其他面板的边界；不得低于两个面板的最小尺寸或超过最大尺寸。接受后把当前可见面板超过最小尺寸的部分保存为新权重，后续窗口变化按这些比例分配。隐藏面板的旧权重保持不变。

## 键盘、光标与 API

点击分隔条会选择它并尝试给布局键盘焦点。也可 `selectDivider(index)` 后由宿主显式 `stage.setKeyboardFocus(workspace)`。只有布局自身收到按键时才调整，不截获内部文本编辑器或按钮的方向键。

| 操作 | 行为 |
| --- | --- |
| 横向 Left / Right | 左右移动当前分隔 |
| 纵向 Up / Down | 上下移动当前分隔 |
| Home / End | 到达相邻两项允许的最小/最大边界 |
| PageUp / PageDown | 选择前一个/后一个分隔 |
| `.keyboardStep(value)` | 设置方向键逻辑步进，默认 10 |
| `.moveDivider(index, delta)` | 显式调整；正值表示横向右移、纵向下移 |

读取接口：`getPaneSize(actor)`、`getWeight(actor)`、`getMinimum(actor)`、`getVisiblePaneCount()`、`getDividerCount()`、`getDividerPosition(index)`、`getSelectedDivider()`、`isDragging()`。分隔位置返回局部 x 或 y 中心坐标；隐藏面板的实际主轴尺寸查询返回 0。

悬停/拖动显示对应横向或纵向 resize 系统光标。`setDisabled(true)` 禁止指针和键盘调整，不修改子控件的 enabled 状态，也不禁止应用更新布局配置。

## 变更事务

`.moveDivider` 和用户拖动/键盘调整在整个布局上派发标准可取消 `ChangeEvent`，接受后调用 `.onChange(Consumer<UiMultiSplitPane>)`。无尺寸变化时不发事件。事件监听器可读取候选实际尺寸；取消或监听器抛错会恢复所有旧权重与分配，接受回调仅在成功后运行。

不要在预览事件内修改同一布局的权重、结构、方向或尺寸配置；进一步更新放在接受后的 onChange。直接修改应用 Actor 的可见性等外部副作用无法回滚。拖动取消只结束手势，先前已接受的调整保留，不会整段撤销。

## 保留缓存与验证

继承 `UiRetainedLayout` 的 `getMeasurementCount()` 与 `getLayoutCount()`。稳定帧复用测量和放置；子布局 invalidation、结构/显隐、字体 generation、spacing/padding 变化会更新相关缓存。

`UiMultiSplitPaneTest` 覆盖加权分配、最小/最大值、仅邻项移动、可取消事务、异常/重入回滚、横纵手势、窄命中带、外层滚动协议、焦点不截键、隐藏/移除/多指/方向/尺寸恢复、键盘控制和 120 个静态帧计数。桌面 GL Gallery 用真实 Stage 输入进一步验证分隔与滚动集成。
