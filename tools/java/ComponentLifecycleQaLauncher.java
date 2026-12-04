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
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.editor.input.CodeEditorInteractionMode;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.UiNodeGraph;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Real GL regression captures for canceled graph edits and nested editor interaction. */
public final class ComponentLifecycleQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final List<String> failures = new ArrayList<String>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder();
    private int index, frames, assertions;
    private UiNodeGraph graph;
    private Group graphParent;
    private Vector2 graphStart, graphEnd;
    private UiCodeEditor host;
    private UiScrollPane outer, inner;
    private float editorScrollX, editorScrollY;
    private Runnable settledInteraction;
    private boolean stepFailed;

    private static final class Step {
        final String name; final Runnable setup, verify;
        Step(String name, Runnable setup, Runnable verify) { this.name = name; this.setup = setup; this.verify = verify; }
    }
    private ComponentLifecycleQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }
    public static void main(String[] args) {
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI component lifecycle QA"); config.setWindowedMode(width, height);
        config.setDecorated(false); config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(60);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new ComponentLifecycleQaLauncher(width, height, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        for (final boolean dark : new boolean[] {false, true}) {
            String prefix = dark ? "dark/" : "light/";
            add(prefix + "graph-drag-active", () -> {
                graphFixture(dark, "Canvas · active edit");
                beginGraphDrag();
            }, () -> checkMoved());
            add(prefix + "graph-hide-cancel", () -> {
                checkMoved(); graph.setVisible(false); checkOriginal();
                move(graphEnd.x + 20, graphEnd.y + 20); up(graphEnd.x + 20, graphEnd.y + 20);
                checkOriginal(); graph.setVisible(true);
                check(!graph.capturesPointerGesture(50, 50, Input.Buttons.RIGHT, 0, 80), "Unrelated buttons do not claim scrolling");
            }, () -> { checkOriginal(); verifyCanceledHistory(); });
            add(prefix + "graph-remove-cancel", () -> {
                graphFixture(dark, "Canvas · removed edit restored"); beginGraphDrag(); checkMoved();
                check(graph.remove(), "Active canvas is removed from its Stage"); checkOriginal();
                move(graphEnd.x + 20, graphEnd.y); up(graphEnd.x + 20, graphEnd.y);
                graphParent.addActor(graph); checkOriginal();
            }, () -> { checkOriginal(); verifyCanceledHistory(); });
            add(prefix + "graph-ancestor-hide-cancel", () -> {
                graphFixture(dark, "Canvas · hidden ancestor"); beginGraphDrag(); checkMoved();
                graphParent.setVisible(false); stage.act(.016f); checkOriginal();
                check(!graph.capturesPointerGesture(50, 50, Input.Buttons.LEFT, 0, 80), "Hidden ancestor releases gesture ownership");
                up(graphEnd.x, graphEnd.y); graphParent.setVisible(true);
            }, () -> { checkOriginal(); verifyCanceledHistory(); });
            add(prefix + "graph-edit-after-cancel", () -> {
                graphFixture(dark, "Canvas · clean undo history"); beginGraphDrag(); graph.cancelGesture(); checkOriginal();
                up(graphEnd.x, graphEnd.y); beginGraphDrag(); up(graphEnd.x, graphEnd.y); checkMoved();
                check(graph.undo(), "Next completed drag has an undo entry"); checkOriginal();
                check(graph.undo() && graph.getNodes().size == 0, "Canceled drag adds no half-edit between drag and node creation");
                check(graph.redo() && graph.find("a") != null, "Node creation can be redone after checking history");
            }, () -> checkOriginal());
            add(prefix + "editor-disabled-nested-wheel", () -> {
                nestedEditor(dark, "Disabled editor · wheel");
                settledInteraction = () -> {
                    verifyEditorOrigin(); host.setDisabled(true); rememberEditorScroll();
                    Vector2 point = center(host.getEditor()); mouse(point.x, point.y);
                    // Retain editor focus to cover disabling under an unmoved pointer.
                    stage.setScrollFocus(host.getEditor()); stage.scrolled(0, 1);
                    check(inner.getScrollY() > inner.getMaxY() - 1, "Nearest pane consumes wheel until its own boundary");
                    check(outer.getScrollY() > 0, "Wheel remainder reaches the outer pane");
                    checkEditorUnmoved();
                };
            }, () -> { checkEditorUnmoved(); check(!host.capturesPointerGesture(40, 80, Input.Buttons.LEFT, 0, 80), "Disabled editor does not own drag arbitration"); });
            add(prefix + "editor-disabled-nested-drag", () -> {
                nestedEditor(dark, "Disabled editor · touch drag");
                settledInteraction = () -> {
                    verifyEditorOrigin(); host.setInteractionMode(CodeEditorInteractionMode.TOUCH); host.setDisabled(true); rememberEditorScroll();
                    Vector2 point = center(host.getEditor()); down(point.x, point.y);
                    for (int i = 1; i <= 8; i++) move(point.x, point.y + i * 14);
                    up(point.x, point.y + 112);
                    check(inner.getScrollY() >= inner.getMaxY() - 1, "Touch drag reaches inner pane boundary");
                    check(outer.getScrollY() > 0, "Touch drag remainder reaches outer pane");
                    checkEditorUnmoved();
                };
            }, () -> checkEditorUnmoved());
            add(prefix + "editor-disable-during-touch", () -> {
                nestedEditor(dark, "Editor · canceled touch state");
                settledInteraction = () -> {
                    verifyEditorOrigin(); host.setInteractionMode(CodeEditorInteractionMode.TOUCH);
                    Vector2 point = center(host.getEditor()); down(point.x, point.y); move(point.x, point.y + 10);
                    host.setDisabled(true);
                    check(number(host, "editorGesturePointer") == -1 && number(host, "editorGestureSecondaryPointer") == -1,
                        "Disabling an active editor clears both tracked pointers");
                    check(!((Boolean)field(host, "editorGestureRemainderAvailable")), "Disabling clears cached gesture remainder");
                    up(point.x, point.y + 10); host.setDisabled(false);
                    point = center(host.getEditor()); down(point.x, point.y);
                    check(number(host, "editorGesturePointer") == 0, "Reenabled touch editor accepts a new pointer");
                    up(point.x, point.y);
                    check(number(host, "editorGesturePointer") == -1, "New gesture releases without stale pointer state");
                };
            }, () -> check(!host.isDisabled(), "Editor is reenabled after cancellation"));
            add(prefix + "editor-find-responsive", () -> {
                plainEditor(dark, "Find / replace · responsive", width - 32); host.showFind();
                ((UiTextField)field(host, "searchField")).setText("value");
                ((UiTextField)field(host, "replaceField")).setText("updatedValue"); host.validate();
            }, () -> verifyFindBounds());
            add(prefix + "editor-find-narrow", () -> {
                plainEditor(dark, "Find / replace · narrow", Math.min(320, width - 32)); host.showFind();
                ((UiTextField)field(host, "searchField")).setText("value");
                ((UiTextField)field(host, "replaceField")).setText("replacement / 替换"); host.validate();
            }, () -> {
                verifyFindBounds();
                Actor replacement = (Actor)field(host, "replaceField"), action = (Actor)field(host, "replace");
                check(replacement.getY() >= action.getTop() + 5, "Narrow replacement field has a dedicated row above actions");
                check(replacement.getWidth() >= host.getWidth() - 25, "Narrow replacement field keeps a full editing lane");
            });
        }
        next();
    }

    private void graphFixture(boolean dark, String title) {
        base(dark, title, "Unfinished changes roll back; the next edit keeps normal undo.");
        graphParent = new Group(); graphParent.setBounds(16, 24, width - 32, height - 116); stage.addActor(graphParent);
        graph = new UiNodeGraph(ui).snap(false); graph.setBounds(0, 0, width - 32, height - 116);
        graph.setPan(12, 12); graph.addNode("a", "Editable node", "Drag / 编辑", 20, 100).size(156, 70);
        graphParent.addActor(graph); graph.validate();
        graphStart = graph.localToStageCoordinates(new Vector2(12 + 90, 12 + 135));
        graphEnd = new Vector2(graphStart).add(48, 34);
    }
    private void beginGraphDrag() {
        down(graphStart.x, graphStart.y);
        for (int i = 1; i <= 6; i++) move(graphStart.x + 48 * i / 6f, graphStart.y + 34 * i / 6f);
    }
    private void checkMoved() { check(graph.find("a") != null && Math.abs(graph.find("a").x - 68) <= 1, "Actual Stage drag moves the node to its preview position"); }
    private void checkOriginal() { check(graph.find("a") != null && Math.abs(graph.find("a").x - 20) < .01f && Math.abs(graph.find("a").y - 100) < .01f, "Canceled edit restores the node snapshot"); }
    private void verifyCanceledHistory() {
        check(graph.undo() && graph.getNodes().size == 0, "Canceled edit does not insert an undo transaction");
        check(graph.redo() && graph.find("a") != null, "Creation redo restores the unchanged node"); checkOriginal();
    }
    private void nestedEditor(boolean dark, String title) {
        base(dark, title, "The nearest pane scrolls first, then passes only the remainder.");
        host = new UiCodeEditor(ui); host.setFileName("NestedEditor.java"); host.setText(source());
        final float outerHeight = height - 116, innerHeight = Math.min(420, outerHeight - 32);
        WidgetGroup innerContent = new WidgetGroup() {
            @Override public float getPrefHeight() { return innerHeight + 260; }
            @Override public float getPrefWidth() { return width - 56; }
            @Override public void layout() { host.setBounds(8, 12, Math.max(1, getWidth() - 16), innerHeight - 24); }
        };
        innerContent.addActor(host);
        inner = new UiScrollPane(ui, innerContent); inner.setSmoothScrolling(false); inner.setFlingTime(.05f);
        inner.setFadeScrollBars(false);
        WidgetGroup outerContent = new WidgetGroup() {
            @Override public float getPrefHeight() { return outerHeight + 360; }
            @Override public float getPrefWidth() { return width - 32; }
            @Override public void layout() { inner.setBounds(4, getHeight() - innerHeight - 16, Math.max(1, getWidth() - 8), innerHeight); }
        };
        outerContent.addActor(inner); outer = new UiScrollPane(ui, outerContent);
        outer.setBounds(16, 24, width - 32, outerHeight); outer.setSmoothScrolling(false); outer.setFlingTime(.05f);
        outer.setFadeScrollBars(false); stage.addActor(outer); outer.validate(); outerContent.validate(); inner.validate();
        innerContent.validate(); host.validate();
        inner.setScrollY(inner.getMaxY() - 40); inner.updateVisualScroll(); inner.validate();
        outer.setScrollY(0); outer.updateVisualScroll(); outer.validate();
        // Upstream setText reveals its caret using the constructor's temporary
        // viewport. Put the fixture caret at the start after final sizing, then
        // let real layout/glyph/act frames finish before any interaction.
        host.getEditor().setCursorOffset(0); host.getEditor().validate(); host.getEditor().setScroll(0, 0);
        check(inner.getMaxY() > 100 && outer.getMaxY() > 100, "Both real nested panes have usable scroll ranges");
    }
    private void verifyEditorOrigin() {
        check(host.getEditor().getCursorOffset() == 0, "Fixture caret is at the document start after layout settles");
        check(host.getEditor().getScrollX() == 0 && host.getEditor().getScrollY() == 0, "Editor begins at its own stable scroll origin");
    }
    private void plainEditor(boolean dark, String title, float panelWidth) {
        base(dark, title, "Separate editing lanes and actions remain inside the panel.");
        host = new UiCodeEditor(ui); host.setFileName("FindReplace.java"); host.setText(source());
        host.setBounds((width - panelWidth) * .5f, 24, panelWidth, height - 116); stage.addActor(host); host.validate();
    }
    private void verifyFindBounds() {
        check(host.isFindVisible(), "Find panel is open"); host.validate();
        Actor search = (Actor)field(host, "searchField"), replacement = (Actor)field(host, "replaceField");
        for (String name : new String[] {"searchField", "replaceField", "previous", "next", "closeFind", "replace", "replaceAll"}) {
            Actor actor = (Actor)field(host, name);
            check(actor.getX() >= 0 && actor.getY() >= 0 && actor.getRight() <= host.getWidth() + .01f && actor.getTop() <= host.getHeight() + .01f,
                "Real " + name + " actor remains inside the editor");
        }
        for (String name : new String[] {"previous", "next", "closeFind", "caseSensitive", "wholeWord", "regex"}) {
            Actor action = (Actor)field(host, name);
            if (action.isVisible()) check(!bounds(search).overlaps(bounds(action)), "Search field does not overlap " + name);
        }
        for (String name : new String[] {"replace", "replaceAll"})
            check(!bounds(replacement).overlaps(bounds((Actor)field(host, name))), "Replacement field does not overlap " + name);
        check(!bounds(search).overlaps(bounds(replacement)), "Search and replacement editing lanes do not overlap");
    }
    private void rememberEditorScroll() { editorScrollX = host.getEditor().getScrollX(); editorScrollY = host.getEditor().getScrollY(); }
    private void checkEditorUnmoved() {
        check(Math.abs(host.getEditor().getScrollX() - editorScrollX) < .01f && Math.abs(host.getEditor().getScrollY() - editorScrollY) < .01f,
            "Disabled editor retains its own scroll values");
    }
    private String source() {
        StringBuilder text = new StringBuilder("// Mouse and touch lifecycle regression\npublic class Example {\n");
        for (int i = 1; i <= 100; i++) text.append("    int value").append(i).append(" = ").append(i).append(";\n");
        return text.append("}\n").toString();
    }
    private void base(boolean dark, String title, String description) {
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null);
        if (host != null) { host.dispose(); host = null; }
        stage.clear(); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        UiLabel heading = new UiLabel(ui, title, width < 600 ? 15 : 19).medium();
        heading.setBounds(16, height - 48, width - 32, 30); stage.addActor(heading);
        UiLabel subtitle = new UiLabel(ui, description, 11).wrap(true);
        subtitle.setBounds(16, height - 87, width - 32, 36); stage.addActor(subtitle);
    }
    private void add(String name, Runnable setup, Runnable verify) { steps.add(new Step(name, setup, verify)); }
    private void next() {
        frames = 0; settledInteraction = null; stepFailed = false;
        System.out.println("COMPONENT_LIFECYCLE_START: " + steps.get(index).name);
        try { steps.get(index).setup.run(); } catch (RuntimeException | AssertionError error) { stepFailed = true; fail(error); }
    }
    @Override public void render() {
        super.render(); if (++frames < 24 || ui.fonts().pendingGlyphCount() > 0 && frames < 600) return;
        Step step = steps.get(index);
        if (!stepFailed && settledInteraction != null) {
            Runnable interaction = settledInteraction; settledInteraction = null;
            try { check(ui.fonts().pendingGlyphCount() == 0, "Glyphs and initial layout settle before editor interaction"); interaction.run(); }
            catch (RuntimeException | AssertionError error) { stepFailed = true; fail(error); }
            frames = 0; return;
        }
        try { check(ui.fonts().pendingGlyphCount() == 0, "Incremental glyph queue settles before capture"); if (!stepFailed) step.verify.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
        super.render();
        FileHandle image = new FileHandle(output).child(step.name + ".png"); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(image, pixels, -1, true); pixels.dispose(); manifest.append(step.name).append(".png\n");
        System.out.println("COMPONENT_LIFECYCLE_CAPTURE: " + image.path());
        if (++index < steps.size()) { next(); return; }
        report.append("\nCaptures: ").append(steps.size()).append("\nAssertions: ").append(assertions).append("\nFailures: ").append(failures.size()).append('\n');
        FileHandle folder = new FileHandle(output);
        folder.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        folder.child("captures.txt").writeString(manifest.toString(), false, "UTF-8");
        System.out.println("COMPONENT_LIFECYCLE_FINISHED: " + width + "x" + height + ", captures=" + steps.size() + ", assertions=" + assertions + ", failures=" + failures.size());
        if (!failures.isEmpty()) throw new IllegalStateException("Component lifecycle QA failed: " + failures);
        Gdx.app.exit();
    }
    private static Rectangle bounds(Actor actor) { return new Rectangle(actor.getX(), actor.getY(), actor.getWidth(), actor.getHeight()); }
    private Vector2 center(Actor actor) { return actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f)); }
    private Vector2 screen(float x, float y) { return stage.stageToScreenCoordinates(new Vector2(x, y)); }
    private void down(float x, float y) { Vector2 point = screen(x, y); stage.touchDown(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT); }
    private void move(float x, float y) { Vector2 point = screen(x, y); stage.touchDragged(Math.round(point.x), Math.round(point.y), 0); }
    private void up(float x, float y) { Vector2 point = screen(x, y); stage.touchUp(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT); }
    private void mouse(float x, float y) { Vector2 point = screen(x, y); stage.mouseMoved(Math.round(point.x), Math.round(point.y)); }
    private void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
        report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');
    }
    private void fail(Throwable error) {
        String message = steps.get(index).name + ": " + error;
        failures.add(message); report.append("FAIL ").append(message).append('\n'); System.err.println("COMPONENT_LIFECYCLE_FAIL: " + message);
    }
    private static float number(Object owner, String name) { return ((Number)field(owner, name)).floatValue(); }
    private static Object field(Object owner, String name) {
        Class<?> type = owner.getClass();
        while (type != null) {
            try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(owner); }
            catch (NoSuchFieldException error) { type = type.getSuperclass(); }
            catch (IllegalAccessException error) { throw new IllegalStateException(error); }
        }
        throw new IllegalStateException("Missing QA field " + owner.getClass().getName() + "." + name);
    }
    @Override public void dispose() { if (host != null) { host.dispose(); host = null; } super.dispose(); }
}
