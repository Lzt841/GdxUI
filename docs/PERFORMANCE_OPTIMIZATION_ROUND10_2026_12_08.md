# 第十轮性能优化：Mono 延迟创建与画廊首行分批构建（2026-12-08，未发布）

本轮继续压缩首个可绘帧前的同步工作，重点处理组件画廊和代码预览对字体的隐式依赖。修改保持普通 UI 字体的栅格化、hinting、采样和抗锯齿设置不变；这轮的 Mono 改动只减少未使用字形的启动生成工作。

## Mono 字体启动路径

`FreeTypeUiFontProvider` 为 Mono 字体使用可打印 ASCII 作为启动字形集，并关闭 Mono 的 kerning 探测。JetBrains Mono 不依赖这些 kerning 对，扩展字符仍通过现有增量请求路径生成。真实 FreeType/GL 探针确认了原有 starter 字符的 face/line 指标、`GlyphLayout` 几何和原生像素保持一致；增量字符送达后的像素也保持一致。

`UiFonts` 新增 Mono 就绪查询和 render-thread 延迟创建请求。组件画廊的代码条在 Mono 尚未就绪时使用普通字体测量和绘制，同时排队一次 Mono 创建；下一次 `updateFonts()` 在渲染线程完成创建，避免在画廊构造阶段同步创建一个暂时不可见的字体。

独立探针的 Mono 结果如下：

| 配置 | starter 字符 | 生成中位耗时 | 分配中位数 |
| --- | ---: | ---: | ---: |
| 旧配置 | 277 | 9.1782 ms | 208,872 B |
| 本轮配置 | 225 | 8.5656 ms | 190,496 B |

这组数据来自同一台桌面机器的真实 GL 进程，适合比较本轮实现的相对变化，不能当作所有设备的固定启动预算。

## 画廊首屏分批构建

组件目录仍先筛选完整目录，但首次只创建当前网格的第一行卡片。桌面首行是两张卡片，窄屏首行是一张卡片；页面完成第一次绘制后，接近滚动视口末端时每次追加四张卡片。预览内容仍按可见范围最多创建两个，搜索只命中一个结果时继续立即创建该预览。

这样首帧不会为了不可见目录卡片创建完整的标题、说明、代码条和预览容器。追加路径会使原有滚动和懒预览扫描失效一次，并请求非连续渲染；真实滚动探针遍历到末尾后确认全部目录仍可加载。

## 实际 GL 结果

1440×900、独立 JVM、组件画廊、开启自动滚动的三次结果如下：

| 指标 | 三次样本 | 中位数 |
| --- | --- | ---: |
| `content_build` | 116.7262 / 115.4240 / 113.8506 ms | 115.4240 ms |
| 首次渲染总耗时 | 29.9521 / 29.9191 / 28.8673 ms | 29.9191 ms |
| 首次 `draw` | 17.5921 / 18.1963 / 17.8973 ms | 17.8973 ms |

三次运行的 `gallery_scroll_complete` 都为 `true`，说明分批追加没有截断目录。390×844 的窄屏探针也通过，首个渲染总耗时为 22.5307 ms，目录滚动完整性为 `true`。

启动探针的 backend/context 建立仍可能占约 0.7–0.8 秒，属于 GLFW、窗口和驱动初始化，隐藏窗口的探针不能代表系统合成器显示黑屏的时长。`content_build` 仍约 115 ms，是后续继续拆分页面结构和减少同步布局工作的主要目标。

## 验证

- `gradlew.bat -PdesktopOnly=true test`：六个 desktop-only 测试模块共 **1,327 项通过**，失败、错误和跳过均为 0。
- `gradlew.bat -PdesktopOnly=true :lwjgl3:startupPerformanceQaRepeated -PstartupScene=gallery -PstartupRepeats=3 -PstartupScrollGallery=true`：三次真实 GL 进程通过。
- FreeType starter 性能、指标、kerning、原生像素和 GL 错误探针通过。
- `git diff --check` 通过。

证据目录位于 `build/visual-qa/freetype-starter-performance/round-10/`、`build/visual-qa/startup-performance/round10-row-repeated/` 和 `build/visual-qa/startup-performance/round10-phone/`。这些目录属于本地验证产物，不纳入发布包。

本轮仍未发布新版本；Android/iOS 真机的字体清晰度、窗口合成器黑屏时长和不同 GPU 的纹理上传尾延迟需要后续设备验证。
