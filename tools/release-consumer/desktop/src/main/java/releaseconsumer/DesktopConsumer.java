package releaseconsumer;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.lzt841.editor.CodeEditor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiWindowHost;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowHost;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.gdxui.svg.SvgRasterizer;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import com.lzt841.gdxui.svg.batik.BatikSvgRasterizer;
import com.lzt841.gdxui.svg.batik.BatikSvgVectorDocument;
import com.lzt841.gdxui.widget.UiButton;

/** Compile-only consumer: these methods are never invoked by verification. */
public final class DesktopConsumer {
    private DesktopConsumer() { }

    public static UiButton button(UiContext ui) {
        return new UiButton(ui, "Confirm", UiButton.Variant.PRIMARY);
    }

    public static void installAdapters() {
        UiFreeType.installDefault();
        CommonMarkBackend.installDefault();
    }

    public static CodeEditor upstreamEditor(UiCodeEditor editor) {
        editor.setLanguageJava();
        return editor.getEditor();
    }

    public static UiWindowHost windows(Lwjgl3Application application) {
        return new UiLwjgl3WindowHost(application).initialVisible(false);
    }

    public static SvgVectorDocument svg(String source) {
        return new BatikSvgVectorDocument(source);
    }

    public static SvgRasterizer rasterizer() {
        return new BatikSvgRasterizer();
    }
}
