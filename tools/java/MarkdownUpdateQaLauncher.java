import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.MarkdownParser;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Actual GL source-update, asynchronous handoff and font-scale layout verification. */
public final class MarkdownUpdateQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "markdown-qa-parser"); thread.setDaemon(true); return thread;
    });
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder();
    private MarkdownView document;
    private String original, latest, imagePath;
    private Texture externalImage;
    private TextureRegion externalRegion;
    private boolean resolverReady;
    private int resolverCalls;
    private int index, frames;
    private long layoutsBefore, updateNanos;
    private static final class Step {
        final String name; final Runnable setup, verify;
        Step(String name, Runnable setup, Runnable verify) { this.name = name; this.setup = setup; this.verify = verify; }
    }
    private MarkdownUpdateQaLauncher(int width, int height, String output) { this.width = width; this.height = height; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault(); com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
        config.setTitle("GdxUI Markdown update QA"); config.setInitialVisible(false);
        config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new MarkdownUpdateQaLauncher(Integer.parseInt(args[0]), Integer.parseInt(args[1]), args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage stage) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        String warm = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789 中文字体缩放列表表格标题说明连接组合👩🏽‍💻🧭";
        ui.fonts().advance(warm, 14); ui.fonts().mediumAdvance(warm, 26); ui.fonts().monoAdvance(warm, 12);
        imagePath = createImageFixture();
        for (boolean dark : new boolean[]{false, true}) {
            final String prefix = dark ? "dark/" : "light/";
            add(prefix + "cached-long-document", () -> {
                base(dark, "Markdown · cached blocks / source updates");
                original = longSource(); mount(original);
            }, () -> check(document.getParsedBlockCount() == 3, "Long code document has three parsed blocks"));
            add(prefix + "reused-after-insert", () -> {
                long start = System.nanoTime();
                document.setMarkdown("# Document update\n\n" + original); document.validate();
                updateNanos = System.nanoTime() - start;
            }, () -> {
                check(document.getLastReusedBlockCount() >= 3, "Unchanged 2400-line code block and neighboring blocks reuse wrapped runs");
                check(document.getLastLaidOutBlockCount() <= 1, "Only the inserted heading needs layout");
                report.append("Local synchronous insertion + validation: ").append(ms(updateNanos))
                    .append(" ms; reused=").append(document.getLastReusedBlockCount()).append(", rebuilt=")
                    .append(document.getLastLaidOutBlockCount()).append('\n');
                layoutsBefore = document.getLayoutCount();
            });
            add(prefix + "async-latest-document", () -> {
                latest = "# Latest async document\n\n" + original;
                String stillVisible = document.getDisplayedMarkdown();
                document.setMarkdownAsync("# Superseded\n\n" + original, worker::execute);
                document.setMarkdownAsync(latest, worker::execute);
                check(stillVisible.equals(document.getDisplayedMarkdown()), "Submitting worker jobs leaves the old document visible");
            }, () -> {
                check(!document.isLoading() && latest.equals(document.getDisplayedMarkdown()), "Latest worker result is applied by Stage.act");
                check(document.getLastParseFailure() == null, "Background parse succeeds");
                check(document.getLastReusedBlockCount() >= 3, "Background source update retains cached unchanged blocks");
                report.append("Worker parse + block keys: ").append(ms(document.getLastParseNanos())).append(" ms\n");
            });
            add(prefix + "async-error-preserves-document", () -> {
                final MarkdownParser.Backend backend = MarkdownParser.getDefaultBackend();
                MarkdownParser.setDefaultBackend(new MarkdownParser.Backend() {
                    @Override public List<MarkdownParser.Block> parse(String text) { throw new IllegalArgumentException("intentional parser failure"); }
                    @Override public List<MarkdownParser.Span> inline(String text) { return MarkdownParser.inlinePortable(text); }
                });
                try { document.setMarkdownAsync("bad source", worker::execute); }
                finally { MarkdownParser.setDefaultBackend(backend); }
            }, () -> {
                check(document.getLastParseFailure() != null, "Worker parse failure is observable");
                check(latest.equals(document.getDisplayedMarkdown()), "Parse failure preserves previous document");
            });
            add(prefix + "typography-normal", () -> { document.setMarkdown(sample()); document.getScrollPane().setScrollY(0); }, () -> verifyLines());
            add(prefix + "typography-160-percent", () -> { ui.metrics().setFontScale(1.6f); }, () -> {
                verifyLines(); check(document.getLastLaidOutBlockCount() == document.getParsedBlockCount(), "Font scaling invalidates all affected block metrics");
            });
            add(prefix + "scaled-scrolling", () -> {
                document.getScrollPane().setScrollPercentY(.62f); document.getScrollPane().updateVisualScroll();
                layoutsBefore = document.getLayoutCount();
            }, () -> {
                check(document.getLayoutCount() == layoutsBefore, "Steady scaled scrolling does not repeat layout");
                verifyLines();
            });
            add(prefix + "long-list-bottom-culling", () -> {
                base(dark, "Markdown · 5000 list items / bottom viewport");
                mount(longList()); scrollToBottom();
            }, () -> {
                scrollToBottom(); super.render();
                check(layoutEntryCount("listItems") == 5000, "List fixture contains all 5000 laid-out items");
                check(document.getScrollPane().getScrollPercentY() > .999f, "List fixture is scrolled to the bottom");
                int visited = document.getLastDrawListItems();
                check(visited > 0 && visited < 60, "5000-item list examines only visible items (visited=" + visited + ")");
            });
            add(prefix + "long-table-bottom-culling", () -> {
                base(dark, "Markdown · 5000 table rows / bottom viewport");
                mount(longTable()); scrollToBottom();
            }, () -> {
                scrollToBottom(); super.render();
                check(layoutEntryCount("tableRows") == 5001, "Table fixture contains its header and all 5000 data rows");
                check(document.getScrollPane().getScrollPercentY() > .999f, "Table fixture is scrolled to the bottom");
                int visited = document.getLastDrawTableRows();
                check(visited > 0 && visited < 60, "5000-row table examines only visible rows (visited=" + visited + ")");
            });
            add(prefix + "table-header-medium-metrics", () -> {
                base(dark, "Markdown · table header font / measured advance");
                mount("| MMMMWWWWW | State |\n| --- | --- |\n| Plain table header uses the medium font. | Ready |\n");
            }, this::verifyTableHeader);
            add(prefix + "builtin-image-loaded", () -> {
                base(dark, "Markdown · local image cache ownership");
                mount("# Built-in local image\n\n![Fixture image](<" + imagePath + ">)\n");
            }, () -> {
                check(imageCacheSize() == 1, "Default resolver owns one local image texture");
                check(resolvedImageCount() == 1, "Local PNG is present in the laid-out document");
            });
            add(prefix + "builtin-image-released-after-replace", () -> {
                document.setMarkdown("# Image document replaced\n\nNo image remains in this document.\n");
            }, () -> check(imageCacheSize() == 0, "Replacing the image document releases its unused internal texture cache"));
            add(prefix + "deferred-resolver-placeholder", () -> {
                base(dark, "Markdown · deferred image resolver / placeholder");
                externalImage = new Texture(new FileHandle(imagePath));
                externalImage.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                externalRegion = new TextureRegion(externalImage); resolverReady = false; resolverCalls = 0;
                mount("# Deferred image\n\n![Waiting for image](deferred:fixture)\n");
                document.imageResolver(source -> { resolverCalls++; return resolverReady ? externalRegion : null; });
            }, () -> {
                check(resolverCalls > 0, "Custom resolver is queried during image layout");
                check(resolvedImageCount() == 0, "Resolver returning null retains a placeholder");
                check(imageCacheSize() == 0, "Custom resolver does not populate the owned default texture cache");
            });
            add(prefix + "deferred-resolver-refresh", () -> {
                resolverReady = true; document.refreshImages();
            }, () -> {
                check(resolvedImageCount() == 1, "refreshImages replaces the placeholder after the external resolver becomes ready");
                check(externalImage.getTextureObjectHandle() != 0, "Resolved external texture remains live");
            });
            add(prefix + "external-image-survives-replace", () -> {
                document.setMarkdown("# External image document replaced\n\nThe image owner retains its texture.\n");
            }, () -> {
                check(imageCacheSize() == 0, "No default image texture is retained after the resolver image is removed");
                check(externalImage.getTextureObjectHandle() != 0, "Replacing the document does not dispose the resolver-owned texture");
            });
            add(prefix + "external-image-survives-dispose", () -> {
                document.remove(); document.dispose(); document = null;
                check(externalImage.getTextureObjectHandle() != 0, "Disposing MarkdownView does not dispose the resolver-owned texture");
                mount("# External image ownership verified\n\nThe QA fixture now releases its own texture.\n");
            }, () -> {
                externalImage.dispose(); externalImage = null; externalRegion = null;
                check(imageCacheSize() == 0, "Replacement view starts with an empty owned image cache");
            });
        }
        next();
    }
    private void base(boolean dark, String title) {
        if (document != null) { document.dispose(); document = null; }
        stage.clear(); ui.metrics().setFontScale(1); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        UiLabel heading = new UiLabel(ui, title, width < 600 ? 15 : 22).medium().wrap(true);
        heading.setBounds(20, height - 88, width - 40, 64); stage.addActor(heading);
        UiLabel subtitle = new UiLabel(ui, width + " × " + height + " · actual GL / worker parsing", 11).wrap(true);
        subtitle.setBounds(20, height - 120, width - 40, 30); stage.addActor(subtitle);
    }
    private void mount(String source) {
        document = new MarkdownView(ui, source);
        document.setBounds(16, 20, width - 32, height - 154); stage.addActor(document);
    }
    private void scrollToBottom() {
        document.validate(); document.getScrollPane().setScrollPercentY(1); document.getScrollPane().updateVisualScroll();
    }
    private String createImageFixture() {
        FileHandle image = new FileHandle(output).child("fixtures/markdown-local-image.png"); image.parent().mkdirs();
        Pixmap pixels = new Pixmap(64, 48, Pixmap.Format.RGBA8888);
        try {
            pixels.setColor(.15f, .45f, .86f, 1); pixels.fill();
            pixels.setColor(.32f, .78f, .64f, 1); pixels.fillRectangle(0, 24, 64, 24);
            pixels.setColor(1, 1, 1, 1); pixels.fillCircle(32, 24, 10);
            PixmapIO.writePNG(image, pixels);
        } finally { pixels.dispose(); }
        return image.file().getAbsolutePath().replace('\\', '/');
    }
    private void add(String name, Runnable setup, Runnable verify) { steps.add(new Step(name, setup, verify)); }
    private void next() { frames = 0; steps.get(index).setup.run(); }
    @Override public void render() {
        super.render();
        if (++frames < 28 || (document.isLoading() || ui.fonts().pendingGlyphCount() > 0 || ui.fonts().pendingPageCount() > 0) && frames < 600) return;
        check(!document.isLoading(), "Worker completes within fixture limit");
        steps.get(index).verify.run(); super.render(); capture(steps.get(index).name + ".png");
        if (++index < steps.size()) next();
        else {
            new FileHandle(output).child("markdown-update-report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.println(report); System.out.println("MARKDOWN_UPDATE_QA_OK captures=" + steps.size()); Gdx.app.exit();
        }
    }
    private void verifyLines() {
        try {
            Object content = field(document, "content");
            List<?> blocks = (List<?>)field(content, "placed");
            int checked = 0;
            for (Object block : blocks) {
                List<?> lines = (List<?>)field(block, "lines");
                if (lines != null) checked += verifyLineList(lines);
                List<?> items = (List<?>)field(block, "listItems");
                if (items != null) for (Object item : items) checked += verifyLineList((List<?>)field(item, "lines"));
                List<?> rows = (List<?>)field(block, "tableRows");
                if (rows != null) for (Object row : rows) for (Object cell : (List<?>)field(row, "cells"))
                    checked += verifyLineList((List<?>)cell);
            }
            check(checked > 10, "Wrapped text, table and list lines have non-overlapping scaled geometry (" + checked + " lines)");
        } catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private int verifyLineList(List<?> lines) throws ReflectiveOperationException {
        float end = 0;
        for (Object line : lines) {
            float top = (Float)field(line, "top"), lineHeight = (Float)field(line, "height");
            if (top + .01f < end) throw new AssertionError("Scaled lines overlap");
            if (lineHeight < 12 * ui.fonts().getScaleMultiplier()) throw new AssertionError("Line height ignores font scale");
            end = top + lineHeight;
        }
        return lines.size();
    }
    private void verifyTableHeader() {
        try {
            List<?> blocks = (List<?>)field(field(document, "content"), "placed");
            List<?> rows = (List<?>)field(blocks.get(0), "tableRows");
            List<?> cells = (List<?>)field(rows.get(0), "cells");
            int checked = 0;
            for (Object cell : cells) {
                List<?> lines = (List<?>)cell;
                check(lines.size() == 1, "Plain header token remains on one line");
                List<?> parts = (List<?>)field(lines.get(0), "parts");
                check(parts.size() == 1, "Plain header token remains one unwrapped text run");
                for (Object part : parts) {
                    MarkdownParser.Span span = (MarkdownParser.Span)field(part, "span");
                    Method textMethod = part.getClass().getDeclaredMethod("text"); textMethod.setAccessible(true);
                    String text = (String)textMethod.invoke(part);
                    float measured = (Float)field(part, "width"), expected = ui.fonts().mediumAdvance(text, 14);
                    check(span.bold, "Plain table-header span is marked bold before layout: " + text);
                    check(Math.abs(measured - expected) < .05f, "Plain table-header width uses medium font metrics (actual=" + measured + ", expected=" + expected + ")");
                    checked++;
                }
            }
            check(checked == 2, "Both plain header cells use medium font metrics");
        } catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private int layoutEntryCount(String member) {
        try {
            int count = 0;
            for (Object block : (List<?>)field(field(document, "content"), "placed")) {
                List<?> entries = (List<?>)field(block, member);
                if (entries != null) count += entries.size();
            }
            return count;
        } catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private int imageCacheSize() {
        try { return ((ObjectMap<?, ?>)field(field(document, "content"), "imageCache")).size; }
        catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private int resolvedImageCount() {
        try {
            int count = 0;
            for (Object block : (List<?>)field(field(document, "content"), "placed")) {
                List<?> lines = (List<?>)field(block, "lines");
                if (lines != null) count += resolvedLineImages(lines);
                List<?> items = (List<?>)field(block, "listItems");
                if (items != null) for (Object item : items) count += resolvedLineImages((List<?>)field(item, "lines"));
                List<?> rows = (List<?>)field(block, "tableRows");
                if (rows != null) for (Object row : rows) for (Object cell : (List<?>)field(row, "cells"))
                    count += resolvedLineImages((List<?>)cell);
            }
            return count;
        } catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private int resolvedLineImages(List<?> lines) throws ReflectiveOperationException {
        int count = 0;
        for (Object line : lines) for (Object part : (List<?>)field(line, "parts"))
            if (field(part, "image") != null) count++;
        return count;
    }
    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(steps.get(index).name + ": " + message);
        report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');
    }
    private void capture(String path) {
        FileHandle image = new FileHandle(output).child(path); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(image, pixels, -1, true); } finally { pixels.dispose(); }
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.3f", nanos / 1_000_000.0); }
    private static String longSource() {
        StringBuilder source = new StringBuilder("# Cached Markdown document\n\n```java\n");
        for (int i = 0; i < 2400; i++) source.append("renderVisibleLine(document, ").append(i).append("); // cached layout\n");
        return source.append("```\n\nEnd of document.\n").toString();
    }
    private static String longList() {
        StringBuilder source = new StringBuilder();
        for (int i = 0; i < 5000; i++) source.append("- Item ").append(i).append('\n');
        return source.toString();
    }
    private static String longTable() {
        StringBuilder source = new StringBuilder("| Item | State |\n| --- | --- |\n");
        for (int i = 0; i < 5000; i++) source.append("| Row ").append(i).append(" | Ready |\n");
        return source.toString();
    }
    private static String sample() {
        return "# 中文字体缩放 🧭\n\nA readable document with **combined emphasis**, [a link](https://example.test), `inline code` and 👩🏽‍💻 emoji. 中文列表与表格应随字体缩放。\n\n"
            + "> Quote text wraps across multiple lines and keeps the line box tall enough after font scaling.\n\n"
            + "- [x] Completed task with enough text to wrap on a phone\n- [ ] Another task with 中文说明\n- A normal item with a long description and inline **bold text**\n\n"
            + "| Component 组件 | Status 状态 |\n| :--- | ---: |\n| Markdown document with wrapping | Ready |\n| 字体缩放与组合 👩🏽‍💻 | 160% |\n\n"
            + "```java\nrenderVisibleLine(document, 42);\n// 中文说明与 emoji 🧭\n```\n\n"
            + "## More content\n\n" + String.join("\n\n", Collections.nCopies(6, "Paragraph with 中文说明, spacing and readable text at every size."));
    }
    @Override public void dispose() {
        worker.shutdownNow(); if (document != null) document.dispose();
        if (externalImage != null) externalImage.dispose();
        super.dispose();
    }
}
