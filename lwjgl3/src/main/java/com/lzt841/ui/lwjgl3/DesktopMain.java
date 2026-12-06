package com.lzt841.ui.lwjgl3;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiWindowHandle;
import com.lzt841.gdxui.UiWindowHost;
import com.lzt841.gdxui.UiWindows;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiNativeTitleBar;
import com.lzt841.gdxui.widget.UiNativeResizeBorder;
import com.lzt841.gdxui.widget.UiNativeResizeGrip;
import com.lzt841.gdxui.widget.UiPanel;
import com.lzt841.ui.Main;
import com.badlogic.gdx.utils.Array;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Desktop showcase shell with a self-rendered title bar in place of OS decorations. */
public final class DesktopMain extends Main {
    private UiWindowHost windowHost;
    private final Array<UiWindowHandle> childWindows = new Array<UiWindowHandle>();
    private Table shell;
    private UiNativeResizeGrip resizeGrip;
    private UiNativeResizeBorder resizeBorder;
    private com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowAdapter nativeWindow;
    private com.lzt841.gdxui.svg.UiSvgVector vectorDemo;
    private com.lzt841.gdxui.markdown.MarkdownView markdownDemo;
    private final ThreadPoolExecutor fileReads = createFileReads();

    private static ThreadPoolExecutor createFileReads() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(8), new ThreadFactory() {
                private int workerCount;
                @Override public Thread newThread(Runnable read) {
                    Thread worker = new Thread(read, "gdxui-file-read-" + ++workerCount);
                    worker.setDaemon(true);
                    return worker;
                }
            }, new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    @Override protected UiContext createContext() {
        UiContext context = super.createContext();
        context.setTextInputAdapter(new com.lzt841.gdxui.lwjgl3.UiLwjgl3TextInputAdapter());
        return context;
    }

    @Override protected com.lzt841.ui.demo.ComponentGallery createGallery(UiContext ui) {
        return new com.lzt841.ui.demo.ComponentGallery(ui,
            gallery -> {
                gallery.fileReadExecutor(fileReads::execute);
                gallery.registerPage("SVG & Markdown", () -> documentDemo(ui));
            });
    }

    @Override protected void build(UiContext ui, UiStage stage) {
        super.build(ui, stage);
        removeGalleryFromStage(stage);
        gallery().setFillParent(false);

        nativeWindow = new com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowAdapter().minimumSize(680, 540);
        shell = new Table();
        shell.setFillParent(true);
        shell.setName("desktop-window-shell");
        shell.add(new UiNativeTitleBar(ui, "GdxUI — Application toolkit", nativeWindow)).height(UiNativeTitleBar.HEIGHT).growX();
        shell.row();
        shell.add(new Container<com.badlogic.gdx.scenes.scene2d.Actor>(gallery()).clip().fill()).grow().minSize(0);
        resizeGrip = new UiNativeResizeGrip(ui, nativeWindow);
        shell.addActor(resizeGrip);
        resizeBorder = new UiNativeResizeBorder(ui, nativeWindow);
        resizeBorder.captureInputOn(stage.getRoot());
        shell.addActor(resizeBorder);
        stage.addActor(shell);
        positionWindowChrome(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

        windowHost = Gdx.app instanceof Lwjgl3Application
            ? new com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowHost((Lwjgl3Application)Gdx.app) : null;
        stage.shortcut(Input.Keys.M, true, () -> {
            boolean anyOpen = false;
            for (UiWindowHandle handle : childWindows) if (handle.isOpen()) { anyOpen = true; break; }
            if (anyOpen) {
                for (UiWindowHandle handle : childWindows) handle.close();
                childWindows.clear();
                return;
            }
            childWindows.add(UiWindows.open(ui, windowHost, "Project inspector", 430, 420,
                context -> sampleWindow(context, "Project", "Name", "Untitled project")));
            childWindows.add(UiWindows.open(ui, windowHost, "Preview", 560, 430,
                context -> sampleWindow(context, "Live preview", "Status", "Ready to render")));
        });
    }

    private void removeGalleryFromStage(UiStage stage) {
        gallery().remove();
    }

    @Override public void resize(int width, int height) {
        super.resize(width, height);
        if (nativeWindow != null) nativeWindow.rememberWindowedSize(width, height);
        positionWindowChrome(width, height);
    }

    private void positionWindowChrome(int width, int height) {
        float stageWidth = stage == null ? width : stage.getWidth();
        float stageHeight = stage == null ? height : stage.getHeight();
        if (shell != null) {
            shell.setBounds(0, 0, stageWidth, stageHeight);
            shell.invalidateHierarchy();
            shell.validate();
        }
        if (resizeGrip != null) {
            resizeGrip.setPosition(stageWidth - resizeGrip.getWidth(), 0);
            resizeGrip.toFront();
        }
        if (resizeBorder != null) {
            resizeBorder.setBounds(0, 0, stageWidth, stageHeight);
            resizeBorder.edgeSize(8);
            resizeBorder.toFront();
        }
    }

    @Override public void dispose() {
        try {
            try {
                if (windowHost instanceof Disposable) ((Disposable)windowHost).dispose();
                if (vectorDemo != null) vectorDemo.dispose();
                if (markdownDemo != null) markdownDemo.dispose();
            } finally { super.dispose(); }
        } finally {
            // Main closes the gallery/picker before the workers are asked to stop.
            // Never wait for a slow or uninterruptible file-system call on the GL thread.
            fileReads.shutdownNow();
        }
    }

    private Table documentDemo(UiContext ui) {
        if (vectorDemo == null) {
            vectorDemo = new com.lzt841.gdxui.svg.UiSvgVector(
                new com.lzt841.gdxui.svg.batik.BatikSvgVectorDocument(Gdx.files.internal("demo/vector-scene.svg").readString("UTF-8")), true);
            vectorDemo.setName("demo-svg-vector");
        }
        if (markdownDemo == null) {
            markdownDemo = new com.lzt841.gdxui.markdown.MarkdownView(ui,
                "# Documents that stay readable\n\n中文按需生成字形：你好，世界。\n\n"
                + "**CommonMark** with *emphasis*, ***combined styles***, ~~removed text~~ and `inline code`.\n\n"
                + "- [x] Incremental fonts\n- [x] Visible document clipping\n- [ ] Device input validation\n"
                + "  - Nested lists retain their indentation.\n\n"
                + "| Component | Rendering | Status |\n| :--- | :---: | ---: |\n| SVG | GPU paths | Live |\n| Markdown | Cached layout | Ready |\n\n"
                + "> Selection keeps **styles** and logical line breaks. 中文 👩🏽‍💻.\n\n"
                + "```java\nUiSvgVector picture = new UiSvgVector(document);\npicture.play();\npicture.pause().seek(1.0f);\n```\n\n"
                + "[Show a link action](gdxui://demo)\n\n---\n\nNo screenshot is used to draw the SVG above.")
                .onLink(target -> ui.overlays().toast("Link: " + target));
            markdownDemo.setName("demo-markdown");
        }
        Table content = new Table();
        UiPanel vectorPanel = new UiPanel(ui); vectorPanel.pad(18);
        vectorPanel.add(new UiLabel(ui, "Live SVG · GPU paths, gradients and clipping", 16).medium().wrap(true)).growX().minWidth(0).left(); vectorPanel.row();
        Table actions = new Table();
        actions.add(new UiButton(ui, "Play").onClick(vectorDemo::play)).height(44).padRight(8);
        actions.add(new UiButton(ui, "Pause").onClick(vectorDemo::pause)).height(44).padRight(8);
        actions.add(new UiButton(ui, "Restart").onClick(() -> vectorDemo.seek(0).play())).height(44);
        boolean phone = ui.stage().getWidth() > 0 && ui.stage().getWidth() < 640;
        vectorPanel.add(vectorDemo).growX().height(phone ? 220 : 300).minWidth(0).padTop(12); vectorPanel.row();
        vectorPanel.add(actions).left().padTop(8);
        content.add(vectorPanel).growX().minWidth(0).padBottom(20); content.row();
        UiPanel documentPanel = new UiPanel(ui); documentPanel.pad(10);
        Table selectionActions = new Table();
        UiButton selectAll = new UiButton(ui, ui.tr("input.selectAll")).localize("input.selectAll")
            .onClick(markdownDemo::selectAll);
        selectAll.setName("demo-markdown-select-all");
        UiButton copy = new UiButton(ui, ui.tr("input.copy")).localize("input.copy")
            .icon(com.lzt841.gdxui.UiIcon.COPY).onClick(markdownDemo::copySelection);
        copy.setName("demo-markdown-copy");
        copy.setDisabled(markdownDemo.getSelectedText().isEmpty());
        markdownDemo.onSelectionChanged(view -> copy.setDisabled(view.getSelectedText().isEmpty()));
        selectionActions.add(selectAll).growX().minWidth(0).height(44).padRight(8);
        selectionActions.add(copy).growX().minWidth(0).height(44);
        documentPanel.add(selectionActions).growX().minWidth(0).padBottom(8); documentPanel.row();
        Table interaction = new Table();
        interaction.add(new UiLabel(ui, "", 13).localize("markdown.simulateTouch").wrap(true)).growX().minWidth(0).left();
        com.lzt841.gdxui.widget.UiSwitch touch = new com.lzt841.gdxui.widget.UiSwitch(ui,
            markdownDemo.getInteractionMode() == com.lzt841.gdxui.markdown.MarkdownView.InteractionMode.TOUCH)
            .onChange(enabled -> markdownDemo.interactionMode(enabled
                ? com.lzt841.gdxui.markdown.MarkdownView.InteractionMode.TOUCH
                : com.lzt841.gdxui.markdown.MarkdownView.InteractionMode.MOUSE));
        touch.setName("demo-markdown-touch-mode");
        interaction.add(touch).width(48).height(44);
        documentPanel.add(interaction).growX().minWidth(0); documentPanel.row();
        documentPanel.add(new UiLabel(ui, "", 12).localize("markdown.selectionHelp").wrap(true))
            .growX().minWidth(0).left().padBottom(10); documentPanel.row();
        documentPanel.add(markdownDemo).growX().minWidth(0).height(440);
        content.add(documentPanel).growX().minWidth(0);
        return content;
    }

    private static Table sampleWindow(UiContext ui, String heading, String label, String value) {
        UiPanel panel = new UiPanel(ui).radius(8);
        panel.pad(20);
        panel.add(new UiLabel(ui, heading, 18).medium()).left().growX();
        panel.row();
        panel.add(new UiLabel(ui, label, 11).color(ui.theme().muted)).left().padTop(18);
        panel.row();
        panel.add(new UiLabel(ui, value, 14).medium()).left().padTop(5);
        panel.row();
        UiButton action = new UiButton(ui, "Run action", UiButton.Variant.PRIMARY);
        action.onClick(() -> ui.overlays().toast("Window actions are working"));
        panel.add(action).left().padTop(24);
        return panel;
    }
}
