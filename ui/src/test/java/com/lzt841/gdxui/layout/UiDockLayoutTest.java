package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDockLayoutTest {
    private Files previousFiles;
    @BeforeEach void files() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void orderDocksEveryEdgeAgainstTheRectangleLeftByPreviousActors() {
        Actor top = raw(120, 20), left = raw(40, 30), bottom = raw(80, 25), right = raw(30, 40), fill = raw(50, 30);
        UiDockLayout dock = dock().gap(5).pad(10).add(top, UiDockLayout.Edge.TOP).add(left, UiDockLayout.Edge.LEFT).add(bottom, UiDockLayout.Edge.BOTTOM).add(right, UiDockLayout.Edge.RIGHT).add(fill);
        dock.setSize(300, 200); dock.validate();
        bounds(top, 10, 170, 280, 20); bounds(left, 10, 10, 40, 155); bounds(bottom, 55, 10, 235, 25); bounds(right, 260, 40, 30, 125); bounds(fill, 55, 40, 200, 125);
    }
    @Test void repeatedEdgesRemainOrderedAndLastEdgeDoesNotReserveATrailingGap() {
        Actor first = raw(20, 10), second = raw(30, 15), last = raw(40, 20);
        UiDockLayout dock = dock().gap(5).add(first, UiDockLayout.Edge.LEFT).add(second, UiDockLayout.Edge.LEFT).add(last, UiDockLayout.Edge.LEFT);
        assertEquals(100, dock.getPrefWidth(), .001f); dock.setSize(100, 50); dock.validate(); bounds(first, 0, 0, 20, 50); bounds(second, 25, 0, 30, 50); bounds(last, 60, 0, 40, 50);
    }
    @Test void fillOverlaysCurrentRectangleAndDoesNotConsumeLaterDockingArea() {
        Actor background = raw(100, 50), top = raw(50, 20), body = raw(50, 50), overlay = raw(30, 30);
        UiDockLayout dock = dock().gap(5).add(background).add(top, UiDockLayout.Edge.TOP).add(body).add(overlay);
        dock.setSize(200, 100); dock.validate(); bounds(background, 0, 0, 200, 100); bounds(top, 0, 80, 200, 20); bounds(body, 0, 0, 200, 75); bounds(overlay, 0, 0, 200, 75);
        assertSame(overlay, dock.hit(20, 20, true)); assertEquals(UiDockLayout.Edge.FILL, dock.getEdge(background));
    }
    @Test void naturalAndMinimumRequirementsRespectTheSequentialDockTopology() {
        Probe top = new Probe(80, 150, 0, 10, 20, 0), left = new Probe(30, 40, 0, 20, 50, 0), body = new Probe(70, 100, 0, 30, 60, 0);
        UiDockLayout dock = dock().gap(5).pad(10).add(top, UiDockLayout.Edge.TOP).add(left, UiDockLayout.Edge.LEFT).add(body);
        assertEquals(170, dock.getPrefWidth(), .001f); assertEquals(125, dock.getMinWidth(), .001f); assertEquals(105, dock.getPrefHeight(), .001f); assertEquals(65, dock.getMinHeight(), .001f);
    }
    @Test void widthAllocationShrinksEarlierEdgesWhileReservingLaterMinimums() {
        Probe a = new Probe(20, 100, 0, 0, 20, 0), b = new Probe(30, 60, 0, 0, 20, 0), body = new Probe(80, 150, 0, 0, 20, 0);
        UiDockLayout dock = dock().gap(5).add(a, UiDockLayout.Edge.LEFT).add(b, UiDockLayout.Edge.RIGHT).add(body); dock.setSize(180, 60); dock.validate();
        assertEquals(60, a.getWidth(), .001f); assertEquals(30, b.getWidth(), .001f); assertEquals(80, body.getWidth(), .001f); assertEquals(180, b.getRight(), .001f);
    }
    @Test void heightAllocationShrinksEarlierEdgesAndRetainsLaterMinimums() {
        Probe top = new Probe(0, 40, 0, 20, 100, 0), bottom = new Probe(0, 40, 0, 30, 60, 0), body = new Probe(0, 40, 0, 80, 150, 0);
        UiDockLayout dock = dock().gap(5).add(top, UiDockLayout.Edge.TOP).add(bottom, UiDockLayout.Edge.BOTTOM).add(body); dock.setSize(200, 180); dock.validate();
        assertEquals(60, top.getHeight(), .001f); assertEquals(30, bottom.getHeight(), .001f); assertEquals(80, body.getHeight(), .001f); assertEquals(35, body.getY(), .001f);
    }
    @Test void undersizedAllocationPreservesMinimumsAndPermitsDocumentedOverflow() {
        Probe left = new Probe(80, 100, 0, 30, 50, 0), body = new Probe(100, 150, 0, 40, 60, 0);
        UiDockLayout dock = dock().gap(5).add(left, UiDockLayout.Edge.LEFT).add(body); dock.setSize(100, 20); dock.validate();
        assertEquals(185, dock.getMinWidth(), .001f); assertEquals(80, left.getWidth(), .001f); assertEquals(100, body.getWidth(), .001f); assertTrue(body.getRight() > dock.getWidth()); assertEquals(40, body.getHeight(), .001f);
    }
    @Test void childMaximumsAndAlignmentAreAppliedInsideTheDockedCell() {
        Probe top = new Probe(0, 120, 80, 0, 20, 0), left = new Probe(0, 40, 0, 0, 100, 30), body = new Probe(0, 100, 70, 0, 100, 50);
        UiDockLayout dock = dock().gap(0).add(top, UiDockLayout.Edge.TOP).align(top, Align.topRight).add(left, UiDockLayout.Edge.LEFT).align(left, Align.bottomLeft).add(body).align(body, Align.topRight);
        dock.setSize(200, 120); dock.validate(); bounds(top, 120, 100, 80, 20); bounds(left, 0, 0, 40, 30); bounds(body, 130, 50, 70, 50);
    }
    @Test void fillFalseKeepsNaturalCrossSizesAndFillNaturalBothAxes() {
        Actor top = raw(60, 20), left = raw(30, 40), body = raw(70, 50);
        UiDockLayout dock = dock().gap(0).add(top, UiDockLayout.Edge.TOP).fill(top, false).align(top, Align.left).add(left, UiDockLayout.Edge.LEFT).fill(left, false).align(left, Align.top).add(body).fill(body, false).align(body, Align.bottomRight);
        dock.setSize(200, 120); dock.validate(); bounds(top, 0, 100, 60, 20); bounds(left, 0, 60, 30, 40); bounds(body, 130, 0, 70, 50); assertFalse(dock.isFill(body)); assertEquals(Align.bottomRight, dock.getAlignment(body));
    }
    @Test void widthIsAssignedBeforeReadingWrappedHeightsAtEachStageOfDocking() {
        Wrapped top = new Wrapped(400, 20), body = new Wrapped(400, 20); Actor left = raw(60, 10);
        UiDockLayout dock = dock().gap(0).add(left, UiDockLayout.Edge.LEFT).add(top, UiDockLayout.Edge.TOP).add(body);
        dock.setWidth(160); assertEquals(160, dock.getPrefHeight(), .001f); dock.setHeight(160); dock.validate(); assertEquals(100, top.getWidth(), .001f); assertEquals(80, top.getHeight(), .001f); assertEquals(100, body.getWidth(), .001f);
        dock.setWidth(260); assertEquals(80, dock.getPrefHeight(), .001f); dock.setHeight(80); dock.validate(); assertEquals(40, top.getHeight(), .001f);
    }
    @Test void nestedTableUsesActualWrappedLabelWidthOnFirstPreferredHeightAndResize() {
        UiContext ui = NoGlUiContext.create();
        UiLabel label = new UiLabel(ui, "A wrapping toolbar description with enough words to fill several lines.", 13).wrap(true);
        Table inner = new Table(); inner.add(label).growX().minWidth(0);
        Table toolbar = new Table(); toolbar.add(inner).growX().minWidth(0);
        UiDockLayout dock = new UiDockLayout(ui).gap(0).add(raw(40, 10), UiDockLayout.Edge.LEFT).add(toolbar, UiDockLayout.Edge.TOP);
        dock.setWidth(180);
        float narrow = dock.getPrefHeight();
        assertEquals(140, label.getWidth(), .001f); assertEquals(Math.ceil(label.getPrefHeight()), narrow, .001f);
        assertTrue(narrow > 13 * 1.45f);
        dock.setHeight(narrow); dock.validate(); stable(dock);
        dock.setWidth(440);
        float wide = dock.getPrefHeight();
        assertEquals(400, label.getWidth(), .001f); assertEquals(Math.ceil(label.getPrefHeight()), wide, .001f); assertTrue(wide < narrow);
        dock.setWidth(140);
        float narrower = dock.getPrefHeight();
        assertEquals(100, label.getWidth(), .001f); assertEquals(Math.ceil(label.getPrefHeight()), narrower, .001f); assertTrue(narrower >= narrow);
        dock.setHeight(narrower); dock.validate(); stable(dock);
    }
    @Test void heightOnlyResizeReusesWidthAndWrappedMeasurementsWhileRepositioning() {
        Probe top = new Probe(0, 100, 0, 0, 20, 0); Wrapped body = new Wrapped(400, 20);
        UiDockLayout dock = dock().gap(5).add(top, UiDockLayout.Edge.TOP).add(body); dock.setSize(200, 100); dock.validate(); long count = dock.getMeasurementCount(); int reads = top.reads + body.reads;
        dock.setHeight(200); dock.validate(); assertEquals(175, body.getHeight(), .001f); assertEquals(count, dock.getMeasurementCount()); assertEquals(reads, top.reads + body.reads); stable(dock);
    }
    @Test void hiddenActorsDoNotConsumeEdgesGapsOrNaturalRequirements() {
        Actor top = raw(100, 20), left = raw(40, 30), body = raw(60, 50);
        UiDockLayout dock = dock().gap(5).add(top, UiDockLayout.Edge.TOP).add(left, UiDockLayout.Edge.LEFT).add(body); top.setVisible(false); left.setVisible(false);
        assertEquals(60, dock.getPrefWidth(), .001f); assertEquals(50, dock.getPrefHeight(), .001f); dock.setSize(200, 100); dock.validate(); bounds(body, 0, 0, 200, 100);
        left.setVisible(true); dock.validate(); bounds(body, 45, 0, 155, 100); assertEquals(UiDockLayout.Edge.LEFT, dock.getEdge(left)); stable(dock);
    }
    @Test void nativeAdditionDefaultsToFillAndEdgeChangesDoNotReparentTheActor() {
        UiDockLayout dock = dock(); Actor a = raw(50, 20), b = raw(70, 30), c = raw(20, 10); dock.addActor(a); dock.addActorAt(0, b); dock.addActorAfter(b, c);
        assertEquals(UiDockLayout.Edge.FILL, dock.getEdge(a)); assertEquals(UiDockLayout.Edge.FILL, dock.getEdge(b)); assertEquals(UiDockLayout.Edge.FILL, dock.getEdge(c));
        dock.dock(b, UiDockLayout.Edge.TOP); dock.setSize(200, 100); dock.validate(); bounds(b, 0, 70, 200, 30); bounds(c, 0, 0, 200, 62); bounds(a, 0, 0, 200, 62); assertSame(dock, b.getParent());
    }
    @Test void nativeReorderPreservesEdgeFillAndAlignmentConfiguration() {
        Actor top = raw(50, 20), left = raw(40, 30), body = raw(70, 50);
        UiDockLayout dock = dock().gap(0).add(top, UiDockLayout.Edge.TOP).fill(top, false).align(top, Align.right).add(left, UiDockLayout.Edge.LEFT).add(body); dock.setSize(200, 100); dock.validate();
        left.toBack(); dock.validate(); bounds(left, 0, 0, 40, 100); bounds(top, 150, 80, 50, 20); bounds(body, 40, 0, 160, 80);
        assertEquals(UiDockLayout.Edge.TOP, dock.getEdge(top)); assertFalse(dock.isFill(top)); assertEquals(Align.right, dock.getAlignment(top)); stable(dock);
    }
    @Test void reparentRemovalAndBothClearApisPruneOldConfigurations() {
        Actor child = raw(50, 20); UiDockLayout dock = dock().add(child, UiDockLayout.Edge.LEFT).fill(child, false); Group elsewhere = new Group(); elsewhere.addActor(child);
        assertEquals(0, dock.getPrefWidth(), .001f); assertThrows(IllegalArgumentException.class, () -> dock.getEdge(child)); dock.addActor(child); assertEquals(UiDockLayout.Edge.FILL, dock.getEdge(child)); assertTrue(dock.isFill(child));
        dock.clearChildren(false); assertNull(child.getParent()); dock.add(child, UiDockLayout.Edge.TOP); dock.clearChildren(); assertEquals(0, dock.getPrefWidth(), .001f); assertEquals(0, dock.getChildren().size);
    }
    @Test void rawActorNaturalDimensionsSurviveAssignmentsAndAuthoredUpdates() {
        Actor child = raw(60, 30); UiDockLayout dock = dock().gap(0).add(child); dock.setSize(300, 100); dock.validate(); assertEquals(60, dock.getPrefWidth(), .001f); assertEquals(30, dock.getPrefHeight(), .001f);
        child.setSize(80, 40); assertEquals(80, dock.getPrefWidth(), .001f); assertEquals(40, dock.getPrefHeight(), .001f); dock.validate(); stable(dock);
    }
    @Test void emptyAndExplicitZeroWidthMeasureAtTheirActualAllocation() {
        UiDockLayout dock = dock().pad(1, 2, 3, 4); assertEquals(6, dock.getPrefWidth(), .001f); assertEquals(4, dock.getPrefHeight(), .001f); dock.setSize(0, 0); dock.validate(); stable(dock);
        Wrapped child = new Wrapped(40, 10); dock.pad(0).add(child); assertEquals(400, dock.getPrefHeight(), .001f); dock.validate(); assertEquals(0, child.getWidth(), .001f); assertEquals(0, child.getHeight(), .001f);
    }
    @Test void spacingPaddingFontGenerationAndChildInvalidationsRefreshMeasurements() {
        UiContext ui = NoGlUiContext.create(); Probe child = new Probe(0, 40, 0, 0, 20, 0); UiDockLayout dock = new UiDockLayout(ui).gap(10).pad(5).add(child, UiDockLayout.Edge.LEFT).add(raw(60, 30));
        assertEquals(120, dock.getPrefWidth(), .001f); ui.metrics().setSpacingScale(2); assertEquals(140, dock.getPrefWidth(), .001f); ui.metrics().setPaddingScale(2); assertEquals(160, dock.getPrefWidth(), .001f);
        dock.setSize(300, 100); dock.validate(); long before = dock.getMeasurementCount(); ui.fonts().setScaleMultiplier(1.6f); dock.validate(); assertTrue(dock.getMeasurementCount() > before);
        before = dock.getMeasurementCount(); child.invalidateHierarchy(); dock.validate(); assertTrue(dock.getMeasurementCount() > before); stable(dock);
    }
    @Test void actualLabelFontScaleChangesAffectNaturalTopHeight() {
        UiContext ui = NoGlUiContext.create(); UiLabel label = new UiLabel(ui, "A title", 13); UiDockLayout dock = new UiDockLayout(ui).gap(0).add(label, UiDockLayout.Edge.TOP).add(raw(80, 20));
        dock.setWidth(300); float before = dock.getPrefHeight(); ui.fonts().setScaleMultiplier(1.6f); assertTrue(dock.getPrefHeight() > before); dock.setHeight(dock.getPrefHeight()); dock.validate(); stable(dock);
    }
    @Test void invalidInputsAndCyclesLeaveExistingTreeAndConfigurationUntouched() {
        Actor child = raw(50, 20); UiDockLayout dock = dock().add(child, UiDockLayout.Edge.LEFT); assertThrows(IllegalArgumentException.class, () -> dock.add(new Actor(), null)); assertEquals(1, dock.getChildren().size);
        assertThrows(IllegalArgumentException.class, () -> dock.dock(child, null)); assertEquals(UiDockLayout.Edge.LEFT, dock.getEdge(child)); assertThrows(IllegalArgumentException.class, () -> dock.gap(1, -1)); assertThrows(IllegalArgumentException.class, () -> dock.pad(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> dock.align(child, Align.top | Align.bottom)); assertThrows(IllegalArgumentException.class, () -> dock.fill(new Actor(), false));
        assertThrows(IllegalArgumentException.class, () -> dock.add(dock)); assertThrows(IllegalArgumentException.class, () -> dock.addActor(null)); Group parent = new Group(); parent.addActor(dock); assertThrows(IllegalArgumentException.class, () -> dock.add(parent)); assertSame(dock, child.getParent());
    }

    private static UiDockLayout dock() { return new UiDockLayout(NoGlUiContext.create()); }
    private static Actor raw(float width, float height) { Actor actor = new Actor(); actor.setSize(width, height); return actor; }
    private static void bounds(Actor actor, float x, float y, float width, float height) { assertEquals(x, actor.getX(), .002f); assertEquals(y, actor.getY(), .002f); assertEquals(width, actor.getWidth(), .002f); assertEquals(height, actor.getHeight(), .002f); }
    private static void stable(UiDockLayout dock) {
        dock.validate(); long measures = dock.getMeasurementCount(), layouts = dock.getLayoutCount();
        for (int i = 0; i < 120; i++) { dock.act(1f / 60); dock.getPrefWidth(); dock.getPrefHeight(); dock.validate(); }
        assertEquals(measures, dock.getMeasurementCount()); assertEquals(layouts, dock.getLayoutCount());
    }
    private static class Probe extends Widget {
        final float minW, prefW, maxW, minH, prefH, maxH; int reads;
        Probe(float minW, float prefW, float maxW, float minH, float prefH, float maxH) { this.minW = minW; this.prefW = prefW; this.maxW = maxW; this.minH = minH; this.prefH = prefH; this.maxH = maxH; }
        @Override public float getMinWidth() { reads++; return minW; } @Override public float getPrefWidth() { reads++; return prefW; } @Override public float getMaxWidth() { reads++; return maxW; }
        @Override public float getMinHeight() { reads++; return minH; } @Override public float getPrefHeight() { reads++; return prefH; } @Override public float getMaxHeight() { reads++; return maxH; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height) { super(0, width, 0, 0, height, 0); }
        @Override public float getPrefHeight() { reads++; return Math.max(1, (float)Math.ceil(prefW / Math.max(1, getWidth()))) * prefH; }
    }
}
