package com.lzt841.gdxui.layout;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextField;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiScaleBoxTest {
    @Test void fitCentersUniformScaledContentWithoutChangingItsLogicalDimensions() {
        Actor child = raw(200, 100); UiScaleBox box = box(child); size(box, 300, 300);
        assertEquals(UiScaleBox.Mode.FIT, box.getMode()); assertTrue(box.isClip()); assertTrue(box.isUpscaleAllowed());
        assertEquals(1.5f, box.getContentScaleX()); assertEquals(1.5f, box.getContentScaleY()); bounds(child, 0, 0, 200, 100);
        point(child, 0, 0, 0, 75); point(child, 200, 100, 300, 225);
        assertSame(child, box.getActor()); assertNotSame(box, child.getParent());
    }

    @Test void fillCropsUniformlyAndViewportLimitsHitsToTheVisiblePart() {
        Actor child = raw(200, 100); UiScaleBox box = box(child).mode(UiScaleBox.Mode.FILL); size(box, 300, 300);
        assertEquals(3, box.getContentScaleX()); assertEquals(3, box.getContentScaleY()); point(child, 0, 0, -150, 0);
        assertSame(child, box.hit(1, 150, true)); assertNull(box.hit(-1, 150, true)); assertNull(box.hit(300, 150, true));
        box.clip(false); assertNull(box.hit(-100, 150, true));
    }

    @Test void stretchUsesIndependentScalesAndNoneKeepsTheDesignSize() {
        Actor child = raw(200, 100); UiScaleBox box = box(child).mode(UiScaleBox.Mode.STRETCH); size(box, 300, 300);
        assertEquals(1.5f, box.getContentScaleX()); assertEquals(3, box.getContentScaleY()); point(child, 200, 100, 300, 300);
        box.mode(UiScaleBox.Mode.NONE); box.validate(); assertEquals(1, box.getContentScaleX()); assertEquals(1, box.getContentScaleY()); point(child, 0, 0, 50, 100);
    }

    @Test void disablingUpscaleCapsBothAxesWhileRetainingShrinkBehavior() {
        UiScaleBox box = box(raw(200, 100)).allowUpscale(false); size(box, 400, 400);
        assertEquals(1, box.getContentScaleX()); assertEquals(1, box.getContentScaleY());
        box.mode(UiScaleBox.Mode.STRETCH); size(box, 100, 400); assertEquals(.5f, box.getContentScaleX()); assertEquals(1, box.getContentScaleY());
        box.mode(UiScaleBox.Mode.FILL); box.validate(); assertEquals(1, box.getContentScaleX()); assertEquals(1, box.getContentScaleY());
        box.mode(UiScaleBox.Mode.FIT); box.validate(); assertEquals(.5f, box.getContentScaleX());
    }

    @Test void paddingAndAlignmentDefineTheUnscaledViewportAndOverflowPivot() {
        Actor child = raw(100, 50); UiScaleBox box = box(child).mode(UiScaleBox.Mode.NONE).pad(5, 10, 15, 20).align(Align.topRight); size(box, 300, 200);
        Rectangle viewport = box.getViewportBounds(new Rectangle()); assertEquals(new Rectangle(20, 15, 270, 180), viewport); point(child, 0, 0, 190, 145);
        box.align(Align.bottomLeft); box.validate(); point(child, 0, 0, 20, 15);
        assertNull(box.hit(19, 20, true)); assertNull(box.hit(30, 14, true)); assertSame(child, box.hit(30, 20, true));
        box.align(Align.center).mode(UiScaleBox.Mode.FILL); box.validate(); point(child, 0, 0, -25, 15);
    }

    @Test void explicitContentSizeDefinesTheDesignCanvasAndNaturalSizeRestoresOriginalRawSize() {
        Actor child = raw(80, 40); UiScaleBox box = box(child).contentSize(400, 300); size(box, 200, 150);
        assertTrue(box.isContentSizeFixed()); bounds(child, 0, 0, 400, 300); assertEquals(400, box.getContentWidth()); assertEquals(300, box.getContentHeight());
        assertEquals(.5f, box.getContentScaleX()); box.naturalSize(); box.validate();
        assertFalse(box.isContentSizeFixed()); assertEquals(80, box.getContentWidth()); assertEquals(40, box.getContentHeight()); bounds(child, 0, 0, 80, 40);
    }

    @Test void naturalMeasurementsHonorLayoutLimitsAndAssignWidthBeforeWrappedHeight() {
        Probe child = new Probe(); child.preferredWidth = 240; child.minimumWidth = 100; child.maximumWidth = 180;
        child.minimumHeight = 20; child.wrapped = true;
        UiScaleBox box = box(child); size(box, 90, 90);
        assertEquals(180, box.getContentWidth()); assertEquals(80, box.getContentHeight()); assertEquals(.5f, box.getContentScaleX());
        assertEquals(180, box.getPrefWidth()); assertEquals(80, box.getPrefHeight()); assertEquals(0, box.getMinWidth()); assertEquals(0, box.getMinHeight());
        size(box, 500, 300); assertEquals(180, box.getContentWidth()); assertEquals(80, box.getContentHeight());
    }

    @Test void fixedCanvasNeverReadsChildPreferredSizesAndParentResizesOnlyPlaceIt() {
        Probe child = new Probe(); UiScaleBox box = box(child).contentSize(640, 480); size(box, 320, 240);
        assertEquals(0, child.reads); long measured = box.getMeasurementCount(), placed = box.getLayoutCount();
        size(box, 480, 300); assertEquals(measured, box.getMeasurementCount()); assertEquals(placed + 1, box.getLayoutCount()); assertEquals(0, child.reads);
        box.mode(UiScaleBox.Mode.FILL).align(Align.topRight).allowUpscale(false); box.validate(); assertEquals(measured, box.getMeasurementCount()); assertEquals(0, child.reads);
    }

    @Test void naturalCanvasAlsoReusesItsDesignMeasurementWhenOnlyTheViewportChanges() {
        Probe child = new Probe(); UiScaleBox box = box(child); size(box, 320, 240); long measured = box.getMeasurementCount(); int reads = child.reads;
        size(box, 640, 480); size(box, 100, 200); assertEquals(measured, box.getMeasurementCount()); assertEquals(reads, child.reads);
        stable(box);
    }

    @Test void childInvalidationRemeasuresNaturalContentButOnlyValidatesAFixedCanvas() {
        Probe child = new Probe(); UiScaleBox box = box(child); size(box, 200, 200); long measured = box.getMeasurementCount();
        child.preferredWidth = 300; child.invalidateHierarchy(); box.validate(); assertTrue(box.getMeasurementCount() > measured); assertEquals(300, box.getContentWidth());
        box.contentSize(640, 480); box.validate(); measured = box.getMeasurementCount(); int reads = child.reads;
        child.preferredWidth = 500; child.invalidateHierarchy(); box.validate(); assertEquals(measured, box.getMeasurementCount()); assertEquals(reads, child.reads); assertEquals(640, child.getWidth());
    }

    @Test void rawActorExternalResizeUpdatesNaturalDesignAndDoesNotPromoteScaledSize() {
        Actor child = raw(80, 40); UiScaleBox box = box(child); size(box, 800, 400); assertEquals(80, box.getContentWidth()); assertEquals(10, box.getContentScaleX());
        child.setSize(120, 60); box.validate(); assertEquals(120, box.getContentWidth()); assertEquals(60, box.getContentHeight());
        size(box, 300, 150); assertEquals(120, box.getContentWidth()); assertEquals(2.5f, box.getContentScaleX());
    }

    @Test void hiddenAndExternallyReparentedChildrenStopContributingWithoutBeingDestroyed() {
        Actor child = raw(100, 50); UiScaleBox box = box(child).pad(4); size(box, 200, 100); child.setVisible(false); box.validate();
        assertEquals(8, box.getPrefWidth()); assertEquals(8, box.getPrefHeight()); assertNull(box.hit(50, 50, true));
        child.setVisible(true); box.validate(); assertEquals(108, box.getPrefWidth());
        Group other = new Group(); other.addActor(child); assertNull(box.getActor()); assertEquals(8, box.getPrefWidth()); assertSame(other, child.getParent());
    }

    @Test void fontGenerationAndPaddingMetricsRefreshNaturalContentAndViewport() {
        UiContext ui = NoGlUiContext.create(); UiLabel label = new UiLabel(ui, "Preview text", 13); UiScaleBox box = new UiScaleBox(ui, label).pad(10); size(box, 300, 200);
        float width = box.getContentWidth(), height = box.getContentHeight(); long measures = box.getMeasurementCount(); ui.fonts().setScaleMultiplier(1.6f); box.validate();
        assertTrue(box.getContentWidth() > width); assertTrue(box.getContentHeight() > height); assertTrue(box.getMeasurementCount() > measures);
        ui.metrics().setSpacingScale(2); ui.metrics().setPaddingScale(1.5f); box.validate(); assertEquals(new Rectangle(30, 30, 240, 140), box.getViewportBounds(new Rectangle()));
    }

    @Test void existingActorTransformsAndTouchabilityRemainCallerOwned() {
        Actor child = raw(100, 50); child.setOrigin(7, 9); child.setScale(.8f, .9f); child.setRotation(12); child.setTouchable(Touchable.disabled);
        UiScaleBox box = box(child); size(box, 300, 200);
        assertEquals(7, child.getOriginX()); assertEquals(9, child.getOriginY()); assertEquals(.8f, child.getScaleX()); assertEquals(.9f, child.getScaleY()); assertEquals(12, child.getRotation());
        assertEquals(Touchable.disabled, child.getTouchable()); assertNull(box.hit(150, 100, true));
    }

    @Test void nestedTransformCoordinatesRoundTripAndHitTheSameInteractiveActor() {
        Actor child = raw(200, 100); UiScaleBox box = box(child).contentSize(200, 100); box.setBounds(30, 40, 100, 100);
        Group parent = new Group(); parent.setPosition(100, 50); parent.setScale(1.2f); parent.setRotation(10); parent.addActor(box); box.validate();
        Vector2 world = child.localToStageCoordinates(new Vector2(40, 20)), local = box.stageToLocalCoordinates(new Vector2(world));
        assertSame(child, box.hit(local.x, local.y, true)); Vector2 back = child.stageToLocalCoordinates(new Vector2(world)); assertEquals(40, back.x, .001f); assertEquals(20, back.y, .001f);
    }

    @Test void realInputListenerReceivesUnscaledClickAndDragCoordinates() {
        Actor child = raw(200, 100); UiScaleBox box = box(child).contentSize(200, 100); box.setBounds(10, 20, 100, 100); box.validate();
        final float[] down = new float[2], drag = new float[2];
        child.addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) { down[0] = x; down[1] = y; return true; }
            @Override public void touchDragged(InputEvent event, float x, float y, int pointer) { drag[0] = x; drag[1] = y; }
        });
        input(box, child, InputEvent.Type.touchDown, 40, 20); input(box, child, InputEvent.Type.touchDragged, 100, 80);
        assertEquals(40, down[0], .001f); assertEquals(20, down[1], .001f); assertEquals(100, drag[0], .001f); assertEquals(80, drag[1], .001f);
    }

    @Test void resizingRetainsTheRealEditorValueSelectionAndStageFocus() {
        UiTextField field = new UiTextField(NoGlUiContext.create()).text("retained draft"); field.setSelection(12, 3);
        UiScaleBox box = box(field).contentSize(320, 80); TestStage stage = TestStage.create(); stage.addActor(box); stage.focus = field;
        size(box, 320, 80); size(box, 160, 160); box.mode(UiScaleBox.Mode.FILL); box.validate();
        assertSame(field, stage.focus); assertSame(field, box.getActor()); assertEquals("retained draft", field.getText()); assertEquals(12, field.model().getAnchor()); assertEquals(3, field.getCaretPosition());
    }

    @Test void allNativeAddPathsRejectASecondActorBeforeReparentingItAndRejectCycles() {
        Actor original = raw(100, 50), other = raw(40, 20); Group former = new Group(); former.addActor(other); UiScaleBox box = box(original); Group ancestor = new Group(); ancestor.addActor(box);
        assertThrows(IllegalStateException.class, () -> box.addActor(other)); assertThrows(IllegalStateException.class, () -> box.addActorAt(0, other));
        assertThrows(IllegalStateException.class, () -> box.addActorBefore(original, other)); assertThrows(IllegalStateException.class, () -> box.addActorAfter(original, other)); assertSame(former, other.getParent());
        assertSame(original, box.getActor()); assertThrows(IllegalArgumentException.class, () -> box.setActor(ancestor)); assertThrows(IllegalArgumentException.class, () -> box.addActor(box));
        assertThrows(IllegalArgumentException.class, () -> box.setActor(original.getParent()));
    }

    @Test void replacementClearAndNativeRemoveKeepTheScaleBoxReusable() {
        Actor first = raw(100, 50), second = raw(80, 40); UiScaleBox box = box(first); box.setActor(second); assertNull(first.getParent()); assertSame(second, box.getActor());
        box.clearChildren(); assertNull(second.getParent()); assertNull(box.getActor()); box.addActor(first); assertSame(first, box.removeActorAt(0, true)); assertNull(box.getActor());
        box.addActorAt(0, second); assertTrue(box.removeActor(second)); assertFalse(box.removeActor(first)); box.setActor(first); first.remove(); assertNull(box.getActor());
        box.setActor(second); size(box, 160, 80); assertEquals(2, box.getContentScaleX());
    }

    @Test void zeroViewportAndZeroNaturalContentNeverHitOrCreateNonFiniteTransforms() {
        UiScaleBox box = box(raw(100, 50)); size(box, 0, 100); assertEquals(0, box.getContentScaleX()); assertNull(box.hit(0, 50, true));
        size(box, 100, 0); assertEquals(0, box.getContentScaleY()); assertNull(box.hit(50, 0, true));
        box.setActor(raw(0, 0)); size(box, 100, 100); assertEquals(0, box.getContentScaleX()); assertNull(box.hit(50, 50, true));
        box.setActor(null); assertEquals(0, box.getPrefWidth()); assertEquals(0, box.getPrefHeight());
    }

    @Test void unclippedDrawingRestoresBatchTransformEvenWhenContentThrows() {
        IllegalStateException failure = new IllegalStateException("draw"); Actor child = new Actor() { @Override public void draw(Batch batch, float alpha) { throw failure; } }; child.setSize(100, 50);
        UiScaleBox box = box(child).clip(false); box.setBounds(20, 30, 200, 100);
        final Matrix4 transform = new Matrix4().translate(7, 11, 0); final Matrix4 expected = new Matrix4(transform);
        Batch batch = (Batch)Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[]{Batch.class}, (proxy, method, args) -> {
            if (method.getName().equals("getTransformMatrix")) return transform;
            if (method.getName().equals("setTransformMatrix")) { transform.set((Matrix4)args[0]); return null; }
            if (method.getReturnType() == boolean.class) return false; if (method.getReturnType() == int.class) return 0; if (method.getReturnType() == float.class) return 0f; return null;
        });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> box.draw(batch, 1))); assertArrayEquals(expected.val, transform.val, .0001f);
    }

    @Test void invalidConfigurationIsRejectedBeforeReplacingTheExistingDesign() {
        UiScaleBox box = box(raw(100, 50)).contentSize(640, 480); assertThrows(IllegalArgumentException.class, () -> box.contentSize(0, 20));
        assertThrows(IllegalArgumentException.class, () -> box.contentSize(20, Float.NaN)); assertThrows(IllegalArgumentException.class, () -> box.mode(null));
        assertThrows(IllegalArgumentException.class, () -> box.align(Align.left | Align.right)); assertThrows(IllegalArgumentException.class, () -> box.pad(-1));
        assertThrows(IllegalArgumentException.class, () -> box.pad(0, 0, 0, Float.POSITIVE_INFINITY)); assertThrows(IllegalArgumentException.class, () -> new UiScaleBox(null));
        assertEquals(640, box.getContentWidth()); assertEquals(480, box.getContentHeight());
    }

    @Test void fixedCanvasRestoresExternallyChangedRawAndLayoutSizesWithoutRemeasuring() {
        for (Actor child : new Actor[]{raw(80, 40), new Probe()}) {
            UiScaleBox box = box(child).contentSize(640, 480); size(box, 320, 240); long measured = box.getMeasurementCount(), layouts = box.getLayoutCount();
            child.setSize(300, 200); box.validate(); bounds(child, 0, 0, 640, 480);
            assertEquals(measured, box.getMeasurementCount()); assertEquals(layouts + 1, box.getLayoutCount()); stable(box);
        }
    }
    @Test void hidingAncestorOrRemovingInvalidatesLateNativeUpdatesAndOldKeyboardEvents() {
        for (int kind = 0; kind < 3; kind++) {
            UiContext ui = NoGlUiContext.create(); DelayedAdapter adapter = new DelayedAdapter(); ui.setTextInputAdapter(adapter);
            UiTextField field = new UiTextField(ui).text("retained"); UiScaleBox box = new UiScaleBox(ui, field).contentSize(320, 80);
            TestStage stage = TestStage.create(); Group parent = new Group(); stage.addActor(parent); parent.addActor(box); stage.focus = field; size(box, 320, 80);
            field.requestNativeInput(); UiTextInputAdapter.Session old = adapter.live; assertNotNull(old);
            if (kind == 0) box.setVisible(false); else if (kind == 1) { parent.setVisible(false); box.act(.016f); } else box.remove();
            assertNull(adapter.live); old.update("late native text", 4, 4); assertEquals("retained", field.getText());
            InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyTyped); event.setCharacter('X'); event.setStage(stage); field.fire(event); assertEquals("retained", field.getText());
            box.setVisible(true); parent.setVisible(true); if (kind == 2) parent.addActor(box); box.act(.016f);
            old.update("still stale", 4, 4); assertEquals("retained", field.getText());
        }
    }
    @Test void hidingAndShowingAnArmedButtonCancelsItsOldEnterPress() {
        java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger(); UiButton button = new UiButton(NoGlUiContext.create(), "Preview").onClick(clicks::incrementAndGet);
        UiScaleBox box = box(button); TestStage stage = TestStage.create(); stage.addActor(box); size(box, 320, 100); stage.focus = button;
        InputEvent down = new InputEvent(); down.setType(InputEvent.Type.keyDown); down.setKeyCode(com.badlogic.gdx.Input.Keys.ENTER); button.fire(down); assertTrue(button.isPressed());
        box.setVisible(false); box.setVisible(true); InputEvent up = new InputEvent(); up.setType(InputEvent.Type.keyUp); up.setKeyCode(com.badlogic.gdx.Input.Keys.ENTER); button.fire(up);
        assertEquals(0, clicks.get()); assertFalse(button.isPressed());
    }

    private static UiScaleBox box(Actor actor) { return new UiScaleBox(NoGlUiContext.create(), actor); }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void size(UiScaleBox box, float width, float height) { box.setSize(width, height); box.validate(); }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .001f); assertEquals(y, actor.getY(), .001f); assertEquals(width, actor.getWidth(), .001f); assertEquals(height, actor.getHeight(), .001f); }
    private static void point(Actor actor, float x, float y, float expectedX, float expectedY) { Vector2 at = actor.localToStageCoordinates(new Vector2(x, y)); assertEquals(expectedX, at.x, .001f); assertEquals(expectedY, at.y, .001f); }
    private static void stable(UiScaleBox box) { long measures = box.getMeasurementCount(), layouts = box.getLayoutCount(); for (int i = 0; i < 120; i++) { box.act(1f / 60); box.getPrefWidth(); box.getPrefHeight(); box.validate(); } assertEquals(measures, box.getMeasurementCount()); assertEquals(layouts, box.getLayoutCount()); }
    private static void input(UiScaleBox box, Actor child, InputEvent.Type type, float x, float y) {
        Vector2 world = child.localToStageCoordinates(new Vector2(x, y)); Vector2 local = box.stageToLocalCoordinates(new Vector2(world)); Actor hit = box.hit(local.x, local.y, true); assertSame(child, hit);
        InputEvent event = new InputEvent(); event.setType(type); event.setStageX(world.x); event.setStageY(world.y); event.setPointer(0); event.setButton(0); event.setTouchFocus(false); hit.fire(event);
    }
    private static final class Probe extends Widget {
        float preferredWidth = 200, minimumWidth, maximumWidth, minimumHeight; boolean wrapped; int reads;
        @Override public float getPrefWidth() { reads++; return preferredWidth; }
        @Override public float getMinWidth() { reads++; return minimumWidth; }
        @Override public float getMaxWidth() { reads++; return maximumWidth; }
        @Override public float getPrefHeight() { reads++; return wrapped ? 14400 / Math.max(1, getWidth()) : 100; }
        @Override public float getMinHeight() { reads++; return minimumHeight; }
    }
    private static final class Root extends Group { void bind(Stage stage) { setStage(stage); } }
    private static final class DelayedAdapter implements UiTextInputAdapter {
        Session live;
        @Override public void open(Session value) { live = value; }
        @Override public boolean isOpenFor(Object owner) { return live != null && live.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { live = null; }
    }
    private static final class TestStage extends Stage {
        Root root; Actor focus;
        private TestStage() { super((Viewport)null, (Batch)null); }
        static TestStage create() {
            try {
                Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
                TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), TestStage.class); stage.root = new Root(); stage.root.bind(stage); return stage;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public Actor getKeyboardFocus() { return focus; }
        @Override public boolean setKeyboardFocus(Actor actor) { focus = actor; return true; }
        @Override public void cancelTouchFocus(Actor actor) { }
        @Override public void unfocus(Actor actor) { if (focus == actor || focus != null && focus.isDescendantOf(actor)) focus = null; }
        @Override protected void actorRemoved(Actor actor) { }
    }
}
