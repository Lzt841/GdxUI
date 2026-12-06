# 组件覆盖盘点

本清单按 Element Plus 的组件分类检查 GdxUI 当前能力，目的是找出适合补入 libGDX 自绘控件库的通用组件。它描述 GdxUI 的覆盖范围，不追求复刻 Element Plus 的全部 Web 组件或 API。

当前问题的首轮修复、字体依赖优化、画廊惰性构造与验收结果见 [2026-12-06 性能优化报告](PERFORMANCE_OPTIMIZATION_2026_12_06.md)。

## 当前覆盖

| 方向 | GdxUI 已有能力 |
| --- | --- |
| 基础与布局 | Button、Label、Panel、Separator、ScrollPane、SplitPane、Accordion、ResponsiveGrid、WrapLayout、FlexLayout、StackLayout、AspectRatio |
| 表单输入 | TextField、TextArea、NumberField、Checkbox、RadioButton、Switch、Slider、RangeSlider、Select、TreeSelect、Transfer、SegmentedControl、ColorPicker、DateTimePicker、FilePicker、Form、FormItem |
| 导航 | Tabs、TreeView、下拉选择、Dropdown 操作按钮、弹窗菜单、右键菜单 |
| 数据展示 | Badge、Chip、DataTable、TreeView、Rating、Carousel、Descriptions、Statistic、图表、工作流与节点画布 |
| 反馈 | Toast、确认对话框、Tooltip、进度条、Result |

## 本轮补入

| 组件 | 补充的使用场景 |
| --- | --- |
| `UiBreadcrumb` | 展示当前位置和可返回的路径层级 |
| `UiPagination` | 在较多结果页之间切换，并支持键盘翻页 |
| `UiAlert` | 在页面内容中持续展示带语义级别的说明或错误 |
| `UiAvatar` | 展示用户、成员缩写以及在线状态 |
| `UiEmpty` | 为无数据界面提供说明、图标和可选操作 |
| `UiSkeleton` | 以轻量占位形状表示正在加载的内容 |
| `UiSteps` | 显示多阶段任务的当前进度 |
| `UiTimeline` | 按时间顺序展示活动记录 |
| `UiRating` | 支持半星、预览、触摸/键盘操作和只读展示的评分 |
| `UiCarousel` | 自定义页面、横向手势、分页按钮、键盘和可暂停的自动播放 |
| `UiResponsiveGrid` | 按可用宽度调整列数，按实际字体和内容测量行高 |
| `UiWrapLayout` | 自然宽度折行和行内对齐，适用于工具栏、标签与操作按钮 |

这些控件使用现有的 `UiContext`、主题色、字体、图标和 `UiRenderer`，示例画廊也提供相应预览。

## v1.1.0 的业务与布局扩展

新增 `UiForm`、`UiFormItem`、`UiRangeSlider`、`UiDropdown`、`UiDescriptions`、`UiStatistic`、`UiResult`，覆盖表单组织与校验、范围选择、统一操作菜单、键值详情、指标和操作结果。API 及行为边界见 [BUSINESS_COMPONENTS.md](BUSINESS_COMPONENTS.md)。

另补入需显式确认的 [UiTreeSelect](TREE_SELECT.md)、独立虚拟滚动的 [UiTransfer](TRANSFER.md)，以及 [UiFlexLayout、UiStackLayout、UiAspectRatio](LAYOUT_COMPONENTS.md)。共十二项新增 API 均在 `:ui` 模块提供；旧 `v1.0.0` 不包含这些 API。新组件使用统一字体、主题与 `UiButton`，画廊提供中英文交互示例。稳定布局与列表裁剪的计数门禁和实际 GL 截图复用 `tools/business-components-qa.gradle`，覆盖 900、390、320 宽度、明暗主题及放大字体。

## v1.2.0 的组件与布局扩展

源码六批扩展累计 30 个公开 API，包含 16 个 UI 组件和 14 个布局：`UiTagInput`、`UiCheckboxGroup`、`UiRadioGroup`、`UiCard`、`UiCollapse`、`UiSearchField`、`UiAvatarGroup`、`UiStateView`、`UiPasswordField`、`UiVirtualList`、`UiCommandPalette`、`UiCascader`、`UiMultiSelect`、`UiVirtualGrid`、`UiCalendar`、`UiDateRangePicker`，以及 `UiBorderLayout`、`UiGridLayout`、`UiMasonryLayout`、`UiAnchorLayout`、`UiConstrainedBox`、`UiDeckLayout`、`UiResponsiveLayout`、`UiUniformGrid`、`UiButtonBar`、`UiRadialLayout`、`UiMultiSplitPane`、`UiWeightedGrid`、`UiDockLayout`、`UiScaleBox`。覆盖标签与查询输入、成组选择、卡片与状态切换、头像溢出、密码编辑、Actor 池虚拟列表与卡片网格、命令执行、多级确认选择、搜索多选草稿、内嵌月历、确认式日期区间，以及区域/网格/瀑布流、锚点、尺寸限制、保留页面、断点切换、响应式操作、径向快捷工具、多区域拖动、跨行列权重、顺序停靠与设计画布缩放。

这些 API 由 `com.github.Lzt841.GdxUI:ui:v1.2.0` 提供。中英文画廊入口、使用指南和可重复验证命令见 [COMPONENT_EXPANSION.md](COMPONENT_EXPANSION.md)，发布验收范围见 [RELEASE_1_2.md](RELEASE_1_2.md)。

## 共享体验检查

2026-12-04 的后续检查已扩展到现有组件的按压取消、禁用/隐藏生命周期、嵌套滚动、字体与语言切换、菜单和对话框归属，以及画布/编辑器手势恢复。逐类别修复、381 项单元测试和 260 张新专项实际 GL 截图见 [COMPONENT_EXPERIENCE_QA.md](COMPONENT_EXPERIENCE_QA.md)。画廊的输入框、文本域和树提供可操作的模拟触摸开关。

## 后续可补充

如果继续扩展，优先考虑完善更复杂的表单组合和业务数据展示：

- `UiUpload`：文件上传；需要可替换的平台与网络适配器。
- `UiTour`：围绕真实组件位置组织引导步骤。
- `UiVirtualTree`：层级展开、异步子项与大数据可见节点池，复用现有树选择模型。
- 可变行高虚拟列表：支持换行与展开内容、高度估算和滚动锚点。

这些项目依赖额外的交互或数据模型，本轮先选取边界清晰、可以复用现有绘制与输入基础的组件。

当前源码的启动、输入生命周期、嵌套布局、大数据操作与发布验证缺口，见 [2026-12-06 项目问题与优化复核](PROJECT_AUDIT_2026_12_06.md)。该复核区分已复现缺陷、性能热点和平台验证边界，建议先完成这些修正再继续扩大组件范围。
