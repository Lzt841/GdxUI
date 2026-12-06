# 文件选择器目录读取与异步接入

`UiFilePicker` 默认保持原有同步适配器契约：`UiFileSystemAdapter.roots()`、`parent()` 和 `list()` 在 UI 线程调用。自定义适配器可能依赖 UI 状态或平台线程，所以控件不会自动把它们移到工作线程。

慢盘、网络目录或大目录可以显式配置 `readExecutor(...)`。后台准备整次读取的目录条目、大小写搜索元数据、排序、平台位置及面包屑父目录链；下一次 popup `act()` 才提交结果。后台不操作 Scene2D、字体或 GL。后台完成会调用线程安全的 `requestRendering()`，非连续渲染的应用也能收到更新。

桌面示例 `DesktopMain` 已提供应用级双工作线程、有界队列和空闲线程回收，并在创建 `ComponentGallery` 时通过 `fileReadExecutor(...)` 注入。画廊首次创建文件预览、搜索后复用及尺寸断点后重建预览均使用该配置。退出时先关闭画廊中的选择器，再请求停止工作线程，不在渲染线程等待文件访问结束。共享 gallery 与核心控件不依赖 JVM 线程池；Android/iOS/GWT 本轮仍由宿主显式接入，尚未进行真机验证。

```java
// JVM 后端示例。在应用中创建并持有；不要在每次打开/导航时新建线程池。
ThreadPoolExecutor fileReads = new ThreadPoolExecutor(
    2, 2, 30, TimeUnit.SECONDS,
    new ArrayBlockingQueue<Runnable>(8),
    task -> {
        Thread worker = new Thread(task, "gdxui-file-read");
        worker.setDaemon(true);
        return worker;
    },
    new ThreadPoolExecutor.AbortPolicy());
fileReads.allowCoreThreadTimeOut(true);

UiFilePicker picker = new UiFilePicker(ui, new GdxLocalFileSystemAdapter())
    .readExecutor(fileReads::execute);
```

此示例使用 `java.util.concurrent`，适用于支持线程的 JVM 后端，不能直接放进 GWT 共享代码。核心 API 仅依赖 `ReadExecutor.execute(Runnable)`，没有新增线程库依赖。应用需要确认自己的文件适配器允许后台访问；双工作线程还要求它允许并发调用。同一个 UI 上的不同选择器若共用适配器，也需满足此要求。

两个工作线程能让一次旧的阻塞读取与新请求并行。队列有界且使用拒绝策略，避免大量过时请求无限积压；不要使用 `CallerRunsPolicy`，它会把慢读取重新放到 UI 线程。若所有工作线程均被不可中断的文件访问占用，控件无法强行终止它们。平台适配器应为网络访问提供超时，应用需按自己的并发策略配置资源上限。

目录读取中会显示本地化的“正在加载…”，清除旧目录条目，并禁止确认。搜索框、扩展名、隐藏文件选项和保存文件名仍可编辑；读取完成后使用最新筛选条件，保留保存文件名草稿。`isLoading()` 可读取当前 popup 是否在等待读取。读取失败或执行器拒绝任务会显示“无法访问此文件夹”，保持确认禁用；F5 或 `refresh()` 可重试。

每次导航、重新刷新或打开都对应独立的请求身份。新请求、关闭、隐藏、禁用、脱离 Stage 及更换执行器会逻辑取消旧请求。尚未进入适配器的过时任务会直接退出；已在执行的文件调用不能被控件抢占，返回后也不会更新当前 popup。更换 `readExecutor` 会关闭当前 popup，下次打开使用新配置。传入 `null` 可恢复同步模式。

搜索、隐藏文件和扩展名筛选只访问当前快照；位置列表的搜索和收藏项调整也不重复读取平台位置。F5、显式 `refresh()` 和再次打开会重新读取，以便发现目录变化。同步模式也使用相同的快照准备路径并立即提交。

应用退出时先关闭选择器、撤销在用的回调，再停止自有执行器。不要在渲染线程上等待不可中断的目录访问：

```java
picker.close();
fileReads.shutdownNow(); // 请求中断；具体文件系统调用是否响应中断由平台决定。
// 随后按应用正常生命周期释放 Stage 和 UiContext。
```

收藏夹持久化继续沿用原来的 libGDX Preferences，仍在 UI 线程完成；此次异步接入只覆盖目录、位置及父目录读取，不宣称消除所有文件/平台调用。

## GL 回归夹具

`tools/file-picker-async-qa.gradle` 注册 `:lwjgl3:filePickerAsyncQa900`、`filePickerAsyncQa390`、`filePickerAsyncQa320` 和聚合 `filePickerAsyncQa`。可用 `-PfilePickerAsyncQaLabel=名称` 保留独立报告。夹具在实际工作线程用受控 latch 阻塞父目录查询和目录枚举，渲染线程逐帧检查状态并持续 act/draw；验证加载中编辑、确认禁用、主线程提交、最新筛选与保存草稿，以及旧会话仍阻塞时新会话能从另一线程完成。报告和四个状态截图位于 `build/visual-qa/file-picker-async/名称/尺寸/`。

此夹具刻意制造慢读取以验证线程和生命周期，不把受控等待时间当成真实文件系统速度，也不代表移动端真机性能。
