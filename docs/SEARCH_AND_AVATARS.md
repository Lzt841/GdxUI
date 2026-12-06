# 搜索框与头像组（开发中）

这两个组件位于 `:ui` 的 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起提供。组件复用现有字体、主题和控件，不改变字体栅格化或文字基线。

## UiSearchField

```java
UiSearchField search = new UiSearchField(ui, "搜索项目")
    .searchText("搜索")
    .onChange(query -> filterVisibleRows(query))
    .onSearch(query -> runSearch(query));

search.text("GdxUI");
search.search();
search.clearText();
```

搜索框包含始终保持身份的真实 `UiTextField`、标准 Ghost 清除按钮与标准 Primary 搜索按钮。默认搜索按钮只显示搜索图标，`searchText` 可以增加文案；清除与搜索按钮的可访问名称分别使用 `input.clear` 和 `input.search`。`placeholder` 可原位更新，不会替换编辑器或丢失查询值、选区与原生输入会话。

`getText()` / `setText()` / `text()` 访问查询字符串；程序 setter 沿用单行编辑器的规范化规则。`getField()` 返回实际编辑器，可配置输入过滤、最大长度、选区和输入行为。`getClearButton()`、`getSearchButton()` 返回实际标准按钮，便于样式设置和键盘/指针测试。请使用组件的 `onSearch` 订阅搜索，不要覆盖内部按钮的点击处理器。`clearText()` 是查询清除操作，返回是否接受并实际清空；Scene2D 原有 `clear()` 仍是原生 Actor/Group 清理 API，不是清空查询值。

### 值变更和搜索是两个独立动作

- 实时输入、粘贴、撤销和程序 `setText` 统一发送一次以 `UiSearchField` 为 target 的可取消 `ChangeEvent`。内部编辑器的值事件会转成该组事件，祖先 capture listener 与普通 `ChangeListener` 均可取消它，不会收到一份额外的编辑器值事件。
- 事件分发时 `getText()` 已是候选值；取消后原编辑器快照会恢复文字、光标、选区和撤销栈。`onChange` 以及通过 `getField().onChange` 注册的观察者只接收已接受的值。相同文本不重复发送事件。不要直接改 `getField().model()` 来实现普通业务赋值，那会绕过编辑器和组合组件的通知。
- 编辑器在统一的变更通知边界处理观察者异常：发生 `RuntimeException` 或 `Error` 时恢复完整文字模型、刷新光标位置后重抛原异常。该边界同样覆盖原生 IME 会话和公共剪切/粘贴入口，不依赖组合组件为不同输入路径额外复制撤销栈。
- 点击清除使用编辑器完整的 `setText("")` 事务；被取消的清除保留查询、选区方向、光标与撤销历史，接受的清除沿用 `setText` 重置撤销历史的行为。接受清除后焦点回到原编辑器。空值、只读、禁用或处于 IME 组合状态时，用户清除不会改变内容。
- 搜索按钮、Enter 和显式 `search()` 调用 `onSearch`，传递当前完整字符串；不会自动 trim、清空输入或伪造文字变更事件。空查询也允许搜索，由应用决定其含义。
- 同一次 Enter 按下只搜索一次；系统键盘重复、随后字符 `\n` 与键抬起不会重复提交。IME 组合期间 Enter 不触发搜索，即使组合在该按键重复期间结束，也要松开后再次按 Enter。原生输入法的明确提交继续通过编辑器原有提交通道接入。
- `setDisabled(true)` 阻止编辑、搜索和清除。`readOnly(true)` 保留文字选择与复制，也允许搜索已有查询，但禁用清除及文字编辑。两种状态均允许应用通过 `setText` 更新查询。`setReadOnly(boolean)` 提供常规 setter 等价形式。
- 在可取消的 `ChangeEvent` 分发中再次调用组合组件的值/状态 setter 会被拒绝；在接受后的 `onChange` 中执行后续动作。搜索本身不持有值变更锁。

默认布局是一行：编辑器、清除按钮、搜索按钮。间距使用共享 spacing metrics，字体放大后行高会增加。`getMinWidth()` 为编辑器预留 60 个逻辑像素并保留按钮自然宽度；如果父布局强制分配更窄的宽度，三个子控件仍保持非负且位于边界内，编辑器优先缩小，之后按钮也会缩小。实际应用应尊重最小宽度，确保触摸目标和文案可用。

## UiAvatarGroup

```java
UiAvatar owner = new UiAvatar(ui, "项目负责人").status(UiAvatar.Status.ONLINE);
UiAvatarGroup members = new UiAvatarGroup(ui)
    .size(36)
    .overlap(12)
    .maxVisible(3)
    .add(owner)
    .add(new UiAvatar(ui, "成员甲"))
    .add(new UiAvatar(ui, "成员乙"))
    .add(new UiAvatar(ui, "成员丙"))
    .onOverflow(count -> openMemberList(count));

owner.initials("负责人").tone(UiAvatar.Tone.SUCCESS); // 仍是同一个原始 Actor
```

头像组接管传入 `UiAvatar` 的 Scene2D 父级，**不复制、不销毁**该 Actor，也不取得任何额外纹理或字体资源的所有权。`getAvatars()` 返回按原生子 Actor 顺序排列的不可修改列表快照，元素仍是原始头像。应用可以继续更新其 initials、tone、status、shape 等内容。组的 `size` 决定统一布局尺寸，不会改写各头像自己的 preferred-size 配置；若要改变整组展示尺寸，请调用组的 `size`。

- `maxVisible` 是最多绘制的头像数量，不包含后面的 `+N` 数量按钮。默认最多 5 个头像；当有更多可见头像时，数量按钮再占一项。`getVisibleCount()` 是当前实际绘制头像数，`getOverflowCount()` 是被数量按钮汇总的数目。
- 头像因为超过上限而不绘制、不参与 hit testing，但仍附着在组内，也不改变其 `isVisible()` 属性。应用显式 `avatar.setVisible(false)` 的头像既不绘制，也不计入 `+N`；再次显示会恢复。应用仍可观察和维护自己的可见状态。
- `remove(avatar)`、`avatar.remove()` 或重新放入另一个 Scene2D 父级会永久移出该组，后续重算不会将其抢回。`clearAvatars()` 和原生 `clearChildren()` 都移除所有头像并保留内部数量按钮，因此同一个组可以清空后继续添加头像。使用 `toFront()` / `toBack()` 等原生重排会影响哪些头像优先显示。
- `size(value)` 必须是有限值且至少为 20；`overlap(value)` 必须有限、非负且小于 size。尺寸缩小后也必须仍大于已配置的 overlap，非法调用在改变参数前抛出异常。`maxVisible` 至少为 1。
- 相邻头像的横向步长为 `size - overlap`。数量按钮使用真实 `UiButton`；当数字增长或字体放大时会按自然文字宽度加宽，避免 `+100` 一类数量被强制塞进小圆中。`onOverflow` 获得点击时的最新汇总数量；没有观察者时数量按钮禁用。
- `getOverflowButton()` 用于样式设置和输入测试。它是组件保留的内部按钮，请通过 `onOverflow` 注册动作，不要移出或覆盖其内部点击处理器。组件根据汇总数量控制它的可见性；临时 `setVisible(false)` 会同时停止绘制和命中但保留已分配的空间，下一次数据或字体重算会重新应用数量对应的可见性。组只接收 `UiAvatar` 类型的普通子 Actor。

头像组提供确定性的自然尺寸与同等最小尺寸，不会为了窄窗口自动缩小头像或覆盖 `maxVisible`。窄容器应尊重 `getMinWidth()`，或由应用降低 `maxVisible` / `size`；强行分配小于 minimum 的宽度会有内容延伸。空组的自然尺寸为零。原有 `UiAvatar` 的在线状态点本来会在头像边缘外延伸少量像素，组不会裁掉它。

两个组件都保留已完成的测量与布局；可通过 `getMeasurementCount()`、`getLayoutCount()` 检查稳定帧是否重复工作。计数表示测量/布局次数，不代表 GPU 时间或设备帧率。专项测试位于 `UiSearchAvatarTest`，覆盖真实控件键盘生命周期、文字事件取消、选区与撤销恢复、IME、重复 Enter、窄布局、只读/禁用、头像隐藏/移除/重排、数量操作和字体变更。
