import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.svg.SvgTextureCache;
import com.lzt841.gdxui.svg.UiSvgImage;
import com.lzt841.gdxui.svg.batik.BatikSvgRasterizer;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiPanel;

/** Deterministic rendering samples; deliberately uses hidden GL framebuffer output. */
public final class MarkdownSvgQaLauncher extends UiApplication {
    private final String output;
    private MarkdownView document;
    private SvgTextureCache cache, middleFrameCache;
    private int frame;

    private MarkdownSvgQaLauncher(String output) { this.output = output; }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI Markdown + SVG framebuffer QA");
        config.setWindowedMode(1440, 1020);
        config.setDecorated(false);
        config.setInitialVisible(false);
        config.setHdpiMode(com.badlogic.gdx.graphics.glutils.HdpiMode.Pixels);
        config.useVsync(false);
        config.setForegroundFPS(60);
        new Lwjgl3Application(new MarkdownSvgQaLauncher(args.length == 0
            ? "../build/visual-qa/markdown-svg" : args[0]), config);
    }

    @Override protected void build(UiContext ui, UiStage stage) {
        ui.setReducedMotion(true);
        ui.setTheme(UiTheme.light());
        final BatikSvgRasterizer rasterizer = new BatikSvgRasterizer();
        cache = new SvgTextureCache(rasterizer);
        middleFrameCache = new SvgTextureCache((svg, width, height) -> rasterizer.rasterize(svg, width, height, 1f));

        Table root = new Table();
        root.setFillParent(true);
        root.pad(28);
        root.add(new UiLabel(ui, "Markdown & SVG · actual GL framebuffer", 25).medium()).left().colspan(2).padBottom(8);
        root.row();
        root.add(new UiLabel(ui, "Cached document layout, hard breaks, CJK text, tables, paths, gradients, clipping and SMIL snapshots", 13))
            .left().colspan(2).padBottom(24);
        root.row();

        UiPanel markdownPanel = new UiPanel(ui).radius(12);
        markdownPanel.pad(16);
        document = new MarkdownView(ui, sample());
        markdownPanel.add(document).grow();
        root.add(markdownPanel).grow().minWidth(0).padRight(22);

        Table right = new Table();
        UiPanel svgPanel = new UiPanel(ui).radius(12);
        svgPanel.pad(20);
        svgPanel.add(new UiLabel(ui, "SVG document raster", 17).medium()).left().growX().padBottom(14);
        svgPanel.row();
        svgPanel.add(new UiSvgImage(cache, drawing())).size(370, 300);
        svgPanel.row();
        svgPanel.add(new UiLabel(ui, "Paths · gradients · transforms · clipping", 11)).left().padTop(12);
        right.add(svgPanel).growX();
        right.row();

        UiPanel animationPanel = new UiPanel(ui).radius(12);
        animationPanel.pad(20);
        animationPanel.add(new UiLabel(ui, "SMIL timeline snapshots", 17).medium()).left().growX().padBottom(13);
        animationPanel.row();
        animationPanel.add(new UiLabel(ui, "t = 0.0 s", 12)).left().padBottom(8);
        animationPanel.row();
        animationPanel.add(new UiSvgImage(cache, animation())).size(370, 70);
        animationPanel.row();
        animationPanel.add(new UiLabel(ui, "t = 1.0 s", 12)).left().padTop(15).padBottom(8);
        animationPanel.row();
        animationPanel.add(new UiSvgImage(middleFrameCache, animation())).size(370, 70);
        animationPanel.row();
        animationPanel.add(new UiLabel(ui, "CPU raster frames; no live vector playback", 11)).left().padTop(13);
        right.add(animationPanel).growX().padTop(20);
        right.row();
        right.add().growY();
        root.add(right).width(414).growY();
        stage.addActor(root);
    }

    @Override public void render() {
        super.render();
        frame++;
        if (frame == 30) {
            if (ui.fonts().pendingGlyphCount() != 0 || !ui.fonts().hasGlyph('\u4E2D'))
                throw new IllegalStateException("Incremental CJK glyphs did not settle before the capture");
            capture("markdown-svg-light.png");
            ui.setTheme(UiTheme.dark());
        } else if (frame == 40) {
            capture("markdown-svg-dark.png");
            ui.setTheme(UiTheme.light());
            document.setMarkdown(longCode());
        } else if (frame == 50) {
            document.getScrollPane().setScrollPercentY(.65f);
            document.getScrollPane().updateVisualScroll();
        } else if (frame == 60) {
            capture("markdown-long-code-scroll.png");
            cache.clear();
        } else if (frame == 70) {
            // Confirms that visible UiSvgImage actors acquire fresh textures
            // after cache.clear rather than drawing a disposed region.
            capture("markdown-svg-cache-cleared.png");
            Gdx.app.exit();
        }
    }

    private void capture(String name) {
        FileHandle directory = Gdx.files.absolute(output);
        directory.mkdirs();
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0,
            Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(directory.child(name), pixmap, -1, true); }
        finally { pixmap.dispose(); }
        System.out.println("Framebuffer QA: " + directory.child(name).file().getAbsolutePath());
    }

    @Override public void dispose() {
        document.dispose();
        cache.dispose();
        middleFrameCache.dispose();
        super.dispose();
    }

    private static String sample() {
        return "# A readable document\n\n"
            + "Modern text, **strong and *nested emphasis***, `inline code`, ~~retired~~ and [an application link][app].\n\n"
            + "First line with a hard break.  \nSecond line must start directly below it.\n\n"
            + "## 中文增量字形\n\n"
            + "你好，世界。文字按需加载，长段落根据可见宽度换行，并保持表格与列表的阅读节奏。\n\n"
            + "> A quiet quote surface keeps notes distinct from the body text.\n\n"
            + "- [x] Mouse and touch scrolling\n"
            + "  - [x] Nested task and **strong text**\n"
            + "- [x] Visible-line drawing for long blocks\n"
            + "- Clear spacing around compact controls\n\n"
            + "| Component | Input | Status |\n"
            + "| :--- | :---: | ---: |\n"
            + "| Document | Mouse / touch | Ready |\n"
            + "| SVG image | Raster cache | Static |\n\n"
            + "```java\nMarkdownView view = new MarkdownView(ui, source);\nview.onLink(target -> open(target));\n```\n\n"
            + "---\n\n"
            + "CommonMark/GFM parsing is enabled; rendering boundaries remain documented.\n\n"
            + "[app]: app:example \"Reference target\"\n";
    }

    private static String longCode() {
        StringBuilder text = new StringBuilder("# Long document scroll QA\n\n```java\n");
        for (int i = 1; i <= 2400; i++) text.append(String.format(java.util.Locale.ROOT,
            "%04d  renderVisibleLine(document, %d); // cached layout\n", i, i));
        return text.append("```\n\nEnd of the document.\n").toString();
    }

    private static String drawing() {
        return "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 370 300'>"
            + "<defs><linearGradient id='bg' x1='0' y1='0' x2='1' y2='1'>"
            + "<stop stop-color='#ecf0ff'/><stop offset='1' stop-color='#d2f7e8'/></linearGradient>"
            + "<linearGradient id='wave' x1='0' x2='1'><stop stop-color='#7357e8'/>"
            + "<stop offset='1' stop-color='#2487c8'/></linearGradient>"
            + "<clipPath id='clip'><rect x='0' y='0' width='370' height='300' rx='18'/></clipPath>"
            + "</defs><g clip-path='url(#clip)'><rect width='370' height='300' fill='url(#bg)'/>"
            + "<g fill='none' stroke='#b1c1df' stroke-width='1' opacity='.5'>"
            + "<path d='M0 50H370 M0 100H370 M0 150H370 M0 200H370 M0 250H370'/>"
            + "<path d='M50 0V300 M100 0V300 M150 0V300 M200 0V300 M250 0V300 M300 0V300'/></g>"
            + "<path d='M-20 230 C45 200 65 245 115 180 S190 90 240 150 S325 100 400 52 L400 320H-20Z' "
            + "fill='url(#wave)' opacity='.18'/>"
            + "<path d='M-20 230 C45 200 65 245 115 180 S190 90 240 150 S325 100 400 52' "
            + "fill='none' stroke='url(#wave)' stroke-width='5' stroke-linecap='round'/>"
            + "<g transform='translate(83 75) rotate(-12)'><rect x='-25' y='-25' width='50' height='50' rx='12' fill='#7357e8'/>"
            + "<path d='M-12 0L-3 9 14-10' fill='none' stroke='white' stroke-width='4' stroke-linecap='round' stroke-linejoin='round'/></g>"
            + "<circle cx='282' cy='75' r='26' fill='#23a477' opacity='.9'/><circle cx='282' cy='75' r='15' fill='none' stroke='white' stroke-width='3'/>"
            + "</g></svg>";
    }

    private static String animation() {
        return "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 370 70'>"
            + "<rect width='370' height='70' rx='10' fill='#ece8fb'/>"
            + "<path d='M35 35H335' stroke='#c3b7ef' stroke-width='2' stroke-dasharray='4 6'/>"
            + "<circle cx='35' cy='35' r='17' fill='#7357e8'><animate attributeName='cx' from='35' to='335' dur='2s' fill='freeze'/></circle></svg>";
    }
}
