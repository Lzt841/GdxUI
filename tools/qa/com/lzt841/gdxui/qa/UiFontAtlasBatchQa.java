package com.lzt841.gdxui.qa;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiFontProvider;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.freetype.FreeTypeUiFontProvider;

/** Same text, rasterizer, framebuffer and device; vary only the fallback page placement. */
public final class UiFontAtlasBatchQa {
    private UiFontAtlasBatchQa() { }

    public static String run(FileHandle output) {
        output.mkdirs();
        FrameBuffer framebuffer = new FrameBuffer(Pixmap.Format.RGBA8888, 256, 180, false);
        try {
            SpriteBatch batch = new SpriteBatch();
            try {
                batch.getProjectionMatrix().setToOrtho2D(0, 0, 256, 180);
                framebuffer.begin();
                try {
                    String report = "renderer=" + Gdx.gl.glGetString(GL20.GL_RENDERER) + '\n' + compare(batch, output);
                    if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error checking font atlas");
                    output.child("performance-report.txt").writeString(report, false, "UTF-8");
                    return report;
                } finally { framebuffer.end(); }
            } finally { batch.dispose(); }
        } finally { framebuffer.dispose(); }
    }

    private static String compare(Batch batch, FileHandle output) {
        Sample separate = capture(batch, false, output), shared = capture(batch, true, output);
        int ink = 0, maxDelta = 0;
        for (int i = 0; i < separate.pixels.length; i++) {
            int before = separate.pixels[i] & 255, after = shared.pixels[i] & 255;
            if ((i & 3) == 0 && before > 32) ink++;
            maxDelta = Math.max(maxDelta, Math.abs(before - after));
        }
        String counts = "mixed-font GL: calls " + separate.calls + " -> " + shared.calls
            + ", bindings " + separate.bindings + " -> " + shared.bindings + ", vertices "
            + separate.vertices + " -> " + shared.vertices + ", ink pixels " + ink + ", max RGBA delta " + maxDelta;
        if (ink == 0 || maxDelta > 1 || separate.calls <= shared.calls || shared.calls != 1
            || shared.bindings >= separate.bindings || shared.vertices != separate.vertices || shared.vertices != 90)
            throw new AssertionError(counts);
        return "PASS " + counts + '\n';
    }

    private static Sample capture(Batch batch, boolean shared, FileHandle output) {
        FreeTypeUiFontProvider ft = new FreeTypeUiFontProvider();
        // Exercise the interface default used by an existing provider that does not opt in.
        UiFontProvider separate = new UiFontProvider() {
            @Override public BitmapFont create(Face face, int size) { return ft.create(face, size); }
            @Override public boolean supports(Face face, int point) { return ft.supports(face, point); }
            @Override public boolean generateGlyph(BitmapFont font, int point) { return ft.generateGlyph(font, point); }
            @Override public void flush(BitmapFont font) { ft.flush(font); }
            @Override public void dispose(BitmapFont font) { ft.dispose(font); }
        };
        UiFonts fonts = new UiFonts(shared ? ft : separate);
        GLProfiler profiler = new GLProfiler(Gdx.graphics);
        try {
            String label = "A中B文A";
            fonts.requestGlyph('中'); fonts.requestGlyph('文'); fonts.update();
            if (!fonts.hasGlyph('中') || !fonts.hasGlyph('文')) throw new AssertionError("CJK glyphs not delivered");
            ScreenUtils.clear(Color.BLACK);
            profiler.enable();
            batch.begin();
            try {
                for (int row = 0; row < 3; row++) fonts.draw(batch, label, 8, 42 + 48 * row, 24, Color.WHITE, 1);
            } finally { batch.end(); }
            Sample sample = new Sample();
            sample.calls = profiler.getDrawCalls(); sample.bindings = profiler.getTextureBindings();
            sample.vertices = (int)profiler.getVertexCount().total;
            Pixmap frame = Pixmap.createFromFrameBuffer(0, 0, 256, 180);
            try {
                sample.pixels = new byte[frame.getWidth() * frame.getHeight() * 4];
                frame.getPixels().duplicate().get(sample.pixels);
                PixmapIO.writePNG(output.child(shared ? "shared.png" : "separate.png"), frame, -1, true);
            } finally { frame.dispose(); }
            return sample;
        } finally {
            if (profiler.isEnabled()) profiler.disable();
            fonts.dispose(); ft.dispose();
        }
    }

    private static final class Sample {
        int calls, bindings, vertices;
        byte[] pixels;
    }
}
