package com.lzt841.gdxui.svg;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.viewport.Viewport;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiSvgVectorLifecycleTest {
    @Test void hiddenAncestorStopsBuiltinAnimationAndRenderingButKeepsSceneActions() {
        try (Fixture f = new Fixture()) {
            Document document = new Document(true);
            UiSvgVector vector = new UiSvgVector(document);
            Group page = new Group(), container = new Group();
            page.addActor(container); container.addActor(vector); f.stage.addActor(page);
            final int[] actions = {0};
            vector.addAction(new Action() {
                @Override public boolean act(float delta) { actions[0]++; return false; }
            });
            page.setVisible(false); f.requests = 0;
            for (int i = 0; i < 240; i++) f.stage.act(1f / 60);
            assertEquals(240, actions[0], "Application Actions must keep their Scene2D lifecycle");
            assertEquals(0, document.updates, "A hidden page must not advance its built-in SVG timeline");
            assertEquals(0, f.requests, "A hidden SVG must not keep a noncontinuous renderer awake");
            page.setVisible(true); f.stage.act(.25f);
            assertEquals(.25f, document.time, .0001f, "Revealing the page resumes without catching up hidden time");
            assertEquals(1, document.updates); assertEquals(1, f.requests);
        }
    }

    @Test void ownVisibilityAndNestedVisibilityBothSuspendTheTimeline() {
        try (Fixture f = new Fixture()) {
            Document document = new Document(true); UiSvgVector vector = new UiSvgVector(document);
            Group parent = new Group(); parent.addActor(vector); f.stage.addActor(parent);
            vector.setVisible(false); f.requests = 0; f.stage.act(.1f);
            assertEquals(0, document.updates); assertEquals(0, f.requests);
            vector.setVisible(true); parent.setVisible(false); f.stage.act(.1f);
            assertEquals(0, document.updates); assertEquals(0, f.requests);
            parent.setVisible(true); f.stage.act(.1f);
            assertEquals(.1f, document.time, .0001f); assertEquals(1, f.requests);
        }
    }

    @Test void speedChangesWakePlaybackAndRepeatedSpeedDoesNotRequestAnotherFrame() {
        try (Fixture f = new Fixture()) {
            Document document = new Document(true); UiSvgVector vector = new UiSvgVector(document);
            f.stage.addActor(vector); vector.speed(0); f.requests = 0;
            for (int i = 0; i < 120; i++) f.stage.act(1f / 60);
            assertEquals(0, document.updates); assertEquals(0, f.requests);
            vector.speed(2);
            assertEquals(1, f.requests, "Resuming from zero speed must schedule the first frame");
            vector.speed(2); assertEquals(1, f.requests);
            f.stage.act(.25f); assertEquals(.5f, document.time, .0001f);
            vector.pause(); f.requests = 0;
            for (int i = 0; i < 120; i++) f.stage.act(1f / 60);
            assertEquals(.5f, document.time, .0001f); assertEquals(0, f.requests);
            vector.play(); assertEquals(1, f.requests);
        }
    }

    @Test void zeroTimeStepKeepsVisiblePlaybackScheduledAndInvalidStepsAreIgnored() {
        try (Fixture f = new Fixture()) {
            Document document = new Document(true); UiSvgVector vector = new UiSvgVector(document);
            f.stage.addActor(vector); f.requests = 0;
            for (float delta : new float[] {-1, Float.NaN, Float.POSITIVE_INFINITY}) vector.act(delta);
            assertEquals(0, document.updates); assertEquals(0, f.requests);
            vector.act(0);
            assertEquals(0, document.updates); assertEquals(1, f.requests);
            assertEquals(0f, document.time);
            vector.act(.1f); assertEquals(.1f, document.time, .0001f);
        }
    }

    @Test void staticAndDisposedDocumentsDoNotContinuouslyScheduleFrames() {
        try (Fixture f = new Fixture()) {
            Document still = new Document(false), animated = new Document(true);
            UiSvgVector staticVector = new UiSvgVector(still).play();
            UiSvgVector disposedVector = new UiSvgVector(animated, true);
            f.stage.addActor(staticVector); f.stage.addActor(disposedVector);
            disposedVector.dispose(); disposedVector.dispose(); f.requests = 0;
            for (int i = 0; i < 120; i++) f.stage.act(1f / 60);
            assertEquals(0, still.updates); assertEquals(0, animated.updates);
            assertEquals(1, animated.disposals); assertEquals(0, f.requests);
        }
    }

    @Test void callerOwnedDocumentStillSupportsExplicitDetachedActAndSeek() {
        try (Fixture f = new Fixture()) {
            Document document = new Document(true); UiSvgVector vector = new UiSvgVector(document);
            vector.seek(2).act(.5f); assertEquals(2.5f, document.time, .0001f);
            vector.dispose(); assertEquals(0, document.disposals);
            vector.act(1); assertEquals(2.5f, document.time, .0001f);
        }
    }

    @Test void rasterTintChangesWakeIdleRenderingAndKeepTheSourceColorIndependent() {
        try (Fixture f = new Fixture()) {
            SvgTextureCache cache = new SvgTextureCache((svg, width, height) -> new byte[0]);
            UiSvgImage image = new UiSvgImage(cache, "<svg/>");
            Color color = new Color(.25f, .5f, .75f, 1); f.requests = 0;
            image.setTint(color);
            assertEquals(1, f.requests, "A tint edit must become visible when rendering is idle");
            color.set(Color.RED); assertEquals(new Color(.25f, .5f, .75f, 1), image.getTint());
            image.setTint(new Color(.25f, .5f, .75f, 1)); assertEquals(1, f.requests);
            // Color.equals compares packed bytes; the batch still receives float components.
            image.setTint(new Color(.2501f, .5f, .75f, 1));
            assertEquals(.2501f, image.getTint().r); assertEquals(2, f.requests);
            image.setTint(image.getTint().set(Color.GREEN)); assertEquals(3, f.requests);
            image.setTint(null); assertEquals(Color.WHITE, image.getTint()); assertEquals(4, f.requests);
            cache.dispose();
        }
    }

    private static final class Document implements SvgVectorDocument {
        final boolean animated;
        float time;
        int updates, disposals;
        Document(boolean animated) { this.animated = animated; }
        @Override public float getWidth() { return 120; }
        @Override public float getHeight() { return 80; }
        @Override public boolean isAnimated() { return animated; }
        @Override public float getTime() { return time; }
        @Override public void setTime(float seconds) { time = seconds; updates++; }
        @Override public void draw(Batch batch, float x, float y, float width, float height, Color tint, float alpha) { }
        @Override public void dispose() { disposals++; }
    }

    private static final class Fixture implements AutoCloseable {
        final Application previousApp = Gdx.app;
        final Graphics previous = Gdx.graphics;
        final Stage stage;
        int requests;
        Fixture() {
            Gdx.app = proxy(Application.class, (method, args) ->
                method.equals("getType") ? Application.ApplicationType.Android : null);
            Gdx.graphics = proxy(Graphics.class, (method, args) -> {
                if (method.equals("requestRendering")) requests++;
                if (method.equals("getWidth")) return 800;
                if (method.equals("getHeight")) return 600;
                return null;
            });
            Viewport viewport = new Viewport() {
                @Override public void update(int width, int height, boolean centerCamera) {
                    setScreenBounds(0, 0, width, height); setWorldSize(width, height);
                }
            };
            viewport.setCamera(new OrthographicCamera());
            stage = new Stage(viewport, proxy(Batch.class, (method, args) -> null));
            stage.setActionsRequestRendering(false);
        }
        @Override public void close() {
            try { stage.dispose(); } finally { Gdx.graphics = previous; Gdx.app = previousApp; }
        }
    }

    private interface Call { Object result(String method, Object[] args); }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, Call call) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (instance, method, args) -> {
            Object result = call.result(method.getName(), args);
            if (result != null) return result;
            Class<?> returns = method.getReturnType();
            if (returns == boolean.class) return false; if (returns == int.class) return 0;
            if (returns == long.class) return 0L; if (returns == float.class) return 0f;
            if (returns == double.class) return 0d; return null;
        });
    }
}
