# 固定行高虚拟列表

`UiVirtualList<T>` 位于 `com.lzt841.gdxui.widget`，适合成员列表、搜索结果、日志摘要等固定行高数据。它只为可见区和预加载区创建行 Actor，再把这些 Actor 绑定到新的数据项；10 万条数据不会创建 10 万个控件。

这个 API 自 `v1.2.0` 起提供。它复用真实 `UiScrollPane`，保留裁剪、滚动条、鼠标滚轮、触摸拖动、惯性和嵌套滚动的既有实现。

## 基本使用

```java
List<String> records = new ArrayList<String>();
for (int i = 0; i < 10000; i++) records.add("Record " + (i + 1));

UiVirtualList<String> list = new UiVirtualList<String>(ui, 44,
    () -> new UiLabel(ui, "", UiTokens.FONT_BODY),
    (actor, item) -> ((UiLabel)actor).setText(item));
list.items(records).overscan(2);

// 父布局必须给出有界高度；不要把虚拟列表按全部数据高度展开。
table.add(list).growX().height(280).minWidth(0);
list.scrollToIndex(5000, true); // 显示并居中，立即停止当前惯性滚动
```

需要导入 `java.util.ArrayList`、`java.util.List`，以及已有的 `UiLabel`、`UiTokens`。

工厂必须返回新的、尚无父容器的 Actor。绑定器需要完整重置每项状态，包括文字、图标、禁用状态和业务回调。绑定时设置回调应替换原回调，不要不断追加监听器：

```java
UiVirtualList<Record> actions = new UiVirtualList<Record>(ui, 48,
    () -> new UiButton(ui, ""),
    (actor, record) -> {
        UiButton button = (UiButton)actor;
        button.setText(record.name);
        button.setDisabled(!record.enabled);
        button.onClick(() -> openRecord(record.id));
    });
```

Actor 由列表重复使用，不能把 `getRow(index)` 得到的实例当作某条数据的永久身份。应用拥有数据和外部资源；列表不自动销毁纹理、字体或业务对象。

如果行中包含编辑器，绑定新的记录时也要重置编辑状态。`UiTextField.setText` 对相同文字是无操作，不会主动丢弃上一条记录的撤销历史。可以在绑定器中直接装载模型，再设置选区与当前记录的回调；装载过程不作为用户值变更发送：

```java
UiTextField field = (UiTextField)actor;
field.model().setText(record.value); // 即使值相同，也清空前一记录的撤销/重做
field.setSelection(field.getText().length(), field.getText().length());
field.onChange(value -> record.value = value);
```

需要保留每条记录的草稿或选区时，把这些值放在业务模型中，再由绑定器恢复；不要依赖某个池中编辑器一直代表同一条数据。

## 尺寸与测量

- 构造参数和 `rowHeight(value)` 是正的逻辑行高，实际行高为 `rowHeight × spacingScale × max(1, fontScaleMultiplier)`。Stage 的整体 UI scale 由现有坐标变换处理，不重复乘入行高。
- `getEffectiveRowHeight()` 返回实际逻辑高度。放大字体时行高自动增大；字体缩小至默认以下不会进一步压低基础行高。行高不会从子控件首选尺寸或文本换行高度推导。
- 每一行获得相同高度和当前可用宽度；滚动条在右侧使用的 8 个逻辑像素不分配给行内容。允许子控件换行时，应用仍需为最多行数预留足够行高。
- 首选宽度为 320，首选高度为最多 8 行；最小宽高为 0。零宽或零高不创建可见行，恢复尺寸后重新绑定需要的区间。
- 当前 Actor 池容量不超过 `min(数据量, ceil(视口高度 / 行高) + 1 + 2 × overscan)`，另可保留最多两个不同的离屏焦点行。若应用显式使用很大的 overscan，Actor 数量也会相应增加。
- 相同可见区间、尺寸、数据版本和焦点下，后续帧不重新绑定或重新放置行。滚动只改变内容位置；跨过行边界才绑定新进入区间的数据。
- 数据总高度必须是有限浮点数。Scene2D 使用单精度坐标，极大总高度会降低亚像素精度；本组件没有对任意大数据集提供双精度或分段滚动坐标。

## 数据更新

`items(list)` 保存不可修改的成员快照，之后修改源 List 不会改变列表。数据项本身仍属于应用；修改其属性后调用 `refresh()`，可使当前可见行重新绑定。`items` 和 `refresh` 都保留并钳制当前滚动位置，数据减少或清空后不会保留旧滚动范围。

所有数据、布局和滚动 API 均应在渲染线程调用。后台任务应通过 `Gdx.app.postRunnable` 提交数据。不得从行工厂、绑定器或行退役过程中的监听器里递归调用 `items`、`refresh`、`rowHeight`、`overscan` 或 `scrollToIndex`；需要更新时延迟到当前回调结束。

绑定器抛出异常会传回调用者，该行保持不可输入/不可见，后续验证会重新尝试绑定。应用应先修正绑定器或数据；这不是把所有业务绑定回调作为一个可回滚事务执行。工厂也不得返回 null、重复 Actor、已有父容器的 Actor，或列表自身及其祖先。

`getScrollPane()` 用于配置已有滚动条和滚动行为。列表拥有内部内容和行包装器，不应调用 `setActor`、`clearChildren` 等接口替换它们；清空数据应使用 `items(Collections.emptyList())`。直接给列表增加子 Actor 也不受支持。

## 焦点、输入与回收

- 含有键盘焦点或滚动焦点的行即使滚出预加载区也保持原数据绑定，不会突然变成另一条记录。输入仍指向原行；失去焦点后该行才可以复用。编辑器的持久草稿应保存在应用数据模型中，不依赖行实例一直存在。
- 回收前取消整棵行子树上的触摸焦点，并运行 `UiControl` 的原生隐藏清理流程，再恢复应用原有的可见状态。这样清理按压、选择手势、编辑菜单和原生文本会话；旧按下操作不会在新记录上触发抬起激活。复合编辑器 `UiPasswordField` 和 `UiSearchField` 还会执行自身的隐藏清理，复用时恢复密码遮罩并清除残留的按住 Enter 状态。
- 编辑器会话在请求平台关闭之前同步失效，避免 Android/iOS 延迟提交的最后一条 IME composition 覆盖复用后的新记录。
- `items()` 和 `refresh()` 会先请求清除行内焦点。若 `FocusListener` 否决失焦，则抛出 `IllegalStateException`，旧数据和绑定保留；正常的可取消焦点流程还会恢复之前的键盘/滚动焦点。应用可先处理或撤销焦点否决，再重试数据变更。
- 退役中的行拒绝重新获得焦点，避免取消输入的回调把焦点迁移到将被复用的 Actor。正常滚动时的离屏焦点行最多对应 Stage 的键盘和滚动两个焦点所有者。
- 列表隐藏时取消滚动和行输入、关闭原生编辑；祖先隐藏在下一次 act/validate 时执行相同清理。即使应用坚持否决失焦，隐藏子树仍拒绝键盘与新焦点事件。原生 Stage 的焦点引用不能绕过其否决规则强制清空。

这不是完整的数据表或多选模型，不自带排序、筛选、分页、可变行高或从远程源按需请求数据。选择状态和项目动作可以由行中的真实 `UiButton`、`UiCheckbox` 等已有组件实现。

## 诊断与验证

`getFirstVisibleIndex()` / `getLastVisibleIndex()` 返回当前实际可见的首尾索引（含尾项），空区间返回 -1，均不包含 overscan 或离屏焦点行。`getRenderedRowCount()` 返回可见区加 overscan 的绑定数；`getInstantiatedRowCount()` 返回当前池中实际 Actor 数量。`getCreatedRowCount()` 累计工厂调用次数，`getBindCount()` 累计成功绑定次数；缩小窗口后再次扩大时，累计创建数可能高于当前池容量。

核心回归测试位于 `UiVirtualListTest`，覆盖 10 万项数据、首尾和大跨度定位、逐行复用、120 个稳定帧、清空/缩短、放大字体、零尺寸、焦点否决、原生输入延迟回调和回收期间的指针/焦点隔离。运行：

```powershell
.\gradlew.bat :ui:test --tests '*UiVirtualListTest' -PdesktopOnly=true --max-workers=1
```

桌面实际 GL 场景由公共组件扩展检查夹具提供，验证结果以当前运行输出为准。桌面触摸模拟不能替代 Android/iOS 真机输入和性能验证。
