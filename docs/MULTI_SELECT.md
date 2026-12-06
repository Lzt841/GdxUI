# UiMultiSelect：搜索多选与显式确认

`UiMultiSelect` 自 `v1.2.0` 起在核心 `:ui` 提供，继承标准 `UiButton`。弹窗由真实 `UiTextField`、`UiVirtualList`、标准选项按钮和统一的确认/取消按钮组成。它适合平台筛选、成员范围、功能开关集合等有限选项的同步多选。

```java
UiMultiSelect platforms = new UiMultiSelect(ui,
    new UiMultiSelect.Option("windows", "Windows").keywords("desktop", "桌面"),
    new UiMultiSelect.Option("android", "Android").keywords("mobile", "移动"),
    new UiMultiSelect.Option("web", "Web", true))
    .selectedKeys("windows")
    .popupSize(360, 360)
    .onChange(keys -> applyPlatformFilter(keys));
```

`Option` 为不可变对象，key 必须非空且在整组数据中唯一，文案允许重复。`.disabled(boolean)`/`.keywords(...)` 返回新的选项。`items(...)` 复制成员快照；选中值按选项顺序返回不可修改的 key/选项列表。程序调用 `setSelectedKeys` 可初始化禁用选项，交互无法切换禁用项。未知 key 和重复数据 key 在修改前失败。

弹窗打开时从已提交值建立草稿。点击选项、结果控制器上的 Space、查询框中的 Enter 只切换草稿，保持弹窗打开。确认按钮一次提交整个集合，派发以 `UiMultiSelect` 为目标的可取消 Scene2D `ChangeEvent`。事件被取消或监听器抛错时，已提交值、标题和焦点恢复，草稿保持打开供重试。接受后触发 `onChange`；该接受回调抛错不会撤销已提交值。相同值不重复派发。

取消按钮、Escape 和弹窗外按下均丢弃草稿。关闭、确认和替换数据会先尝试释放弹窗焦点；焦点失去被否决时保持弹窗与数据。`close()` 和 `confirmSelection()` 返回结果。宿主隐藏、禁用、移除、重挂、移动/缩放或失去弹窗焦点会清理草稿弹窗及原生查询会话；迟到的输入法结果不能修改下一次打开的查询。

```java
platforms.open();
platforms.query("移动");
platforms.toggleDraft("android");
List<String> preview = platforms.getDraftKeys();
platforms.confirmSelection(); // 或 close() 取消
```

搜索按全部空白分隔查询词匹配 key、label 和 keywords，大小写处理使用 `Locale.ROOT`。筛选不清空隐藏结果的勾选；无结果时仍可确认已选草稿。Up/Down/Home/End 在可用结果间导航，跳过禁用项。查询框保留普通空格输入；Enter 不关闭弹窗。按住 Enter 不会反复切换；IME 组合期间不切换、清除或确认。普通 Tab 在弹窗内轮转，不改变既有对话框的焦点根。

`getQueryField/getList/getConfirmButton/getCancelButton/getClearButton` 在弹窗关闭时返回 `null`，可供集成和诊断。`getFilterCount` 与内部虚拟列表创建/绑定计数用于检查稳定帧；静止状态不重新筛选或绑定。选项行池与查询筛选独立：控件数量随可见行数变化，筛选仍需在数据变化或查询变化时扫描选项元数据。

同一弹窗中，连续细化查询从上次匹配集筛选；扩大查询仍扫描完整不可变选项快照。若大小写、空白、词序或重复词变化后的子串约束等价，保留现有匹配快照、禁用项导航索引和 active key，不重新扫描候选。查询事件仍按原流程派发，列表照常进行失焦预检查、旧按压取消及滚动复位。`getFilterCandidateCount()` 只累计实际候选访问，`getFilterCount()` 记录成功提交的过滤事务，两者在等价查询时可以不同步增长。

选项快照和匹配快照保持只读；结果列表直接共享组件拥有的匹配快照，避免再次复制全部匹配引用。清空查询复用完整选项快照。外部保存的旧匹配集合仍保留原内容，关闭、替换数据和重开弹窗会建立新会话，不复用旧查询缓存。这些优化没有改变第一遍大查询和扩大查询的同步扫描特性。真实查询事务测量工具为 `tools/query-performance-qa.gradle`。

设选项数为 N、匹配数为 K、匹配中的可用项数为 E。`items()` 建立一次与目录同寿命的 O(N) key→Option Map；搜索匹配列表保留 O(K) 选项引用。筛选时统计 E，只分配精确长度的 `int[E]` 导航索引，省去原来的临时 `int[K]`、裁剪复制及 `ranks[K]` 的分配和填充。Up/Down 用 O(log E) 二分定位当前项在可用索引中的位置，Home/End 直接定位端点；草稿和禁用项规则保持一致。非等价查询仍同步扫描候选并准备匹配结果，行池不会消除这些数据工作。

非等价查询若仍匹配全部候选，复用不可变候选快照；候选就是当前匹配集时也复用导航索引。仅在首个排除项出现时复制已匹配的前缀。扫描、焦点预检查、旧按压退休和跨查询草稿规则照常执行。

应用可通过 `placeholder(...)` 或 `localize(key)` 更改无值标题；内置查询/空结果/操作文案支持中英文。`items(...)` 在验证新数据后关闭弹窗，保留仍存在的已选 key，更新文案，移除消失的值；这种数据替换不派发值事件。业务若要求对数据删除做审计，应在数据层处理。

所有调用位于渲染线程。本组件没有异步加载、分组、最大/最小选择数或远程搜索模型。宿主暂停整个子树更新时，应先关闭/隐藏拥有的选择器，以结束弹窗和原生输入。

画廊搜索“多选下拉框”或 `UiMultiSelect`，示例名 `demo-multi-select`。单元测试：`UiMultiSelectTest`；实际 GL 与 Stage 交互夹具见 [COMPONENT_EXPANSION.md](COMPONENT_EXPANSION.md)。
