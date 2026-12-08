# 第九轮性能优化与增量字体光标校准（2026-12-08，未发布）

本轮处理三类确定性问题：公开 `Stage`/`Viewport` 直接变化后安全区域缓存可能失效；动态 CJK 或完全缺字处于等待状态时，绘制预留宽度与输入光标宽度不一致；首次大页面换行仍为每个候选前缀创建字符串并重新测量。

## 安全区域缓存兼容性

`UiStage` 的安全区域缓存现在保存实际投影输入：Viewport 和 Camera 身份、渲染表面尺寸、Viewport 屏幕区域、世界尺寸以及 `Camera.invProjectionView` 矩阵。空闲帧只比较这些轻量快照；直接调用 `Viewport.update`、替换 Viewport、更新 Camera、修改 Insets 或改变 UI scale 后，下一次 `act` 才重新做两个角点转换。应用代码意外改动 `stage.content()` 的 bounds 时，会从缓存矩形恢复，不会再次投影。

新增 10 项 `UiStageContentBoundsTest`，覆盖直接 resize、Viewport/Camera 替换、相机平移/缩放/矩阵变化、Insets、密度和 UI scale，以及 240 个静止帧不重复转换和验证。自定义 `unproject()` 若依赖未反映在公开几何或逆投影矩阵中的隐藏状态，仍需要自行标记或触发 resize。

## 字体光标与增量字形

`UiFonts.caretAdvances` 现在复用动态绘制的占位语义：等待的 CJK 字符保留一个 em，其他不支持字符使用 regular fallback advance，并在占位符前后清除 kerning 状态。这样在字形抵达之前，`UiTextField` 的 caret/selection 位置和实际渲染宽度保持一致；字形抵达后仍按真实字形和 kerning 计算。

新增 `HighDpiFontQaLauncher`，在真实 FreeType/GL 环境模拟 density 1、1.5、2，覆盖 regular/medium/mono、13/16/24 号字、fontScale 1/1.6/2、CJK 增量加载前后、编辑器复用 CJK 区域和 1,200 字形资源增长。全部检查通过，未产生 GL 错误；CJK 资源增长后的唯一 RGBA atlas 约为 20/24/32 MiB（32/48/64px），因此更高栅格分辨率会增加显存占用。

## 段落换行候选复用

对没有 Emoji、控制字符、代理项、缺字或动态 CJK fallback 的单字体段落，`UiFonts.lineMeasurement` 为本次换行建立一个临时测量游标。候选 end 递增时复用已经累计的 pen 和 kerning；换行起点改变或候选回退时重置，保持原有行首 kerning 和浮点运算顺序。复杂文本仍使用原有精确路径。

`UiLineMeasurementTest` 覆盖 provider/位图字体、32/48/64 栅格、13.37/16/24 号字、字体缩放、kerning、候选回退、Emoji/CJK/缺字拒绝和 owner-scoped 重排。真实 FreeType 换行夹具对 76 组语料逐 UTF-16 结果比较，`lines.tsv` 前后哈希相同。英文长段落（427 UTF-16 字符，宽度 144）中位耗时由 0.7397/0.7191 ms 降至 0.0832/0.0821 ms，Java 分配由约 40 KB 降至约 12.5 KB；CJK 和 Emoji 路径继续保留原精确行为。

## 首帧复测

组件画廊独立 JVM 串行三次复测，保存所有样本，不作冷缓存或系统调度归因。与上一轮同夹具相比，首次 `Stage.act` 中位数由 109.6295 ms 降至 24.4913 ms，首帧总 wall 中位数由 138.7906 ms 降至 61.4075 ms；`content_build` 仍约 130–142 ms，首个 `draw` 约 31–41 ms。这表明换行候选是首个 act 的主要可优化部分之一，但不能据此宣称启动黑屏、窗口合成或所有设备都已解决。

完整 JVM 回归：六个 desktop-only 模块 **1,326 项测试通过，失败、错误和跳过均为 0**。新探针和证据保存在 `build/visual-qa/high-dpi-font/round9-after-caret/`、`build/visual-qa/line-wrap-performance/round9-{before,after}/` 与 `build/visual-qa/startup-performance/round9-{before,after}/`。

本轮仍未发布新版本；v1.3.0 标签和 release 保持不变。Android/iOS 真机、跨显示器 density 动态切换、输入法组合输入和真实窗口合成器仍需后续验证。
