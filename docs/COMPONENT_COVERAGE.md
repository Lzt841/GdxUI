# 组件覆盖盘点

本清单按 Element Plus 的组件分类检查 GdxUI 当前能力，目的是找出适合补入 libGDX 自绘控件库的通用组件。它描述 GdxUI 的覆盖范围，不追求复刻 Element Plus 的全部 Web 组件或 API。

## 当前覆盖

| 方向 | GdxUI 已有能力 |
| --- | --- |
| 基础与布局 | Button、Label、Panel、Separator、ScrollPane、SplitPane、Accordion、ResponsiveGrid、WrapLayout |
| 表单输入 | TextField、TextArea、NumberField、Checkbox、RadioButton、Switch、Slider、Select、SegmentedControl、ColorPicker、DateTimePicker、FilePicker |
| 导航 | Tabs、TreeView、下拉选择、弹窗菜单、右键菜单 |
| 数据展示 | Badge、Chip、DataTable、TreeView、Rating、Carousel、图表、工作流与节点画布 |
| 反馈 | Toast、确认对话框、Tooltip、进度条 |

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

## 共享体验检查

2026-12-04 的后续检查已扩展到现有组件的按压取消、禁用/隐藏生命周期、嵌套滚动、字体与语言切换、菜单和对话框归属，以及画布/编辑器手势恢复。逐类别修复、381 项单元测试和 260 张新专项实际 GL 截图见 [COMPONENT_EXPERIENCE_QA.md](COMPONENT_EXPERIENCE_QA.md)。画廊的输入框、文本域和树提供可操作的模拟触摸开关。

## 后续可补充

如果继续扩展，优先考虑完善更复杂的表单组合和业务数据展示：

- `UiForm` / `UiFormItem`：统一标签、校验错误、必填标记和字段布局。
- `UiCascader` 与 `UiTreeSelect`：层级数据选择。
- `UiUpload` 与 `UiTransfer`：文件上传和双栏数据迁移；需要可替换的平台适配器。
- `UiResult`、`UiDescriptions` 与 `UiStatistic`：结果页、键值详情和指标卡。
- `UiDropdown`：给任意控件附加统一的操作菜单；当前弹出菜单主要通过 `UiOverlays` 使用。

这些项目依赖额外的交互或数据模型，本轮先选取边界清晰、可以复用现有绘制与输入基础的组件。
