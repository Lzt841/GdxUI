import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.svg.UiSvgVector;
import com.lzt841.gdxui.svg.batik.BatikSvgVectorDocument;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiPanel;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.util.*;

/** Local CPU/cache measurements and real GL captures; no synthetic mockups. */
public final class RendererPerformanceQaLauncher extends UiApplication {
    private final String output;
    private MarkdownView markdown;
    private BatikSvgVectorDocument scene, paintScene;
    private UiSvgVector svg, paintSvg;
    private int frame;
    private final List<Long> frameNanos = new ArrayList<Long>();
    private final List<Long> seekNanos = new ArrayList<Long>();
    private final StringBuilder report = new StringBuilder();
    private long startLeaves, startUploads, startLayouts;
    private long startPaintLeaves, startPaintUploads;
    private Set<Object> initialMeshes, initialPaintMeshes;

    private RendererPerformanceQaLauncher(String output) { this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI renderer performance QA");
        config.setWindowedMode(1280, 840); config.setInitialVisible(false);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        config.useVsync(false); config.setForegroundFPS(120);
        new Lwjgl3Application(new RendererPerformanceQaLauncher(args[0]), config);
    }

    @Override protected void build(UiContext context, UiStage stage) {
        ui.setReducedMotion(true);
        ui.fonts().maxGlyphsPerUpdate = 256;
        markdown = new MarkdownView(ui, longDocument(2400));
        scene = new BatikSvgVectorDocument(vectorScene());
        svg = new UiSvgVector(scene).pause();
        paintScene = new BatikSvgVectorDocument("<svg xmlns='http://www.w3.org/2000/svg' width='440' height='64'>"
            + "<rect width='440' height='64' rx='10' fill='#e5e8f4'/>"
            + "<rect x='12' y='10' width='416' height='44' rx='12' fill='#7357e8'>"
            + "<animate attributeName='fill' values='#7357e8;#19b99a;#7357e8' dur='3s' repeatCount='indefinite'/>"
            + "<animate attributeName='opacity' values='1;.3;1' dur='2s' repeatCount='indefinite'/></rect></svg>");
        paintSvg = new UiSvgVector(paintScene).pause();
        Table root = new Table(); root.setFillParent(true); root.pad(24);
        root.add(new UiLabel(ui, "Document and vector rendering · actual GL", 24).medium()).left().colspan(2).padBottom(10).row();
        root.add(new UiLabel(ui, "2,400 code lines · cached visible text runs · 240 static paths + 1 animated shape", 13))
            .left().colspan(2).padBottom(16).row();
        UiPanel document = new UiPanel(ui); document.add(markdown).grow();
        root.add(document).grow().minWidth(0).padRight(18);
        Table right = new Table();
        right.add(new UiLabel(ui, "Direct vector paths + SMIL", 17).medium()).left().padBottom(12).row();
        right.add(svg).size(430, 400).row();
        right.add(new UiLabel(ui, "Fill + opacity animation · zero geometry uploads", 12)).left().padTop(12).padBottom(8).row();
        right.add(paintSvg).size(430, 64).row();
        right.add(new UiLabel(ui, "Unchanged paths retain CPU tessellations and GPU buffers.", 12).wrap(true))
            .growX().minWidth(0).left().padTop(16).row();
        right.add(new UiLabel(ui, "Measurements exclude screenshot encoding.\nSee performance-report.txt for local timings.", 12).wrap(true))
            .growX().minWidth(0).left().padTop(12);
        root.add(right).width(440).top();
        stage.addActor(root);
    }

    @Override public void render() {
        frame++;
        if (frame > 40) {
            markdown.getScrollPane().setScrollPercentY((frame - 40) / 140f);
            markdown.getScrollPane().updateVisualScroll();
        }
        long seekStart = System.nanoTime();
        svg.seek(frame / 60f);
        paintSvg.seek(frame / 60f);
        long seekElapsed = System.nanoTime() - seekStart;
        long drawStart = System.nanoTime();
        super.render();
        long drawElapsed = System.nanoTime() - drawStart;
        if (frame == 35) capture("long-markdown-vector-top.png");
        if (frame == 40) {
            startLeaves = scene.getRecordedLeafCount();
            startUploads = scene.getGeometryUploadCount();
            startLayouts = markdown.getLayoutCount();
            startPaintLeaves = paintScene.getRecordedLeafCount();
            startPaintUploads = paintScene.getGeometryUploadCount();
            initialMeshes = meshIdentities(scene);
            initialPaintMeshes = meshIdentities(paintScene);
            report.append("Local renderer QA, ").append(System.getProperty("java.version")).append("\n")
                .append("Markdown source: ").append(markdown.getMarkdown().length()).append(" UTF-16 units, 2400 code lines\n")
                .append("Last full Markdown layout: ").append(ms(markdown.getLastLayoutNanos())).append(" ms\n")
                .append("SVG: ").append(scene.getShapeCount()).append(" path operations\n");
        }
        if (frame > 40) { frameNanos.add(drawElapsed); seekNanos.add(seekElapsed); }
        if (frame == 80) {
            markdown.setMarkdown(markdown.getMarkdown());
            capture("long-markdown-vector-scroll.png");
        }
        if (frame == 180) {
            capture("long-markdown-vector-bottom.png");
            long leaves = scene.getRecordedLeafCount() - startLeaves;
            long uploads = scene.getGeometryUploadCount() - startUploads;
            long layouts = markdown.getLayoutCount() - startLayouts;
            long paintLeaves = paintScene.getRecordedLeafCount() - startPaintLeaves;
            long paintUploads = paintScene.getGeometryUploadCount() - startPaintUploads;
            if (leaves > 145) throw new AssertionError("Static SVG leaves were recorded again: " + leaves);
            if (uploads > 145) throw new AssertionError("Static SVG vertices were uploaded again: " + uploads);
            if (layouts != 0) throw new AssertionError("Scrolling/identical text reflowed Markdown " + layouts + " times");
            if (paintLeaves != 140 || paintUploads != 0) throw new AssertionError("Paint animation must sample without geometry uploads: " + paintLeaves + "/" + paintUploads);
            if (!initialMeshes.equals(meshIdentities(scene))) throw new AssertionError("Animated geometry replaced GPU Mesh objects");
            if (!initialPaintMeshes.equals(meshIdentities(paintScene))) throw new AssertionError("Paint animation replaced GPU Mesh objects");
            report.append("Steady 140 scrolling frames: full Markdown relayouts=").append(layouts)
                .append(", SVG leaf recordings=").append(leaves).append(", path uploads=").append(uploads).append("\n")
                .append("Fill/opacity-only 140 frames: leaf recordings=").append(paintLeaves).append(", geometry uploads=")
                .append(paintUploads).append("; GPU Mesh object identities remain stable for both scenes\n")
                .append("Visible Markdown draw runs in final frame: ").append(markdown.getLastDrawTextRuns()).append("\n")
                .append("SVG timeline scheduling CPU median/p95: ").append(ms(percentile(seekNanos, .5))).append(" / ")
                .append(ms(percentile(seekNanos, .95))).append(" ms\n")
                .append("Application render CPU median/p95: ").append(ms(percentile(frameNanos, .5))).append(" / ")
                .append(ms(percentile(frameNanos, .95))).append(" ms (not an end-to-end FPS guarantee)\n");
            tokenizerComparison();
            new FileHandle(output).child("performance-report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.println(report);
            System.out.println("RENDERER_PERFORMANCE_QA_OK");
            Gdx.app.exit();
        }
    }

    @SuppressWarnings("unchecked") private static Set<Object> meshIdentities(BatikSvgVectorDocument document) {
        try {
            Field rendererField = document.getClass().getDeclaredField("renderer"); rendererField.setAccessible(true);
            Object renderer = rendererField.get(document);
            Field geometryField = renderer.getClass().getDeclaredField("geometry"); geometryField.setAccessible(true);
            Map<Object, Object> geometry = (Map<Object, Object>)geometryField.get(renderer);
            Set<Object> result = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
            for (Object slot : geometry.values()) {
                Field meshField = slot.getClass().getDeclaredField("mesh"); meshField.setAccessible(true); result.add(meshField.get(slot));
            }
            return result;
        } catch (ReflectiveOperationException exception) { throw new RuntimeException(exception); }
    }

    @SuppressWarnings("unchecked") private void tokenizerComparison() {
        try {
            Method tokenize = Class.forName("com.lzt841.gdxui.markdown.MarkdownTextRuns").getDeclaredMethod("pieces", String.class);
            tokenize.setAccessible(true);
            String source = longDocument(200);
            // Warm the replacement outside the timed comparison.
            for (int i = 0; i < 8; i++) tokenize.invoke(null, source);
            long start = System.nanoTime(); int previous = previousPieceCount(source); long oldNanos = System.nanoTime() - start;
            start = System.nanoTime(); List<String> next = (List<String>)tokenize.invoke(null, source); long newNanos = System.nanoTime() - start;
            if (previous != next.size() || !String.join("", next).equals(source)) throw new AssertionError("Tokenizer changed source content");
            report.append("Same 200-line tokenizer workload (").append(source.length()).append(" UTF-16 units): previous=")
                .append(ms(oldNanos)).append(" ms, single boundary scan=").append(ms(newNanos)).append(" ms\n")
                .append("Timing comparison is one local diagnostic sample; correctness/cache assertions are the regression gates.\n");
        } catch (ReflectiveOperationException exception) { throw new RuntimeException(exception); }
    }

    /** Exact former boundary-walking algorithm, retained only in this diagnostic fixture. */
    private static int previousPieceCount(String text) {
        int result = 0;
        for (int i = 0; i < text.length();) {
            int codePoint = text.codePointAt(i);
            if (codePoint == '\n') { result++; i++; continue; }
            boolean whitespace = Character.isWhitespace(codePoint), cjk = codePoint >= 0x2e80;
            i = UiTextBoundary.next(text, i);
            if (!cjk) while (i < text.length()) {
                int next = text.codePointAt(i);
                if (next == '\n' || Character.isWhitespace(next) != whitespace || next >= 0x2e80 || UiEmojiRenderer.isEmojiAt(text, i)) break;
                i = UiTextBoundary.next(text, i);
            }
            result++;
        }
        return result;
    }
    private static String longDocument(int count) {
        StringBuilder source = new StringBuilder("# Cached Markdown document\n\n```java\n");
        for (int i = 0; i < count; i++) source.append("renderVisibleLine(document, ").append(i).append("); // cached layout\n");
        return source.append("```\n\nEnd of document.\n").toString();
    }
    private static String vectorScene() {
        StringBuilder source = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='440' height='440'><rect width='440' height='440' rx='14' fill='#f3f4fc'/><g fill='none' stroke='#7357e8' stroke-width='1.2'>");
        for (int i = 0; i < 240; i++) {
            int y = 20 + i % 30 * 13, x = 20 + i / 30 * 50;
            source.append("<path d='M ").append(x).append(' ').append(y).append(" q 12 -10 24 0 t 24 0'/>");
        }
        return source.append("</g><circle cy='220' r='16' fill='#19b99a'><animate attributeName='cx' from='30' to='410' dur='4s' repeatCount='indefinite'/></circle></svg>").toString();
    }
    private static long percentile(List<Long> values, double quantile) {
        List<Long> sorted = new ArrayList<Long>(values); Collections.sort(sorted);
        return sorted.get(Math.min(sorted.size() - 1, (int)(sorted.size() * quantile)));
    }
    private static String ms(long nanos) { return String.format(Locale.ROOT, "%.3f", nanos / 1_000_000.0); }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixmap, -1, true); } finally { pixmap.dispose(); }
    }
    @Override public void dispose() { markdown.dispose(); scene.dispose(); paintScene.dispose(); super.dispose(); }
}
