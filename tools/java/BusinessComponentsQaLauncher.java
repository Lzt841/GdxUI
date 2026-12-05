import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.layout.UiFlexLayout;
import com.lzt841.gdxui.layout.UiStackLayout;
import com.lzt841.gdxui.layout.UiAspectRatio;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.widget.*;
import com.lzt841.ui.demo.ComponentGallery;
import java.util.ArrayList;
import java.util.List;

/** Actual framebuffer and Stage input fixtures for the post-1.0 component expansion. */
public final class BusinessComponentsQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("capture\twidth\theight\n");
    private int current, frames, phase, changes;
    private boolean finished;
    private Table root, content;
    private UiScrollPane scroll;
    private UiForm form;
    private UiFormItem nameItem, emailItem;
    private UiTextField name, email;
    private UiRangeSlider range;
    private UiDropdown dropdown;
    private UiDescriptions details;
    private UiStatistic statistic;
    private UiResult result;
    private UiTreeSelect treeSelect;
    private UiTransfer transfer;
    private UiFlexLayout flex;
    private UiStackLayout stack;
    private UiAspectRatio aspect;
    private static final class Step {
        final String name;
        final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) {
            this.name = name; this.setup = setup; this.action = action; this.verify = verify;
        }
    }
    private BusinessComponentsQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI business components QA"); config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new BusinessComponentsQaLauncher(width, height, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.fonts().maxGlyphsPerUpdate = 256;
        for (final boolean dark : new boolean[]{false, true}) {
            String prefix = dark ? "dark/" : "light/";
            add(prefix + "form-initial", () -> form(dark, 1), () -> {}, () -> {
                check(!nameItem.hasValidated(), "Validation is deferred until submission"); geometry(form);
            });
            add(prefix + "form-errors", () -> form(dark, 1), () -> check(!form.validateForm(), "Invalid form refuses submission"), this::verifyErrors);
            add(prefix + "form-valid", () -> form(dark, 1), () -> {
                form.validateForm(); name.setText("GdxUI"); email.setText("hello@example.com");
            }, () -> { check(form.validateForm(), "Corrected values pass and clear inline errors"); geometry(form); });
            add(prefix + "range-keyboard", () -> range(dark, false), () -> {
                stage.setKeyboardFocus(range); key(Input.Keys.SPACE); key(Input.Keys.LEFT);
            }, () -> { check(range.getLowerValue() == 20 && range.getUpperValue() == 75, "Space selects upper handle and arrow changes only it"); check(changes == 1, "Keyboard edit emits exactly one change"); });
            add(prefix + "range-drag", () -> range(dark, false), () -> drag(range, track(.2f), 22, track(.4f), 22), () -> {
                check(range.getLowerValue() == 40 && range.getUpperValue() == 80, "Horizontal drag updates lower endpoint");
                check(scroll.getScrollY() == 0, "Slider drag does not move its scroll parent");
            });
            add(prefix + "range-scroll", () -> range(dark, true), () -> drag(range, track(.2f), 20, track(.2f) + 1, 110), () -> {
                check(range.getLowerValue() == 20 && range.getUpperValue() == 80 && changes == 0, "Vertical scroll over range never edits its values");
                check(scroll.getScrollY() > 0, "Vertical gesture reaches enclosing scroll pane");
            });
            add(prefix + "dropdown-open", () -> dropdown(dark), () -> { stage.setKeyboardFocus(dropdown); key(Input.Keys.DOWN); }, () -> {
                check(dropdown.isOpen(), "Keyboard opens the shared action menu");
                check(dropdown.getWidth() - 44 >= ui.fonts().mediumWidth(dropdown.getText(), 13), "Natural button width preserves its complete CJK caption beside the arrow");
                check(stage.getKeyboardFocus() != dropdown, "Menu action owns keyboard focus"); geometry((Group)stage.getRoot().findActor("gdxui-context-menu"));
            });
            add(prefix + "dropdown-invoke", () -> dropdown(dark), () -> { stage.setKeyboardFocus(dropdown); key(Input.Keys.DOWN); key(Input.Keys.ENTER); }, () -> {
                check(changes == 1 && !dropdown.isOpen(), "Enter invokes enabled action once and closes menu");
                check(stage.getKeyboardFocus() == dropdown, "Menu returns focus to trigger");
            });
            add(prefix + "dropdown-lifecycle", () -> dropdown(dark), this::dropdownLifecycle, () -> {
                check(!dropdown.isOpen() && ui.overlays().contextMenuCount() == 0, "Hidden owner leaves no blocking overlay");
                check(stage.getKeyboardFocus() == null, "Hidden owner cannot retain keyboard focus");
            });
            add(prefix + "descriptions", () -> details(dark, 1), () -> details.setValue(ui.tr("demo.details.status"), ui.tr("demo.details.updated")), () -> {
                check(details.size() == 4, "Updating a detail preserves insertion count");
                check(details.getColumnCount() == (width >= 600 ? 2 : 1), "Details reduce columns at narrow widths"); geometry(details);
            });
            add(prefix + "statistic", () -> statistic(dark), () -> statistic.value("13,048").trend("-2.4%", UiStatistic.Trend.DOWN), () -> {
                check("13,048".equals(statistic.getValue()) && statistic.getTrend() == UiStatistic.Trend.DOWN, "Metric and trend update independently"); geometry(statistic);
            });
            add(prefix + "result", () -> result(dark, 1), () -> {}, this::verifyResult);
            add(prefix + "form-font160", () -> form(dark, 1.6f), () -> form.validateForm(), this::verifyErrors);
            add(prefix + "descriptions-font160", () -> details(dark, 1.6f), () -> {}, () -> geometry(details));
            add(prefix + "result-font160", () -> result(dark, 1.6f), () -> {}, this::verifyResult);
            add(prefix + "tree-confirm", () -> treeSelect(dark, 1), () -> {
                stage.setKeyboardFocus(treeSelect); key(Input.Keys.DOWN);
                check(treeSelect.isOpen(), "Arrow opens the hierarchical chooser");
                UiTreeView tree = treeSelect.getTreeView();
                tree.setSelected(tree.getRoots().get(0).getChildren().get(1));
                check(treeSelect.getSelectedKey() == null, "Tree navigation only previews the new value");
                key(Input.Keys.ENTER);
            }, () -> {
                check("desktop".equals(treeSelect.getSelectedKey()) && !treeSelect.isOpen(), "Enter confirms the preview and closes chooser");
                check(stage.getKeyboardFocus() == treeSelect, "Tree confirmation restores trigger focus");
            });
            add(prefix + "tree-cancel-font160", () -> treeSelect(dark, 1.6f), () -> {
                stage.setKeyboardFocus(treeSelect); key(Input.Keys.DOWN);
                treeSelect.getTreeView().setSelected(treeSelect.getTreeView().getRoots().get(0).getChildren().get(0));
                key(Input.Keys.ESCAPE);
            }, () -> check(treeSelect.getSelectedKey() == null && !treeSelect.isOpen(), "Escape discards preview even with enlarged fonts"));
            add(prefix + "tree-popup", () -> treeSelect(dark, 1), () -> treeSelect.open(), () -> {
                check(treeSelect.isOpen(), "Tree popup is visible for framebuffer capture");
                geometry(treeSelect.getTreeView().getParent());
            });
            add(prefix + "transfer-move", () -> transfer(dark, 1, false), () -> {
                UiScrollPane pane = transfer.getScrollPane(UiTransfer.Side.SOURCE);
                Actor list = pane.getActor(); click(list, Math.min(40, list.getWidth() * .5f), list.getHeight() - 22);
                check(transfer.getSelectedCount(UiTransfer.Side.SOURCE) == 1, "Actual pointer input selects a source row");
                click(transfer.getAddButton());
            }, () -> {
                check(transfer.getTargetKeys().contains("item-0"), "Shared UiButton moves the selected key");
                geometry(transfer);
            });
            add(prefix + "transfer-large", () -> transfer(dark, 1, true), () -> {}, () -> {
                check(transfer.getRowCount(UiTransfer.Side.SOURCE) == 2000, "Complete transfer data is present");
                check(transfer.getLastDrawnRowCount(UiTransfer.Side.SOURCE) > 0 && transfer.getLastDrawnRowCount(UiTransfer.Side.SOURCE) < 20,
                    "Transfer only draws the visible rows from 2000 items");
                long count = transfer.getCaptionLayoutCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(transfer.getCaptionLayoutCount() == count, "Stable transfer rows do not rebuild caption layouts");
            });
            add(prefix + "transfer-font160", () -> transfer(dark, 1.6f, false), () -> {}, () -> geometry(transfer));
            for (final float font : new float[]{1, 1.6f}) {
                add(prefix + "layouts-" + (int)(font * 100), () -> layouts(dark, font), () -> {}, () -> {
                    geometry(content);
                    long measured = flex.getMeasurementCount() + stack.getMeasurementCount() + aspect.getMeasurementCount();
                    long placed = flex.getLayoutCount() + stack.getLayoutCount() + aspect.getLayoutCount();
                    for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                    check(measured == flex.getMeasurementCount() + stack.getMeasurementCount() + aspect.getMeasurementCount(), "Stable custom layouts retain measurements");
                    check(placed == flex.getLayoutCount() + stack.getLayoutCount() + aspect.getLayoutCount(), "Stable custom layouts do not relayout every frame");
                    Actor child = aspect.getChildren().first();
                    check(Math.abs(child.getWidth() / child.getHeight() - 16f / 9f) < .001f, "Aspect preview keeps the authored ratio");
                });
            }
            for (final String component : new String[]{"UiTreeSelect", "UiTransfer", "UiFlexLayout", "UiStackLayout", "UiAspectRatio"}) {
                add(prefix + "gallery-" + component, () -> gallery(dark, "new " + component + "("), () -> {}, () -> {
                    String name = component.equals("UiTreeSelect") ? "demo-tree-select" : component.equals("UiTransfer") ? "demo-transfer"
                        : component.equals("UiFlexLayout") ? "demo-flex-layout" : component.equals("UiStackLayout") ? "demo-stack-layout" : "demo-aspect-ratio";
                    galleryGeometry(root.findActor(name));
                });
            }
            add(prefix + "gallery-form", () -> gallery(dark, "new UiForm("), () -> {}, () -> galleryGeometry(galleryForm()));
            add(prefix + "gallery-range", () -> gallery(dark, "new UiRangeSlider("), () -> {}, () -> {
                Actor control = root.findActor("business-range-slider");
                check(control != null && control.getWidth() > 100, "Gallery range preview receives usable width");
                galleryGeometry(control);
            });
            add(prefix + "gallery-dropdown", () -> gallery(dark, "new UiDropdown("), () -> {}, () -> {
                UiDropdown control = root.findActor("business-action-dropdown");
                check(control != null && control.getWidth() <= width, "Gallery dropdown uses the standard button surface");
                galleryGeometry(control);
            });
            add(prefix + "gallery-descriptions", () -> gallery(dark, "new UiDescriptions("), () -> {}, () -> galleryGeometry(root.findActor("business-descriptions")));
            add(prefix + "gallery-statistic", () -> gallery(dark, "new UiStatistic("), () -> {}, () -> galleryGeometry(root.findActor("business-statistic")));
            add(prefix + "gallery-result", () -> gallery(dark, "new UiResult("), () -> {}, () -> galleryGeometry(root.findActor("business-result")));
            add(prefix + "gallery-form-locale", () -> gallery(dark, "new UiForm("), () -> {
                UiTextField field = root.findActor("business-form-name");
                galleryForm().validateForm(); field.setText("Preserved project"); ui.setLocale("en");
            }, () -> {
                UiTextField field = root.findActor("business-form-name");
                check("Preserved project".equals(field.getText()), "Live language change preserves entered values");
                check("Project name".equals(((UiFormItem)field.getParent()).getLabel()), "Field label follows live language change");
                check("This field is required.".equals(galleryForm().getItems().get(1).getError()), "Inline required feedback follows live language change");
                galleryGeometry(galleryForm());
            });
        }
        next();
    }
    private void base(boolean dark, float scale, String titleKey) {
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.getRoot().clearChildren();
        ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); ui.setReducedMotion(true); ui.setLocale("zh-CN"); ui.metrics().setUiScale(1); ui.metrics().setFontScale(scale);
        changes = 0;
        root = new Table(); root.top().pad(20); root.defaults().minWidth(0); root.setFillParent(true); stage.addActor(root);
        root.add(new UiLabel(ui, "", 20).medium().wrap(true).localize(titleKey)).growX().left().padBottom(20); root.row();
        content = new Table(); content.top(); content.defaults().minWidth(0);
        scroll = new UiScrollPane(ui, content); scroll.setScrollingDisabled(true, false); scroll.setSmoothScrolling(false);
        root.add(scroll).grow().minSize(0);
    }
    private void treeSelect(boolean dark, float scale) {
        base(dark, scale, "demo.treeSelect.title");
        treeSelect = new UiTreeSelect(ui, new UiTreeSelect.Node("project", "Project / 项目",
            new UiTreeSelect.Node("core", "Core UI / 核心"), new UiTreeSelect.Node("desktop", "Desktop / 桌面")))
            .localize("demo.treeSelect.placeholder");
        content.add(treeSelect).growX(); relayout();
    }
    private void transfer(boolean dark, float scale, boolean large) {
        base(dark, scale, "demo.transfer.title");
        UiTransfer.Item[] data = new UiTransfer.Item[large ? 2000 : 6];
        for (int i = 0; i < data.length; i++) data[i] = new UiTransfer.Item("item-" + i, "Module / 模块 " + i, !large && i == 5);
        transfer = new UiTransfer(ui).items(data).listHeight(120);
        content.add(transfer).growX(); relayout();
    }
    private void layouts(boolean dark, float scale) {
        base(dark, scale, "demo.flex.title");
        flex = new UiFlexLayout(ui).gap(8).add(new UiButton(ui, "A"), 1).add(new UiButton(ui, "B"), 2);
        content.add(flex).growX().height(44); content.row();
        UiPanel panel = new UiPanel(ui); panel.add(new UiLabel(ui, "Stack / 叠层", 14)).expand().top().padTop(12);
        stack = new UiStackLayout(ui).add(panel).add(new UiButton(ui, "Overlay"), Align.bottomRight);
        content.add(stack).growX().height(130).padTop(12); content.row();
        UiPanel preview = new UiPanel(ui); preview.add(new UiLabel(ui, "16 : 9", 22)).grow();
        aspect = new UiAspectRatio(ui, preview, 16f / 9f);
        content.add(aspect).growX().height(155).padTop(12); relayout();
    }
    private void form(boolean dark, float scale) {
        base(dark, scale, "demo.form.title");
        name = new UiTextField(ui, ui.tr("demo.form.placeholder")); email = new UiTextField(ui, "name@example.com");
        nameItem = new UiFormItem(ui, ui.tr("demo.form.name"), name).required(true).requiredMessage(ui.tr("demo.form.required")).help(ui.tr("demo.form.nameHelp"));
        emailItem = new UiFormItem(ui, ui.tr("demo.form.email"), email).required(true).requiredMessage(ui.tr("demo.form.required"))
            .validator(value -> value.indexOf('@') > 0 ? null : ui.tr("demo.form.invalidEmail"));
        form = new UiForm(ui).addItem(nameItem).addItem(emailItem);
        content.add(form).growX(); content.row();
        content.add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.form.submit").onClick(() -> form.validateForm())).left().padTop(16);
        relayout();
    }
    private void verifyErrors() {
        check(nameItem.hasError() && emailItem.hasError(), "All required errors are shown together");
        check(form.getItems().get(0).isStacked() == (width < 600), "Form labels adapt to available width"); geometry(form);
    }
    private void range(boolean dark, boolean scrollable) {
        base(dark, 1, "demo.range.title");
        range = new UiRangeSlider(ui, 0, 100, 5, 20, 80).onChange((lower, upper) -> changes++);
        content.add(new UiLabel(ui, ui.tr("demo.range.value", 20, 80), 16).wrap(true)).growX().left(); content.row();
        content.add(range).growX().height(44).padTop(12); content.row();
        content.add(new UiLabel(ui, ui.tr("demo.range.help"), 12).wrap(true)).growX().padTop(12); content.row();
        if (scrollable) content.add().height(height + 100);
        relayout();
    }
    private float track(float fraction) { return 7 + (range.getWidth() - 14) * fraction; }
    private void dropdown(boolean dark) {
        base(dark, 1, "demo.dropdown.title");
        dropdown = new UiDropdown(ui, ui.tr("demo.dropdown.actions"),
            UiOverlays.MenuItem.action(ui.tr("demo.dropdown.export"), () -> changes++),
            UiOverlays.MenuItem.separator(), UiOverlays.MenuItem.action(ui.tr("demo.dropdown.unavailable"), () -> changes += 100).disabled(true));
        content.add(dropdown).left(); content.row();
        content.add(new UiLabel(ui, ui.tr("demo.dropdown.help"), 12).wrap(true)).growX().padTop(16);
        relayout();
    }
    private void dropdownLifecycle() {
        UiDropdown second = new UiDropdown(ui, "Second", UiOverlays.MenuItem.action("Action", () -> {}));
        content.row(); content.add(second).left(); relayout();
        dropdown.open(); second.open(); second.close();
        check(stage.getKeyboardFocus() == second, "Replacing menu restores focus to the latest trigger");
        dropdown.open(); content.setVisible(false); dropdown.act(0);
    }
    private void details(boolean dark, float scale) {
        base(dark, scale, "demo.descriptions.title");
        details = new UiDescriptions(ui).columns(2).minColumnWidth(240)
            .put(ui.tr("demo.details.project"), "GdxUI").put(ui.tr("demo.details.platform"), "libGDX")
            .put(ui.tr("demo.details.status"), ui.tr("demo.details.ready"))
            .put(ui.tr("demo.details.note"), ui.tr("demo.details.noteValue"));
        content.add(details).growX(); relayout();
    }
    private void statistic(boolean dark) {
        base(dark, 1, "demo.statistic.title");
        statistic = new UiStatistic(ui, ui.tr("demo.statistic.label"), "12,480").suffix(ui.tr("demo.statistic.unit"))
            .trend("+12.8%", UiStatistic.Trend.UP).description(ui.tr("demo.statistic.context"));
        content.add(statistic).growX(); relayout();
    }
    private void result(boolean dark, float scale) {
        base(dark, scale, "demo.result.title");
        result = new UiResult(ui, UiResult.Status.SUCCESS, ui.tr("demo.result.heading"), ui.tr("demo.result.copy"));
        result.addActionItem(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.result.continue"))
            .addActionItem(new UiButton(ui, "").localize("demo.result.retry"));
        content.add(result).growX(); relayout();
    }
    private void verifyResult() {
        geometry(result);
        check(result.getChildren().get(1).getHeight() < 40 * ui.fonts().getScaleMultiplier(), "Short CJK result title stays on one line");
    }
    private void gallery(boolean dark, String query) {
        base(dark, 1, "demo.form.title");
        stage.getRoot().clearChildren();
        String oldPage = System.getProperty("gdxui.page"), oldQuery = System.getProperty("gdxui.query");
        System.setProperty("gdxui.page", "Components"); System.setProperty("gdxui.query", query);
        try { root = new ComponentGallery(ui); }
        finally {
            if (oldPage == null) System.clearProperty("gdxui.page"); else System.setProperty("gdxui.page", oldPage);
            if (oldQuery == null) System.clearProperty("gdxui.query"); else System.setProperty("gdxui.query", oldQuery);
        }
        ui.metrics().setUiScale(1); ui.metrics().setFontScale(1); ui.setLocale("zh-CN");
        ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); ui.setReducedMotion(true);
        root.setFillParent(true); stage.addActor(root); root.validate();
    }
    private UiForm galleryForm() {
        UiTextField field = root.findActor("business-form-name");
        check(field != null, "Gallery form preview is present");
        return (UiForm)field.getParent().getParent();
    }
    private void galleryGeometry(Actor component) {
        check(component != null, "Gallery component is present");
        Actor card = component;
        while (card != null && !(card instanceof UiPanel)) card = card.getParent();
        check(card != null, "Gallery component belongs to a preview card");
        geometry((Group)card);
        Vector2 left = card.localToStageCoordinates(new Vector2(0, 0));
        Vector2 right = card.localToStageCoordinates(new Vector2(card.getWidth(), 0));
        check(left.x >= -.6f && right.x <= stage.getWidth() + .6f, "Preview card stays within viewport horizontally");
    }
    private void relayout() { root.invalidateHierarchy(); root.validate(); scroll.validate(); content.validate(); }
    private void geometry(Group parent) {
        check(parent != null, "Expected component is attached");
        if (parent instanceof Layout) ((Layout)parent).validate();
        for (Actor child : parent.getChildren()) if (child.isVisible()) {
            check(Float.isFinite(child.getWidth()) && Float.isFinite(child.getHeight()), "Child geometry is finite");
            check(child.getX() >= -.6f && child.getRight() <= parent.getWidth() + .6f, "Child stays inside horizontal component bounds");
            check(child.getY() >= -.6f && child.getTop() <= parent.getHeight() + .6f, "Child stays inside vertical component bounds");
            if (child instanceof Group && !(child instanceof UiScrollPane)) geometry((Group)child);
        }
    }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    private void click(Actor actor) { click(actor, actor.getWidth() * .5f, actor.getHeight() * .5f); }
    private void click(Actor actor, float x, float y) { drag(actor, x, y, x, y); }
    private void drag(Actor actor, float x1, float y1, float x2, float y2) {
        Vector2 start = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(x1, y1)));
        Vector2 end = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(x2, y2)));
        stage.touchDown(Math.round(start.x), Math.round(start.y), 0, Input.Buttons.LEFT);
        stage.touchDragged(Math.round(end.x), Math.round(end.y), 0);
        stage.touchUp(Math.round(end.x), Math.round(end.y), 0, Input.Buttons.LEFT);
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() { frames = phase = 0; System.out.println("BUSINESS_COMPONENT_START " + steps.get(current).name); steps.get(current).setup.run(); }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 12 || !ready && frames < 900) return;
            check(ready, "Incremental glyphs settle before verification");
            if (phase == 0) { steps.get(current).action.run(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current == steps.size()) { finished = true; System.out.println("BUSINESS_COMPONENTS_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
            else next();
        } catch (RuntimeException | AssertionError error) {
            finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n');
            try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { }
            writeReports(); throw new IllegalStateException("Business component QA failed", error);
        }
    }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        report.append("PASS ").append(steps.get(current).name).append(": ").append(message).append('\n');
    }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');
    }
    private void writeReports() {
        FileHandle directory = new FileHandle(output); directory.mkdirs();
        directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
}
