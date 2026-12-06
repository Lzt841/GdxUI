# Emoji 驻留与资源诊断

`UiEmojiRenderer` 正常使用随库提供的 4,025 条索引和 24 页图集，按首次使用加载页面；没有修改页面尺寸、UV、采样参数或字体渲染设置。

索引之外的未知序列过去按完整 cluster 永久保留一个 Entry，并为每个序列生成独立的 96×96 纹理。原有程序绘图实际上只有 20 种不同像素外观，包括普通图案、心形、两种手势、三种旗帜色调和六种脸部图案。现在按这 20 种原有外观共享纹理。ZWJ、tag 和其他后缀对原有程序图案没有影响，因此不会因不同后缀而继续创建纹理。

完整 cluster 查找使用最多 512 项的访问顺序 LRU，每个键最多保留 128 个 UTF-16 单位。更长的序列仍可绘制，但不进入查找缓存。图集索引对应的 region 按索引项保存，查找淘汰不会重建已有 region 或增加 `generation()`；共享程序图案同样不会因查找淘汰而重建或增加资源版本。

应用可继续通过 `gdxui/emoji/72x72/<code-point-key>.png` 提供图集外资源，包含既有 VS16 文件名回退规则。这些图片优先于程序图案，使用原有 mipmap 和过滤方式。独立图片由所属查找项持有，淘汰前先调用传入的 `Batch.flush()`，然后释放纹理，保证先前待提交的顶点仍可正常绘制。程序纹理和图集纹理均由独立池持有，不随 cluster LRU 淘汰。超长序列的独立图片在当次绘制 flush 后释放。

默认图集页面上界仍由打包资源决定，最多 24 页。程序纹理最多 20 张。独立图片最多缓存 512 张，另可能存在一次超长序列绘制的临时图片；其尺寸由应用资源决定，因此**数量上限不是固定字节预算**。使用超过缓存工作集的大量自定义图片可能重新读取和上传；缓存之外的未知序列也可能重复检查外置文件是否存在。该策略约束驻留，不承诺任意工作负载的耗时下降，也没有移走首次 PNG 解码与 GL 上传。

可在 GL 线程按需读取不可变快照：

```java
UiEmojiRenderer.ResourceStats stats = ui.fonts().emoji().getResourceStats();
int pages = stats.atlasPages;
int procedural = stats.fallbackTextures;
int external = stats.standaloneTextures;
long estimatedBytes = stats.estimatedTextureBytes;
```

快照包含查找项、atlas 页面、独立图片、程序纹理的当前及峰值数量，以及纹理总数与其峰值。字节估计按 RGBA8888 逐 mip 层累加，包含程序纹理和外置图片创建的 mipmap；不含 CPU 图片、索引、驱动对象或其他后端副本，**不属于实测 VRAM**。按既有尺寸，24 个完整图集页基础纹理估计为 96 MiB，20 个程序图案包含 mip 层合计估计为 982,880 字节。

`dispose()` 可重复调用，释放所有拥有的纹理并清空当前驻留；峰值保留供事后诊断。关闭后的 `draw()` 保留 advance 返回值，不再分配查找项或纹理。应用仍应在所属 GL 线程关闭 renderer / `UiFonts`，并在此之前提交自身的待绘制批次。

`tools/emoji-residency-qa.gradle` 提供真实桌面 GL 检查：

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/emoji-residency-qa.gradle :lwjgl3:emojiResidencyQa `
  -PemojiResidencyLabel=round4 -PdesktopOnly=true --offline --max-workers=1 --console=plain
```

工具逐像素检查 3,270 个原程序栅格与 20 类的对应关系，并对完整 20 类原生纹理绘制与共享绘制做 framebuffer 字节比较；再施加 12,000 个不同未知序列和超长序列，确认资源和版本稳定。另遍历全部 4,025 条图集 key 两次，验证 24 页共享和 region 复用；使用 1,200 个模拟外置图片、VS16 别名与超长序列验证所有权、LRU 上界、每次 GL 删除前的 flush 和幂等关闭。报告与 PNG 保存于可清理的 `build/visual-qa/emoji-residency/<label>/`。工具通过代表这些检查成立，不是移动端真机性能或任意资源的像素保证。
