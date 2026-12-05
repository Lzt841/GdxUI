package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiLabel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiApplicationLayoutsTest {
    @Test void flexSharesSurplusByWeightAndRedistributesCappedSpace() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).gap(10).pad(5);
        Probe fixed = probe(20, 50, 0, 10, 20, 0), one = probe(20, 50, 90, 10, 20, 0), three = probe(20, 50, 0, 10, 20, 0);
        flex.add(fixed).add(one, 1).add(three, 3); flex.setSize(330, 50); flex.validate();
        assertEquals(50, fixed.getWidth(), .001f); assertEquals(87.5f, one.getWidth(), .001f); assertEquals(162.5f, three.getWidth(), .001f);
        assertEquals(325, three.getRight(), .001f);
        flex.setWidth(430); flex.validate();
        assertEquals(90, one.getWidth(), .001f); assertEquals(260, three.getWidth(), .001f);
        assertEquals(425, three.getRight(), .001f);
    }

    @Test void flexShrinksTowardMinimumAndNeverProducesNegativeSizes() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).gap(10);
        Probe first = probe(40, 100, 0, 10, 20, 0), second = probe(20, 100, 0, 10, 20, 0);
        flex.add(first).add(second); flex.setSize(130, 40); flex.validate();
        assertEquals(65.71429f, first.getWidth(), .001f); assertEquals(54.28571f, second.getWidth(), .001f);
        assertEquals(70, flex.getMinWidth(), .001f);
        flex.setWidth(20); flex.validate();
        assertEquals(40, first.getWidth(), .001f); assertEquals(20, second.getWidth(), .001f);
        assertTrue(second.getX() >= first.getRight());
    }

    @Test void verticalFlexRunsTopToBottomAndAlignsItsCrossAxis() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).vertical().gap(10).pad(5, 15, 10, 20).align(UiFlexLayout.Align.CENTER);
        Probe first = probe(10, 40, 0, 10, 20, 0), second = probe(10, 60, 0, 10, 20, 0);
        flex.add(first, 1).add(second, 1); flex.setSize(200, 125); flex.validate();
        assertEquals(50, first.getHeight(), .001f); assertEquals(50, second.getHeight(), .001f);
        assertEquals(120, first.getTop(), .001f); assertEquals(10, second.getY(), .001f);
        assertEquals(102.5f, first.getX() + first.getWidth() / 2, .001f);
        assertEquals(102.5f, second.getX() + second.getWidth() / 2, .001f);
        flex.align(UiFlexLayout.Align.END); flex.validate(); assertEquals(185, first.getRight(), .001f);
    }

    @Test void horizontalFlexMeasuresWrappedHeightAtTheAssignedWidth() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).gap(0);
        Wrapped wrapped = new Wrapped(240, 20); flex.add(wrapped, 1); flex.setWidth(120);
        assertEquals(40, flex.getPrefHeight(), .001f);
        flex.setHeight(flex.getPrefHeight()); flex.validate(); assertEquals(40, wrapped.getHeight(), .001f);
        flex.setWidth(300); assertEquals(20, flex.getPrefHeight(), .001f);
    }

    @Test void flexObservesVisibilityNativeChildrenAndChangedFontMetrics() {
        UiContext ui = NoGlUiContext.create(); UiFlexLayout flex = new UiFlexLayout(ui).gap(10);
        UiLabel label = new UiLabel(ui, "Visible title", 13); Probe other = probe(10, 80, 0, 5, 10, 0);
        flex.add(label).add(other); float withBoth = flex.getPrefWidth(), originalHeight = flex.getPrefHeight();
        other.setVisible(false); assertEquals(withBoth - 90, flex.getPrefWidth(), .001f);
        ui.fonts().setScaleMultiplier(2); assertTrue(flex.getPrefHeight() > originalHeight);
        flex.addActor(probe(0, 20, 0, 0, 10, 0)); assertEquals(3, flex.getChildren().size);
        label.remove(); assertEquals(20, flex.getPrefWidth(), .001f);
        flex.clearChildren(); assertEquals(0, flex.getPrefWidth(), .001f); assertEquals(0, flex.getPrefHeight(), .001f);
    }

    @Test void flexRetainsMeasurementsAndRawActorNaturalSizeAcrossStableFrames() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).gap(0);
        Probe probe = probe(10, 100, 0, 10, 20, 0); flex.add(probe, 1); flex.setSize(300, 60); flex.validate();
        int reads = probe.reads, layouts = probe.layouts;
        long measurementCount = flex.getMeasurementCount(), layoutCount = flex.getLayoutCount();
        for (int i = 0; i < 120; i++) { flex.act(1f / 60); flex.getPrefWidth(); flex.getPrefHeight(); flex.validate(); }
        assertEquals(reads, probe.reads); assertEquals(layouts, probe.layouts);
        assertEquals(measurementCount, flex.getMeasurementCount()); assertEquals(layoutCount, flex.getLayoutCount());
        Actor raw = new Actor(); raw.setSize(70, 25); flex.clearChildren(); flex.add(raw, 1); flex.validate();
        assertEquals(300, raw.getWidth(), .001f); assertEquals(70, flex.getPrefWidth(), .001f);
        flex.setWidth(200); flex.validate(); assertEquals(70, flex.getPrefWidth(), .001f);
        raw.setSize(90, 30); assertEquals(90, flex.getPrefWidth(), .001f);
    }

    @Test void flexRejectsInvalidConfigurationAndHandlesLargeFiniteWeights() {
        UiFlexLayout flex = new UiFlexLayout(NoGlUiContext.create()).gap(0);
        assertThrows(IllegalArgumentException.class, () -> flex.direction(null));
        assertThrows(IllegalArgumentException.class, () -> flex.align(null));
        assertThrows(IllegalArgumentException.class, () -> flex.gap(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> flex.pad(-1));
        assertThrows(IllegalArgumentException.class, () -> flex.add(new Actor(), -1));
        assertThrows(IllegalArgumentException.class, () -> flex.grow(new Actor(), 1));
        Actor a = new Actor(), b = new Actor(); flex.add(a, Float.MAX_VALUE).add(b, Float.MAX_VALUE); flex.setSize(100, 20); flex.validate();
        assertEquals(50, a.getWidth(), .001f); assertEquals(50, b.getWidth(), .001f);
    }

    @Test void stackFillsItsBaseAndAlignsNaturalOverlaysInsideInsets() {
        UiStackLayout stack = new UiStackLayout(NoGlUiContext.create());
        Probe base = probe(0, 50, 0, 0, 30, 0), badge = probe(0, 40, 0, 0, 20, 0);
        stack.add(base).add(badge, Align.topRight).insets(badge, 10, 15, 5, 20); stack.setSize(200, 100); stack.validate();
        assertEquals(200, base.getWidth(), .001f); assertEquals(100, base.getHeight(), .001f);
        assertEquals(145, badge.getX(), .001f); assertEquals(70, badge.getY(), .001f);
        assertEquals(75, stack.getPrefWidth(), .001f); assertEquals(35, stack.getPrefHeight(), .001f);
        stack.fill(badge, true); stack.validate(); assertEquals(165, badge.getWidth(), .001f); assertEquals(85, badge.getHeight(), .001f);
    }

    @Test void stackHitTestingRoutesToOverlayOrExposedBaseAndRespectsTouchable() {
        UiStackLayout stack = new UiStackLayout(NoGlUiContext.create());
        Actor base = new Actor(), overlay = new Actor(); overlay.setSize(40, 20);
        stack.add(base).add(overlay, Align.topRight).insets(overlay, 10); stack.setSize(200, 100); stack.validate();
        assertSame(overlay, stack.hit(175, 80, true)); assertSame(base, stack.hit(25, 25, true));
        overlay.setTouchable(Touchable.disabled); assertSame(base, stack.hit(175, 80, true));
        overlay.setTouchable(Touchable.enabled); overlay.setVisible(false); assertSame(base, stack.hit(175, 80, true));
        base.setTouchable(Touchable.disabled); assertNull(stack.hit(25, 25, true));
    }

    @Test void stackHonorsNativeZOrderAndRetainsLayerSettingsWhenReordered() {
        UiStackLayout stack = new UiStackLayout(NoGlUiContext.create());
        Actor base = new Actor(), overlay = new Actor(); overlay.setSize(40, 20);
        stack.add(base).add(overlay, Align.bottomRight).insets(overlay, 5); stack.setSize(200, 100); stack.validate();
        overlay.toBack(); stack.validate(); assertSame(base, stack.hit(175, 15, true));
        base.toBack(); stack.validate(); assertSame(overlay, stack.hit(175, 15, true));
        assertEquals(155, overlay.getX(), .001f); assertEquals(5, overlay.getY(), .001f);
    }

    @Test void stackCollapsesHiddenLayersAndScalesInsetsWithSharedMetrics() {
        UiContext ui = NoGlUiContext.create(); UiStackLayout stack = new UiStackLayout(ui);
        Actor base = new Actor(), overlay = new Actor(); base.setSize(100, 50); overlay.setSize(180, 70);
        stack.add(base).add(overlay, Align.center).insets(overlay, 5); assertEquals(190, stack.getPrefWidth(), .001f);
        overlay.setVisible(false); assertEquals(100, stack.getPrefWidth(), .001f);
        overlay.setVisible(true); ui.metrics().setSpacingScale(2); assertEquals(200, stack.getPrefWidth(), .001f);
        overlay.remove(); assertEquals(1, stack.getLayerCount()); assertEquals(100, stack.getPrefWidth(), .001f);
        stack.clearChildren(); assertEquals(0, stack.getPrefHeight(), .001f);
    }

    @Test void stackUsesWrappedHeightsAndDoesNotRemeasureStableChildren() {
        UiStackLayout stack = new UiStackLayout(NoGlUiContext.create()); Wrapped wrapped = new Wrapped(240, 20);
        stack.add(wrapped); stack.setWidth(120); assertEquals(40, stack.getPrefHeight(), .001f);
        stack.setHeight(80); stack.validate(); int reads = wrapped.reads, layouts = wrapped.layouts;
        long measurementCount = stack.getMeasurementCount(), layoutCount = stack.getLayoutCount();
        for (int i = 0; i < 120; i++) { stack.act(1f / 60); stack.getPrefHeight(); stack.getPrefWidth(); stack.validate(); }
        assertEquals(reads, wrapped.reads); assertEquals(layouts, wrapped.layouts);
        assertEquals(measurementCount, stack.getMeasurementCount()); assertEquals(layoutCount, stack.getLayoutCount());
        stack.setWidth(300); assertEquals(20, stack.getPrefHeight(), .001f);
    }

    @Test void stackRejectsConflictingAlignmentInvalidInsetsAndDetachedActors() {
        UiStackLayout stack = new UiStackLayout(NoGlUiContext.create()); Actor actor = new Actor();
        assertThrows(IllegalArgumentException.class, () -> stack.add(actor, Align.left | Align.right));
        assertEquals(0, stack.getLayerCount()); stack.add(actor);
        assertThrows(IllegalArgumentException.class, () -> stack.insets(actor, Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> stack.fill(new Actor(), false));
        assertThrows(IllegalArgumentException.class, () -> stack.alignment(actor, Align.top | Align.bottom));
    }

    @Test void aspectContainsAndCentersChildAtWideAndTallContainerSizes() {
        Actor child = new Actor(); child.setSize(160, 90);
        UiAspectRatio aspect = new UiAspectRatio(NoGlUiContext.create(), child, 16f / 9);
        aspect.setSize(400, 400); aspect.validate();
        assertEquals(400, child.getWidth(), .001f); assertEquals(225, child.getHeight(), .001f);
        assertEquals(87.5f, child.getY(), .001f); assertEquals(0, child.getX(), .001f);
        aspect.setSize(500, 100); aspect.validate();
        assertEquals(177.77778f, child.getWidth(), .001f); assertEquals(100, child.getHeight(), .001f);
        assertEquals((500 - child.getWidth()) / 2, child.getX(), .001f);
        assertEquals(160, aspect.getPrefWidth(), .001f);
    }

    @Test void aspectPreferredHeightFollowsAssignedWidthAndMinimumEnvelope() {
        Probe child = probe(80, 160, 0, 60, 90, 0);
        UiAspectRatio aspect = new UiAspectRatio(NoGlUiContext.create(), child, 2).pad(5);
        assertEquals(190, aspect.getPrefWidth(), .001f); assertEquals(100, aspect.getPrefHeight(), .001f);
        assertEquals(130, aspect.getMinWidth(), .001f); assertEquals(70, aspect.getMinHeight(), .001f);
        aspect.setWidth(410); assertEquals(210, aspect.getPrefHeight(), .001f);
        aspect.setWidth(20); assertEquals(70, aspect.getPrefHeight(), .001f);
    }

    @Test void aspectRespectsMaxSizesPaddingAndStrictContainmentEvenBelowChildMinimum() {
        UiContext ui = NoGlUiContext.create(); Probe child = probe(80, 100, 120, 40, 50, 60);
        UiAspectRatio aspect = new UiAspectRatio(ui, child, 2).pad(10, 20, 30, 40);
        aspect.setSize(400, 300); aspect.validate();
        assertEquals(120, child.getWidth(), .001f); assertEquals(60, child.getHeight(), .001f);
        assertEquals(150, child.getX(), .001f); assertEquals(130, child.getY(), .001f);
        aspect.pad(0); aspect.setSize(10, 10); aspect.validate();
        assertEquals(10, child.getWidth(), .001f); assertEquals(5, child.getHeight(), .001f); assertEquals(2.5f, child.getY(), .001f);
        ui.metrics().setSpacingScale(2); aspect.pad(2); aspect.setSize(100, 100); aspect.validate();
        assertEquals(92, child.getWidth(), .001f); assertEquals(46, child.getHeight(), .001f);
    }

    @Test void aspectReplacementRemovalAndHiddenChildKeepNativeStructureConsistent() {
        Actor first = new Actor(); first.setSize(100, 50);
        UiAspectRatio aspect = new UiAspectRatio(NoGlUiContext.create(), first, 2);
        Actor second = new Actor(); second.setSize(200, 100); aspect.setActor(second);
        assertNull(first.getParent()); assertSame(second, aspect.getActor()); assertEquals(1, aspect.getChildren().size);
        second.setVisible(false); assertEquals(0, aspect.getPrefWidth(), .001f);
        second.setVisible(true); assertEquals(200, aspect.getPrefWidth(), .001f);
        second.remove(); assertNull(aspect.getActor()); aspect.addActor(first); assertSame(first, aspect.getActor());
        aspect.setActor(null); assertEquals(0, aspect.getChildren().size);
    }

    @Test void aspectRetainsMeasurementsAndRespondsToRatioAndFontChanges() {
        UiContext ui = NoGlUiContext.create(); Probe child = probe(0, 100, 0, 0, 50, 0);
        UiAspectRatio aspect = new UiAspectRatio(ui, child, 2); aspect.setSize(300, 200); aspect.validate();
        int reads = child.reads, layouts = child.layouts;
        long measurementCount = aspect.getMeasurementCount(), layoutCount = aspect.getLayoutCount();
        for (int i = 0; i < 120; i++) { aspect.act(1f / 60); aspect.getPrefWidth(); aspect.getPrefHeight(); aspect.validate(); }
        assertEquals(reads, child.reads); assertEquals(layouts, child.layouts);
        assertEquals(measurementCount, aspect.getMeasurementCount()); assertEquals(layoutCount, aspect.getLayoutCount());
        aspect.ratio(1); aspect.validate(); assertEquals(child.getWidth(), child.getHeight(), .001f);
        UiLabel label = new UiLabel(ui, "Title", 13); aspect.setActor(label); float initial = aspect.getPrefWidth();
        ui.fonts().setScaleMultiplier(2); assertTrue(aspect.getPrefWidth() > initial);
    }

    @Test void aspectRejectsInvalidGeometryCyclesAndAdditionalNativeChildren() {
        UiAspectRatio aspect = new UiAspectRatio(NoGlUiContext.create(), 2); Actor first = new Actor(); aspect.addActor(first);
        assertThrows(IllegalStateException.class, () -> aspect.addActor(new Actor()));
        assertThrows(IllegalStateException.class, () -> aspect.addActorBefore(first, new Actor()));
        assertThrows(IllegalStateException.class, () -> aspect.addActorAfter(first, new Actor()));
        assertThrows(IndexOutOfBoundsException.class, () -> aspect.addActorAt(1, new Actor()));
        assertThrows(IllegalArgumentException.class, () -> aspect.setActor(aspect));
        assertThrows(IllegalArgumentException.class, () -> aspect.ratio(0));
        assertThrows(IllegalArgumentException.class, () -> aspect.ratio(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> aspect.pad(-1));
        assertSame(first, aspect.getActor());
    }

    @Test void newLayoutsRequireAContextAndAspectHandlesVeryLargeValidRatios() {
        assertThrows(IllegalArgumentException.class, () -> new UiFlexLayout(null));
        assertThrows(IllegalArgumentException.class, () -> new UiStackLayout(null));
        assertThrows(IllegalArgumentException.class, () -> new UiAspectRatio(null, 1));
        Actor child = new Actor(); child.setSize(100, 100);
        UiAspectRatio aspect = new UiAspectRatio(NoGlUiContext.create(), child, Float.MAX_VALUE);
        assertTrue(Float.isFinite(aspect.getPrefWidth())); assertTrue(Float.isFinite(aspect.getPrefHeight()));
        aspect.setSize(100, 100); aspect.validate(); assertEquals(100, child.getWidth(), .001f); assertTrue(child.getHeight() >= 0);
    }

    private static Probe probe(float minWidth, float prefWidth, float maxWidth, float minHeight, float prefHeight, float maxHeight) {
        return new Probe(minWidth, prefWidth, maxWidth, minHeight, prefHeight, maxHeight);
    }
    private static class Probe extends Widget {
        final float minimumWidth, preferredWidth, maximumWidth, minimumHeight, preferredHeight, maximumHeight;
        int reads, layouts;
        Probe(float minWidth, float prefWidth, float maxWidth, float minHeight, float prefHeight, float maxHeight) {
            minimumWidth = minWidth; preferredWidth = prefWidth; maximumWidth = maxWidth;
            minimumHeight = minHeight; preferredHeight = prefHeight; maximumHeight = maxHeight;
        }
        @Override public float getMinWidth() { reads++; return minimumWidth; }
        @Override public float getPrefWidth() { reads++; return preferredWidth; }
        @Override public float getMaxWidth() { reads++; return maximumWidth; }
        @Override public float getMinHeight() { reads++; return minimumHeight; }
        @Override public float getPrefHeight() { reads++; return preferredHeight; }
        @Override public float getMaxHeight() { reads++; return maximumHeight; }
        @Override public void layout() { layouts++; }
    }
    private static final class Wrapped extends Probe {
        Wrapped(float width, float height) { super(0, width, 0, 0, height, 0); }
        @Override public float getPrefHeight() {
            reads++; return Math.max(1, (float)Math.ceil(preferredWidth / Math.max(1, getWidth()))) * preferredHeight;
        }
    }
}
