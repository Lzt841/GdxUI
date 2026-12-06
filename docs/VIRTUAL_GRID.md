# UiVirtualGrid：可复用的二维资源网格

`UiVirtualGrid<T>` 自 `v1.2.0` 起在核心 `:ui` 提供。它使用现有 `UiScrollPane` 的裁剪、滚轮和手势路由，仅为视口附近的资源卡片创建真实 Actor。固定行高，列数可固定或按可用宽度调整。

```java
UiVirtualGrid<Asset> grid = new UiVirtualGrid<Asset>(ui, 72,
    () -> new UiButton(ui, "", UiButton.Variant.SECONDARY),
    (actor, asset) -> {
        UiButton button = (UiButton)actor;
        button.setText(asset.getName());
        button.onClick(() -> openAsset(asset));
    })
    .autoColumns(140).gap(8).overscan(2)
    .items(assets);

container.add(grid).grow().minSize(0);
grid.scrollToIndex(50000, true);
```

构造参数为逻辑 `cellHeight`、无父级的可复用 Actor 工厂和完整绑定器。工厂不能返回已挂载或共享 Actor。绑定器应设置当前记录的全部显示及操作状态，不应把业务值只存储在池中的 Actor 上。`items(List)` 复制不可修改的成员快照，条目对象仍由应用持有；修改条目后调用 `refresh()`。替换/刷新数据前释放焦点，焦点失去被否决时拒绝操作并保留原数据。

`.columns(n)` 固定列数，`.autoColumns(minimumWidth)` 按实际可用宽度选择至少一列。滚动条需要空间时预留其宽度。默认最小列宽为 160。单元格高度与自动最小列宽使用 `spacingScale * max(1,fontScaleMultiplier)` 缩放，间距只使用 spacing scale。固定列数在极窄区域仍保留配置并压缩单元格；组件不会根据子项首选/最小尺寸重新测量或增加行高。

`gap(horizontal,vertical)` 是卡片间空隙，末行之后没有尾部间距。`overscan(n)` 指视口上下各预留的完整行数。`scrollToIndex(index[,center])` 立即定位项目所在行，取消原惯性滚动。滚轮和拖动由现有 `UiScrollPane` 处理，不另建输入路由；网格不抢占内部编辑器的箭头键。

列数、字号或间距变化时，以原顶部项目为锚重排并保留行内滚动比例。持有键盘/滚动焦点的单元格即使离屏也不会被改绑到另一条记录；最多增加两个焦点单元格。焦点项的 Actor 身份在响应式列数改变时保持。失焦后可回收并重新绑定。回收前取消按压/滚动，恢复密码遮罩，关闭并失效旧原生编辑会话；延迟的 IME 回调不能写入新项目。子编辑器的撤销历史或其他业务状态仍应由绑定器明确恢复。

性能诊断：

| API | 含义 |
| --- | --- |
| `getColumnCount/getRowCount` | 当前列数与数据行数 |
| `getCellWidth/getEffectiveCellHeight` | 实际固定单元格尺寸 |
| `getFirstVisibleIndex/getLastVisibleIndex` | 真正可见的首末项目，不含 overscan 和持焦固定项；无可见项目为 -1 |
| `getFirstVisibleRow/getLastVisibleRow` | 真正可见数据行，纯间隙视口为 -1 |
| `getRenderedCellCount` | 视口和 overscan 绑定数 |
| `getInstantiatedCellCount` | 当前池大小，包含闲置与持焦项 |
| `getCreatedCellCount/getBindCount` | 累计工厂调用与成功绑定次数 |
| `getLayoutCount/getCellLayoutCount` | 外层布局和卡片放置次数 |
| `getCell(index)` | 当前绑定控件或 null；不能当作永久项目 ID |

稳定帧不创建、绑定或重新放置卡片；按像素滚动仍需视口裁剪和绘制，但未跨行且焦点不变时复用池绑定。数据快照占用 O(N) 内存；Actor 数量取决于视口、列数、overscan 与焦点。它不提供任意高度瀑布流、自动选中、资源加载/销毁或资源缓存。卡片图片和网络资源由应用管理。

全部调用位于渲染线程。Scene2D 使用 float 坐标，极大内容范围会降低末端像素精度；范围溢出时抛出异常，应用应采用分页或分段数据。所有平台复用核心实现；桌面窄窗口验证不代表移动真机键盘/触摸验证。宿主暂停整个子树时应先显式隐藏网格，以即时退役原生会话。

画廊“虚拟网格”使用 10000 条资源，提供首项/中间/末项跳转，并显示列数和实际卡片池大小，名称 `demo-virtual-grid`。专项测试 `UiVirtualGridTest`；实际桌面 GL/Stage 夹具使用 100000 条资源。更多命令见 [COMPONENT_EXPANSION.md](COMPONENT_EXPANSION.md)。
