# 第十三轮：混排字体的绘制批次与代码编辑器的行号分配

`UiFonts` 现在让 FreeType 提供器把普通体和对应的 CJK 后备字体放在同一个图集中。普通体和 CJK 仍分别决定字形、字距和基线；当两个字形位于同一纹理页时，SpriteBatch 可以按原顺序合并绘制。没有改变字号、hinting、灰度、过滤方式、Emoji 图集或预加载的字集。页满后追加新页，不移动已缓存的字形。

每个 `UiFonts` 只与自己的普通体共享；另外的窗口、字号或独立编辑器不会意外成为同一图集的所有者。最后一个所有者释放纹理。未实现新接口方法的字体提供器仍通过原有的 `create(CJK, size)` 创建后备字体。

## 桌面：什么时候能减少绘制

同一份 GdxUI 和测试程序，仅替换 `ui-freetype`。Windows 11、JDK 17、GTX 1050 Ti；每个页面预热并等待字形与 Emoji 队列稳定后采样 240 帧。以下是参考帧的 GL 计数，亮暗主题结果相同：

| 场景 | 窗口 | 绘制调用 / 纹理绑定：独立页 → 共享页 | 顶点数（前后一致） |
| --- | --- | ---: | ---: |
| 2,000 行、8 列的中英混排表格 | 1440×900 | 346 → 42 | 24,498 |
| 同一张表格 | 390×844 | 40 → 40 | 10,968 |
| 文本、Emoji 与输入控件 | 1440×900 | 324 → 228 | 30,288 |
| 同一组文本控件 | 390×844 | 228 → 38 | 27,528 |

窄屏表格保留自然列宽和横向滚动，可见的省略文本没有产生同样的字体切换。桌面浅色表格整帧中位数为 3.02 → 1.39 ms，p95 为 5.49 → 2.64 ms；窄屏浅色表格中位数为 1.90 → 2.06 ms。六种页面的[完整 48 行测量](measurements/round13-full-ui.tsv)包含绘制提交、驱动等待和整帧时间。上述批次变化在两次对照中都出现；毫秒数受运行环境影响，不能直接换算成普遍的 FPS 改善。

24 组整页截图中有 21 组逐像素相同，包括全部表格和文本控件。另三组都是组件画廊，分别有 1、5、38 个像素的最大通道差为 1（满值 255）。[逐图差异记录](measurements/round13-framebuffers.tsv)同时包含整页、字体密度和独立编辑器实验的 98 组对照。

## 字体清晰度与资源

使用实际 FreeType 与 OpenGL，在 1.0、1.5、2.0 三档模拟密度下，分别检查增量字形交付前后、字体缩放和页面扩容。验证包括普通体、中等字重、等宽字体的度量、光标位置、字形基线，以及缓存文字与原生字体绘制的像素对照。另用两个字体集合按相反顺序释放普通体和后备体，检查仍在使用的纹理可以继续生成字形，最后一个所有者释放 GL 纹理。

在普通体、中等字重、等宽三种拉丁字体均已使用的夹具里，交付最初的中文后，三档密度的独立纹理页都从 4 减少到 3，少一张 1024×1024 RGBA8888 页（4 MiB）。再请求 1,200 个 CJK 码位，三档的页数分别是 5 → 4、6 → 5、8 → 8。[资源计数和累计生成时间](measurements/round13-font-resources.tsv)只按纹理页计算 RGBA 容量，不代表进程总内存；批次优化也没有消除首次字形栅格化的耗时。

扩到多页后再次混排新拉丁字形和后续页的中文，三档密度的 117 行度量记录与独立页版本仍逐字节一致。字体夹具的 42 组截图中 40 组完全相同；另外两组是同一处 1.6 倍文字缩放在缓存和原生路径的截图，各有 4 个像素的最大通道差为 1。这验证了采样结果与布局的一致性，不替代真机上的主观清晰度检查。

## Android 与桌面共用的混排回归

两种后端在 256×180 的实际帧缓冲中分别绘制三行 `A中B文A`。先使用接口的默认后备字体创建方法，再使用共享图集；保持字体文件、字号、绘制顺序、后端和输入不变。比较完整的 RGBA 像素，还检查确有文字像素，防止把两张空图判为相同。

| 运行环境 | 绘制调用 | 纹理绑定 | 顶点 | 最大像素通道差 |
| --- | ---: | ---: | ---: | ---: |
| 桌面 LWJGL / GTX 1050 Ti | 13 → 1 | 13 → 1 | 90 → 90 | 0 |
| Android API 36 x86_64 模拟器 / SwiftShader EGL | 13 → 1 | 13 → 1 | 90 → 90 | 0 |

这里逐像素对照的是**同一后端**的两种图集布局。不同平台的屏幕密度不同。Android 结果来自实际运行测试 APK，不将模拟器时间作为物理手机帧率。

Android 的综合压力测试原先在一个 GL 回调里执行四种配置，共用 240 秒超时。首次执行超时后，Activity 进入暂停时仍在等待渲染线程。本轮改为每种主题和字号组合单独提交到 GL 线程，保留每项 120 帧的工作量与断言。复跑 `AndroidUiPerformanceTest` 四项均通过：长按、混排字体、滚动裁剪，以及文字/图表/大表格。在四种配置下，多行输入框局部编辑均只重测 3 行，全量排版重测 384 行，光标与选区截图一致。六个桌面模块的 1,357 项 JVM 测试通过，失败、错误、跳过均为 0。

## 独立实验：编辑器行号

项目实际依赖仍是 `com.github.Lzt841:gdx-code-editor:v1.5.2`。稳定帧中的临时字符串位于这个依赖内部：在绘制每个可见行号和测量行号栏宽度时，会重复将相同的整数转为字符串。[上游补丁](../tools/upstream/gdx-code-editor-gutter-labels.patch)给每个编辑器按需保留最多 256 个行号和一个总行数字符串；字号、字体和样式仍参与实时测量。碰到相同缓存槽会比较实际行号并替换，文档变大不会让缓存无限增长。补丁只在显式指定源文件的 QA 进程中生效，不随 GdxUI 库或示例打包。

| 每帧渲染线程平均分配（字节） | v1.5.2 发布 JAR | 同版本源码加补丁 |
| --- | ---: | ---: |
| 1440×900 浅色 | 9,880 | 46 |
| 1440×900 暗色 | 9,793 | 7 |
| 390×844 浅色 | 9,158 | 37 |
| 390×844 暗色 | 9,083 | 11 |

每组在 4,000 行代码的文档中采样 240 帧。桌面和窄屏的绘制调用分别保持为 17 和 13。两种尺寸、两套主题各对照 8 张实际截图：静止、跨 99/100、相隔 256 行的缓存槽碰撞、返回原位置、跨 999/1000、缩放、隐藏行号和缩短文档。32 组逐像素一致。[原始分配与帧时间](measurements/round13-editor.tsv)包含缩小后的分配仍非零的情况。此结果不能算作默认版本的编辑器性能改进。

## 复现

从 [v1.4.1 libraries ZIP](https://github.com/Lzt841/GdxUI/releases/tag/v1.4.1) 取出 `com/github/Lzt841/GdxUI/ui-freetype/v1.4.1/ui-freetype-v1.4.1.jar`，SHA-256 为 `1d740092b5a73e0bd0757c7d2ecb7670ed0f0d4eafc9093c37fe2b87d53e7a09`。以下 PowerShell 在 GdxUI 根目录执行，`$ft` 指向解压出的文件：

```powershell
$ft = (Resolve-Path 'com/github/Lzt841/GdxUI/ui-freetype/v1.4.1/ui-freetype-v1.4.1.jar').Path
$base = @('-PdesktopOnly=true', '--max-workers=1', '-I', 'tools/performance-verification.gradle')
$full = @('-I', 'tools/full-ui-performance-qa.gradle', ':lwjgl3:fullUiPerformanceQa1440', ':lwjgl3:fullUiPerformanceQa390')
$dpi = @('-I', 'tools/high-dpi-font-qa.gradle', ':lwjgl3:highDpiFontQa')
.\gradlew.bat @base @full @dpi "-PperformanceFontBaseline=$ft" "-PhighDpiFontBaseline=$ft" -PperformanceLabel=separate -PhighDpiFontLabel=separate
.\gradlew.bat @base @full @dpi -PperformanceLabel=shared -PhighDpiFontLabel=shared
.\gradlew.bat @base -I tools/hot-path-performance-qa.gradle test :lwjgl3:hotPathPerformanceQa
```

在单个已连接的 Android 设备或模拟器上验证混排：

```powershell
.\gradlew.bat :android:assembleDebug :android:assembleDebugAndroidTest
adb install -r -t android/build/outputs/apk/debug/android-debug.apk
adb install -r -t android/build/outputs/apk/androidTest/debug/android-debug-androidTest.apk
adb shell am instrument -w -e class 'com.lzt841.ui.android.AndroidUiPerformanceTest#testMixedFontAtlasBatching' com.lzt841.ui.test/android.test.InstrumentationTestRunner
adb pull /sdcard/Android/data/com.lzt841.ui/files/ui-font-atlas build/android-font-atlas
```

行号实验使用同一套框架和同一版编辑器的其余类，只有候选组的 `CodeEditor.java` 单独编译并放在测试类路径首位。QA 会核对实际载入的类，并将路径写入 `environment.txt`。

```powershell
git clone --depth 1 --branch v1.5.2 https://github.com/Lzt841/gdx-code-editor.git build/editor-v152
$patch = (Resolve-Path 'tools/upstream/gdx-code-editor-gutter-labels.patch').Path
git -C build/editor-v152 apply --check $patch
git -C build/editor-v152 apply $patch
$source = (Resolve-Path 'build/editor-v152/core/src/main/java/com/lzt841/editor/CodeEditor.java').Path
$editor = @('-PperformanceScenes=editor', '-PperformanceGutterChecks=true')
.\gradlew.bat @base @full @editor -PperformanceLabel=published
.\gradlew.bat @base @full @editor "-PperformanceEditorSource=$source" -PperformanceLabel=candidate
foreach ($size in '1440x900','390x844') {
    $reports = 'build/visual-qa/full-ui-performance'
    java -cp build/classes/full-ui-performance-qa PerformanceFrameCompare "$reports/published/$size" "$reports/candidate/$size" "build/editor-pixels-$size.tsv" strict
    if ($LASTEXITCODE) { throw "Editor framebuffer difference: $size" }
}
```
