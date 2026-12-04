import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.TimeUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiColorPicker;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextArea;
import com.lzt841.gdxui.widget.UiTextField;
import com.lzt841.gdxui.widget.UiScrollPane;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Actual GL + Stage input. Touch mode is simulated, without OS pointer or native keyboard injection. */
public final class PickerInputExperienceQaLauncher extends UiApplication {
    private static final String FIELD_TEXT = "alpha beta 中文 👩🏽‍💻 selection";
    private static final String AREA_TEXT = "alpha beta\nsecond line\n中文与彩色表情 👩🏽‍💻\nFourth line\nFifth line\nSixth line\nSeventh line";
    private static final Color INITIAL = Color.valueOf("3377CCFF");
    private static final Color TRANSLUCENT = Color.valueOf("D54C7A66");
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("capture\twidth\theight\n");
    private int index, frames, phase, expectedIndex;
    private boolean finished;
    private UiTextField field;
    private UiTextArea area;
    private UiFilePicker file;
    private UiColorPicker color;
    private UiScrollPane outer;
    private float scrollBefore;
    private Vector2 point;

    private static final class Step {
        final String name;
        final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) {
            this.name = name; this.setup = setup; this.action = action; this.verify = verify;
        }
    }
    private PickerInputExperienceQaLauncher(int w, int h, String output) { width = w; height = h; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int w = Integer.parseInt(args[0]), h = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI picker and text input experience QA"); config.setWindowedMode(w, h);
        config.setDecorated(false); config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new PickerInputExperienceQaLauncher(w, h, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Picker/input GL QA ").append(width).append('x').append(height)
            .append("\nTouch uses explicit widget TOUCH mode and real Stage pointer dispatch.\n")
            .append("No user files are accessed: the file browser uses an in-memory filesystem.\n");
        for (final boolean dark : new boolean[] {false, true}) {
            final String p = dark ? "dark/" : "light/";
            add(p + "field-touch-long-press-menu", () -> { base(dark, "Touch text field · long press"); mountField(); }, () -> {
                longPress(field, fieldPoint(2));
            }, () -> {
                check("alpha".equals(field.selectedText()), "Long press selects the touched Latin word");
                check(touchToolbar() != null && stage.getKeyboardFocus() == field,
                    "Long press release opens the floating toolbar without transferring editor focus");
            });
            add(p + "field-touch-handles", this::dismissMenus, () -> { }, () -> {
                check(stage.getKeyboardFocus() == field && field.hasSelection(), "Closing the menu restores selected field focus and touch handles");
            });
            add(p + "field-handle-stationary", () -> { field.setSelection(0, 5); }, () -> {
                point = fieldHandle(5).add(4, 0); down(point, 0); move(point, 0); up(point, 0);
            }, () -> {
                check("alpha".equals(field.selectedText()), "Grabbing the expanded handle hit area does not move the selection");
                check(field.getCaretPosition() == 5 && field.model().getAnchor() == 0, "The moving end remains the active caret");
            });
            add(p + "field-handle-extended", () -> { }, () -> {
                Vector2 from = fieldHandle(5), to = fieldHandle(10); drag(from, to);
            }, () -> check(field.model().getAnchor() == 0 && field.getCaretPosition() == 10,
                "Dragging the end handle extends the selection while retaining the opposite endpoint"));
            add(p + "field-second-pointer", () -> { field.setSelection(0, 0); }, () -> {
                down(fieldPoint(2), 0); expectedIndex = field.getCaretPosition();
                down(fieldPoint(9), 1);
                check(field.getCaretPosition() == expectedIndex, "A second pointer cannot reposition the first pointer's caret");
                up(fieldPoint(9), 1); up(fieldPoint(2), 0);
            }, () -> {
                check(field.getCaretPosition() == expectedIndex, "First pointer release retains the caret");
                StringBuilder longText = new StringBuilder();
                for (int i = 0; i < 10; i++) longText.append("alpha beta ");
                field.setText(longText.toString()); field.selectAll();
                check(!(Boolean)invoke(field, "selectionEndpointVisible", new Class<?>[] {int.class}, 0),
                    "Horizontal scrolling hides a selection endpoint outside the text viewport");
                check((Boolean)invoke(field, "selectionEndpointVisible", new Class<?>[] {int.class}, field.getText().length()),
                    "The visible end handle remains available at the horizontal edge");
                Vector2 hidden = fieldHandle(0); Vector2 hiddenLocal = field.stageToLocalCoordinates(new Vector2(hidden));
                check(((Number)invoke(field, "handleAt", new Class<?>[] {float.class, float.class}, hiddenLocal.x, hiddenLocal.y)).intValue() == 0,
                    "The hidden horizontal handle cannot intercept pointer input");
            });
            add(p + "field-disabled-pending-long-press", () -> { field.setText(FIELD_TEXT); field.setSelection(0, 0); }, () -> {
                down(fieldPoint(2), 0); field.setDisabled(true); set(field, "pointerDownAt", TimeUtils.millis() - 700);
                stage.act(.01f); up(fieldPoint(2), 0);
            }, () -> check(ui.overlays().contextMenuCount() == 0 && ((Number)get(field, "activePointer")).intValue() == -1,
                "Disabling clears the pending long press and pointer ownership"));
            add(p + "field-disabled-open-menu", () -> field.setDisabled(false), () -> {
                longPress(field, fieldPoint(2)); check(touchToolbar() != null, "Toolbar is open before disabling");
                field.setDisabled(true);
            }, () -> check(touchToolbar() == null, "Disabling closes the field's already-open toolbar"));

            add(p + "area-touch-long-press-menu", () -> { base(dark, "Multiline text · touch selection"); mountArea(); }, () -> {
                longPress(area, areaTextPoint(2));
            }, () -> {
                check("alpha".equals(area.selectedText()), "Area long press selects the touched word");
                check(touchToolbar() != null && stage.getKeyboardFocus() == area,
                    "Area long press release opens its toolbar without transferring editor focus");
            });
            add(p + "area-touch-handles", this::dismissMenus, () -> { }, () ->
                check(stage.getKeyboardFocus() == area && area.hasSelection(), "Area touch handles retain focus after menu dismissal"));
            add(p + "area-handle-stationary", () -> { area.model().setSelection(0, 5); }, () -> {
                point = areaHandle(5).add(3, 0); down(point, 0); move(point, 0); up(point, 0);
            }, () -> {
                check("alpha".equals(area.selectedText()), "A stationary handle drag stays on the same rendered row");
                check(area.model().getCaret() == 5 && area.model().getAnchor() == 0, "Area caret follows the moving endpoint");
            });
            add(p + "area-handle-next-row", () -> { }, () -> {
                Vector2 from = areaHandle(5), to = areaHandle(15); drag(from, to);
            }, () -> check(area.model().getAnchor() == 0 && area.model().getCaret() == 15,
                "A handle drag crosses a line break without moving the fixed endpoint"));
            add(p + "area-second-pointer", () -> { area.model().setSelection(0, 0); }, () -> {
                down(areaTextPoint(2), 0); expectedIndex = area.model().getCaret(); down(areaTextPoint(16), 1);
                check(area.model().getCaret() == expectedIndex, "A second area pointer cannot replace the active caret");
                up(areaTextPoint(16), 1); up(areaTextPoint(2), 0);
            }, () -> check(area.model().getCaret() == expectedIndex, "Area caret survives both releases"));
            add(p + "area-font-200-selection", () -> {
                ui.metrics().setFontScale(2); area.model().setSelection(0, 21); stage.setKeyboardFocus(area);
            }, () -> { }, () -> {
                Rectangle first = areaCaret(0), second = areaCaret(11);
                near(40, first.y - second.y, "200% typography uses a matching 40-pixel line step");
                near(36, second.height, "200% caret and selection height use 36 pixels");
                check(area.model().getSelectionStart() == 0 && area.model().getSelectionEnd() == 21,
                    "Typography changes retain the logical selection");
            });
            add(p + "area-font-200-hit-and-scroll", () -> { }, () -> {
                area.model().setSelection(0, 0);
                tap(areaTextPoint(15));
            }, () -> {
                check(area.model().getCaret() == 15, "200% second-row pointer hit uses the rendered row and glyph advances");
                float before = area.getScrollLine(); stage.setScrollFocus(area); stage.scrolled(0, 1);
                check(area.getScrollLine() > before, "Scaled area retains its independent wheel scroll range");
                area.model().setSelection(0, 21);
                verifyHiddenAreaHandle(0); verifyHiddenAreaHandle(21);
                verifyNoHandlePixelsOutsideArea();
            });
            add(p + "area-disabled-open-menu", () -> { ui.metrics().setFontScale(1); area.model().setSelection(0, 0); area.setScrollLine(0); }, () -> {
                longPress(area, areaTextPoint(2)); area.setDisabled(true);
            }, () -> check(ui.overlays().contextMenuCount() == 0 && touchToolbar() == null,
                "Disabling an area closes its toolbar and cancels selection gesture state"));
            add(p + "area-touch-inner-before-edge", () -> { base(dark, "Touch scrolling · editor yields at its boundary"); mountNestedArea(); }, () -> {
                area.setScrollLine(3); outer.setScrollY(0); outer.updateVisualScroll();
                point = area.localToStageCoordinates(new Vector2(90, 75)); down(point, 0); move(new Vector2(point).add(0, 20), 0);
            }, () -> {
                near(4, area.getScrollLine(), "The editor consumes its own first 20-pixel drag");
                near(0, outer.getScrollY(), "The ancestor stays fixed while the editor has room");
                up(new Vector2(point).add(0, 20), 0);
            });
            add(p + "area-touch-edge-handoff", () -> { }, () -> {
                area.setScrollLine(10000); float maximum = area.getScrollLine(); area.setScrollLine(maximum - 1);
                outer.setScrollY(0); outer.updateVisualScroll();
                point = area.localToStageCoordinates(new Vector2(90, 75));
                down(point, 0); move(new Vector2(point).add(0, 70), 0);
                check(Math.abs(area.getScrollLine() - maximum) < .05f, "Editor reaches its own bottom edge");
            }, () -> {
                near(50, outer.getScrollY(), "Only the 50-pixel remainder of the 70-pixel crossing reaches the ancestor");
                check(((Number)get(area, "activePointer")).intValue() == -1, "Ancestor takeover cancels the editor's pointer focus");
                up(new Vector2(point).add(0, 70), 0); outer.cancel();
            });
            add(p + "area-wheel-partial-handoff", () -> { }, () -> {
                stage.cancelTouchFocus(); outer.cancel(); outer.setScrollY(0); outer.updateVisualScroll();
                area.setScrollLine(10000); float maximum = area.getScrollLine(); area.setScrollLine(maximum - 1);
                stage.setScrollFocus(area); stage.scrolled(0, 1); scrollBefore = outer.getScrollY();
            }, () -> check(scrollBefore > 0 && outer.getScrollY() == scrollBefore,
                "A wheel frame crossing the editor boundary forwards its unused fraction once"));

            add(p + "file-grid-down", () -> { base(dark, "File browser · grid keyboard navigation"); mountFiles(false); }, () -> {
                key(Input.Keys.HOME); key(Input.Keys.DOWN); expectedIndex = columns();
            }, () -> check(selectedFile() == expectedIndex, "Down moves one displayed grid row"));
            add(p + "file-grid-right", () -> { }, () -> { key(Input.Keys.RIGHT); expectedIndex++; }, () ->
                check(selectedFile() == expectedIndex, "Right moves one adjacent grid cell"));
            add(p + "file-grid-left-up", () -> { }, () -> { key(Input.Keys.LEFT); key(Input.Keys.UP); }, () ->
                check(selectedFile() == 0, "Left then Up returns to the original grid cell"));
            add(p + "file-save-name-sync", () -> { base(dark, "Save file · keyboard selection and filename"); mountFiles(true); }, () -> {
                key(Input.Keys.HOME); key(Input.Keys.DOWN); expectedIndex = columns();
            }, () -> {
                check(selectedFile() == expectedIndex, "Save grid navigates by columns");
                UiTextField name = (UiTextField)stage.getRoot().findActor("file-picker-filename");
                check(String.format(Locale.ROOT, "document-%02d.md", expectedIndex + 1).equals(name.getText()),
                    "Keyboard selection updates the save-name editor");
            });
            add(p + "file-owner-hidden", () -> { }, () -> file.setVisible(false), () ->
                check(!file.isOpen(), "Hiding a picker closes its modal browser"));

            add(p + "color-edit-icon-alpha-preset", () -> { base(dark, "Color presets · complete RGBA"); mountColor(); }, () -> {
                tapColorSwatch(0);
            }, () -> {
                UiButton edit = (UiButton)stage.getRoot().findActor("color-picker-edit-presets");
                check(edit.getText().isEmpty() && get(edit, "icon") == UiIcon.EDIT, "Preset edit action uses the shared compact edit icon");
                check(edit.getWidth() <= 48, "Edit action retains a compact touch target");
                check(INITIAL.equals(color.getValue()), "Preset selection remains a draft until confirmation");
                check(TRANSLUCENT.equals(get(popup(color), "draft")), "Applying a saved preset restores its alpha byte");
            });
            add(p + "color-alpha-committed", () -> { }, () -> tapActor(stage.getRoot().findActor("color-picker-confirm")), () ->
                check(!color.isOpen() && TRANSLUCENT.equals(color.getValue()), "The real confirm button commits all four preset channels"));
            add(p + "color-presets-edit-confirm", () -> color.open(), () -> {
                UiTextField hex = (UiTextField)stage.getRoot().findActor("color-picker-hex");
                hex.setText("#55A97A44"); stage.setKeyboardFocus(hex); key(Input.Keys.ENTER);
                tapActor(stage.getRoot().findActor("color-picker-edit-presets")); tapColorSwatch(1);
            }, () -> check(Color.valueOf("55A97A44").equals(((Color[])get(popup(color), "draftSwatches"))[1]),
                "Edit-icon mode changes the selected draft palette slot"));
            add(p + "color-edited-palette-saved", () -> { }, () -> tapActor(stage.getRoot().findActor("color-picker-confirm")), () ->
                check(Color.valueOf("55A97A44").equals(color.getSwatches()[1]), "Confirm saves the edited preset with transparency"));
        }
        next();
    }

    private void base(boolean dark, String title) {
        dismissMenus(); if (file != null) file.close(); if (color != null) color.close();
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.clear();
        field = null; area = null; file = null; color = null; outer = null;
        ui.metrics().setFontScale(1); ui.setLocale(Locale.ENGLISH); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        UiLabel heading = new UiLabel(ui, title, 16).medium(); heading.setBounds(20, height - 54, width - 40, 34); stage.addActor(heading);
        UiLabel description = new UiLabel(ui, width + " × " + height + " · actual GL · Stage pointer/keyboard input", 11);
        description.setBounds(20, height - 80, width - 40, 22); stage.addActor(description);
    }
    private void mountField() {
        field = new UiTextField(ui).interactionMode(UiTextField.InteractionMode.TOUCH).text(FIELD_TEXT);
        field.setBounds(24, height - 180, Math.min(560, width - 48), 48); stage.addActor(field); stage.setKeyboardFocus(field);
    }
    private void mountArea() {
        area = new UiTextArea(ui).interactionMode(UiTextArea.InteractionMode.TOUCH).text(AREA_TEXT);
        area.setBounds(24, height - 340, Math.min(660, width - 48), 210); stage.addActor(area); stage.setKeyboardFocus(area);
        area.model().setSelection(0, 0); area.setScrollLine(0);
    }
    private void mountFiles(boolean save) {
        file = new UiFilePicker(ui, fixtureFiles()).mode(save ? UiFilePicker.Mode.SAVE_FILE : UiFilePicker.Mode.OPEN_FILE)
            .gridView(true).setValue("/workspace/document-02.md");
        file.setBounds(24, height - 160, Math.min(320, width - 48), 44); stage.addActor(file); file.open();
    }
    private void mountNestedArea() {
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= 30; i++) text.append("Line ").append(i).append(" · scrolling text\n");
        area = new UiTextArea(ui).interactionMode(UiTextArea.InteractionMode.TOUCH).text(text.toString());
        Table content = new Table(); content.top().left();
        content.add(area).growX().height(170).row();
        content.add(new UiLabel(ui, "Outer document content", 13)).growX().height(650).row();
        outer = new UiScrollPane(ui, content); outer.setScrollingDisabled(true, false);
        outer.setSmoothScrolling(false); outer.setFadeScrollBars(false);
        outer.setBounds(24, height - 460, Math.min(660, width - 48), 330); stage.addActor(outer); outer.validate();
        outer.setScrollY(0); outer.updateVisualScroll(); area.model().setCaret(0, false); area.setScrollLine(0);
    }
    private void mountColor() {
        color = new UiColorPicker(ui, INITIAL).swatches(TRANSLUCENT, Color.BLUE, Color.WHITE, Color.BLACK);
        color.setBounds(24, height - 160, Math.min(260, width - 48), 44); stage.addActor(color); color.open();
    }
    private void longPress(Actor actor, Vector2 at) {
        down(at, 0); set(actor, "pointerDownAt", TimeUtils.millis() - 700); stage.act(.01f); up(at, 0);
    }
    private Vector2 fieldPoint(int offset) {
        float x = 12 + ui.fonts().advance(field.getText().substring(0, offset), 13) - number(field, "scroll");
        return field.localToStageCoordinates(new Vector2(x, field.getHeight() * .5f));
    }
    private Vector2 fieldHandle(int offset) {
        Vector2 p = fieldPoint(offset);
        p.x += offset == field.model().getSelectionStart() ? -9 : 9;
        p.y = field.localToStageCoordinates(new Vector2(0, (field.getHeight() - 18 * ui.fonts().getScaleMultiplier()) * .5f - 9)).y;
        return p;
    }
    private Rectangle areaCaret(int offset) {
        int a = area.model().getAnchor(), c = area.model().getCaret();
        area.model().setCaret(offset, false); Rectangle rectangle = area.getCaretBounds(); area.model().setSelection(a, c); return rectangle;
    }
    private Vector2 areaTextPoint(int offset) {
        Rectangle r = areaCaret(offset);
        return new Vector2(r.x, r.y + 15 * ui.fonts().getScaleMultiplier());
    }
    private Vector2 areaHandle(int offset) {
        Vector2 local = (Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, offset);
        local.x += offset == area.model().getSelectionStart() ? -9 : 9; local.y -= 9;
        return area.localToStageCoordinates(local);
    }
    private void verifyHiddenAreaHandle(int offset) {
        check(!(Boolean)invoke(area, "selectionEndpointVisible", new Class<?>[] {int.class}, offset),
            "The scrolled-out endpoint " + offset + " is excluded from handle painting");
        Vector2 handle = (Vector2)invoke(area, "selectionHandlePosition", new Class<?>[] {int.class}, offset);
        check(((Number)invoke(area, "handleAt", new Class<?>[] {float.class, float.class}, handle.x, handle.y)).intValue() == 0,
            "The scrolled-out endpoint " + offset + " has no handle hit target");
    }
    private void verifyNoHandlePixelsOutsideArea() {
        // Compare actual GL pixels with and without the selected endpoints.
        // The text/selection can change inside the editor, but hidden handles
        // must not change its surrounding title or background pixels.
        int anchor = area.model().getAnchor(), caret = area.model().getCaret();
        super.render();
        Pixmap selected = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        Pixmap cleared = null;
        try {
            area.model().setSelection(0, 0); super.render();
            cleared = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            Vector2 lower = screen(area.localToStageCoordinates(new Vector2(0, 0)));
            Vector2 upper = screen(area.localToStageCoordinates(new Vector2(area.getWidth(), area.getHeight())));
            float scaleX = selected.getWidth() / (float)Gdx.graphics.getWidth();
            float scaleY = selected.getHeight() / (float)Gdx.graphics.getHeight();
            int left = (int)Math.floor(Math.min(lower.x, upper.x) * scaleX) - 6;
            int right = (int)Math.ceil(Math.max(lower.x, upper.x) * scaleX) + 6;
            int bottom = selected.getHeight() - (int)Math.ceil(Math.max(lower.y, upper.y) * scaleY) - 6;
            int top = selected.getHeight() - (int)Math.floor(Math.min(lower.y, upper.y) * scaleY) + 6;
            int differences = 0;
            for (int y = 0; y < selected.getHeight(); y++) for (int x = 0; x < selected.getWidth(); x++) {
                if (x >= left && x <= right && y >= bottom && y <= top) continue;
                if (selected.getPixel(x, y) != cleared.getPixel(x, y)) differences++;
            }
            check(differences == 0, "Scrolled-out selection endpoints change zero framebuffer pixels outside the editor");
        } finally {
            area.model().setSelection(anchor, caret); selected.dispose(); if (cleared != null) cleared.dispose();
        }
    }
    private int columns() { return ((Number)invoke(popup(file), "gridColumns", new Class<?>[0])).intValue(); }
    private int selectedFile() { return ((Number)get(popup(file), "selected")).intValue(); }
    private void tapColorSwatch(int index) {
        Object popup = popup(color);
        float sx = number(popup, "x") + 16 + index % 5 * (288f / 5) + (288f / 5 - 28) * .5f + 14;
        float sy = number(popup, "y") + (index < 5 ? 112 : 68) + 14;
        tap(new Vector2(sx, sy));
    }
    private Actor touchToolbar() { return stage.getRoot().findActor("touch-selection-toolbar"); }
    private void dismissMenus() {
        while (ui.overlays().contextMenuCount() > 0) ui.overlays().dismissTop();
        if (touchToolbar() != null) key(Input.Keys.ESCAPE);
    }
    private void tapActor(Actor actor) {
        if (actor == null) throw new AssertionError("Required button is absent");
        tap(actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f)));
    }
    private Vector2 screen(Vector2 p) { return stage.stageToScreenCoordinates(new Vector2(p)); }
    private void down(Vector2 at, int pointer) { Vector2 s = screen(at); stage.touchDown(Math.round(s.x), Math.round(s.y), pointer, Input.Buttons.LEFT); }
    private void move(Vector2 at, int pointer) { Vector2 s = screen(at); stage.touchDragged(Math.round(s.x), Math.round(s.y), pointer); }
    private void up(Vector2 at, int pointer) { Vector2 s = screen(at); stage.touchUp(Math.round(s.x), Math.round(s.y), pointer, Input.Buttons.LEFT); }
    private void tap(Vector2 at) { down(at, 0); up(at, 0); }
    private void drag(Vector2 from, Vector2 to) {
        down(from, 0);
        for (int i = 1; i <= 10; i++) move(new Vector2(from).lerp(to, i / 10f), 0);
        up(to, 0);
    }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() {
        frames = phase = 0;
        try { System.out.println("PICKER_INPUT_START " + steps.get(index).name); steps.get(index).setup.run(); }
        catch (RuntimeException | AssertionError e) { fail(e); }
    }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 18 || !ready && frames < 900) return;
            check(ready, "Glyph generation and texture upload queues settle before input/capture");
            if (phase == 0) { steps.get(index).action.run(); phase = 1; frames = 0; return; }
            steps.get(index).verify.run(); super.render(); capture(steps.get(index).name + ".png"); writeReports();
            if (++index < steps.size()) next();
            else { finished = true; System.out.println("PICKER_INPUT_EXPERIENCE_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
        } catch (RuntimeException | AssertionError e) { fail(e); }
    }
    private void capture(String name) {
        FileHandle image = new FileHandle(output).child(name); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(image, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');
        System.out.println("PICKER_INPUT_CAPTURE " + name);
    }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');
    }
    private void near(float expected, float actual, String message) { check(Math.abs(expected - actual) < .75f, message + " [" + expected + " / " + actual + "]"); }
    private void writeReports() {
        FileHandle directory = new FileHandle(output); directory.mkdirs();
        directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
    private void fail(Throwable error) {
        finished = true; report.append("FAIL ").append(steps.get(index).name).append(": ").append(error).append('\n');
        try { capture(steps.get(index).name + "-FAILED.png"); } catch (Throwable ignored) { }
        writeReports(); throw new IllegalStateException("Picker input experience QA failed at " + steps.get(index).name, error);
    }
    private static Object popup(Object owner) { Object popup = get(owner, "popup"); if (popup == null) throw new AssertionError("Picker is closed"); return popup; }
    private static float number(Object owner, String name) { return ((Number)get(owner, name)).floatValue(); }
    private static Object get(Object owner, String name) {
        try { Field field = declaredField(owner.getClass(), name); field.setAccessible(true); return field.get(owner); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static void set(Object owner, String name, Object value) {
        try { Field field = declaredField(owner.getClass(), name); field.setAccessible(true); field.set(owner, value); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static Field declaredField(Class<?> type, String name) throws NoSuchFieldException {
        while (type != null) { try { return type.getDeclaredField(name); } catch (NoSuchFieldException ignored) { type = type.getSuperclass(); } }
        throw new NoSuchFieldException(name);
    }
    private static Object invoke(Object owner, String name, Class<?>[] types, Object... values) {
        try { Method method = owner.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(owner, values); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static UiFileSystemAdapter fixtureFiles() {
        return new UiFileSystemAdapter() {
            @Override public List<Entry> roots() { return Collections.singletonList(new Entry("QA workspace", "/workspace", Kind.DIRECTORY)); }
            @Override public List<Entry> list(String path) {
                List<Entry> entries = new ArrayList<Entry>();
                for (int i = 1; i <= 24; i++) {
                    String name = String.format(Locale.ROOT, "document-%02d.md", i); entries.add(new Entry(name, "/workspace/" + name, Kind.FILE));
                }
                return entries;
            }
            @Override public String parent(String path) { return path != null && path.startsWith("/workspace/") ? "/workspace" : null; }
        };
    }
}
