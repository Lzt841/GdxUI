package com.lzt841.gdxui.qa;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.graph.UiCanvas;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.widget.UiLabel;

/** Integration regression: real time passes while animation time stays clamped. */
public final class UiTouchLatencyScene {
    private static final int WIDTH = 390, HEIGHT = 780;
    private final FileHandle output;
    private UiContext ui;
    private UiStage stage;
    private MarkdownView document;
    private TrackingCanvas canvas;
    private UiLabel status;

    public UiTouchLatencyScene(FileHandle output) { this.output = output; }

    public String run() {
        output.mkdirs();
        ui = new UiContext(); ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(WIDTH, HEIGHT, true);
        Table root = new Table(); root.setFillParent(true); root.pad(14).top();
        root.add(new UiLabel(ui, "Touch latency · 触摸长按", 20).medium()).growX().left().row();
        root.add(new UiLabel(ui, "650 ms elapsed; one 1/60 s animation step", 12).wrap(true))
            .growX().left().padTop(8).padBottom(14).row();
        document = new MarkdownView(ui, "# Hold this word\n\n中文、English 和 👩🏽‍💻。\n\n"
            + "Long press must select text and open its toolbar after release, even when a frame stalls.")
            .interactionMode(MarkdownView.InteractionMode.TOUCH);
        root.add(document).growX().minWidth(0).height(320).row();
        status = new UiLabel(ui, "Canvas context opens: 0", 14).medium();
        root.add(status).growX().left().padTop(18).padBottom(10).row();
        canvas = new TrackingCanvas(ui);
        root.add(canvas).growX().minWidth(0).height(240);
        stage.addActor(root);
        FrameBuffer buffer = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
        StringBuilder report = new StringBuilder("Real GL / Stage touch latency regression, 390x780\n");
        try {
            buffer.begin();
            for (boolean dark : new boolean[]{false, true}) {
                String prefix = dark ? "dark" : "light";
                ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
                document.clearSelection();
                for (int i = 0; i < 12; i++) render();

                Rectangle caret = document.getTextCaretBounds(1);
                Vector2 word = screen(document, caret.x + 1, caret.y + caret.height * .5f);
                down(word); stalledFrame();
                check("Hold".equals(document.getSelectedText()), "Markdown long press waited for animation time");
                up(word); render();
                check(document.findActor("markdown-selection-toolbar") != null,
                    "Touch release must display the selection toolbar");
                check(document.getSelectionHandleBounds(true).width > 0
                    && document.getSelectionHandleBounds(false).width > 0,
                    "Selected word must retain visible touch handles");
                capture(prefix + "-markdown");
                document.clearSelection();

                // A cancelled press must not become a delayed selection on the next frame.
                down(word); stage.cancelTouchFocus(); stalledFrame(); up(word);
                check(document.getSelectedText().isEmpty(), "Cancelled Markdown press selected text later");

                Vector2 point = screen(canvas, canvas.getWidth() * .5f, canvas.getHeight() * .5f);
                int previous = canvas.contextOpens;
                down(point); stalledFrame();
                check(canvas.contextOpens == previous + 1, "Canvas long press waited for animation time");
                up(point); render();
                check(canvas.contextOpens == previous + 1, "Canvas release duplicated its context action");
                status.setText("Canvas context opens: " + canvas.contextOpens);
                for (int i = 0; i < 3; i++) render();
                checkCanvasPixels();
                capture(prefix + "-canvas");

                down(point); stage.cancelTouchFocus(); stalledFrame(); up(point);
                check(canvas.contextOpens == previous + 1, "Cancelled canvas press opened a context action later");
                report.append("PASS ").append(prefix)
                    .append(": Markdown word/handles/release toolbar; canvas context once; both canvas nodes visible; cancelled presses remain cancelled.\n");
            }
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "GL error in touch latency fixture");
            report.append("Each long press advances 650 ms of real time, followed by only one 1/60 s act step.\n")
                .append("Desktop uses explicit TOUCH mode; Android executes the same Stage and EGL scene.\n")
                .append("This is event/clock integration evidence, not a physical touchscreen or IME certification.\n");
            output.child("latency-report.txt").writeString(report.toString(), false, "UTF-8");
            return report.toString();
        } finally {
            buffer.end(); buffer.dispose(); document.dispose(); stage.dispose(); ui.dispose();
        }
    }

    private void render() {
        ui.updateFonts(); stage.act(1f / 60); ScreenUtils.clear(ui.theme().background); stage.draw();
    }

    private void stalledFrame() {
        try { Thread.sleep(650); }
        catch (InterruptedException problem) { Thread.currentThread().interrupt(); throw new AssertionError(problem); }
        render();
    }

    private Vector2 screen(Actor actor, float x, float y) {
        return stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(x, y)));
    }
    private void down(Vector2 point) { check(stage.touchDown(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT), "Touch did not hit the widget"); }
    private void up(Vector2 point) { stage.touchUp(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT); }
    private void capture(String name) {
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT);
        try { PixmapIO.writePNG(output.child(name + ".png"), image, -1, true); }
        finally { image.dispose(); }
    }
    private void checkCanvasPixels() {
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT);
        try {
            Color expected = new Color(ui.theme().surfaceAlt).lerp(ui.theme().accent, .8f);
            for (float[] center : new float[][]{{66, 47}, {232, 127}}) {
                Vector2 pixel = canvas.worldToLocal(center[0], center[1], new Vector2());
                canvas.localToStageCoordinates(pixel); stage.getViewport().project(pixel);
                Color actual = new Color(image.getPixel(Math.round(pixel.x), Math.round(pixel.y)));
                check(Math.abs(actual.r - expected.r) + Math.abs(actual.g - expected.g)
                    + Math.abs(actual.b - expected.b) < .08f,
                    "Canvas node was clipped against the full surface instead of the Stage viewport: " + center[0]);
            }
        } finally { image.dispose(); }
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    private static final class TrackingCanvas extends UiCanvas {
        int contextOpens;
        TrackingCanvas(UiContext ui) { super(ui); }
        @Override protected boolean isTouchInput() { return true; }
        @Override protected boolean onCanvasContextMenu(float x, float y) { contextOpens++; return true; }
        @Override protected void drawContent(CanvasGraphics g, Batch batch, float alpha) {
            g.rect(24, 24, 84, 46, ui.theme().accent, .8f);
            g.rect(190, 104, 84, 46, ui.theme().accent, .8f);
            g.line(108, 47, 190, 127, 2, ui.theme().accent, 1);
        }
    }
}
