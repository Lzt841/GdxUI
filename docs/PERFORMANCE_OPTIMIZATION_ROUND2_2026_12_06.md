# 第二轮性能优化与分配栈验证（2026-12-06）

后续的启动分阶段诊断、散点轴缓存与异步文件读取见 [第三轮优化](PERFORMANCE_OPTIMIZATION_ROUND3_2026_12_06.md)。本页记录第二轮结束时的状态。

接续 [第一轮优化](PERFORMANCE_OPTIMIZATION_2026_12_06.md)，本轮优先检查画廊和编辑器的稳态分配、连续大数据搜索及首次 Emoji 索引解析。保留全部已有组件、字体栅格化和抗锯齿参数；没有升版、提交、推送或发布。

## 已落地修改

### 区域语言标识

实际 GL 场景的 5,000 帧 JFR 采样显示，画廊带区域语言的查询反复进入 `UiLocalization.catalogKey()`，调用 `toLanguageTag().toLowerCase(Locale.ROOT)`。索引查询与语言 fallback 在同一查询中还可能计算两次；绑定文案在 act、测量和绘制中不断执行这个路径。

`UiLocalization` 现在只在构造及实际切换 locale 时生成当前 catalog key。每次 `text()` 仍读取 catalog，不缓存译文，因此当前语言的 `put()`、删除覆盖、追加区域 catalog、语言 fallback、英文 fallback 和未知 key 均立即生效。切换监听器也会立即读到新区域目录。

### 连续搜索

`UiCommandPalette` / `UiMultiSelect` 原本已经缓存 metadata 的小写文本；本轮没有重复添加 lowercase 缓存。新增保守的查询细化检查：只有同一不可变数据快照，且每个旧 token 都是某个新 token 的子串时，才从上次匹配集继续筛选。回退删除、扩大查询、不相关查询及数据替换仍从全量开始，保留原来的子串匹配语义、顺序和禁用项。

候选访问计数仅在成功提交后累计；取消或异常查询不改变细化依据。MultiSelect 的计数随 popup 会话重新开始，隐藏的勾选 draft 与确认流程不变。

对 10,000 条 `Item 0` 至 `Item 9999` 连续输入 `item 9 → item 99 → item 999 → item 9999`：

| 次序 | 原路径候选数 | 当前候选数 |
| --- | ---: | ---: |
| `item 9` | 10,000 | 10,000 |
| `item 99` | 10,000 | 3,439 |
| `item 999` | 10,000 | 280 |
| `item 9999` | 10,000 | 19 |
| 合计 | 40,000 | **13,738** |

候选扫描减少约 **65.7%**，由独立全扫描 oracle 和计数回归验证。空格将查询拆为多个 token，因此 `item 9` 匹配数字任意位置的 9，不能按数字前缀推算为 1,111 条。此结果不等同于输入耗时下降 65.7%；首个查询仍同步扫描，结果索引和列表提交也仍有成本。

### Emoji 与字体依赖

- Emoji 索引 4,025 行共享同一个预编译空白 Pattern，避免每行重新编译正则；不改变索引内容、坏行校验、24 页共享纹理或纹理过滤。
- 桌面副窗口 `UiLwjgl3WindowHost.WindowApplication.render()` 改为调用 `ui.updateFonts()`，在 `act()` 前消费已送达字形的布局依赖。原来的 `fonts().update()` 只送达字形，遗漏了局部布局刷新。
- 编辑器标题测量登记自身 Layout owner，标题缓存使用 `textGeneration(fileName)`；固定状态栏绘制测量使用 null owner。无关字形不再引起标题重新省略，也不因绘制测量误登记全树刷新。

## 本机测量

Windows / JDK 17，串行 Gradle，实际桌面 GL。稳态场景沿用原夹具，预热至少 80 帧、字体稳定后采样 240 帧；帧时间包含 `glFinish`。下表基线是第一轮完成后的同一夹具记录，后测未开启 JFR。

| 画廊场景 | 第一轮后 B/帧 | 本轮后 B/帧 | 第一轮后 p95 ms | 本轮后 p95 ms |
| --- | ---: | ---: | ---: | ---: |
| 1440×900 light | 10,095 | **0** | 3.5954 | 1.9733 |
| 1440×900 dark | 10,084 | **1** | 3.8539 | 1.8308 |
| 390×844 light | 8,847 | **0** | 1.8325 | 1.1380 |
| 390×844 dark | 8,832 | **0** | 1.7584 | 1.1033 |

B/帧由主线程 `ThreadMXBean` 分配差值整除样本帧数，0 表示本次平均值取整后不足 1B，不是整套应用、所有交互、原生内存或 GPU 零分配。画廊未浏览的复杂预览仍采用上一轮惰性创建。时间为本机单次观测，不能推导 Android/iOS 真机 FPS；本轮 24 组稳态 p95 为 0.2235–2.3801ms。

单独的 Emoji 索引比较在同一进程交替执行旧/新解析器各 80 次，逐项校验全部 key 和坐标：

| 实现 | 中位 ms | p95 ms | 中位分配 B/次 |
| --- | ---: | ---: | ---: |
| 旧逐行编译正则 | 7.4796 | 9.1536 | 4,885,616 |
| 共享预编译正则 | **6.0578** | **7.5839** | **2,728,216** |

这只覆盖 CPU 索引解析；字体源创建、纹理解码、GL 上传仍同步，不能把解析节省表述成整段冷启动已经消除黑屏。

## 验收

六个 JVM 模块共 **1,188 项**测试全部通过，无 failure、error 或 skip，比第一轮新增 11 项：

| 模块 | 测试数 |
| --- | ---: |
| ui | 1,135 |
| ui-editor | 14 |
| ui-freetype | 6 |
| ui-lwjgl3 | 8 |
| ui-markdown-commonmark | 6 |
| ui-svg-batik | 19 |

新增行为测试覆盖区域译文即时更新、切换监听器、解析校验、连续搜索细化/放宽、Unicode 大小写、取消/异常后的查询恢复及桌面副窗口真实 render 方法中的字形布局刷新。ui / ui-editor / ui-lwjgl3 Javadoc 编译通过。

实际 GL 验证包括：

- 字体夹具保留原 FreeType / bitmap 图集增长和原生 draw 像素比较，并新增编辑器标题相关字形重测、无关字形后 120 帧不重测、完整 framebuffer 字节相同，以及改名/缩放继续重测。
- 900×800、390×844、320×640 各 318 个扩展场景，共 **954** 张截图与对应 Stage 交互断言通过。
- 画廊草稿、预览身份、焦点、屏外 Action 与缓存保留回归通过。
- 六类页面、两个主题、两个尺寸，共 **24** 组稳态采样及三个文本交互探针通过。
- 与第一轮的 24 张实际 framebuffer 比较，20 张逐像素相同，另四张共 26 个差异像素；文本控件、表格、Tabs、编辑器的全部对照帧相同。桌面 light 与窄屏 dark 画廊已人工查看，不宣称所有画面完全相同。

## 仍未解决的热点

1. **外部编辑器行号。** 优化前后相同 5,000 帧 JFR/分配探针中，编辑器仍为 light 9,799B/帧、dark 7,874B/帧。分配主要位于依赖 `gdx-code-editor:v1.5.2` 的私有 `CodeEditor.getGutterWidth()`（反复 `Integer.toString(lineCount)`）和 `drawGutterOverlay()`（反复转换可见行号）。当前宿主不能安全覆写这些 private 方法。本轮没有替换依赖 jar、复制上游实现或改变行号交互。
2. 上游修复需要缓存行数/行号字符串，并依据字体身份、实际 scale/metrics、最小 gutter 宽度、padding、mark 图标列和折叠指示器尺寸失效；可见行号缓存应有界。本地标题缓存修复不代表已解决该稳态分配。
3. FreeType 三个初始 face、首次 CJK face、首次 Emoji 页和阴影 mask 的同步准备仍需分阶段量化；单纯移到下一次 `postRunnable` 不能消除阻塞。任何后续线程拆分都必须让 GL 上传留在 GL 线程，并保持现有同步生命周期契约。
4. 文件选择器首次慢盘/网络目录枚举、搜索首次全扫描、图表部分场景分配、字体/未知 Emoji 驻留预算及移动端真机验证仍未完成。

## 复现与本地产物

沿用第一轮 D 盘 Gradle 缓存与临时目录。JVM 参数为 `-Xms64m -Xmx512m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1`；不要并行启动多个 Gradle。

```powershell
# 常规测量，不开启 JFR，默认 240 帧/场景。
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/full-ui-performance-qa.gradle :lwjgl3:fullUiPerformanceQa `
  -PdesktopOnly=true -PperformanceLabel=round2-2026-12-06 `
  --offline --max-workers=1 --console=plain

# 单独的分配定位。JFR 会影响耗时，请使用独立标签。
# 可选捕获只要求运行 QA 的 JDK 11+，库和默认 QA 仍可编译为 Java 8。
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/full-ui-performance-qa.gradle :lwjgl3:fullUiPerformanceQa1440 `
  -PdesktopOnly=true -PperformanceLabel=round2-profile-after `
  -PperformanceSamples=5000 '-PperformanceScenes=editor,gallery' `
  -PperformanceAllocations=true --offline --max-workers=1 --console=plain

.\tools\summarize-jfr-allocations.ps1 `
  -Recording build/visual-qa/full-ui-performance/round2-profile-after/1440x900/light-editor.jfr `
  -Output build/round2-after-editor-allocation-stacks.tsv

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/emoji-index-performance.gradle :ui:emojiIndexPerformanceProbe `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

JFR 的 New-TLAB 栈是触发 TLAB 续配对象的采样，weighted bytes 代表 TLAB 大小，不能当作每条栈的精确总分配或对象个数。实际 B/帧以 `performance.tsv` 的主线程计量为准。归纳脚本默认过滤 Java 主线程及本项目/编辑器栈。

本地证据均在可被 clean 移除的 `build/`：

- `round2-test-summary.json`、`round2-tests-font-emoji.log`
- `round2-gl-performance.log`、`round2-pixels-{1440,390}.tsv`
- `round2-profile-before.log`、`round2-profile-after.log`
- `visual-qa/full-ui-performance/{round2-2026-12-06,round2-profile-before,round2-profile-after}/`
- `visual-qa/font-dependency/report.txt` 与编辑器标题 PNG
- `visual-qa/gallery-retention/report.txt`
- `visual-qa/component-expansion/{900x800,390x844,320x640}/capture-manifest.tsv`
- `performance/emoji-index/performance.tsv`
