package com.lzt841.ui.android;

import android.content.Intent;
import android.test.ActivityInstrumentationTestCase2;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.BufferUtils;
import com.lzt841.gdxui.svg.android.AndroidSvgVectorDocument;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Actual Android EGL window: verifies vector pixels, clipping and Batch state after SVG. */
@SuppressWarnings("deprecation")
public final class AndroidSvgGlTest extends ActivityInstrumentationTestCase2<AndroidLauncher> {
    public AndroidSvgGlTest() { super(AndroidLauncher.class); }

    public void testVectorFillsHolesClipsAndReturnsToSpriteBatch() throws Exception {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putExtra("gdxui.page", "SVG & Markdown");
        setActivityIntent(intent);
        getActivity();
        getInstrumentation().waitForIdleSync();
        CountDownLatch rendered = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        // AndroidApplication installs Gdx.app synchronously in onCreate; this
        // runnable executes only after the real EGL context becomes current.
        assertNotNull(Gdx.app);
        Gdx.app.postRunnable(() -> {
            try { renderAndVerify(); }
            catch (Throwable problem) { failure.set(problem); }
            finally { rendered.countDown(); }
        });
        Gdx.graphics.requestRendering();
        assertTrue("Android GL render callback timed out", rendered.await(30, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError("Android SVG GL regression", failure.get());
    }

    private void renderAndVerify() {
        IntBuffer values = BufferUtils.newIntBuffer(4);
        Gdx.gl.glGetIntegerv(GL20.GL_STENCIL_BITS, values);
        assertTrue("The production Android EGL surface needs stencil8", values.get(0) >= 8);
        int[] viewport = new int[4], scissor = new int[4];
        int[] originalMask = new int[4];
        values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, values); values.get(viewport);
        values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_SCISSOR_BOX, values); values.get(scissor);
        values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_COLOR_WRITEMASK, values); values.get(originalMask);
        values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_ACTIVE_TEXTURE, values); int originalTextureUnit = values.get(0);
        boolean wasClipped = Gdx.gl.glIsEnabled(GL20.GL_SCISSOR_TEST);
        SpriteBatch batch = new SpriteBatch();
        Pixmap pixel = new Pixmap(1, 1, Pixmap.Format.RGBA8888); pixel.setColor(Color.WHITE); pixel.fill();
        Texture white = new Texture(pixel); pixel.dispose();
        AndroidSvgVectorDocument document = new AndroidSvgVectorDocument(
            "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'>"
            + "<defs><clipPath id='c'><rect width='100' height='80'/></clipPath></defs>"
            + "<path fill='#ff0000' fill-rule='evenodd' clip-path='url(#c)' d='M0 0H100V100H0Z M30 30V70H70V30Z'/>"
            + "</svg>");
        AndroidSvgVectorDocument gradient = null;
        AndroidSvgVectorDocument curved = null;
        try {
            Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glColorMask(true, true, true, true);
            batch.getProjectionMatrix().setToOrtho2D(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            batch.begin();
            batch.setColor(Color.BLUE); batch.draw(white, 0, 0, 160, 120); batch.flush();
            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST); Gdx.gl.glScissor(0, 0, 80, 120);
            document.draw(batch, 0, 0, 100, 100, Color.WHITE, 1);
            Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
            // A normal following actor must still use SpriteBatch correctly.
            batch.setColor(Color.GREEN); batch.draw(white, 5, 5, 10, 10);
            batch.end();
            assertPixel(20, 25, 255, 0, 0, "vector fill");
            assertPixel(50, 50, 0, 0, 255, "even-odd hole reveals earlier actor");
            assertPixel(90, 25, 0, 0, 255, "parent scissor");
            assertPixel(20, 10, 0, 0, 255, "SVG vector clip");
            assertPixel(10, 10, 0, 255, 0, "following SpriteBatch actor");
            long geometryUploads = document.getGeometryUploadCount();
            long meshAllocations = document.getMeshAllocationCount();
            long coverUploads = document.getCoverUploadCount();
            long draws = document.getDrawCallCount();
            batch.begin();
            for (int frame = 0; frame < 30; frame++) document.draw(batch, 0, 0, 100, 100, Color.WHITE, 1);
            batch.end();
            assertEquals("stable SVG frames retain uploaded geometry", geometryUploads, document.getGeometryUploadCount());
            assertEquals("stable SVG frames retain GPU meshes", meshAllocations, document.getMeshAllocationCount());
            assertEquals("static cover geometry uploads only once", 1, coverUploads);
            assertEquals(coverUploads, document.getCoverUploadCount());
            assertEquals("each fill uses only stencil + paint draws", 30L * document.getPathCount() * 2,
                document.getDrawCallCount() - draws);
            assertPixel(20, 25, 255, 0, 0, "repeated vector fill");
            assertPixel(50, 50, 0, 0, 255, "repeated stencil clear preserves hole");
            gradient = new AndroidSvgVectorDocument("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'>"
                + "<defs><linearGradient id='g'><stop stop-color='#ff0000'/><stop offset='1' stop-color='#0000ff'/></linearGradient></defs>"
                + "<rect width='100' height='100' fill='url(#g)'/><rect x='40' y='40' width='20' height='20' fill='#00ff00'/></svg>");
            batch.begin(); gradient.draw(batch, 120, 0, 100, 100, Color.WHITE, 1); batch.end();
            ByteBuffer left = readPixel(130, 50), right = readPixel(210, 50);
            assertTrue("gradient bulk upload preserves red channel", (left.get(0) & 255) > 200 && (left.get(2) & 255) < 50);
            assertTrue("gradient bulk upload preserves blue channel", (right.get(2) & 255) > 200 && (right.get(0) & 255) < 50);
            assertPixel(170, 50, 0, 255, 0, "next path paints over gradient after stencil clear");
            assertEquals(1L, gradient.getPaintUploadCount());
            batch.begin();
            for (int frame = 0; frame < 30; frame++) gradient.draw(batch, 120, 0, 100, 100, Color.WHITE, 1);
            batch.end();
            assertEquals("gradient texture is retained across frames", 1L, gradient.getPaintUploadCount());
            curved = new AndroidSvgVectorDocument("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'>"
                + "<path d='M5 50 C5 5 95 5 95 50 C95 95 5 95 5 50Z' fill='#8a57e8'/></svg>");
            batch.begin();
            curved.draw(batch, 0, 0, 40, 40, Color.WHITE, 1);
            curved.draw(batch, 0, 0, 400, 400, Color.WHITE, 1);
            batch.end();
            long refinedMeshes = curved.getMeshAllocationCount(), refinedUploads = curved.getGeometryUploadCount();
            batch.begin();
            curved.draw(batch, 0, 0, 40, 40, Color.WHITE, 1);
            curved.draw(batch, 0, 0, 300, 300, Color.WHITE, 1);
            curved.draw(batch, 0, 0, 400, 400, Color.WHITE, 1);
            batch.end();
            assertEquals("zoom round trips retain the refined Mesh identity", refinedMeshes, curved.getMeshAllocationCount());
            assertEquals("zooming out/reusing fine curves avoids reupload", refinedUploads, curved.getGeometryUploadCount());
            Gdx.gl.glColorMask(true, false, true, false);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE1);
            batch.begin(); document.draw(batch, 0, 0, 100, 100, Color.WHITE, 1); batch.end();
            values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_COLOR_WRITEMASK, values);
            assertEquals(1, values.get(0)); assertEquals(0, values.get(1));
            assertEquals(1, values.get(2)); assertEquals(0, values.get(3));
            values.clear(); Gdx.gl.glGetIntegerv(GL20.GL_ACTIVE_TEXTURE, values);
            assertEquals("active texture unit is restored", GL20.GL_TEXTURE1, values.get(0));
            assertEquals("GL error after vector/Batch drawing", GL20.GL_NO_ERROR, Gdx.gl.glGetError());
        } finally {
            if (batch.isDrawing()) batch.end();
            if (gradient != null) gradient.dispose();
            if (curved != null) curved.dispose();
            document.dispose(); white.dispose(); batch.dispose();
            Gdx.gl.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            Gdx.gl.glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            Gdx.gl.glColorMask(originalMask[0] != 0, originalMask[1] != 0, originalMask[2] != 0, originalMask[3] != 0);
            Gdx.gl.glActiveTexture(originalTextureUnit);
            if (wasClipped) Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST); else Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        }
    }

    private void assertPixel(int x, int y, int red, int green, int blue, String message) {
        ByteBuffer rgba = readPixel(x, y);
        assertEquals(message + " red", red, rgba.get(0) & 255);
        assertEquals(message + " green", green, rgba.get(1) & 255);
        assertEquals(message + " blue", blue, rgba.get(2) & 255);
    }
    private ByteBuffer readPixel(int x, int y) {
        ByteBuffer rgba = BufferUtils.newByteBuffer(4);
        Gdx.gl.glReadPixels(x, y, 1, 1, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, rgba);
        return rgba;
    }
}
