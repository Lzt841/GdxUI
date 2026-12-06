# 多级联动列式选择器

`UiCascader` 位于 `com.lzt841.gdxui.widget`，是使用标准 `UiButton` 触发的层级单选器。与把所有已展开节点排在一棵树中的 `UiTreeSelect` 不同，它按同级项目排列列，选择分支后浏览下一列。

这个 API 自 `v1.2.0` 起提供。

## 使用

```java
UiCascader category = new UiCascader(ui,
    new UiCascader.Node("products", "产品",
        new UiCascader.Node("apps", "应用",
            new UiCascader.Node("desktop", "桌面端"),
            new UiCascader.Node("mobile", "移动端")),
        new UiCascader.Node("platform", "平台")),
    new UiCascader.Node("design", "设计"));

category.onChange(node -> {
    String key = node == null ? null : node.getKey();
    // 更新应用的数据模型。
});
category.selectedKey("desktop");
table.add(category).growX().minWidth(0);
```

默认只允许叶节点作为值。可以使用 `allowBranchSelection(true)` 允许分支值，但选择分支仍需点击底部“确定”才提交。触发按钮显示最后一级的标签；`getSelectedPath()` 返回从根到选中项的完整路径。

## 数据与事务

- `Node(key, label, Node... children)` 是不可变数据；构造器复制 children 数组，返回的子列表不可修改。`items(Node...)` 同样复制根数组。标签可以相同，key 必须在整个层级中唯一且非空白。
- 最多允许 128 层。重复 key、null 节点、过深层级会在替换前完整验证；验证失败不会关闭已有弹窗，也不会修改当前值、预览或数据。
- 数据替换保留仍存在且满足当前选择策略的 key，并刷新标签和路径；消失或不再符合策略的值会随数据配置清空。这是配置更新，不发送用户值变更事件。合法的数据替换会取消当前弹窗。
- `setSelectedKey(key)` 经过与用户确认相同的可取消 Scene2D `ChangeEvent`，null 表示清空。不存在的 key、未允许的分支值抛出 `IllegalArgumentException`。
- 事件监听器看到候选值和候选按钮文案；取消或抛出异常时恢复旧值、旧文案，不调用 `onChange`。监听器不得在 `ChangeEvent` 中再次改变选择或配置。`onChange` 是接受后的观察回调，其中抛错不会撤销已经接受的值。
- 关闭已允许的分支选择策略时，现有分支值通过同一可取消事件清空；若被否决，旧值和旧策略一起保留。

## 预览与确认

点击任何行、用方向键移动、按 Enter/Space、返回上级，均只改变预览。**选中叶节点也不会自动关闭弹窗。** 预览路径中的行使用标准 Secondary 按钮选中配色，其余行使用 Ghost，鼠标离开后仍保留可见高亮。底部左侧是标准“取消”按钮，右侧是 Primary“确定”按钮。

```java
category.open();
category.previewKey("mobile"); // 只改变浏览路径
String pending = category.getPreviewKey();
boolean accepted = category.confirmSelection(); // 经过 ChangeEvent；接受后关闭
```

`confirmSelection()` 仅在弹窗打开且当前预览符合选择策略时执行。确认被取消或变更事件抛错时，弹窗和预览保留，以便修正后重试。`close()`、取消按钮、Escape 或点弹窗面板外侧均放弃预览。关闭后 `getPreviewKey()` / `getPreviewPath()` 返回已提交值的路径。

`back()` 只把当前浏览列移至父级，保留已有预览。此时“确定”仍对应完整预览路径的末项；选择父列中的其他项目才会替换其下级预览。

## 宽屏与窄屏

每列都是 `UiVirtualList<Node>`，使用可复用的标准 `UiButton` 行。大兄弟节点列表只为可见区和 overscan 创建 Actor；它不会为整棵树创建行控件。数据索引仍需要遍历全部节点，数据本身仍常驻应用内存。

- 默认弹窗期望尺寸为 640×380 个逻辑单位，最终宽高和位置钳制在 Stage 内。期望高度随放大字体增加后，再按实际可用高度限制。
- 可用宽度足够时，同时显示至多三列相邻同级列表。层级更深时，列窗口围绕当前层级移动，保留当前列以及可能的相邻父/子列；不会不断压窄所有列。
- 可用宽度不足以容纳两列时，改为只显示当前列，上方保留“返回”和会省略过长文字的路径说明。320 宽、160% 字号下使用此模式；不会以三列小字勉强塞入窄屏。
- 基础列宽为 200，可用 `columnWidth(width)` 调整；列宽请求会按 spacing scale 和放大字体比例增加。`popupSize(width, height)` 设置期望弹窗尺寸，不能绕过 Stage 边界限制。
- 字号、间距、padding 或语言变化时重算几何，预览不因此提交。节点标签来自应用数据，需要应用通过 `items` 替换翻译；placeholder 和“返回/确定/取消”来自本地化目录。
- 极小窗口可能不足以显示完整控制区，列表高度可以降至零；框架保证几何非负并保持在 Stage 内，不承诺物理空间不足时仍能显示全部内容。

`getColumnCount()`、`getActiveColumnIndex()`、`isCompactMode()` 和 `getColumnList(depth)` 可用于诊断或配置列的滚动行为。列和其数据、回调、父容器由选择器拥有，应用不能替换。`getConfirmButton()`、`getCancelButton()`、`getBackButton()` 在弹窗关闭后返回 null。

## 键盘与焦点

- 触发按钮沿用 `UiButton` 的 Enter/Space；在关闭状态按 Up/Down 也能打开。
- 当前列的 Up/Down、Home/End 浏览兄弟节点，自动把新预览行滚入视口；Right、Enter、Space 进入分支下一层，叶节点保持预览。
- Left 或 Backspace 返回父列。Tab/Shift+Tab 在当前列、可用的返回、取消、可用的确定之间循环。聚焦确定按钮后按 Enter/Space 提交。
- 列切换前先把焦点移到仍然可见的弹窗控制器，并清理旧列滚动焦点；失焦被否决时保留原来的浏览状态和可见列。新列拒绝获得焦点时，弹窗控制器保留键盘导航能力，Tab 可以再次尝试进入列。
- 弹窗实现 `UiKeyboardCapture`，普通 Tab 由弹窗自己处理，因此可以用于已有对话框中。它不修改 `UiStage` 的全局 focus root；原来的对话框焦点范围会保持。应用级 Ctrl/Cmd+Tab 行为仍由 Stage 管理。
- 关闭时只在焦点仍属于当前弹窗时恢复之前的有效键盘/滚动焦点；若焦点已经进入新的控件，不把它抢回。隐藏、禁用或移除触发按钮会关闭；祖先隐藏、owner 移动/改尺寸、Stage 调整尺寸或焦点离开弹窗会在下一次 tick 关闭。
- 打开过程中也预检键盘和滚动焦点；任何一项被否决则取消打开并恢复之前的有效焦点。焦点回调抛错会先清理弹窗再继续抛出，之后可以重试。打开期间的焦点回调不得重入修改数据、值、配置或再次打开；主动 `close()` 或禁用/隐藏宿主可以取消本次打开，不会留下指向已移除列的焦点。

与其它 Scene2D 控件一样，所有配置、数据和交互 API 应在渲染线程调用。本组件没有网络加载、搜索或多选模型，也没有给节点添加禁用状态；应用可以先过滤不允许浏览的节点。

## 验证

`UiCascaderTest` 覆盖不可变数据、全树 key 校验、深度限制、确认/取消/异常回滚、列式与窄屏浏览、键盘、失焦否决、既有 dialog focus root 保持，以及 1 万同级节点的控件池和 120 个稳定帧绑定计数。

```powershell
.\gradlew.bat :ui:test --tests '*UiCascaderTest' -PdesktopOnly=true --max-workers=1
```

实际 OpenGL 场景由公共组件扩展夹具验证，包括窄屏、放大字体、明暗主题和对话框内使用。测试通过数以根任务的最终执行结果为准；桌面运行不能替代 Android/iOS 原生触摸和输入法真机测试。
