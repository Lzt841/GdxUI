# 第八轮性能优化：安全区域空闲帧与高 DPI 字体

本轮继续处理启动和桌面/移动端空闲帧开销，并针对高密度屏幕上的动态字体清晰度增加了可控的栅格分辨率。

## 安全区域布局

`UiStage.act()` 原来每一帧都会调用 `updateContentBounds()`。这会重复查询图形尺寸和系统 Insets，进行屏幕到 Stage 的坐标换算，并对 `safe-area-content` 执行 `setBounds()` 与 `validate()`，即使窗口、Insets 和 UI 缩放都没有变化也一样。

现在安全区域使用脏标记和边界比较：只有创建内容容器、窗口 Insets 改变或 UI 缩放改变时才重新计算。边界没有变化时也不会触发布局验证。标准的 `UiApplication.resize()` 路径仍通过 `windowInsetsChanged()` 标记更新；现有 Stage 生命周期和 Insets 回归保持通过。

## 高 DPI 动态字体

FreeType 动态字体的初始栅格尺寸现在根据 `Gdx.graphics.getDensity()` 选择 32、48 或 64 像素，并将异常值和过高密度限制在 32–64 像素范围内。普通桌面密度仍使用 32 像素，高密度设备在较大 UI 字号下可保留更多轮廓细节，减少把低分辨率字形放大后产生的模糊和锯齿。

这个策略只影响通过 `UiFontProvider` 创建的动态字体；便携位图字体和调用方传入的字体集合保持原有尺寸。字体在 Context 创建时读取初始密度，跨显示器动态切换仍需要真实设备验证。

## 验证

- 六个 JVM 模块共 **1,305 项测试通过**，失败、错误和跳过均为 0。
- `UiWindowInsetsTest`、`UiStageInputLifecycleTest` 和 `UiFontsTest` 定向回归通过。
- 空场景实际桌面 GL 启动探针：首帧总耗时 **2.8962 ms**，其中 `glFinish` **1.9249 ms**。
- 组件画廊实际桌面 GL 启动探针：首帧总耗时 **155.5253 ms**，其中首次 `act` **100.5336 ms**、首次 `draw` **53.0969 ms**、`glFinish` **0.8665 ms**。

探针测量的是隐藏窗口中的生命周期和 GPU 完成等待，不等同于窗口合成器呈现时间，也不能替代 Android/iOS 真机、高 DPI 跨屏、输入法组合输入和首次完整资源加载验证。首次大页面布局仍是下一轮的主要优化目标。
