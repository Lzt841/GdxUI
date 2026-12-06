package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiLabel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiAnchorConstrainedLayoutTest {
    @Test void anchorStretchUsesPaddedRectangleAndSignedEndpointOffsets() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()).pad(5, 10, 15, 20);
        Actor child = raw(40, 20); layout.add(child, 0, 0, 1, 1).offsets(child, 4, 6, -8, -10);
        layout.setSize(300, 200); layout.validate(); bounds(child, 24, 21, 258, 164);
        layout.setSize(500, 300); layout.validate(); bounds(child, 24, 21, 458, 264);
    }
    @Test void anchorPointUsesNaturalSizeAndAlignmentPivotAtEveryCorner() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()).pad(5, 10, 15, 20);
        Actor child = raw(40, 20); layout.add(child, 1, 1, 1, 1).align(child, Align.topRight).offset(child, -8, -6);
        layout.setSize(300, 200); layout.validate(); bounds(child, 242, 169, 40, 20);
        layout.anchors(child, 0, 0, 0, 0).align(child, Align.bottomLeft).offset(child, 0, 0); layout.validate(); bounds(child, 20, 15, 40, 20);
        layout.anchors(child, .5f, .5f, .5f, .5f).align(child, Align.center); layout.validate(); bounds(child, 135, 95, 40, 20);
    }
    @Test void anchorPointInterpolatesEndpointOffsetsUsingPivot() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Actor child = raw(20, 10);
        layout.add(child).offsets(child, 10, 20, 30, 40); layout.setSize(200, 100); layout.validate(); bounds(child, 110, 75, 20, 10);
        layout.align(child, Align.bottomLeft); layout.validate(); bounds(child, 110, 70, 20, 10);
        layout.align(child, Align.topRight); layout.validate(); bounds(child, 110, 80, 20, 10);
    }
    @Test void anchorStretchHonorsMaxButCanShrinkBelowMinToZero() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Probe child = new Probe(80, 100, 120, 20, 40, 60);
        layout.add(child, 0, 0, 1, 1); layout.setSize(300, 200); layout.validate(); bounds(child, 90, 70, 120, 60);
        assertEquals(0, layout.getMinWidth(), .001f); assertEquals(0, layout.getMinHeight(), .001f);
        layout.align(child, Align.bottomLeft); layout.validate(); bounds(child, 0, 0, 120, 60);
        layout.setSize(30, 10); layout.validate(); bounds(child, 0, 0, 30, 10);
        layout.setSize(0, 0); layout.validate(); bounds(child, 0, 0, 0, 0);
    }
    @Test void anchorPointKeepsNaturalSizeAndExplicitlyAllowsAlignedOverflow() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Probe child = new Probe(20, 100, 0, 10, 40, 0);
        layout.add(child); layout.setSize(30, 10); layout.validate(); bounds(child, -35, -15, 100, 40);
        assertEquals(100, layout.getMinWidth(), .001f); assertEquals(40, layout.getMinHeight(), .001f);
        layout.align(child, Align.bottomLeft).anchors(child, 0, 0, 0, 0); layout.validate(); bounds(child, 0, 0, 100, 40);
    }
    @Test void anchorWrappedHeightUsesActualStretchWidthAndMaximumWidth() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Wrapped child = new Wrapped(400, 20, 0);
        layout.add(child, .25f, .5f, .75f, .5f); layout.setSize(400, 200); assertEquals(40, layout.getPrefHeight(), .001f); layout.validate(); bounds(child, 100, 80, 200, 40);
        layout.setWidth(200); assertEquals(80, layout.getPrefHeight(), .001f); layout.validate(); assertEquals(80, child.getHeight(), .001f);
        layout.clearChildren(); Wrapped capped = new Wrapped(400, 20, 100); layout.add(capped, 0, .5f, 1, .5f); layout.setWidth(400);
        assertEquals(80, layout.getPrefHeight(), .001f); layout.validate(); assertEquals(100, capped.getWidth(), .001f); assertEquals(80, capped.getHeight(), .001f);
    }
    @Test void anchorHeightChangesReuseMeasurementWhileStretchHeightChanges() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Probe child = probe(80, 20);
        layout.add(child, 0, 0, 1, 1); layout.setSize(200, 100); layout.validate(); long count = layout.getMeasurementCount(); int reads = child.reads;
        layout.setHeight(300); layout.validate(); assertEquals(300, child.getHeight(), .001f); assertEquals(count, layout.getMeasurementCount()); assertEquals(reads, child.reads);
        stable(layout); layout.setWidth(250); layout.validate(); assertTrue(layout.getMeasurementCount() > count);
    }
    @Test void anchorPaddingOffsetsAndFontGenerationFollowLiveMetrics() {
        UiContext ui = NoGlUiContext.create(); UiAnchorLayout layout = new UiAnchorLayout(ui).pad(10); Actor child = raw(40, 20);
        layout.add(child).offset(child, 5, 6); layout.setSize(200, 200); layout.validate(); bounds(child, 85, 96, 40, 20);
        ui.metrics().setSpacingScale(2); ui.metrics().setPaddingScale(1.5f); layout.validate(); bounds(child, 95, 108, 40, 20);
        layout.clearChildren(); UiLabel label = new UiLabel(ui, "Live text", 13); layout.add(label); float width = layout.getPrefWidth(), height = layout.getPrefHeight();
        ui.fonts().setScaleMultiplier(2); assertTrue(layout.getPrefWidth() > width); assertTrue(layout.getPrefHeight() > height);
    }
    @Test void anchorNativeReorderVisibilityRemovalAndReparentMaintainConfiguration() {
        UiContext ui = NoGlUiContext.create(); UiAnchorLayout first = new UiAnchorLayout(ui), second = new UiAnchorLayout(ui);
        Actor a = raw(40, 20), b = raw(80, 30); first.add(a, 0, 0, 1, 1).add(b).anchors(b, 1, 1, 1, 1).align(b, Align.topRight);
        first.setSize(200, 100); first.validate(); assertSame(b, first.hit(180, 90, true)); b.toBack(); first.validate(); assertSame(a, first.hit(180, 90, true));
        a.setVisible(false); first.validate(); assertSame(b, first.hit(180, 90, true)); b.setTouchable(Touchable.disabled); assertNull(first.hit(180, 90, true));
        second.add(b); second.setSize(300, 200); second.validate(); bounds(b, 110, 85, 80, 30); assertEquals(1, first.getChildren().size);
        a.remove(); assertEquals(0, first.getPrefHeight(), .001f); assertThrows(IllegalArgumentException.class, () -> first.align(a, Align.center));
        second.clearChildren(); assertEquals(0, second.getPrefWidth(), .001f);
    }
    @Test void anchorRawNaturalSizeSurvivesStretchAndExplicitResizeUpdatesIt() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Actor child = raw(60, 30);
        layout.add(child, 0, 0, 1, 1); layout.setSize(300, 200); layout.validate(); assertEquals(60, layout.getPrefWidth(), .001f);
        layout.anchors(child, .5f, .5f, .5f, .5f); layout.validate(); bounds(child, 120, 85, 60, 30);
        child.setSize(90, 40); layout.validate(); bounds(child, 105, 80, 90, 40); assertEquals(90, layout.getPrefWidth(), .001f);
    }
    @Test void anchorRejectsBadAnchorsOffsetsPivotsAndAllNativeCyclePaths() {
        UiAnchorLayout layout = new UiAnchorLayout(NoGlUiContext.create()); Actor child = raw(20, 10); layout.add(child);
        assertThrows(IllegalArgumentException.class, () -> layout.anchors(child, .8f, 0, .2f, 1));
        assertThrows(IllegalArgumentException.class, () -> layout.add(new Actor(), 0, -1, 1, 1)); assertEquals(1, layout.getChildren().size);
        assertThrows(IllegalArgumentException.class, () -> layout.offsets(child, Float.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> layout.align(child, Align.left | Align.right));
        assertThrows(IllegalArgumentException.class, () -> layout.pad(-1));
        Group ancestor = new Group(); ancestor.addActor(layout);
        assertThrows(IllegalArgumentException.class, () -> layout.addActor(ancestor));
        assertThrows(IllegalArgumentException.class, () -> layout.addActorAt(0, ancestor));
        assertThrows(IllegalArgumentException.class, () -> layout.addActorBefore(child, ancestor));
        assertThrows(IllegalArgumentException.class, () -> layout.addActorAfter(child, layout));
        assertThrows(IllegalArgumentException.class, () -> new UiAnchorLayout(null));
    }
    @Test void constrainedBoxReportsOuterConstraintsAndAlignsCappedChild() {
        UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), raw(100, 50)).minSize(160, 90).maxSize(220, 140).pad(10);
        assertEquals(160, box.getMinWidth(), .001f); assertEquals(90, box.getMinHeight(), .001f); assertEquals(160, box.getPrefWidth(), .001f);
        assertEquals(220, box.getMaxWidth(), .001f); assertEquals(140, box.getMaxHeight(), .001f);
        box.setSize(400, 300); box.validate(); bounds(box.getActor(), 100, 90, 200, 120);
        box.align(Align.topRight); box.validate(); bounds(box.getActor(), 190, 170, 200, 120);
        box.fill(false); box.validate(); bounds(box.getActor(), 290, 240, 100, 50);
    }
    @Test void constrainedBoxHonorsChildMinMaxAndOverflowsUndersizedParentByAlignment() {
        Probe child = new Probe(80, 100, 120, 30, 40, 60); UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), child).pad(10);
        assertEquals(100, box.getMinWidth(), .001f); assertEquals(50, box.getMinHeight(), .001f);
        box.setSize(40, 20); box.validate(); bounds(child, -20, -5, 80, 30);
        box.align(Align.bottomLeft); box.validate(); bounds(child, 10, 10, 80, 30);
        box.setSize(300, 200); box.align(Align.center); box.validate(); bounds(child, 90, 70, 120, 60);
    }
    @Test void constrainedExplicitMaximumTakesPrecedenceOverConflictingChildMinimum() {
        Probe child = new Probe(200, 240, 0, 80, 100, 0); UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), child).maxSize(100, 50).pad(10);
        assertEquals(100, box.getMinWidth(), .001f); assertEquals(50, box.getMinHeight(), .001f); assertEquals(100, box.getPrefWidth(), .001f);
        box.setSize(100, 50); box.validate(); bounds(child, 10, 10, 80, 30);
        box.width(60).height(40); box.validate(); bounds(child, 30, 15, 40, 20);
        box.width(0).height(0); assertEquals(0, box.getMaxWidth(), .001f); assertEquals(220, box.getMinWidth(), .001f);
    }
    @Test void constrainedWrappingUsesFinalWidthAfterMaximumAndPadding() {
        UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), new Wrapped(400, 20, 0)).maxWidth(120).pad(10);
        box.setWidth(500); assertEquals(100, box.getPrefHeight(), .001f); assertEquals(100, box.getActor().getWidth(), .001f);
        box.setHeight(box.getPrefHeight()); box.validate(); assertEquals(100, box.getActor().getWidth(), .001f); assertEquals(80, box.getActor().getHeight(), .001f);
        box.setWidth(70); assertEquals(180, box.getPrefHeight(), .001f); box.setHeight(box.getPrefHeight()); box.validate(); assertEquals(50, box.getActor().getWidth(), .001f);
        box.actor(new Wrapped(400, 20, 80)); box.setWidth(500); assertEquals(120, box.getPrefHeight(), .001f); box.setHeight(box.getPrefHeight()); box.validate(); assertEquals(80, box.getActor().getWidth(), .001f);
    }
    @Test void constrainedZeroWidthIsMeasuredAtTheFinalAssignedZeroRatherThanNaturalWidth() {
        UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), new Wrapped(40, 10, 0));
        assertEquals(10, box.getPrefHeight(), .001f); box.setSize(0, 500); assertEquals(400, box.getPrefHeight(), .001f); box.validate(); assertEquals(0, box.getActor().getWidth(), .001f);
        UiAnchorLayout anchor = new UiAnchorLayout(NoGlUiContext.create()); Wrapped child = new Wrapped(40, 10, 0); anchor.add(child, 0, .5f, 1, .5f);
        assertEquals(10, anchor.getPrefHeight(), .001f); anchor.setSize(0, 500); assertEquals(400, anchor.getPrefHeight(), .001f); anchor.validate(); assertEquals(0, child.getWidth(), .001f);
    }
    @Test void validatingUnsizedContainersUsesActualZeroWidthAndPointMaximumWinsInAConflict() {
        UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), new Wrapped(40, 10, 0));
        box.getPrefHeight(); box.validate(); assertEquals(0, box.getActor().getWidth(), .001f);
        UiAnchorLayout anchor = new UiAnchorLayout(NoGlUiContext.create()); Wrapped stretch = new Wrapped(40, 10, 0);
        anchor.add(stretch, 0, .5f, 1, .5f); anchor.getPrefHeight(); anchor.validate(); assertEquals(0, stretch.getWidth(), .001f); assertEquals(400, stretch.getHeight(), .001f);
        anchor.clearChildren(); Probe point = new Probe(100, 200, 80, 60, 100, 40); anchor.add(point); anchor.setSize(200, 100); anchor.validate(); bounds(point, 60, 30, 80, 40);
    }
    @Test void constrainedFillAxesAndHeightOnlyChangesPreserveWidthMeasurement() {
        Probe child = probe(100, 40); UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create(), child).pad(10).fill(false, true).align(Align.bottomLeft);
        box.setSize(300, 200); box.validate(); bounds(child, 10, 10, 100, 180); long count = box.getMeasurementCount(); int reads = child.reads;
        box.setHeight(400); box.validate(); bounds(child, 10, 10, 100, 380); assertEquals(count, box.getMeasurementCount()); assertEquals(reads, child.reads);
        stable(box); box.fill(true, false); box.validate(); bounds(child, 10, 10, 280, 40);
    }
    @Test void constrainedVisibilityNativeRemovalReparentAndRawSizingStayConsistent() {
        UiContext ui = NoGlUiContext.create(); Actor child = raw(80, 30); UiConstrainedBox box = new UiConstrainedBox(ui, child).pad(5).minSize(30, 20);
        box.setSize(300, 100); box.validate(); assertEquals(90, box.getPrefWidth(), .001f);
        child.setVisible(false); assertEquals(30, box.getPrefWidth(), .001f); assertEquals(20, box.getPrefHeight(), .001f);
        child.setVisible(true); child.setSize(100, 40); assertEquals(110, box.getPrefWidth(), .001f); box.validate();
        UiConstrainedBox other = new UiConstrainedBox(ui, child); assertNull(box.getActor()); assertSame(child, other.getActor());
        other.setSize(200, 100); other.validate(); assertEquals(290, other.getPrefWidth(), .001f);
        child.remove(); assertNull(other.getActor()); other.addActor(child); assertSame(child, other.getActor()); other.setActor(null); assertNull(child.getParent());
    }
    @Test void constrainedMetricsFontsAndSingleChildGuardsPreserveStructure() {
        UiContext ui = NoGlUiContext.create(); UiLabel label = new UiLabel(ui, "Text", 13); UiConstrainedBox box = new UiConstrainedBox(ui, label).pad(5);
        float before = box.getPrefWidth(); ui.metrics().setSpacingScale(2); ui.metrics().setPaddingScale(2); assertEquals(before + 30, box.getPrefWidth(), .001f);
        before = box.getPrefWidth(); ui.fonts().setScaleMultiplier(2); assertTrue(box.getPrefWidth() > before);
        assertThrows(IllegalStateException.class, () -> box.addActor(new Actor()));
        assertThrows(IllegalStateException.class, () -> box.addActorBefore(label, new Actor()));
        assertThrows(IllegalStateException.class, () -> box.addActorAfter(label, new Actor()));
        assertThrows(IndexOutOfBoundsException.class, () -> box.addActorAt(1, new Actor()));
        Group ancestor = new Group(); ancestor.addActor(box); assertThrows(IllegalArgumentException.class, () -> box.actor(ancestor)); assertSame(label, box.getActor());
        assertThrows(IllegalArgumentException.class, () -> box.actor(box)); assertThrows(IllegalArgumentException.class, () -> new UiConstrainedBox(null));
    }
    @Test void constrainedInvalidLimitsAndAlignmentFailAtomically() {
        UiConstrainedBox box = new UiConstrainedBox(NoGlUiContext.create()).minSize(20, 30).maxSize(80, 90);
        assertThrows(IllegalArgumentException.class, () -> box.minSize(100, 40)); assertEquals(20, box.getMinWidth(), .001f); assertEquals(30, box.getMinHeight(), .001f);
        assertThrows(IllegalArgumentException.class, () -> box.maxSize(10, 50)); assertEquals(80, box.getMaxWidth(), .001f); assertEquals(90, box.getMaxHeight(), .001f);
        assertThrows(IllegalArgumentException.class, () -> box.width(Float.NaN)); assertThrows(IllegalArgumentException.class, () -> box.minHeight(-1));
        assertThrows(IllegalArgumentException.class, () -> box.align(Align.top | Align.bottom)); assertThrows(IllegalArgumentException.class, () -> box.pad(Float.POSITIVE_INFINITY));
    }
    private static void stable(UiRetainedLayout layout) {
        layout.validate(); long measured = layout.getMeasurementCount(), placed = layout.getLayoutCount();
        for (int frame = 0; frame < 120; frame++) { layout.act(1f / 60); layout.getPrefWidth(); layout.getPrefHeight(); layout.validate(); }
        assertEquals(measured, layout.getMeasurementCount()); assertEquals(placed, layout.getLayoutCount());
    }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static Probe probe(float width, float height) { return new Probe(0, width, 0, 0, height, 0); }
    private static void bounds(Actor actor, float x, float y, float width, float height) {
        assertEquals(x, actor.getX(), .001f); assertEquals(y, actor.getY(), .001f); assertEquals(width, actor.getWidth(), .001f); assertEquals(height, actor.getHeight(), .001f);
    }
    private static class Probe extends Widget {
        final float minW, prefW, maxW, minH, prefH, maxH; int reads;
        Probe(float minW, float prefW, float maxW, float minH, float prefH, float maxH) { this.minW = minW; this.prefW = prefW; this.maxW = maxW; this.minH = minH; this.prefH = prefH; this.maxH = maxH; }
        @Override public float getMinWidth() { reads++; return minW; }
        @Override public float getPrefWidth() { reads++; return prefW; }
        @Override public float getMaxWidth() { reads++; return maxW; }
        @Override public float getMinHeight() { reads++; return minH; }
        @Override public float getPrefHeight() { reads++; return prefH; }
        @Override public float getMaxHeight() { reads++; return maxH; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height, float maxWidth) { super(0, width, maxWidth, 0, height, 0); }
        @Override public float getPrefHeight() { reads++; return Math.max(1, (float)Math.ceil(prefW / Math.max(1, getWidth()))) * prefH; }
    }
}
