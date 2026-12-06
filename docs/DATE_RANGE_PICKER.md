# UiDateRangePicker

`UiDateRangePicker` 自 `v1.2.0` 起在 `:ui` 提供，使用标准 `UiButton` 打开包含内嵌 `UiCalendar` 的日期区间弹层。开始和结束日期先保存在草稿中，点击确认后才以一个可取消事件提交。

```java
UiDateRangePicker picker = new UiDateRangePicker(ui)
    .bounds(new UiDateTime(2026, 1, 1, 0, 0),
            new UiDateTime(2028, 12, 31, 0, 0))
    .value(new UiDateTime(2026, 12, 8, 0, 0),
           new UiDateTime(2026, 12, 14, 0, 0))
    .firstDayOfWeek(0)
    .onChange(range -> apply(range));
```

`Range` 是不可变的包含首尾日期的区间，`getStart()`、`getEnd()` 返回同一 `UiDateTime` 日期模型，时间统一为 `00:00:00`。允许开始和结束为同一天。`new Range(start, end)` 拒绝空端点或倒序日期；空选择通过 `setValue((Range)null)` 或 `setValue(null, null)` 表示。

## 浏览和确认

- `open()` 打开草稿，`close()` 取消；点击外部或 Escape 也会取消。
- `getDraftStart()`、`getDraftEnd()` 用于读取未提交端点；缺少任一端点时 `getDraftValue()` 返回 null，确认按钮禁用。
- 默认编辑开始端点。选择开始日期后自动转到结束端点；结束日期早于开始日期时，选中的日期成为新的开始，并等待补充结束。
- 上方开始、结束按钮通过 `selectEndpoint(Endpoint)` 切换正在编辑的端点，并在需要时浏览到该端点所在月份。改变开始日期至原结束之后会清除结束草稿。
- 日历方向键和 PageUp/PageDown 只移动焦点；Enter/Space 只预览日期，不提交区间。重复激活同一天可完成单日区间。
- `confirmSelection()` 是弹层唯一的提交操作。点击日期、切月、移动焦点和草稿变化不发送区间值事件。

## 事件与生命周期

`setValue(Range)` 和 `setValue(start, end)` 返回是否接受事务。相同值不发送事件并返回 true；变化时先更新候选值，向 picker 派发一个标准 Scene2D `ChangeEvent`。监听器可通过 `event.cancel()` 否决。否决或监听器抛错时，已提交值和按钮文案恢复，原草稿保持打开并尝试恢复原焦点。接受后弹层关闭，再调用 `onChange`；接受后的回调异常不会撤回已提交值。

更改区间、日期边界或关闭弹层前会预检键盘和滚动焦点。焦点否决会保留弹层及数据，`close()`、`confirmSelection()` 返回 false；边界配置无法关闭旧弹层时抛出 `IllegalStateException`。值事件或焦点预检期间的重入数据修改被拒绝。

隐藏、禁用、移除和跨 Stage 重挂立即清理弹层；祖先隐藏、同 Stage 的所有者重挂或焦点离开弹层会在下一次 `act` 清理。关闭后的旧日历按钮不能提交。弹层在已有模态对话框中使用时保留其焦点根，Tab 在本弹层内循环。宿主暂停整个控件子树时，应主动关闭弹层或隐藏 picker，以及时结束交互。

## 边界与呈现

`bounds(minimum, maximum)` 按日期比较并包含首尾，null 表示该侧不设边界。如果现有已提交值不在新边界内，则拒绝整个配置；应用可以先清除值，再改变边界。不会默默裁剪已提交区间或改变时间精度。

只提供公历 **0001-01-01 至 9999-12-31 的日期区间**。不含时间区间、时区换算、工作日规则、节假日策略或快捷日期预设；应用可组合独立按钮提供业务预设。

开始、结束和确认/取消操作均使用标准按钮。弹层依据实际 Stage 尺寸定位，狭小高度下只滚动日历，端点和确认操作保留在固定区域。方向键或 Tab 移动到被裁剪日期时自动揭示该日期。42 个日历格保持同一批 Actor；稳定帧不重建格子、不重复绑定或测量。绘制和字体继续使用共享主题与现有渲染路径。

`getCalendar()`、`getCalendarScrollPane()` 和四个按钮访问器供滚动、焦点和检查使用，关闭时返回 null。它们由 picker 管理，不应替换其父节点、日期回调、数据边界或确认操作。

画廊中可搜索 `UiDateRangePicker` 或“日期区间选择器”；日历独立使用见 [CALENDAR.md](CALENDAR.md)，全部扩展入口及验证命令见 [COMPONENT_EXPANSION.md](COMPONENT_EXPANSION.md)。
