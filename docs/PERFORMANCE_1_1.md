# 1.1 性能复核（2026-12-05）

本次针对共享核心的桌面和移动端热路径实施优化，沿用既有字体栅格化、纹理过滤、抗锯齿和基线参数。这里的耗时来自 Windows / GTX 1050 Ti 上的特定场景，不是 Android 真机或任意应用的帧率承诺。

## 主要修改

| 路径 | 实现与失效边界 |
| --- | --- |
| 重复文字 | 复用 `BitmapFontCache` 字形几何；保存不可变本地顶点，以绝对坐标定位，避免长距离反复平移积累误差；混合彩色表情保留分段和 advance |
| 缓存预算 | 每类字体文字缓存独立 LRU，最多 512 条、32768 UTF-16 字符；大于 512 字符的几何不常驻；热项不因满额整体清空 |
| 字体增量生成 | 失败请求也计入每帧字形预算；CJK 页号使用整数映射；生成列表使用原生整数数组；移除预烘焙字体重复注册 |
| 编辑模型 | 当前文档保留 grapheme 边界索引，光标和词选择二分查询；内容相同的 IME 快照复用原索引 |
| 非折行文本域 | 仅重新测量变更行；复用公共前后缀行宽和字形边界，并重映射后缀文档偏移；折行与字体变化仍正常重排 |
| 表格与标签页 | 表格裁剪文字保留至多 128 行、约 2048 单元格；排序检查实际行身份；标签页保留宽度和前缀位置 |
| 时间轴 | 保留事件位置，二分定位视口事件及上一条连接线；单个超长描述也按行裁剪；支持旋转、缩放与嵌套滚动 |
| 图表与图画布 | 缓存坐标轴标签，数据、语言、字体、尺寸和显式 invalidate 正常失效；节点及曲线保守裁剪，保留可能进入视口的标签和折叠标记 |
| 空闲刷新 | 不变的 disabled 状态提前返回；常驻滚动条不再持续请求帧，淡出动画仍完整执行 |
| 常用控件 | 选择器保留最宽选项的测量结果；按钮与选择器闭合标题保留省略结果；日期和颜色标题、日历 42 个日期单元格按状态缓存 |

`ChartView.getAxisLabelLayoutCount()`、`UiTextArea.getTextLineMeasurementCount()` 以及 `UiFonts` 的几何、混合文本和动态布局计数器用于检测稳定帧重复准备。它们是累计工作次数，不代表 GPU 耗时。

## 可复现的前后对照

基线保留本轮性能修改前的源文件、编译结果和依赖 JAR 的实体副本。只复制 class 目录但继续引用后续构建会覆盖的项目 JAR，不能作为可靠基线。最终比较使用 `before-final` / `after-final`；此前诊断运行不混入最终统计。基线同时保留先前未发布的业务组件扩展，因此比较针对性能修改。

桌面交互模型单次执行结果：

| 工作负载 | 修改前 | 修改后 |
| --- | --- | --- |
| 单行模型选择 4096 字符长词 | 548.65 ms / 269156776 B | 6.78 ms / 66600 B |
| 多行模型选择同长度长词 | 542.98 ms / 269156560 B | 2.13 ms / 65744 B |
| 26000 字符中移动光标 1000 次 | 547.08 ms / 416088048 B | 7.61 ms / 416136 B |

1440×900 稳态桌面场景，各自预热、等待字形队列稳定后采集 240 帧：

| 指标 | 修改前 | 修改后 |
| --- | --- | --- |
| 明色表格每帧线程分配 | 770611 B | 0 B |
| 明色表格 draw CPU 中位数 | 7.98 ms | 0.68 ms |
| 明色标签页 act CPU 中位数 | 0.619 ms | 0.008 ms |
| 明色图表每帧线程分配 | 3772 B | 240 B |
| 暗色输入控件每帧线程分配 | 18432 B | 0 B |

图表的亚毫秒耗时受主机噪声影响，不能宣称所有场景都同比加速。上游代码编辑器仍有约 11–15 KB/帧分配。画廊会恢复本机首选项：此次对照的后续场景为 1.25 UI scale / 1.0 font scale / 简中 / reduced motion；前后两组相同，不能把明暗场景之间的计数差当成主题成本差异。

时间轴千条事件提交顶点从 1817484 降至 23874–24264，draw calls 从 3006 降至 36；单条 2400 行描述从 519540 降至 16308–17736 顶点、94 降至 10 次绘制调用。18 个时间轴和 18 个节点图裁剪开关完整帧比较逐像素一致。常驻滚动条 Stage 空闲 120 帧新增渲染请求为零。

整页前后对照：12 张手机尺寸桌面 GL 图均逐像素一致；12 张桌面图中 10 张一致，暗色图表差 1 像素，暗色画廊差 186 像素。三次运行分析表明，图表 1 像素及画廊 32 像素属于基线自身重跑的边缘差异，其余 154 像素位于 placeholder 字缘，是缓存本地顶点加绝对坐标与直接绝对坐标构建的浮点运算顺序差异。没有整像素位置移动；没有为通过检查放宽比较或修改字体采样参数。

## 运行方法

JDK 17，Gradle 串行运行。`performance-verification.gradle` 只给验证进程限制内存与并发，不修改应用 JVM 默认值。

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  :ui:test :ui-editor:test :ui-freetype:test :ui-lwjgl3:test `
  :ui-markdown-commonmark:test :ui-svg-batik:test `
  -PdesktopOnly=true --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/full-ui-performance-qa.gradle `
  -I tools/chart-graph-performance-qa.gradle `
  -I tools/widget-hot-path-performance-qa.gradle `
  -I tools/hot-path-performance-qa.gradle `
  :lwjgl3:fullUiPerformanceQa :lwjgl3:chartGraphPerformanceQa `
  :lwjgl3:widgetHotPathPerformanceQa :lwjgl3:hotPathPerformanceQa `
  -PdesktopOnly=true -PperformanceLabel=verification --max-workers=1 --console=plain
```

证据输出在 `build/visual-qa/` 对应任务目录和 `performance.tsv`、`interaction-report.txt`、`performance-report.txt`；构建目录不提交。`fullUiPerformanceQa` 分开记录 act/draw CPU、GPU 同步帧耗时、线程分配和 GL 计数。启动、PNG 写盘和诊断用 `glFinish` 不能算作 UI 独占成本。

`tools/qa/.../UiHotPathPerformanceScene.java` 在 LWJGL 和 Android EGL 共用：每字体 200 段文字、坐标轴、2000 行表格，覆盖明暗主题和 100%/130% 字体，32 张真实 FBO 图。稳态 120 帧要求文字准备、坐标轴布局和微小滚动重排次数不增长。Android 用 `AndroidUiPerformanceTest` 运行；模拟器的 GPU/CPU 时间不能替代实体移动设备测量。

## 仍需区分的问题

- 极长文档首次索引和折行布局仍需要遍历相关文本；本次消除的是稳态和局部编辑的重复工作。
- 第一次加载字体源、首批字形和首次纹理上传仍有冷启动成本；每帧预算可以调节，但过小会增加内容完整显示等待时间。
- 增量字体共享 atlas 需要明确每个字体集合的会话所有权。简单跨 `UiContext` 共用 packer 会破坏多窗口和 dispose 生命周期，因此未加入这种不安全共享。
- 核心缓存有预算，但应用持续创建自身数据和上游编辑器分配仍可能造成 GC；应使用具体业务场景再次采样。
- iOS 的 Java 编译与发布不等于原生 iOS 运行；GWT 和浏览器 IME 是独立验证项目。

## 1.1 发布前复跑

新增业务与布局组件整合后，六个桌面 JVM 模块共 615 项测试通过，失败、错误、跳过均为零；其中 `:ui` 为 563 项。三个尺寸（900×800、390×844、320×640）各 70 个实际 Stage / GL 场景通过，共 210 张本轮组件截图；包含层级预览/确认/取消、实际点击穿梭列表、2000 项裁剪、放大字体和布局稳态计数。`hotPathPerformanceQa` 的完整明暗/字体矩阵及 32 张 FBO 截图另行通过。

真实输入复核发现并修复了穿梭框 capture listener 必须取得 touch focus 才会收到 Stage touchUp 的问题，以及跨窄屏断点未向父布局传播首选高度变化的问题。JUnit 和实际 Stage 场景共同覆盖这两条路径。

九个库的完整构建及本地 Maven 发布通过；45 个主产物、源码、Javadoc、POM 和 Gradle 元数据文件完成坐标与归档检查。独立消费项目使用本地发布仓库完成桌面、Android 和 iOS Java API 编译，并解析全部九个模块。最新 Android 示例与 instrumentation APK 组装、iOS Java 适配层编译通过。已打包桌面示例在源码资源目录之外，以发行 JAR 提供全部运行依赖及资源，额外通过 320×640 的 70 个组件/布局 Stage 场景；这项验证不等于远程仓库消费或移动设备运行验证。

Android 本机模拟器实际通过原有的离屏裁剪/滚动无重排和低帧率长按两项测试，六个裁剪开关完整帧像素一致，绘制调用仍为 393 → 40。新增文字/图表/大表格场景的首次单独运行超时；重启模拟器后得到 15 张实际 FBO 图，但测试进程仍未完整结束，因此**不把新增 Android 共享场景报告为通过**。本机测试期间出现严重内存压力；该现象不能代替对测试进程中断原因的完整分析。已有部分截图也不能代替整项通过记录。

额外探查的 GWT Java precompile 未通过：上游编辑器 sources/binary classpath 和 GWT Pixmap/Buffer 与原生 API 的兼容性仍需独立处理。本次没有发布浏览器可运行性承诺，也没有为完成发布而更改共享绘制代码来绕过这些错误。
