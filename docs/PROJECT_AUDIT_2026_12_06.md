# 项目问题与优化复核（2026-12-06）

后续已完成第一轮修复与复测，详见 [性能优化实施与验收](PERFORMANCE_OPTIMIZATION_2026_12_06.md)。本页保留实施前的审查结论和原始观测，以下“本次”指该次只读审查，不代表所有问题仍未修复。

## 2026-12-07 状态复核

本报告主体是 2026-12-06 的历史快照，不能直接当作当前待办清单。针对其中反复被引用的缺陷，本次对照 v1.2.0 源码、回归和探针结果后，状态如下：

| 历史审计项 | 当前状态 | 依据与剩余边界 |
| --- | --- | --- |
| 普通祖先隐藏后旧 IME 更新仍生效 | 已修复 | `UiStageInputLifecycleTest` 覆盖隐藏 Group/Table、同帧 Action 和旧输入会话。 |
| TextArea 变更监听器异常后不回滚 | 已修复 | `UiTextAreaChangeTransactionTest` 覆盖监听器、onChange 和 native composition 回滚。 |
| TreeView 更新回调异常后无法继续重建 | 已修复 | `UiTreeViewUpdateTest` 覆盖异常后的增删恢复。 |
| Flex/ResponsiveGrid 嵌套换行首次高度偏小 | 当前无法复现，旧记录相互矛盾 | 当前 `UiNestedWrappingLayoutTest` 覆盖两层 Table 包裹的换行标签及后续宽度变化；探针记录首次与最终高度均为 76。旧表格中的 38→76 不应视作当前缺陷证据。 |
| 57 个已有 Emoji key 无法识别 | 已修复 | 当前测试遍历全部 4,025 个索引 key，并覆盖 keycap、VS15/VS16、旗帜、肤色、ZWJ 和 tag。真实 GL 驻留 QA 确认 24 页共用图集。 |
| 文件选择器每次搜索都重新枚举目录 | 已修复于当前同步模式 | 搜索复用当前目录快照；慢盘/网络目录的首次读取仍需要宿主选择 `readExecutor(...)`，核心库不会替宿主线程化不安全的文件适配器。 |
| 宽表缓存只有 8 个行槽而逐帧失效 | 已修复 | 行缓存按可见行窗口增长并可收缩；宽表另只裁剪和准备可见列。 |
| Emoji/字体初始化及首屏工作造成阻塞 | 仍是开放性能问题 | 当前 Emoji 首次绘制仍会同步读取索引、解码 PNG 并上传纹理；首个字体源创建也在初始化调用线程执行。详见 [第六轮优化与剩余问题](PERFORMANCE_OPTIMIZATION_ROUND6_2026_12_07.md)。 |
| 首次大查询、扩大查询的长尾 | 仍是开放性能问题 | 结果筛选和索引重建仍同步执行；已观测到部分 100k 查询耗时和 p95 退化，需保留设备相关测量。 |
| Android/iOS 真机、高 DPI/跨屏覆盖 | 验证缺口 | 本机当前没有可用 `adb` 命令或连接设备。桌面窄窗口、AAR 编译不代表真机运行验收。 |

以下历史章节记录当时观察与路径；已修复项应以本节状态、当前实现和回归结果为准。性能边界及尚未关闭的问题仍保留，不因旧缺陷修复而推断整体启动或搜索问题已消失。

本次审查针对当前工作区源码，包括六批未发布的 30 项组件与布局扩展。执行了并行只读代码审查、现有桌面性能夹具和一组实际 GL 诊断探针；没有修改运行库、字体参数或发布版本。以下将可复现缺陷、已确认的重复工作、需要测量的优化热点和验证缺口分别说明。

当前最需要投入的是启动及状态变化期间的阻塞、隐藏输入会话、嵌套布局测量与异常恢复。所测桌面稳态场景没有重现普遍的高帧耗时，但不能据此推断首屏、连续搜索、手机真机或全部应用组合均无问题。

## 验证基线与测量边界

- 六个 JVM 模块共 **1,126 项测试通过**，无失败、错误或跳过。
- 扩展夹具在 900×800、390×844、320×640 各通过 318 个 GL 场景，共 **954 个**；最新 manifest 对应图片全部存在，交互报告没有 FAIL。
- 本次额外执行 `fullUiPerformanceQa`，覆盖两种窗口尺寸、明暗主题、六种负载，共 **24 组稳态采样**，并通过三个文本交互探针。每组预热后采集 240 帧，包含 GPU 同步帧耗时、线程分配和 GL 计数。
- 另执行实际 GL 诊断，记录隐藏 IME、异常恢复、首次嵌套测量、字体失效、资源识别及默认预算的补字过程。诊断程序正常退出代表观测完成，**不代表其中记录的缺陷通过了验收**。

| 本次桌面观测 | 结果 | 解释 |
| --- | ---: | --- |
| 24 组稳态帧 p95 | 0.285–7.219 ms | 特定 Windows 主机的样本，已等待字形队列稳定 |
| 画廊首次场景构建，1440 / 390 宽 | 356.162 / 302.037 ms | 测量控件构建，进程先前已执行其他场景；不是进程完整冷启动 |
| 画廊稳态线程分配 | 19,168–20,143 B/帧 | 尚未用分配栈逐项归因 |
| 4,000 行编辑器稳态线程分配 | 7,398–9,792 B/帧 | 包含适配层与上游编辑器，应进一步定位来源 |
| 新诊断进程第一次 `UiContext` 构造 | 666.019 ms | 包含字体、渲染器资源与 JVM 首次执行成本；不含窗口后端初始化 |
| 第一次中文字形请求 | 72.663 ms | 同步 fallback 源初始化也在调用栈内 |
| 900×800 画廊独立诊断构建 | 481.915 ms | UI scale 1.25、font scale 1.0、zh-CN、reduced motion |
| 该画廊首次 act/draw 与 GPU 同步 | 539.247 ms | 包含首次布局及按需资源准备，不等同于已经显示黑屏的持续时间 |
| 默认每帧 8 字形的补全过程 | 69 次循环、送达 523 字形，峰值待补 515 | 达到空队列且字体版本连续稳定；未模拟 60 Hz 等待 |
| 同过程最长 `updateFonts` | 99.581 ms | 数量预算未约束毫秒耗时 |
| 同过程累计未限帧工作时间 | 4,758.489 ms | 含 act/draw、GL 同步和补字；不是移动设备数据 |

这些是一次诊断运行的观测，不是跨机器性能保证，也没有与旧版本做同环境的冷启动前后对照。不能将两份夹具的构建耗时直接当作版本回退幅度。

原始记录：

- `build/component-expansion-sixth-final.log`
- `build/component-expansion-sixth-tests.json`
- `build/component-expansion-sixth-gl-results.json`
- `build/project-audit-performance-2026-12-06.log`
- `build/visual-qa/full-ui-performance/audit-2026-12-06/{1440x900,390x844}/performance.tsv`
- `build/project-audit-observations-2026-12-06.tsv`
- `build/ProjectAuditProbe.java`、`build/project-audit-probe.gradle`：本地诊断源，构建目录不提交。

## P1：启动与增量补字的工作范围仍然过大

### 任意新字形都会使无关文字与整棵布局失效

位置：

- `ui/src/main/java/com/lzt841/gdxui/UiFonts.java:379`：送达任意字形后增加共享 `generation`。
- `ui/src/main/java/com/lzt841/gdxui/UiFonts.java:977`：每个字体的 `ensureGeneration` 清空 dynamic、mixed 和 retained geometry 缓存。
- `ui/src/main/java/com/lzt841/gdxui/UiContext.java:169`：有字形送达就递归 invalidate 整个 Stage 的 Layout。
- `ui/src/main/java/com/lzt841/gdxui/widget/UiLabel.java:79`：折行及自然尺寸缓存也依赖相同版本。

实际 GL 探针先绘制一段纯英文标签，再只请求一个不在这段文本中的中文字形。更新送达 1 字形后，无关 Widget 收到 1 次 invalidate，原英文文字几何也重新构建 1 次。

这说明默认每帧补 8 个字形的成本同时包括无关内容的重新准备。稳定帧验证刻意等待字形队列清空，无法揭示这段尖峰。下一轮应区分字体缩放变更、具体字体页变化和未决字形送达，缩小文字与布局失效范围；保留 atlas 页及字体生命周期变化所需的正确失效。

### 数量预算没有覆盖源初始化与首次资源上传

位置：

- `ui/src/main/java/com/lzt841/gdxui/UiFonts.java:633`：首次 `supportsCjk` 同步创建 fallback 字体。
- `ui-freetype/src/main/java/com/lzt841/gdxui/freetype/FreeTypeUiFontProvider.java:39`：创建字体源、packer 和初始字体。
- `ui/src/main/java/com/lzt841/gdxui/UiEmojiRenderer.java:125`：第一次绘制某页 Emoji 时同步读取、解码并上传纹理；首次索引也在这条调用栈中解析。

Noto 源文件为 10,595,892 字节；第一次请求的源初始化没有进入 `maxGlyphsPerUpdate` 的控制范围。正常 Emoji 已使用 **24 页共享图集**，继续做逐 Emoji 合图无法解决现有首次页上传的时机问题。

应分别记录源读取、字体初始化、字形生成、页上传和首个可绘帧的时间，再决定首屏资源准备、可安全后台执行的 CPU 工作及 GL 线程上传预算。不能简单把现有字体/GL 对象移到后台线程，也不应以跨 `UiContext` 共用可销毁 packer 来规避初始化。

## P1：画廊的搜索和断点切换仍同步重建整页示例

位置：`core/src/main/java/com/lzt841/ui/demo/ComponentGallery.java:292`、`:439`、`:555`、`:2276`。

`rebuildPage()` 清空正文，立即调用所有匹配示例的工厂。搜索每次文本变更都走这条路径；跨若干布局断点时也重建正文或 shell。屏外的虚拟列表和虚拟网格示例仍分别同步准备一万条演示元数据，Actor 池只限制实际行控件数。

当前示例数量增长后，该路径的首次构建已达到上表中的 302–356 ms，独立诊断为 481.915 ms。新建整个示例也会丢失未单独保存的临时编辑状态。它属于展示应用层的热点，不能将相同构建成本归给每个独立库控件。

建议保留卡片和控件实例，搜索先改变展示集合，按可见区域惰性创建昂贵预览；断点变化优先重新布局既有 Actor。另应对页面重建期间的临时状态建立明确保留规则。

`UiScrollPane.java:444` 的 `super.act(delta)` 仍更新整个正文，绘制裁剪在后续 draw 路径生效。屏外 Actor 继续 act 是现有设计，不能无条件停止业务 Action 或输入会话；画廊自身可以减少没有状态变化的示例工作。例如 `ComponentGallery.java:1221` 每帧格式化评分文案，`UiLocalization.java:61` 的 varargs、装箱和字符串替换已发生在 setText 相等检查之前。应以分配栈确定它们对 19–20 KB/帧的实际占比。

## P1：普通容器隐藏后，编辑器仍接受旧 IME 更新

位置：

- `ui/src/main/java/com/lzt841/gdxui/UiControl.java:123`：只处理控件自身隐藏。
- `ui/src/main/java/com/lzt841/gdxui/widget/UiTextField.java:590`。
- `ui/src/main/java/com/lzt841/gdxui/widget/UiTextArea.java:823`。
- `ui/src/main/java/com/lzt841/gdxui/UiStage.java:87`：act 没有统一清理隐藏祖先下的键盘焦点。

两个 `acceptsNativeSession` 只检查本地 session、generation、disabled 和 readOnly。应用对普通 Group 或 Table 调用 `setVisible(false)`，不会触发后代自己的隐藏/离 Stage 回调。

实际 GL 复现：让 Group 中的 TextField 聚焦并打开原生会话，隐藏 Group，执行 Stage.act，再调用保存的旧 Session.update。结果文字变为 `hidden-change`，原生会话仍开着，Stage 键盘焦点仍指向隐藏控件。TextArea 的相同路径在无 GL 探针中也复现。

这会使已隐藏的表单继续接收组合输入，并可能持续请求绘制。新 Deck、VirtualList/Grid 和 ScaleBox 的局部清理不能覆盖任意应用容器。应统一检查控件与祖先可见性、Stage 归属及会话代次；隐藏并重新显示后，旧会话也必须失效。

当前 GL 复现使用捕获型适配器验证核心 Session 接受逻辑，不声称已经对所有厂商键盘复现。

## P2：嵌套换行的首次高度测量不稳定

位置：

- `ui/src/main/java/com/lzt841/gdxui/layout/UiFlexLayout.java:65`、`:77`。
- `ui/src/main/java/com/lzt841/gdxui/layout/UiResponsiveGrid.java:47`。

这两处给直接子项设宽后马上读取首选高度，没有先让中间 Layout 将新宽度传给后代。

复现结构为 `Flex/ResponsiveGrid → Table → Table → UiLabel.wrap(true)`，每层 Table 单元格允许 `minWidth(0)`，容器宽 140。在实际字体的 GL 进程中，首次 `getPrefHeight()` 为 **38**，validate 后变为 **76**。无 GL 的确定性字体中为 19 → 76，同样证明首次读到旧宽度的换行高度。

父布局第一次按偏小高度分配时，内容可能暂时拥挤，后续重排再跳高或改变滚动范围。旧布局测试多使用直接根据自身宽度计算高度的 Probe；上一轮 Dock 的嵌套换行覆盖没有自动覆盖这些旧布局。应补同类嵌套回归，并统一按分配宽度测高的规则。

## P2：TextArea 与树的监听器异常恢复不完整

### TextArea 的编辑没有回滚

位置：`ui/src/main/java/com/lzt841/gdxui/widget/UiTextArea.java:746`。

程序将文字从 `before` 改成 `after`，ChangeListener 抛异常，调用者捕获异常后 `getText()` 仍为 `after`；相同探针中的 TextField 正确恢复为 `before`。TextArea 的键入、剪贴板和 IME 更新也使用同一个 notifyChange，异常还会跳过部分光标与布局缓存收尾。

应明确统一变更取消、监听器异常与回调异常的事务契约，并保留必要的缓存/光标收尾。当前缺口已经实际 GL 交叉复现。

### 树的重建状态会永久停留在进行中

位置：`ui/src/main/java/com/lzt841/gdxui/widget/UiTreeView.java:362`、`:374`。

选中展开根的子项，为树注册抛异常的 onSelect，然后折叠根。折叠会将选择迁移到祖先并触发回调；异常离开 `structureChanged()` 时 `rebuilding` 没有 finally 恢复。之后即使移除故障回调再添加新根，也只会置 dirty，不再刷新可见行。

实际 GL 结果：根集合为 **2** 项，可见行仍为 **1** 项，新根不可见。应在异常离开时恢复状态，并确保下一次更新能重建；不需要吞掉应用异常。

## P2：有资源的 Emoji 仍可能无法被识别

位置：`ui/src/main/java/com/lzt841/gdxui/UiEmojiRenderer.java:40`、`:79`。

遍历图集索引的 **4,025 条 key**，有 **57 条**的首 code point 不在 `isEmojiBase` 的识别范围中。实际探针确认 `⭐`、`⏩`、数字键帽均返回 false，对应图片虽然存在，却无法进入正常 Emoji 文本绘制路径。

资源示例在 `ui/src/main/resources/gdxui/emoji/atlas/index.txt:3811`、`:4008`、`:4013`。已有索引坐标/打包测试没有检查这些条目能否被文本识别器接收。

应统一序列识别与资源索引的契约，并覆盖键帽、箭头、星号及 VS15/VS16 的呈现差异；不能将所有普通数字直接判为 Emoji。

## P2：文件和大数据操作仍有同步峰值

### 文件搜索会为每个输入重新枚举目录

位置：`ui/src/main/java/com/lzt841/gdxui/widget/UiFilePicker.java:227`、`:443`；`ui/src/main/java/com/lzt841/gdxui/GdxLocalFileSystemAdapter.java:48`。

搜索文字每次变化都调用 reload，重新执行文件枚举、过滤和排序。默认适配器先对完整结果排序，Picker 又对过滤结果排序。

实际 GL 探针使用计数型文件适配器，打开弹窗调用 list **1 次**，连续两次搜索编辑后为 **3 次**，三次都发生在 UI 线程。该探针没有使用慢盘，因而不虚构实际磁盘阻塞毫秒数；慢盘或大目录会放大这条同步调用链。

建议目录变化时获取一次快照，纯搜索复用快照；目录枚举提供异步结果和过期请求标识，回 UI 线程一次提交。显式刷新和外部文件变化应有单独入口。

### 虚拟列表减少了 Actor，没有减少全部搜索工作

位置：`UiCommandPalette.java:255`、`UiMultiSelect.java:297`、`UiVirtualList.java:74`，均位于 `ui/src/main/java/com/lzt841/gdxui/widget/`。

每次查询同步扫描 N 条元数据，创建 K 条匹配集合、索引映射或多组索引数组；将结果交给虚拟列表时又复制 K 个引用。文档已经说明同步模型，因此这是优化热点，不是新增的稳定帧正确性缺陷。

下一轮应测连续输入的输入到结果延迟、分配及 GC，再选择复用索引缓冲、缩小候选集、避免重复快照，或增加带查询版本检查的异步数据源。当前万条/十万条的 Actor 池和静态计数通过记录不能替代这种输入峰值测量。

### 大树和极宽表仍有未覆盖的退化路径

- `UiTreeView.java:91` 每次向已挂载节点添加子项就重建展开行；连续逐项追加大量子项会形成累计二次复杂度。可以先离树构建子树再挂载，但缺少普通批处理更新入口。
- `UiTreeView.java:479` 在每帧绘制长文案时直接调用 `WidgetSupport.ellipsis`。溢出时仍重新生成字素边界和多段临时字符串，已有 TextFit 缓存没有用于这里。这是确认存在的重复工作，尚未量出它的独占分配成本。
- `UiDataTable.java:223` 的文本缓存按固定容量取模。256 列时只有 8 个行槽，若视口绘制超过 8 行，会相互覆盖，稳定帧仍重新生成单元格省略结果。常用 8 列性能场景未触发这个退化。

## P2：字体分辨率与驻留资源仍缺少更完整的策略

### 高 DPI 下的栅格分辨率需要专项验证

`UiFonts.java:84` 将动态字体源固定在 32px，字体 scale 变化只改绘制倍率；`UiStage.java:121` 将 UI scale 和 pixel density 作用于 Stage。density=3 时，13 单位字号约对应 39 个物理像素，160% 字号约为 62 个物理像素，可能放大 32px 源字形。

这是由代码确认的分辨率边界，**尚未通过本次运行证明它就是当前桌面模糊感的原因**。后续应采集实际 framebuffer / logical size 比例、有效字号和 atlas 分辨率，并验证 100/125/150/200% 缩放、移动高密度屏及跨显示器场景，再设计有限的字体分辨率档位。继续盲调 gamma、过滤和基线缺少证据，容易重现此前清晰度与锯齿反复变化。

### 图集外的 Emoji fallback 没有总预算

`UiEmojiRenderer.java:30`、`:125`、`:154` 保留访问过的 cluster 和纹理直到整个 renderer dispose。正常 24 页图集的驻留上界有限；若全部以 RGBA8888 驻留，仅基础纹理估算约 96 MiB，不含其他副本，**不是本次实测 VRAM**。

图集外未知序列仍可创建独立 96×96 纹理，entries 没有数量或字节上限；大量不同序列有持续增长路径。字体 atlas 同样只在集合生命周期结束时释放。应先增加当前/峰值页数、fallback 数量与估计字节诊断，再决定统一 fallback 或受控页缓存；逐字形淘汰会牵涉现有 TextureRegion 和绘制缓存生命周期。

## 发布与持续验证缺口

- 六批 30 项新 API 仍为未提交、未发布的源码，版本属性仍为 1.1.0。不能把这些 API 当作现有 v1.1.0 依赖已经可用的能力；本次没有检查远程 GitHub/JitPack 状态。
- `.github/workflows/build.yml` 当前执行库测试、构建和本地发布消费检查，没有执行本轮桌面 GL 扩展矩阵、冷启动或连续搜索性能场景。已有计数断言不覆盖所有动态尖峰。
- 新增组件没有完成这一轮 Android/iOS 真机验证。手机尺寸桌面窗口不能替代软键盘、触摸取消、热管理及移动 GPU 检查。此前 Android 新增共享热路径测试存在未完整结束的记录，见 `PERFORMANCE_1_1.md`，不能补记为通过。
- GWT 的既有 Java precompile 有未解决的编辑器及 Pixmap/Buffer 兼容记录；iOS Java 编译不代表原生 iOS 运行。本次没有重跑并将其报告为新失败。
- `UiCalendar.setValue` 同值返回 false，`UiDateRangePicker.setValue` 同值返回 true。两者已有文档说明，是 API 一致性问题，应在更多用户依赖这些新增 API 前统一约定或明确返回值含义。

## 建议处理顺序与验收

1. **先修生命周期与事务缺陷。** 隐藏/重新显示普通容器后旧 IME 不得更新；TextArea 异常恢复与 TextField 一致；树监听器异常后仍能继续结构更新。
2. **再处理启动与补字尖峰。** 缩小字形送达失效范围、测量资源初始化与上传、复用/惰性创建画廊示例。保留默认预算与调优预算两组首帧、内容补全和最长更新记录。
3. **统一嵌套布局测量。** Flex、ResponsiveGrid 与其他布局均覆盖 Table→Table→换行文本的首次 pref 与最终布局；确认宽度变化和稳定帧均正确。
4. **优化搜索和大数据变更。** 为目录快照、连续查询、批量树更新、宽表建立真实输入路径的时间与分配测量，不能只验 Actor 池上限。
5. **完成呈现和发布闭环。** 修 Emoji 识别，补高 DPI 证据与移动设备检查，将必要 GL/动态计数场景接入持续验证，再核对公开 API、产物和消费项目后发布新版本。

性能验收应同时保留首个可绘帧、内容完整时间、交互延迟 p95、最长更新、稳定帧分配、纹理/绘制计数和实际截图；固定毫秒阈值应绑定具体设备与运行条件。

## 本机复现命令

沿用本工作区 D 盘 Gradle 缓存、临时目录和 JDK 17，串行执行：

```powershell
$env:JAVA_HOME = 'C:\soft\java\jdk17'
$env:GRADLE_USER_HOME = 'D:\Project\GdxUI\build\sixth-gradle-home'
$env:TEMP = 'D:\Project\GdxUI\build\sixth-temp'
$env:TMP = $env:TEMP
$env:JAVA_OPTS = '-Djava.io.tmpdir=D:\Project\GdxUI\build\sixth-temp'

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/full-ui-performance-qa.gradle :lwjgl3:fullUiPerformanceQa `
  -PdesktopOnly=true -PperformanceLabel=audit-2026-12-06 `
  --offline --max-workers=1 --console=plain

# 本地诊断源保存在 build/，清理构建目录后需恢复源文件。
.\gradlew.bat -I build/project-audit-probe.gradle :lwjgl3:projectAuditProbe `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

本次实际执行还将 Gradle JVM 限制为 `-Xms64m -Xmx512m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1`，并设置 D 盘 java.io.tmpdir；夹具 JavaExec 使用 384 MiB 堆和 SerialGC / 2 个活动处理器。该限制服务于本机验证，不修改库使用者的 JVM 默认值。
