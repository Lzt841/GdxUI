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
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Real framebuffer captures and Stage gesture dispatch; no physical mobile/IME simulation claims. */
public final class TouchTextSelectionQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("capture\twidth\theight\n");
    private UiTextField field;
    private UiTextArea area;
    private UiScrollPane outer;
    private UiScrollPane inner;
    private UiOverlays.Dialog dialog;
    private int current, phase, frames, expectedCaret;
    private float beforeScroll;
    private Vector2 held;
    private boolean finished;
    private static final String TEXT = "Native touch · 中文 👩🏽‍💻 alpha beta gamma";
    private static final String LINES = "专业触摸选字 👩🏽‍💻\nalpha beta gamma\n中文、表情与多行编辑\nDrag the handles to adjust\n选择完成后自动显示菜单\nTouch selection stays focused\nSeventh line\nEighth line\nNinth line";
    private static final class Step {
        final String name; final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) { this.name = name; this.setup = setup; this.action = action; this.verify = verify; }
    }
    private TouchTextSelectionQaLauncher(int width, int height, String output) { this.width = width; this.height = height; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int w = Integer.parseInt(args[0]), h = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI touch text selection QA"); config.setWindowedMode(w, h);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new TouchTextSelectionQaLauncher(w, h, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Touch text selection: actual GL, explicit TOUCH interaction mode, real Stage pointer events.\n")
            .append("Desktop gesture regression only; Android/iOS devices and soft keyboards are not exercised.\n");
        for (final boolean dark : new boolean[] {false, true}) {
            String p = dark ? "dark/" : "light/";
            add(p + "field-insertion-handle", () -> base(dark, "单光标手柄 · Tap to place caret"), () -> tap(textPoint(field, 7)), () -> {
                check(!field.hasSelection() && field.getCaretPosition() == 7, "Tap places the caret at a grapheme boundary");
                check(toolbar() == null, "Initial tap exposes an insertion knob without prematurely opening actions");
                check(layer() != null, "Touch chrome is mounted above the editor clip");
            });
            add(p + "field-insertion-drag-magnifier", () -> { }, () -> {
                held = handle(field, field.getCaretPosition(), 0); down(held);
                held.add(24, 0); move(held); expectedCaret = field.getCaretPosition();
            }, () -> {
                check(!field.hasSelection() && expectedCaret > 7, "Insertion knob moves only the caret");
                check(toolbar() == null, "Actions remain hidden while the finger is dragging");
                check(num(field, "selectionHandle") == 3, "Insertion drag owns a dedicated pointer state");
            });
            add(p + "field-insertion-release-menu", () -> { }, () -> up(held), () -> {
                checkToolbar(field); check(!field.hasSelection(), "Releasing insertion handle retains collapsed selection");
            });
            add(p + "field-longpress-held", () -> resetField("alpha beta 中文 👩🏽‍💻 gamma"), () -> {
                held = textPoint(field, 2); down(held); expire(field); stage.act(.01f);
            }, () -> {
                check("alpha".equals(field.selectedText()), "Hold initially selects a word");
                check(toolbar() == null, "A held long press leaves room for continuous drag selection");
                check(stage.getKeyboardFocus() == field, "The active editor keeps keyboard and IME focus");
            });
            add(p + "field-longpress-release-menu", () -> { }, () -> up(held), () -> {
                check("alpha".equals(field.selectedText()), "Long press release retains the selected word"); checkToolbar(field);
            });
            add(p + "field-extended-selection", () -> { }, () -> {
                Vector2 from = handle(field, 5, 1), to = handle(field, 10, 1); drag(from, to);
            }, () -> { check("alpha beta".equals(field.selectedText()), "End handle extends the selection"); checkToolbar(field); });
            add(p + "field-existing-selection-held", () -> { }, () -> {
                held = textPoint(field, 2); down(held); expire(field); stage.act(.01f);
            }, () -> {
                check("alpha beta".equals(field.selectedText()), "Long press inside an existing selection never replaces it with one word");
                check(toolbar() == null, "Existing selection menu waits for release");
            });
            add(p + "field-existing-selection-menu", () -> { }, () -> up(held), () -> {
                check(field.model().getAnchor() == 0 && field.getCaretPosition() == 10, "Both original endpoints survive the hold and release");
                checkToolbar(field);
            });
            add(p + "field-external-knob-grab", () -> { field.setHeight(36); }, () -> {
                held = handle(field, 10, 1);
                Vector2 local = field.stageToLocalCoordinates(new Vector2(held));
                check(local.y <= 0, "Knob center lies at or beyond the editor bottom edge");
                int previous = field.getCaretPosition(); down(held); move(held);
                check(field.getCaretPosition() == previous, "Grabbing an external knob does not jump");
            }, () -> check(num(field, "selectionHandle") == 2, "Overlay forwards exterior hit targets to the owning editor"));
            add(p + "field-crossed-handles", () -> { }, () -> {
                Vector2 target = handle(field, 0, 1).add(-9, 0); move(target); up(target);
            }, () -> {
                check(field.model().getAnchor() == 0 && field.getCaretPosition() > 0, "Crossing never collapses or splits a grapheme");
                checkToolbar(field);
            });
            add(p + "field-blank-tap-clears-selection", () -> {
                resetField("alpha beta"); field.selectAll();
            }, () -> tap(field.localToStageCoordinates(new Vector2(field.getWidth() - 16, field.getHeight() * .5f))), () -> {
                check(!field.hasSelection() && field.getCaretPosition() == field.getText().length(), "Tapping blank space after selected text collapses to the text end");
                check(toolbar() == null, "A blank-area tap does not restore selection actions");
                check(stage.getKeyboardFocus() == field, "Collapsing selection retains text input focus");
            });
            add(p + "field-text-tap-clears-selection", () -> field.setSelection(0, 10), () -> tap(textPoint(field, 2)), () -> {
                check(!field.hasSelection() && field.getCaretPosition() == 2, "A short tap inside selected text places a single caret on release");
                check(toolbar() == null, "A short tap does not reopen the long-press action menu");
            });
            add(p + "field-edge-autoscroll", () -> {
                resetField("alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu");
                field.setWidth(Math.min(260, width - 48)); field.setCaretPosition(0, false); field.setSelection(0, 5);
            }, () -> {
                held = handle(field, 5, 1); down(held);
                held = field.localToStageCoordinates(new Vector2(field.getWidth() + 24, 0)); move(held);
                expectedCaret = field.getCaretPosition();
                for (int i = 0; i < 12; i++) stage.act(.05f);
            }, () -> {
                check(field.getCaretPosition() > expectedCaret, "Stationary edge finger continues horizontal selection without move events");
                check(field.model().getAnchor() == 0, "Autoscroll retains the fixed endpoint"); up(held); checkToolbar(field);
            });
            add(p + "area-multiline-handles-menu", () -> base(dark, "多行文本域 · Selection actions"), () -> {
                stage.setKeyboardFocus(area); area.model().setSelection(0, 32);
                held = handle(area, 32, 1); down(held); move(held); up(held);
            }, () -> { check(area.model().getAnchor() == 0 && area.model().getCaret() == 32, "Multiline grab retains original endpoints"); checkToolbar(area); });
            add(p + "area-existing-selection-held", () -> { }, () -> {
                held = textPoint(area, 4); down(held); expire(area); stage.act(.01f);
            }, () -> {
                check(area.model().getAnchor() == 0 && area.model().getCaret() == 32, "Multiline hold preserves the selection");
                check(toolbar() == null, "Selection actions hide while the pointer remains held");
            });
            add(p + "area-existing-selection-menu", () -> { }, () -> up(held), () -> { checkToolbar(area); check(area.model().getCaret() == 32, "Release does not reselect a word"); });
            add(p + "area-handle-magnifier", () -> { }, () -> {
                held = handle(area, 32, 1); down(held); held.add(18, -20); move(held);
            }, () -> {
                check(area.model().getAnchor() == 0 && area.model().getCaret() > 32, "Handle crosses a visual row while keeping its opposite endpoint");
                check(toolbar() == null && num(area, "selectionHandle") != 0, "Magnifier replaces the toolbar during an active drag");
            });
            add(p + "area-handle-release-menu", () -> { }, () -> up(held), () -> checkToolbar(area));
            add(p + "area-blank-row-clears-selection", () -> {
                area.text("alpha\nbeta"); area.model().selectAll(); area.setScrollLine(0);
            }, () -> tap(area.localToStageCoordinates(new Vector2(area.getWidth() - 20, 34))), () -> {
                check(!area.hasSelection() && area.model().getCaret() == area.getText().length(), "Blank space below the document clears selection instead of preserving a clamped final index");
                check(toolbar() == null, "Blank rows hide selection actions");
            });
            add(p + "area-line-tail-clears-selection", () -> {
                area.model().selectAll(); area.setScrollLine(0);
            }, () -> {
                Vector2 tail = textPoint(area, 5); tail.x = area.localToStageCoordinates(new Vector2(area.getWidth() - 20, 0)).x; tap(tail);
            }, () -> {
                check(!area.hasSelection() && area.model().getCaret() == 5, "Blank space after a selected first row places the caret at that row end");
                check(toolbar() == null, "A line-tail tap exits range selection");
            });
            add(p + "area-emoji-selection", () -> {
                area.text(LINES); stage.setKeyboardFocus(area); area.model().setSelection(0, 0); area.setScrollLine(0);
            }, () -> {
                int emoji = area.getText().indexOf("👩"), end = UiTextBoundary.next(area.getText(), emoji);
                area.model().setSelection(emoji, end);
                held = handle(area, end, 1); down(held); move(held); up(held);
            }, () -> { check("👩🏽‍💻".equals(area.selectedText()), "ZWJ emoji retains the complete grapheme"); checkToolbar(area); });
            add(p + "area-scaled-chinese-menu", () -> { ui.setLocale("zh-CN"); ui.metrics().setFontScale(2); }, () -> {
                area.model().setSelection(0, 4); area.setScrollLine(0);
                held = handle(area, 4, 1); down(held); move(held); up(held);
            }, () -> {
                checkToolbar(area); check("复制".equals(((UiButton)stage.getRoot().findActor("touch-selection-copy")).getText()), "Toolbar follows live localization");
                verifyButtons(toolbar());
            });
            add(p + "area-live-density-menu", () -> {
                ui.metrics().setUiScale(1.25f);
                for (Actor actor : stage.getRoot().getChildren()) {
                    if (actor instanceof UiLabel) {
                        actor.setY(stage.getHeight() - height + actor.getY()); actor.setWidth(stage.getWidth() - 40);
                    }
                }
                field.setBounds(24, stage.getHeight() - 211, Math.min(650, stage.getWidth() - 48), 48);
                area.setBounds(24, Math.max(40, stage.getHeight() - 544), Math.min(650, stage.getWidth() - 48),
                    Math.min(240, stage.getHeight() - 344));
            }, () -> stage.act(.05f), () -> {
                checkToolbar(area); verifyButtons(toolbar());
                check(area.model().getSelectionStart() == 0 && area.model().getSelectionEnd() == 4,
                    "Live UI density changes keep the selected range and reflow the already-open action bar");
            });
            add(p + "area-edge-autoscroll-nested", () -> mountNested(dark), () -> {
                area.model().setSelection(0, 5); area.setScrollLine(0); held = handle(area, 5, 1); down(held);
                held = area.localToStageCoordinates(new Vector2(100, -35)); move(held); expectedCaret = area.model().getCaret();
                for (int i = 0; i < 12; i++) stage.act(.05f);
            }, () -> {
                check(area.model().getCaret() > expectedCaret && area.getScrollLine() > 0, "Held edge scrolls the multiline editor");
                near(0, outer.getScrollY(), "Selection handle never scrolls the ancestor");
                up(held); checkToolbar(area);
            });
            add(p + "area-scrolled-selection-middle-menu", () -> {
                area.model().selectAll(); area.setScrollLine(10);
            }, () -> {
                held = textPoint(area, area.getText().indexOf("Line 12") + 3);
                down(held); expire(area); stage.act(.01f); up(held);
            }, () -> {
                check(area.model().getSelectionStart() == 0 && area.model().getSelectionEnd() == area.getText().length(),
                    "Holding the middle of a scrolled selection preserves the entire range even with both endpoints outside the viewport");
                checkToolbar(area);
            });
            add(p + "dialog-selection-menu", () -> mountDialog(dark), () -> {
                stage.setKeyboardFocus(field); field.setSelection(0, 10);
                held = handle(field, 10, 1); down(held); move(held); up(held);
            }, () -> { checkToolbar(field); check(ui.overlays().dialogCount() == 1, "Floating touch menu does not dismiss its parent dialog"); });
            add(p + "dialog-copy-keeps-selection", () -> { }, () -> tapActor(stage.getRoot().findActor("touch-selection-copy")), () -> {
                check("alpha beta".equals(Gdx.app.getClipboard().getContents()), "Copy action uses the complete retained selection");
                check("alpha beta".equals(field.selectedText()), "Copy keeps text selected");
                check(toolbar() == null && stage.getKeyboardFocus() == field, "Copy dismisses actions and leaves input focus in place");
                check(ui.overlays().dialogCount() == 1, "Action tap does not close the modal");
            });
            add(p + "disabled-closes-chrome", () -> { }, () -> {
                held = textPoint(field, 2); down(held); expire(field); stage.act(.01f); up(held); field.setDisabled(true); stage.act(.01f);
            }, () -> check(toolbar() == null && layer() == null, "Disabling removes all handles, action surfaces and capture listeners"));
            add(p + "scroll-direct-nested-handoff", () -> mountScrollTracking(dark), () -> {
                inner.setScrollY(inner.getMaxY() - 12); inner.updateVisualScroll();
                held = inner.localToStageCoordinates(new Vector2(60, 72)); down(held); held.add(0, 40); move(held);
                near(inner.getMaxY(), inner.getVisualScrollY(), "The inner pane immediately consumes its final 12 pixels");
                near(28, outer.getVisualScrollY(), "The ancestor immediately consumes only the remaining 28 pixels");
            }, () -> {
                near(inner.getScrollY(), inner.getVisualScrollY(), "Direct finger motion has no trailing smoothing in the child");
                near(outer.getScrollY(), outer.getVisualScrollY(), "Direct handoff has no trailing smoothing in the ancestor");
            });
            add(p + "scroll-direct-next-frame", () -> { }, () -> {
                held.add(0, 20); move(held);
                near(48, outer.getVisualScrollY(), "The next 20-pixel finger move adds exactly 20 despite ancestor repositioning"); up(held);
            }, () -> near(48, outer.getVisualScrollY(), "A held then released pan does not replay a stale fling"));
            add(p + "scroll-press-stops-inertia", () -> {
                outer.setScrollY(0); outer.updateVisualScroll(); outer.fling(1, 0, 800); stage.act(.04f);
            }, () -> {
                beforeScroll = outer.getVisualScrollY();
                held = outer.localToStageCoordinates(new Vector2(60, 24)); down(held); stage.act(.1f);
                check(!outer.isFlinging(), "Touch down stops current inertia immediately");
                near(beforeScroll, outer.getVisualScrollY(), "Content stays under the pressed finger"); up(held);
            }, () -> near(beforeScroll, outer.getVisualScrollY(), "Release without a pan leaves content stationary"));
            add(p + "scrollbar-direct-tracking", () -> { beforeScroll = outer.getScrollY(); }, () -> {
                held = outer.localToStageCoordinates(new Vector2(outer.getWidth() - 3, 90)); down(held); held.add(0, -20); move(held);
                check(outer.getScrollY() > beforeScroll, "Dragging the vertical thumb downward advances the document");
                near(outer.getScrollY(), outer.getVisualScrollY(), "Scrollbar dragging also bypasses wheel easing"); up(held);
            }, () -> near(outer.getScrollY(), outer.getVisualScrollY(), "Thumb release has no delayed interpolation"));
        }
        next();
    }
    private void base(boolean dark, String title) {
        stage.cancelTouchFocus(); if (dialog != null) { dialog.close(); dialog = null; }
        stage.setKeyboardFocus(null); stage.clear(); field = null; area = null; outer = null;
        ui.metrics().setUiScale(1); ui.setLocale("zh-CN"); ui.metrics().setFontScale(1); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        Gdx.app.getClipboard().setContents("clipboard 示例");
        newLabel(title, 20, height - 52, 17);
        newLabel("真实 GL 渲染 · " + width + " × " + height + " · 触摸模式手势回归", 20, height - 82, 11);
        newLabel("输入框  /  TEXT FIELD", 24, height - 146, 12);
        field = new UiTextField(ui).interactionMode(UiTextField.InteractionMode.TOUCH).text(TEXT);
        field.setBounds(24, height - 211, Math.min(650, width - 48), 48); stage.addActor(field);
        field.setCaretPosition(0, false);
        newLabel("文本域  /  MULTILINE EDITOR", 24, height - 283, 12);
        area = new UiTextArea(ui).interactionMode(UiTextArea.InteractionMode.TOUCH).wrap(true).text(LINES);
        area.setBounds(24, Math.max(40, height - 544), Math.min(650, width - 48), Math.min(240, height - 344)); stage.addActor(area);
        area.model().setCaret(0, false); area.setScrollLine(0);
        stage.setKeyboardFocus(field);
    }
    private void resetField(String text) {
        dismissToolbar(); field.setHeight(48); field.setWidth(Math.min(650, width - 48)); field.setText(text);
        field.setCaretPosition(0, false); stage.setKeyboardFocus(field);
    }
    private void mountNested(boolean dark) {
        base(dark, "边缘连续拖选 · Nested scrolling"); field.setVisible(false); area.remove();
        StringBuilder lines = new StringBuilder(); for (int i = 0; i < 60; i++) lines.append("Line ").append(i).append(" · 中文和表情 👩🏽‍💻\n");
        area = new UiTextArea(ui).interactionMode(UiTextArea.InteractionMode.TOUCH).text(lines.toString());
        Table content = new Table(); content.top().left(); content.add(area).growX().minWidth(0).height(190).row();
        content.add(new UiLabel(ui, "外层滚动内容 · Handles retain gesture ownership", 12).wrap(true)).growX().minWidth(0).height(650);
        outer = new UiScrollPane(ui, content); outer.setScrollingDisabled(true, false); outer.setSmoothScrolling(false);
        outer.setBounds(24, height - 440, width - 48, 260); stage.addActor(outer); outer.validate(); outer.updateVisualScroll();
        stage.setKeyboardFocus(area); area.model().setCaret(0, false); area.setScrollLine(0);
    }
    private void mountDialog(boolean dark) {
        base(dark, "对话框内触摸操作 · Floating actions");
        field = new UiTextField(ui).interactionMode(UiTextField.InteractionMode.TOUCH).text("alpha beta gamma");
        area = new UiTextArea(ui).interactionMode(UiTextArea.InteractionMode.TOUCH).text("对话框内的触摸选字\n菜单保留输入焦点与选区");
        Table content = new Table(); content.defaults().minWidth(0); content.add(field).growX().height(44).padBottom(26).row();
        content.add(area).growX().height(140);
        dialog = ui.overlays().dialog("触摸选字", "拖动完成后自动显示菜单，复制不关闭对话框。", content, "完成", null);
    }
    private void mountScrollTracking(boolean dark) {
        stage.cancelTouchFocus(); if (dialog != null) { dialog.close(); dialog = null; }
        stage.setKeyboardFocus(null); stage.clear();
        ui.metrics().setUiScale(1); ui.metrics().setFontScale(1); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        newLabel("触摸滚动 · 每一帧直接跟随手指", 20, height - 52, 17);
        newLabel("嵌套边缘交接 / 打断惯性 / 滚动条直接拖动", 20, height - 82, 11);
        Table rows = new Table(); rows.top();
        for (int i = 1; i <= 14; i++) {
            UiPanel row = new UiPanel(ui); row.pad(12);
            row.add(new UiLabel(ui, "Row " + i + " · 触摸内容", 13)).growX().minWidth(0);
            rows.add(row).growX().minWidth(0).height(48).padBottom(6).row();
        }
        inner = new UiScrollPane(ui, rows);
        Table content = new Table(); content.top(); content.defaults().minWidth(0);
        content.add(new UiLabel(ui, "内层滚到底部后，余量继续传递", 12).wrap(true)).growX().height(42).row();
        content.add(inner).growX().height(180).row();
        content.add(new UiLabel(ui, "外层长内容\nOuter scrolling content", 13).wrap(true)).growX().height(850).top();
        outer = new UiScrollPane(ui, content); outer.setBounds(24, 68, width - 48, Math.min(500, height - 220));
        stage.addActor(outer); outer.validate(); inner.validate(); outer.updateVisualScroll(); inner.updateVisualScroll();
    }
    private void newLabel(String text, float x, float y, float size) {
        // Fixed-size fixture captions describe the varying typography inside
        // the editors; keep them from overlapping when the test doubles it.
        UiLabel label = new UiLabel(ui, text, size) {
            @Override public void act(float delta) { size(size / ui.fonts().getScaleMultiplier()); super.act(delta); }
        }.medium();
        label.setBounds(x, y, width - 40, 30); stage.addActor(label);
    }
    private Rectangle caret(Actor owner, int index) {
        int a, c; Rectangle bounds;
        if (owner == field) {
            a = field.model().getAnchor(); c = field.getCaretPosition(); field.model().setCaret(index, false);
            bounds = field.getCaretBounds(); field.model().setSelection(a, c);
        } else {
            a = area.model().getAnchor(); c = area.model().getCaret(); area.model().setCaret(index, false);
            bounds = area.getCaretBounds(); area.model().setSelection(a, c);
        }
        return bounds;
    }
    private Vector2 handle(Actor owner, int index, int direction) {
        Rectangle marker = caret(owner, index); return new Vector2(marker.x + direction * 9, marker.y - 9);
    }
    private Vector2 textPoint(Actor owner, int index) {
        Rectangle marker = caret(owner, index); return new Vector2(marker.x, marker.y + marker.height * .5f);
    }
    private Actor toolbar() { return stage.getRoot().findActor("touch-selection-toolbar"); }
    private Actor layer() { return stage.getRoot().findActor("touch-text-selection-layer"); }
    private void checkToolbar(Actor owner) {
        Actor toolbar = toolbar(); check(toolbar != null && toolbar.isVisible(), "Gesture release automatically shows the floating selection toolbar");
        check(stage.getKeyboardFocus() == owner, "Toolbar preserves the editor keyboard focus");
        check(ui.overlays().contextMenuCount() == 0, "Touch actions do not create a focus-trapping desktop menu");
        Vector2 lower = toolbar.localToStageCoordinates(new Vector2());
        check(lower.x >= 7 && lower.y >= 7 && lower.x + toolbar.getWidth() <= stage.getWidth() - 7
            && lower.y + toolbar.getHeight() <= stage.getHeight() - 7, "Toolbar is within viewport at this density and language");
    }
    private void verifyButtons(Actor actor) {
        if (actor instanceof UiButton) check(actor.getHeight() >= 44 && actor.getWidth() >= 44, "Touch action retains a minimum 44-pixel hit target");
        if (actor instanceof com.badlogic.gdx.scenes.scene2d.Group)
            for (Actor child : ((com.badlogic.gdx.scenes.scene2d.Group)actor).getChildren()) verifyButtons(child);
    }
    private void dismissToolbar() { if (toolbar() != null) { stage.keyDown(Input.Keys.ESCAPE); stage.keyUp(Input.Keys.ESCAPE); } }
    private Vector2 screen(Vector2 stagePoint) { return stage.stageToScreenCoordinates(new Vector2(stagePoint)); }
    private void down(Vector2 at) { Vector2 s = screen(at); stage.touchDown(Math.round(s.x), Math.round(s.y), 0, Input.Buttons.LEFT); }
    private void move(Vector2 at) { Vector2 s = screen(at); stage.touchDragged(Math.round(s.x), Math.round(s.y), 0); }
    private void up(Vector2 at) { Vector2 s = screen(at); stage.touchUp(Math.round(s.x), Math.round(s.y), 0, Input.Buttons.LEFT); }
    private void tap(Vector2 at) { down(at); up(at); }
    private void tapActor(Actor actor) { check(actor != null, "Required touch action exists"); tap(actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f))); }
    private void drag(Vector2 from, Vector2 to) { down(from); for (int i = 1; i <= 8; i++) move(new Vector2(from).lerp(to, i / 8f)); up(to); }
    private static float num(Object target, String name) { return ((Number)get(target, name)).floatValue(); }
    private static Object get(Object target, String name) {
        try { Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static void expire(Object target) {
        try { Field f = target.getClass().getDeclaredField("pointerDownAt"); f.setAccessible(true); f.setLong(target, TimeUtils.millis() - 700); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() {
        phase = frames = 0;
        try { System.out.println("TOUCH_SELECTION_START " + steps.get(current).name); steps.get(current).setup.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
    }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 12 || !ready && frames < 900) return;
            check(ready, "Incremental glyph queues settle before capture and assertions");
            if (phase == 0) { steps.get(current).action.run(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current < steps.size()) next();
            else { finished = true; System.out.println("TOUCH_TEXT_SELECTION_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
        } catch (RuntimeException | AssertionError error) { fail(error); }
    }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');
    }
    private void check(boolean success, String description) {
        if (!success) throw new AssertionError(description);
        report.append("PASS ").append(steps.get(current).name).append(": ").append(description).append('\n');
    }
    private void near(float expected, float actual, String description) { check(Math.abs(expected - actual) < .5f, description + " [" + expected + "/" + actual + "]"); }
    private void writeReports() {
        FileHandle dir = new FileHandle(output); dir.mkdirs();
        dir.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        dir.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
    private void fail(Throwable error) {
        finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n');
        try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { }
        writeReports(); throw new IllegalStateException("Touch text QA failed at " + steps.get(current).name, error);
    }
}
