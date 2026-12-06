import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.ui.lwjgl3.DesktopMain;

/** Runs the actual desktop shell using only a released showcase JAR and an empty working directory. */
public final class PackagedShowcaseQaLauncher extends ApplicationAdapter {
    private final DesktopMain app = new DesktopMain();
    private final FileHandle output;
    private int frames, stable;
    private boolean finished;
    private PackagedShowcaseQaLauncher(String path) { output = new FileHandle(path); }
    public static void main(String[] args) {
        UiFreeType.installDefault(); CommonMarkBackend.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI packaged showcase QA"); config.setWindowedMode(900, 800);
        config.setDecorated(false); config.setInitialVisible(false); config.useVsync(false);
        config.setForegroundFPS(90); config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new PackagedShowcaseQaLauncher(args[0]), config);
    }
    @Override public void create() { app.create(); }
    @Override public void resize(int width, int height) { app.resize(width, height); }
    @Override public void render() {
        if (finished) return;
        app.render(); frames++;
        stable = app.context().fonts().pendingGlyphCount() == 0 && app.context().fonts().pendingPageCount() == 0 ? stable + 1 : 0;
        if (frames > 1200) throw new AssertionError("Packaged showcase fonts did not settle");
        if (frames < 120 || stable < 8) return;
        Group shell = app.stage().getRoot().findActor("desktop-window-shell");
        if (shell == null || shell.getWidth() <= 0 || shell.getHeight() <= 0 || app.gallery().getStage() != app.stage())
            throw new AssertionError("Packaged desktop shell or gallery is missing");
        Gdx.gl.glFinish();
        if (Gdx.gl.glGetError() != 0) throw new AssertionError("OpenGL error in packaged showcase");
        output.mkdirs();
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child("desktop.png"), image, -1, true); }
        finally { image.dispose(); }
        output.child("report.txt").writeString("PACKAGED_SHOWCASE_QA_OK frames=" + frames
            + " size=" + Gdx.graphics.getWidth() + "x" + Gdx.graphics.getHeight()
            + "\nOnly the packaged JAR supplies application classes and resources.\n", false, "UTF-8");
        System.out.println("PACKAGED_SHOWCASE_QA_OK frames=" + frames);
        finished = true; Gdx.app.exit();
    }
    @Override public void pause() { app.pause(); }
    @Override public void resume() { app.resume(); }
    @Override public void dispose() { app.dispose(); }
}
