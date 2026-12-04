# 全组件交互与布局检查记录

日期：2026-12-04。此轮在 Markdown 文字选择之后，按现有组件类别检查共享交互、控件生命周期、字号与语言切换、窄屏布局及动画反馈。这里记录已经实现和验证的行为；专业编辑器的全部产品能力及真实移动设备验收仍需分别推进。

后续输入框/文本域的触摸手柄、释放后菜单和已有选区保留，单独记录在 [触摸文本编辑](TOUCH_TEXT_EDITING.md)。该专项的新增截图与结果独立统计，下面的 381 项测试与 260 张新增截图保留为前一轮记录。

## 本轮修复

| 类别 | 涉及组件 | 已修复或完善的行为 |
| --- | --- | --- |
| 共享输入状态 | `UiControl`、Button、Checkbox、RadioButton、Switch | 失去焦点、禁用、隐藏、离开 Stage 时取消按压；鼠标与键盘不能重复触发同一次操作；Tab 跳过禁用子树；Radio 跳过不可用项；Switch 在动画最终帧和减少动态效果切换时请求重绘 |
| 数字与选择 | `UiNumberField`、`UiSlider`、`UiSelect`、`UiSegmentedControl`、`UiChip` | 小数使用短格式；非步长对齐的输入按方向进入下一个刻度；失焦归一化；只读时关闭内嵌加减操作；极小步长用双精度计算；在控件外松开不提交；下拉拥有者失效时关闭菜单并恢复有效焦点 |
| 文本 | `UiLabel`、`UiTextField`、`UiTextArea` | Label 按实际 medium 字体测量与居中，行高响应字号；换行宽度改变时通知祖先重排；语言同步进入测量阶段；缓存换行与省略结果；触摸手柄保留抓取偏移、跨行与反向拖选正确，多指不覆盖当前手势；禁用后关闭菜单和原生输入会话，忽略旧会话回调；同文本赋值保留选区与撤销状态 |
| 文本滚动 | `UiTextArea`、`UiScrollPane` | 文本域锁定主轴并记录实际消费距离，在边缘只转交剩余拖动与滚轮量，避免重复滚动；字号同步作用于可视行、命中、光标和选区；全文字素边界一次扫描，按可视行计算 advances |
| 离屏选择端点 | `UiTextField`、`UiTextArea` | 文字端点滚出可视区时同时停止绘制和命中对应手柄；可见边缘端点保留手柄正常外伸。截图发现的“手柄浮到文本域上方标题”问题已修复，并增加真实 framebuffer 对比 |
| 集合 | `UiDataTable`、`UiTreeView` | 同一行/表头按下并松开才提交；排序保留选中对象；表格按可视行绘制并支持键盘揭示选中行；树支持显式鼠标/触摸模式、触摸平移、边缘交接、长按菜单；折叠后选中隐藏子项会提升至可见祖先 |
| 导航与折叠 | `UiBreadcrumb`、`UiPagination`、`UiTabs`、`UiAccordion` | Breadcrumb/Pagination 正确注册 Stage touch focus；反复点击当前页或间隔不再锁死；分页紧凑布局；Tab 手势取消；Accordion 折叠时立即排除内容命中和 Tab，递归取消子项已捕获的触摸，并按实际宽度重排 |
| 展示与反馈 | `UiBadge`、`UiAlert`、`UiEmpty`、`UiSteps`、`UiTimeline` | Badge 与 Alert 支持实时本地化及字号；Alert 描述从文本块顶部向下绘制，完整保留换行高度；Empty 替换操作按钮复用同一 Cell；步骤首尾文字留在各自区域；Timeline 缓存按宽度/字体代数失效，宽度变化通知父布局 |
| 被动显示 | `UiAvatar`、`UiSkeleton`、`UiPanel`、`UiProgressBar`、`UiSeparator` | Avatar 根据实际分配尺寸绘制，在长方形 Cell 中保持居中的圆形，缩写受边界约束；Skeleton 在隐藏祖先下停止动画重绘请求；半径和尺寸拒绝非有限数；Panel 样式、Progress 颜色变化请求重绘；Separator 随画廊复查 |
| 弹层 | `UiOverlays` 的菜单、Dialog、Tooltip、Toast | 仅保留一个临时菜单；菜单响应实时缩放，行高至少 44 逻辑单位，Home/End 揭示所选行；关闭菜单/下层对话框不破坏顶层焦点；模态打开清除背景滚轮归属；长标题独立换行，正文受限滚动，操作区保留；Tooltip 仅取消自己的延迟动作；Toast 按窄屏和大字号换行增高 |
| 选择器 | `UiColorPicker`、`UiFilePicker`、`UiDateTimePicker` | 拥有者失效时关闭弹层；预设编辑使用铅笔小图标；RGBA 预设应用、选中比较、编辑保存都保留透明度；文件网格上下键按列数移动，左右键按项移动，保存模式同步文件名。现有日期模式/范围/秒精度与确认按钮继续参加画廊和小视口回归 |
| 布局与窗体 | `UiScrollPane`、`UiSplitPane`、`UiWindow`、`UiNativeTitleBar` | 修正 scrollTo 纵坐标换算；SplitPane 与嵌套滚动继续回归；标题栏按钮按完整二维边界确认释放，从按钮拖出标题栏不调用系统操作，标题按 medium 字体省略 |
| 画布 | `UiCanvas`、节点图、流程图、工作流、思维导图 | 公开 `cancelGesture()`；隐藏、禁用、移除或切换 Stage 时取消编辑、恢复编辑前快照，忽略过期事件；下一次正常编辑仍产生正确撤销记录。节点/连线编辑、端口、曲线控制点、框选、缩放与菜单继续参加图形编辑回归 |
| 代码编辑器 | `UiCodeEditor` | 禁用后不再截获父滚动或修改自身滚动；禁用/隐藏/移除时清理手势观察者；窄于 360 逻辑单位时替换输入独占一行、操作进入第三行；去掉重叠的重复命中计数 |
| 图表与文档 | `ChartView`、Markdown、SVG | 保留既有图表入场/更新/图例/悬停动画并重新验证 13 个图表类型；Markdown 选字、长文档滚动缓存与 SVG 动态几何/仅颜色动画参加回归，详见各专项报告 |

## 截图检查发现的共用问题

`UiScrollPane.scrollTo` 原来使用最大可滚动距离代替完整内容高度，同时纵向揭示比较方向不正确。键盘 End 虽改变了菜单选项，末项仍未进入视口。新实现把 actor 底部原点坐标转换为顶部原点的滚动距离，再进行最小移动、居中或边界约束。它同时修复菜单、Tab 遍历和表格行揭示；新增四项纯几何回归，并用长菜单末项截图确认。

200% 字号检查还发现 Label/Timeline 的换行高度在父 Table 保留了旧宽度下的结果，以及 Alert 多行说明从底部开始绘制的问题。对应组件现在在宽度变化时使祖先布局失效，测量、基线与行高使用同一字体缩放。

最终逐图复查发现选择端点滚出文本域后，手柄仍在裁剪外绘制且可以命中。单行和多行编辑器现共用端点可视几何检查。GL 用同一滚动状态比较“保留选区/清除选区”的 framebuffer，输入框外像素变化必须为零，同时验证离屏端点没有触摸命中；可见末端仍可拖动。

## 验证结果

所有 Gradle 和 GL 任务在同一工作区串行执行。最后离屏手柄修复后重新运行了 `:ui:test` 与输入/选择器 GL 专项；其余模块单元测试、全量画廊及各专项的本轮成功结果保留在下列日志中。

| 单元测试模块 | 测试数 | 失败 / 错误 / 跳过 |
| --- | ---: | --- |
| `ui` | 335 | 0 / 0 / 0 |
| `ui-editor` | 8 | 0 / 0 / 0 |
| `ui-freetype` | 6 | 0 / 0 / 0 |
| `ui-lwjgl3` | 7 | 0 / 0 / 0 |
| `ui-markdown-commonmark` | 6 | 0 / 0 / 0 |
| `ui-svg-batik` | 19 | 0 / 0 / 0 |
| **合计** | **381** | **0 / 0 / 0** |

新增三个 GL 专项共 **260 张实际截图**，包含亮/暗主题：

| 专项 | 尺寸 | 截图 | 覆盖 |
| --- | --- | ---: | --- |
| `componentExperienceQa` | 900×800、390×844 | 112 | 28 状态 × 2 主题 × 2 尺寸：字体、显示控件、焦点、数值、导航、树表格、菜单、弹层、标题栏 |
| `componentLifecycleQa` | 900×800、320×640 | 40 | 图编辑取消/撤销、禁用代码编辑器的嵌套滚动、窄屏查找替换；分别 200/194 项断言，零失败 |
| `pickerInputExperienceQa` | 900×800、390×844 | 108 | 触摸长按/手柄/多指/离屏端点、200% 字号、文本域滚动交接、文件网格、RGBA 编辑保存 |

同时通过的回归包括：桌面画廊 154 张、4 张独立原生 GLFW 窗口截图、窄屏画廊 158 张、极小视口交互 104 张、Markdown 选择 112 张、图编辑 104 张、图表动画 91 张及 657 项断言、渲染性能场景 3 张。截图统计不把旧的专项结果算作本轮新增；生成的总索引还包含之前轮次的其他专项。

性能场景使用 123,748 个 UTF-16 单元/2,400 行代码。140 个稳定滚动帧内没有完整 Markdown 重排；仅 fill/opacity 变化的 SVG 140 帧内几何上传为零，GPU Mesh 对象保持。该次本地应用渲染 CPU median/p95 为 3.594/5.102 ms，不能外推为移动设备帧率。

日志：

- [完整回归](../build/component-experience-full-qa.log)
- [最终组件和画廊回归](../build/component-experience-visual-final-qa.log)
- [离屏手柄修复后的回归](../build/component-selection-visibility-final-qa.log)
- [本地渲染性能报告](../build/visual-qa/renderer-performance/performance-report.txt)

## 复现

运行本轮单元测试和三个新专项：

```powershell
.\gradlew.bat -I tools/component-experience-qa.gradle `
  -I tools/component-lifecycle-qa.gradle -I tools/picker-input-experience-qa.gradle `
  :ui:test :ui-editor:test :ui-freetype:test :ui-lwjgl3:test `
  :ui-markdown-commonmark:test :ui-svg-batik:test `
  :lwjgl3:componentExperienceQa :lwjgl3:componentLifecycleQa `
  :lwjgl3:pickerInputExperienceQa :lwjgl3:visualQa :lwjgl3:visualQaTouch `
  -PdesktopOnly=true -PvisualQaWidth=900 --console=plain --max-workers=1 `
  '-Dorg.gradle.jvmargs=-Xms96m -Xmx512m -XX:ActiveProcessorCount=2 -XX:ReservedCodeCacheSize=96m -Dfile.encoding=UTF-8' `
  '-Dorg.gradle.logging.level=lifecycle'
```

其他专项命令见 [VISUAL_QA.md](VISUAL_QA.md)。单独复查最后的输入修复可运行：

```powershell
.\gradlew.bat -I tools/picker-input-experience-qa.gradle `
  :ui:test :lwjgl3:pickerInputExperienceQa -PdesktopOnly=true `
  --console=plain --max-workers=1 `
  '-Dorg.gradle.jvmargs=-Xms96m -Xmx512m -XX:ActiveProcessorCount=2 -XX:ReservedCodeCacheSize=96m -Dfile.encoding=UTF-8'
```

`tools/visual_gallery.py` 从实际 framebuffer PNG 生成 [截图索引](../build/visual-qa/index.html) 与分页联系图，跳过失败诊断、输入资产及派生联系图。两个排查过程中保留的失败截图已移入 `build/qa-diagnostics/`，最终同名正常状态均通过。

## 演示入口与范围

画廊新增单行输入、多行输入和树的“模拟触摸”开关，以及树的全部展开/折叠操作。应用或测试可显式设置 `UiTextField.InteractionMode`、`UiTextArea.InteractionMode`、`UiTreeView.InteractionMode` 为 `AUTO/MOUSE/TOUCH`；AUTO 在 Android/iOS 使用触摸流程，Web 不再无条件模拟触摸。新增演示说明、Alert 和 Empty 使用共享中英语言目录。

该验证使用桌面实际 GL 和注入的 Scene2D 事件，未操作用户文件；文件专项使用内存文件系统。它不能替代 Android/iOS 真机的软键盘、系统菜单、剪贴板或 IME 验收，也不能证明每个平台都具有原生输入法的完整组合文本能力。日期/颜色/文件平台接口和现有功能边界见 [PICKERS.md](PICKERS.md)；画布编辑与扩展接口见 [GRAPH_CANVAS.md](GRAPH_CANVAS.md)。
