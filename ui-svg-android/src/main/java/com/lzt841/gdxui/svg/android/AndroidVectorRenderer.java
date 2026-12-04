package com.lzt841.gdxui.svg.android;

import android.graphics.RectF;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import java.nio.IntBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** GL stencil-and-cover paths. Reuses uploaded geometry for every static frame. */
final class AndroidVectorRenderer implements Disposable {
    private static final String VERTEX = "attribute vec2 a_position;uniform mat4 u_proj;varying vec2 v_pos;"
        + "void main(){v_pos=a_position;gl_Position=u_proj*vec4(a_position,0.0,1.0);}";
    private static final String FRAGMENT = "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
        + "varying vec2 v_pos;uniform vec4 u_bounds;uniform vec4 u_color;uniform vec4 u_tint;"
        + "uniform int u_mode;uniform sampler2D u_paint;"
        + "void main(){vec4 color=u_color;if(u_mode==1)color=texture2D(u_paint,(v_pos-u_bounds.xy)/u_bounds.zw);"
        + "gl_FragColor=color*u_tint;}";
    private final ShaderProgram shader;
    private final Matrix4 projection = new Matrix4();
    private final IntBuffer integers = BufferUtils.newIntBuffer(16);
    private final IntBuffer colorMask = BufferUtils.newIntBuffer(4);
    private final int[] frontStencil = new int[7], backStencil = new int[7];
    private final Map<AndroidVectorShape, Geometry> meshes = new IdentityHashMap<>();
    private Mesh cover;
    private int retainedCoordinates;
    long drawCalls, geometryUploads, meshAllocations, coverUploads;

    AndroidVectorRenderer() {
        shader = new ShaderProgram(VERTEX, FRAGMENT);
        if (!shader.isCompiled()) {
            String log = shader.getLog(); shader.dispose(); throw new IllegalStateException("Android SVG shader: " + log);
        }
    }

    void draw(Batch batch, List<AndroidVectorShape> shapes, float documentWidth, float documentHeight,
              float x, float y, float width, float height, Color tint, float alpha) {
        if (!batch.isDrawing()) throw new IllegalStateException("SVG vector drawing requires an active Batch");
        GL20 gl = Gdx.gl;
        if (value(GL20.GL_STENCIL_BITS) < 8) throw new IllegalStateException("Android SVG needs an 8-bit stencil framebuffer");
        if (gl.glIsEnabled(GL20.GL_STENCIL_TEST)) throw new IllegalStateException("SVG cannot nest inside another active stencil clip");
        batch.flush();
        boolean blend = gl.glIsEnabled(GL20.GL_BLEND), depth = gl.glIsEnabled(GL20.GL_DEPTH_TEST), cull = gl.glIsEnabled(GL20.GL_CULL_FACE);
        int srcRgb = value(GL20.GL_BLEND_SRC_RGB), dstRgb = value(GL20.GL_BLEND_DST_RGB);
        int srcAlpha = value(GL20.GL_BLEND_SRC_ALPHA), dstAlpha = value(GL20.GL_BLEND_DST_ALPHA);
        int clear = value(GL20.GL_STENCIL_CLEAR_VALUE);
        stencil(false, frontStencil); stencil(true, backStencil);
        int activeTexture = value(GL20.GL_ACTIVE_TEXTURE);
        int unpackAlignment = value(GL20.GL_UNPACK_ALIGNMENT);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        int texture = value(GL20.GL_TEXTURE_BINDING_2D);
        // AndroidGL20's glGetBooleanv requires an IntBuffer despite GL's byte
        // boolean type. Integer state queries have consistent buffer contracts
        // across Android/LWJGL and return the four mask values as 0/1.
        colorMask.clear(); gl.glGetIntegerv(GL20.GL_COLOR_WRITEMASK, colorMask);
        try {
            gl.glDisable(GL20.GL_DEPTH_TEST); gl.glDisable(GL20.GL_CULL_FACE); gl.glEnable(GL20.GL_BLEND);
            gl.glBlendFuncSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
            gl.glEnable(GL20.GL_STENCIL_TEST); gl.glStencilMask(255); gl.glClearStencil(0); gl.glClear(GL20.GL_STENCIL_BUFFER_BIT);
            float scale = Math.min(width / documentWidth, height / documentHeight);
            float left = x + (width - documentWidth * scale) * .5f;
            float top = y + (height + documentHeight * scale) * .5f;
            projection.set(batch.getProjectionMatrix()).mul(batch.getTransformMatrix()).translate(left, top, 0).scale(scale, -scale, 1);
            float tolerance = .3f / Math.max(.0001f, pixelScale(projection));
            shader.bind(); shader.setUniformMatrix("u_proj", projection); shader.setUniformi("u_paint", 0);
            ensureCover(shapes);
            for (int shapeIndex = 0; shapeIndex < shapes.size(); shapeIndex++) {
                AndroidVectorShape shape = shapes.get(shapeIndex);
                float[] vertices = shape.triangles(tolerance);
                if (vertices.length == 0) continue;
                shader.setUniformi("u_mode", 0); shader.setUniformf("u_color", 1, 1, 1, 1); shader.setUniformf("u_tint", 1, 1, 1, 1);
                gl.glColorMask(false, false, false, false); gl.glStencilMask(255); gl.glStencilFunc(GL20.GL_ALWAYS, 0, 255);
                if (shape.evenOdd) gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_INVERT);
                else {
                    gl.glStencilOpSeparate(GL20.GL_FRONT, GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_INCR_WRAP);
                    gl.glStencilOpSeparate(GL20.GL_BACK, GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_DECR_WRAP);
                }
                Geometry geometry = meshes.get(shape);
                if (geometry == null || geometry.vertices != vertices) {
                    int nextCoordinates = retainedCoordinates - (geometry == null ? 0 : geometry.vertices.length) + vertices.length;
                    if (nextCoordinates > 8_000_000) throw new IllegalArgumentException("SVG exceeds the retained geometry budget");
                    if (geometry == null) { geometry = new Geometry(); meshes.put(shape, geometry); }
                    if (geometry.update(vertices)) meshAllocations++;
                    geometryUploads++;
                    retainedCoordinates = nextCoordinates;
                }
                geometry.mesh.render(shader, GL20.GL_TRIANGLES, 0, vertices.length / 2);
                drawCalls++;
                gl.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
                // The cover paints passing samples and zeros their winding in
                // the same pass. Failed samples are already zero. This removes
                // an entire third draw without changing edges/coverage/color.
                gl.glStencilMask(255); gl.glStencilFunc(GL20.GL_NOTEQUAL, 0, 255);
                gl.glStencilOp(GL20.GL_ZERO, GL20.GL_ZERO, GL20.GL_ZERO);
                if (shape.hasPaintTexture()) {
                    shape.paintTexture().bind(0); shader.bind(); shader.setUniformi("u_mode", 1);
                    shader.setUniformf("u_bounds", shape.bounds.left, shape.bounds.top, shape.bounds.width(), shape.bounds.height());
                } else {
                    int color = shape.color;
                    shader.setUniformi("u_mode", 0);
                    shader.setUniformf("u_color", ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f,
                        (color & 255) / 255f, (color >>> 24) / 255f);
                }
                shader.setUniformf("u_tint", tint.r, tint.g, tint.b, tint.a * alpha);
                cover.render(shader, GL20.GL_TRIANGLES, shapeIndex * 6, 6);
                drawCalls++;
            }
        } finally {
            gl.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
            restoreStencil(GL20.GL_FRONT, frontStencil); restoreStencil(GL20.GL_BACK, backStencil);
            gl.glClearStencil(clear); gl.glDisable(GL20.GL_STENCIL_TEST);
            if (blend) gl.glEnable(GL20.GL_BLEND); else gl.glDisable(GL20.GL_BLEND);
            if (depth) gl.glEnable(GL20.GL_DEPTH_TEST); else gl.glDisable(GL20.GL_DEPTH_TEST);
            if (cull) gl.glEnable(GL20.GL_CULL_FACE); else gl.glDisable(GL20.GL_CULL_FACE);
            gl.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            gl.glBindTexture(GL20.GL_TEXTURE_2D, texture); gl.glActiveTexture(activeTexture);
            gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, unpackAlignment);
            batch.getShader().bind();
        }
    }

    private static float pixelScale(Matrix4 transform) {
        double a = transform.val[Matrix4.M00] * Gdx.graphics.getBackBufferWidth() * .5;
        double b = transform.val[Matrix4.M01] * Gdx.graphics.getBackBufferWidth() * .5;
        double c = transform.val[Matrix4.M10] * Gdx.graphics.getBackBufferHeight() * .5;
        double d = transform.val[Matrix4.M11] * Gdx.graphics.getBackBufferHeight() * .5;
        return (float)((Math.hypot(a + d, c - b) + Math.hypot(a - d, c + b)) * .5);
    }
    private static final class Geometry {
        Mesh mesh;
        float[] vertices;
        int capacity;
        boolean update(float[] next) {
            int count = next.length / 2;
            boolean resized = mesh == null || capacity < count;
            if (resized) {
                int nextCapacity = Math.max(16, Integer.highestOneBit(count - 1) << 1);
                Mesh replacement = new Mesh(true, nextCapacity, 0,
                    new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
                if (mesh != null) mesh.dispose();
                mesh = replacement; capacity = nextCapacity;
            }
            mesh.setVertices(next); vertices = next;
            return resized;
        }
    }
    private void ensureCover(List<AndroidVectorShape> shapes) {
        if (cover != null || shapes.isEmpty()) return;
        float[] vertices = new float[shapes.size() * 12];
        for (int i = 0; i < shapes.size(); i++) rectangle(shapes.get(i).bounds, vertices, i * 12);
        cover = new Mesh(true, shapes.size() * 6, 0,
            new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
        cover.setVertices(vertices); coverUploads++; meshAllocations++;
    }
    private static void rectangle(RectF box, float[] target, int offset) {
        float l = box.left, r = box.right, t = box.top, b = box.bottom;
        target[offset] = l; target[offset + 1] = t; target[offset + 2] = r; target[offset + 3] = t;
        target[offset + 4] = r; target[offset + 5] = b; target[offset + 6] = r; target[offset + 7] = b;
        target[offset + 8] = l; target[offset + 9] = b; target[offset + 10] = l; target[offset + 11] = t;
    }
    private int value(int name) { integers.clear(); Gdx.gl.glGetIntegerv(name, integers); return integers.get(0); }
    private void stencil(boolean back, int[] target) {
        target[0] = value(back ? GL20.GL_STENCIL_BACK_FUNC : GL20.GL_STENCIL_FUNC);
        target[1] = value(back ? GL20.GL_STENCIL_BACK_REF : GL20.GL_STENCIL_REF);
        target[2] = value(back ? GL20.GL_STENCIL_BACK_VALUE_MASK : GL20.GL_STENCIL_VALUE_MASK);
        target[3] = value(back ? GL20.GL_STENCIL_BACK_WRITEMASK : GL20.GL_STENCIL_WRITEMASK);
        target[4] = value(back ? GL20.GL_STENCIL_BACK_FAIL : GL20.GL_STENCIL_FAIL);
        target[5] = value(back ? GL20.GL_STENCIL_BACK_PASS_DEPTH_FAIL : GL20.GL_STENCIL_PASS_DEPTH_FAIL);
        target[6] = value(back ? GL20.GL_STENCIL_BACK_PASS_DEPTH_PASS : GL20.GL_STENCIL_PASS_DEPTH_PASS);
    }
    private static void restoreStencil(int face, int[] state) {
        Gdx.gl.glStencilFuncSeparate(face, state[0], state[1], state[2]); Gdx.gl.glStencilMaskSeparate(face, state[3]);
        Gdx.gl.glStencilOpSeparate(face, state[4], state[5], state[6]);
    }
    @Override public void dispose() {
        for (Geometry geometry : meshes.values()) geometry.mesh.dispose(); meshes.clear();
        if (cover != null) { cover.dispose(); cover = null; }
        shader.dispose();
    }
}
