package com.lzt841.gdxui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import java.lang.reflect.Proxy;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Public Stage/Viewport mutations must keep the safe-area host in sync. */
class UiStageContentBoundsTest {
    @Test void idleFramesReuseProjectionAndDoNotValidateTheSafeAreaHost() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            assertBounds(content, 0, 0, 800, 600);
            int conversions = f.stage.conversions;
            content.invalidate();
            for (int frame = 0; frame < 240; frame++) f.stage.act(1f / 60);
            assertEquals(conversions, f.stage.conversions, "Idle frames must not unproject safe-area corners");
            assertTrue(content.needsLayout(), "An unchanged safe-area host must not be validated by act()");
        });
    }

    @Test void directlyUpdatingTheViewportAfterSurfaceResizeRefreshesOnTheNextAct() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            int conversions = f.stage.conversions;
            f.surface.width = 500; f.surface.height = 320;
            f.stage.getViewport().update(500, 320, true);
            f.stage.act(0);
            assertBounds(content, 0, 0, 500, 320);
            assertEquals(conversions + 2, f.stage.conversions);
            f.stage.act(0);
            assertEquals(conversions + 2, f.stage.conversions);
        });
    }

    @Test void surfaceResizeIsDetectedEvenIfViewportGeometryIsUnchanged() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            f.surface.width = 640; f.surface.height = 480;
            f.stage.act(0);
            assertBounds(content, 0, 0, 640, 480);
        });
    }

    @Test void directWorldSizeAndScreenRegionChangesInvalidateTheProjection() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            f.ui.setWindowInsets(150, 100, 50, 100, 0);
            int conversions = f.stage.conversions;
            f.stage.getViewport().setScreenBounds(100, 50, 600, 500);
            f.stage.act(0);
            assertBounds(content, 200f / 3, 60, 2200f / 3, 480);
            assertEquals(conversions + 2, f.stage.conversions);

            f.stage.getViewport().setWorldSize(400, 300);
            f.stage.act(0);
            assertBounds(content, 200f / 3, 60, 1000f / 3, 240);
            assertEquals(conversions + 4, f.stage.conversions);
        });
    }

    @Test void replacingTheViewportRefreshesTheExistingContentHost() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            NoGlScreenViewport replacement = new NoGlScreenViewport();
            replacement.setUnitsPerPixel(.5f); replacement.update(800, 600, true);
            f.stage.setViewport(replacement);
            f.stage.act(0);
            assertSame(content, f.stage.content());
            assertBounds(content, 0, 0, 400, 300);
        });
    }

    @Test void translatedAndZoomedCameraMatricesRefreshWithoutAResizeCallback() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            OrthographicCamera camera = (OrthographicCamera)f.stage.getCamera();
            camera.position.add(40, 30, 0); camera.update();
            f.stage.act(0);
            assertBounds(content, 40, 30, 760, 570);
            int conversions = f.stage.conversions;

            camera.zoom = .5f; camera.update();
            f.stage.act(0);
            assertBounds(content, 240, 180, 400, 300);
            assertEquals(conversions + 2, f.stage.conversions);
            // Recomputing the same matrix must not invalidate the snapshot.
            camera.update(); f.stage.act(0);
            assertEquals(conversions + 2, f.stage.conversions);
        });
    }

    @Test void cameraReplacementAndDirectInverseMatrixEditsAreObserved() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            JavaOnlyCamera replacement = new JavaOnlyCamera();
            replacement.viewportWidth = 800; replacement.viewportHeight = 600;
            replacement.position.set(420, 310, 0); replacement.update();
            f.stage.getViewport().setCamera(replacement);
            f.stage.act(0);
            assertBounds(content, 20, 10, 780, 590);

            replacement.invProjectionView.val[Matrix4.M03] += 25;
            replacement.invProjectionView.val[Matrix4.M13] += 15;
            f.stage.act(0);
            assertBounds(content, 45, 25, 755, 575);
        });
    }

    @Test void windowInsetsRefreshImmediatelyAndKeyboardOverlapDoesNotShrinkAppContent() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            f.ui.setWindowInsets(20, 30, 40, 10, 220);
            assertBounds(content, 20, 10, 740, 560);
            assertEquals(220, f.stage.getVisibleBounds().y, .001f);
            int conversions = f.stage.conversions;
            f.stage.act(0);
            assertEquals(conversions, f.stage.conversions);

            f.ui.setWindowInsets(10, 20, 30, 40, 0);
            assertBounds(content, 10, 40, 760, 540);
        });
    }

    @Test void densityAndUiScaleRefreshInsetsInLogicalUnits() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            f.ui.setWindowInsets(20, 30, 40, 10, 0);
            f.stage.setPixelDensity(2);
            assertBounds(content, 10, 5, 370, 280);
            f.stage.setUiScale(1.25f);
            assertBounds(content, 8, 4, 296, 224);
            int conversions = f.stage.conversions;
            f.stage.act(0);
            assertEquals(conversions, f.stage.conversions);
        });
    }

    @Test void externallyChangedHostBoundsAreRestoredWithoutReprojecting() {
        withStage(f -> {
            WidgetGroup content = f.stage.content();
            int conversions = f.stage.conversions;
            content.setBounds(15, 25, 100, 80);
            f.stage.act(0);
            assertBounds(content, 0, 0, 800, 600);
            assertEquals(conversions, f.stage.conversions);
        });
    }

    private static void assertBounds(WidgetGroup actor, float x, float y, float width, float height) {
        assertEquals(x, actor.getX(), .001f, "safe x");
        assertEquals(y, actor.getY(), .001f, "safe y");
        assertEquals(width, actor.getWidth(), .001f, "safe width");
        assertEquals(height, actor.getHeight(), .001f, "safe height");
    }

    private static void withStage(Consumer<Fixture> test) {
        Application previousApp = Gdx.app; Graphics previousGraphics = Gdx.graphics;
        Input previousInput = Gdx.input; Files previousFiles = Gdx.files;
        Fixture fixture = null;
        try {
            Surface surface = new Surface();
            Gdx.graphics = proxy(Graphics.class, (method, args) -> {
                if (method.equals("getWidth")) return surface.width;
                if (method.equals("getHeight")) return surface.height;
                return null;
            });
            // Disable desktop mouse hit tests, which perform their own unrelated conversions.
            Gdx.app = proxy(Application.class, (method, args) -> method.equals("getType") ? Application.ApplicationType.Android : null);
            Gdx.input = proxy(Input.class, (method, args) -> null);
            Gdx.files = proxy(Files.class, (method, args) -> null);
            fixture = new Fixture(surface); test.accept(fixture);
        } finally {
            if (fixture != null) { fixture.stage.dispose(); fixture.ui.fonts().dispose(); }
            Gdx.app = previousApp; Gdx.graphics = previousGraphics;
            Gdx.input = previousInput; Gdx.files = previousFiles;
        }
    }

    private static final class Surface { int width = 800, height = 600; }

    private static final class Fixture {
        final Surface surface;
        final UiContext ui = NoGlUiContext.create();
        final TrackingStage stage;
        Fixture(Surface surface) {
            this.surface = surface;
            ui.setWindowInsets(0, 0, 0, 0, 0);
            stage = new TrackingStage(ui, new NoGlScreenViewport(), proxy(Batch.class, (method, args) -> null));
            stage.setActionsRequestRendering(false);
        }
    }

    private static final class TrackingStage extends UiStage {
        int conversions;
        TrackingStage(UiContext ui, ScreenViewport viewport, Batch batch) { super(ui, viewport, batch); }
        @Override public Vector2 screenToStageCoordinates(Vector2 coordinates) {
            conversions++; return super.screenToStageCoordinates(coordinates);
        }
    }

    /** Uses standard ScreenViewport sizing and Camera.unproject without GL viewport calls. */
    private static final class NoGlScreenViewport extends ScreenViewport {
        NoGlScreenViewport() { super(new JavaOnlyCamera()); }
        @Override public void apply(boolean centerCamera) {
            Camera camera = getCamera();
            camera.viewportWidth = getWorldWidth(); camera.viewportHeight = getWorldHeight();
            if (centerCamera) camera.position.set(getWorldWidth() / 2, getWorldHeight() / 2, 0);
            camera.update();
        }
    }

    /** Frustum updates use native bulk math; unprojection only needs the Java inverse. */
    private static final class JavaOnlyCamera extends OrthographicCamera {
        @Override public void update(boolean updateFrustum) {
            super.update(false);
            invProjectionView.set(combined).inv();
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
