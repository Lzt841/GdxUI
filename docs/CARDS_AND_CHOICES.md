# 卡片、折叠面板组与选项组（开发中）

以下 API 位于 `:ui` 的 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起提供。所有内容仍使用现有 `UiLabel`、`UiButton`、`UiCheckbox`、`UiRadioButton` 与 `UiAccordion`；本批组件没有改变字体栅格化、抗锯齿或文字基线。

## UiCard

```java
UiCard project = new UiCard(ui, "项目概况")
    .description("在一张卡片中组织项目的说明、内容与操作。")
    .extra(new UiButton(ui, "设置"))
    .body(new UiLabel(ui, "项目内容会在当前宽度内换行。").wrap(true))
    .footer(new UiButton(ui, "打开项目", UiButton.Variant.PRIMARY))
    .pad(16);
```

卡片继承 `UiPanel`，使用主题表面、边框、圆角和 Table 布局。`title`、`description` 可以原位更新；`extra`、`body`、`footer` 分别管理一个真实 Actor，传 `null` 移除。请通过这些插槽 API 管理卡片内容，组合的 Table 或其他布局可作为 body 或 footer。每个插槽必须使用独立的 Actor。空标题与空说明不占空间。头部在窄窗口或放大字体时自动把 extra 操作放到标题说明下方；标题说明自然换行，主体与页脚保持容器宽度。

`getTitleLabel()` 和 `getDescriptionLabel()` 返回实际标签，`getExtra()`、`getBody()`、`getFooter()` 返回插槽 Actor。正文、页脚的纵向高度由其 preferred height 决定；大量内容可在 body 中放置 `UiScrollPane` 并由应用显式约束卡片高度。`gap` 控制头部、正文和页脚之间的间距，使用共享 spacing metrics；`pad` 沿用 UiPanel 的参数顺序（上、左、下、右）。

## UiCollapse

```java
UiCollapse settings = new UiCollapse(ui)
    .addPane("general", "常规设置", generalSettings, true)
    .addPane("advanced", "高级设置", advancedSettings)
    .onChange(keys -> saveExpandedSections(keys));

settings.setExpanded("advanced", true); // 默认只展开一项
settings.multiple(true).setExpanded("general", true); // 允许多项展开
```

每个面板使用唯一且非空的 key，标题不是数据标识。`getPane(key)` 返回实际 `UiAccordion`，其原有鼠标、触摸、Enter/Space 与动画继续工作。直接调用面板的 `setExpanded` 也会同步组状态。`getExpandedKeys()` 按面板顺序返回不可修改的快照；`getPaneKeys()`、`getPaneCount()`、`isExpanded(key)` 可查询数据。

`paneTitle(key, text)` 适用于语言切换，保留正文 Actor、展开状态和仍然有效的正文焦点。`removePane` 与 `clearPanes` 管理结构。新增面板的初始展开值和结构删除不发送选择变更事件；交互与 `setExpanded` 使用可取消的组 `ChangeEvent`。事件触发时组值和所有面板状态已同步；取消后恢复原展开值，接受后才调用 `onChange`。由多展开切换到单展开时保留面板顺序中的第一个已展开项；该选择变化也可取消。

`UiCollapse` 复用 `UiAccordion` 的动画与焦点折叠语义。取消展开变更后，会尝试恢复仍在同一舞台且可见的原键盘、滚动焦点；直接操作子面板也保留这一快照。子面板的公共 `onExpandedChanged` 不会覆盖内部组状态观察者，只在组接受变更后通知。内容在动画期间需要父级重新布局；把折叠组放入支持内容 preferred height 的表格或滚动容器中。

## UiCheckboxGroup 与 UiRadioGroup

```java
UiCheckboxGroup platforms = new UiCheckboxGroup(ui)
    .addOption("desktop", "桌面端", true)
    .addOption("android", "Android")
    .addOption("ios", "iOS")
    .optionDisabled("ios", true)
    .onChange(keys -> savePlatforms(keys));

UiRadioGroup mode = new UiRadioGroup(ui)
    .addOption("auto", "自动", true)
    .addOption("light", "浅色")
    .addOption("dark", "深色")
    .onChange(key -> changeTheme(key));
```

- 默认按自然宽度换行，`vertical(true)` 改为垂直排列；`gap(horizontal, vertical)` 使用共享 metrics。窄窗口可收缩每个选项的显示宽度，原生控件按现有规则省略过长文字。
- `setSelectedKeys(String...)` 原子更新复选组，返回值始终按选项顺序排列；`setChecked(key, boolean)` 更新一个复选项。`setSelectedKey(key)` 更新单选组，传 `null` 清空。重复设置同一个值不发送事件。
- `getSelectedKeys()`、`getOptionKeys()` 返回不可修改的快照，`getSelectedKey()` 返回当前单选 key。未知 key、重复 key、空 key 和非法间距在修改数据前被拒绝。
- `getOption(key)` 返回真实的 `UiCheckbox` 或 `UiRadioButton`，也可用 `getCheckbox` / `getRadioButton`。子控件的程序 `setChecked` 同样经过组事务。内部呈现同步不发送子控件的 `ChangeEvent`，只发送一次以组为 target 的变更；普通 `ChangeListener`、祖先 capture listener 与 `onChange` 可直接处理这个组事件。
- `ChangeEvent` 触发时全部视觉状态与 key 已同步；取消或监听器抛错（包括 `Error`）则一起回滚，并原样继续抛出。组回调与通过选项 `.onChange` 注册的回调仅在接受后执行。在 `ChangeEvent` 分发中修改选项结构或再次改值会被拒绝；需要后续动作时使用接受后的 `onChange`。
- Space/Enter 激活当前选项，Tab 使用已有 Scene2D/UiStage 焦点导航。单选组方向键循环切换，并跳过禁用、隐藏项；取消变更时焦点不移到被拒绝的候选项。
- `optionDisabled(key, true)` 禁用一项；`setDisabled(true)` 禁用整组，恢复整组后保留各项独立禁用状态。`setReadOnly(true)` 保留外观、阻止用户更改并移出键盘导航。两者均允许应用通过选择 setter 更新值。
- `optionLabel(key, label)` 只在文案实际变化时替换该显示控件，保留 key、选中、禁用、已注册的选项回调和有效焦点；适用于实时语言切换。`removeOption`、`clearOptions` 与初始化 `addOption(..., checked)` 属于数据结构变更，不发送选择事件。请使用这些组 API 管理结构，不要对取出的呈现控件单独 reparent/remove。

新增测试位于 `UiChoiceGroupsTest` 与 `UiCardCollapseTest`，覆盖事务取消与回滚、键盘、禁用/只读、标签替换、响应式布局、空内容、面板展开和稳定帧不重复通知父布局。
