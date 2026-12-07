package com.lzt841.ui.android;

import android.os.Bundle;
import android.content.pm.ApplicationInfo;
import android.view.View;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.android.UiAndroidTextInputAdapter;
import com.lzt841.gdxui.android.UiAndroidBackHandler;
import com.lzt841.gdxui.android.UiAndroidWindow;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.gdxui.svg.UiSvgVector;
import com.lzt841.gdxui.svg.android.AndroidSvgVectorDocument;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiPanel;
import com.lzt841.ui.Main;
import com.lzt841.ui.demo.ComponentGallery;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Launches the Android application. */
public class AndroidLauncher extends AndroidApplication {
    private View glSurface;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 && getIntent() != null) {
            // Repeatable device QA can open a gallery card directly. Release
            // builds ignore these diagnostic launch arguments.
            for (String key : new String[]{"gdxui.query", "gdxui.page"}) {
                String value = getIntent().getStringExtra(key);
                if (value != null) System.setProperty(key, value);
            }
        }
        AndroidApplicationConfiguration configuration = new AndroidApplicationConfiguration();
        // UiAndroidWindow manages transparent bars and keyboard animation.
        configuration.useImmersiveMode = false;
        configuration.renderUnderCutout = true;
        configuration.stencil = 8;
        configuration.numSamples = 4;
        UiFreeType.installDefault();
        CommonMarkBackend.installDefault();
        // Attaching only after initializeForView returns guarantees glSurface
        // is available when libGDX invokes the render-thread build callback.
        glSurface = initializeForView(new MobileMain(), configuration);
        setContentView(glSurface);
    }

    private final class MobileMain extends Main {
        private UiAndroidWindow window;
        private UiAndroidBackHandler backHandler;
        private UiSvgVector vectorDemo;
        private MarkdownView markdownDemo;
        @Override protected ComponentGallery createGallery(UiContext ui) {
            Map<String, String> english = new HashMap<>(), chinese = new HashMap<>();
            english.put("demo.android.svg", "SVG · Android GPU vector paths");
            chinese.put("demo.android.svg", "SVG · Android GPU 矢量路径");
            english.put("demo.android.svg.static", "Static SVG: paths, gradients, strokes, clipping and text. SMIL, filters and masks need another backend.");
            chinese.put("demo.android.svg.static", "静态 SVG：路径、渐变、描边、裁切和文字。SMIL 动画、滤镜和遮罩需要其他后端。");
            ui.localization().addCatalog(Locale.ENGLISH, english);
            ui.localization().addCatalog(Locale.CHINESE, chinese);
            return new ComponentGallery(ui, gallery -> gallery.registerPage("SVG & Markdown", () -> documentDemo(ui)));
        }
        @Override protected void build(UiContext ui, UiStage stage) {
            stage.setPixelDensity(Math.max(1, com.badlogic.gdx.Gdx.graphics.getDensity()));
            ui.setTextInputAdapter(new UiAndroidTextInputAdapter(AndroidLauncher.this, glSurface));
            super.build(ui, stage);
            window = new UiAndroidWindow(AndroidLauncher.this, glSurface, ui).install();
            backHandler = new UiAndroidBackHandler(AndroidLauncher.this).install();
        }
        @Override public void render() {
            if (window != null) window.syncTheme();
            super.render();
        }
        @Override public void dispose() {
            if (backHandler != null) backHandler.dispose();
            if (window != null) window.dispose();
            if (vectorDemo != null) vectorDemo.dispose();
            if (markdownDemo != null) markdownDemo.dispose();
            super.dispose();
        }

        private Table documentDemo(UiContext ui) {
            if (vectorDemo == null) {
                vectorDemo = new UiSvgVector(new AndroidSvgVectorDocument(
                    Gdx.files.internal("demo/vector-static.svg").readString("UTF-8")), true);
                vectorDemo.setName("demo-svg-vector");
            }
            if (markdownDemo == null) {
                markdownDemo = new MarkdownView(ui,
                    "# Documents on Android\n\n中文、English 和 👩🏽‍💻 彩色表情。\n\n"
                    + "**CommonMark** with *emphasis*, ~~removed text~~ and `inline code`.\n\n"
                    + "- [x] Incremental fonts\n- [x] Touch selection and handles\n- [x] GFM tables\n"
                    + "  - Nested lists keep their indentation.\n\n"
                    + "| Component | Rendering |\n| :--- | ---: |\n| SVG | GPU vector paths |\n| Markdown | Cached layout |\n\n"
                    + "> Long press to select text, then adjust the handles. 中文选字与换行。\n\n"
                    + "```java\nCommonMarkBackend.installDefault();\nnew AndroidSvgVectorDocument(source);\n```\n\n"
                    + "[Open a link action](gdxui://demo)\n\n---\n\nThe SVG above is rendered as vector geometry.")
                    .onLink(target -> ui.overlays().toast("Link: " + target));
                markdownDemo.setName("demo-markdown");
            }
            Table content = new Table();
            UiPanel picture = new UiPanel(ui); picture.pad(ui.metrics().padding(14));
            picture.add(new UiLabel(ui, "", 16).localize("demo.android.svg").medium().wrap(true)).growX().minWidth(0).left(); picture.row();
            picture.add(vectorDemo).growX().minWidth(0).height(210).padTop(10); picture.row();
            picture.add(new UiLabel(ui, "", 12).localize("demo.android.svg.static").wrap(true)).growX().minWidth(0).padTop(8);
            content.add(picture).growX().minWidth(0).padBottom(16); content.row();
            UiPanel document = new UiPanel(ui); document.pad(ui.metrics().padding(12));
            Table actions = new Table();
            UiButton selectAll = new UiButton(ui, "").localize("input.selectAll").onClick(markdownDemo::selectAll);
            selectAll.setName("demo-markdown-select-all");
            UiButton copy = new UiButton(ui, "").localize("input.copy").onClick(markdownDemo::copySelection);
            copy.setName("demo-markdown-copy");
            copy.setDisabled(markdownDemo.getSelectedText().isEmpty());
            markdownDemo.onSelectionChanged(view -> copy.setDisabled(view.getSelectedText().isEmpty()));
            actions.add(selectAll).growX().minWidth(0).height(44).padRight(8);
            actions.add(copy).growX().minWidth(0).height(44);
            document.add(actions).growX().minWidth(0).padBottom(10); document.row();
            document.add(new UiLabel(ui, "", 12).localize("markdown.selectionHelp").wrap(true)).growX().minWidth(0).left().padBottom(10); document.row();
            document.add(markdownDemo).growX().minWidth(0).height(420);
            content.add(document).growX().minWidth(0);
            return content;
        }
    }
}
