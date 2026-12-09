import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.qa.UiFontAtlasBatchQa;
import com.lzt841.gdxui.qa.UiHotPathPerformanceScene;

/** Runs the exact EGL-compatible hot-path fixture on desktop first. */
public final class HotPathPerformanceQaLauncher extends ApplicationAdapter {
    private final String output;
    private HotPathPerformanceQaLauncher(String output) { this.output = output; }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI shared hot-path QA"); config.setWindowedMode(390, 780);
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(0);
        new Lwjgl3Application(new HotPathPerformanceQaLauncher(args[0]), config);
    }

    @Override public void create() {
        try {
            System.out.print(UiFontAtlasBatchQa.run(new FileHandle(output).child("font-atlas")));
            System.out.print(new UiHotPathPerformanceScene(new FileHandle(output)).run());
            System.out.println("HOT_PATH_PERFORMANCE_QA_OK");
        } finally { Gdx.app.exit(); }
    }
}
