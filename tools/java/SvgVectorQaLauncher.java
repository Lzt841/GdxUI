import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.svg.UiSvgVector;
import com.lzt841.gdxui.svg.batik.BatikSvgVectorDocument;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiPanel;
import com.lzt841.gdxui.widget.UiScrollPane;

/** Actual GL vector fixture. No operating-system automation is used. */
public final class SvgVectorQaLauncher extends UiApplication {
    private final String output, source;
    private UiSvgVector large, small, clipped;
    private int frame;
    SvgVectorQaLauncher(String output, String source) { this.output = output; this.source = source; }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI GPU vector QA");
        config.setWindowedMode(1440, 1040);
        config.setDecorated(false);
        config.setInitialVisible(false);
        config.setHdpiMode(com.badlogic.gdx.graphics.glutils.HdpiMode.Pixels);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        config.useVsync(false);
        config.setForegroundFPS(60);
        new Lwjgl3Application(new SvgVectorQaLauncher(args[0], args[1]), config);
    }

    @Override protected void build(UiContext ui, UiStage stage) {
        ui.setTheme(UiTheme.light());
        ui.setReducedMotion(true);
        ui.fonts().maxGlyphsPerUpdate = 256;
        String svg = new FileHandle(source).readString("UTF-8");
        large = new UiSvgVector(new BatikSvgVectorDocument(svg), true).pause();
        small = new UiSvgVector(new BatikSvgVectorDocument(svg), true).pause();
        clipped = new UiSvgVector(new BatikSvgVectorDocument(svg), true).pause();
        Table root = new Table(); root.setFillParent(true); root.pad(30);
        root.add(new UiLabel(ui, "SVG · direct GPU vector geometry", 26).medium()).left().growX().padBottom(9); root.row();
        root.add(new UiLabel(ui, "Concave paths and holes · gradients · stroke dashes · clipping · live SMIL", 14)).left().padBottom(20); root.row();
        UiPanel main = new UiPanel(ui); main.pad(18); main.add(large).size(1120, 597);
        root.add(main).growX().padBottom(18); root.row();
        Table bottom = new Table();
        UiPanel miniature = new UiPanel(ui); miniature.pad(14); miniature.add(small).size(300, 160);
        bottom.add(miniature).padRight(18);
        Table overflow = new Table(); overflow.add(clipped).size(900, 480);
        UiScrollPane clip = new UiScrollPane(ui, overflow); clip.setScrollingDisabled(false, false); clip.setScrollPercentX(.3f); clip.setScrollPercentY(.3f);
        bottom.add(clip).width(450).height(188).padRight(18);
        Table controls = new Table();
        controls.add(new UiLabel(ui, "Batch state restored", 17).medium()).left().padBottom(12); controls.row();
        controls.add(new UiLabel(ui, "This text and button draw after SVG", 12)).left().padBottom(14); controls.row();
        controls.add(new UiButton(ui, "Scene2D rendering continues", UiButton.Variant.PRIMARY)).left();
        bottom.add(controls).growX();
        root.add(bottom).growX();
        stage.addActor(root);
    }

    @Override public void render() {
        super.render(); frame++;
        if (frame == 25) { capture("vector-light-t0.png"); seek(1); }
        else if (frame == 35) { capture("vector-light-t1.png"); ui.setTheme(UiTheme.dark()); }
        else if (frame == 45) { capture("vector-dark-t1.png"); large.play(); small.play(); clipped.play(); }
        else if (frame == 75) { capture("vector-dark-playing.png"); System.out.println("SVG_VECTOR_QA_OK"); Gdx.app.exit(); }
    }
    private void seek(float time) { large.seek(time); small.seek(time); clipped.seek(time); }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(file, pixels, -1, true); pixels.dispose();
    }
    @Override public void dispose() { large.dispose(); small.dispose(); clipped.dispose(); super.dispose(); }
}
