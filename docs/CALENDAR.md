# 内嵌月历

`UiCalendar` 位于 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起由核心 `:ui` 提供。它显示公历月份并复用固定的 42 个标准 `UiButton` 日期单元格，不创建弹层或自定义日期按钮绘制。

```java
UiCalendar calendar = new UiCalendar(ui, new UiDateTime(2026, 12, 6, 0, 0))
    .firstDayOfWeek(0) // Monday=0 ... Sunday=6
    .showAdjacentDays(true)
    .range(minimum, maximum)
    .onChange(day -> updateSelectedDay(day))
    .onDateActivated(day -> acceptUserDayActivation(day));
```

## 值与激活

- 值、边界及高亮端点均归一化到当天 `00:00:00`，支持公历 `0001-01-01` 至 `9999-12-31`。月份边缘超出年份范围的单元格为空且禁止输入。
- `getValue()` 返回选中日或 null；`value(date)` / `setValue(date)` 设置，null 清空。程序设置值不改变正在浏览的月份。边界之外抛出异常，不隐式夹取。
- 真实日期按钮的指针松开、Enter 或 Space 调用值事务；方向键只移动焦点。按钮沿用现有 `UiButton` 按下、取消、禁用和焦点生命周期。
- 值发生变化时在整个 `UiCalendar` 上发一个标准可取消 `ChangeEvent`，接受后调用 `onChange`。取消、同步候选 UI 出错或事件监听器抛错时恢复原值及视觉状态；接受后的 `onChange` 异常保留已提交值。
- `setValue` 对完全相同的日返回 false，不产生值事件。`onDateActivated` 则在每次**接受的真实日期按钮激活**后调用一次，包括再次激活同一天。它适合相同起止日的范围组合；程序调用 `setValue` 不调用它，值变更被否决或抛错也不调用它。激活回调抛错保留已接受选择。
- 可取消预览事件中禁止重入修改该月历；进一步更新请放在接受后的回调。回调里修改应用模型的外部副作用不由月历回滚。

## 浏览、边界与高亮

`month(year,month)` / `showMonth(year,month)` 浏览但不选择；无变化或焦点切换被拒绝时 `showMonth` 返回 false。`getDisplayedYear()`、`getDisplayedMonth()` 查询月份。

`firstDayOfWeek(0..6)` 设置首列星期；`showAdjacentDays(false)` 隐藏相邻月份日期，但仍保留 42 个按钮实例与单元格位置。默认为 Monday 与显示相邻日。

`range(min,max)` / `setRange(min,max)` 设置包含两端的日期边界，任一端可为 null。无变化或焦点失焦否决时返回 false。更新边界会清空已经越界的选中值，但属于配置更新，不发选择事件；不会自动跳转浏览月份。若当前浏览月份完全在边界之外，应用应同时调用 `month` 显示有效月份。无可选日的相邻月份按钮禁用。

`selectedRange(start,end)` 只高亮包含两端的范围，不选择、不移焦、不发事件。仅一个端点时只标记该日；两端都有且逆序时抛错。当前选中日使用 Primary，范围其他日期使用 Secondary，其余为 Ghost，沿用标准主题。

## 焦点与键盘

`focusDate(date)` 请求真实 Stage 焦点，必要时切换月份；未挂 Stage、禁用、隐藏、越界或应用否决焦点时返回 false。`getFocusedDate()` 返回实际聚焦日，否则返回保留的键盘游标。焦点仍处于可取消的获焦预览时，不提前提交游标。

| 按键 | 行为 |
| --- | --- |
| Left / Right | 前一天 / 后一天 |
| Up / Down | 上一周 / 下一周 |
| Home / End | 当前周首日 / 末日，沿用 firstDayOfWeek |
| PageUp / PageDown | 上个月 / 下个月，按月末与边界夹取 |
| Enter / Space | 标准按钮激活当前聚焦日期 |

导航不改变值。跨月映射、首周设置或相邻日显隐变化前先将焦点转到始终可见的月历控制器，失焦否决则保留原视图；新日期拒绝获焦时回滚旧映射并尝试恢复旧焦点。切月会取消旧按钮的按住状态，旧日期的 keyUp 或 touchUp 不会误激活新绑定日期。

月历不改变宿主模态焦点根。Tab 由 Stage 管理，真实按钮可参与正常焦点顺序。`setDisabled(true)` 禁止交互，程序仍可更新值和配置。隐藏、离场或在标准更新中观察到祖先隐藏时取消活动输入；如果宿主暂停整棵子树，应在停用时显式隐藏该组件。

## 集成、语言与性能

`getPreviousButton()`、`getNextButton()`、`getMonthLabel()` 获取真实头部控件；`getDayButtons()` 返回固定的只读 42 按钮列表；`getDateButton(day)` 查当前可见日期按钮；`dateForButton(button)` 返回其绑定日期，对空单元格或其他月历按钮返回 null。这些是受月历管理的子项，不要重新挂载、覆盖按钮状态或替换其输入行为。

月份和星期使用现有 `date.month.*` / `date.weekday.*` 文案，导航名称使用 `calendar.previousMonth` / `calendar.nextMonth`。切换语言及替换当前 locale 的文案会刷新显示。文案 key 预先保留，稳定帧不构建新 key 或注册长期监听器。

日期按钮采用标准 `UiButton` 的小内容 padding 和字号 API，保持明暗主题、焦点和选择样式一致。自然尺寸随字体及 spacing/padding 变化；若父布局强制分配较小区域，42 个格子保留在分配区域中并按比例压缩高度。小于合理阅读尺寸时应用应提供滚动或更大的布局空间。

`getBindCount()`、`getMeasurementCount()`、`getLayoutCount()` 用于保留布局诊断。稳定帧不重新绑定日期、创建按钮或重复测量/放置。

`UiCalendarTest` 覆盖日期精度、闰月与年份两端、42 按钮身份、标准输入与同日激活、取消/异常/同步失败回滚、配置和焦点否决、跨月导航、残余按压、范围高亮、当前语言文案替换、极窄尺寸和 120 帧计数。
