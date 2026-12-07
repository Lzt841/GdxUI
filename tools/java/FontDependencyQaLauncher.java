import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.FreeTypeUiFontProvider;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Persistent, actual-GL checks; compares native uncached drawing with retained geometry using the same font. */
public final class FontDependencyQaLauncher extends ApplicationAdapter {
    private static final int WARMUP_LIMIT = 96;
    private static final String ENGLISH = "Atlas cache AV text 123";
    private static final String CHINESE = "一二三四五中文布局";
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private SpriteBatch batch;
    private UiContext ui;
    private UiStage stage;
    private FreeTypeUiFontProvider provider;
    private TrackingGroup englishBranch, chineseBranch;

    private FontDependencyQaLauncher(String path) { output = new FileHandle(path); }
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI font dependency QA"); config.setWindowedMode(720, 240);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 0);
        new Lwjgl3Application(new FontDependencyQaLauncher(args[0]), config);
    }
    @Override public void create() {
        try {
            output.mkdirs(); batch = new SpriteBatch();
            provider = new FreeTypeUiFontProvider();
            open(new UiContext(UiTheme.light(), new UiFonts(provider)));
            dynamic(); close(); provider.dispose(); provider = null;
            UiFonts.setDefaultProvider(null);
            open(new UiContext()); portable(); close();
            report.append("FONT_DEPENDENCY_QA_OK\n");
            output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.print(report);
        } catch (Throwable failure) {
            report.append("FAIL ").append(failure).append('\n'); output.mkdirs();
            output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            throw new IllegalStateException("Font dependency QA failed", failure);
        } finally {
            close(); if (provider != null) provider.dispose();
            if (batch != null) batch.dispose(); Gdx.app.exit();
        }
    }
    private void open(UiContext context) {
        ui = context; ui.setTextInputAdapter(null); ui.setReducedMotion(true);
        stage = new UiStage(ui, new ScreenViewport(), batch);
        stage.getViewport().update(720, 240, true);
        englishBranch = new TrackingGroup(); chineseBranch = new TrackingGroup();
        stage.addActor(englishBranch); stage.addActor(chineseBranch);
        ui.fonts().maxGlyphsPerUpdate = 256;
    }
    private void close() {
        if (stage != null) { stage.dispose(); stage = null; }
        if (ui != null) { ui.dispose(); ui = null; }
    }
    private void dynamic() throws Exception {
        UiLabel english = label(englishBranch, ENGLISH); settle();
        byte[] englishPixels = verifyNativePixels("dynamic");
        long builds = ui.fonts().getTextGeometryBuildCount();
        long englishRevision = revision(english); resetInvalidations();
        ui.fonts().requestGlyph('测'); int delivered = settle();
        english.getPrefWidth(); paint(ENGLISH, false, 24.25f, Color.WHITE);
        check(delivered == 1, "FreeType delivers the unrelated requested glyph");
        check(englishBranch.invalidations == 0 && chineseBranch.invalidations == 0
            && englishRevision == revision(english), "Unrelated glyph causes zero English layout rebuilds");
        check(builds == ui.fonts().getTextGeometryBuildCount(), "Unrelated glyph causes zero English geometry rebuilds");
        check(Arrays.equals(englishPixels, pixels("dynamic-after-unrelated.png")), "English pixels stay exact after unrelated delivery");

        UiLabel chinese = label(chineseBranch, CHINESE);
        long pendingRevision = revision(chinese); resetInvalidations();
        paint(CHINESE, false, 24.25f, Color.WHITE); byte[] missingPixels = pixels("dynamic-pending.png");
        long pendingBuilds = ui.fonts().getTextGeometryBuildCount();
        check(settle() > 0, "FreeType delivers the caption's requested Chinese glyphs");
        chinese.getPrefWidth();
        check(revision(chinese) != pendingRevision && chineseBranch.invalidations > 0
            && englishBranch.invalidations == 0, "Chinese metrics remeasure only their own layout branch");
        check(Math.abs(chinese.getPrefWidth() - ui.fonts().width(null, CHINESE, 13.37f)) < .001f,
            "Chinese preferred width equals delivered real glyph metrics");
        paint(CHINESE, false, 24.25f, Color.WHITE); byte[] chinesePixels = pixels("dynamic-delivered.png");
        check(ui.fonts().getTextGeometryBuildCount() > pendingBuilds && !Arrays.equals(missingPixels, chinesePixels),
            "Chinese delivery replaces fallback geometry and visible pixels");
        int initialPages = cjk().getRegions().size;
        paint(ENGLISH, false, 24.25f, Color.WHITE); builds = ui.fonts().getTextGeometryBuildCount();
        resetInvalidations();
        for (int cp = 0x4e00; cp < 0x5600; cp++) ui.fonts().requestGlyph(cp);
        int additional = settle(), finalPages = cjk().getRegions().size;
        check(finalPages > initialPages && finalPages > 1, "Real CJK atlas appends pages: " + initialPages + " -> " + finalPages
            + ", delivered=" + additional);
        chinese.getPrefWidth(); english.getPrefWidth();
        check(englishBranch.invalidations == 0 && chineseBranch.invalidations == 0,
            "Unrelated atlas growth leaves both settled layout branches valid");
        paint(CHINESE, false, 24.25f, Color.WHITE);
        check(Arrays.equals(chinesePixels, pixels("dynamic-chinese-after-growth.png")), "Settled Chinese pixels survive appended pages");
        paint(ENGLISH, false, 24.25f, Color.WHITE);
        check(Arrays.equals(englishPixels, pixels("dynamic-english-after-growth.png")), "English pixels survive appended pages");
        for (int frame = 0; frame < 24; frame++) {
            paint(ENGLISH, false, frame + .25f, Color.CORAL);
            paint(CHINESE, false, frame + .75f, Color.SKY);
        }
        check(builds == ui.fonts().getTextGeometryBuildCount(), "Atlas growth, position and color changes reuse both old geometries");
        check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "No GL error after appended-page cache drawing");
        editorTitleDependencies();
    }
    private void editorTitleDependencies() {
        TrackingGroup branch = new TrackingGroup(); stage.addActor(branch);
        UiCodeEditor editor = new UiCodeEditor(ui);
        try {
            editor.setFileName("\u9f8d.java"); editor.setBounds(0, 0, 720, 240); branch.addActor(editor);
            drawStage(); long pendingLayouts = editor.getTitleLayoutCount();
            check(ui.fonts().pendingGlyphCount() > 0, "Editor title requests its missing CJK glyph");
            resetInvalidations(); branch.invalidations = 0;
            check(settle() > 0, "Editor title's requested glyph is delivered");
            drawStage();
            long deliveredLayouts = editor.getTitleLayoutCount();
            check(deliveredLayouts > pendingLayouts && branch.invalidations > 0
                && englishBranch.invalidations == 0 && chineseBranch.invalidations == 0,
                "Relevant editor title delivery remeasures only its owning layout branch");
            byte[] settledPixels = pixels("editor-title-delivered.png");
            ui.fonts().requestGlyph('\u9f9c');
            check(settle() > 0, "Unrelated glyph is delivered while the editor title is cached");
            for (int frame = 0; frame < 120; frame++) drawStage();
            check(deliveredLayouts == editor.getTitleLayoutCount(),
                "Unrelated glyph and 120 stable editor frames retain the fitted title");
            check(Arrays.equals(settledPixels, pixels("editor-title-after-unrelated.png")),
                "Editor pixels remain exact after unrelated glyph delivery");
            float scale = ui.fonts().getScaleMultiplier();
            ui.fonts().setScaleMultiplier(scale * 1.1f); drawStage();
            check(editor.getTitleLayoutCount() > deliveredLayouts, "Font scale changes remeasure the editor title");
            long scaledLayouts = editor.getTitleLayoutCount();
            editor.setFileName("Changed.java"); drawStage();
            check(editor.getTitleLayoutCount() > scaledLayouts, "Changed editor file name remeasures the title");
            ui.fonts().setScaleMultiplier(scale);
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "Editor title dependency drawing has no GL error");
        } finally { editor.dispose(); branch.remove(); }
    }
    private void drawStage() {
        stage.getViewport().apply(); ScreenUtils.clear(0, 0, 0, 1); stage.act(1f / 60); stage.draw(); Gdx.gl.glFinish();
    }
    private void portable() throws Exception {
        UiLabel english = label(englishBranch, ENGLISH); settle();
        byte[] englishPixels = verifyNativePixels("bitmap");
        long builds = ui.fonts().getTextGeometryBuildCount(), englishRevision = revision(english);
        UiLabel chinese = label(chineseBranch, CHINESE);
        long pendingRevision = revision(chinese); resetInvalidations();
        int beforePages = ui.fonts().loadedPageCount();
        check(settle() > 0 && ui.fonts().loadedPageCount() > beforePages, "Portable fallback loads complete CJK pages: "
            + beforePages + " -> " + ui.fonts().loadedPageCount());
        chinese.getPrefWidth(); english.getPrefWidth();
        check(revision(chinese) != pendingRevision && chineseBranch.invalidations > 0 && englishBranch.invalidations == 0
            && revision(english) == englishRevision, "Bitmap page delivery remeasures only the affected Chinese branch");
        check(Math.abs(chinese.getPrefWidth() - ui.fonts().width(null, CHINESE, 13.37f)) < .001f,
            "Bitmap Chinese reflow uses loaded page metrics");
        BitmapFont regular = ui.fonts().regular();
        BitmapFont medium = ui.fonts().medium(), mono = ui.fonts().mono();
        BitmapFont editorFont = ui.fonts().createMono(17);
        try {
            for (int i = 0; i < CHINESE.length(); i++) {
                char point = CHINESE.charAt(i);
                BitmapFont.Glyph source = regular.getData().getGlyph(point);
                BitmapFont.Glyph mediumGlyph = medium.getData().getGlyph(point);
                BitmapFont.Glyph monoGlyph = mono.getData().getGlyph(point);
                check(source != null && mediumGlyph != null && monoGlyph != null,
                    "Late-created bitmap faces inherit loaded CJK glyph U+" + Integer.toHexString(point));
                check(regular.getRegions().get(source.page) == medium.getRegions().get(mediumGlyph.page)
                    && regular.getRegions().get(source.page) == mono.getRegions().get(monoGlyph.page),
                    "Late-created bitmap faces share the existing CJK texture region");
                check(mediumGlyph.yoffset == source.yoffset && monoGlyph.yoffset == source.yoffset + 2,
                    "Late-created bitmap faces preserve their CJK baseline adjustment");
                BitmapFont.Glyph editorGlyph = editorFont.getData().getGlyph(point);
                check(editorGlyph != null && editorGlyph.yoffset == monoGlyph.yoffset,
                    "Independent editor font preserves the base monospace CJK baseline exactly once");
            }
        } finally { ui.fonts().releaseFont(editorFont); }
        paint(ENGLISH, false, 24.25f, Color.WHITE);
        check(builds == ui.fonts().getTextGeometryBuildCount(), "Whole bitmap page delivery retains English geometry");
        check(Arrays.equals(englishPixels, pixels("bitmap-after-page.png")), "Bitmap English pixels stay exact after page delivery");
        paint(CHINESE, false, 24.25f, Color.WHITE); pixels("bitmap-chinese.png");
        check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "Portable font drawing has no GL error");
    }
    private byte[] verifyNativePixels(String prefix) {
        paint(ENGLISH, true, 24.25f, Color.WHITE); byte[] nativePixels = pixels(prefix + "-native-reference.png");
        paint(ENGLISH, false, 24.25f, Color.WHITE); byte[] retainedPixels = pixels(prefix + "-retained.png");
        boolean visible = false;
        for (int pixel = 0; pixel < nativePixels.length; pixel += 4)
            if (nativePixels[pixel] != 0 || nativePixels[pixel + 1] != 0 || nativePixels[pixel + 2] != 0) { visible = true; break; }
        check(visible, prefix + " framebuffer contains visible rendered caption pixels");
        check(Arrays.equals(nativePixels, retainedPixels), prefix + " cached optimization exactly matches native uncached caption pixels");
        return retainedPixels;
    }
    private UiLabel label(TrackingGroup branch, String text) {
        UiLabel label = new UiLabel(ui, text, 13.37f); branch.addActor(label); label.getPrefWidth(); return label;
    }
    private int settle() {
        int delivered = 0;
        for (int frame = 0; frame < WARMUP_LIMIT; frame++) {
            if (ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0) return delivered;
            delivered += ui.updateFonts();
        }
        throw new AssertionError("Font loading exceeded " + WARMUP_LIMIT + " update calls");
    }
    private void paint(String text, boolean nativeReference, float x, Color color) {
        stage.getViewport().apply(); stage.getCamera().update(); batch.setProjectionMatrix(stage.getCamera().combined);
        ScreenUtils.clear(0, 0, 0, 1); batch.begin();
        try {
            if (!nativeReference) ui.fonts().draw(batch, text, x, 140.75f, 13.37f, color, 1);
            else {
                BitmapFont font = ui.fonts().regular(); float sx = font.getScaleX(), sy = font.getScaleY();
                Color previous = new Color(font.getColor());
                try { font.getData().setScale(13.37f / 32); font.setColor(color); font.draw(batch, text, x, 140.75f); }
                finally { font.getData().setScale(sx, sy); font.setColor(previous); }
            }
        } finally { batch.end(); }
        Gdx.gl.glFinish();
    }
    private byte[] pixels(String name) {
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            PixmapIO.writePNG(output.child(name), pixmap, -1, true); ByteBuffer buffer = pixmap.getPixels().duplicate(); buffer.clear();
            byte[] bytes = new byte[buffer.remaining()]; buffer.get(bytes); return bytes;
        } finally { pixmap.dispose(); }
    }
    private BitmapFont cjk() throws Exception { return (BitmapFont)value(ui.fonts(), "cjk"); }
    private long revision(UiLabel label) throws Exception { return ((Number)value(label, "preferredWidthGeneration")).longValue(); }
    private static Object value(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private void resetInvalidations() { englishBranch.invalidations = chineseBranch.invalidations = 0; }
    private void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description); report.append("PASS ").append(description).append('\n');
    }
    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
}
