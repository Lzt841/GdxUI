# 密码输入框

`UiPasswordField` 位于 `com.lzt841.gdxui.widget`，自 `v1.2.0` 起在 `:ui` 核心模块提供。

它组合真实的 `UiTextField` 和标准 Ghost `UiButton`。默认隐藏密码，右侧按钮在“显示 / 隐藏”间切换；预留两种文案中较大的宽度，因此切换时不会改变编辑区的宽度。按钮和编辑器共用现有主题、字体与键盘交互。

```java
UiPasswordField password = new UiPasswordField(ui, "Password")
    .onChange(value -> validatePassword(value))
    .onSubmit(() -> signIn());

password.text("initial value");
password.getField().maxLength(128);
password.getField().setSelection(7, 2);
password.revealed(true);       // 保留选区方向、光标和撤销历史
password.readOnly(true);       // 允许显示和选择，禁止编辑
password.setDisabled(true);   // 立即隐藏密码，禁止显示和提交
```

## API

| 方法 | 作用 |
| --- | --- |
| `UiPasswordField(ui[, placeholder])` | 创建默认隐藏的密码编辑器 |
| `text(value)` / `setText(value)` / `getText()` | 设置和读取原始值；null 视为空字符串 |
| `placeholder(value)` | 设置占位文案和编辑器可访问名称 |
| `onChange(Consumer<String>)` | 接受值变更后调用 |
| `onSubmit(Runnable)` / `submit()` | Enter、原生 IME 或显式提交；组合输入期间不提交 |
| `revealed(boolean)` / `setRevealed(boolean)` | 更改显示状态；后者返回是否实际改变 |
| `toggleReveal()` / `isRevealed()` | 切换和读取显示状态 |
| `readOnly(boolean)` / `setReadOnly(boolean)` | 只读；程序仍可更新值 |
| `setDisabled(boolean)` | 禁用两个子控件，并立即隐藏密码 |
| `getField()` / `getRevealButton()` | 获取真实编辑器和标准操作按钮 |
| `getMeasurementCount()` / `getLayoutCount()` | 检查稳定帧是否重用了测量和放置结果 |

## 值事件和输入行为

值变更只产生一个目标为 `UiPasswordField` 的标准 Scene2D `ChangeEvent`。父级捕获监听器也直接看到这个目标，不会先收到内部编辑器的值事件。事件可以取消；取消或监听器抛错时，原编辑器恢复文本模型、定向选区和撤销历史。接受后才调用 `onChange`。

请在可取消事件里检查或拒绝新值，将进一步的值更新放到接受后的 `onChange`。事件派发期间重入修改同一密码控件会抛出异常。`getField().onChange(...)` 可添加一个编辑器观察回调，不会覆盖组合控件的内部事务。

一次物理 Enter 只提交一次，按住后的重复 keyDown 和 keyTyped 换行不会重复提交。输入法组合尚未结束时 Enter 不提交；需要松开并再次按下 Enter。原生会话提交与显式 `submit()` 使用同一回调路径。

## 显示状态和生命周期

- 编辑器和显示按钮之间移动焦点时保留显示状态。焦点离开整个控件时隐藏；即使外部监听器随后拒绝这次失焦，也保持隐藏。
- 隐藏自身、离开 Stage 或禁用时立即隐藏。祖先容器隐藏后，在下一次 `act`、`validate` 或尺寸测量时隐藏；标准 Stage 更新循环会执行这个同步。
- 如果宿主在页面停用期间同时暂停子树的 `act` 和测量，例如不活动的保留页面，控件无法观察这段时间的祖先显隐变化。停用页面时应显式调用 `password.revealed(false)`，尤其是未获得焦点但由程序主动显示过的密码。
- 禁用或自身/祖先不可见时，`setRevealed(true)` 返回 false。未挂 Stage 的可见控件允许程序设置显示状态；挂入 Stage 时重新隐藏。
- 只读不等于禁用：只读仍允许显示已有值和提交，但不允许用户编辑。

显示状态不产生值变更事件。按钮文案及可访问名称来自 `password.show`、`password.hide` 本地化键，跟随实时语言切换。字号和间距变化会使测量失效，稳定帧复用测量及布局结果。被强制分配小于自然最小宽度时，两个子控件仍保留在分配区域内。

## 密码与原生输入契约

显示仅改变字形可见性，始终保留 `UiTextField` 的 password 模式，因此显示期间也禁止复制、剪切、自动更正和选区放大。`getField().password(false)` 会拒绝；`getField().passwordVisible(value)` 通过同一显示状态检查。原生输入类型默认为 Password；已有原生会话通过 `updateConfiguration` 更新显示状态，不重建会话，也不重置组合输入或定向选区。

原生密码输入需要非 null 的 `UiTextInputAdapter`。当应用调用 `ui.setTextInputAdapter(null)` 后，`getField().requestNativeInput()` 不执行任何原生调用，也不会退回不带密码键盘类型约定的通用 `getTextInput` 对话框；Scene2D 的键盘编辑继续可用。禁用、只读或自身/祖先隐藏时也不会开启原生密码会话。

应用通过 `getText()`、值回调和编辑器模型获取的仍是原始字符串。组件负责展示和输入行为，不执行认证、网络请求或密码持久化。原生平台是否禁止系统截屏由宿主应用决定。

## 检查

```powershell
.\gradlew.bat :ui:test --tests '*UiPasswordFieldTest' -PdesktopOnly=true --max-workers=1
```

测试覆盖默认隐藏、Unicode 遮罩、显示期间的复制/剪切保护、取消/抛错回滚、内部与外部焦点切换、显隐/离场/禁用、只读、Enter 重复与 IME、原生会话原地配置、缺少适配器时禁用通用原生对话框、极窄几何、实时语言/字号以及 120 个稳定帧的布局计数。
