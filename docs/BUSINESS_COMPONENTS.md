# 业务组件扩展

这批组件位于 `:ui`，沿用 `UiContext`、现有字体、主题、Scene2D 布局和 `UiButton`。这些 API 从 `v1.1.0` 开始提供；已经发布的 `v1.0.0` 不包含这些新增组件。

## 表单与表单项

```java
UiTextField name = new UiTextField(ui, "项目名称");
UiTextField email = new UiTextField(ui, "name@example.com");
UiForm form = new UiForm(ui)
    .labelWidth(124)
    .breakpoint(420)
    .gap(16)
    .addItem(new UiFormItem(ui, "项目名称", name)
        .required(true)
        .requiredMessage("请填写项目名称")
        .help("该名称会显示在项目列表中"))
    .addItem(new UiFormItem(ui, "邮箱", email)
        .required(true)
        .requiredMessage("请填写联系邮箱")
        .validator(value -> value.contains("@") ? null : "邮箱中需要包含 @"));

UiButton save = new UiButton(ui, "保存", UiButton.Variant.PRIMARY);
save.onClick(() -> {
    if (form.validateForm()) saveProject(name.getText(), email.getText());
});
```

`UiFormItem` 包含真实的输入 Actor、标签、必填标记与帮助/错误消息。宽容器中标签在左，窄容器中上下堆叠；长标签、帮助和错误自然换行。`localizeLabel(key)` 可以绑定应用消息目录。`UiTextField`、`UiTextArea`、`UiSelect` 默认提供当前值；其他 Actor 通过 `.value(Supplier<String>)` 接入。

调用 `validateForm()` 会检查全部可见且未禁用的表单项，并尝试聚焦首个错误输入。不要将它与 Scene2D 的布局方法 `validate()` 混用。自定义校验函数返回 `null` 或空字符串表示通过，返回文字表示失败；校验规则同步执行，应用负责邮箱等业务格式的严格程度。

首次显式校验前不显示错误。之后，实际值变化会在下一次 `act()` 重新校验，避免读取随后被 `ChangeListener` 取消的临时值。`.validateOnChange(false)` 可关闭自动重验。`.error("名称已被使用")` 可显示服务端反馈；`resetValidation()` 清除反馈并保留输入内容。

## 双端范围滑块

```java
UiRangeSlider range = new UiRangeSlider(ui, 0, 100, 5, 20, 80);
UiLabel value = new UiLabel(ui, "20 – 80");
range.onChange((lower, upper) -> value.setText(lower + " – " + upper));
range.setValues(30, 75);
```

`setValues(lower, upper)` 原子设置两个端点，会吸附步长、限制范围并排序倒序输入。`setLowerValue` / `setUpperValue` 不允许越过另一个端点。`ChangeEvent` 可以取消本次修改，只有已接受的修改才调用 `onChange`。

鼠标/触摸选择最近端点；水平拖动交给滑块，纵向拖动仍可滚动外层容器。空格切换活动端点，方向键调整一步，Page Up/Down 调整十步，Home/End 到达当前端点的边界，Tab 继续全局焦点导航。`setActiveThumb(Thumb.LOWER/UPPER)` 可显式选择端点。值标签与刻度由应用组合，不在滑块内重复绘制。

## 操作下拉按钮

```java
UiDropdown actions = new UiDropdown(ui, "项目操作",
    UiOverlays.MenuItem.action("导出", () -> exportProject()).icon(UiIcon.FILE),
    UiOverlays.MenuItem.toggle("接收通知", true, enabled -> setNotifications(enabled)),
    UiOverlays.MenuItem.separator(),
    UiOverlays.MenuItem.action("归档", () -> archiveProject()).disabled(true));
```

`UiDropdown` 继承 `UiButton`，复用其外观与 `UiOverlays.ContextMenu`，适用于操作列表；要选择并保存一个值时，继续使用 `UiSelect`。支持按钮点击、Enter/Space、上下键打开，菜单内方向键、Home/End、Escape、禁用项和焦点恢复。`open()` / `close()` / `isOpen()` 控制状态，`items(...)` 替换动作；传入数组和返回数组均为拷贝，切换项自身的勾选状态会保留。

组件使用其 `UiContext` 关联的 `UiStage`。按钮禁用、隐藏、移出舞台，或祖先隐藏、滚动/移动、舞台尺寸改变时，会关闭弹出层，避免菜单留在旧位置阻挡输入。

## 详情、统计和结果页

```java
UiDescriptions details = new UiDescriptions(ui).columns(2).minColumnWidth(240)
    .put("项目", "GdxUI")
    .put("状态", "已就绪")
    .put("说明", "较长的说明会在当前列宽下自然换行。");
details.setValue("状态", "刚刚更新");

UiStatistic metric = new UiStatistic(ui, "月活跃用户", "12,480")
    .suffix(" 人")
    .trend("+12.8%", UiStatistic.Trend.UP)
    .description("与上个月相比");

UiResult result = new UiResult(ui, UiResult.Status.SUCCESS,
    "设置完成", "工作区已准备就绪，可以进入项目。")
    .addActionItem(new UiButton(ui, "进入项目", UiButton.Variant.PRIMARY));
```

- `UiDescriptions` 按插入顺序管理唯一键，`put` / `setValue` 更新同名键，不追加重复条目。支持移除、清空、列数上限和窄窗口单列；列内标签在空间不足时改为上下排列，值完整换行。
- `UiStatistic` 接收应用已格式化的字符串，不隐式决定数值精度、分组或地区规则。支持前后缀、`valueSize`、`UP/DOWN/NEUTRAL` 趋势和说明；空趋势或空说明会收起。
- `UiResult` 支持 `INFO/SUCCESS/WARNING/ERROR`，使用主题语义色。标题、说明换行，操作区是 `UiWrapLayout`，普通 `UiButton` 或其他 Actor 可自然折行。使用 `addActionItem` / `clearActionItems` 管理内容操作；Scene2D 原有的 `addAction` / `clearActions` 仍管理动画。`localize(titleKey, descriptionKey)` 可绑定标题与说明。

## 画廊与检查

在 Components 中搜索“表单”“范围滑块”“操作下拉”“键值详情”“统计数值”“结果页”，或对应英文标题。表单、详情、结果页等预览按内容高度布局，错误消息增减后会推动后续内容。

```powershell
.\gradlew.bat :ui:test :lwjgl3:classes -PdesktopOnly=true --max-workers=1
.\gradlew.bat -I tools/business-components-qa.gradle :lwjgl3:businessComponentsQa -PdesktopOnly=true --max-workers=1
```

专项 GL 夹具覆盖 900×800、390×844、320×640 三种窗口，浅色/深色主题、中文、160% 字号、表单反馈、范围滑块与纵向滚动、下拉菜单调用和焦点恢复，以及详情/统计/结果页的真实布局。截图和断言报告写入 `build/visual-qa/business-components/`。桌面注入的触摸手势不等于 Android/iOS 真机验证。

2026-12-05 的实际验证结果：六个桌面可测库模块共 **508 项单元测试通过，零失败、错误或跳过**，其中本批新增 52 项；桌面画廊编译和 `:ui:javadoc` 通过。三种尺寸分别通过 44 个 GL 场景，共 **132 张真实帧缓冲截图**，包括新增画廊卡片及保留表单输入的实时语言切换。查看截图后还修正了结果页按字形步进测量避免多余换行、卡片内容的最小宽度约束，以及带尾图标按钮漏算 4 像素边距造成的标题截断。原始日志位于 `build/business-components-verification.log`，逐模块测试计数位于 `build/business-components-tests.json`。
