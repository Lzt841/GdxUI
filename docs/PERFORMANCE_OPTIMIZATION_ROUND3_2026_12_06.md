# 第三轮性能优化：文件读取、散点刻度与启动分阶段诊断

后续的宽表横向虚拟化、等价查询复用、Emoji 驻留与启动 CPU 对照见 [第四轮优化](PERFORMANCE_OPTIMIZATION_ROUND4_2026_12_07.md)。本页保留第三轮结束时的测量和限制。

接续 [第二轮分配优化](PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md)，本轮处理可隔离的文件 I/O 阻塞、散点图稳态字符串分配及字体初始化中的重复工作。没有更改字体大小、gamma、hinting、纹理过滤或抗锯齿参数。所有改动仍在工作区，版本保留 `1.1.0`；没有提交、推送或发布。

## 已落地的行为

### 文件选择器

新增 `UiFilePicker.readExecutor(ReadExecutor)` 与 `isLoading()`。显式配置执行器后，一次请求的 roots、父目录定位、目录枚举、大小写元数据、排序和面包屑父链全部在工作线程准备；popup 下一次 `act()` 在 UI 线程应用结果。工作线程通过 volatile 发布准备好的快照，不修改 Scene2D、字体或 GL 对象。

新请求、导航、刷新、关闭、隐藏、禁用、脱离 Stage 和更换执行器会使旧请求失效。尚未开始的过时任务不进入适配器；正在阻塞的底层调用返回后，也不能覆盖当前目录或关闭新 popup。这是逻辑取消，不承诺中断系统文件访问。

加载中显示本地化状态并禁用确认，搜索、扩展名、隐藏项及保存文件名仍可调整；返回时应用最新过滤条件。恢复已有选择的高亮只滚动到该行，不覆盖加载过程中输入的保存文件名草稿。

读取失败或执行器拒绝后保留原始 INITIAL / DIRECTORY / PARENT / ROOTS 意图，F5 / `refresh()` 按同一定位方式重试，避免错误枚举空路径。根位置读取本身失败会保持不可用和确认禁用；访问显式目录时，roots 仍是可选附加信息，其失败不阻止有效目录读取。位置搜索和收藏调整复用根快照。

默认自定义适配器继续在 UI 线程同步调用，保持既有线程契约与 GWT 核心兼容。**桌面展示应用已经主动启用异步**：应用共享两个工作线程、容量 8 的有界队列、拒绝策略和 30 秒空闲回收；退出先关闭 picker，再 `shutdownNow()`，不在渲染线程等待 I/O。共享 `core` 只接收执行接口，没有引入 `java.util.concurrent`。本轮未改 Android/iOS 宿主。接入与资源所有权见 [FILE_PICKER_ASYNC.md](FILE_PICKER_ASYNC.md)。

### 散点图横轴

`ChartView.drawScatter()` 原本每帧重新格式化最多 5 个横轴刻度，再省略和测宽。现在 `ChartAxisLabels` 独立保留这组字符串与宽度，按 X 范围端点、绘图区宽度、相关数值字符的 `textGeneration()` 和 locale 失效，避免横轴刷新干扰纵轴或分类轴缓存。绘制位置公式保持原样。

新增行为测试验证连续 1,000 帧不重测、数据值/可见系列/行替换后的范围更新、窄宽尺寸切换、度量上下文变更及与旧拟合公式逐项相等。缓存最多 5 个标签和 5 个宽度。

### 字体 starter 去重

非 CJK 的初始字符集合原来直接连接 `DEFAULT_CHARS` 和 UI 符号，共 277 个 UTF-16 字符，其中 36 个重复。现在保留第一次出现的顺序，得到 241 个唯一字符。原始字符覆盖完整保留，CJK starter 仍只有 `?`。

本地 libGDX `1.14.0` 实现的高度预扫描、按高度排序和字偶间距循环遍历原始字符数组；已有 glyph 缓存并不能跳过所有重复工作。去重减少了这些重复访问，不关闭 kerning，也不调整文字清晰度。图集打包顺序和 UV 可以变化，因此另以真实 GL 验证字形指标、字距与实际像素。

## 实际测量

### 稳态图表

与第二轮相同 Windows / JDK 17 / NVIDIA 桌面 GL 夹具，字体稳定并预热后每组采样 240 帧，包含 `glFinish`。以下为实际主 Java 线程分配，除以样本数后取整；不包含原生或 GPU 内存。

| 图表场景 | 第二轮 B/帧 | 本轮 B/帧 | 第二轮 p95 ms | 本轮 p95 ms |
| --- | ---: | ---: | ---: | ---: |
| 1440×900 light | 244 | 0 | 2.1968 | 2.8070 |
| 1440×900 dark | 240 | 4 | 1.4398 | 1.7141 |
| 390×844 light | 240 | 1 | 2.3801 | 1.6256 |
| 390×844 dark | 4,592 | 0 | 1.8641 | 2.9947 |

确定消除的是散点刻度的逐帧格式化与测量；390 dark 的旧分配还包含本次没有逐栈重新归因的成本，不能把全部 4,592B 都归因于刻度。0 表示本次平均取整后不足 1B。本机四组耗时有升有降，**没有观察到一致的帧时下降**，收益主要是减少重复工作和短命对象。24 组整体 p95 为 0.5059–2.9947ms，不代表移动端真机帧率。

### FreeType 创建对照

独立实际 GL 进程先验证旧/新字体，再对每个 face 交替 AB / BA 各 16 对创建，共 96 次正式样本。计时包含源读取、generator、字形、初始纹理上传提交、font 与 region binding；`glFinish`、清理、截图与验证在计时外。使用生产的 32px、packer 和全部采样参数。

| face | 旧中位 ms | 去重中位 ms | 旧 p95 ms | 去重 p95 ms | 旧分配 B/次 | 去重 B/次 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| regular | 13.2188 | 12.7060 | 14.5094 | 13.8310 | 217,960 | 214,592 |
| medium | 12.8562 | 13.0145 | 14.9920 | 14.6137 | 214,496 | 214,200 |
| mono | 9.5478 | 9.4713 | 10.5048 | 11.1309 | 208,872 | 209,984 |

整体变化较小且部分指标反向，不能把字符数减少 13% 说成启动快 13%，也不宣称全面减少内存。该修改消除的是确认存在的冗余工作。

三种字体的 face/line metrics、全部 starter glyph 的尺寸、offset、advance、fixedWidth，以及原字符和增量 Ω / Ж / Œ / Ž / Ā / π 的字距逐项一致。32px 原生 `BitmapFont.draw` 在 starter 与增量前后均得到逐字节相同的 framebuffer。增量生成后显式 flush，未以未上传的字形做对照。

另以独立标签 `round3-sampling` 验证三种 face、增量前后、9 / 11 / 13 / 16 / 24px、整数/小数坐标和 1.25 倍缩放，共 90 个场景。所有 `GlyphLayout` 几何和 advances 完全一致；79 个场景 framebuffer 字节相同，另外 11 个合计 519 个差异像素，最大通道差均为 **1 / 255**。保存 192 张旧/新 PNG，人工查看差异最多的小字号样本，没有新增明显字形形变。该补充运行仅用每 face 2 对创建，不替代上表 16 对正式计时。小字号像素比较记录实际差异，不以宽松容差隐藏不一致。

### 首次使用诊断

新增 `StartupPerformanceQaLauncher`，直接继承 `UiApplication`，使用真实 `final create()`。每个独立 JVM 测一个 empty / text / cjk / emoji / shadow / gallery 场景，输出生命周期、逐帧时间和 provider 按 face / operation 的调用汇总。保持默认每帧 8 glyph / 1 page，等待 24 个字体稳定帧结束。

优化前独立 CJK 场景的本机观测：

| 工作 | ms |
| --- | ---: |
| 首次 CJK face 创建，发生在 content build 内 | 86.0595 |
| 第一个 CJK `generateGlyph` | 248.9222 |
| 同场景后续 12 次 `generateGlyph` 合计 | 15.2914 |
| 首次 `updateFonts`，送达 8 字形 | 270.2282 |
| 首次渲染合计，包含 GPU 同步 | 274.1022 |

CJK 已经关闭 kerning，因此此尖峰不能归因于字偶间距循环。Java 调用链进入 FreeType 的 `loadChar / toBitmap / getPixmap` 及 pack；首次 autohint 初始化是待验证推测，缺少原生采样栈不能写成确定根因。单次 native 生成无法被 Java 时间预算抢占。`postRunnable`、预热或增加循环耗时检查不能自动消除这次成本。

这些是嵌套 inclusive wall time，**不能相加**。窗口隐藏，首次帧指 GL 完成，不是窗口合成器首次可见或黑屏时长。独立 JVM 仍可能使用系统文件和驱动热缓存；测量包括首次类加载与计时装饰器开销。PNG 编码在采样外。不同场景的启动顺序、系统状态有差异，不能互相相减推算单一资源的净成本。

后测也保留完整记录：Gallery 首次帧为 250.2729ms（前测 243.0240ms），Emoji 首次帧为 353.5510ms（前测 435.3519ms）。后测 CJK 首次生成降为 0.5321ms，源创建 5.8336ms，但本轮没有改 CJK 源、参数或生成路径，这个巨大差异**不能归因于 Latin 去重，也不能当作 CJK 卡顿已经修复**。两次进程的调度、文件/驱动/原生初始化状态未隔离，后续需多次受控采样并区分线程 CPU 时间与 wall time。

## 验收与可复现产物

六个 JVM 模块共 **1,212 项**测试通过，failure / error / skip 均为 0，比第二轮增加 24 项：18 项异步读取、故障与重试回归，4 项散点轴缓存回归，2 项 starter 集合回归。

| 模块 | 测试数 |
| --- | ---: |
| ui | 1,157 |
| ui-editor | 14 |
| ui-freetype | 8 |
| ui-lwjgl3 | 8 |
| ui-markdown-commonmark | 6 |
| ui-svg-batik | 19 |

ui / ui-freetype Javadoc 与桌面示例、全部新增 QA 编译通过。字体真实 GL 依赖/图集增长、画廊保留、三个文本交互探针、24 组完整性能场景、前后各 6 个独立启动场景均通过。扩展夹具在 900×800、390×844、320×640 各通过 318 个场景，共 **954** 张截图，manifest 图片无缺失、交互报告无 FAIL。

异步 GL 夹具在相同三种尺寸分别阻塞父目录和列目录，渲染线程每阶段至少继续 12 次 act/draw，验证：

- 加载期可编辑、确认被禁用，工作线程不更新 Actor；UI act 提交结果。
- 最新过滤条件和保存草稿保留。
- 旧目录仍被阻塞时，另一工作线程完成新会话。
- 关闭会话的迟到结果不污染新 popup。
- 没有在渲染线程调用文件适配器，全部状态帧无 GL 错误。

与第二轮 24 张完整场景 framebuffer 比较，13 张完全一致，另外 11 张合计 210 个差异像素；最大通道差为 2 / 255，仅 2 个像素超过 1 / 255。不能将这组完整页面截图表述为完全相同。字体旧/新原生绘制的独立严格对照与完整页面比较是不同夹具。

主要持久工具：

- `tools/startup-performance-qa.gradle` / `tools/java/StartupPerformanceQaLauncher.java`
- `tools/freetype-starter-performance.gradle` / `tools/java/FreeTypeStarterPerformanceProbe.java`
- `tools/file-picker-async-qa.gradle` / `tools/java/FilePickerAsyncQaLauncher.java`
- `tools/java/PerformanceFrameCompare.java` 另报告通道差大小。

本地产物在可被 clean 删除的 `build/`：

- `round3-test-summary.json`、`round3-gl.log`、`round3-final-verification.log`
- `round3-gl-summary.json`、`round3-startup-summary.tsv`、`round3-font-sampling-summary.json`
- `round3-pixels-1440.tsv`、`round3-pixels-390.tsv`
- `visual-qa/full-ui-performance/round3-2026-12-06/{1440x900,390x844}/`
- `visual-qa/freetype-starter-performance/round3/`
- `visual-qa/freetype-starter-performance/round3-sampling/sampling.tsv` 与 192 张对照 PNG
- `visual-qa/startup-performance/{round3-before,round3-after}/`
- `visual-qa/file-picker-async/round3/{900x800,390x844,320x640}/`
- `visual-qa/font-dependency/report.txt`、`visual-qa/gallery-retention/report.txt`
- `visual-qa/component-expansion/{900x800,390x844,320x640}/`

沿用 D 盘 Gradle 缓存和临时目录，Gradle 串行、JDK 17、`--max-workers=1`。示例命令须使用 [第二轮报告](PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md) 所列内存与 JVM 环境。

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/startup-performance-qa.gradle `
  :lwjgl3:startupPerformanceQaGallery :lwjgl3:startupPerformanceQaCjk `
  -PstartupLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/freetype-starter-performance.gradle :lwjgl3:freeTypeStarterPerformanceProbe `
  -PstarterLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/file-picker-async-qa.gradle :lwjgl3:filePickerAsyncQa `
  -PfilePickerAsyncQaLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

## 仍然存在的限制

首次 CJK native 生成、字体源创建、Emoji 首页上传与部分首次布局仍可能阻塞；启动诊断不等于消除黑屏。上游编辑器行号的稳态分配仍未修改。文件适配器的不可中断 I/O、线程池全部占用、收藏 Preferences 持久化仍各有边界。表格横向虚拟化、未知 Emoji 驻留预算和首个大查询同步扫描继续保留为后续工作。Android/iOS 真机、高 DPI/跨屏字体及远程发布消费验证不在本轮验收内。
