# 第五轮性能优化与滚动坐标修复（2026-12-07，未发布）

本轮接续[第四轮](PERFORMANCE_OPTIMIZATION_ROUND4_2026_12_07.md)，定位并减少首次组件页布局中的 CPU 工作，降低大查询结果重建的分配，并完成复杂变换下的表格选行揭示。没有调整字形栅格尺寸、hinting、gamma、过滤、基线或抗锯齿参数；没有增加版本、提交或远程发布。

## 首次布局：段落边界重复计算

先对实际 `UiApplication.create()` 和首帧采集 JFR Java/native 栈，诊断运行与普通验收运行使用不同目录。首次 `Stage.act()` 通过鼠标 enter/exit hit test 触发布局；调用链出现 `UiLabel.getPrefHeight → UiLineBreaker.wrapParagraph → UiTextBoundary.next → boundaries`，以及 Character 类型、Hangul/Emoji 判定和边界数组构建。

旧换行器每走一个候选字簇、检查空白、读取下一簇或回退，都通过静态 `next/previous` 重新扫描完整段落并分配完整 Unicode 数组。同一段落在初次 Table 测量和宽度更新时又会重新换行。画廊已经延迟创建预览，但卡片说明文字仍参与页面尺寸计算，因此这部分开销没有被预览延迟消除。

现在每段只计算一次 `UiTextBoundary.boundaries()`，后续使用数组下标移动；标点只读取簇起点 code point，避免不必要的 cluster 子串。候选宽度继续调用原有 `advance/mediumAdvance`，不把孤立字形宽度相加。词间距、kerning、CJK 回退、Emoji advance、原有溢出回退和测量 owner 跟踪保留。

这删除了重复的整段边界构建，没有把整个换行算法宣布为线性：候选前缀仍创建子串并重新测量，极长单段、超宽行及字体缓存压力仍可能产生较多工作。

### 独立重新换行对照

`tools/line-wrap-performance-qa.gradle` 使用真实 FreeType/GL、16 逻辑字号；计时排除字体稳定、语料检查和报告编码。每项预热 4 次、记录 12 次。直接调用换行器，测量需要重排时的成本；已缓存 UiLabel 的静止帧不重复执行这项工作。

76 个固定/种子随机语料 × 7 种宽度 × 两种字重，加 16 个完整工作负载，共 **1,080 组完整 UTF-16 断行结果逐字节相同**。包含组合标记、CJK 标点、ZWJ、旗帜、keycap、Indic、Hangul、显式新行、空白和不完整 surrogate；每项还核对有/无测量 owner 的结果。序列化采用带长度的 UTF-16 hex，避免编码替换不完整 surrogate 后掩盖差异。

下列为 regular、宽度 144 的结果，完整 16 项保留在 TSV：

| 段落 | UTF-16 长度 | 旧中位 ms | 新中位 ms | 旧 Java B/次 | 新 Java B/次 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 示例说明 | 72 | 0.8882 | 0.0482 | 235,470 | 7,974 |
| 英文说明 | 427 | 37.2749 | 0.2666 | 7,873,488 | 40,464 |
| 中文与标点 | 690 | 114.1688 | 0.4167 | 19,798,424 | 87,784 |
| Emoji 与组合字符 | 900 | 102.7855 | 0.4289 | 18,757,936 | 98,288 |

Java 分配只覆盖当前线程，不包含 native/GPU 内存。JVM 使用 JDK 17、SerialGC、2 个 active processors、TieredStopAtLevel=1；这些是本机观察，不能外推为所有设备的固定倍数。

### 实际首次 Stage act

保存旧换行器 class，仅将它前置到相同最终应用类路径，隔离换行器的变化；其他画廊、字体与启动夹具一致。默认字体预算保持 8 glyph / 1 page。每次独立 JVM，串行运行旧三次、新三次，没有 JFR；OS/驱动/文件缓存和调度状态未严格隔离。

| 次数 | 旧 act wall ms | 新 act wall ms | 旧 act thread CPU ms | 新 act thread CPU ms |
| --- | ---: | ---: | ---: | ---: |
| 1 | 277.2781 | 111.3812 | 250.0000 | 93.7500 |
| 2 | 238.0145 | 111.0274 | 234.3750 | 93.7500 |
| 3 | 247.7490 | 114.4947 | 234.3750 | 125.0000 |

act wall 中位从 247.7490 降到 111.3812ms。首次 render 总 wall 分别由 295.0263 / 255.5938 / 267.5091 降到 128.7459 / 129.0972 / 132.7474ms；这是 font update、clear、act、draw 与 `glFinish` 的合计，不是窗口合成器呈现或黑屏时长。

三对首帧截图全部逐字节相同；三对稳定截图两对相同，另一对仅 1 个像素、最大通道差 1/255。单独 JFR 运行用于定位，不将其受 profiling 影响的毫秒值混入普通结果，也不按稀疏样本数量计算精确热点占比。

仍有约 100ms 级 act 工作及字体构建、资源准备、后端创建成本，不能宣布启动卡顿或首次 CJK/PNG 原生开销全部解决。当前线程 CPU 在此主机呈 15.625ms 台阶，短区间 0 或 CPU 大于 wall 不能据以判断无工作或相减定位原生函数。

## 查询索引和导航分配

`UiCommandPalette` 原来每个非等价查询重建 `HashMap<String,Integer>`，每个匹配项有一个节点和通常一个装箱整数。现在在 `commands()` 验证目录时建立一次 key → catalog ordinal Map，替代原重复 key 校验集合。窄匹配保留严格升序 `int[K]` ordinal，key 查找经过目录 Map 和二分；完整匹配/清空使用 identity，不分配 ordinal 数组，也不做逐条 Map 查询。

两组件均移除 `ranks[K]` 与 `fill(-1)`，Up/Down 二分已有 enabled 索引。扫描期间计算可用数量 E，直接分配 `int[E]`，避免 `int[K]` 临时数组再复制。焦点否决、旧行按压退役、查询/选择回滚、原始顺序、禁用项、等价查询复用和虚拟列表行池沿用原语义。

代价明确保留：Palette Map 与完整目录同寿命，窄查询也驻留 O(N) Map；原来仅保留当前 O(K) 匹配 Map。窄结果 key 定位增加 O(log K)，Up/Down 从 rank 数组 O(1) 改为 O(log E)。第一遍筛选新增一次匹配项 disabled 检查，第二遍仍要检查；窄结果第二遍还要读取目录 ordinal。首个大查询及扩大查询仍在渲染线程同步执行。

### 实测与反向复测

原真实 UiTextField 事务夹具继续使用 10k/100k 项、7 种查询和独立全扫描 oracle，排除模型构建、布局和 PNG。先旧 → 新，再新 → 旧反向复测。最早的 `round5-after` 是 identity 小改前的中间结果，也保留但不作为最终实现结论。

| 十万项操作 | 旧 Java B/次 | 最终新 Java B/次 |
| --- | ---: | ---: |
| Palette 首次全匹配 | 9,356,679 | 1,661,326 |
| Palette 细化 | 336,232 | 80,652 |
| Palette 扩大 | 3,542,125 | 890,160 |
| Palette 清空 | 8,074,776 | 379,416 |
| MultiSelect 首次全匹配 | 2,461,336 | 1,661,302 |
| MultiSelect 清空 | 1,179,424 | 379,392 |

分配降低成立；耗时不是全面改善。默认预热仅 3 对 setter、16 样本，两对十万项时间如下，每格是旧 → 最终新：

| 查询 | 第一对中位 ms | 反向第二对中位 ms |
| --- | ---: | ---: |
| Palette 首次全匹配 | 11.0448 → 22.2419 | 9.9965 → 16.8639 |
| Palette 细化 | 1.7184 → 2.3396 | 1.8406 → 2.2693 |
| Palette 扩大 | 4.0365 → 7.0234 | 4.2493 → 4.6564 |
| Palette 清空 | 4.6340 → 1.7713 | 5.0964 → 1.1343 |
| MultiSelect 首次全匹配 | 7.5028 → 4.8974 | 7.4364 → 6.6045 |
| MultiSelect 扩大 | 2.7608 → 5.1573 | 2.8562 → 3.3507 |

工具增加可选 `queryQaWarmups`（默认仍为 3），另保留 **30 对预热、40 样本**的完整旧 → 新比较：

| 查询 | 旧中位 ms | 新中位 ms | 旧 p95 ms | 新 p95 ms |
| --- | ---: | ---: | ---: | ---: |
| Palette 首次全匹配 | 7.9711 | 4.9603 | 12.5900 | 20.7083 |
| Palette 细化 | 1.7724 | 2.2084 | 2.0327 | 3.1628 |
| Palette 扩大 | 4.1628 | 5.1336 | 5.4230 | 7.5196 |
| Palette 清空 | 4.8172 | 1.4598 | 10.7520 | 1.9339 |
| MultiSelect 首次全匹配 | 5.7041 | 4.1265 | 8.3203 | 19.1412 |

比较依赖预热，不能把短预热退化全部归为随机噪声，也不能只用较好中位掩盖 p95、细化或扩大查询退化。`first-all-match` 指从空查询进入新全匹配约束的同步操作，经过上述预热，不是 JVM 首次冷调用。字节码复核确认 identity 生效、无新增完整 N/K 遍历、焦点退役仍只访问视口行池；不能由此排除新增常数成本或宣称已找到每项耗时的因果解释。

最终第一对、反向第二对和较长预热对各 4 张查询截图严格相同；各组匹配顺序均通过独立 oracle。详见 [COMMAND_PALETTE.md](COMMAND_PALETTE.md)、[MULTI_SELECT.md](MULTI_SELECT.md)。

## 表格选行与滚动矩阵一致性

`UiDataTable.select()` 之前用通用 Actor 转换揭示选中行，无法表示 transform=false 结构组忽略的 scale/rotation，也没有使用真实变换后的完整行高。现在从行四角按实际绘制变换投影到每层 pane viewport，以当前 visualScrollY 换成未滚动内容坐标再执行 scrollTo。先更新内层再计算外层，横向 scrollX 保留。直接 content 的原点/缩放、真实旋转和 smooth requested/visual 差异均覆盖。

新增真实 GL 场景还暴露一处独立旧缺陷：`UiScrollPane.draw()` 无条件应用矩阵，但调用者 `setTransform(false)` 使继承的 `Group.drawChildren()` 再平移一次；后代 `computeTransform()` 跳过该 pane，祖先 culler 又按平移换算，三处坐标不一致。初次回归出现“滚动数值正确、选中背景不可见”，没有通过移动采样区域掩盖失败。

`UiScrollPane.setTransform(boolean)` 现始终保留 true，保证 viewport clipping、子项绘制、后代矩阵及继承 culling 使用同一坐标系。调用 `setTransform(false)` 后 `isTransform()` 会返回 true；这是明确的行为修正。普通内容仍可使用 transform=false 的结构 Group；滚动 pane 自身必须保留矩阵。

两尺寸、明暗主题各 9 个选择场景，共 **36 张真实 GL 回归截图**通过。除专门保留 smooth lag 的一次反射选行外，均用真实 Stage DOWN/HOME 事件；检查预先推导的 scrollY、各层 scrollX，以及 framebuffer 预设区域中相对选前变化且匹配选中背景的像素。覆盖真实/关闭的组变换、原点、旋转、直接 content、嵌套 pane、真实子容器矩阵及向上揭示。

原 48 张宽表 framebuffer 与第四轮逐字节相同，保留上轮可见列剔除的显示结果。变换后整行高于 viewport 时沿用 scrollTo 顶部优先行为；无法保证整行同时可见，也不改变自定义 Actor 画出自身范围或中间裁剪的契约。

## 验证与复现

六模块共 **1,255 项 JVM 测试**，failure/error/skip 为 0：ui 1,200、ui-editor 14、ui-freetype 8、ui-lwjgl3 8、ui-markdown-commonmark 6、ui-svg-batik 19，比第四轮增加 20 项。新增覆盖断行、Unicode 簇、kerning、字形抵达后 owner 排版、复杂选行、目录 hash 碰撞、独立目录、查询回滚、稀疏导航和 pane 裁剪坐标。ui Javadoc、桌面及新增 QA 编译通过。

扩展组件在 900×800、390×844、320×640 各 318 个真实 GL 场景，共 **954 张截图**；manifest 无缺图、交互报告无 FAIL。画廊预览身份、临时编辑、输入会话退役、失焦否决、离屏 actions、字体切换和文件 worker 配置检查通过。三个文本交互探针通过。

最终源码下六类页面、两主题、两尺寸共 **24** 组稳态测量，p95 为 0.2136–3.4098ms。与第四轮截图比较，19 张逐字节相同，另 5 张合计 24 个差异像素，最大通道差 1/255；表格、编辑器和文本控件全部相同。宽表/查询的严格相同与这些完整场景的少量差异是不同夹具，不能合并声称全项目零像素差异。原先一次完整页面测量也保留在 `round5-2026-12-07`，最终结果使用 `round5-final`，不覆盖历史结果。

环境沿用第四轮 JDK 17、D 盘缓存/temp、小堆和串行 Gradle。示例（先按第四轮说明配置环境变量）：

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/line-wrap-performance-qa.gradle :lwjgl3:lineWrapPerformanceQa `
  -PlineWrapLabel=独立名称 -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/startup-performance-qa.gradle :lwjgl3:startupPerformanceQaRepeated `
  -PstartupScene=gallery -PstartupRepeats=3 -PstartupLabel=独立名称 `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain

# 仅诊断启用 JFR；JDK 11+，普通验收保持关闭。
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/startup-performance-qa.gradle :lwjgl3:startupPerformanceQa `
  -PstartupJfr=true -PstartupLabel=独立诊断名称 `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain

.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/query-performance-qa.gradle :lwjgl3:queryPerformanceQa `
  -PqueryQaLabel=独立名称 -PqueryQaWarmups=30 -PqueryQaSamples=40 `
  -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

本次 2ms Java/native sample `.jfc` 由 JDK `jfr configure` 从本机 profile 模板生成；`startupJfrSettings` 可传自定义文件（PowerShell 参数含扩展名时整体加引号）。默认 profile 与高频采样不同，不直接比较样本数。

对照使用预先保存的 `build/round5-baseline/ui-classes` 与 `core-classes`。隔离旧换行器的 `build/round5-line-wrap-baseline` 只含旧 `UiLineBreaker.class`，通过 `lineWrapBaseline` 或 `startupBaseline` 前置；查询使用 `queryBaseline=build/round5-baseline/ui-classes`。clean 会删除历史 class，不能以当前源码重建“旧基线”。表格夹具的新选择回归会揭示旧版缺陷，不能用旧版跑到末尾后宣称整项通过。

主要证据（均位于可清理的 build 目录）：

- `round5-test-summary.json`、`round5-gl-summary.json`、`round5-performance-summary.json`、`round5-wrap-comparison.tsv`、`round5-query-comparison.tsv`
- `round5-targeted-tests.log`、`round5-validation-qa.log`、`round5-final-validation.log`、`round5-final-module-and-profile.log`、`round5-final-full-scenes.log`
- `round5-gl-regression.log` 保留第一次 GL 揭示 nested-pane 缺陷的失败；成功记录见 `round5-final-validation.log`
- `visual-qa/line-wrap-performance/{round5-before,round5-after}/{performance,lines}.tsv`
- `visual-qa/startup-performance/{round5-before,round5-after}/repeat-{001,002,003}/gallery-1440x900/`
- `round5-startup-before.jfr` 与 `visual-qa/startup-performance/round5-profile-after/gallery-1440x900/startup.jfr`
- `visual-qa/query-performance/{round5-before,round5-final-after,round5-repeat-after,round5-repeat-before,round5-warm-before,round5-warm-after}/`
- `visual-qa/table-viewport/round5/{1440x900,390x844}/` 及 `selection-report.txt`
- `round5-table-pixels-*.tsv`、`round5-query*-pixels.tsv`、`round5-startup-pixels-*.tsv`、`round5-final-full-pixels-*.tsv`
- `visual-qa/component-expansion/{900x800,390x844,320x640}/`、`visual-qa/gallery-retention/`
- `visual-qa/full-ui-performance/round5-final/{1440x900,390x844}/`

仍需处理：首次布局余下约 100ms CPU、长段候选前缀测量、首个大查询与扩大查询的响应和尾延迟、字体/Emoji 首次资源准备、上游编辑器行号分配、移动宿主异步文件接入及 Android/iOS 真机与高 DPI/跨屏验证。手机尺寸桌面窗口不替代真实移动设备。
