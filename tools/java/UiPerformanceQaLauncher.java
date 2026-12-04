import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.qa.UiPerformanceScene;
import com.lzt841.gdxui.qa.UiTouchLatencyScene;

/** Runs the same GPU workload used by AndroidUiPerformanceTest. */
public final class UiPerformanceQaLauncher extends ApplicationAdapter {
    private final String output;
    UiPerformanceQaLauncher(String output) { this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI shared performance QA"); config.setWindowedMode(390, 780);
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(60);
        new Lwjgl3Application(new UiPerformanceQaLauncher(args[0]), config);
    }
    @Override public void create() {
        System.out.println(new UiPerformanceScene(new FileHandle(output)).run());
        System.out.println("UI_PERFORMANCE_QA_OK");
        System.out.println(new UiTouchLatencyScene(new FileHandle(output).sibling("ui-touch-latency")).run());
        System.out.println("UI_TOUCH_LATENCY_QA_OK"); Gdx.app.exit();
    }
}
