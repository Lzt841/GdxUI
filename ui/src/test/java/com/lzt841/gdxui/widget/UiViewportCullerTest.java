package com.lzt841.gdxui.widget;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.lzt841.gdxui.NoGlUiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiViewportCullerTest {
    @Test void cullingReachesNestedLayoutsAndRestoresEveryCallerOwnedArea() {
        Group root = group(0, -800, 300, 1000), grid = group(0, 0, 300, 1000);
        Group card = group(0, 820, 300, 140), offscreen = group(0, 100, 300, 140);
        root.addActor(grid); grid.addActor(card); grid.addActor(offscreen);
        card.addActor(box(0, 0, 100, 100));
        Rectangle original = new Rectangle(0, 0, 250, 1000); grid.setCullingArea(original);
        UiViewportCuller culler = new UiViewportCuller();
        culler.begin(root, new Rectangle(0, 0, 300, 200));
        assertEquals(new Rectangle(0, 800, 300, 200), root.getCullingArea());
        assertEquals(new Rectangle(0, 800, 250, 200), grid.getCullingArea());
        assertEquals(new Rectangle(0, -20, 250, 200), card.getCullingArea());
        assertNull(offscreen.getCullingArea(), "Do not traverse an already culled subtree");
        assertEquals(3, culler.getGroupCount());
        culler.end();
        assertNull(root.getCullingArea()); assertSame(original, grid.getCullingArea()); assertNull(card.getCullingArea());
        assertEquals(new Rectangle(0, 0, 250, 1000), original);
        root.remove(); culler.begin(root, new Rectangle(0, 0, 100, 100)); culler.end();
        assertSame(original, grid.getCullingArea());
    }

    @Test void transformedOrUnboundedChildrenCannotBeCulledUsingTheirRawBounds() {
        Group root = group(0, 0, 300, 300), child = group(150, 0, 100, 100);
        child.setScale(2); root.addActor(child); child.addActor(box(0, 0, 80, 80));
        UiViewportCuller culler = new UiViewportCuller();
        culler.begin(root, new Rectangle(180, 0, 100, 100));
        assertNull(root.getCullingArea());
        assertEquals(new Rectangle(15, 0, 50, 50), child.getCullingArea());
        culler.end(); assertNull(child.getCullingArea());
        child.setTransform(false); // Scene2D ignores scale when drawing this group.
        culler.begin(root, new Rectangle(180, 0, 100, 100));
        assertEquals(new Rectangle(30, 0, 100, 100), child.getCullingArea()); culler.end();
    }

    @Test void paneRejectsDisabledTransformSoInheritedCullingAndCoordinatesMatchItsDrawingMatrix() {
        Group root = group(0, 0, 500, 500), content = group(0, 0, 400, 300);
        UiScrollPane pane = new UiScrollPane(NoGlUiContext.create(), content);
        pane.setBounds(100, 50, 400, 300); pane.setOrigin(20, 10); pane.setScale(2, 3);
        pane.setTransform(false);
        assertTrue(pane.isTransform(), "A viewport's applied matrix must also govern child drawing and culling");
        root.addActor(pane); pane.validate();
        Rectangle original = new Rectangle(10, 10, 100, 100); pane.setCullingArea(original);
        UiViewportCuller culler = new UiViewportCuller();
        try {
            // Inverse of x=100+20+(localX-20)*2, y=50+10+(localY-10)*3.
            culler.begin(root, new Rectangle(140, 90, 120, 180));
            assertEquals(new Rectangle(30, 20, 60, 60), pane.getCullingArea());
            assertNull(content.getCullingArea(), "Nested panes prepare their own content clipping");
            Vector2 local = pane.parentToLocalCoordinates(new Vector2(140, 90));
            assertEquals(30, local.x, .001f); assertEquals(20, local.y, .001f);
            Vector2 parent = pane.localToParentCoordinates(local);
            assertEquals(140, parent.x, .001f); assertEquals(90, parent.y, .001f);
        } finally { culler.end(); }
        assertSame(original, pane.getCullingArea());
        assertEquals(new Rectangle(10, 10, 100, 100), original);
        assertNull(root.getCullingArea());
    }

    private static Group group(float x, float y, float w, float h) { Group g = new Group(); g.setBounds(x, y, w, h); return g; }
    private static Actor box(float x, float y, float w, float h) { Actor a = new Actor(); a.setBounds(x, y, w, h); return a; }
}
