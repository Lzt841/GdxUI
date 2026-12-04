# 响应式布局、评分与轮播

`layout` 原先只有 `UiSplitPane`；本轮增加两个专用布局，避免业务界面反复手算列数和按钮折行。`widget` 增加可交互的评分与自定义内容轮播。所有可见文字继续使用自绘 `UiLabel` / `UiButton` 和统一字体，不使用 libGDX 的 Label/TextField。

## 响应式网格

```java
UiResponsiveGrid grid = new UiResponsiveGrid(ui)
    .minColumnWidth(160).maxColumns(3).gap(12).pad(8);
grid.add(firstCard).add(secondCard).add(thirdCard);
container.add(grid).growX().minWidth(0);
```

列宽按可用空间等分，列数限制为最小列宽与最大列数允许的数量。窄于最小列宽时保留一列并适应实际宽度。每行先用分配后的列宽测量所有子组件的自然高度，再取最大高度，CJK 换行和字体缩放能够影响实际行高。内容从顶部排列；隐藏项不保留空槽。

`gap` 使用 `UiMetrics.gap`，`pad` 使用 `UiMetrics.padding`，最小列宽使用逻辑 UI 单位。布局自身不处理滚动；内容可能很高时放在 `UiScrollPane` 内，滚动归属仍由统一滚动容器负责。

## 自动折行布局

```java
UiWrapLayout actions = new UiWrapLayout(ui)
    .gap(8, 10).align(UiWrapLayout.Align.START);
actions.add(review).add(export).add(publish);
container.add(actions).growX().minWidth(0);
```

按各组件的 `getPrefWidth()` 放置动作、标签或混合内容，空间不足时另起一行。超宽组件缩至可用宽度，再按新宽度测量高度；行内垂直居中。提供 `START`、`CENTER`、`END`、`SPACE_BETWEEN`。最后一项单独成行时，两端分布不会把它强行拉伸。

自然宽度随本地化文案、字体和控件配置重新计算。普通 `Actor` 没有 Layout 自然尺寸协议，因此通过 `add(actor)` 记住其初始宽度，保证窗口先缩小再变大后可恢复；修改普通 Actor 的自然宽度时，移除后重新添加。

## 评分

```java
UiRating rating = new UiRating(ui).stars(5).halfSteps(true).value(3.5f);
rating.onChange(value -> save(value));
rating.readOnly(true); // 只展示；保留既有值
```

鼠标悬停和触摸按下预览评分，松手才提交；横向拖动可连续选择，纵向滑动不提交评分。左右或上下方向键调整一个步进，End 选择满分，Home/Delete 清空；`allowClear(false)` 禁止通过再次点当前值与清除快捷键清空。只读和禁用态停止交互。

默认五星，可设置 1–10 星。半星按裁剪后的矢量星形填充绘制，悬停/数值变化使用共享 `UiMotion`，减少动态效果时立即更新。`ChangeListener` 可取消一次值变化，取消时恢复旧值；`onChange` 仅在接受后调用。

## 自定义内容轮播

```java
UiCarousel carousel = new UiCarousel(ui)
    .addPage(firstPage).addPage(secondPage).addPage(thirdPage)
    .loop(true).autoplay(5);
carousel.onChange(index -> selectedPage = index);
```

页面接受任意 Actor。默认不自动播放、不循环。底部前后按钮和分页点提供明确的操作目标，窄宽或页面较多时改为当前页文案。分页按钮支持左右方向键、Home/End、Tab 和常规 Enter/Space 激活。按钮可访问名称和当前页文案来自中英目录。

只有超过阈值的横向滑动才切页，纵向滑动交给外层滚动容器。页面中的输入框、评分、画布等 `UiGestureTarget` 若声明拥有横向手势，轮播不夺取；嵌套水平 `UiScrollPane` 能继续消费时同样保留其手势。确认由轮播拥有的横向滑动会取消原按钮按下，避免一次操作同时触发按钮和切页。

普通相邻页切换使用 `UiMotion`；跨多页及循环回到首尾时直接切换，避免动画穿过全部中间页面。页面内容裁剪在轮播范围内，非活动页不接收触摸；切换前后保留页面原有的 `Touchable` 策略。开启自动播放后，悬停、焦点位于轮播内、触摸中、隐藏或禁用均暂停计时。`ChangeListener` 可以取消分页变化。

## 演示和验证

Components 页增加 Rating、Carousel、Responsive grid、Wrapping layout 四个演示，Layouts 页也提供两种布局的完整预览。新增文案均接入中英目录，搜索可匹配当前语言的名称和说明。

单元专项包含宽度重排、隐藏项折叠、共享间距、自然宽度恢复、布局对齐、评分取消/只读、触摸纵向意图、轮播取消、自动播放暂停和嵌套控件的手势归属。真实 GL 夹具在 900×800、390×844、320×640 和亮暗主题下检查几何、200% 字体、按下/松手、键盘和轮播手势：

```powershell
.\gradlew.bat -I tools/extended-components-qa.gradle -PdesktopOnly=true `
  :ui:test :lwjgl3:extendedComponentsQa --console=plain --max-workers=1
```

输出在 `build/visual-qa/extended-components/<尺寸>/`，含 `interaction-report.txt` 与 `capture-manifest.tsv`。本文件不将新增用例或计划截图数当作已通过，验收以实际构建日志和截图为准。

首轮专项已实际通过三尺寸共 78 张截图，并逐组打开全部 12 张汇总图。检查发现冷启动时按钮的 CJK 增量字形尚未生成，折行布局会保留初次回退字形的自然宽度，造成同一宽度下冷、热字体出现不同折行。公共渲染链路现改为 `UiContext.updateFonts()`：每次确有字形或字体页加载时，统一使整棵布局树失效一次；空闲帧不遍历布局树。独立渲染循环应使用这个方法代替直接调用 `ui.fonts().update()`。

该修复增加两项无 GL 回归，覆盖实际增量 provider 改变字形宽度后的既有布局重排、一次预算生成多个字形时每个祖先仅失效一次，以及空闲帧不再失效。GL 夹具也增加亮暗两轮字形冷/热状态下的完整折行几何一致性断言。修复后的核心 395 项单测与三尺寸 78 张重捕均已实际通过，记录在 `build/ui-performance-regression.log`。
