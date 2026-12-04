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
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.layout.UiResponsiveGrid;
import com.lzt841.gdxui.layout.UiWrapLayout;
import com.lzt841.gdxui.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Actual GL geometry/interaction tests; no mocked screenshots or stock text widgets. */
public final class ExtendedComponentsQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("capture\twidth\theight\n");
    private int current, frames, phase;
    private boolean finished;
    private Table scene;
    private UiResponsiveGrid grid;
    private UiWrapLayout wrap;
    private UiRating rating;
    private UiCarousel carousel;
    private final float[][] wrapGeometry = new float[2][];

    private static final class Step {
        final String name; final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) { this.name = name; this.setup = setup; this.action = action; this.verify = verify; }
    }
    private ExtendedComponentsQaLauncher(int width, int height, String output) { this.width = width; this.height = height; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault(); int w = Integer.parseInt(args[0]), h = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration(); config.setTitle("GdxUI extended components QA");
        config.setWindowedMode(w, h); config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new ExtendedComponentsQaLauncher(w, h, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.fonts().maxGlyphsPerUpdate = 256;
        for (boolean dark : new boolean[]{false, true}) {
            String prefix = dark ? "dark/" : "light/";
            add(prefix + "grid-responsive", () -> grid(dark), () -> {}, () -> { childrenInside(grid); check(grid.getColumnCount() == (width >= 600 ? 3 : width >= 390 ? 2 : 1), "Grid adapts column count to actual viewport"); });
            add(prefix + "grid-font-200", () -> grid(dark), () -> { ui.metrics().setFontScale(2); relayout(); }, () -> { childrenInside(grid); check(grid.getPrefHeight() >= 100, "Scaled wrapped text determines measured row height"); });
            add(prefix + "grid-spacing-hidden", () -> grid(dark), () -> { grid.getChildren().get(0).setVisible(false); ui.metrics().setSpacingScale(1.5f); relayout(); }, () -> { childrenInside(grid); check(grid.getChildren().peek().getWidth() > 0, "Hidden grid item collapses without suppressing later items"); });
            add(prefix + "wrap-start", () -> wrapping(dark), () -> {}, () -> { childrenInside(wrap); check(wrap.getRowCount() >= (width < 500 ? 2 : 1), "Action rows wrap on narrow screens"); verifyWarmWrapGeometry(0); });
            add(prefix + "wrap-end-font-200", () -> wrapping(dark), () -> { ui.metrics().setFontScale(2); wrap.align(UiWrapLayout.Align.END); relayout(); }, () -> { childrenInside(wrap); check(wrap.getRowCount() >= (width < 500 ? 2 : 1), "Large translated actions retain complete rows"); verifyWarmWrapGeometry(1); });
            add(prefix + "rating-half-keyboard", () -> rating(dark), () -> { stage.setKeyboardFocus(rating); stage.keyDown(Input.Keys.RIGHT); stage.keyUp(Input.Keys.RIGHT); }, () -> check(rating.getValue() == 4, "Arrow keyboard increments a half-star without duplicate activation"));
            add(prefix + "rating-touch-value", () -> rating(dark), () -> click(rating, rating.getWidth() * .35f, rating.getHeight() * .5f), () -> check(rating.getValue() == 2, "Pointer release commits its half-star hit target"));
            add(prefix + "rating-readonly", () -> rating(dark), () -> { rating.readOnly(true); click(rating, rating.getWidth() * .95f, rating.getHeight() * .5f); }, () -> check(rating.getValue() == 3.5f, "Read-only rating preserves its value"));
            add(prefix + "carousel-first", () -> carousel(dark), () -> {}, () -> { check(carousel.getSelectedIndex() == 0, "Carousel starts on its first custom page"); childrenInside(scene); });
            add(prefix + "carousel-swipe-second", () -> carousel(dark), () -> swipe(carousel, .8f, .2f, .6f, .6f), () -> check(carousel.getSelectedIndex() == 1, "Horizontal body swipe changes one page"));
            add(prefix + "carousel-vertical-preserves-page", () -> carousel(dark), () -> swipe(carousel, .6f, .61f, .8f, .35f), () -> check(carousel.getSelectedIndex() == 0, "Vertical movement is not a carousel swipe"));
            add(prefix + "carousel-keyboard-loop", () -> carousel(dark), () -> { Actor next = carousel.findActor("carousel-next"); stage.setKeyboardFocus(next); stage.keyDown(Input.Keys.END); stage.keyUp(Input.Keys.END); carousel.next(); }, () -> check(carousel.getSelectedIndex() == 0, "Keyboard End and looping next preserve a valid custom page"));
            add(prefix + "carousel-chinese-font-200", () -> carousel(dark), () -> { ui.metrics().setFontScale(2); carousel.selected(1); relayout(); }, () -> { check(carousel.getSelectedIndex() == 1, "Large-font page navigation remains available"); childrenInside(scene); });
        }
        next();
    }
    private void base(boolean dark, String key) {
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.getRoot().clearChildren();
        ui.metrics().setFontScale(1); ui.metrics().setSpacingScale(1); ui.setLocale("zh-CN"); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); ui.setReducedMotion(true);
        scene = new Table(); scene.pad(20); scene.top(); scene.defaults().minWidth(0); scene.setFillParent(true); stage.addActor(scene);
        scene.add(new UiLabel(ui, "", 20).medium().localize(key + ".title").wrap(true)).growX().left().padBottom(12); scene.row();
        scene.add(new UiLabel(ui, "", 11).localize(key + ".description").wrap(true)).growX().left().padBottom(20); scene.row();
    }
    private UiPanel tile(String title, String detail) {
        UiPanel tile = new UiPanel(ui).radius(9); tile.pad(12); tile.defaults().minWidth(0);
        tile.add(new UiLabel(ui, "", 13).medium().localize(title).wrap(true)).growX().left(); tile.row();
        tile.add(new UiLabel(ui, "", 10).localize(detail).wrap(true)).growX().left().padTop(6);
        return tile;
    }
    private void grid(boolean dark) {
        base(dark, "demo.grid"); grid = new UiResponsiveGrid(ui).minColumnWidth(145).maxColumns(3).gap(12);
        // The shortest 320px surface shows two complete cards at 200% type.
        for (int i = 1; i <= (width <= 320 ? 2 : 3); i++) grid.add(tile("demo.grid.item" + i, "demo.grid.detail" + i));
        scene.add(grid).growX().minWidth(0); relayout();
    }
    private void wrapping(boolean dark) {
        base(dark, "demo.wrap"); wrap = new UiWrapLayout(ui).gap(8);
        for (String key : new String[]{"demo.wrap.review", "demo.wrap.export", "demo.wrap.publish", "demo.wrap.archive", "demo.wrap.review", "demo.wrap.export"}) wrap.add(new UiButton(ui, "").localize(key));
        scene.add(wrap).growX().minWidth(0); scene.row(); scene.add(new UiLabel(ui, "", 11).localize("demo.wrap.help").wrap(true)).growX().left().padTop(20); relayout();
    }
    private void rating(boolean dark) {
        base(dark, "demo.rating"); rating = new UiRating(ui).halfSteps(true).value(3.5f); rating.setName("qa-rating");
        scene.add(rating).growX().maxWidth(300).height(56); scene.row();
        scene.add(new UiLabel(ui, "", 12).localize("demo.rating.help").wrap(true)).growX().left().padTop(18); relayout();
    }
    private void carousel(boolean dark) {
        base(dark, "demo.carousel"); carousel = new UiCarousel(ui).loop(true);
        for (int i = 1; i <= 3; i++) carousel.addPage(tile("demo.carousel.slide" + i, "demo.carousel.detail" + i));
        scene.add(carousel).growX().height(Math.min(height - 220, 340)).minWidth(0); relayout();
    }
    private void relayout() { scene.invalidateHierarchy(); scene.validate(); }
    private void verifyWarmWrapGeometry(int configuration) {
        float[] geometry = new float[1 + wrap.getChildren().size * 4]; geometry[0] = wrap.getRowCount();
        for (int i = 0; i < wrap.getChildren().size; i++) {
            Actor child = wrap.getChildren().get(i); int offset = 1 + i * 4;
            geometry[offset] = child.getX(); geometry[offset + 1] = child.getY(); geometry[offset + 2] = child.getWidth(); geometry[offset + 3] = child.getHeight();
        }
        float[] reference = wrapGeometry[configuration];
        if (reference == null) wrapGeometry[configuration] = geometry;
        else {
            check(reference.length == geometry.length, "Cold and warm font passes retain the same action count");
            for (int i = 0; i < geometry.length; i++) check(Math.abs(reference[i] - geometry[i]) < .25f, "Cold and warm font passes produce the same settled wrapping geometry");
        }
    }
    private void childrenInside(Group parent) {
        for (Actor actor : parent.getChildren()) if (actor.isVisible()) {
            check(actor.getX() >= -.6f && actor.getRight() <= parent.getWidth() + .6f, "Visible child remains within horizontal layout bounds");
            check(actor.getY() >= -.6f && actor.getTop() <= parent.getHeight() + .6f, "Visible child remains within vertical layout bounds");
        }
    }
    private void click(Actor actor, float x, float y) { Vector2 screen = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(x, y))); stage.touchDown(Math.round(screen.x), Math.round(screen.y), 0, Input.Buttons.LEFT); stage.touchUp(Math.round(screen.x), Math.round(screen.y), 0, Input.Buttons.LEFT); }
    private void swipe(Actor actor, float fromX, float toX, float fromY, float toY) {
        Vector2 start = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(actor.getWidth() * fromX, actor.getHeight() * fromY)));
        Vector2 end = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(actor.getWidth() * toX, actor.getHeight() * toY)));
        stage.touchDown(Math.round(start.x), Math.round(start.y), 0, Input.Buttons.LEFT); stage.touchDragged(Math.round(end.x), Math.round(end.y), 0); stage.touchUp(Math.round(end.x), Math.round(end.y), 0, Input.Buttons.LEFT);
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() { frames = phase = 0; System.out.println("EXTENDED_COMPONENTS_START " + steps.get(current).name); steps.get(current).setup.run(); }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 18 || !ready && frames < 900) return;
            check(ready, "Incremental font pages settle before capture");
            if (phase == 0) { steps.get(current).action.run(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current == steps.size()) { finished = true; System.out.println("EXTENDED_COMPONENTS_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); } else next();
        } catch (RuntimeException | AssertionError error) { finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n'); try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { } writeReports(); throw new IllegalStateException("Extended component QA failed", error); }
    }
    private void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); report.append("PASS ").append(steps.get(current).name).append(": ").append(message).append('\n'); }
    private void capture(String name) { FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs(); Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight()); try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); } manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n'); }
    private void writeReports() { FileHandle directory = new FileHandle(output); directory.mkdirs(); directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8"); directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8"); }
}
