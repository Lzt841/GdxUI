# GdxUI 1.4.0 发布验收

版本：`1.4.0`，JitPack 标签坐标使用 `v1.4.0`。本版本继续完善字体、首屏构建、文本测量、紧凑窗口 resize 和分隔组件交互，并保留 1.3.0 的 Android 系统返回键与异步资源能力。

## 本版本变更

- Mono 字体改为渲染线程更新路径按需创建，starter 字符集收缩到可打印 ASCII，并保持已有文本的字距、kerning 和像素结果。
- Component Gallery 首帧只创建首个可见行，后续卡片按视口接近末端时分批追加；代码预览在 Mono 尚未就绪时使用普通字体测量和绘制。
- `UiTextArea` 换行复用连续 Mono 测量游标，减少重复 substring 和完整布局创建，同时保留动态字形、Emoji、控制字符和 kerning 回退路径。
- 高 DPI/FreeType 增量字形下的 caret 与绘制 advance 对齐；紧凑窗口 resize 命中只选择一个有效边；分隔窗格最小宽度拒绝负数、NaN 和无穷大。
- 新增第十、十一轮性能和交互边界记录，覆盖首屏批构建、FreeType 字形测量、滚动画廊和边界输入回归。

## 验证结果

- 完整 `desktopOnly` Gradle 测试通过：

  ```powershell
  .\gradlew.bat -PdesktopOnly=true test --offline --max-workers=1 --console=plain
  ```

- 本地九模块发布通过：

  ```powershell
  .\gradlew.bat publishToMavenLocal -PlibraryOnly=true `
    '-Pgroup=com.github.Lzt841.GdxUI' '-Pversion=v1.4.0' `
    --console=plain --max-workers=1
  ```

- 独立 desktop/iOS/Android 消费者验证通过，解析全部九个模块并检查 18 个 sources/Javadoc 附件：

  ```powershell
  .\gradlew.bat -p tools/release-consumer verifyReleaseConsumer `
    '-PreleaseVersion=v1.4.0' `
    '-PpublicationRepository=C:/Users/liaozitao/.m2/repository' `
    --console=plain --max-workers=1
  ```

- 高 DPI FreeType/GL 探针已覆盖 density `1.0 / 1.5 / 2.0`、字号和 font scale 组合；caret、基线、缓存像素、增量 glyph 和 GL 错误检查通过。
- 1440×900 真实 GL 启动探针完成画廊完整滚动，`gallery_scroll_complete=true`；首帧总渲染约 `31.84 ms`，首帧 draw 约 `20.07 ms`。这些数据不代表所有桌面合成器或移动设备的黑屏时间。

Android/iOS 真机、跨显示器 density 动态切换、输入法组合输入和不同 GPU 的首屏纹理上传仍需在目标设备上继续验收。
