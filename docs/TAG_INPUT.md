# 标签输入 UiTagInput（开发中）

`UiTagInput` 位于核心 `ui` 模块的 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起提供。

```java
UiTagInput tags = new UiTagInput(ui, "输入标签后按 Enter")
    .tags("桌面", "移动端")
    .maxTags(8)
    .onChange(values -> saveTags(values));

tags.addTag("libGDX");
tags.removeTag("桌面");
tags.setTags(Arrays.asList("游戏", "工具"));
```

组件由真实的 `UiTextField` 和标准 `UiButton` 组成。每个标签按钮带关闭图标，点击或聚焦后按 Enter/Space 可移除。沿用当前主题、共享字体和按钮的文字省略规则；超长中文、英文、emoji 混合标签会收窄并显示省略号，关闭图标仍在按钮内部。标签按自然宽度折行，输入框在剩余宽度不足时移到下一行，随后占满当前行。

- Enter 提交当前输入；空输入时 Backspace 删除最后一个标签。正在组合输入的 IME 内容不会作为已确认标签提交。
- Tab 不被组件拦截，继续使用舞台现有的焦点导航。`getField()` 可用于设置键盘焦点、请求原生输入或访问当前输入选区。
- 标签先 `trim()`，空值忽略，相同文字按大小写精确去重，顺序保留第一次出现的位置。`null` 和包含内部控制字符的多行标签会被拒绝。
- `maxTags(0)` 表示不限制。`addTag` / `submitDraft` 达到上限返回 `false` 并保留草稿。批量 `setTags` 超过上限、或将上限缩小到现有数量以下，会抛出 `IllegalArgumentException` 并保留原状态。
- 空草稿、重复草稿不会被清空。应用可通过 `getDraft()` / `setDraft(String)` 读取或设置草稿。
- `setDisabled(true)` 禁止编辑和标签移除；`readOnly(true)` 保留草稿文字的选择/复制能力，同时禁止用户更改标签。程序仍可调用 `setTags` / `addTag` / `removeTag` 更新数据。
- `error(true)` 显示语义错误边框。错误文案与业务验证由应用或外层 `UiFormItem.value(() -> String.join(",", tags.getTags()))` 负责；不会把重复标签自动解释为业务错误。

## 数据与可取消事件

`getTags()` 与 `onChange` 的参数都是不可修改的稳定快照，后续修改不会改变之前保存的快照。`setTags(Collection<String>)`、`addTag`、`removeTag`、`clearTags`、`submitDraft` 返回是否接受了实际变化；无变化时不发事件。

所有成员变化都在 `UiTagInput` 上发出标准 Scene2D `ChangeEvent`。监听器可以取消事件；Enter 提交被取消时，标签、原草稿、光标、选区及草稿撤销历史一起恢复。只有接受后的变化才调用 `onChange`。不要在 `ChangeEvent` 内重入修改标签；需要级联修改时使用接受后的 `onChange`。

草稿自己的 `ChangeEvent` 保留在 `getField()` 上，不会冒泡成外层的“标签集合变化”。成功提交清空草稿属于同一个成员事务，不另发一个可独立取消的输入框变化事件。标签变化不会重新挂接输入框，因此不会因标签按钮重建而主动结束输入框的原生输入会话。

## 布局与缓存

`inputMinWidth(float)` 配置输入框期望的最小行宽（默认 120）；窄到不足此宽度时按容器可用宽度收缩。`gap(float)`、`pad(float)` 经过共享 metrics 缩放。最小高度保留当前宽度下全部标签行和编辑行；父级应允许内容增长或提供滚动。放入 Table 时应让组件取得宽度并使用自身首选高度，例如 `table.add(tags).growX().minWidth(0)`。

组件保留标签按钮与测量结果。稳定的 `act` / `validate` / 首选尺寸查询不会重新分行，草稿正常编辑也不改变行布局；成员、宽度、字体 generation 或间距 metrics 变化后才重新测量。`getMeasurementCount()`、`getLayoutCount()`、`getRowCount()` 提供诊断数据。字体光栅化、过滤、基线和抗锯齿设置均不由这个组件修改。

专项 JVM 测试为 `UiTagInputTest`，覆盖事务取消/异常/重入、草稿与 undo、不可变快照、重复与上限、键盘/组合输入、共享移除按钮、窄宽度混合文本及稳定帧测量计数。桌面 GL 或真机输入验证由应用集成检查补充。
