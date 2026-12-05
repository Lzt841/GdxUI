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
import com.lzt841.gdxui.widget.*;
import com.lzt841.gdxui.layout.*;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;

/** Compile-only consumer: these methods are never invoked by verification. */
public final class DesktopConsumer {
    private DesktopConsumer() { }

    public static UiButton button(UiContext ui) {
        return new UiButton(ui, "Confirm", UiButton.Variant.PRIMARY);
    }

    /** Compile the new API against published artifacts, without project substitution. */
    public static Actor[] additions(UiContext ui) {
        UiTreeSelect select = new UiTreeSelect(ui, new UiTreeSelect.Node("core", "Core")).selectedKey("core");
        UiTransfer transfer = new UiTransfer(ui).items(new UiTransfer.Item("core", "Core")).targetKeys("core");
        return new Actor[]{
            new UiForm(ui).addItem(new UiFormItem(ui, "Name", new UiTextField(ui)).required(true)),
            new UiRangeSlider(ui, 0, 100, 1, 20, 80), new UiDropdown(ui, "Actions"), new UiDescriptions(ui).put("Version", "1.1.0"),
            new UiStatistic(ui, "Count", "12"), new UiResult(ui, UiResult.Status.SUCCESS, "Ready", "Published"),
            select, transfer, new UiFlexLayout(ui).add(new UiButton(ui, "Grow"), 1),
            new UiStackLayout(ui).add(new UiButton(ui, "Overlay"), Align.topRight),
            new UiAspectRatio(ui, new UiButton(ui, "Preview"), 16f / 9f)
        };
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
