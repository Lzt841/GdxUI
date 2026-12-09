# UI 性能检查与 Android 验证（2026-12-05）

普通体与 CJK 后备字体共享纹理后的绘制调用、图集占用，以及独立的代码编辑器行号分配实验，见[第十三轮性能报告](PERFORMANCE_OPTIMIZATION_ROUND13_2026_12_09.md)。

长文档局部编辑、输入框空闲重绘与 v1.4.1 发布 JAR 的整页对照见[第十二轮性能报告](PERFORMANCE_OPTIMIZATION_ROUND12_2026_12_09.md)。

后续 1.1 轮的实际前后测量、文字几何与编辑索引优化、完整帧像素差异及复现方法见 [PERFORMANCE_1_1.md](PERFORMANCE_1_1.md)。本文件保留首版检查，数字不代表后续版本的最新测试总数。

本轮从共享渲染、字体、布局、原生输入和复杂组件查起。以下计数来自同一可重复场景；桌面 CPU 时间不能代表 Android 真机帧率。

## 已修正的重复工作

| 路径 | 原有开销 | 本轮实现 |
| --- | --- | --- |
| 滚动容器 | 偏移变化使内容重新测量；只有 scissor，屏幕外卡片仍执行绘制 | 偏移只更新位置；结构布局树使用临时可见区域，结束后恢复原 culling area；24 单位 overscan，嵌套滚动分别裁剪 |
| 圆角与边框 | 每次绘制重复生成轮廓和三角形 | 精确尺寸键的有界几何缓存；颜色、透明度和位置变化复用；两个内部三角形合为一个四边形，保留原细分与覆盖边缘 |
| 线条、图标、阴影 | 不同小纹理导致批次反复切换；逐像素 JNI 生成遮罩 | 与白色几何共享受管理的纹理页；批量写像素；保留边界外扩和线性采样 |
| 字体与文本 | 每字符反复原生 hasGlyph；静态文字反复拆 run 和测量；队列首位删除 | 覆盖范围、短文本、run 和宽度缓存；FIFO 队列；空闲更新快速返回。generation 变化后重新测量 |
| 文本域 | 反复扫描全文查光标行、求横向范围、构造行文本和行号 | 缓存行索引、文本与宽度，逻辑行和视觉行二分定位 |
| 节点图、工作流、思维导图 | 静态图每帧搜索连线标签避碰，文字反复截断 | 缓存避碰及文字结果，公开模型字段、缩放、视口、字形变化正确失效 |
| 图表 | act 后 draw 在同一时间戳再次插值全部样本；删除检查逐系列搜索 | 相同时间戳只检查模型变化；按同步序号识别退出系列 |
| Android 输入 | 每帧构造快照；拖选排队大量主线程消息；选区变化复制整个 Editable | 稳定状态复用；主线程单槽合并到最新坐标；文本变化时才生成字符串；光标报告去重 |
| Android SVG | 每路径三次 draw；每帧上传覆盖矩形；缩放重建 Mesh | 盖色同时清理 stencil，每路径两次 draw；cover 只上传一次；曲线精化按容量复用 Mesh，渐变批量 RGBA 写入 |
| Stage / Insets | 空闲帧重复创建 Insets、矩形、向量 | 先比较 Insets；内部矩形、坐标向量和滚动余量复用 |
| 低帧率触摸长按 | Markdown / 画布累加被应用截断的动画时间，掉帧时长按显著变慢 | 单调真实耗时与模拟 Stage 时间取最大值，移动越界、双指及取消清空；保持原有阈值和确定性测试 |

圆角 CPU 几何缓存默认上限 **1 MiB / 192 个形状**。字体各项短文本缓存每字体最多 **256 条 / 32,768 个 UTF-16 单位**，超过 **1,024 单位**的单条文本不保留。动画尺寸不会无限存储，旧项按预算淘汰。

增量字体仍按实际文本请求，未增加预设中文字集。绘制裁剪不停止业务 Actor.act、输入法会话或应用 Action。对有意在 actor 边界外绘制的特殊内容，可调用 `UiScrollPane.setCullingEnabled(false)`。

## 公共 GL 场景

`tools/qa/com/lzt841/gdxui/qa/UiPerformanceScene.java` 在桌面和 Android 使用同一场景：48 张卡片，含中文、输入框、开关、滑块、按钮、图标和进度条。对比的是同一构建开启和关闭离屏裁剪，不是所有改动前后的综合计时。

计数场景用 `setReducedMotion(true)` 将控件固定到稳定状态，保证两个裁剪开关之间可逐像素比较。应用默认动效设置未改；图表动画、手势和滚动分别通过对应回归检查。

桌面 GL 与 Android API 36 模拟器真实 EGL 均得到以下计数：

| 单帧计数 | 关闭离屏裁剪 | 开启离屏裁剪 |
| --- | ---: | ---: |
| 执行绘制的卡片 | 48 | 4 |
| GL draw calls | 393 | 40 |
| 纹理绑定 | 393 | 40 |
| 提交顶点 | 321,756 | 27,042 |

亮暗主题 × 顶部、中部、底部共 **6 组完整帧像素逐字节相同**。90 个滚动帧的容器重排和圆角重建均为 **0**。缓存占用 **51,840 字节**。CPU 采样只作为诊断，不设易受主机负载影响的毫秒阈值。

两个平台都通过上述 6 组完整帧像素比较与 90 帧滚动断言。桌面报告和完整截图：`build/visual-qa/ui-performance/`；Android 报告和完整截图：`build/visual-qa/android-ui-performance/`。Android 图片来自应用实际 EGL framebuffer，未合成系统栏或软键盘。CPU 采样受模拟器和宿主负载影响，不能作为物理设备 FPS。

## 复杂组件与交互回归

complexComponentPerformanceQa 覆盖浅色、深色各自的静态、直接编辑模型、平移缩放并放大字体，共 6 个状态。每个状态 **120 帧**，节点图/工作流避碰、工作流/思维导图文字与编辑器标题五项计数不再增长。直接修改公开模型字段的当帧必须刷新对应结果。报告：`build/visual-qa/complex-component-performance/performance-report.txt`。

本轮已通过：核心 UI **404**、编辑器 **14**、CommonMark **6**、FreeType **6**、SVG Batik **19** 项，共 **449** 项单元测试，失败、错误和跳过均为 0；其中最后新增 9 项低帧率长按测试。编辑器触摸 **64** 张、新布局和基础组件 **78** 张、输入框/文本域及嵌套滚动 **192** 张真实 GL 捕获。长按修复后又重新通过 Markdown 选择 **112** 张与画布/编辑器生命周期 **40** 张，共 **486** 张交互捕获。字体热路径测试检查 1,000 次重复查询，新增覆盖查询和 GlyphLayout 均为 0。结果以各自构建日志为准。

新的 `UiTouchLatencyScene` 共用夹具刻意在按下后等待 **650ms**，期间不调用 act，然后只推进 **1/60 秒**的动画时间。浅色、深色均检查 Markdown 整词选择、双手柄、释放后工具栏，Canvas 长按只触发一次，以及取消后不迟发。桌面 GL 已通过，4 张截图与报告位于 `build/visual-qa/ui-touch-latency/`。逐张检查 Android 版本时又发现 Canvas 以整屏尺寸计算 scissor，导致小于 surface 的 Stage/FBO 下方节点被错误裁掉；已改为使用所属 Stage 的 viewport，并在夹具增加两个节点中心的颜色像素断言。最新桌面构建及 Android 应用/测试 APK 日志为 `build/ui-performance-viewport-final.log`。

首次完整 Markdown 复跑遇到 Windows 剪贴板观察者占用；夹具将 sentinel 写入移到 setup，隔开 setup 写入与真实 Copy 操作后，保留真实 OS 剪贴板断言并全部通过。对应日志：`build/ui-performance-latency-regression-initial.log`、`build/ui-performance-latency-clipboard-contention.log` 和最终 `build/ui-performance-latency-regression.log`。

Markdown / 桌面 SVG 的已有性能夹具也重新通过：140 个滚动帧全量文档重排为 0，静态路径不重建；仅位移的动态路径按需更新，paint-only 动画几何上传为 0，Mesh 对象身份稳定。报告在 `build/visual-qa/renderer-performance/performance-report.txt`。文档初次全量布局仍有开销，本轮未把该结果表述为首次加载无卡顿。

## Android 实际执行结果

本轮在 API 36 模拟器串行安装当前构建并运行 **26 项 instrumentation 测试，全部通过**：

| 测试 | 数量 | 验证范围 | 日志 |
| --- | ---: | --- | --- |
| 公共 UI 性能 | 1 | 真实 EGL 绘制计数、亮暗主题像素比较、滚动不重排及不重建圆角 | `build/android-ui-performance-instrumentation.log` |
| 原生输入及窗口 | 17 | 1,000 次光标更新合并到单个待处理消息、只改选区不复制文本、一次性 IMMEDIATE 光标回报、新旧输入连接、组合输入、密码与系统栏恢复 | `build/android-input-performance-instrumentation.log` |
| SVG 真实 EGL | 1 | 镂空、裁剪、渐变、路径重叠、30 帧上传计数、缩放往返 Mesh 复用及外部 GL 状态恢复 | `build/android-svg-gl-performance-instrumentation.log` |
| SVG 路径录制 | 7 | 曲线、弧线、填充规则、变换及不同 viewBox 尺寸 | `build/android-svg-recording-performance-instrumentation.log` |

`:android:assembleDebug`、应用及库的 Android 测试 APK 打包、iOS Java 源码编译已完成。初次构建日志：`build/ui-performance-android-build.log`；补充长按修复后的应用/测试 APK 与 iOS Java 编译日志：`build/ui-performance-latency-android-build.log`。449 项 JVM 单测结果见各模块 `build/test-results/test/TEST-*.xml`，构建日志为 `build/ui-performance-latency-regression-initial.log`（该次单测和公共 GL 通过，随后 Markdown 夹具因系统剪贴板争用中断）。可安装演示：`android/build/outputs/apk/debug/android-debug.apk`。

Android SVG 后端目前支持静态矢量子集；本轮减少提交和上传没有扩展为完整 SVG/SMIL 动画支持，具体范围见 `ui-svg-android/README.md`。Android 输入协议测试也不等于所有厂商键盘与真机触摸体验验收。

所有可复核图片由 `tools/visual_gallery.py` 收录到 `build/visual-qa/index.html`。失败截图以 `-FAILED` 结尾保留诊断，并排除在验收索引外。整屏捕获期间该模拟器出现过 System UI 无响应；这类截图不作为 UI 通过的证据，也不能据此断定本应用 ANR。

## 复现

```powershell
.\gradlew.bat --offline -PdesktopOnly=true `
  -I tools/ui-performance-qa.gradle `
  -I tools/complex-component-performance-qa.gradle `
  :ui:test :ui-editor:test :ui-freetype:test `
  :lwjgl3:uiPerformanceQa :lwjgl3:complexComponentPerformanceQa `
  --max-workers=1 --console=plain

.\gradlew.bat --offline :android:assembleDebug :android:assembleDebugAndroidTest `
  :ui-android:assembleDebugAndroidTest :ui-svg-android:assembleDebugAndroidTest `
  --max-workers=1 --console=plain

adb shell am instrument -w `
  -e class com.lzt841.ui.android.AndroidUiPerformanceTest `
  com.lzt841.ui.test/android.test.InstrumentationTestRunner

adb shell am instrument -w `
  com.lzt841.gdxui.android.test/android.test.InstrumentationTestRunner

adb shell am instrument -w `
  -e class com.lzt841.ui.android.AndroidSvgGlTest `
  com.lzt841.ui.test/android.test.InstrumentationTestRunner

adb shell am instrument -w `
  com.lzt841.gdxui.svg.android.test/android.test.InstrumentationTestRunner
```

Android 夹具输出到应用 external files 下的 ui-performance/，以 GdxUiPerformance tag 记录报告。它验证真实 EGL 计数、可见像素、缓存和重排次数；模拟器耗时不能用作真机 FPS。长文档首次换行、大规模动态数据及不同 GPU/输入法组合仍需要物理设备上的帧时间与内存采样。
