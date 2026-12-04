# 文本热路径性能排查

本轮检查以可重复计数定位开销，未把桌面 FPS 或理论复杂度当作 Android 真机表现。

原实现对静态文本反复执行 `UiFontProvider.supports`。FreeType provider 的实现直接调用 `FreeTypeFontGenerator.hasGlyph`，每字穿过 JNI；测量、绘制、光标测量又分别扫描一遍。`dynamicWidth` 和 `drawDynamic` 还为同一段文字反复创建 `StringBuilder` 和拆分后的字符串、执行 `GlyphLayout`。增量字形队列使用 `Array.removeIndex(0)`，生成每字都移动余下队列；空队列的 `update()` 仍创建两个批处理 Array。

现按字体 face/code point 缓存覆盖范围（包含不支持的结果），按字体缓存已请求的短文本、emoji 检查与生成后的字体 run，宽度及 run 仅在字体 generation 变化时重新生成。各短文本缓存最多 256 条、32,768 个 UTF-16 单位；单条超过 1,024 单位不保留。字体释放和整个字体集合销毁时清空对应缓存。覆盖范围只记录 BMP code point，对应接口现有范围，不持有文档。待生成队列改为 FIFO Queue；批处理 scratch 数组复用；没有待生成任务时直接返回。

`UiLabel` 缓存同一文字、字号、face、generation 的 preferred width。`UiTextArea` 将每可视行的文本、行号和行号 advance 保存在现有可视布局缓存中；最大横向宽度随布局统一计算。行号栏宽度只在位数或 generation 改变时测量。光标视觉行、逻辑行查询均使用缓存索引二分，并在一帧绘制内只查询一次。`TextAreaModel` 的换行索引随文档变化更新，编辑、撤销及重做后的旧索引不会继续使用。

`UiFontHotPathTest` 通过计数 provider 覆盖查询和 `BitmapFontData.getGlyphs` 调用，检查 1,000 次同一文本热查询没有新增 coverage probe 或 GlyphLayout；检查生成字形、字号变化后的正确失效，缓存条数/总字符数/大文本不保留，1,000 次空闲 update，及 2,000 行文本域重复查询不重新测量。`TextAreaModelTest` 增加换行索引在编辑、撤销、重做和尾部空行后的正确性。上述回归已随核心 395 项测试首次通过（`build/ui-performance-regression.log`）；补充长按测试后的核心 404 项复跑也通过，结果见 `ui/build/test-results/test/`。热查询新增 coverage probe 和 GlyphLayout 均为 0。

本轮没有预生成中文字符集合，也没有在后台线程操作 GL。缓存未将密码文本引入新平台接口，但字体层与原先测量调用一样可接触控件传入的显示文本；密码控件应继续传入掩码而非明文。

剩余边界：长文档首次换行/字素测量和动态输入仍需按长度处理；此修复减少稳态冗余，不是完整文档虚拟化。Android 真机仍需结合 Systrace/Perfetto、GPU frame timing 及不同输入法分别测量。
