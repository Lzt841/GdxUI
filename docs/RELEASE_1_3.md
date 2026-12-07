# GdxUI 1.3.0 发布验收

版本：`1.3.0`，JitPack 标签坐标使用 `v1.3.0`。本版本在 1.2.0 基础上加入 Android 系统返回键路由、应用返回动作和 Showcase 页面历史，延迟加载未使用字体和 Emoji 页，修复窗口/分隔交互及编辑器 IME 坐标。详细变更见 [CHANGELOG](../CHANGELOG.md)，发布流程见 [RELEASING](RELEASING.md)。

## 功能范围

- `UiStage.back()` 按从上到下的顺序处理可见返回处理器、遗留 overlay、原生文本输入会话，最后调用应用注册的 `onBack(BooleanSupplier)`。
- `UiAndroidBackHandler` 保留当前 libGDX 输入链与 BACK catch 状态；Android predictive-back 回调从 Android UI 线程进入后先转到 Stage 创建线程。未处理的返回动作使用 Android UI 线程的 Activity 回退或应用提供的回调。
- Android Showcase 安装并释放返回桥接，画廊按最多 32 项记录页面历史；系统返回先退回上一个画廊页，历史耗尽后才离开 Activity。
- Emoji 图集索引使用单次字符扫描和预设容量 Map，取消逐行正则数组及中间 Map 复制，并拒绝整数/坐标溢出。
- UI 所有的 Emoji 首次绘制复用已上传的 UI 白像素显示一 em 占位，worker 读取索引与解码 PNG，render/GL 线程按 CJK 共用页预算上传就绪纹理；每个 renderer 最多一个解码/就绪资源，销毁不等待 worker，晚到 Pixmap 自动释放，非连续渲染等待时不忙轮询。缺失页、超长序列和加载失败保留 fallback/重试路径。纹理保持 managed；直接创建的 renderer 与 GWT executor 模拟保持同步行为。
- medium/mono 首次使用创建，继承便携模式已加载的中文页；修复独立等宽字体重复叠加中文 yoffset，并阻止已销毁集合创建新字体。
- 窗口通过尺寸变化回调统一更新内容，保持最小化/恢复和直接设置尺寸即时有效，重复位置/尺寸不重复布局。分隔条不截获子编辑器方向键，隐藏/禁用/脱离父节点时释放拖动。
- 原生 resize 命中边宽拒绝非有限值，编辑器给原生 IME 上报的矩形不再偏到下一行；Stage 销毁后排队中的返回回调不再触达应用。
- 不改变现有字体栅格大小、hinting、gamma、过滤或抗锯齿参数。不同设备的字体清晰度仍需单独验收。
- 便携中文页加载失败后保留队列，空文本/透明操作不创建延迟字体，新增编辑器字体只复制自身缺少的 CJK glyph。多行选区的换行边界不再多画高亮，右键菜单只保留所属输入框选区，TextArea 高度改变复用行几何。

## 已复核的历史问题

2026-12-06 审计中的普通祖先隐藏后旧 IME、TextArea 监听器异常回滚、TreeView 异常恢复、目录搜索快照、宽表行缓存和 Emoji key 识别问题，在当前代码及已有回归中已修复。嵌套换行首次高度问题在当前测试与相同结构探针中无法复现：首次与最终高度均为 76；旧记录中的 38→76 未找到可重复的当前构建路径。复核表见 [项目审计](PROJECT_AUDIT_2026_12_06.md#2026-12-07-状态复核)。

## 验证结果

- 六个 JVM 模块完整测试 **1,304 项通过，0 失败、错误或跳过**：ui 1,248、ui-editor 15、ui-freetype 8、ui-markdown-commonmark 6、ui-svg-batik 19、ui-lwjgl3 8。
- `:core:compileJava`、`:android:assembleDebug`、`:android:assembleDebugAndroidTest` 和 `:ui-android:assembleDebugAndroidTest` 均通过。Instrumentation APK 已构建，但当前环境没有 `adb` 命令或已连接设备，不能将编译结果写成设备测试通过。
- Android instrumentation 的系统回调实际运行结果：当前工作环境未发现 `adb` 命令或已连接设备；仅有 instrumentation 源码和 APK 构建不能代表设备运行通过。
- Emoji 索引解析对比：80 组交替顺序的暖态解析中，旧解析器中位 8.6710 ms、p95 12.6459 ms、每次分配 4,917,816 B；新解析器中位 2.8860 ms、p95 5.2930 ms、每次分配 436,168 B。4,025 条键及页/坐标完全一致。报告：`build/performance/emoji-index/performance.tsv`。
- 只改解析器的同步路径三次真实 GL 首次 Emoji draw 中位由 58.7356 ms 变为 67.7974 ms，没有首帧收益证据。随后延迟资源路径的三次首个 draw 为 1.4583/1.9345/1.6892 ms，首帧零 Emoji 纹理，后续每帧最多加载一张、最终三张真实页且队列为空。后续最大帧仍有 124.9296/25.35/21.42 ms，不能称为消除了卡顿。首帧占位与完整资源的时间不同，详见 [第六轮报告](PERFORMANCE_OPTIMIZATION_ROUND6_2026_12_07.md)。
- 真实 GL 字体依赖回归通过：已加载中文页被晚创建的 medium/mono 共享；独立编辑器基线不重复调整；缓存和原生绘制像素一致；atlas 追加页后旧像素不变。
- 第七轮后台解码真实 GL 复核通过：atlas/单图/fallback 的最终像素与同步路径完全一致，渲染线程 Emoji 文件查找数为零，GL 只由原线程调用，纹理受预算控制并保留 managed 生命周期，解码像素上传后释放。三次资源更新最大值为 5.8309/5.4205/5.1014 ms；同夹具基线为 163.2602/29.7931/123.0166 ms。整帧仍有 GL 等待长尾，不能宣称已消除卡顿；时序、完整内容和测量限制见 [第七轮报告](PERFORMANCE_OPTIMIZATION_ROUND7_2026_12_08.md)。
- 发行 JAR 在空目录完成真实 `DesktopMain` 120 帧，以及 320×640 下全部 318 个组件场景。资源和应用类只从发行 JAR 获取。
- 九库 `build publishToMavenLocal`、Android 库 lint、instrumentation APK 构建通过。本地 Maven 审计 45 个文件全部通过；独立消费者以 `--rerun-tasks` 重编译 desktop/Android/iOS，解析九模块与全部 18 个 sources/Javadoc 附件。Android 文档外链 package-list 下载有警告，但附件生成及内容审计通过。
- GitHub 主分支 CI、标签 CI、GitHub Release、远程 9 模块/45 产物审计、独立 JitPack 消费工程和 SHA-256 附件核验：待发布后补录。`v1.2.0` 标签与发布资产保持不变。

本地编译或测试通过只说明对应本机任务成功；GitHub 与 JitPack 项只有实际远程结果返回后才更新为成功。

## 未关闭事项

- Emoji atlas PNG 解码已移入 worker，GL 上传仍在渲染线程；真实 GL 等待仍有 78–127 ms 观测长尾，首次大查询也仍同步执行。首帧占位或资源更新收益不能代表整个首屏、查询或 Android 帧时间都已改善。GWT executor 保留 libGDX 同步模拟。
- Android/iOS 真机、不同输入法、高 DPI 和跨显示器字体质量仍需实际设备覆盖。桌面窄窗口和 Android APK 构建不能替代这些验证。
- libGDX 1.14 上游事件 listener 抛异常后的内部迭代器收尾不在本版本修改范围内；控件恢复自身状态并传播异常的行为以对应单测为准。
