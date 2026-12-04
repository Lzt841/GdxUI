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
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiColorPicker;
import com.lzt841.gdxui.widget.UiDateTime;
import com.lzt841.gdxui.widget.UiDateTimePicker;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiNumberField;
import com.lzt841.gdxui.widget.UiTextField;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Hidden real-GL picker fixtures. All submissions go through actual buttons and Stage input. */
public final class PickerButtonsQaLauncher extends UiApplication {
    private enum Kind { COLOR, MONTH, YEAR, SECOND, RANGE, FILE_SAVE, FILE_OPEN, FILE_DIRECTORY }
    private static final UiDateTime INITIAL_DATE = new UiDateTime(2026, 3, 12, 14, 35, 20);
    private static final Color INITIAL_COLOR = Color.valueOf("3377CCFF");
    private static final Color EDITED_COLOR = Color.valueOf("D54C7AFF");
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final StringBuilder report = new StringBuilder();
    private int index, frames, changes, rangeChanges;
    private boolean verified;
    private UiColorPicker color;
    private UiDateTimePicker date;
    private UiFilePicker file;
    private Kind kind;
    private String prefix;
    private Actor trigger;
    private Rectangle clippedBounds, clippedView;

    private static final class Step {
        final String name;
        final Runnable setup, verify;
        Step(String name, Runnable setup, Runnable verify) { this.name = name; this.setup = setup; this.verify = verify; }
    }

    private PickerButtonsQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI picker button QA");
        config.setWindowedMode(width, height);
        config.setDecorated(false); config.setInitialVisible(false);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        config.useVsync(false); config.setForegroundFPS(60);
        new Lwjgl3Application(new PickerButtonsQaLauncher(width, height, args[2]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true);
        ui.fonts().maxGlyphsPerUpdate = 256;
        for (final Locale locale : new Locale[]{Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE}) {
            for (final boolean dark : new boolean[]{false, true}) {
                final String fixturePrefix = locale.getLanguage() + "/" + (dark ? "dark/" : "light/");
                for (final Kind fixture : Kind.values()) {
                    final String name = fixturePrefix + fixture.name().toLowerCase(Locale.ROOT).replace('_', '-');
                    add(name + "-open", () -> openFixture(locale, dark, fixture), () -> {
                        check(isOpen(), "Trigger opens picker");
                        verifyButtons();
                        verifyTabCycle();
                        if (kind == Kind.SECOND) {
                            UiNumberField second = (UiNumberField)field(popup(), "secondEditor");
                            focusByTab(second.editor());
                            check("20".equals(second.editor().getText()), "Second precision displays the complete two-digit number");
                        }
                    });
                    add(name + "-committed", this::cancelThenSubmit, this::verifyCommit);
                }
            }
        }
        for (final Locale locale : new Locale[]{Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE}) {
            for (final Kind fixture : new Kind[]{Kind.COLOR, Kind.RANGE, Kind.FILE_SAVE}) {
                final String name = locale.getLanguage() + "/light/font-scale-160-"
                    + fixture.name().toLowerCase(Locale.ROOT).replace('_', '-');
                add(name, () -> {
                    openFixture(locale, false, fixture);
                    ui.metrics().setFontScale(1.6f); stage.act(0);
                }, () -> { verifyButtons(); verifyTabCycle(); });
            }
        }
        for (final Kind fixture : new Kind[]{Kind.COLOR, Kind.RANGE, Kind.FILE_SAVE}) {
            final String name = "en/light/live-scale-" + fixture.name().toLowerCase(Locale.ROOT).replace('_', '-');
            add(name + "-focused", () -> {
                openFixture(Locale.ENGLISH, false, fixture);
                focusByTab(button(prefix + "cancel"));
            }, this::verifyFocusedCancel);
            add(name + "-enlarged", () -> {
                ui.metrics().setFontScale(2); stage.act(0);
            }, () -> { verifyFocusedCancel(); verifyButtons(); });
            add(name + "-restored", () -> {
                focusByTab(button(prefix + "cancel"));
                ui.metrics().setFontScale(1); stage.act(0);
            }, () -> { verifyFocusedCancel(); verifyButtons(); });
        }
        if (width < 320) {
            add("en/light/color-partially-clipped", () -> {
                openFixture(Locale.ENGLISH, false, Kind.COLOR);
                ((UiTextField)named("color-picker-hex")).setText("#D54C7AFF");
                UiButton confirm = button("color-picker-confirm");
                focusByTab(confirm);
                Vector2 point = visibleCenter(confirm);
                Vector2 screen = screen(point.x, point.y);
                stage.mouseMoved(Math.round(screen.x), Math.round(screen.y));
                stage.scrolled(-1, 0);
                stage.act(0);
            }, () -> {
                clippedBounds = bounds(button("color-picker-confirm"));
                clippedView = viewBounds(popup());
                check(clippedBounds.x < clippedView.x + clippedView.width - 4
                    && clippedBounds.x + clippedBounds.width > clippedView.x + clippedView.width + 4,
                    "Navigation produces a partially clipped real confirm button");
            });
            add("en/light/color-clipped-release-cancelled", () -> {
                UiButton confirm = button("color-picker-confirm");
                Rectangle buttonRect = bounds(confirm), viewRect = viewBounds(popup());
                float startX = (Math.max(buttonRect.x, viewRect.x) + viewRect.x + viewRect.width) * .5f;
                float endX = Math.min(buttonRect.x + buttonRect.width - 2, viewRect.x + viewRect.width + 4);
                float y = Math.max(buttonRect.y, viewRect.y) + Math.min(buttonRect.height, viewRect.height) * .5f;
                check(endX > viewRect.x + viewRect.width && endX < buttonRect.x + buttonRect.width,
                    "Release point is outside the view while still inside the button rectangle");
                down(startX, y); move(endX, y); up(endX, y);
            }, () -> {
                check(color.isOpen() && changes == 0 && INITIAL_COLOR.equals(color.getValue()),
                    "Dragging a clipped press outside the view cancels activation");
            });
        }
        report.append("Picker button GL QA ").append(width).append('x').append(height).append('\n');
        next();
    }

    private void openFixture(Locale locale, boolean dark, Kind fixture) {
        closePickers();
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.clear();
        ui.setLocale(locale); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        ui.metrics().setFontScale(1);
        color = null; date = null; file = null;
        kind = fixture; changes = rangeChanges = 0;
        UiLabel title = new UiLabel(ui, fixture.name().replace('_', ' ') + "  " + width + "x" + height, 14);
        title.setBounds(10, stage.getHeight() - 36, stage.getWidth() - 20, 28); stage.addActor(title);
        switch (kind) {
            case COLOR:
                color = new UiColorPicker(ui, INITIAL_COLOR).onChange(value -> changes++);
                trigger = color; prefix = "color-picker-"; break;
            case FILE_SAVE: case FILE_OPEN: case FILE_DIRECTORY:
                UiFilePicker.Mode fileMode = kind == Kind.FILE_SAVE ? UiFilePicker.Mode.SAVE_FILE
                    : kind == Kind.FILE_OPEN ? UiFilePicker.Mode.OPEN_FILE : UiFilePicker.Mode.DIRECTORY;
                file = new UiFilePicker(ui, fixtureFiles()).mode(fileMode).extensions("md").onSelect(value -> changes++);
                if (kind == Kind.FILE_OPEN) file.setValue("/workspace/document-01.md");
                trigger = file; prefix = "file-picker-"; break;
            default:
                UiDateTimePicker.Mode mode = kind == Kind.YEAR ? UiDateTimePicker.Mode.YEAR
                    : kind == Kind.SECOND ? UiDateTimePicker.Mode.DATE_TIME : UiDateTimePicker.Mode.MONTH;
                date = new UiDateTimePicker(ui).mode(mode).precision(UiDateTimePicker.Precision.SECOND)
                    .setValue(INITIAL_DATE).onChange(value -> changes++).onRangeChange((start, end) -> rangeChanges++);
                if (kind == Kind.RANGE) date.rangeSelection(true);
                trigger = date; prefix = "date-picker-"; break;
        }
        trigger.setName("qa-picker-trigger");
        trigger.setBounds(10, stage.getHeight() - 94, Math.min(220, stage.getWidth() - 20), 44);
        stage.addActor(trigger);
        tapCenter(trigger);
    }

    private void verifyButtons() {
        UiButton cancel = button(prefix + "cancel"), confirm = button(prefix + "confirm");
        check(cancel.getVariant() == UiButton.Variant.SECONDARY && confirm.getVariant() == UiButton.Variant.PRIMARY,
            "Cancel and primary action use the shared secondary/primary variants");
        check(close(cancel.getWidth(), confirm.getWidth()) && close(cancel.getHeight(), 44)
            && close(confirm.getHeight(), 44) && close(cancel.getY(), confirm.getY()),
            "Footer actions have equal widths, 44px heights and a shared baseline");
        check(ui.tr("action.cancel").equals(cancel.getText()), "Cancel caption uses the current locale");
        String confirmKey = kind == Kind.FILE_SAVE ? "file.saveAction" : kind == Kind.FILE_OPEN ? "file.openAction"
            : kind == Kind.FILE_DIRECTORY ? "file.chooseAction" : "action.confirm";
        check(ui.tr(confirmKey).equals(confirm.getText()), "Primary caption uses the correct localized action");
        List<UiButton> footer = new ArrayList<>(), primaryRow = new ArrayList<>();
        for (Actor actor : ((Group)popup()).getChildren()) {
            if (actor instanceof UiButton && actor.isVisible() && actor.getY() >= cancel.getY() - .1f
                && actor.getY() <= cancel.getY() + 52.1f) {
                UiButton b = (UiButton)actor;
                check(!((Boolean)field(b, "leftAligned")), "Footer caption is centered: " + b.getName());
                check(close(b.getHeight(), 44), "Auxiliary actions share the 44px button height: " + b.getName());
                check(ui.fonts().mediumWidth(b.getText(), 13) <= b.getWidth() - 24 + .1f,
                    "Footer caption fits completely without ellipsis: " + b.getName());
                check(close(b.getY(), cancel.getY()) || close(b.getY(), cancel.getY() + 52),
                    "Auxiliary actions use the shared row or an 8px separated second row");
                footer.add(b);
                if (close(actor.getY(), cancel.getY())) primaryRow.add(b);
            }
        }
        for (int i = 0; i < footer.size(); i++) for (int j = i + 1; j < footer.size(); j++) {
            UiButton a = footer.get(i), b = footer.get(j);
            boolean separated = a.getX() + a.getWidth() + 7.9f <= b.getX()
                || b.getX() + b.getWidth() + 7.9f <= a.getX()
                || a.getY() + a.getHeight() + 7.9f <= b.getY()
                || b.getY() + b.getHeight() + 7.9f <= a.getY();
            check(separated, "Footer actions and auxiliary text keep at least 8px clearance");
        }
        Collections.sort(primaryRow, (a, b) -> Float.compare(a.getX(), b.getX()));
        check(primaryRow.size() >= 2 && primaryRow.get(primaryRow.size() - 1) == confirm
            && primaryRow.get(primaryRow.size() - 2) == cancel, "Cancel and primary action occupy the right end");
        if (color != null) button("color-picker-edit-presets");
        if (date != null) {
            check(button("date-picker-previous").getWidth() == 44 && button("date-picker-next").getHeight() == 44,
                "Calendar navigation uses real 44px buttons");
            if (kind == Kind.RANGE) {
                check(button("date-picker-range-start").getText().equals(ui.tr("date.rangeStart"))
                    && button("date-picker-range-end").getText().equals(ui.tr("date.rangeEnd")),
                    "Range endpoint captions share the current locale");
            } else check(button("date-picker-today").getText().equals(ui.tr("date.today")), "Today caption shares the current locale");
        }
        if (file != null) {
            for (String name : new String[]{"locations", "grid", "list", "up"}) button("file-picker-" + name);
            clickButton("file-picker-grid");
            check(file.getViewMode() == UiFilePicker.ViewMode.GRID, "Real grid button changes the file arrangement");
            clickButton("file-picker-list");
            check(file.getViewMode() == UiFilePicker.ViewMode.LIST, "Real list button restores the file arrangement");
        }
    }

    private void verifyTabCycle() {
        Actor popup = popup(); stage.setKeyboardFocus(popup);
        Set<Actor> seen = new HashSet<>();
        boolean wrapped = false;
        for (int i = 0; i < 48; i++) {
            key(Input.Keys.TAB); stage.act(0);
            Actor focus = stage.getKeyboardFocus();
            check(stage.isKeyboardNavigation(), "Captured Tab enables visible keyboard focus feedback");
            if (focus == popup) { wrapped = true; break; }
            check(focus != null && focus.isDescendantOf(popup), "Tab stays inside the open popup");
            seen.add(focus);
            Rectangle bounds = bounds(focus), visible = viewBounds(popup);
            check(bounds.overlaps(visible), "Tab reveals the focused control in the clipped viewport");
            if (bounds.width <= visible.width && bounds.height <= visible.height)
                check(bounds.x >= visible.x - .2f && bounds.y >= visible.y - .2f
                    && bounds.x + bounds.width <= visible.x + visible.width + .2f
                    && bounds.y + bounds.height <= visible.y + visible.height + .2f,
                    "Revealed focus is fully visible when it fits");
        }
        check(wrapped && seen.contains(button(prefix + "cancel")) && seen.contains(button(prefix + "confirm")),
            "Tab visits both footer actions and returns to popup keyboard navigation");
        stage.keyDown(Input.Keys.SHIFT_LEFT); key(Input.Keys.TAB); stage.keyUp(Input.Keys.SHIFT_LEFT); stage.act(0);
        check(stage.getKeyboardFocus() == button(prefix + "confirm"), "Shift+Tab returns from popup to the final action");
        stage.setKeyboardFocus(popup);
    }

    private void verifyFocusedCancel() {
        UiButton cancel = button(prefix + "cancel");
        check(stage.getKeyboardFocus() == cancel && stage.isKeyboardNavigation(),
            "Changing font size preserves the focused Cancel action and its focus ring");
        Rectangle rect = bounds(cancel), visible = viewBounds(popup());
        check(rect.x >= visible.x - .2f && rect.y >= visible.y - .2f
            && rect.x + rect.width <= visible.x + visible.width + .2f
            && rect.y + rect.height <= visible.y + visible.height + .2f,
            "Changing footer rows keeps the focused action fully visible");
    }

    private void cancelThenSubmit() {
        String initial = snapshot();
        prepareDraft();
        focusByTab(button(prefix + "cancel"));
        key(Input.Keys.ENTER);
        check(!isOpen() && changes == 0 && rangeChanges == 0 && initial.equals(snapshot()),
            "Enter on Cancel only cancels; it never commits or emits a change");
        tapCenter(trigger); stage.act(0);
        check(isOpen(), "Picker can reopen after keyboard cancellation");
        prepareDraft();
        clickButton(prefix + "confirm");
    }

    private void prepareDraft() {
        switch (kind) {
            case COLOR:
                ((UiTextField)named("color-picker-hex")).setText("#D54C7AFF"); break;
            case MONTH: case YEAR:
                tapPeriod(1);
                check(date.isOpen() && changes == 0 && INITIAL_DATE.year == date.getValue().year,
                    "Choosing a month/year remains a draft until the real confirmation button");
                break;
            case RANGE:
                tapPeriod(0); tapPeriod(1);
                check(date.isOpen() && changes == 0 && rangeChanges == 0, "Selecting both range endpoints keeps the popup open");
                break;
            case SECOND:
                ((UiNumberField)field(popup(), "hourEditor")).setValue(18);
                ((UiNumberField)field(popup(), "minuteEditor")).setValue(42);
                ((UiNumberField)field(popup(), "secondEditor")).setValue(56);
                break;
            case FILE_SAVE:
                ((UiTextField)named("file-picker-filename")).setText("report"); break;
            case FILE_OPEN:
                stage.setKeyboardFocus(popup()); key(Input.Keys.DOWN); break;
            case FILE_DIRECTORY:
                break;
        }
    }

    private void verifyCommit() {
        check(!isOpen() && changes == 1, "Real primary button commits once and closes the popup");
        switch (kind) {
            case COLOR: check(EDITED_COLOR.equals(color.getValue()), "Color confirmation commits the edited hex value"); break;
            case MONTH: check(date.getValue().equals(new UiDateTime(2026, 2, 1, 0, 0)), "Month confirmation commits the staged month"); break;
            case YEAR: check(date.getValue().equals(new UiDateTime(2018, 1, 1, 0, 0)), "Year confirmation commits the staged year"); break;
            case SECOND:
                check(date.getValue().equals(new UiDateTime(2026, 3, 12, 18, 42, 56)), "Second precision commits all three number fields"); break;
            case RANGE:
                check(rangeChanges == 1 && date.getRangeStart().equals(new UiDateTime(2026, 1, 1, 0, 0))
                    && date.getRangeEnd().equals(new UiDateTime(2026, 2, 1, 0, 0)), "Range confirmation commits both endpoints once"); break;
            case FILE_SAVE: check("/workspace/report.md".equals(file.getValue()), "Save button commits the filename and default extension"); break;
            case FILE_OPEN: check("/workspace/document-02.md".equals(file.getValue()), "Open button commits the keyboard-selected file"); break;
            case FILE_DIRECTORY: check("/workspace".equals(file.getValue()), "Directory button commits the current folder"); break;
        }
    }

    private void tapPeriod(int item) {
        Actor popup = popup(); navigateTopLeft(popup);
        float panelWidth = number(popup, "panelWidth"), panelHeight = number(popup, "panelHeight");
        int columns = kind == Kind.YEAR ? 4 : 3;
        float cellWidth = (panelWidth - 32) / columns;
        tap(number(popup, "x") + 16 + (item % columns + .5f) * cellWidth,
            number(popup, "y") + panelHeight - 112 - (item / columns + .5f) * 44);
    }

    private void navigateTopLeft(Actor popup) {
        Object viewport = field(popup, "viewport");
        if (!((Boolean)field(viewport, "scrolling"))) return;
        float left = number(viewport, "panelX") + (number(viewport, "panelWidth") - 176) * .5f;
        float y = number(viewport, "panelY") + 26;
        for (int i = 0; i < 16 && number(viewport, "scrollY") > .1f; i++) tap(left + 66, y);
        for (int i = 0; i < 16 && number(viewport, "scrollX") > .1f; i++) tap(left + 22, y);
        stage.act(0);
    }

    private void focusByTab(Actor target) {
        Actor popup = popup();
        if (stage.getKeyboardFocus() != popup && (stage.getKeyboardFocus() == null || !stage.getKeyboardFocus().isDescendantOf(popup)))
            stage.setKeyboardFocus(popup);
        for (int i = 0; stage.getKeyboardFocus() != target && i < 64; i++) { key(Input.Keys.TAB); stage.act(0); }
        check(stage.getKeyboardFocus() == target, "Tab reaches " + (target.getName() == null ? target.getClass().getSimpleName() : target.getName()));
        stage.act(0);
    }

    private void clickButton(String name) {
        UiButton button = button(name); focusByTab(button);
        Vector2 point = visibleCenter(button);
        Actor hit = stage.hit(point.x, point.y, true);
        check(hit == button || hit != null && hit.isDescendantOf(button), "Pointer reaches the revealed real button: " + name);
        tap(point.x, point.y); stage.act(0);
    }

    private Vector2 visibleCenter(Actor actor) {
        Rectangle rect = bounds(actor), view = viewBounds(popup());
        float left = Math.max(rect.x, view.x), right = Math.min(rect.x + rect.width, view.x + view.width);
        float bottom = Math.max(rect.y, view.y), top = Math.min(rect.y + rect.height, view.y + view.height);
        if (right - left < 2 || top - bottom < 2) throw new AssertionError("Control is outside the popup view: " + actor.getName());
        return new Vector2((left + right) * .5f, (bottom + top) * .5f);
    }

    private UiButton button(String name) {
        Actor actor = named(name);
        if (!(actor instanceof UiButton)) throw new AssertionError("Action must be an actual UiButton: " + name);
        return (UiButton)actor;
    }
    private Actor named(String name) {
        Actor actor = stage.getRoot().findActor(name);
        if (actor == null) throw new AssertionError("Missing named fixture control: " + name);
        return actor;
    }
    private Actor popup() { return named(prefix + "confirm").getParent(); }
    private boolean isOpen() { return color != null ? color.isOpen() : date != null ? date.isOpen() : file != null && file.isOpen(); }
    private String snapshot() {
        return color != null ? color.getValue().toString() : date != null
            ? date.getValue() + ":" + date.getRangeStart() + ":" + date.getRangeEnd() : file.getValue();
    }
    private Rectangle viewBounds(Actor popup) {
        Object viewport = field(popup, "viewport");
        return new Rectangle(number(viewport, "viewX"), number(viewport, "viewY"), number(viewport, "viewWidth"), number(viewport, "viewHeight"));
    }
    private static Rectangle bounds(Actor actor) {
        Vector2 point = actor.localToStageCoordinates(new Vector2());
        return new Rectangle(point.x, point.y, actor.getWidth(), actor.getHeight());
    }
    private void add(String name, Runnable setup, Runnable verify) { steps.add(new Step(name, setup, verify)); }
    private void next() {
        frames = 0; verified = false;
        System.out.println("PICKER_BUTTON_QA_START: " + steps.get(index).name);
        try { steps.get(index).setup.run(); } catch (RuntimeException | AssertionError error) { fail(error); }
    }
    @Override public void render() {
        super.render();
        if (++frames < (verified ? 4 : 12) || ui.fonts().pendingGlyphCount() > 0 && frames < 600) return;
        Step step = steps.get(index);
        if (!verified) {
            try {
                check(ui.fonts().pendingGlyphCount() == 0, "Glyph queue settles before verification");
                step.verify.run();
            } catch (RuntimeException | AssertionError error) { fail(error); }
            // Tab and pointer verification can reveal new glyphs; settle that final view as well.
            verified = true; frames = 0; return;
        }
        try { check(ui.fonts().pendingGlyphCount() == 0, "Final glyph queue settles before capture"); }
        catch (AssertionError error) { fail(error); }
        FileHandle image = new FileHandle(output).child(step.name + ".png"); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(image, pixels, -1, true); pixels.dispose();
        System.out.println("PICKER_BUTTON_QA_CAPTURE: " + image.path());
        if (++index < steps.size()) { next(); return; }
        closePickers();
        new FileHandle(output).child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        System.out.println("PICKER_BUTTON_QA_FINISHED: " + width + "x" + height + ", captures=" + steps.size() + ", failures=" + failures.size());
        if (!failures.isEmpty()) throw new IllegalStateException("Picker button QA failed: " + failures);
        System.out.println("PICKER_BUTTON_QA_OK"); Gdx.app.exit();
    }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');
    }
    private void fail(Throwable error) {
        String text = steps.get(index).name + ": " + error;
        failures.add(text); report.append("FAIL ").append(text).append('\n'); System.err.println("PICKER_BUTTON_QA_FAIL: " + text);
    }
    private static boolean close(float a, float b) { return Math.abs(a - b) < .1f; }
    private void tapCenter(Actor actor) {
        Vector2 point = actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f)); tap(point.x, point.y);
    }
    private Vector2 screen(float x, float y) { return stage.stageToScreenCoordinates(new Vector2(x, y)); }
    private void tap(float x, float y) { down(x, y); up(x, y); }
    private void down(float x, float y) { Vector2 p = screen(x, y); stage.touchDown(Math.round(p.x), Math.round(p.y), 0, Input.Buttons.LEFT); }
    private void move(float x, float y) { Vector2 p = screen(x, y); stage.touchDragged(Math.round(p.x), Math.round(p.y), 0); }
    private void up(float x, float y) { Vector2 p = screen(x, y); stage.touchUp(Math.round(p.x), Math.round(p.y), 0, Input.Buttons.LEFT); }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    private void closePickers() { if (color != null) color.close(); if (date != null) date.close(); if (file != null) file.close(); }
    private static float number(Object owner, String name) { return ((Number)field(owner, name)).floatValue(); }
    /** Geometry/state inspection only; no private action is invoked by this fixture. */
    private static Object field(Object owner, String name) {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(owner); }
            catch (NoSuchFieldException ignored) { }
            catch (IllegalAccessException error) { throw new IllegalStateException(error); }
        }
        throw new IllegalStateException("Missing fixture field " + owner.getClass().getName() + "." + name);
    }
    private static UiFileSystemAdapter fixtureFiles() {
        return new UiFileSystemAdapter() {
            @Override public List<Entry> roots() { return Collections.singletonList(new Entry("Workspace", "/workspace", UiFileSystemAdapter.Kind.DIRECTORY)); }
            @Override public List<Entry> list(String path) {
                if ("/workspace/assets".equals(path)) return Collections.singletonList(new Entry("texture.md", path + "/texture.md", UiFileSystemAdapter.Kind.FILE));
                return Arrays.asList(new Entry("assets", "/workspace/assets", UiFileSystemAdapter.Kind.DIRECTORY),
                    new Entry("document-01.md", "/workspace/document-01.md", UiFileSystemAdapter.Kind.FILE),
                    new Entry("document-02.md", "/workspace/document-02.md", UiFileSystemAdapter.Kind.FILE),
                    new Entry("document-03.md", "/workspace/document-03.md", UiFileSystemAdapter.Kind.FILE));
            }
            @Override public String parent(String path) { return "/workspace".equals(path) ? null : "/workspace"; }
        };
    }
    @Override public void dispose() { closePickers(); super.dispose(); }
}
