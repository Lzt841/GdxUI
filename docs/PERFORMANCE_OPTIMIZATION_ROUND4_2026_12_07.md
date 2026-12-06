# 第四轮性能优化：宽表、查询快照与 Emoji 驻留

后续首次布局、查询索引和嵌套滚动坐标修复见[第五轮优化](PERFORMANCE_OPTIMIZATION_ROUND5_2026_12_07.md)。本报告保留第四轮实现与测量。

接续 [第三轮优化](PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md)，本轮完成宽表横向虚拟化、查询结果复用及未知 Emoji 驻留约束，并扩展启动 CPU/wall 诊断。实现开始于 2026-12-06，验收跨至北京时间 2026-12-07。字体栅格大小、gamma、hinting、基线、过滤和抗锯齿参数没有调整。版本仍为 `1.1.0`，改动保留在工作区。

## 宽表只准备可见列

`UiDataTable` 之前只限制可见行，每行仍准备并绘制所有列。256 列、约 20 行视口会将数千段屏外文字送入字体布局及几何缓存；单纯扩大行缓存不能消除这些工作。

现在按列权重保留列边界，二分定位可见列，表头与行文字仅为相交列准备省略结果。缓存保留可见行窗口 × 可见列窗口；横向移动在列边界内复用原字符串，跨列时替换窗口，宽度、权重、字体版本和数据变更继续失效。排序按源行身份匹配缓存。

视口由所有祖先 `UiScrollPane` 的四角转换并求交；转换遵循实际绘制的 `Group.isTransform()`，关闭变换的组仅平移。普通表格直接在父坐标绘制，其自身 scale/rotation 不参与剔除；真实旋转/缩放组使用四角的保守包围盒。绘制 X 保持从原 `getX()` 开始逐列 float 累加，避免改变小数字形位置。边界保留 1 单位 overscan。

选行时保持各祖先 pane 的横向滚动位置，仍滚动以显示目标行，修复宽表点击或键盘选行后跳回左侧的问题。没有增加公开表格 API；宽表仍需由应用分配总宽度，例如通过 Container、约束布局或覆写首选宽度。默认 `getPrefWidth()` 继续为 540，`setRows()` 仍防御复制完整数据。

### 实际 GL 对照

保存优化前的编译类，在相同探针中分别运行旧/新表格。数据为 1,000 行 × 256 个不同权重列，总表宽 30,720；两个窗口尺寸、明暗主题、四种容器组合、三个滚动位置，共 48 组。组合包含直接 pane、带内边距的 Container 加嵌套 pane、真实旋转缩放 Group、关闭变换但保留 scale 的 Group。每组字形稳定并预热至少 80 帧，再采样 80 帧，包含 `glFinish`。

下表为直接 pane 中间滚动位置，原始全部数据保留在 TSV，没有剔除其他结果：

| 场景 | 前 p95 ms | 后 p95 ms | 前 Java B/帧 | 后 Java B/帧 | 前 → 后顶点数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1440×900 light | 19.4880 | 1.5632 | 12,430,250 | 1 | 543,282 → 32,118 |
| 1440×900 dark | 24.6503 | 2.0950 | 12,430,144 | 0 | 543,282 → 32,118 |
| 390×844 light | 47.7713 | 2.3164 | 11,809,492 | 0 | 516,858 → 11,058 |
| 390×844 dark | 34.6002 | 2.5661 | 11,809,488 | 0 | 516,858 → 11,058 |

**48 张完整 framebuffer 前后字节相同**。其中 8 组是滚到内容范围外的空视口边界验证，不用于说明文字绘制加速；其余 40 组实际包含可见文字。后测全部场景 Java 分配平均为 0–202B/帧，不能据取整为 0 的样本宣称任意应用零分配。这是本机桌面工作负载的实测，不代表手机 GPU 或所有表格组合。

新增 11 项表格回归，覆盖部分/精确列边界、空视口、权重、缩放后宽度、窗口复用、两轴缓存、排序/替换、点击列边界、实际/关闭的 Group 变换、嵌套 pane 及选行保持横向位置。

## 查询结果复用

第二轮已经实现连续细化查询缩小候选集，本轮不重复计算那部分收益。

`UiCommandPalette` / `UiMultiSelect` 之前先建立不可变匹配列表，再通过公开 `UiVirtualList.items()` 复制全部 K 个引用。现在内部使用包内 `itemsSnapshot()` 共享自己拥有的不可变快照；公开 `items()` 仍防御复制应用集合。空查询复用不可变目录。

对旧/新 token 约束做双向细化检查：大小写、空白、词序或重复词改变，但两个子串合取条件互相蕴含时，复用匹配列表、索引及禁用项导航数组，候选访问为 0。仍执行列表焦点预检查、输入退役、滚动复位和查询提交；焦点否决或监听器失败不得提交半套结果。数据替换继续重新过滤。

专用夹具使用实际 Stage、GL 与 `UiTextField` 查询事务，10,000 / 100,000 项、两个组件、七种查询、每组 16 样本。计时仅包含同步 query setter；模型构建、全扫描 oracle、布局、字形稳定、截图不在计时内。每组结果顺序均与独立全扫描 oracle 相同，四张查询截图前后字节相同。

| 十万项等价大小写/空白查询 | 前中位 ms | 后中位 ms | 前 B/次 | 后 B/次 | 候选访问 |
| --- | ---: | ---: | ---: | ---: | ---: |
| CommandPalette | 6.4074 | 0.0510 | 3,869,976 | 1,776 | 40,951 → 0 |
| MultiSelect | 3.0454 | 0.0266 | 1,218,048 | 1,752 | 40,951 → 0 |

这里的查询为 `item 9` → `  ITEM   9  `，不是新内容的首个搜索。首个大查询、扩大查询、索引和导航数组重建仍同步，未被异步化。本轮首个十万项全匹配的中位时间，Palette 为 15.9856 → 22.5433ms，MultiSelect 为 6.7049 → 19.7541ms，虽分配分别由 10,156,765 → 9,356,685B、2,861,400 → 2,461,336B 减少，首对耗时反向。两次独立进程前面的负载和 JIT/CPU 状态没有隔离。

因此另以相同 10k/100k、16 样本、场景顺序及 JVM 参数，反向执行 **after2 → before2**，保留第二对完整结果：

| 十万项查询 | 第二对旧中位 ms | 第二对新中位 ms | 第二对旧 p95 ms | 第二对新 p95 ms |
| --- | ---: | ---: | ---: | ---: |
| Palette 首次全匹配 | 15.3050 | 11.2696 | 30.3005 | 14.6047 |
| MultiSelect 首次全匹配 | 4.8418 | 3.8885 | 28.6645 | 30.9895 |
| Palette 等价大小写/空白 | 3.4421 | 0.0158 | 8.2127 | 0.0441 |
| MultiSelect 等价大小写/空白 | 2.4281 | 0.0084 | 3.6307 | 0.0094 |

等价查询两对均消除候选扫描与大结果重建。非等价查询没有一致的耗时改善；第二对仍包含部分反向结果，例如 Palette 扩大查询中位 4.1376 → 4.9496ms、清空查询 5.2099 → 6.5136ms。当前每组预热三对 setter；新旧等价查询执行量不同，也影响累计 JIT 热度。实际减少结果复制与 Java 分配成立，不能据此声称所有首查、扩大或清空查询都更快。

新增 9 项回归，覆盖不可变快照、公共防御复制、等价查询、失焦否决、旧按键取消、禁用项导航、草稿、数据替换、扩大查询和 ROOT/土耳其/希腊 Unicode 大小写。使用说明见 [COMMAND_PALETTE.md](COMMAND_PALETTE.md)、[MULTI_SELECT.md](MULTI_SELECT.md)。

## 未知 Emoji 驻留有界

正常 4,025 条索引仍使用原有 24 页图集、页面采样和坐标。未知序列过去为每个完整 cluster 永久保留独立纹理，而程序绘图只产生 20 种不同像素外观。现在按这些原外观共享最多 20 个程序纹理，避免 ZWJ/tag 等不同后缀不断增加纹理。

完整 cluster 的查找最多保留 512 项，每个键最多 128 UTF-16 单位。长序列可绘制但不保留该键。已使用的 atlas region 按索引项保留，淘汰查找后再访问不会重建 region 或增加资源版本；程序纹理也由独立固定池持有。

应用外置 `72x72` 图片和 VS16 文件名回退仍优先。独立图片随查找项淘汰，释放前 `Batch.flush()` 保证待提交顶点有效；超长独立图片在当次绘制提交后释放。512 是图片数量缓存上限，应用图片尺寸决定实际字节量，长序列还可能有一张临时图片。超出工作集仍可能重新查文件、解码和上传，这不是任意资源的固定 VRAM 预算，也不解决首次加载阻塞。

新增 `getResourceStats()` 不可变诊断快照，包含当前/峰值查找项、atlas 页、外置图片、程序纹理、总纹理数，以及 RGBA8888 含 mip 层的估算字节。估算不包含 CPU 图片或驱动对象，不属于实测 VRAM。`dispose()` 幂等，关闭后 draw 不再增长资源。

真实 GL 压力验证通过：

- 3,270 次原程序栅格与 20 类外观逐像素对应；20 类原生独立纹理和共享绘制的 framebuffer 字节相同。
- 12,000 个未知序列及超长序列后，查找 512 项、程序纹理 20 张、纹理估算含 mip 共 982,880B，版本稳定，原显示像素相同。
- 全部 4,025 条 atlas key 两遍绘制，24 页共享，基础纹理估算 100,663,296B；第二遍没有重建 region。
- 1,200 个模拟外置图片、VS16 别名和超长序列，缓存 512 张，689 次删除均先 flush；没有重复释放，关闭后无存活 GL handle。

另新增 3 项 JVM 测试。资源策略与工具见 [EMOJI_RESIDENCY.md](EMOJI_RESIDENCY.md)。

## 启动诊断：CPU 和 wall 分开看

启动夹具新增当前 Java 线程 CPU 时间，生命周期、frame 子阶段及字体 provider 均同时保留 wall/CPU。记录 provider 首次和最长 wall 调用的 code point，并输出 JVM 参数、OS、GC、线程、重复轮次及不可用原因。CPU 不支持/拒绝时输出 `-1`，不伪造为 0。

新增重复任务，每次独立 JVM，串行执行并保留所有样本。六个场景轮转三轮，共 18 次真实 GL 进程；仍使用默认 8 glyph / 1 page 预算。另以 `-PstartupCpu=false` 完整运行一次 CJK 场景，生命周期、provider 与 frames 的 CPU 列均正确为 `-1`。当前机器的 CPU 采样呈 15.625ms 台阶，短调用的 0 不能解释为没有 CPU 工作，个别短区间 CPU 大于 wall 也源于时钟读数和粒度。

| Gallery 首次 Stage act | 第 1 轮 | 第 2 轮 | 第 3 轮 |
| --- | ---: | ---: | ---: |
| wall ms | 348.7057 | 419.4408 | 358.8776 |
| 当前线程 CPU ms | 328.1250 | 406.2500 | 343.7500 |

这确认本机首次 act 仍有显著主线程 CPU 工作，不能把启动问题都归为文件等待或 GPU 上传。Emoji 首次 draw 的 wall 为 75.4653 / 78.3566 / 103.7426ms，仍有资源准备成本。

CJK 三轮 13 次 generate 合计 wall 为 163.4657 / 2.8723 / 3.5695ms；首轮最慢调用 42.3834ms 出现在 U+6B21，第一字形仅 0.9732ms。仍不能确认“首次 autohint 初始化”是确定根因。CPU 计时有粒度、调度和线程归属限制，差值不能定位原生函数；需要进一步原生栈证据。

provider 时间嵌套于生命周期和 frame，不能相加。独立进程仍受 OS 文件/驱动热缓存影响；轮转顺序不等于严格冷启动控制。窗口隐藏，首帧定义为 GL 完成，不是窗口合成器呈现或黑屏时长。本轮没有把未知启动阻塞宣布为已解决。

## 验收与复现

六个 JVM 模块共 **1,235 项**测试通过，failure/error/skip 为 0；比第三轮增加 23 项（表格 11、查询 9、Emoji 3）。ui 1,180、ui-editor 14、ui-freetype 8、ui-lwjgl3 8、ui-markdown-commonmark 6、ui-svg-batik 19。ui Javadoc、桌面示例及四项新增/扩展专用 QA 编译通过。

扩展组件夹具在 900×800、390×844、320×640 各通过 318 个真实 GL 场景，共 **954** 张截图；对应 manifest 无缺图，交互报告无 FAIL。字体依赖/图集增长/编辑器标题像素、画廊实例/草稿/输入会话/工作线程保留，以及三个文本交互探针均通过。

完整六类页面、明暗主题、两个尺寸共 **24** 组稳态采样，p95 为 0.2200–2.4243ms。与第三轮完整页面截图比较，22 张字节完全相同，另外两张画廊合计 3 个差异像素，最大通道差为 1/255；表格、编辑器和文本控件全部相同。这和专用宽表 48 张、查询 4 张严格相同是不同夹具，不混用结果。

沿用 [第三轮](PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md) 的 JDK 17、D 盘缓存/temp、小堆 JVM 和串行执行环境。示例：

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/table-viewport-performance-qa.gradle :lwjgl3:tableViewportQa `
  -PtableViewportLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/query-performance-qa.gradle :lwjgl3:queryPerformanceQa `
  -PqueryQaLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/emoji-residency-qa.gradle :lwjgl3:emojiResidencyQa `
  -PemojiResidencyLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/startup-performance-qa.gradle :lwjgl3:startupPerformanceQaMatrixRepeated `
  -PstartupRepeats=3 -PstartupLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

历史 A/B 需要预先保存修改前编译类，清理构建目录后不能用新源码重新生成旧基线。当前 query 基线位于 `build/round4-baseline/ui-classes`，参数 `-PqueryBaseline=build/round4-baseline/ui-classes`；table 只前置 `build/round4-table-baseline-classes` 的旧 `UiDataTable*.class`，用 `-PtableViewportBaseline=true`。这些参数是测试工具用途，不修改运行库依赖。

本地产物均在可被 clean 删除的 `build/`：

- `round4-test-summary.json`、`round4-tests-compile.log`、`round4-validation.log`
- `round4-baseline-performance.log`、`round4-gl-regression.log`、`round4-query-repeat.log`
- `round4-table-comparison.tsv`、`round4-query-comparison.tsv`
- `round4-table-pixels-{1440,390}.tsv`、`round4-query-pixels.tsv`、`round4-full-pixels-{1440,390}.tsv`
- `visual-qa/table-viewport/{round4-before,round4-after}/{1440x900,390x844}/`
- `visual-qa/query-performance/{round4-before,round4-after}/`
- `visual-qa/query-performance/{round4-repeat-after,round4-repeat-before}/`
- `visual-qa/emoji-residency/round4/`
- `visual-qa/startup-performance/round4-cpu/repeat-{001,002,003}/` 与 `repeat-matrix-*.tsv`

仍未完成：画廊首次 act/字体与 PNG 首次资源准备、首个大搜索和扩大查询、上游编辑器行号分配、复杂变换下选行纵向 reveal、移动宿主异步文件接入、Android/iOS 真机与高 DPI/跨屏验证。表格 CPU 与顶点收益、查询等价复用、驻留上限和启动诊断是各自独立的结论。
