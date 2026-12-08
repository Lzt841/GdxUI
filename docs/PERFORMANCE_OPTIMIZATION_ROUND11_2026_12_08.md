# 第十一轮性能与交互边界优化（2026-12-08，未发布）

本轮沿用第十轮的延迟字体和画廊分批策略，继续处理编辑器换行热路径以及紧凑窗口的原生交互边界。

## 编辑器换行测量

`UiFonts` 新增 `monoLineMeasurement`，为已经驻留在 Mono 字体中的单行段落建立一次连续测量游标。`UiTextArea` 在计算每个逻辑行的换行候选时复用该游标，不再为每个候选片段重复创建字符串并调用完整 `BitmapFont` 布局。遇到 Emoji、控制字符、缺字或动态回退字体时仍回到原有精确路径，因此增量字形抵达后的 owner 依赖和重排行为不变。

新增回归覆盖了 provider 和内置位图字体、连续字距、不同候选起止位置以及缩放后的 Mono advance，逐位比较完整子串测量结果。

## 紧凑窗口和分隔组件

`UiNativeResizeBorder` 在触控 inset 大于或等于窗口半宽/半高时，按窗口中线选择唯一的最近边，避免同时返回左右或上下两个方向而被原生窗口适配器拒绝。`UiSplitPane.minimumPaneWidth` 现在拒绝负数、NaN 和无穷大，并对重复设置保持幂等，防止异常值进入比例计算。

## 验证

- `:ui:test`：新增的 `UiLineMeasurementTest`、`UiTextAreaIncrementalLayoutTest`、`UiSplitPaneGestureTest` 和 `UiNativeResizeBorderTest` 全部通过，共 27 个用例。
- `-PdesktopOnly=true test`：完整桌面测试任务通过。
- 高 DPI FreeType/GL 探针在密度 1、1.5、2 下通过，字体 caret、基线、缓存像素和增量字形检查均为 0 失败。
- 1440×900 组件画廊真实 GL 启动探针通过：首帧总渲染约 31.8ms，首帧 draw 约 20.1ms，目录自动滚动完整性为 `true`。
- `git diff --check` 通过。

本轮没有发布新版本。启动探针的 backend/context 初始化和首次内容构造仍受 JVM、GLFW、驱动和文件系统状态影响；隐藏窗口结果不能直接代表系统合成器黑屏时长，也不能替代 Android/iOS 真机上的字体清晰度、纹理上传和输入法验证。
