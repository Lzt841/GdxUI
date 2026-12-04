package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiCanvasTransformTest {
    @Test void canvasGridSettingsAreConfigurableAndValidateInputs() {
        UiCanvas canvas = new UiCanvas(testContext());
        canvas.gridStep(48).gridOpacity(.25f).gridColor(Color.CYAN).gridVisible(false);
        assertEquals(48f, canvas.getGridStep());
        assertEquals(.25f, canvas.getGridOpacity());
        assertEquals(Color.CYAN, canvas.getGridColor());
        assertFalse(canvas.isGridVisible());
        assertThrows(IllegalArgumentException.class, () -> canvas.gridStep(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> canvas.gridOpacity(Float.POSITIVE_INFINITY));
    }

    @Test void zoomTransformKeepsTheWorldPointUnderTheAnchorFixed() {
        float oldPanX = 31, oldPanY = -7, oldZoom = .8f;
        float anchorX = 240, anchorY = 115, nextZoom = 2.25f;
        float worldX = (anchorX - oldPanX) / oldZoom;
        float worldY = (anchorY - oldPanY) / oldZoom;
        float[] next = UiCanvas.zoomTransform(oldPanX, oldPanY, oldZoom, anchorX, anchorY, nextZoom);
        assertEquals(anchorX, next[0] + worldX * nextZoom, .0001f);
        assertEquals(anchorY, next[1] + worldY * nextZoom, .0001f);
    }

    @Test void pinchGestureStaysWithCanvasInsteadOfYieldingToScrollableParent() throws Exception {
        UiCanvas canvas = new UiCanvas(testContext());
        java.lang.reflect.Field secondPointer = UiCanvas.class.getDeclaredField("secondPointer");
        secondPointer.setAccessible(true);
        secondPointer.setInt(canvas, 1);

        assertTrue(canvas.capturesPointerGesture(40, 30, Input.Buttons.LEFT, 1, -24));
    }

    @Test void alignmentUsesTheOutermostSelectedBoundsAndKeepsSizes() {
        Array<UiNodeGraph.Node> nodes = new Array<UiNodeGraph.Node>();
        UiNodeGraph.Node first = new UiNodeGraph.Node("a", "A", "", 10, 20).size(64, 44);
        UiNodeGraph.Node second = new UiNodeGraph.Node("b", "B", "", 90, 60).size(80, 60);
        UiNodeGraph.Node third = new UiNodeGraph.Node("c", "C", "", 160, 10).size(72, 52);
        nodes.add(first, second, third);
        UiNodeGraph.alignNodes(nodes, UiNodeGraph.Alignment.CENTER_Y);
        assertEquals(43, first.y, .001f);
        assertEquals(35, second.y, .001f);
        assertEquals(39, third.y, .001f);
        assertEquals(64, first.width, .001f);
        assertEquals(80, second.width, .001f);
    }

    @Test void distributionCreatesEqualGapsAndRequiresThreeNodes() {
        Array<UiNodeGraph.Node> nodes = new Array<UiNodeGraph.Node>();
        UiNodeGraph.Node left = new UiNodeGraph.Node("a", "A", "", 0, 0).size(64, 44);
        UiNodeGraph.Node middle = new UiNodeGraph.Node("b", "B", "", 44, 0).size(80, 50);
        UiNodeGraph.Node right = new UiNodeGraph.Node("c", "C", "", 160, 0).size(64, 44);
        nodes.add(right, middle, left);
        assertTrue(UiNodeGraph.distributeNodes(nodes, UiNodeGraph.Distribution.HORIZONTAL));
        assertEquals(0, left.x, .001f);
        assertEquals(72, middle.x, .001f);
        assertEquals(160, right.x, .001f);
        assertFalse(UiNodeGraph.distributeNodes(new Array<UiNodeGraph.Node>(new UiNodeGraph.Node[] {left, right}), UiNodeGraph.Distribution.HORIZONTAL));
    }

    private static UiContext testContext() {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            return (UiContext) unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(unsafe, UiContext.class);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to allocate a headless UiContext", exception);
        }
    }
}
