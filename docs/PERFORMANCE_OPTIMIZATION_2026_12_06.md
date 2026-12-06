# 第一轮性能优化与缺陷修复（2026-12-06）

后续基于 JFR 分配栈完成的区域语言标识、连续搜索、Emoji 索引与编辑器/副窗口字体依赖优化，见 [第二轮实施与验收](PERFORMANCE_OPTIMIZATION_ROUND2_2026_12_06.md)。本页保留第一轮的范围与测量。

本轮实施 [项目审查](PROJECT_AUDIT_2026_12_06.md) 中已复现且可以回归验证的问题。保留现有未发布组件，不修改字体 raster size、gamma、hinting、过滤器或页面缩放策略。本轮没有升版、提交、推送或发布。

## 实施结果

### 增量字体与布局依赖

- `UiFonts` 保留 collection-wide `generation()`，新增仅缩放变化的 `typographyGeneration()` 和按文本字形依赖变化的 `textGeneration(text)`。短文本版本缓存上限为 512 项 / 32,768 UTF-16 单位，超过 1,024 单位的文本保守使用全局版本。
- 字形送达只移除涉及这些字符的 dynamic/mixed runs、draw geometry 和 caption revision。无关英文或已完成的中文缓存保留；不跨 `UiContext` 共享 packer，不淘汰仍被 `TextureRegion` 引用的纹理页。
- 新增带 `Layout owner` 的 width/advance 重载。标签、按钮、树、Tabs、Select、Breadcrumb、Markdown 等登记测量依赖；送达时把对应控件及祖先去重后各 `invalidate()` 一次。布局公共状态只观察 typography revision，避免无关字形引起 retained layout 重新测量。
- 原有无 owner 的测量 API 保留保守全树刷新，兼容自定义控件。带 owner 的 API 中传 `null` 表示纯绘制测量，不能用来计算需要自动重排的首选尺寸。图表、画布、表格省略与固定弹窗的纯绘制测量已迁移。
- 同一字符的多个 face 分批送达时，保留尚未完成的测量依赖。每个字符最多保留 128 个 owner，超过后清空引用并降级为全树刷新，避免预算暂停时积累无限页面引用。
- `generateGlyph` / `flush` 抛错时整批重新排队；上传成功前不宣布新 revision，重试已有 CPU glyph 时不重复栅格化。
- 换行、格式控制符、variation selector 和完整 emoji cluster 不再触发无意义的 CJK 源请求。真实首个中文字形的源初始化仍同步。
- 修复 bitmap CJK 页载入时合并 `BitmapFontData` 自动合成空格的问题：只合并索引中属于该页的字形，防止覆盖 Latin 空格指标。
- 明确自定义 provider 的约束：页面只能追加，旧字形指标、UV、页索引与纹理在字体生命周期内保持有效。重排旧图集或换源需要新的 `UiFonts` collection。

### 输入生命周期与异常恢复

- 单行/多行编辑器收到原生回调前及 `act()` 时校验整个祖先链可见性、Stage 归属、adapter 身份与活动会话。隐藏、移除、跨 Stage、替换 adapter 后，旧会话代次失效；重显不会恢复旧回调。
- `UiStage` 在帧前/后及键盘分发前清理不可用焦点。应用否决失焦时保留 libGDX 的可取消契约，但隐藏/脱离的目标不会再收到键盘事件；旧 IME 仍关闭。
- `UiControl` 在捕获阶段屏蔽隐藏或来自其他 Stage 的迟到交互。
- `UiTextArea` 的 ChangeListener / onChange 抛 `RuntimeException` 或 `Error` 时回滚文档、方向性选区和撤销记录，并更新视觉缓存、光标、滚动与组合下划线，异常继续抛出。去掉成功编辑后的第二次相同 visual-lines 重建。
- 编辑器文本几何改用文本 revision，无关字形不再使整段文档测量失效。
- 增加调用方持有 Batch 的 `UiStage(UiContext, Viewport, Batch)` 构造器，沿用 Stage 的 Batch 所有权契约；真实 Stage 生命周期行为现在可用无 GL JVM 夹具验证。

### 布局与 Emoji

- Flex / ResponsiveGrid 为嵌套 Layout 先分配宽度、validate 后代，再读取换行高度，解决第一次测量过矮、下一帧跳高的问题。
- 图集全部 4,025 个 key 都能被识别并保持完整簇边界；修复遗漏的 57 项，包括星号符号、快进符号和数字键帽。
- 裸数字、`#`、`*` 仍是普通文本，只有完整键帽序列进入 emoji 路径。VS15 不进入彩色识别，VS16 允许彩色；保留 flags、肤色、ZWJ 和 tag 序列。
- 现有普通 Emoji 仍使用 24 页共享图集，没有重新生成一套资源或改变纹理采样。

### 画廊与数据组件

- Demo 描述只建立一次，完整 card 和已创建 preview 在搜索、分类、单双列与 compact 导航切换时保留。
- 全目录构造不调用屏外 preview factory；布局完成后每次最多创建两个视口附近的未建预览。一万项 list/grid 元数据不会在未浏览时先构建。单项搜索立即创建该预览，保留原有程序化访问和 QA 行为。
- phone 跨界有不同的 factory 构造分支，允许重新构造；其他断点保留临时草稿。已经创建的屏外组件继续正常执行 Scene2D Action。
- rating 文案仅在值、星数、locale 或模板变化时格式化。CodeStrip 保留 grapheme 边界与当前省略结果，按宽度和文本 revision 重算，使用二分查找。
- Tree 重建标志用 `finally` 恢复；监听器异常后后续结构更新仍可执行。新增可嵌套 `beginUpdate()` / `endUpdate()` / `update(Runnable)`，批量提交与懒加载目录避免每个子项都全树重建。
- Tree 只缓存视口省略文案，自然宽度延迟测量；相关 glyph 或结构/缩放变化才重测，无关 glyph 不重扫千节点树。
- FilePicker 每次导航保存排序后的目录快照与搜索 key；输入搜索、修改扩展名过滤或隐藏文件策略只在内存重筛。`refresh()`、F5、导航和重新打开会读取新目录；失败后清空旧快照。
- DataTable 文字缓存按实际绘制的行窗口增长，解决宽表只有八个槽位时逐帧相互覆盖的问题；视口缩小时可收缩。内存随列数 × 可见行数变化，尚未实现横向虚拟化。

批量添加树节点示例：

```java
tree.update(() -> {
    for (Record record : records) root.add(new UiTreeView.Node(record.name));
});
// 目录可能被外部程序修改时，由应用显式刷新：
filePicker.refresh();
```

## 验收

六个 JVM 模块 **1,177 项测试全部通过**，无 failure、error 或 skip；比审查基线增加 51 项。

| 模块 | 测试数 |
| --- | ---: |
| ui | 1,125 |
| ui-editor | 14 |
| ui-freetype | 6 |
| ui-lwjgl3 | 7 |
| ui-markdown-commonmark | 6 |
| ui-svg-batik | 19 |

Javadoc、示例和 GL 夹具编译通过。额外执行：

- 原有扩展夹具在 900×800、390×844、320×640 各通过 318 个场景，共 **954 个**；包括明暗主题、字体缩放、真实 Stage 输入与布局缓存检查。
- `fontDependencyQa`：真实 FreeType 与核心 bitmap 两条路径通过。额外送达 2,043 个汉字后，CJK 图集从 1 页增长到 3 页，已缓存的英文/中文像素保持一致，移动及改色不重建旧几何，无 GL error。bitmap 实际加载 5 页，英文空格及像素保持原样。
- 两种字体路径分别以相同 BitmapFont 的原生未保留绘制作为 reference，与 retained draw 比较，文字区域逐字节相同且非空。该检查验证此次缓存优化没有改变字形像素，不等于高 DPI 或不同设备字体质量的验收。
- `galleryRetentionQa`：全目录构造创建 0 个 preview，首屏附近最终创建 4 个；搜索恢复 card/preview/草稿身份、迟到 IME、焦点否决、普通断点复用、phone 构造分支、屏外 Action 与跳转滚动均通过。稳定 120 帧 rating 不格式化，CodeStrip 的 120 次 draw 不重新省略。
- 性能夹具通过 24 组稳态采样及三个文本交互探针。24 张旧/新 framebuffer 中 20 张逐像素相同；其余四张合计 42 个差异像素，详情记录在 `build/optimization-pixels-*.tsv`，不宣称整套 UI 所有画面逐像素相同。文本控件、表格、Tabs、编辑器的全部对照帧相同。

## 本机观测

Windows / JDK 17，同一夹具、默认每次 8 glyph 的单次前后观测。构建缓存、OS 文件缓存、JIT 与负载存在影响；下表不能当作跨设备速度承诺。惰性预览有意减少了首屏之外的工作，后续首次浏览仍需创建相应内容。

| 指标 | 审查基线 | 本轮后 |
| --- | ---: | ---: |
| 无关中文送达后，英文几何重建 / 无关 widget 失效 | 1 / 1 | **0 / 0** |
| FilePicker 打开后连输两次，目录枚举累计次数 | 3 | **1** |
| Flex / Grid 嵌套换行首次 / 稳定高度 | 38 / 76 | **76 / 76** |
| 已打包但无法识别的 Emoji key | 57 | **0** |
| 900×800 画廊构造 | 481.915 ms | **141.500 ms** |
| 该画廊第一次 act/draw + GPU 同步 | 539.247 ms | **198.374 ms** |
| 首屏补字送达数 / 循环数 | 523 / 69 | **363 / 50** |
| 该过程最大 updateFonts | 99.581 ms | **4.225 ms** |
| 该过程累计未限帧工作 | 4,758.489 ms | **625.197 ms** |

该过程使用 UI scale 1.25、font scale 1.0、zh-CN；循环没有模拟 60Hz 等待。第一次 act/draw 仍接近 200ms，**启动阻塞尚未完全解决**。最大 update 的改善是本机样本，不是已经增加毫秒硬预算。首次 UiContext 与首次 CJK 源请求也受缓存/JIT 影响，不作为此次具体优化幅度的证明。

稳态夹具每组预热后采样 240 帧，帧时间包含 `glFinish`：

| 画廊场景 | 基线首次 build | 本轮首次 build | 基线分配 B/帧 | 本轮分配 B/帧 |
| --- | ---: | ---: | ---: | ---: |
| 1440×900，light | 356.162 | 157.956 | 20,143 | 10,095 |
| 390×844，light | 302.037 | 184.452 | 19,169 | 8,847 |

构建耗时单位为 ms。这里是进程已经运行其他场景后的画廊构建，不是完整进程冷启动。画廊分配约降低 50%–54%，仍有约 8.8–10.1KB/帧；4,000 行编辑器仍有约 7.4–9.8KB/帧，未声称消除。

本轮全部 24 组 p95 为 **0.395–3.854ms**。个别场景比基线更慢，例如 1440 light 画廊 p95 从 2.805 到 3.595ms；本轮没有证明稳态帧率全面提高。确定改善来自可计数的重复工作减少、缓存/布局行为与启动负载下降。

## 复现与证据

所有 Gradle 命令串行执行，不启动 Android 模拟器。沿用本机 JDK 17、D 盘 Gradle 缓存和临时目录；使用 `tools/performance-verification.gradle` 限制验收进程堆内存。实际 Gradle JVM 参数与审查相同：`-Xms64m -Xmx512m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1`。

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/font-dependency-qa.gradle :lwjgl3:fontDependencyQa `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/gallery-retention-qa.gradle :lwjgl3:galleryRetentionQa `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/full-ui-performance-qa.gradle :lwjgl3:fullUiPerformanceQa `
  -PdesktopOnly=true -PperformanceLabel=optimization-2026-12-06 `
  --offline --max-workers=1 --console=plain
```

本地输出（`build/` 可被 clean 移除）：

- `build/optimization-test-summary.json`、`build/optimization-final-validation.log`
- `build/optimization-gl-summary.json`：三个尺寸的 954 张最新截图全部存在，交互报告无 FAIL
- `build/optimization-gl-performance.log`
- `build/visual-qa/font-dependency/report.txt` 与字体对照 PNG
- `build/visual-qa/gallery-retention/report.txt` 与画廊 PNG
- `build/visual-qa/component-expansion/{900x800,390x844,320x640}/capture-manifest.tsv`
- `build/visual-qa/full-ui-performance/{audit-2026-12-06,optimization-2026-12-06}/{1440x900,390x844}/performance.tsv`
- `build/project-audit-before-optimization.tsv`、`build/project-audit-observations-2026-12-06.tsv`：审查用本地诊断探针前后观测，不是持久回归测试。

## 尚需继续优化

1. 字体源创建、Emoji 索引解析与首次纹理上传仍同步；数量预算不能限制单个源初始化/上传耗时。继续拆分资源准备阶段，并测量首个可绘帧与最长事件阻塞。
2. 全目录 card 标题/描述仍创建和测量；单个复杂预览首次进入仍有峰值。自然高度预览使用估算占位，首次创建时可能调整滚动高度；phone 跨界不承诺保留草稿。
3. 文件第一次枚举/排序仍同步；网络目录、慢盘需要异步 adapter 与结果版本取消设计。
4. CommandPalette/MultiSelect 的大数据连续搜索仍同步扫描；需要单独测输入延迟、分配和 GC 后选择增量/异步方案。
5. 继续用分配栈定位画廊和编辑器剩余稳态分配。树仍保存全部展开行，表格没有横向虚拟化。
6. Emoji 未知序列 fallback 的驻留预算、字体/图集内存诊断、高 DPI/跨屏字体档位与 Android/iOS 真机验证尚未完成。不能把桌面窄视口结果等同于手机性能。
7. libGDX 1.14 的 `Actor.notify()` 在应用 listener 抛错时，内部 delayed-removal 迭代状态可能未收尾。本轮保证控件编辑事务回滚和树重建恢复，没有重写上游事件分发。
