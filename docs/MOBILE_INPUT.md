# 移动端窗口、安全区与输入法

日期：2026-12-04。移动端使用自绘 `UiTextField`、`UiTextArea`，Android/iOS 原生编辑器仅承担输入法连接与编辑缓冲区。可见文字、光标、选区、触摸手柄及编辑菜单仍由 GdxUI 绘制。[触摸选字交互](TOUCH_TEXT_EDITING.md) 描述长按、拖动和松手后的行为。

## 模块与接入点

| 模块 | 类 | 职责 |
| --- | --- | --- |
| `ui` | `UiTextInputAdapter` | 文本、带方向的选区、合成输入、键盘类型和会话生命周期协议 |
| `ui` | `UiContext`、`UiStage`、`UiWindowInsets` | 安全区、键盘实际遮挡、逻辑坐标和焦点光标避让 |
| `ui-android` | `UiAndroidWindow` | 透明系统栏、可选隐藏系统栏、主题图标、安全区和 IME 动画几何 |
| `ui-android` | `UiAndroidTextInputAdapter` | Android `Editable`、`InputConnection`、合成区、光标候选位置及键盘切换 |
| `ui-android` | `UiAndroidBackHandler` | Android 硬件/预测返回键到 `UiStage.back()` 的渲染线程路由及 Activity 回退 |
| `ui-ios` | `UiIosTextInputAdapter` | UIKit `UITextView`、marked text、first responder、候选位置及键盘/安全区通知 |

`android`、`ios` 演示启动器已经接入对应模块；`Main` 将画廊添加到 `stage.content()`。独立应用通过 Gradle 添加对应平台模块即可使用。`-PdesktopOnly=true` 不包含移动端模块。

## Android

`AndroidLauncher` 使用 `initializeForView` 取得真实 GL View，并在渲染线程的 `build` 阶段安装桥接。初始化配置为 `useImmersiveMode=false`、`renderUnderCutout=true`，统一由 `UiAndroidWindow` 管理系统栏，避免两套窗口策略相互覆盖。

```java
// GL View 已由 initializeForView 创建并交给 setContentView。
stage.setPixelDensity(Math.max(1, Gdx.graphics.getDensity()));
ui.setTextInputAdapter(new UiAndroidTextInputAdapter(activity, glSurface));
window = new UiAndroidWindow(activity, glSurface, ui).install();
backHandler = new UiAndroidBackHandler(activity).install();

// render() 中；主题不变时不会逐帧向 Android 主线程投递工作。
window.syncTheme();

// 可选：隐藏系统栏，用户从边缘滑动时临时显示。
window.immersive(true);

// dispose() 中先移除窗口监听，再释放 UiContext。
backHandler.dispose();
window.dispose();
```

默认模式保留透明状态栏和导航栏，应用背景可延伸到系统栏后方；控件由安全区保护。系统图标跟随亮/暗主题。旧 Android 不支持深色系统图标时，为浅色界面添加必要的暗色底衬。窗口使用 `adjustResize`，不通过系统整体平移改变 GL 输入坐标。

`UiAndroidWindow` 监听系统 Insets、GL View 布局和键盘动画，按真实 GL View 在窗口内的位置计算遮挡，合并重复更新并投递到渲染线程。它不消费 Insets，应用其他原生叠层仍可使用这些信息。销毁时移除其监听器。

`UiAndroidTextInputAdapter` 使用不绘制、不参与触摸命中的 `EditText` 建立原生 `InputConnection`。合成文本、批处理编辑、周边文本、按 Unicode code point 删除和硬件按键经过系统编辑缓冲区。通过 `CursorAnchorInfo` 和 GdxUI 光标矩形报告候选位置。系统输入法决定候选窗的最终呈现位置。

键盘被系统手势隐藏后，会话可以继续保留；再次轻点调用 `showKeyboard(owner)`，不会为显示键盘而重建当前合成会话。密码类型禁用建议与个性化学习选项，阻止自绘及原生桥接中的复制和剪切，并关闭全屏提取编辑界面。应用退出、焦点切换、控件禁用或只读时，桥接会关闭对应会话。

## iOS

`UiIosTextInputAdapter` 在 libGDX 初始化后构造，并安装到对应 `UiContext`：

```java
UiIosTextInputAdapter inputBridge =
    new UiIosTextInputAdapter((IOSApplication)Gdx.app, ui);
ui.setTextInputAdapter(inputBridge);

// render() 中，跟随主题、surface 尺寸和系统安全区变化。
inputBridge.updateWindow();
```

桥接将透明且不参与命中的 `UITextView` 放在独立宿主 View 内，通过 first responder 接收键盘与输入法切换。marked text 经 `updateComposition` 同步；`getCaretRect`、`getFirstRect` 返回自绘控件的光标位置。可见密码仍保持 UIKit secure text entry，显示变化仅影响自绘文字。`UiContext.dispose()` 负责释放已安装桥接的视图、delegate 和通知监听。

当前 iOS 启动器设置 `statusBarVisible=true`、`hideHomeIndicator=false`、`HdpiMode.Logical`，并使用完整窗口边界绘制背景。安全区负责保护状态栏、刘海和 Home 指示器附近的交互内容。`Info.plist` 需与启动器的状态栏策略保持一致。

iOS 的 libGDX 逻辑尺寸使用 UIKit points，Retina 像素不应再次作为用户缩放应用。Android 的 surface 尺寸按实际像素报告，因此启动器通过 `stage.setPixelDensity(...)` 转为逻辑 UI 尺寸。

## 坐标、缩放与安全内容根

`UiStage.setPixelDensity(density)` 表示渲染表面每逻辑 UI 单位对应的像素数量。它与用户可调的 `ui.metrics().setUiScale(...)` 独立，`ScreenViewport` 使用：

```text
unitsPerPixel = 1 / (pixelDensity × uiScale)
```

不要把字体缩放、用户 UI 缩放与平台像素密度重复相乘。文字/命中测试/光标通过同一个 Stage 转换，原生桥接再将 Stage 光标矩形转换为实际平台坐标。

```java
gallery.setFillParent(true);
stage.content().addActor(gallery);

Rectangle safe = stage.getSafeBounds();       // 系统栏、刘海等之外
Rectangle visible = stage.getVisibleBounds(); // 再扣除键盘实际遮挡
```

`stage.content()` 按系统安全区设置内容根大小。对话框遮罩直接添加在 Stage，覆盖完整窗口；卡片、上下文菜单、提示和触摸操作栏使用可视边界定位。键盘出现后，嵌套滚动容器只补足光标被挡住的距离。普通内容平移不应被逐帧的光标同步反向拉回。

原生宿主只在渲染线程调用：

```java
ui.setWindowInsets(left, top, right, bottom, keyboardBottom);
```

参数是**已经与真实 GL surface 相交后的遮挡像素**，不是整个窗口原始报告的尺寸。如果 `adjustResize` 已让 GL View 结束于键盘上方，`keyboardBottom` 必须为 0。底部导航栏与键盘遮挡取最大值，不能相加。显式 Insets 启用后，libGDX 的原始 `KeyboardHeightObserver` 不再覆盖这些数据，避免重复避让。

安全根保留不含键盘的应用布局；键盘遮挡由焦点避让及浮层定位处理。单行输入框会连同下边框完整露出，多行和过高的自定义编辑器按光标行避让。横竖屏、窗口尺寸和用户缩放变化后，所有边界重新由同一 Stage 坐标系统换算。

## 输入选项与密码

```java
UiTextField email = new UiTextField(ui)
    .keyboardType(Input.OnscreenKeyboardType.Email)
    .autocorrect(false);

UiTextField secret = new UiTextField(ui).password(true);
secret.passwordVisible(true); // 不改变文本、选区与密码隐私语义

UiTextArea notes = new UiTextArea(ui).wrap(true).autocorrect(true);
```

| 类型 | Android | iOS |
| --- | --- | --- |
| `Default` | 普通文字，可配置纠错 | 普通文字，可配置纠错 |
| `NumberPad` | 有符号/小数数字输入，密码模式使用数字密码类型 | UIKit NumberPad |
| `PhonePad` | 电话键盘 | UIKit PhonePad |
| `Email` | 邮箱类型 | EmailAddress |
| `URI` | URI 类型 | URL |
| `Password` / `password(true)` | 安全输入、禁用建议 | secure text entry |

`NumberPad` 是当前 libGDX 枚举中的数字键盘提示，不是完整的数据验证规则；需要限制数值时仍应使用 `UiNumberField` 或 `inputFilter(...)`。当前 iOS 映射为 `UIKeyboardType.NumberPad`，不能保证出现负号或小数点。需要直接输入带符号小数的应用可选择普通键盘并保留数值过滤，或扩展平台桥接提供 DecimalPad/自定义附件。

`passwordVisible` 仅切换可见字形。密码仍禁用复制、剪切、放大镜与自动纠错，原生桥接保持平台安全输入类型。密码显示按完整字素处理 emoji 和组合字符。只读控件允许选择和复制普通文字，但不会开启编辑会话。平台安全输入配置不是阻止当前活动系统输入法访问所有编辑上下文的隔离机制。

`keyboardType(...)`、`autocorrect(...)`、密码选项和最大长度变化会调用活动适配器的 `updateConfiguration(owner)`。默认 `GdxTextInputAdapter` 仍可作为缺少专用桥接的回退；libGDX 的基础原生输入 API 不提供本项目专用桥接的完整实时选区、合成与动态配置能力。

## 会话同步与扩展

`Session.getSelectionStart()`、`getSelectionEnd()` 返回排序后的选区边界。方向由 `getCaretPosition()` 和 `getSelectionAnchor()` 表达；向控件回传时使用：

```java
session.update(text, caret, anchor);
session.updateComposition(text, caret, anchor, composingStart, composingEnd);
```

偏移是 UTF-16 文档偏移，控件将光标定位到字素边界。合成结束时传入 `-1, -1`。`UiTextField`、`UiTextArea` 暴露 `getComposingStart()`、`getComposingEnd()`；普通文字合成区绘制下划线，密码不会用放大镜或下划线泄露合成明文。

两个专用桥接将原生缓冲区保留在平台主线程，`Session` 调用保留在渲染线程。每次原生编辑递增 revision，只有对应 revision 的渲染确认才能回写；迟到的旧光标快照不能覆盖刚输入的字符。会话标识隔离旧编辑器的回调，Android 另以 InputConnection epoch 隔离输入法切换后的旧连接。自定义适配器应保持这些线程与版本保护，并在 `dispose()` 中解除监听。

## 验证记录与边界

2026-12-05 的 Android API 36 模拟器复测已实际通过 **17 项原生测试**（`build/android-input-performance-instrumentation.log`）：16 项 `Editable`/`InputConnection` 测试和 1 项系统栏主题恢复测试。此前 12 项的记录保留在 `build/android-input-window-instrumentation.log`。覆盖合成提交、emoji 删除、批处理、切换输入法时遗留的批处理、旧快照/旧连接、选区方向、过滤回写、键盘选项、密码保护，以及密码切换回普通输入的真实 `EditorInfo`。普通会话明确不保留密码 transformation、密码 variation 与个性化学习禁用标记；关闭自动纠错也不把普通输入转换成密码。

新增性能断言覆盖 1,000 次连续光标更新仅保留一个待处理主线程消息、稳定状态不重复发布快照、只移动选区不复制整个原生文本，以及新输入连接清除旧监控状态。`CURSOR_UPDATE_IMMEDIATE` 可在未启用 MONITOR 时独立请求一次回报；首次坐标尚未就绪时保留请求，坐标到来后完成。文本 revision、会话与 InputConnection epoch 保护仍参与全部合并路径，迟到的旧坐标不会覆盖新文本。

这些原生协议断言不证明所有厂商键盘的外观相同。用户报告的厂商“安全键盘”尚不能由 API36/Gboard 直接等同复现；安全模式仍只应属于显式密码输入。普通键盘实际显示、候选位置与键盘切换的页面检查另记录在运行截图中。

本轮整屏检查已捕获正常应用页面及普通邮箱输入框聚焦状态，系统栏图标在浅色主题下为深色。该模拟器的 Gboard 进程随后发生两次 native `Bus error`，输入法服务没有成功绑定（`mCurMethod=null`、`mInputShown=false`）；日志保存为 `build/android-ime-events-diagnostic.txt`、`build/android-ime-performance-diagnostic.txt` 和 `build/android-ime-service-diagnostic.txt`。因此 `email-focused-no-keyboard.png` 仅证明自绘聚焦状态，不能作为软键盘成功弹出或避让验收。无响应系统弹窗、空文件和错误页面截图以 `-FAILED` 结尾并从验收索引排除。

```powershell
# 需要 Android SDK；模块编译和 APK 打包
.\gradlew.bat :android:assembleDebug :ui-android:assembleDebugAndroidTest `
  :ui-ios:compileJava :ios:compileJava --console=plain --max-workers=1

# 需要已连接 Android 设备或运行中的模拟器
.\gradlew.bat :ui-android:connectedDebugAndroidTest --console=plain --max-workers=1

# 桌面 OpenGL 检查安全区、密度、合成标记与浮层几何，不模拟系统 IME
.\gradlew.bat -I tools/mobile-input-qa.gradle -PdesktopOnly=true `
  :lwjgl3:mobileInputQa --console=plain --max-workers=1
```

移动端 GL 几何截图目录为 `build/visual-qa/mobile-input/<尺寸>/`。最终串行构建 `build/mobile-final-qa.log` 已通过：402 项跨模块单测、144 张触摸选区截图、108 张输入/选择器截图、40 张移动安全区/输入几何截图（390×844、320×640，各亮/暗主题）。每张截图的断言与文件名记录在 `interaction-report.txt`、`capture-manifest.tsv`。40 张移动截图已逐组检查，窄屏对话框长中文换行与整行输入框避让缺陷已修正并重新捕获。

同一构建还完成 `:android:assembleDebug`、`:ui-android:assembleDebugAndroidTest`、`:ui-ios:compileJava`、`:ios:compileJava`。可安装演示 APK 为 `android/build/outputs/apk/debug/android-debug.apk`。这些构建和桌面 GL 结果不等同于平台输入法运行时结果。

Windows 环境不能运行 iOS/UIKit。iOS 源码编译、macOS 链接及真机行为是不同验证层次，编译通过不能证明运行体验。Android instrumentation 能验证原生编辑协议，也不能替代多种厂商键盘、软键盘切换和真实手指操作验收。

目前安全区协议表达四边矩形遮挡。iPad 浮动键盘若没有遮住整个底边，桥接不会把其完整高度错误当作全宽底部 Insets；对浮动键盘与控件局部相交的主动矩形避让仍需后续扩展。iOS 运行时、iPad 分离/浮动键盘、第三方输入法与设备触觉体验尚未获得真机验证。
