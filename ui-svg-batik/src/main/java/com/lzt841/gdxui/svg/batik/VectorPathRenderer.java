package com.lzt841.gdxui.svg.batik;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;

import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;

/** Stencil-and-cover vector renderer; path winding handles concavities and holes. */
final class VectorPathRenderer implements Disposable {
    private static final String VERTEX = "attribute vec2 a_position; uniform mat4 u_proj; varying vec2 v_pos;"
        + "void main(){v_pos=a_position;gl_Position=u_proj*vec4(a_position,0.0,1.0);}";
    private static final String FRAGMENT = "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
        + "varying vec2 v_pos;uniform mat3 u_gradient;uniform vec4 u_color;uniform vec4 u_tint;"
        + "uniform vec2 u_p0;uniform vec2 u_p1;uniform float u_radius;uniform int u_mode;"
        + "uniform int u_cycle;uniform sampler2D u_ramp;"
        + "void main(){vec4 color=u_color;if(u_mode>0){vec2 p=(u_gradient*vec3(v_pos,1.0)).xy;float t;"
        + "if(u_mode==1){vec2 d=u_p1-u_p0;t=dot(p-u_p0,d)/max(dot(d,d),0.000001);}"
        + "else{vec2 q=p-u_p1;vec2 f=u_p1-u_p0;float a=dot(q,q);float b=dot(f,q);"
        + "float c=dot(f,f)-u_radius*u_radius;t=a/max(sqrt(max(b*b-a*c,0.0))-b,0.000001);}"
        + "if(u_cycle==1)t=fract(t);else if(u_cycle==2)t=1.0-abs(mod(t,2.0)-1.0);"
        + "color=texture2D(u_ramp,vec2((clamp(t,0.0,1.0)*1023.0+0.5)/1024.0,0.5));}"
        + "gl_FragColor=color*u_tint;}";
    private final ShaderProgram shader;
    private Mesh mesh;
    private int capacity;
    private final Matrix4 projection = new Matrix4();
    private final IntBuffer integer = BufferUtils.newIntBuffer(16);
    private final ByteBuffer colorMask = BufferUtils.newByteBuffer(4);
    private final float[] quad = new float[12];
    private final LinkedHashMap<VectorPaint.Ramp, Texture> ramps = new LinkedHashMap<VectorPaint.Ramp, Texture>(16, .75f, true);
    private final Map<Object, ShapeMesh> geometry = new IdentityHashMap<Object, ShapeMesh>();
    private long frame;
    private long geometryUploads;

    VectorPathRenderer() {
        shader = new ShaderProgram(VERTEX, FRAGMENT);
        if (!shader.isCompiled()) { String log = shader.getLog(); shader.dispose(); throw new IllegalStateException("SVG vector shader: " + log); }
    }

    void draw(Batch batch, List<VectorShape> shapes, float documentWidth, float documentHeight,
              float x, float y, float width, float height, Color tint, float alpha) {
        if (!batch.isDrawing()) throw new IllegalStateException("SVG vector drawing requires an active Batch");
        GL20 gl = Gdx.gl;
        if (value(GL20.GL_STENCIL_BITS) < 8) throw new IllegalStateException("SVG vector drawing requires an 8-bit stencil framebuffer");
        if (gl.glIsEnabled(GL20.GL_STENCIL_TEST)) throw new IllegalStateException("SVG vector drawing cannot nest inside an active stencil clip");
        batch.flush();
        boolean blend = gl.glIsEnabled(GL20.GL_BLEND), depth = gl.glIsEnabled(GL20.GL_DEPTH_TEST), cull = gl.glIsEnabled(GL20.GL_CULL_FACE);
        int srcRgb = value(GL20.GL_BLEND_SRC_RGB), dstRgb = value(GL20.GL_BLEND_DST_RGB);
        int srcAlpha = value(GL20.GL_BLEND_SRC_ALPHA), dstAlpha = value(GL20.GL_BLEND_DST_ALPHA);
        int stencilClear = value(GL20.GL_STENCIL_CLEAR_VALUE);
        int[] front = stencilState(false), back = stencilState(true);
        int activeTexture = value(GL20.GL_ACTIVE_TEXTURE);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        int texture = value(GL20.GL_TEXTURE_BINDING_2D);
        colorMask.clear(); gl.glGetBooleanv(GL20.GL_COLOR_WRITEMASK, colorMask);
        frame++;
        try {
            gl.glDisable(GL20.GL_DEPTH_TEST); gl.glDisable(GL20.GL_CULL_FACE); gl.glEnable(GL20.GL_BLEND);
            gl.glBlendFuncSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
            gl.glEnable(GL20.GL_STENCIL_TEST); gl.glStencilMask(255); gl.glClearStencil(0); gl.glClear(GL20.GL_STENCIL_BUFFER_BIT);
            float scale = Math.min(width / documentWidth, height / documentHeight);
            float left = x + (width - documentWidth * scale) * .5f;
            float top = y + (height + documentHeight * scale) * .5f;
            projection.set(batch.getProjectionMatrix()).mul(batch.getTransformMatrix()).translate(left, top, 0).scale(scale, -scale, 1);
            float pixelScale = pixelScale(projection, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            float flatness = .35f / Math.max(.0001f, pixelScale);
            shader.bind(); shader.setUniformMatrix("u_proj", projection); shader.setUniformi("u_ramp", 0);
            for (VectorShape shape : shapes) {
                float[] triangles = shape.triangles(flatness);
                if (triangles.length == 0) continue;
                shader.setUniformi("u_mode", 0); shader.setUniformf("u_color", 1, 1, 1, 1); shader.setUniformf("u_tint", 1, 1, 1, 1);
                gl.glColorMask(false, false, false, false); gl.glStencilMask(255); gl.glStencilFunc(GL20.GL_ALWAYS, 0, 255);
                if (shape.winding == PathIterator.WIND_EVEN_ODD) gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_INVERT);
                else {
                    gl.glStencilOpSeparate(GL20.GL_FRONT, GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_INCR_WRAP);
                    gl.glStencilOpSeparate(GL20.GL_BACK, GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_DECR_WRAP);
                }
                renderShape(shape, triangles);
                gl.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
                gl.glStencilMask(0); gl.glStencilFunc(GL20.GL_NOTEQUAL, 0, 255); gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
                paint(shape.paint);
                shader.setUniformf("u_tint", tint.r, tint.g, tint.b, tint.a * alpha * shape.alpha);
                rect(shape.bounds); render(quad);
                // Clear only the shape's bounds; the scissor from a parent
                // ScrollPane remains active for every stencil and color pass.
                gl.glColorMask(false, false, false, false); gl.glStencilMask(255);
                gl.glStencilFunc(GL20.GL_ALWAYS, 0, 255); gl.glStencilOp(GL20.GL_ZERO, GL20.GL_ZERO, GL20.GL_ZERO);
                render(quad);
            }
        } finally {
            // A leaf retains its mesh through animation. Only shapes no longer
            // present release their buffers; static paths also retain vertices.
            Iterator<Map.Entry<Object, ShapeMesh>> iterator = geometry.entrySet().iterator();
            while (iterator.hasNext()) {
                ShapeMesh item = iterator.next().getValue();
                if (item.frame != frame) { item.mesh.dispose(); iterator.remove(); }
            }
            gl.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
            restoreStencil(GL20.GL_FRONT, front); restoreStencil(GL20.GL_BACK, back);
            gl.glClearStencil(stencilClear); gl.glDisable(GL20.GL_STENCIL_TEST);
            if (blend) gl.glEnable(GL20.GL_BLEND); else gl.glDisable(GL20.GL_BLEND);
            if (depth) gl.glEnable(GL20.GL_DEPTH_TEST); else gl.glDisable(GL20.GL_DEPTH_TEST);
            if (cull) gl.glEnable(GL20.GL_CULL_FACE); else gl.glDisable(GL20.GL_CULL_FACE);
            gl.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            gl.glBindTexture(GL20.GL_TEXTURE_2D, texture); gl.glActiveTexture(activeTexture);
            batch.getShader().bind();
        }
    }

    long geometryUploads() { return geometryUploads; }

    /** Maximum document-to-pixel stretch, including nonuniform scale and shear. */
    static float pixelScale(Matrix4 transform, int pixelWidth, int pixelHeight) {
        double a = transform.val[Matrix4.M00] * pixelWidth * .5;
        double b = transform.val[Matrix4.M01] * pixelWidth * .5;
        double c = transform.val[Matrix4.M10] * pixelHeight * .5;
        double d = transform.val[Matrix4.M11] * pixelHeight * .5;
        // Largest singular value of the 2x2 linear transform. Looking only at
        // its first column misses vertically stretched curves and sheared UI.
        return (float)((Math.hypot(a + d, c - b) + Math.hypot(a - d, c + b)) * .5);
    }

    private void renderShape(VectorShape shape, float[] vertices) {
        // This identity survives scene recordings: paint-only changes retain
        // vertices, and real deformations update a mesh instead of replacing it.
        Object key = shape.meshKey();
        ShapeMesh cached = geometry.get(key);
        int count = vertices.length / 2;
        if (cached == null) {
            // Bound retained GPU objects for unusually fragmented documents.
            // Remaining paths still use the existing transient vertex buffer.
            if (geometry.size() >= 2048) { render(vertices); geometryUploads++; return; }
            cached = new ShapeMesh(count);
            geometry.put(key, cached);
        }
        cached.frame = frame;
        if (cached.vertices != vertices) {
            if (cached.capacity < count) cached.resize(count);
            cached.mesh.setVertices(vertices);
            cached.vertices = vertices;
            geometryUploads++;
        }
        cached.mesh.render(shader, GL20.GL_TRIANGLES, 0, count);
    }

    private static final class ShapeMesh {
        Mesh mesh;
        int capacity;
        float[] vertices;
        long frame;
        ShapeMesh(int count) { resize(count); }
        void resize(int count) {
            int nextCapacity = Math.max(16, Integer.highestOneBit(count - 1) << 1);
            Mesh replacement = new Mesh(false, nextCapacity, 0,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            if (mesh != null) mesh.dispose();
            mesh = replacement;
            capacity = nextCapacity;
            vertices = null;
        }
    }

    private void paint(VectorPaint paint) {
        shader.setUniformi("u_mode", paint.mode);
        int color = paint.solid;
        shader.setUniformf("u_color", ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        if (paint.mode == 0) return;
        shader.setUniformMatrix("u_gradient", paint.inverse);
        shader.setUniformf("u_p0", paint.x0, paint.y0); shader.setUniformf("u_p1", paint.x1, paint.y1);
        shader.setUniformf("u_radius", paint.radius); shader.setUniformi("u_cycle", paint.cycle);
        Texture ramp = ramps.get(paint.ramp);
        if (ramp == null) {
            Pixmap pixels = new Pixmap(1024, 1, Pixmap.Format.RGBA8888);
            try {
                pixels.setBlending(Pixmap.Blending.None);
                for (int i = 0; i < 1024; i++) pixels.drawPixel(i, 0, paint.ramp.sample(i / 1023f));
                ramp = new Texture(pixels);
            } finally { pixels.dispose(); }
            try { ramp.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear); }
            catch (RuntimeException exception) { ramp.dispose(); throw exception; }
            catch (Error error) { ramp.dispose(); throw error; }
            ramps.put(paint.ramp, ramp);
            if (ramps.size() > 32) { Iterator<Map.Entry<VectorPaint.Ramp, Texture>> iterator = ramps.entrySet().iterator(); iterator.next().getValue().dispose(); iterator.remove(); }
        }
        ramp.bind(0);
    }

    private void render(float[] vertices) {
        int count = vertices.length / 2;
        if (count > capacity) {
            if (mesh != null) mesh.dispose();
            capacity = Math.max(256, Integer.highestOneBit(count - 1) << 1);
            mesh = new Mesh(false, capacity, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
        }
        mesh.setVertices(vertices); mesh.render(shader, GL20.GL_TRIANGLES, 0, count);
    }
    private void rect(Rectangle2D bounds) {
        float l = (float)bounds.getMinX(), r = (float)bounds.getMaxX(), t = (float)bounds.getMinY(), b = (float)bounds.getMaxY();
        quad[0] = l; quad[1] = t; quad[2] = r; quad[3] = t; quad[4] = r; quad[5] = b;
        quad[6] = r; quad[7] = b; quad[8] = l; quad[9] = b; quad[10] = l; quad[11] = t;
    }
    private int value(int name) { integer.clear(); Gdx.gl.glGetIntegerv(name, integer); return integer.get(0); }
    private int[] stencilState(boolean back) {
        return back ? new int[] {value(GL20.GL_STENCIL_BACK_FUNC), value(GL20.GL_STENCIL_BACK_REF), value(GL20.GL_STENCIL_BACK_VALUE_MASK),
            value(GL20.GL_STENCIL_BACK_WRITEMASK), value(GL20.GL_STENCIL_BACK_FAIL), value(GL20.GL_STENCIL_BACK_PASS_DEPTH_FAIL), value(GL20.GL_STENCIL_BACK_PASS_DEPTH_PASS)}
            : new int[] {value(GL20.GL_STENCIL_FUNC), value(GL20.GL_STENCIL_REF), value(GL20.GL_STENCIL_VALUE_MASK), value(GL20.GL_STENCIL_WRITEMASK),
            value(GL20.GL_STENCIL_FAIL), value(GL20.GL_STENCIL_PASS_DEPTH_FAIL), value(GL20.GL_STENCIL_PASS_DEPTH_PASS)};
    }
    private static void restoreStencil(int face, int[] state) {
        Gdx.gl.glStencilFuncSeparate(face, state[0], state[1], state[2]); Gdx.gl.glStencilMaskSeparate(face, state[3]);
        Gdx.gl.glStencilOpSeparate(face, state[4], state[5], state[6]);
    }
    @Override public void dispose() {
        if (mesh != null) mesh.dispose();
        for (ShapeMesh item : geometry.values()) item.mesh.dispose();
        geometry.clear();
        shader.dispose();
        for (Texture texture : ramps.values()) texture.dispose();
        ramps.clear();
    }
}
