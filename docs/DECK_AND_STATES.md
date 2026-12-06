# 保留页面与四态容器（开发中）

`com.lzt841.gdxui.layout.UiDeckLayout` 和 `com.lzt841.gdxui.widget.UiStateView` 自 `v1.2.0` 起提供。

## UiDeckLayout

```java
UiDeckLayout pages = new UiDeckLayout(ui)
    .pad(12)
    .add("overview", overview)
    .add("settings", settings)
    .add("history", history);

pages.show("settings");
pages.onChange(key -> {
    // 接受切换之后再把焦点交给新页面的具体输入控件。
    if ("settings".equals(key)) ui.stage().setKeyboardFocus(nameField);
});
```

- key 必须非空且唯一，同一个 Actor 不能同时作为两个 key 的页面。首次添加的页面自动激活，这个初始化不发切换事件。
- `show(key)` 只激活指定页面；`show(null)` 暂时不显示任何页面。未知 key 抛出 `IllegalArgumentException`，无变化、事件取消或焦点拒绝离开时返回 `false`。
- `getActiveKey()` / `getActivePage()` 读取当前值，`getPage(key)` 读取已注册的原始 Actor。`getKeys()` 是按插入顺序排列的不可修改快照。
- `removePage(key)` 删除页面。删除当前页时，先通过正常可取消切换激活第一个剩余页面；若切换被拒绝，页面也不会被删除。`clearPages()` 同样先通过可取消切换关闭当前页。
- 原生无 key 的 `addActor` 被拒绝。使用 `add(key, actor)` 注册页面；不要修改内部包装容器。

每个原始页面都有一个由 deck 管理的包装容器。切换只隐藏包装容器，**不会改写调用方页面 Actor 的 `visible`、`Touchable` 或禁用状态**。若页面原本被调用方隐藏，切换到它也不会强制显示。非活动页面保留在舞台树中，保持现有输入内容和子 Actor，但其 `act`、绘制、命中和布局均暂停。标准 Tab 焦点枚举跳过隐藏包装容器；直接尝试给非活动页或隐藏后代设置键盘/滚动焦点会被取消，直接输入事件也被拦截。

默认仅测量活动页，因此页面之间的首选尺寸可以不同。填充页面时遵守子 `Layout` 的最小/正数最大尺寸，正数最大尺寸会形成居中留白。`pad(all)` 或 `pad(top, right, bottom, left)` 使用共享 padding metrics。内容原本要求的最小宽高仍有意义：若父容器硬性分配更小空间，布局不会偷偷抹去子元素的最小约束。直接使用可换行 `UiLabel` 时，应根据应用需要通过 Table 的 `minWidth(0)` 单元格等方式提供可收缩的宽度约束。

稳定的测量结果保留到页面、实际宽度、字体、metrics 或子布局失效为止；原生 Actor 的 authored 尺寸不会被布局自己分配的尺寸覆盖。`getMeasurementCount()` / `getLayoutCount()` 提供诊断计数。非活动页上的动画/定时 Actor action 也暂停；需要持续运行的后台逻辑应放到页面之外。

### 切换事件、焦点与外部移除

`show` 在 deck 上发一个标准、可冒泡的 Scene2D `ChangeEvent`，监听器可读取预览中的新 key 并取消事件。取消或监听器抛异常时恢复原活动页及切换前的键盘/滚动焦点快照。回滚焦点仍通过标准 Stage API，应用自己注册的焦点监听器仍具有拒绝能力。不要在预览事件中重入修改 deck；接受后的 `onChange` 才是级联切换和设置新焦点的位置。

接受的切换会释放旧页的键盘/滚动焦点、取消旧页全部后代的触摸捕获，并关闭仍属于旧页的原生输入会话。焦点离开被正常 `FocusListener` 否决时，整个切换会回滚，旧页不会变成隐藏但仍接受输入的页面。

调用方主动隐藏活动页（或其包含焦点的中间 Group）后，下一次 `act` 或测量检查会清理其焦点、触摸捕获和所属原生输入会话；隐藏事件本身由调用方控制，无法由 deck 撤销。若应用的焦点监听器坚持否决释放，Stage 的焦点引用可能保留，但 deck 仍阻止隐藏页的 Scene2D 输入并关闭所属原生会话。

页面 Actor 被外部原生移除或重新挂到别处时，该 key 自动注销，组件不改变它的新父容器或原始可见性。若移走的是活动页，活动 key 变为 `null`，不会自动打开另一个页面，也不会发出一个假装可以否决既成移除的切换事件。随后可以显式调用 `show` 选择剩余页面。

## UiStateView

```java
UiStateView results = new UiStateView(ui, resultsTable)
    .loadingText("正在加载项目…")
    .emptyText("暂无项目", "创建第一个项目后会显示在这里。")
    .errorText("加载失败", "请检查网络后重试。")
    .retryText("重试")
    .onRetry(() -> reloadProjects());

results.setState(UiStateView.State.LOADING);
// 应用完成请求后，在渲染线程更新数据，再切换：
results.setState(items.isEmpty() ? UiStateView.State.EMPTY : UiStateView.State.CONTENT);
```

四态为 `LOADING`、`CONTENT`、`EMPTY`、`ERROR`，默认状态为 `CONTENT`。`state(State)` 提供链式配置，`setState(State)` 返回是否接受了实际切换，`getState()` 读取当前状态。组件不创建线程、执行网络请求或推断任务结果。

四个页面只构造一次。加载页使用真实的 `UiSkeleton` 和可换行文字；空页使用 `UiEmpty`；错误页使用 `UiResult` 和真实的 `UiButton`。内容页通过 `setContent(actor)` / `getContent()` 管理，状态切换保留输入与滚动状态，不重新创建应用内容。替换内容时先尊重仍归本组件所有的旧内容的焦点离开否决；外部已将旧 Actor 挂到别处后，更新本组件不会再清理它在别处的焦点。

`getRetryButton()` 可访问实际重试按钮。未配置 `onRetry` 时不显示按钮，`onRetry(null)` 收起按钮。回调只在当前状态为 `ERROR` 时运行；组件不会擅自切回加载态，应用决定重试过程。

默认文案使用 `state.loading`、`state.empty.title`、`state.empty.description`、`state.error.title`、`state.error.description`、`state.retry` 六个本地化 key，并跟随 `ui.setLocale(...)` 更新。`loadingText`、`emptyText`、`errorText`、`retryText` 解除对应默认绑定，保留调用方自定义文案。

状态切换在 **UiStateView 本身** 发出唯一一次可取消的 `ChangeEvent`。内部 deck 在建立 Scene2D capture/bubble 链之前就把事件交给 StateView，因此外层 capture listener 不会重复收到内部 deck 事件和状态事件。`onChange(Consumer<State>)` 只在切换最终接受之后调用。应用内容自己的变化事件仍可以正常冒泡，但不会触发 `onChange` 状态回调。

加载、空、错误页使用自然高度作为最小高度，避免父布局将换行文案压扁；内容态保留应用内容自己的最小尺寸约束。窄宽度下说明自然换行，重试按钮使用标准按钮的省略和折行布局规则。

## 验证

`UiDeckStateViewTest` 包含 26 项专项 JVM 检查，覆盖唯一 key/快照、仅活动页 act/draw/hit/measure、原始显隐状态、事件取消/异常/重入、键盘及滚动焦点否决、取消前主动改焦点后的回滚、隐藏后代的焦点/原生输入清理、外部 reparent、窄宽换行、稳定 120 帧测量计数、四态内容保留、父 capture 唯一事件、重试按钮及实时语言切换。

```powershell
.\gradlew.bat :ui:test --tests '*UiDeckStateViewTest' -PdesktopOnly=true --max-workers=1
```

专项测试使用实际 Scene2D 事件传播与无 GL 舞台夹具；它不代替桌面帧缓冲、Android/iOS 原生 IME 或真机触摸验证。
