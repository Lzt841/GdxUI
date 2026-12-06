package com.lzt841.gdxui.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFontProvider;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the actual secondary-window render method without opening an OS window. */
class UiLwjgl3WindowFontRefreshTest {
    @Test void secondaryWindowAppliesDeliveredMetricsBeforeActingAndDrawing() throws Exception {
        GL20 previousGl = Gdx.gl, previousGl20 = Gdx.gl20;
        Graphics previousGraphics = Gdx.graphics;
        UiFonts fonts = new UiFonts(new MetricsProvider());
        try {
            Gdx.gl = Gdx.gl20 = proxy(GL20.class);
            Gdx.graphics = proxy(Graphics.class);
            UiContext ui = allocate(UiContext.class);
            set(UiContext.class, ui, "fonts", fonts);
            set(UiContext.class, ui, "theme", UiTheme.light());
            TestStage stage = allocate(TestStage.class);
            stage.root = new TrackingGroup();
            set(UiContext.class, ui, "stage", stage);
            Class<?> applicationType = Class.forName(UiLwjgl3WindowHost.class.getName() + "$WindowApplication");
            Object application = allocate(applicationType);
            set(applicationType, application, "ui", ui);
            set(applicationType, application, "stage", stage);
            Method render = applicationType.getDeclaredMethod("render"); render.setAccessible(true);

            fonts.width(stage.root, "中", 14);
            stage.root.invalidations = 0;
            assertEquals(1, fonts.pendingGlyphCount());
            render.invoke(application);
            assertEquals(0, fonts.pendingGlyphCount());
            assertEquals(1, stage.invalidationsAtAct, "The native render loop must apply the context's metric dependencies before act");
            assertEquals(1, stage.draws);
            render.invoke(application);
            assertEquals(1, stage.root.invalidations, "An idle native window must not re-invalidate settled metrics");
            assertEquals(2, stage.draws);
        } finally {
            fonts.dispose(); Gdx.gl = previousGl; Gdx.gl20 = previousGl20; Gdx.graphics = previousGraphics;
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), type));
    }
    private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (instance, method, args) -> {
            Class<?> result = method.getReturnType();
            if (result == boolean.class) return false; if (result == int.class) return 0;
            if (result == long.class) return 0L; if (result == float.class) return 1f / 60;
            if (result == double.class) return 0d; return null;
        });
    }
    private static final class TestStage extends UiStage {
        TrackingGroup root; int invalidationsAtAct, draws;
        private TestStage() { super(null); }
        @Override public Group getRoot() { return root; }
        @Override public void act(float delta) { invalidationsAtAct = root.invalidations; }
        @Override public void draw() { draws++; }
    }
    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
    private static final class MetricsProvider implements UiFontProvider {
        @Override public BitmapFont create(Face face, int size) {
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
            data.lineHeight = size; data.capHeight = 24; data.descent = -6; data.spaceXadvance = 16;
            glyph(data, '?', 32); glyph(data, ' ', 16);
            return new BitmapFont(data, Array.with(new TextureRegion()), false) {
                @Override protected void load(BitmapFontData ignored) { }
            };
        }
        @Override public boolean supports(Face face, int point) { return face == Face.CJK ? point == '中' : point >= 32 && point < 127; }
        @Override public boolean generateGlyph(BitmapFont font, int point) { glyph(font.getData(), point, 20); return true; }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        private static void glyph(BitmapFont.BitmapFontData data, int point, int width) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph();
            glyph.id = point; glyph.width = glyph.xadvance = width; glyph.height = 24; data.setGlyph(point, glyph);
        }
    }
}
