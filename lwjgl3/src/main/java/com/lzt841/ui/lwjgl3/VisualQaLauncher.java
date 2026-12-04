package com.lzt841.ui.lwjgl3;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.UiWindowHandle;
import com.lzt841.gdxui.UiWindows;
import com.lzt841.editor.input.CodeEditorInteractionMode;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowAdapter;
import com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowHost;
import com.lzt841.gdxui.widget.UiColorPicker;
import com.lzt841.gdxui.widget.UiAccordion;
import com.lzt841.gdxui.widget.UiDateTime;
import com.lzt841.gdxui.widget.UiDateTimePicker;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiPanel;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiSelect;
import com.lzt841.gdxui.widget.UiSlider;
import com.lzt841.gdxui.widget.UiTabs;
import com.lzt841.gdxui.widget.UiTextField;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Executable visual regression fixture; every PNG is a complete rendered framebuffer. */
public final class VisualQaLauncher {
    private VisualQaLauncher() { }

    public static void main(String[] args) {
        if (StartupHelper.startNewJvmIfRequired()) return;
        UiFreeType.installDefault();
        com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI visual QA");
        int width = args.length > 1 ? Integer.parseInt(args[1]) : 1440;
        int height = args.length > 2 ? Integer.parseInt(args[2]) : 960;
        config.setWindowedMode(width, height);
        config.setWindowPosition(32, 32);
        config.setDecorated(false);
        config.setInitialVisible(false);
        config.useVsync(false);
        config.setForegroundFPS(60);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new VisualRun(args.length == 0 ? "../build/visual-qa" : args[0], width >= 900), config);
    }

    private static final class Shot {
        final String name;
        final Runnable configure;
        Shot(String name, Runnable configure) { this.name = name; this.configure = configure; }
    }

    private static final class VisualRun extends ApplicationAdapter {
        private final String output;
        private final List<Shot> shots = new ArrayList<Shot>();
        private final StringBuilder manifest = new StringBuilder("# GdxUI visual QA\n\nActual GL framebuffer captures.\n\n");
        private DesktopMain main;
        private RoundedCornerPreview roundedPreview;
        private int shotIndex, frame;
        private boolean nativeStarted;
        private UiLwjgl3WindowHost nativeHost;
        private final List<UiWindowHandle> handles = new ArrayList<UiWindowHandle>();
        private int nativeDone;
        private final boolean captureNative;

        VisualRun(String output, boolean captureNative) { this.output = output; this.captureNative = captureNative; }

        @Override public void create() {
            System.clearProperty("gdxui.query");
            System.clearProperty("gdxui.page");
            main = new DesktopMain();
            main.create();
            main.context().setReducedMotion(true);
            main.context().fonts().maxGlyphsPerUpdate = 256;
            for (final boolean dark : new boolean[] {false, true}) {
                final String prefix = dark ? "dark/" : "light/";
                add(prefix + "components-top", () -> page(dark, "Components", ""));
                add(prefix + "components-middle", () -> { page(dark, "Components", ""); scroll(.42f); });
                add(prefix + "components-bottom", () -> { page(dark, "Components", ""); scroll(1); });
                add(prefix + "rounded-corners", () -> {
                    page(dark, "Components", "");
                    roundedPreview = new RoundedCornerPreview(main.context(), dark,
                        main.stage().getViewport().getWorldWidth(), main.stage().getViewport().getWorldHeight());
                    main.stage().addActor(roundedPreview);
                });
                for (final String query : new String[] {"Buttons", "Numeric inputs", "Segmented control", "Chips", "Accordion", "Text inputs", "Selection controls", "Sliders", "Menus", "Color picker", "File browser", "Date & time", "Breadcrumbs", "Pagination", "Feedback & status", "Alerts", "Steps", "Timeline", "Avatars", "Empty state", "Skeleton loading", "Multiline editor", "Tree navigation", "Data table"})
                    add(prefix + slug(query), () -> page(dark, "Components", query));
                add(prefix + "text-input-touch-controls", () -> {
                    page(dark, "Components", "Text inputs");
                    revealActor("demo-input-touch-mode");
                    tapActor(main.stage().getRoot().findActor("demo-input-touch-mode"));
                    UiTextField field = main.stage().getRoot().findActor("project-name");
                    if (field.getInteractionMode() != UiTextField.InteractionMode.TOUCH)
                        throw new IllegalStateException("Input touch demo toggle did not enable touch interaction");
                });
                add(prefix + "multiline-touch-controls", () -> {
                    page(dark, "Components", "Multiline editor");
                    revealActor("demo-text-area-touch-mode");
                    tapActor(main.stage().getRoot().findActor("demo-text-area-touch-mode"));
                    com.lzt841.gdxui.widget.UiTextArea field = main.stage().getRoot().findActor("demo-text-area");
                    if (field.getInteractionMode() != com.lzt841.gdxui.widget.UiTextArea.InteractionMode.TOUCH)
                        throw new IllegalStateException("Text-area touch demo toggle did not enable touch interaction");
                });
                add(prefix + "tree-touch-controls", () -> {
                    page(dark, "Components", "Tree navigation");
                    revealActor("demo-tree-touch-mode");
                    tapActor(main.stage().getRoot().findActor("demo-tree-touch-mode"));
                    com.lzt841.gdxui.widget.UiTreeView tree = main.stage().getRoot().findActor("demo-tree-view");
                    if (tree.getInteractionMode() != com.lzt841.gdxui.widget.UiTreeView.InteractionMode.TOUCH)
                        throw new IllegalStateException("Tree touch demo toggle did not enable touch interaction");
                    revealActor("demo-tree-collapse-all");
                    tapActor(main.stage().getRoot().findActor("demo-tree-collapse-all"));
                    if (tree.getVisibleNodes().size() != 1)
                        throw new IllegalStateException("Tree collapse-all demo action did not collapse descendants");
                    revealActor("demo-tree-expand-all");
                    tapActor(main.stage().getRoot().findActor("demo-tree-expand-all"));
                    if (tree.getVisibleNodes().size() <= 1)
                        throw new IllegalStateException("Tree expand-all demo action did not reveal descendants");
                });
                add(prefix + "select-open", () -> { page(dark, "Components", "Menus"); find(UiSelect.class).open(); });
                add(prefix + "text-focused", () -> {
                    page(dark, "Components", "Text inputs");
                    UiTextField field = main.stage().getRoot().findActor("project-name");
                    field.setText("中文 😀 ❤️ 👨‍💻 · caret positioning");
                    main.stage().setKeyboardFocus(field);
                    main.stage().keyDown(Input.Keys.END); main.stage().keyUp(Input.Keys.END);
                    main.stage().keyTyped('!');
                    if (!field.getText().endsWith("!")) throw new IllegalStateException("Focused input did not receive text");
                });
                add(prefix + "color-open", () -> { page(dark, "Components", "Color picker"); find(UiColorPicker.class).open(); });
                add(prefix + "color-preset-edit-mode", () -> {
                    page(dark, "Components", "Color picker");
                    find(UiColorPicker.class).open();
                    tapActor(main.stage().getRoot().findActor("color-picker-edit-presets"));
                });
                add(prefix + "color-preset-edit-applied", () -> {
                    page(dark, "Components", "Color picker");
                    UiColorPicker picker = find(UiColorPicker.class);
                    int previous = Color.rgba8888(picker.getSwatches()[0]);
                    picker.open();
                    tapActor(main.stage().getRoot().findActor("color-picker-edit-presets"));
                    tapColorPopup(45, 126);
                    tapActor(main.stage().getRoot().findActor("color-picker-confirm"));
                    int updated = Color.rgba8888(picker.getSwatches()[0]);
                    if (updated == previous)
                        throw new IllegalStateException("Editing a preset did not save the current color");
                });
                for (final UiDateTimePicker.Mode mode : UiDateTimePicker.Mode.values()) {
                    add(prefix + "date-time-" + mode.name().toLowerCase(Locale.ROOT), () -> {
                        page(dark, "Components", "Date & time");
                        UiDateTimePicker picker = find(UiDateTimePicker.class);
                        picker.mode(mode).setValue(new UiDateTime(2026, 12, 1, 14, 35));
                        validateStage();
                        picker.open();
                    });
                }
                for (final UiFilePicker.Mode mode : UiFilePicker.Mode.values()) {
                    add(prefix + "file-" + mode.name().toLowerCase(Locale.ROOT), () -> {
                        page(dark, "Components", "File browser");
                        UiFilePicker original = find(UiFilePicker.class);
                        // A stable adapter makes empty/large-directory layouts reproducible
                        // and keeps local user files out of visual regression evidence.
                        UiFilePicker picker = new UiFilePicker(main.context(), fixtureFiles()).mode(mode);
                        picker.setBounds(original.getX(), original.getY(), original.getWidth(), original.getHeight());
                        Group parent = original.getParent();
                        original.setVisible(false);
                        parent.addActor(picker);
                        picker.open();
                    });
                }
                add(prefix + "dialog", () -> {
                    page(dark, "Components", "Text inputs");
                    main.context().overlays().confirm("Save changes?", "Your project is ready to save.\nChoose an action to continue.", "Save project", null);
                });
                add(prefix + "dialog-long-content", () -> longContentDialog(dark, false));
                add(prefix + "dialog-long-content-bottom", () -> longContentDialog(dark, true));
                add(prefix + "context-menu", () -> {
                    page(dark, "Components", "Tree navigation");
                    main.context().overlays().contextMenu(760, 620,
                        UiOverlays.MenuItem.action("Open in editor", null).shortcut("Enter"),
                        UiOverlays.MenuItem.toggle("Pin to sidebar", true, null),
                        UiOverlays.MenuItem.separator(),
                        UiOverlays.MenuItem.action("Copy path", null).shortcut("Ctrl+C"));
                });
                for (final String label : new String[] {"Line", "Area", "Bar", "Stacked bar", "Pie", "Donut", "Scatter", "Radar", "Gauge", "Funnel", "Heatmap", "Candlestick", "Box plot"})
                    add(prefix + "chart-" + slug(label), () -> {
                        page(dark, "Charts", "");
                        ((UiSelect)main.stage().getRoot().findActor("demo-chart-type")).setSelected(label);
                    });
                for (final String label : new String[] {"Node graph", "Flowchart", "Workflow", "Mind map", "Free canvas"})
                    add(prefix + slug(label), () -> {
                        page(dark, "Canvas & graphs", "");
                        ((UiTabs)main.stage().getRoot().findActor("demo-graph-mode")).setSelected(label);
                        validateStage();
                        UiAccordion tools = main.stage().getRoot().findActor("demo-graph-tools");
                        if (tools != null) {
                            if (tools.isExpanded() || tools.getContent().isVisible()
                                || tools.hit(20, -10, true) != null)
                                throw new IllegalStateException("Collapsed graph tools must not intercept canvas gestures");
                            com.lzt841.gdxui.graph.UiCanvas canvas = find(main.stage().getRoot(), com.lzt841.gdxui.graph.UiCanvas.class);
                            float canvasTop = canvas.localToStageCoordinates(new Vector2(0, canvas.getHeight())).y;
                            if (canvasTop < main.stage().getHeight() * .28f)
                                throw new IllegalStateException("Mobile graph controls push the entire canvas out of view");
                        }
                    });
                if (!captureNative) {
                    add(prefix + "node-graph-tools", () -> {
                        page(dark, "Canvas & graphs", "");
                        ((UiTabs)main.stage().getRoot().findActor("demo-graph-mode")).setSelected("Node graph");
                        UiAccordion tools = main.stage().getRoot().findActor("demo-graph-tools");
                        tools.setExpanded(true); tools.act(1); validateStage();
                        if (!tools.getContent().isVisible() || tools.hit(20, -10, true) != null)
                            throw new IllegalStateException("Expanded graph tools must respect their clip bounds");
                    });
                    add(prefix + "node-graph-workspace", () -> {
                        page(dark, "Canvas & graphs", "");
                        ((UiTabs)main.stage().getRoot().findActor("demo-graph-mode")).setSelected("Node graph");
                        scroll(1);
                    });
                }
                for (final String label : new String[] {"Code editor", "Layouts", "Theme studio", "Getting started"})
                    add(prefix + slug(label), () -> page(dark, label, ""));
                add(prefix + "code-editor-scroll-handoff", () -> codeEditorScrollHandoff(dark));
                add(prefix + "global-preferences", () -> {
                    page(dark, "Components", "");
                    main.gallery().showPreferences();
                    validateStage();
                    for (String metric : new String[] {"uiScale", "fontScale", "paddingScale", "marginScale", "gapScale"})
                        if (main.stage().getRoot().findActor("preferences-" + metric) == null)
                            throw new IllegalStateException("Missing global preference control: " + metric);
                    if (main.stage().getRoot().findActor("preferences-language") == null)
                        throw new IllegalStateException("Missing global language preference");
                });
                add(prefix + "global-preferences-scale-up", () -> scaledPreferences(dark, 1.75f));
                add(prefix + "global-preferences-scale-down", () -> scaledPreferences(dark, .75f));
                add(prefix + "svg-markdown", () -> {
                    page(dark, "SVG & Markdown", "");
                    ((com.lzt841.gdxui.svg.UiSvgVector)main.stage().getRoot().findActor("demo-svg-vector")).pause().seek(1);
                });
                add(prefix + "markdown-document", () -> { page(dark, "SVG & Markdown", ""); scroll(1); });
                add(prefix + "markdown-selection-controls", () -> {
                    page(dark, "SVG & Markdown", "");
                    com.lzt841.gdxui.markdown.MarkdownView view = main.stage().getRoot().findActor("demo-markdown");
                    view.clearSelection();
                    com.lzt841.gdxui.widget.UiSwitch mode = main.stage().getRoot().findActor("demo-markdown-touch-mode");
                    mode.setChecked(false);
                    UiScrollPane page = main.stage().getRoot().findActor("page-scroll");
                    Actor all = main.stage().getRoot().findActor("demo-markdown-select-all");
                    Vector2 position = all.localToActorCoordinates(page.getActor(), new Vector2());
                    page.scrollTo(position.x, position.y - 100, all.getWidth(), 144, false, true);
                    page.updateVisualScroll();
                    tapActor(mode);
                    if (view.getInteractionMode() != com.lzt841.gdxui.markdown.MarkdownView.InteractionMode.TOUCH)
                        throw new IllegalStateException("Markdown showcase touch-mode switch did not change input mode");
                    tapActor(all);
                    com.lzt841.gdxui.widget.UiButton copy = main.stage().getRoot().findActor("demo-markdown-copy");
                    if (copy.isDisabled() || !view.getPlainText().equals(view.getSelectedText()))
                        throw new IllegalStateException("Markdown showcase select-all did not update the Copy command");
                    tapActor(copy);
                    if (!view.getSelectedText().equals(Gdx.app.getClipboard().getContents()))
                        throw new IllegalStateException("Markdown showcase Copy did not reach the system clipboard");
                });
            }
            configureNext();
        }

        private void add(String name, Runnable configure) { shots.add(new Shot(name, configure)); }

        private void page(boolean dark, String page, String query) {
            closePopups(main.stage().getRoot());
            while (main.context().overlays().dismissTop()) { }
            main.stage().setKeyboardFocus(null);
            main.context().setTheme(dark ? UiTheme.dark() : UiTheme.light());
            main.gallery().showPage(page);
            UiSelect pageSelector = main.stage().getRoot().findActor("gallery-page-selector");
            if (pageSelector != null && !page.equals(pageSelector.getSelected()))
                throw new IllegalStateException("Gallery page selector is out of sync: page=" + page
                    + ", selector=" + pageSelector.getSelected());
            if (!query.isEmpty()) ((UiTextField)main.stage().getRoot().findActor("global-search")).setText(query);
            validateStage();
        }

        private void validateStage() {
            for (Actor actor : main.stage().getRoot().getChildren())
                if (actor instanceof Layout) ((Layout)actor).validate();
        }

        private void longContentDialog(boolean dark, boolean bottom) {
            page(dark, "Components", "Text inputs");
            Table form = new Table();
            form.defaults().minWidth(0);
            for (int i = 1; i <= 40; i++) {
                form.add(new UiLabel(main.context(), "Workspace setting " + i, 12)).width(138).left().padRight(10);
                UiTextField field = new UiTextField(main.context(), "Value " + i);
                field.setText("Editable value " + i);
                form.add(field).growX().minWidth(0).height(36);
                form.row().padBottom(8);
            }
            main.context().overlays().dialog("Long form", "The header and actions stay fixed while the form scrolls.",
                form, "Apply", null);
            validateStage();
            UiScrollPane pane = main.stage().getRoot().findActor("dialog-content-scroll");
            if (pane == null) throw new IllegalStateException("Dialog content is missing its bounded scroll surface");
            pane.validate();
            if (!pane.isScrollY() || pane.getMaxY() <= 0)
                throw new IllegalStateException("Long dialog content should scroll without moving its chrome");
            if (bottom) {
                pane.setScrollY(pane.getMaxY());
                pane.updateVisualScroll();
            }
        }

        private void scaledPreferences(boolean dark, float scale) {
            page(dark, "Components", "");
            main.gallery().showPreferences();
            validateStage();
            UiSlider slider = main.stage().getRoot().findActor("preferences-uiScale");
            if (slider == null) throw new IllegalStateException("Missing UI scale slider in preferences dialog");
            slider.setValue(scale);
            validateStage();
            Actor dialog = main.stage().getRoot().findActor("ui-dialog");
            if (dialog == null || Math.abs(dialog.getWidth() - main.stage().getWidth()) > .01f
                || Math.abs(dialog.getHeight() - main.stage().getHeight()) > .01f)
                throw new IllegalStateException("Dialog mask did not resize with the scaled stage viewport");
        }

        private void scroll(float ratio) {
            UiScrollPane pane = main.stage().getRoot().findActor("page-scroll");
            pane.validate();
            pane.setScrollPercentY(ratio);
            pane.updateVisualScroll();
        }

        private void revealActor(String name) {
            validateStage();
            Actor actor = main.stage().getRoot().findActor(name);
            if (actor == null) throw new IllegalStateException("Missing demo control: " + name);
            Vector2 point = new Vector2();
            for (Actor ancestor = actor.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
                if (!(ancestor instanceof UiScrollPane)) continue;
                UiScrollPane pane = (UiScrollPane)ancestor;
                actor.localToActorCoordinates(pane.getActor(), point.set(0, 0));
                pane.scrollTo(point.x, point.y, actor.getWidth(), actor.getHeight(), false, false);
                pane.updateVisualScroll();
            }
            validateStage();
        }

        private void codeEditorScrollHandoff(boolean dark) {
            page(dark, "Code editor", "");
            com.lzt841.gdxui.editor.UiCodeEditor host = find(com.lzt841.gdxui.editor.UiCodeEditor.class);
            StringBuilder source = new StringBuilder();
            for (int i = 0; i < 180; i++) source.append("// scroll handoff fixture line ").append(i + 1)
                .append("\nint value").append(i).append(" = ").append(i).append(";\n");
            host.setText(source.toString());
            UiScrollPane parent = main.stage().getRoot().findActor("page-scroll");
            parent.validate();
            if (parent.getActor() instanceof Table) {
                Table pageContent = (Table) parent.getActor();
                pageContent.add().height(640).row();
                pageContent.invalidateHierarchy();
            }
            validateStage();
            parent.validate();
            if (!parent.isScrollY()) throw new IllegalStateException("Editor scroll fixture requires a vertically scrollable page");
            parent.setScrollY(0);
            parent.updateVisualScroll();
            com.lzt841.editor.CodeEditor editor = host.getEditor();
            editor.setScroll(0, 0);
            float editorMaxY = Math.max(0, editor.getContentHeightPixels()
                - Math.max(1, editor.getHeight() - editor.getStyle().topBarHeight - editor.getStyle().statusBarHeight));
            if (editorMaxY < editor.getLineHeight())
                throw new IllegalStateException("Editor scroll fixture did not create a tall document");
            Vector2 screen = editor.localToStageCoordinates(new Vector2(editor.getWidth() * .55f, editor.getHeight() * .5f));
            screen = main.stage().stageToScreenCoordinates(screen);
            int screenX = Math.round(screen.x), screenY = Math.round(screen.y);
            float pageBefore = parent.getScrollY();
            main.stage().mouseMoved(screenX, screenY);
            main.stage().scrolled(0, 1);
            float editorAfterInnerWheel = editor.getScrollY();
            if (editorAfterInnerWheel <= .01f || Math.abs(parent.getScrollY() - pageBefore) > .01f)
                throw new IllegalStateException("Wheel over code editor was not consumed by the editor alone: editor="
                    + editorAfterInnerWheel + ", page=" + parent.getScrollY());

            editor.setInteractionMode(CodeEditorInteractionMode.TOUCH);
            editor.setScroll(0, Math.max(0, editorMaxY - 120));
            parent.setScrollY(0);
            parent.updateVisualScroll();
            Vector2 dragStart = editor.localToStageCoordinates(new Vector2(editor.getWidth() * .55f, editor.getHeight() * .5f));
            dragStart = main.stage().stageToScreenCoordinates(dragStart);
            int startX = Math.round(dragStart.x), startY = Math.round(dragStart.y);
            float editorBeforePan = editor.getScrollY();
            float pageBeforePan = parent.getScrollY();
            main.stage().touchDown(startX, startY, 0, Input.Buttons.LEFT);
            main.stage().touchDragged(startX, startY - 42, 0);
            main.stage().touchUp(startX, startY - 42, 0, Input.Buttons.LEFT);
            if (editor.getScrollY() <= editorBeforePan + .01f
                || Math.abs(parent.getScrollY() - pageBeforePan) > .01f)
                throw new IllegalStateException("Touch pan inside the code editor did not stay with its document");

            editor.setScroll(0, editorMaxY);
            parent.setScrollY(0);
            parent.updateVisualScroll();
            dragStart = editor.localToStageCoordinates(new Vector2(editor.getWidth() * .55f, editor.getHeight() * .5f));
            dragStart = main.stage().stageToScreenCoordinates(dragStart);
            startX = Math.round(dragStart.x); startY = Math.round(dragStart.y);
            float pageBeforeEdgePan = parent.getScrollY();
            main.stage().touchDown(startX, startY, 0, Input.Buttons.LEFT);
            main.stage().touchDragged(startX, startY - 42, 0);
            main.stage().touchUp(startX, startY - 42, 0, Input.Buttons.LEFT);
            if (parent.getScrollY() <= pageBeforeEdgePan + .01f)
                throw new IllegalStateException("Touch pan at the code-editor edge did not hand off to the page");
            editor.setInteractionMode(CodeEditorInteractionMode.AUTO);
            parent.setScrollY(0);
            parent.updateVisualScroll();
            editor.setScroll(0, editorMaxY);
            float pageBeforeEdgeWheel = parent.getScrollY();
            screen = editor.localToStageCoordinates(new Vector2(editor.getWidth() * .55f, editor.getHeight() * .5f));
            screen = main.stage().stageToScreenCoordinates(screen);
            screenX = Math.round(screen.x); screenY = Math.round(screen.y);
            main.stage().mouseMoved(screenX, screenY);
            main.stage().scrolled(0, 1);
            if (parent.getScrollY() <= pageBeforeEdgeWheel + .01f)
                throw new IllegalStateException("Code editor did not pass wheel movement to its page at the bottom edge");
            validateStage();
        }

        /** Drives the public stage input path to verify real popup hit targets. */
        private void tapActor(Actor actor) {
            if (actor == null) throw new IllegalStateException("Missing picker button");
            Vector2 screen = main.stage().stageToScreenCoordinates(actor.localToStageCoordinates(
                new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f)));
            int x = Math.round(screen.x), y = Math.round(screen.y);
            main.stage().touchDown(x, y, 0, Input.Buttons.LEFT);
            main.stage().touchUp(x, y, 0, Input.Buttons.LEFT);
        }

        /** Drives a palette chip at its content coordinates. */
        private void tapColorPopup(float contentX, float contentY) {
            UiColorPicker picker = find(UiColorPicker.class);
            Vector2 anchor = picker.localToStageCoordinates(new Vector2(0, 0));
            float panelWidth = 320, panelHeight = 520, margin = 8;
            float panelX = Math.max(margin, Math.min(anchor.x, main.stage().getWidth() - panelWidth - margin));
            float below = anchor.y - panelHeight - 7;
            float preferredY = below >= margin ? below : anchor.y + picker.getHeight() + 7;
            float panelY = Math.max(margin, Math.min(preferredY, main.stage().getHeight() - panelHeight - margin));
            Vector2 screen = main.stage().stageToScreenCoordinates(new Vector2(panelX + contentX, panelY + contentY));
            int x = Math.round(screen.x), y = Math.round(screen.y);
            main.stage().touchDown(x, y, 0, Input.Buttons.LEFT);
            main.stage().touchUp(x, y, 0, Input.Buttons.LEFT);
        }

        private <T extends Actor> T find(Class<T> type) {
            T result = find(main.stage().getRoot(), type);
            if (result == null) throw new IllegalStateException("Missing fixture control: " + type.getSimpleName());
            return result;
        }

        private <T extends Actor> T find(Actor actor, Class<T> type) {
            if (type.isInstance(actor)) return type.cast(actor);
            if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) {
                T found = find(child, type); if (found != null) return found;
            }
            return null;
        }

        private void closePopups(Actor actor) {
            if (actor instanceof UiSelect) ((UiSelect)actor).close();
            if (actor instanceof UiColorPicker) ((UiColorPicker)actor).close();
            if (actor instanceof UiDateTimePicker) ((UiDateTimePicker)actor).close();
            if (actor instanceof UiFilePicker) ((UiFilePicker)actor).close();
            if (actor instanceof Group) {
                Actor[] copy = ((Group)actor).getChildren().toArray(Actor.class);
                for (Actor child : copy) closePopups(child);
            }
        }

        private void configureNext() {
            if (shotIndex < shots.size()) {
                resetGlobalMetrics();
                System.out.println("VISUAL_QA_START: " + shots.get(shotIndex).name);
                shots.get(shotIndex).configure.run();
                frame = 0;
            }
        }

        /** Each capture starts from the same design baseline; preference shots then opt into their own scale. */
        private void resetGlobalMetrics() {
            com.lzt841.gdxui.UiMetrics metrics = main.context().metrics();
            metrics.setUiScale(1f);
            metrics.setFontScale(1f);
            metrics.setPaddingScale(1f);
            metrics.setMarginScale(1f);
            metrics.setSpacingScale(1f);
        }

        @Override public void render() {
            main.render();
            if (shotIndex < shots.size()) {
                if (++frame > 600) throw new IllegalStateException("Visual fixture did not settle: "
                    + shots.get(shotIndex).name + ", pending glyphs=" + main.context().fonts().pendingGlyphCount());
                if (frame < 18 || main.context().fonts().pendingGlyphCount() > 0) return;
                if ("Canvas & graphs".equals(main.gallery().getSelectedPage())) verifyGraphHorizontalBounds();
                capture(shots.get(shotIndex).name);
                if (shots.get(shotIndex).name.endsWith("rounded-corners") && roundedPreview != null) {
                    roundedPreview.remove();
                    roundedPreview = null;
                }
                if (shots.get(shotIndex).name.endsWith("text-focused")) {
                    com.lzt841.gdxui.lwjgl3.UiLwjgl3TextInputAdapter ime =
                        (com.lzt841.gdxui.lwjgl3.UiLwjgl3TextInputAdapter) main.context().textInputAdapter();
                    System.out.println("IME_CARET_BRIDGE: available=" + ime.isCaretPlacementAvailable()
                        + ", applied=" + ime.wasLastPlacementSuccessful());
                }
                shotIndex++;
                configureNext();
            } else if (!captureNative) {
                new FileHandle(output).child("README.md").writeString(manifest.toString(), false, "UTF-8");
                System.out.println("VISUAL_QA_OK: " + shots.size() + " narrow viewport captures in " + output);
                Gdx.app.exit();
            } else if (!nativeStarted) {
                nativeStarted = true;
                nativeHost = new UiLwjgl3WindowHost((Lwjgl3Application)Gdx.app).initialVisible(false);
                handles.add(UiWindows.open(main.context(), nativeHost, "Inspector · native QA", 520, 420,
                    context -> new NativePanel(context, "inspector")));
                handles.add(UiWindows.open(main.context(), nativeHost, "Preview · native QA", 640, 480,
                    context -> new NativePanel(context, "preview")));
                for (UiWindowHandle handle : handles) if (!handle.isNative()) throw new IllegalStateException("Expected independent OS window");
            } else if (nativeDone >= 2) {
                for (UiWindowHandle handle : handles) handle.close();
                new FileHandle(output).child("README.md").writeString(manifest.toString(), false, "UTF-8");
                System.out.println("VISUAL_QA_OK: " + shots.size() + " gallery captures, 4 native-window captures in " + output);
                Gdx.app.exit();
            }
        }

        /** Horizontal overflow hides canvas commands even when every actor still has valid geometry. */
        private void verifyGraphHorizontalBounds() {
            Actor[] targets = {
                find(com.lzt841.gdxui.graph.UiCanvas.class),
                main.stage().getRoot().findActor("demo-graph-mode"),
                main.stage().getRoot().findActor("create-project")
            };
            for (Actor target : targets) {
                if (target == null) continue;
                float left = target.localToStageCoordinates(new Vector2()).x;
                float right = target.localToStageCoordinates(new Vector2(target.getWidth(), 0)).x;
                if (left < -.5f || right > main.stage().getWidth() + .5f)
                    throw new IllegalStateException("Graph workspace exceeds the viewport in "
                        + shots.get(shotIndex).name + ": " + target.getClass().getSimpleName()
                        + " [" + left + ", " + right + "] / " + main.stage().getWidth());
            }
            com.lzt841.gdxui.graph.UiWorkflow workflow = find(main.stage().getRoot(), com.lzt841.gdxui.graph.UiWorkflow.class);
            if (workflow != null) {
                List<com.badlogic.gdx.math.Rectangle> labels = new ArrayList<com.badlogic.gdx.math.Rectangle>();
                for (com.lzt841.gdxui.graph.UiWorkflow.Transition edge : workflow.getTransitions()) {
                    com.badlogic.gdx.math.Rectangle bounds = edge.getLabelBounds();
                    if (bounds.width <= 0 || bounds.height <= 0) continue;
                    for (com.badlogic.gdx.math.Rectangle previous : labels)
                        if (bounds.overlaps(previous)) throw new IllegalStateException("Workflow condition labels overlap");
                    for (com.lzt841.gdxui.graph.UiWorkflow.Step step : workflow.getSteps())
                        if (bounds.overlaps(step.bounds())) throw new IllegalStateException("Workflow label overlaps a step");
                    float left = workflow.getPanX() + bounds.x * workflow.getZoom();
                    float right = left + bounds.width * workflow.getZoom();
                    float bottom = workflow.getPanY() + bounds.y * workflow.getZoom();
                    float top = bottom + bounds.height * workflow.getZoom();
                    if (left < 7.5f || right > workflow.getWidth() - 7.5f
                        || bottom < 7.5f || top > workflow.getHeight() - 7.5f)
                        throw new IllegalStateException("Workflow label escapes the canvas viewport");
                    labels.add(bounds);
                }
            }
        }

        private void capture(String name) {
            FileHandle file = new FileHandle(output).child(name + ".png");
            file.parent().mkdirs();
            Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(file, pixmap, -1, true);
            pixmap.dispose();
            System.out.println("VISUAL_QA_CAPTURE: " + name);
            synchronized (manifest) { manifest.append("- [").append(name).append("](").append(name).append(".png)\n"); }
        }

        @Override public void resize(int width, int height) { if (main != null) main.resize(width, height); }
        @Override public void dispose() {
            if (nativeHost != null) nativeHost.dispose();
            if (main != null) main.dispose();
        }

        private final class NativePanel extends UiPanel {
            private final UiLwjgl3WindowAdapter adapter;
            private final String name;
            private int frames;
            private boolean resized;
            private int initialWidth, initialHeight;
            NativePanel(UiContext ui, String name) {
                super(ui);
                this.name = name;
                adapter = new UiLwjgl3WindowAdapter();
                setFillParent(true);
                pad(24);
                add(new UiLabel(ui, "Independent system window", 22).medium()).left().growX(); row();
                add(new UiLabel(ui, "Self-rendered title bar · native resize", 13).color(ui.theme().muted)).left().padTop(10); row();
                UiTextField field = new UiTextField(ui, "Window-local input"); field.setText("Each window owns its own stage");
                add(field).growX().height(40).padTop(24); row();
                Table longContent = new Table();
                for (int i = 1; i <= 14; i++) {
                    longContent.add(new UiLabel(ui, "Large content row " + i + " · keeps native chrome fixed", 12))
                        .growX().left().height(28).padBottom(4);
                    longContent.row();
                }
                UiScrollPane contentScroll = new UiScrollPane(ui, longContent);
                contentScroll.setName("native-window-content-scroll");
                contentScroll.setScrollingDisabled(true, false);
                contentScroll.setFadeScrollBars(false);
                add(contentScroll).grow().minSize(0).padTop(14);
            }
            @Override public void act(float delta) {
                super.act(delta);
                // GLFW can synchronously re-enter rendering from a size event.
                if (frames == 30 && !resized) { resized = true; adapter.resizeBy(120, 80); }
            }
            @Override public void draw(Batch batch, float parentAlpha) {
                super.draw(batch, parentAlpha);
                frames++;
                if (frames == 20 || frames == 50) {
                    if (frames == 20) { initialWidth = Gdx.graphics.getWidth(); initialHeight = Gdx.graphics.getHeight(); }
                    else if (Gdx.graphics.getWidth() != initialWidth + 120 || Gdx.graphics.getHeight() != initialHeight + 80)
                        throw new IllegalStateException("Native resize changed the wrong window or repeated: " + name
                            + ", actual=" + Gdx.graphics.getWidth() + "x" + Gdx.graphics.getHeight());
                    batch.flush();
                    capture("native/" + name + (frames == 20 ? "-initial" : "-resized"));
                    if (frames == 50) nativeDone++;
                }
            }
        }
    }

    private static String slug(String text) { return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("-$", ""); }

    /** Real-renderer fixture for pill, circular and rectangular nine-patch corners. */
    private static final class RoundedCornerPreview extends Actor {
        private final UiContext ui;
        private final UiTheme theme;
        RoundedCornerPreview(UiContext ui, boolean dark, float width, float height) {
            this.ui = ui;
            this.theme = dark ? UiTheme.dark() : UiTheme.light();
            setBounds(0, 0, width, height);
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            float a = parentAlpha * getColor().a;
            ui.renderer().rect(batch, 0, 0, getWidth(), getHeight(), theme.background, a);
            float panelX = (getWidth() - 930) * .5f, panelY = (getHeight() - 600) * .5f;
            ui.renderer().shadow(batch, panelX, panelY, 930, 600, 18, a);
            ui.renderer().roundRect(batch, panelX, panelY, 930, 600, 18, theme.surface, a);
            ui.renderer().border(batch, panelX, panelY, 930, 600, 18, 1, theme.border, a);
            ui.fonts().drawMedium(batch, "Rounded rectangle geometry", panelX + 32, panelY + 556,
                24, theme.text, a);
            ui.fonts().draw(batch, "Pills · circles · small controls · large surfaces", panelX + 32,
                panelY + 524, 13, theme.muted, a);

            sample(batch, "Control", panelX + 34, panelY + 420, 124, 44, 8,
                theme.accent, theme);
            sample(batch, "Pill", panelX + 184, panelY + 420, 124, 44, 22,
                theme.accent, theme);
            sample(batch, "Track", panelX + 334, panelY + 431, 48, 22, 11,
                theme.success, theme);
            sample(batch, "Circle", panelX + 408, panelY + 425, 34, 34, 17,
                theme.warning, theme);
            sample(batch, "Compact", panelX + 472, panelY + 431, 120, 22, 11,
                theme.danger, theme);
            sample(batch, "Wide pill", panelX + 622, panelY + 420, 270, 44, 22,
                theme.accent, theme);

            float cardY = panelY + 88;
            ui.renderer().shadow(batch, panelX + 34, cardY, 260, 190, 14, a);
            ui.renderer().roundRect(batch, panelX + 34, cardY, 260, 190, 14, theme.surfaceAlt, a);
            ui.renderer().border(batch, panelX + 34, cardY, 260, 190, 14, 1, theme.border, a);
            ui.fonts().drawMedium(batch, "Surface · r14", panelX + 54, cardY + 156, 15, theme.text, a);
            ui.fonts().draw(batch, "Uniform edge and corner", panelX + 54, cardY + 130, 12, theme.muted, a);

            ui.renderer().roundRect(batch, panelX + 324, cardY, 212, 190, 10, theme.surfaceAlt, a);
            ui.renderer().border(batch, panelX + 324, cardY, 212, 190, 10, 2, theme.accent, a);
            ui.fonts().drawMedium(batch, "Outline · r10", panelX + 344, cardY + 156, 15, theme.text, a);
            ui.fonts().draw(batch, "Two-pixel stroke", panelX + 344, cardY + 130, 12, theme.muted, a);

            ui.renderer().roundRect(batch, panelX + 568, cardY, 328, 190, 2, theme.surfaceAlt, a);
            ui.renderer().border(batch, panelX + 568, cardY, 328, 190, 2, 1, theme.border, a);
            ui.fonts().drawMedium(batch, "Nearly square · r2", panelX + 588, cardY + 156, 15, theme.text, a);
            ui.fonts().draw(batch, "Small radii keep their shape", panelX + 588, cardY + 130, 12, theme.muted, a);
        }
        private void sample(Batch batch, String label, float x, float y, float w, float h,
                            float radius, Color color, UiTheme palette) {
            ui.renderer().roundRect(batch, x, y, w, h, radius, color, 1);
            ui.fonts().draw(batch, label, x, y - 18, 10, palette.muted, 1);
        }
    }

    private static UiFileSystemAdapter fixtureFiles() {
        return new UiFileSystemAdapter() {
            @Override public List<Entry> roots() { return Arrays.asList(new Entry("Workspace", "/workspace", Kind.DIRECTORY)); }
            @Override public List<Entry> list(String path) {
                if (!"/workspace".equals(path)) return new ArrayList<Entry>();
                return Arrays.asList(new Entry("assets", "/workspace/assets", Kind.DIRECTORY),
                    new Entry("documents", "/workspace/documents", Kind.DIRECTORY),
                    new Entry("src", "/workspace/src", Kind.DIRECTORY),
                    new Entry("README.md", "/workspace/README.md", Kind.FILE),
                    new Entry("application.json", "/workspace/application.json", Kind.FILE),
                    new Entry("design-tokens.json", "/workspace/design-tokens.json", Kind.FILE),
                    new Entry("report-2026.csv", "/workspace/report-2026.csv", Kind.FILE));
            }
            @Override public String parent(String path) { return "/workspace".equals(path) ? null : "/workspace"; }
        };
    }
}
