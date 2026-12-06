# 搜索命令面板

`UiCommandPalette` 位于 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起在 `:ui` 核心模块提供。

组件包含真实 `UiTextField` 查询编辑器、标准 Ghost 清除按钮和由 `UiVirtualList<Command>` 复用的标准 `UiButton` 结果行。它可以嵌入页面，也可以作为现有 `UiOverlays.dialog` 的内容。面板不创建另一套模态层、不接管全局快捷键，也不设置独立的焦点根。

```java
List<UiCommandPalette.Command> commands = Arrays.asList(
    UiCommandPalette.Command.action("file.new", "New document", () -> newDocument())
        .group("Files").keywords("create", "新建"),
    UiCommandPalette.Command.action("view.theme", "Switch theme", () -> switchTheme())
        .group("View").keywords("dark", "light", "主题"),
    UiCommandPalette.Command.action("file.export", "Export", () -> export())
        .group("Files").disabled(true)
);

UiCommandPalette palette = new UiCommandPalette(ui)
    .commands(commands)
    .visibleRows(6)
    .onExecute(command -> showCompleted(command.getKey()));
```

## 命令数据

`Command` 是不可变值。工厂 `Command.action(key, label, action)` 和公开构造器 `(key, label, action)` 等价；key、label 不能为空白，action 不能为 null。`group(...)`、`keywords(...)`、`disabled(...)` 返回新值，保留原稳定 key。关键词数组在构建时复制，`getKeywords()` 返回只读快照。

`commands(List<Command>)` 首先检查整个输入的 null 和重复 key，然后复制成员关系。验证失败不会改变原有命令、查询、选中 key 或结果。命令对象、原始命令列表和匹配结果均有只读读取接口；应用的动作和数据更新都应在渲染线程执行。

替换数据还会使用虚拟列表的失焦预检查。如果某个结果按钮的应用监听器拒绝失焦，替换抛出 `IllegalStateException` 并保留原数据。查询修改遇到同样的拒绝时，真实编辑器会回滚其文本、选区和撤销状态。

## 过滤与性能

- 匹配 key、label、group 和 keywords，查询按空白拆成多个词；所有词都需要匹配，允许分布在不同字段中。
- 忽略大小写，使用 `Locale.ROOT` 归一化，不受系统土耳其语等大小写规则影响；中文可直接匹配。
- 结果按原数据顺序呈现，禁用项也保留在匹配结果中。group 以结果按钮内的前缀文案显示，不额外创建组标题行。
- 只在数据或查询改变时重新过滤；命令的可搜索文本在构建时预计算。连续细化查询可以从上次匹配集继续扫描，回退扩大查询或替换数据仍从全量开始。改主题、字体、布局和键盘选中项不会重新扫描命令集合。
- 大小写、空白、词序或重复词变化后，若归一化的全部子串约束互相等价，会保留已有匹配快照和导航索引，不重新访问候选。查询文本与事件仍正常更新，列表仍执行失焦预检查、旧按压取消和滚动复位；原本无选中项时，仍按一次新查询的规则选择第一个可用项。
- 匹配快照由命令面板和内部虚拟列表共享，不为每次查询再复制一份全部匹配引用。公开 `UiVirtualList.items(...)` 仍会复制调用者数据；应用保存的旧只读匹配快照不会被后续筛选修改。清空查询直接使用不可变命令快照。
- 结果使用固定逻辑行高 40，跟随虚拟列表的间距和字号缩放规则；长标题由标准按钮省略。实例数取决于结果视口、overscan 和焦点固定行，而不是完整命令数。
- 默认首选高度最多展示 6 行，`visibleRows(1..50)` 可调整。父布局仍可分配其他尺寸，结果区独立滚动。
- `getFilterCount()`、`getFilterCandidateCount()`、`getMeasurementCount()`、`getLayoutCount()` 和 `getResults()` 的创建/绑定计数可用于诊断。前者计成功提交的过滤事务，候选计数仅累计实际扫描的候选；等价查询可以增加过滤事务数而不增加候选数。稳定帧不重新过滤或绑定行。

设目录大小为 N、匹配数为 K、其中可用项数为 E。`commands()` 校验并建立一次 `HashMap<key, 目录序号>`，其 O(N) 索引与目录同寿命，即使当前仅匹配少量命令也保留。后续查询不再为每个匹配命令重建 Map 节点和装箱索引；窄结果使用 O(K) 升序目录序号数组，完整匹配与清空查询直接使用目录序号作为结果索引，省去该数组及 K 次 Map 查询。按 key 定位窄结果为目录 HashMap 查询加 O(log K) 二分；完整结果省去二分。

导航只保留精确长度的 `int[E]` 可用项索引。筛选时统计 E，避免临时 `int[K]` 及其裁剪复制，也不再建立/填充 `ranks[K]`；Up/Down 用 O(log E) 二分确定当前位置，Home/End 直接定位端点。匹配列表仍保留 O(K) 命令引用，非等价查询仍需建立相应结果与导航数据。

首个大查询和扩大后的查询仍为渲染线程同步扫描；这些优化不提供异步搜索或固定响应毫秒保证。专项夹具见 `tools/query-performance-qa.gradle`，覆盖真实编辑器事务、10,000 / 100,000 项初次、细化、等价、扩大与清空查询的时间、主线程分配和全扫描结果对照。

`getResults()` 用于滚动、读取当前行和性能计数。结果数据及行由面板管理，不应对返回的列表调用 `items()`、`refresh()` 或替换其内部 Actor。行会被复用，应用应保留命令 key，不要把结果 Actor 当成命令身份。

## 选中与键盘

数据或过滤条件改变后，仍然匹配且未禁用的选中 key 会保留；否则选择第一个可用项。没有可用项时 `getSelectedKey()` 和 `getSelectedCommand()` 返回 null。`select(key)` 只接受可用的匹配项，`select(null)` 清除选中；未知、被过滤或禁用的 key 返回 false。

| 按键 | 行为 |
| --- | --- |
| Up / Down | 移到上一/下一可用项，跳过禁用项，在首尾停止 |
| Home / End | 选择首个/最后一个可用项 |
| Enter | 执行当前选中项；长按的重复 keyDown 不重复执行 |
| Space（焦点在结果按钮） | 使用标准 `UiButton` 激活该命令 |
| Enter / Space（焦点在清除按钮） | 清除查询，随后尝试将焦点交回编辑器 |

Home / End 在面板内用于结果导航，因此不再作为查询文本的行首/行尾快捷键；Left / Right、选择、剪贴板和 Ctrl+A 等仍沿用文本编辑器。查询和结果行上的导航会尝试把键盘焦点放回查询框；应用拒绝失焦时不移动选择。Tab 继续由宿主 Stage/模态焦点管理器处理。

输入法组合期间不导航、不执行，也不清除查询。确认输入法的同一次 Enter 在组合结束后仍不执行命令，需要松开并再次按下；原生会话提交可以独立执行，物理 Enter 与同一按键的原生提交不会重复执行。

## 执行与取消

`executeSelected()` 和 `execute(key)` 返回是否接受并完成执行。只有当前匹配且未禁用的命令可执行；面板禁用、不可见或正在组合输入时返回 false。

执行前在整个 `UiCommandPalette` 上派发一个 `ExecutionEvent extends ChangeEvent`，可从 `getCommand()` 读取将要执行的不可变命令。取消会阻止 action 和 `onExecute`，保留查询及选中。查询编辑器自己的普通 `ChangeEvent` 仍然冒泡，但不属于命令执行事件；应按类型区分：

```java
palette.addListener(new ChangeListener() {
    @Override public void changed(ChangeEvent event, Actor actor) {
        if (event instanceof UiCommandPalette.ExecutionEvent) {
            UiCommandPalette.Command command =
                ((UiCommandPalette.ExecutionEvent)event).getCommand();
            if (!canRun(command.getKey())) event.cancel();
        }
    }
});
```

可取消事件派发期间修改同一个面板会抛出异常；请在 action 或 `onExecute` 内更新命令/查询，或者让宿主关闭模态框。action 抛错时异常向上传播，不调用 `onExecute`；action 已发生的应用副作用不会回滚。action 内递归执行另一个命令会被拒绝，避免无意形成执行环。`onExecute` 在 action 正常返回后调用，其异常同样向上传播。

查询的取消和监听器异常沿用真实编辑器的文本事务。可取消的查询事件中，`getQuery()` 是候选新文本，匹配结果、选中项及结果列表读取保留上次已提交快照；只读监听器可以安全读取它们。若接受后的查询观察回调抛错导致编辑器回滚，下次结果读取/验证会按回滚后的查询同步过滤结果，并恢复事务前仍有效的选中 key，包括原本没有选中的情况。结果按钮的获焦事件仍可能被后续应用监听器取消；只有 Stage 接受并提交的实际焦点才同步为选中项，因此取消获焦不会使 Enter 执行另一项。

当前选中行使用标准 `UiButton` 的 Secondary 变体和选中配色，其余行使用 Ghost 变体。查询框持有焦点或鼠标离开时仍能辨认键盘选中的命令；不另建自绘按钮。

## 显隐、禁用与模态集成

`setDisabled(true)` 禁止查询编辑、清除和命令执行，重置 Enter 状态。隐藏面板会结束查询编辑器的活动输入/原生会话；离场也通过原编辑器生命周期结束输入。祖先隐藏时在下一次 `act`/`validate` 同步；如果宿主暂停了整个子树的更新，应在停用时显式隐藏面板。旧原生会话不能向重新显示后的查询写入延迟结果。

面板不自行打开、关闭弹窗。宿主可以复用现有对话框，并在创建后显式聚焦查询。对话框负责模态焦点限制和关闭后的焦点恢复：

```java
UiCommandPalette palette = new UiCommandPalette(ui).commands(commands);
final UiOverlays.Dialog[] dialog = new UiOverlays.Dialog[1];
palette.onExecute(command -> dialog[0].close());
dialog[0] = ui.overlays().dialog("Commands", "", palette, "Close", null);
palette.focusQuery();
```

示例对话框页脚的 Close 按钮只关闭，不执行命令；命令通过面板中的 Enter 或真实结果按钮执行。全局 Ctrl+K 等快捷键由宿主通过现有 Stage 快捷键 API 注册。

默认查询占位、空结果文案分别来自 `command.placeholder`、`command.empty`；清除按钮使用现有 `input.clear`。`placeholder(text)` 和 `emptyText(text)` 可覆盖默认文案。默认文案跟随实时语言切换，命令标题和分组由应用拥有，切换语言时可用相同 key 替换新命令数据。

非等价查询若仍匹配全部候选，复用已有不可变候选快照；候选就是当前结果时也复用导航索引。只有遇到第一个排除项才复制此前命中的连续前缀。该路径仍扫描候选并执行焦点预检查、按压退休和查询事务，不能当作异步或无扫描搜索。

## 检查

```powershell
.\gradlew.bat :ui:test --tests '*UiCommandPaletteTest' -PdesktopOnly=true --max-workers=1
```

专项覆盖不可变命令及原子替换、多词/多语言匹配、禁用项与稳定 key、键盘/IME/原生重复提交、可取消执行和异常、查询回滚、失焦否决、万条数据池化、120 个稳定帧的缓存计数、行复用后的残余 Space、显隐/离场/禁用、原生延迟输入、模态容器兼容和极窄/零尺寸布局。真实 GL 与现有对话框的集成由组件画廊 QA 另外检查。
