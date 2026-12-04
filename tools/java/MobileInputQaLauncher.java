import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextArea;
import com.lzt841.gdxui.widget.UiTextField;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Actual GL/Stage mobile layout tests. Shaded areas are geometry, never simulated native keyboards. */
public final class MobileInputQaLauncher extends UiApplication {
    private static final int LEFT = 12, TOP = 32, RIGHT = 8, BOTTOM = 24;
    private static final String SECRET = "Nativ3! 👩🏽‍💻 密码";
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder();
    private final StringBuilder manifest = new StringBuilder("capture\twidth\theight\n");
    private int current, phase, frames;
    private boolean finished;
    private FixtureSurface surface;
    private UiTextField field, password;
    private UiTextArea area;
    private UiScrollPane inner, outer;
    private UiOverlays.Dialog dialog;
    private RecordingAdapter adapter;
    private float previousInner;
    private int expectedKeyboard;

    private static final class Step {
        final String name;
        final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) {
            this.name = name; this.setup = setup; this.action = action; this.verify = verify;
        }
    }

    private MobileInputQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI mobile input geometry QA");
        config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false);
        config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new MobileInputQaLauncher(width, height, args[2]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Actual desktop OpenGL captures of custom controls and explicit surface insets.\n")
            .append("Shaded bars represent excluded geometry. No Android/iOS status bar, soft keyboard or native IME is exercised.\n");
        for (final boolean dark : new boolean[] {false, true}) {
            String prefix = dark ? "dark/" : "light/";
            add(prefix + "safe-area", () -> base(dark, "移动端布局与安全区"), () -> { }, () -> {
                Rectangle safe = stage.getSafeBounds();
                near(LEFT, safe.x, "Left cutout is excluded"); near(BOTTOM, safe.y, "Navigation inset is excluded");
                near(width - LEFT - RIGHT, safe.width, "Horizontal safe width is exact");
                near(height - TOP - BOTTOM, safe.height, "Status-bar inset is excluded");
                bounds(stage.content(), safe, "Safe content root matches physical exclusions");
                check(field.getText().contains("中文"), "Actual incremental CJK text renders inside the safe content host");
            });
            add(prefix + "password-masked", () -> base(dark, "密码输入 · 保密模式"), () -> {
                stage.setKeyboardFocus(password); password.setSelection(0, 6); password.requestNativeInput();
                Gdx.app.getClipboard().setContents("clipboard-preserved"); password.copySelection(); password.cutSelection();
            }, () -> {
                check(password.isPassword() && !password.isPasswordVisible(), "Password starts masked");
                check(SECRET.equals(password.getText()), "Copy/cut cannot alter secure text");
                check("clipboard-preserved".equals(Gdx.app.getClipboard().getContents()), "Secure copy/cut do not leak into clipboard");
                check(adapter.session != null && adapter.session.isPassword() && !adapter.session.isAutocorrectEnabled(), "Native session remains private with correction disabled");
                check(!SECRET.equals(read(password, "measuredDisplay")), "Rendered string uses masked glyphs");
            });
            add(prefix + "password-revealed", () -> { }, () -> password.passwordVisible(true), () -> {
                check(password.isPassword() && password.isPasswordVisible(), "Reveal changes presentation while retaining password privacy");
                check(password.model().getAnchor() == 0 && password.getCaretPosition() == 6, "Reveal keeps directed selection");
                check(adapter.opens == 1 && adapter.configurations > 0, "Live privacy configuration refresh keeps the original native session");
                check(adapter.session.isPassword() && adapter.session.isPasswordVisible(), "Native bridge receives secure reveal state");
                check(SECRET.equals(read(password, "measuredDisplay")), "Revealed framebuffer contains the real glyph string");
                password.copySelection();
                check("clipboard-preserved".equals(Gdx.app.getClipboard().getContents()), "Revealed password still cannot copy");
            });
            add(prefix + "ime-composition", () -> base(dark, "输入法合成文本 · 预编辑"), () -> {
                stage.setKeyboardFocus(field); field.requestNativeInput();
                String text = "正在输入 nihao";
                adapter.session.updateComposition(text, text.length(), text.length(), 5, text.length());
                field.keyboardType(Input.OnscreenKeyboardType.Email).autocorrect(false);
            }, () -> {
                check("正在输入 nihao".equals(field.getText()), "Composition updates the custom text model");
                check(field.getComposingStart() == 5 && field.getComposingEnd() == field.getText().length(), "Pre-edit range remains available for underline rendering");
                check(adapter.session.getCaretPosition() == field.getText().length(), "IME caret tracks committed/pre-edit text in UTF-16 offsets");
                check(adapter.opens == 1 && adapter.configurations >= 2, "Keyboard type switching does not replace the native editing session");
                check(adapter.session.getKeyboardType() == Input.OnscreenKeyboardType.Email, "Live keyboard hint reaches the adapter");
            });
            add(prefix + "keyboard-caret-reveal", () -> nested(dark), () -> {
                expectedKeyboard = Math.round(height * .28f); previousInner = inner.getScrollY();
                ui.setWindowInsets(LEFT, TOP, RIGHT, BOTTOM, expectedKeyboard);
            }, () -> {
                near(expectedKeyboard, stage.getVisibleBounds().y, "Visible area excludes the exact keyboard overlap");
                check(inner.getScrollY() > previousInner, "Keyboard overlap minimally scrolls the inner editor host");
                check(field.getCaretBounds().y >= stage.getVisibleBounds().y + 7, "Focused caret is revealed above overlap");
                check(field.localToStageCoordinates(new Vector2(0, 0)).y >= stage.getVisibleBounds().y + 7, "Complete single-line editor clears the keyboard overlap");
                check(field.getCaretBounds().y + field.getCaretBounds().height <= stage.getSafeBounds().y + stage.getSafeBounds().height, "Caret remains below the top safe edge");
                near(stage.getSafeBounds().height, stage.content().getHeight(), "Keyboard does not compress the safe app root");
            });
            add(prefix + "keyboard-height-switch", () -> { }, () -> {
                previousInner = inner.getScrollY(); expectedKeyboard = Math.round(height * .40f);
                ui.setWindowInsets(LEFT, TOP, RIGHT, BOTTOM, expectedKeyboard);
            }, () -> {
                check(inner.getScrollY() > previousInner, "Switching to a taller IME scrolls the retained focus again");
                check(field.getCaretBounds().y >= stage.getVisibleBounds().y + 7, "Caret follows the changed keyboard geometry");
                check(field.localToStageCoordinates(new Vector2(0, 0)).y >= stage.getVisibleBounds().y + 7, "Complete editor clears the taller IME");
                check(stage.getKeyboardFocus() == field && adapter.opens == 1, "IME geometry switching preserves focus and session");
            });
            add(prefix + "touch-toolbar-safe-bounds", () -> base(dark, "触摸菜单 · 跟随可视区域"), () -> {
                ui.setWindowInsets(LEFT, TOP, RIGHT, BOTTOM, 120);
                hold(field, 2);
            }, () -> {
                check("alpha".equals(field.selectedText()), "Long press release selects and keeps the complete word");
                checkToolbar();
            });
            add(prefix + "live-density-font-toolbar", () -> { }, () -> {
                stage.setPixelDensity(1.1f); ui.metrics().setUiScale(1.1f); ui.metrics().setFontScale(1.4f);
                surface.invalidate(); surface.validate();
            }, () -> {
                checkToolbar();
                check("alpha".equals(field.selectedText()), "Live density and typography keep the existing range");
                near(LEFT / 1.21f, stage.getSafeBounds().x, "Pixel insets convert through density and user scale");
                bounds(stage.content(), stage.getSafeBounds(), "Safe root relayouts at live UI scale");
            });
            add(prefix + "modal-above-overlap", () -> base(dark, "对话框 · 键盘与安全区"), () -> {
                ui.setWindowInsets(LEFT, TOP, RIGHT, BOTTOM, Math.round(height * .30f));
                UiTextField dialogField = new UiTextField(ui, "输入内容").text("Dialog · 中文 👩🏽‍💻");
                UiTextArea dialogArea = new UiTextArea(ui).wrap(true).text("自绘表单与原生输入连接\n内容可以滚动，标题与按钮保留");
                Table body = new Table(); body.defaults().minWidth(0);
                body.add(dialogField).growX().height(44).padBottom(14).row();
                body.add(dialogArea).growX().height(100);
                dialog = ui.overlays().dialog("安全区域内的表单", "", body, "确认", null);
            }, this::checkDialog);
            add(prefix + "modal-live-density", () -> { }, () -> {
                stage.setPixelDensity(1.1f); ui.metrics().setUiScale(1.05f); ui.metrics().setFontScale(1.15f);
            }, () -> {
                checkDialog();
                check(ui.overlays().dialogCount() == 1, "Live scale keeps the same modal open");
            });
        }
        next();
    }

    private void base(boolean dark, String title) {
        stage.cancelTouchFocus();
        if (dialog != null) { dialog.close(); dialog = null; }
        stage.setKeyboardFocus(null);
        stage.content().clearChildren();
        // Keep the safe root attached: Stage.clear() would invalidate its retained reference.
        for (Actor actor : stage.getRoot().getChildren().toArray(Actor.class))
            if (actor != stage.content()) actor.remove();
        stage.setPixelDensity(1); ui.metrics().setUiScale(1); ui.metrics().setFontScale(1);
        ui.setLocale("zh-CN"); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        ui.setWindowInsets(LEFT, TOP, RIGHT, BOTTOM, 0);
        adapter = new RecordingAdapter(); ui.setTextInputAdapter(adapter);
        field = new UiTextField(ui, "输入中文与表情").interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta · 中文 👩🏽‍💻");
        password = new UiTextField(ui, "密码").interactionMode(UiTextField.InteractionMode.TOUCH).password(true).text(SECRET);
        area = new UiTextArea(ui, "多行文本").interactionMode(UiTextArea.InteractionMode.TOUCH).wrap(true)
            .text("输入法合成文本与光标定位\n中文、表情 👩🏽‍💻 与多行编辑\n安全区与软键盘几何独立处理");
        field.setCaretPosition(0, false); password.setCaretPosition(0, false); area.model().setCaret(0, false);
        surface = new FixtureSurface(title); surface.setFillParent(true); stage.content().addActor(surface);
        surface.validate();
        Actor shade = new GeometryOverlay(); shade.setTouchable(Touchable.disabled); stage.addActor(shade);
    }

    private void nested(boolean dark) {
        base(dark, "嵌套滚动 · 光标避让");
        surface.clearEditors();
        field = new UiTextField(ui).text("保持焦点 · IME caret").interactionMode(UiTextField.InteractionMode.TOUCH);
        WidgetGroup innerBody = new WidgetGroup() {
            @Override public float getPrefHeight() { return 900; }
            @Override public void layout() { field.setBounds(16, 650, Math.max(0, getWidth() - 32), 44); }
        };
        innerBody.addActor(field);
        inner = new UiScrollPane(ui, innerBody); inner.setScrollingDisabled(true, false); inner.setSmoothScrolling(false);
        inner.setFadeScrollBars(false);
        WidgetGroup outerBody = new WidgetGroup() {
            @Override public float getPrefHeight() { return 1000; }
            @Override public void layout() { inner.setBounds(12, 80, Math.max(0, getWidth() - 24), 300); inner.validate(); }
        };
        outerBody.addActor(inner);
        outer = new UiScrollPane(ui, outerBody); outer.setScrollingDisabled(true, false); outer.setSmoothScrolling(false);
        outer.setFadeScrollBars(false);
        outer.setBounds(16, 16, stage.content().getWidth() - 32, stage.content().getHeight() - 140);
        surface.addActor(outer); outer.validate(); outer.setScrollY(outer.getMaxY()); outer.updateVisualScroll();
        inner.validate(); inner.setScrollY(0); inner.updateVisualScroll();
        field.setCaretPosition(field.getText().length(), false); stage.setKeyboardFocus(field); field.requestNativeInput();
    }

    private final class FixtureSurface extends WidgetGroup {
        private final UiLabel title, note, fieldTitle, passwordTitle, areaTitle;
        FixtureSurface(String text) {
            title = caption(text, 17); note = caption("GL 几何回归 · 不模拟系统键盘", 11);
            fieldTitle = caption("文本与合成输入", 12); passwordTitle = caption("密码 · 显示不改变保密规则", 12);
            areaTitle = caption("文本域 · 中文与彩色表情", 12);
            addActor(title); addActor(note); addActor(fieldTitle); addActor(passwordTitle); addActor(areaTitle);
            addActor(field); addActor(password); addActor(area);
        }
        void clearEditors() {
            field.remove(); password.remove(); area.remove(); fieldTitle.remove(); passwordTitle.remove(); areaTitle.remove();
        }
        @Override public void layout() {
            float w = Math.max(0, getWidth() - 32), h = getHeight();
            title.setBounds(16, h - 48, w, 30); note.setBounds(16, h - 76, w, 24);
            if (field.getParent() == this) {
                fieldTitle.setBounds(16, h - 115, w, 24); field.setBounds(16, h - 166, w, 44);
                passwordTitle.setBounds(16, h - 221, w, 24); password.setBounds(16, h - 272, w, 44);
                areaTitle.setBounds(16, h - 325, w, 24); area.setBounds(16, Math.max(16, h - 465), w, Math.min(126, Math.max(70, h - 360)));
            }
        }
    }

    private UiLabel caption(String text, final float size) {
        return new UiLabel(ui, text, size) {
            @Override public void act(float delta) { size(size / ui.fonts().getScaleMultiplier()); super.act(delta); }
        };
    }

    private final class GeometryOverlay extends Actor {
        @Override public void draw(Batch batch, float parentAlpha) {
            Rectangle safe = stage.getSafeBounds(), visible = stage.getVisibleBounds();
            ui.renderer().rect(batch, 0, safe.y + safe.height, stage.getWidth(), Math.max(0, stage.getHeight() - safe.y - safe.height), ui.theme().accentSoft, .94f);
            ui.renderer().rect(batch, 0, 0, stage.getWidth(), safe.y, ui.theme().accentSoft, .94f);
            ui.renderer().rect(batch, 0, safe.y, safe.x, safe.height, ui.theme().accentSoft, .94f);
            ui.renderer().rect(batch, safe.x + safe.width, safe.y, Math.max(0, stage.getWidth() - safe.x - safe.width), safe.height, ui.theme().accentSoft, .94f);
            ui.fonts().draw(batch, "SAFE INSET · GEOMETRY TEST", safe.x + 10, stage.getHeight() - 9, 9, ui.theme().muted, 1);
            if (ui.keyboardHeight() > BOTTOM) {
                ui.renderer().rect(batch, 0, 0, stage.getWidth(), visible.y, ui.theme().surfaceAlt, .99f);
                ui.renderer().rect(batch, 0, Math.max(0, visible.y - 1), stage.getWidth(), 1, ui.theme().border, 1);
                ui.fonts().draw(batch, "IME OVERLAP: " + ui.keyboardHeight() + " px", 18, Math.max(50, visible.y * .57f), 12, ui.theme().muted, 1);
                ui.fonts().draw(batch, "Geometry only · no OS keyboard", 18, Math.max(28, visible.y * .57f - 25), 10, ui.theme().subtle, 1);
            }
        }
    }

    private void checkToolbar() {
        Actor toolbar = stage.getRoot().findActor("touch-selection-toolbar");
        check(toolbar != null && toolbar.isVisible(), "Touch release has an open floating editing toolbar");
        inside(toolbar, stage.getVisibleBounds(), 7, "Touch toolbar stays within the usable bounds");
        check(stage.getKeyboardFocus() == field, "Toolbar retains editor focus");
    }

    private void checkDialog() {
        check(dialog != null && dialog.getStage() == stage, "The modal remains attached");
        near(0, dialog.getX(), "Modal scrim starts at stage left"); near(0, dialog.getY(), "Modal scrim starts at stage bottom");
        near(stage.getWidth(), dialog.getWidth(), "Scrim spans the whole scaled stage width");
        near(stage.getHeight(), dialog.getHeight(), "Scrim spans the whole scaled stage height");
        Actor card = dialog.getChildren().first();
        inside(card, stage.getVisibleBounds(), 15, "Modal card fits above IME and below status/cutout insets");
    }

    private void inside(Actor actor, Rectangle rectangle, float margin, String description) {
        Vector2 point = actor.localToStageCoordinates(new Vector2());
        check(point.x >= rectangle.x + margin - .5f && point.y >= rectangle.y + margin - .5f
            && point.x + actor.getWidth() <= rectangle.x + rectangle.width - margin + .5f
            && point.y + actor.getHeight() <= rectangle.y + rectangle.height - margin + .5f, description);
    }

    private void bounds(Actor actor, Rectangle rectangle, String description) {
        near(rectangle.x, actor.getX(), description + " x"); near(rectangle.y, actor.getY(), description + " y");
        near(rectangle.width, actor.getWidth(), description + " width"); near(rectangle.height, actor.getHeight(), description + " height");
    }

    private void hold(UiTextField editor, int index) {
        editor.setCaretPosition(index, false);
        Rectangle caret = editor.getCaretBounds();
        Vector2 point = new Vector2(caret.x, caret.y + caret.height * .5f);
        Vector2 screen = stage.stageToScreenCoordinates(new Vector2(point));
        stage.touchDown(Math.round(screen.x), Math.round(screen.y), 0, Input.Buttons.LEFT);
        try { Field field = UiTextField.class.getDeclaredField("pointerDownAt"); field.setAccessible(true); field.setLong(editor, TimeUtils.millis() - 700); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        stage.act(.01f);
        stage.touchUp(Math.round(screen.x), Math.round(screen.y), 0, Input.Buttons.LEFT);
    }

    private static Object read(Object owner, String name) {
        try { Field field = owner.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(owner); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static final class RecordingAdapter implements UiTextInputAdapter {
        Session session;
        int opens, configurations;
        @Override public void open(Session value) { session = value; opens++; }
        @Override public void updateConfiguration(Object owner) { if (isOpenFor(owner)) configurations++; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { if (session != null) { Session old = session; session = null; old.closed(); } }
    }

    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() {
        phase = frames = 0;
        try { System.out.println("MOBILE_INPUT_START " + steps.get(current).name); steps.get(current).setup.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
    }

    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 14 || !ready && frames < 900) return;
            check(ready, "Incremental glyph pages settle before assertions/capture");
            if (phase == 0) { steps.get(current).action.run(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current < steps.size()) next();
            else { finished = true; System.out.println("MOBILE_INPUT_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
        } catch (RuntimeException | AssertionError error) { fail(error); }
    }

    private void check(boolean success, String description) {
        if (!success) throw new AssertionError(description);
        report.append("PASS ").append(steps.get(current).name).append(": ").append(description).append('\n');
    }
    private void near(float expected, float actual, String description) { check(Math.abs(expected - actual) < .6f, description + " [" + expected + "/" + actual + "]"); }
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
    private void fail(Throwable error) {
        finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n');
        try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { }
        writeReports(); throw new IllegalStateException("Mobile input QA failed at " + steps.get(current).name, error);
    }
}
