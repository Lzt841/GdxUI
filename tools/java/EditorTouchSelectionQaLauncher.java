import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.editor.CodeEditor;
import com.lzt841.editor.CodeEditorTextRange;
import com.lzt841.editor.input.CodeEditorInteractionMode;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTextHandleStyle;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextField;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Explicit-touch regression against actual editor/document and OpenGL framebuffer. */
public final class EditorTouchSelectionQaLauncher extends UiApplication {
    private static final String TEXT = "alpha beta gamma\n中文与表情 👩🏽‍💻\nconst state = ready;\nfunction render() {\n  return state;\n}\n";
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder();
    private final StringBuilder manifest = new StringBuilder("capture\twidth\theight\n");
    private UiCodeEditor code;
    private UiTextField field;
    private UiScrollPane outer;
    private UiOverlays.Dialog dialog;
    private int current, phase, frames, expectedOffset;
    private float beforeScroll;
    private Vector2 held;
    private boolean finished;
    private static final class Step {
        final String name; final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) { this.name = name; this.setup = setup; this.action = action; this.verify = verify; }
    }
    private EditorTouchSelectionQaLauncher(int width, int height, String output) { this.width = width; this.height = height; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI editor touch selection QA"); config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new EditorTouchSelectionQaLauncher(width, height, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Actual CodeEditor and OpenGL framebuffer with explicit TOUCH mode.\n")
            .append("Desktop regression only. Physical Android/iOS keyboard and finger interaction are not certified by these captures.\n");
        for (final boolean dark : new boolean[] {false, true}) {
            String prefix = dark ? "dark/" : "light/";
            add(prefix + "field-handle-reference", () -> base(dark, "统一触摸样式 · 输入框参考"), () -> {
                stage.setKeyboardFocus(field); field.setSelection(0, 10);
                holdField(2);
            }, () -> check(stage.getRoot().findActor("touch-selection-toolbar") != null, "Core input reference uses its shared floating toolbar"));
            add(prefix + "editor-insertion-handle", () -> base(dark, "代码编辑器 · 单光标手柄"), () -> tap(text(0, 7)), () -> {
                check(!editor().hasSelection() && editor().getCursorOffset() == 7, "Ordinary touch tap places one insertion caret");
                check(layer() != null && toolbar() == null, "Insertion knob is visible without opening actions early");
                check(editor().getStyle().selectionHandleStart == null && !editor().isMagnifierEnabled(), "Generated bitmap handles and framebuffer-readback magnifier are disabled");
            });
            add(prefix + "editor-insertion-magnifier", () -> { }, () -> {
                held = handle(0, 7, UiTextHandleStyle.INSERTION); down(held); held.add(18, 0); move(held); expectedOffset = editor().getCursorOffset();
            }, () -> {
                check(!editor().hasSelection() && expectedOffset > 7, "Dragging insertion knob changes only the caret");
                check(toolbar() == null, "The text magnifier replaces actions during drag");
                check(number(helper(), "activeHandle") == UiTextHandleStyle.INSERTION, "Insertion state stays separate from range handles");
            });
            add(prefix + "editor-insertion-release-menu", () -> { }, () -> up(held), () -> { checkToolbar(); check(!editor().hasSelection(), "Insertion release retains collapsed selection"); });
            add(prefix + "editor-longpress-menu", () -> resetCode(), () -> holdCode(0, 2), () -> {
                check("alpha".equals(editor().getSelectionText()), "Long press release selects a word"); checkToolbar();
            });
            add(prefix + "editor-extended-selection", () -> { }, () -> drag(handle(0, 5, UiTextHandleStyle.END), handle(0, 10, UiTextHandleStyle.END)), () -> {
                check("alpha beta".equals(editor().getSelectionText()), "Code end handle extends the same document range"); checkToolbar();
            });
            add(prefix + "editor-existing-selection-menu", () -> { }, () -> holdCode(0, 2), () -> {
                check("alpha beta".equals(editor().getSelectionText()), "Holding selected code retains both endpoints instead of selecting one word"); checkToolbar();
            });
            add(prefix + "editor-handle-magnifier", () -> { }, () -> {
                held = handle(0, 10, UiTextHandleStyle.END); down(held); held.add(10, -editor().getLineHeight()); move(held);
            }, () -> {
                check(editor().getCursorOffset() > 10, "Handle moves across a visual row");
                check(toolbar() == null && number(helper(), "activeHandle") != 0, "The shared-style lens remains above editor clipping during drag");
            });
            add(prefix + "editor-crossed-handles", () -> {
                up(held); dismissToolbar(); editor().setSelection(0, 5, 0, 10);
            }, () -> drag(handle(0, 10, UiTextHandleStyle.END), handle(0, 2, UiTextHandleStyle.END)), () -> {
                check(editor().hasSelection() && editor().getCursorOffset() < 5, "Crossing switches the moving side without collapsing the selection"); checkToolbar();
            });
            add(prefix + "editor-scaled-chinese-menu", () -> { ui.setLocale("zh-CN"); ui.metrics().setFontScale(2); }, () -> {
                editor().setSelection(0, 0, 0, 5); holdCode(0, 2);
            }, () -> { checkToolbar(); check("alpha".equals(editor().getSelectionText()), "Large type preserves selection"); });
            add(prefix + "editor-hidden-endpoints", () -> {
                base(dark, "滚出视口的手柄 · 不绘制不命中"); editor().setText(longText()); code.validate(); editor().selectAllText(); editor().setScroll(0, editor().getLineHeight() * 25);
            }, () -> { }, () -> {
                check(editor().getSelection() != null && editor().getScrollY() > 0, "Full selection spans outside the visible document rows");
                check(layer() != null && layer().hit(30, height - 60, true) == null, "Offscreen endpoints cannot steal header taps");
                compareOutsideEditor();
            });
            add(prefix + "editor-scrolled-selection-middle-menu", () -> beforeScroll = editor().getScrollY(),
                () -> holdCode(editor().getFirstVisibleDocumentLine() + 4, 5), () -> {
                    check(longText().equals(editor().getSelectionText()), "Holding the visible middle retains the complete offscreen range");
                    near(beforeScroll, editor().getScrollY(), "Opening actions in the selection middle does not reveal a distant endpoint");
                    checkToolbar();
                });
            add(prefix + "editor-edge-autoscroll-nested", () -> nested(dark), () -> {
                editor().setSelection(0, 0, 0, 5); held = handle(0, 5, UiTextHandleStyle.END); down(held);
                check(number(helper(), "activeHandle") == UiTextHandleStyle.END, "A same-frame programmatic selection captures the shared handle immediately");
                check(!Boolean.TRUE.equals(get(editor(), "draggingEndHandle")), "The upstream invisible handle never receives the shared drag");
                held = editor().localToStageCoordinates(new Vector2(150, -38)); move(held); expectedOffset = editor().getCursorOffset();
                for (int i = 0; i < 12; i++) stage.act(.05f);
            }, () -> {
                check(editor().getCursorOffset() > expectedOffset && editor().getScrollY() > 0, "Stationary edge pointer continues selecting code on animation frames");
                near(beforeScroll, outer.getScrollY(), "Code selection handle never moves its ancestor pane");
                up(held); checkToolbar();
            });
            add(prefix + "editor-dialog-menu", () -> mountDialog(dark), () -> holdCode(0, 2), () -> {
                checkToolbar(); check(ui.overlays().dialogCount() == 1, "Editor actions retain the modal and editor focus");
            });
            add(prefix + "editor-dialog-copy", () -> { }, () -> tapActor(stage.getRoot().findActor("code-touch-selection-copy")), () -> {
                check("alpha beta".equals(Gdx.app.getClipboard().getContents()), "Code copy action uses the complete retained range");
                check("alpha beta".equals(editor().getSelectionText()) && toolbar() == null, "Copy dismisses actions while keeping the selection");
                check(ui.overlays().dialogCount() == 1 && stage.getKeyboardFocus() == editor(), "Copy neither dismisses the modal nor closes editor focus");
            });
            add(prefix + "editor-disabled-closes-chrome", () -> { }, () -> {
                holdCode(0, 2); code.setDisabled(true); stage.act(.01f);
            }, () -> check(layer() == null && toolbar() == null, "Disabling removes all code handles and toolbar listeners"));
        }
        next();
    }

    private void base(boolean dark, String title) {
        stage.cancelTouchFocus(); if (dialog != null) { dialog.close(); dialog = null; }
        if (code != null) { code.dispose(); code = null; }
        stage.setKeyboardFocus(null); stage.clear(); outer = null;
        stage.setPixelDensity(1); ui.metrics().setUiScale(1); ui.metrics().setFontScale(1); ui.setWindowInsets(0, 0, 0, 0, 0);
        ui.setLocale("zh-CN"); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); Gdx.app.getClipboard().setContents("clipboard 示例");
        label(title, 20, height - 50, 16); label("真实 GL · 同一水滴轮廓 / 18–20 尺寸 / 48 命中", 20, height - 81, 11);
        field = new UiTextField(ui).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta · 中文 👩🏽‍💻");
        field.setBounds(20, height - 147, width - 40, 44); stage.addActor(field); field.setCaretPosition(0, false);
        code = createCode(); code.setBounds(20, 40, width - 40, height - 235); stage.addActor(code); code.validate(); resetCode();
    }
    private UiCodeEditor createCode() {
        UiCodeEditor result = new UiCodeEditor(ui); result.setFileName("TouchSelection.java"); result.setLanguage(UiCodeEditor.Language.TEXT);
        result.setInteractionMode(CodeEditorInteractionMode.TOUCH); result.setText(TEXT); return result;
    }
    private void resetCode() { dismissToolbar(); editor().setText(TEXT); editor().setCursorOffset(0); code.validate(); editor().setScroll(0, 0); stage.setKeyboardFocus(editor()); }
    private void nested(boolean dark) {
        base(dark, "代码选区边缘滚动 · 嵌套容器"); code.remove(); editor().setText(longText());
        Table body = new Table(); body.top().left(); body.add(code).growX().minWidth(0).height(270).row();
        body.add(new UiLabel(ui, "祖先滚动容器 · 选区拖动保持归属", 12).wrap(true)).growX().minWidth(0).height(700);
        outer = new UiScrollPane(ui, body); outer.setScrollingDisabled(true, false); outer.setSmoothScrolling(false);
        outer.setBounds(20, 50, width - 40, height - 245); stage.addActor(outer); outer.validate(); outer.updateVisualScroll(); code.validate();
        editor().setCursorOffset(0); editor().setScroll(0, 0); beforeScroll = outer.getScrollY(); stage.setKeyboardFocus(editor());
    }
    private void mountDialog(boolean dark) {
        base(dark, "对话框内代码选字 · 保持焦点"); code.remove();
        Table body = new Table(); body.defaults().minWidth(0); body.add(code).growX().minWidth(0).height(265);
        dialog = ui.overlays().dialog("编辑代码", "", body, "完成", null); dialog.validate(); code.validate();
        editor().setSelection(0, 0, 0, 10); editor().setScroll(0, 0); stage.setKeyboardFocus(editor());
    }
    private static String longText() { StringBuilder text = new StringBuilder(); for (int i = 0; i < 60; i++) text.append("Line ").append(i).append(" · 中文 👩🏽‍💻\n"); return text.toString(); }
    private void label(String text, float x, float y, final float size) {
        UiLabel label = new UiLabel(ui, text, size) { @Override public void act(float delta) { size(size / ui.fonts().getScaleMultiplier()); super.act(delta); } };
        label.setBounds(x, y, width - 40, 28); stage.addActor(label);
    }
    private CodeEditor editor() { return code.getEditor(); }
    private Object helper() { return get(code, "touchSelection"); }
    private Actor toolbar() { return stage.getRoot().findActor("code-touch-selection-toolbar"); }
    private Actor layer() { return stage.getRoot().findActor("code-touch-selection-layer"); }
    private Vector2 text(int line, int column) {
        return editor().localToStageCoordinates(new Vector2(editor().getLocalXAt(line, column), editor().getLocalYAt(line, column) + editor().getLineHeight() * .5f));
    }
    private Vector2 handle(int line, int column, int side) {
        float x = editor().getLocalXAt(line, column), y = editor().getLocalYAt(line, column) + 2;
        return editor().localToStageCoordinates(new Vector2(UiTextHandleStyle.knobX(x, side), UiTextHandleStyle.knobY(y)));
    }
    private void holdCode(int line, int column) {
        Vector2 at = text(line, column); down(at);
        set(helper(), "downAt", TimeUtils.millis() - 700); set(editor(), "touchDownTimeNanos", TimeUtils.nanoTime() - 700_000_000L);
        stage.act(.01f); up(at); stage.act(.01f);
    }
    private void holdField(int index) {
        field.setCaretPosition(index, false); Rectangle caret = field.getCaretBounds();
        field.setSelection(0, 10); Vector2 at = new Vector2(caret.x, caret.y + caret.height * .5f); down(at);
        set(field, "pointerDownAt", TimeUtils.millis() - 700); stage.act(.01f); up(at);
    }
    private void checkToolbar() {
        Actor toolbar = toolbar(); check(toolbar != null && toolbar.isVisible(), "Release shows the code editing action bar");
        Vector2 lower = toolbar.localToStageCoordinates(new Vector2()); Rectangle visible = stage.getVisibleBounds();
        check(lower.x >= visible.x + 7 && lower.y >= visible.y + 7 && lower.x + toolbar.getWidth() <= visible.x + visible.width - 7
            && lower.y + toolbar.getHeight() <= visible.y + visible.height - 7, "Action bar fits within usable bounds at the current font scale");
        check(stage.getKeyboardFocus() == editor(), "Action buttons preserve native editor keyboard focus");
    }
    private void compareOutsideEditor() {
        CodeEditorTextRange range = editor().getSelection(); float scrollX = editor().getScrollX(), scrollY = editor().getScrollY();
        Pixmap before = ScreenUtils.getFrameBufferPixmap(0, 0, width, height);
        editor().clearSelectionRange(); super.render();
        Pixmap after = ScreenUtils.getFrameBufferPixmap(0, 0, width, height);
        Vector2 lower = stage.stageToScreenCoordinates(editor().localToStageCoordinates(new Vector2()));
        Vector2 upper = stage.stageToScreenCoordinates(editor().localToStageCoordinates(new Vector2(editor().getWidth(), editor().getHeight())));
        int left = Math.round(lower.x), right = Math.round(upper.x), top = Math.round(upper.y), bottom = Math.round(lower.y), changed = 0;
        try {
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int screenY = height - 1 - y;
                if (x >= left && x <= right && screenY >= top && screenY <= bottom) continue;
                if (before.getPixel(x, y) != after.getPixel(x, y)) changed++;
            }
        } finally { before.dispose(); after.dispose(); }
        check(changed == 0, "Hidden code endpoints change zero pixels outside the editor [" + changed + "]");
        editor().setSelection(range.startLine, range.startColumn, range.endLine, range.endColumn); editor().setScroll(scrollX, scrollY); super.render();
    }
    private void dismissToolbar() { if (toolbar() != null) { stage.keyDown(Input.Keys.ESCAPE); stage.keyUp(Input.Keys.ESCAPE); } }
    private void down(Vector2 at) { Vector2 p = stage.stageToScreenCoordinates(new Vector2(at)); stage.touchDown(Math.round(p.x), Math.round(p.y), 0, Input.Buttons.LEFT); }
    private void move(Vector2 at) { Vector2 p = stage.stageToScreenCoordinates(new Vector2(at)); stage.touchDragged(Math.round(p.x), Math.round(p.y), 0); }
    private void up(Vector2 at) { Vector2 p = stage.stageToScreenCoordinates(new Vector2(at)); stage.touchUp(Math.round(p.x), Math.round(p.y), 0, Input.Buttons.LEFT); }
    private void tap(Vector2 at) { down(at); up(at); }
    private void tapActor(Actor actor) { check(actor != null, "Required code editing action is available"); tap(actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f))); }
    private void drag(Vector2 from, Vector2 to) { down(from); for (int i = 1; i <= 8; i++) move(new Vector2(from).lerp(to, i / 8f)); up(to); }
    private static Object get(Object owner, String name) {
        try { Field field = field(owner, name); field.setAccessible(true); return field.get(owner); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static float number(Object owner, String name) { return ((Number)get(owner, name)).floatValue(); }
    private static void set(Object owner, String name, Object value) {
        try { Field field = field(owner, name); field.setAccessible(true); field.set(owner, value); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static Field field(Object owner, String name) throws NoSuchFieldException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try { return type.getDeclaredField(name); }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() {
        phase = frames = 0;
        try { System.out.println("EDITOR_TOUCH_START " + steps.get(current).name); steps.get(current).setup.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
    }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 14 || !ready && frames < 900) return;
            check(ready, "Incremental font queues settle before capture");
            if (phase == 0) { steps.get(current).action.run(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current < steps.size()) next();
            else { finished = true; System.out.println("EDITOR_TOUCH_SELECTION_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
        } catch (RuntimeException | AssertionError error) { fail(error); }
    }
    private void check(boolean success, String description) { if (!success) throw new AssertionError(description); report.append("PASS ").append(steps.get(current).name).append(": ").append(description).append('\n'); }
    private void near(float expected, float actual, String description) { check(Math.abs(expected - actual) < .5f, description + " [" + expected + "/" + actual + "]"); }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');
    }
    private void writeReports() {
        FileHandle directory = new FileHandle(output); directory.mkdirs();
        directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8"); directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
    private void fail(Throwable error) {
        finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n');
        try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { }
        writeReports(); throw new IllegalStateException("Editor touch QA failed at " + steps.get(current).name, error);
    }
    @Override public void dispose() { if (code != null) code.dispose(); super.dispose(); }
}
