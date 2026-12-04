package com.lzt841.gdxui.chart;

import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChartAnimationTest {
    @Test void drawSynchronizationDoesNotInterpolateSamplesTwiceAtTheSameTimestamp() {
        ChartSeries first = new ChartSeries("A", 30, 50), second = new ChartSeries("B", 80, 60);
        Array<ChartSeries> data = Array.with(first, second);
        ChartAnimation animation = new ChartAnimation();
        assertTrue(animation.advance(data, ChartType.BAR, .1f, .4f, true));
        float current = animation.series().first().value(0);
        for (int frame = 0; frame < 100; frame++) {
            assertFalse(animation.advance(data, ChartType.BAR, 0, .4f, true));
            assertEquals(current, animation.series().first().value(0));
        }
        first.setValues(40, 70);
        assertTrue(animation.advance(data, ChartType.BAR, 0, .4f, true), "A same-frame edit is still discovered");
        assertEquals(current, animation.series().first().value(0));
        data.removeValue(second, true);
        assertTrue(animation.advance(data, ChartType.BAR, 0, .4f, true));
        finish(animation, data, ChartType.BAR);
        assertEquals(1, animation.series().size);
    }

    @Test void fixedModelAxesProduceVisibleBarAreaAndScatterGeometryProgress() {
        for (ChartType type : new ChartType[] {ChartType.BAR, ChartType.STACKED_BAR, ChartType.AREA}) {
            ChartSeries source = new ChartSeries("A", 100);
            Array<ChartSeries> data = Array.with(source);
            // ChartView keeps its target axis on application data, independently
            // of the animated frame. Deriving it from frame data would keep
            // each bar/area at full height throughout its entry animation.
            ChartMath.Range targetAxis = ChartMath.dimensionRange(data, 0, true, 4);
            ChartAnimation motion = new ChartAnimation();
            motion.advance(data, type, 0, .4f, true);
            assertEquals(0, targetAxis.normalize(motion.series().first().value(0)), .0001f, type.name());
            motion.advance(data, type, .1f, .4f, true);
            float middleY = targetAxis.normalize(motion.series().first().value(0)) * 200;
            assertTrue(middleY > 0 && middleY < 200, type.name());
            finish(motion, data, type);
            assertEquals(200, targetAxis.normalize(motion.series().first().value(0)) * 200, .0001f, type.name());
        }
        ChartSeries source = new ChartSeries("scatter", new float[][] {{10, 20}, {20, 80}});
        Array<ChartSeries> data = Array.with(source);
        ChartMath.Range targetAxis = ChartMath.dimensionRange(data, 1, false, 4);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.SCATTER, 0, .4f, true);
        ChartSeries display = motion.series().first();
        assertEquals(0, targetAxis.normalize(display.value(1, 1)) * motion.opacity(display) * 200, .0001f);
        motion.advance(data, ChartType.SCATTER, .1f, .4f, true);
        float middleY = targetAxis.normalize(display.value(1, 1)) * motion.opacity(display) * 200;
        assertTrue(middleY > 0 && middleY < 200);
        finish(motion, data, ChartType.SCATTER);
        assertEquals(200, targetAxis.normalize(display.value(1, 1)) * motion.opacity(display) * 200, .0001f);
    }

    @Test void settledFramesReuseTheSameSnapshotAndDoNotReportWork() {
        ChartSeries source = new ChartSeries("A", 30, 50);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.LINE, 0, .4f, false);
        ChartSeries display = motion.series().first();
        long revision = display.revision();
        assertFalse(motion.advance(data, ChartType.LINE, .016f, .4f, true));
        assertSame(display, motion.series().first());
        assertEquals(revision, display.revision());
        assertFalse(motion.isActive());
    }

    @Test void entryAnimatesActualGeometryWithoutChangingApplicationValues() {
        ChartSeries source = new ChartSeries("Revenue", 100, -80);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.BAR, 0, .4f, true);
        ChartSeries display = motion.series().first();
        assertEquals(0, display.value(0));
        assertEquals(0, motion.opacity(display));
        motion.advance(data, ChartType.BAR, .1f, .4f, true);
        assertTrue(display.value(0) > 0 && display.value(0) < 100);
        assertTrue(display.value(1) < 0 && display.value(1) > -80);
        assertEquals(100, source.value(0));
        assertEquals(-80, source.value(1));
        finish(motion, data, ChartType.BAR);
        assertFalse(motion.isActive());
        assertEquals(100, display.value(0));
        assertEquals(1, motion.opacity(display));
    }

    @Test void updatesRetargetFromTheDisplayedFrameInsteadOfRestartingAtZero() {
        ChartSeries source = new ChartSeries("A", 100);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.LINE, 0, .4f, false);
        source.setValues(200);
        motion.advance(data, ChartType.LINE, .1f, .4f, true);
        ChartSeries display = motion.series().first();
        float interrupted = display.value(0);
        assertTrue(interrupted > 100 && interrupted < 200);
        source.setValues(50);
        motion.advance(data, ChartType.LINE, 0, .4f, true);
        assertEquals(interrupted, display.value(0), .0001f);
        motion.advance(data, ChartType.LINE, .1f, .4f, true);
        assertTrue(display.value(0) < interrupted && display.value(0) > 50);
        finish(motion, data, ChartType.LINE);
        assertEquals(50, display.value(0));
    }

    @Test void legendVisibilityAndRemovalHaveCompleteLifecycles() {
        ChartSeries source = new ChartSeries("A", 40);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.BAR, 0, .4f, false);
        ChartSeries display = motion.series().first();
        source.visible(false);
        motion.advance(data, ChartType.BAR, .1f, .4f, true);
        assertTrue(display.isVisible());
        assertTrue(motion.opacity(display) > 0 && motion.opacity(display) < 1);
        assertTrue(display.value(0) > 0 && display.value(0) < 40);
        finish(motion, data, ChartType.BAR);
        assertFalse(display.isVisible());
        source.visible(true);
        finish(motion, data, ChartType.BAR);
        assertTrue(display.isVisible());
        data.clear();
        motion.advance(data, ChartType.BAR, .1f, .4f, true);
        assertEquals(1, motion.series().size);
        finish(motion, data, ChartType.BAR);
        assertEquals(0, motion.series().size);
        assertFalse(motion.isActive());
    }

    @Test void reducedMotionOrZeroDurationPublishesTargetsImmediately() {
        for (boolean enabled : new boolean[] {false, true}) {
            ChartSeries source = new ChartSeries("A", 14, 23);
            Array<ChartSeries> data = Array.with(source);
            ChartAnimation motion = new ChartAnimation();
            motion.advance(data, ChartType.LINE, 0, enabled ? 0 : .4f, enabled);
            assertEquals(14, motion.series().first().value(0));
            assertFalse(motion.isActive());
            source.visible(false);
            motion.advance(data, ChartType.LINE, 0, enabled ? 0 : .4f, enabled);
            assertFalse(motion.series().first().isVisible());
        }
    }

    @Test void heatmapCoordinatesAndGaugeLimitsAreNeverInterpolated() {
        ChartSeries heat = new ChartSeries("cells", new float[][] {{7, 4, 80}});
        Array<ChartSeries> data = Array.with(heat);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.HEATMAP, .1f, .4f, true);
        ChartSeries display = motion.series().first();
        assertEquals(7, display.value(0, 0));
        assertEquals(4, display.value(0, 1));
        assertTrue(display.value(0, 2) > 0 && display.value(0, 2) < 80);
        heat.setRows(new float[][] {{8, 5, 40}});
        motion.advance(data, ChartType.HEATMAP, 0, .4f, true);
        assertEquals(8, display.value(0, 0));
        assertEquals(5, display.value(0, 1));

        ChartSeries gauge = new ChartSeries("gauge", new float[][] {{70, 20, 120}});
        motion.advance(Array.with(gauge), ChartType.GAUGE, .1f, .4f, true);
        display = motion.series().first();
        assertEquals(20, display.value(0, 1));
        assertEquals(120, display.value(0, 2));
        assertTrue(display.value(0) > 20 && display.value(0) < 70);
    }

    @Test void financialTuplesRetainOrderingDuringEntry() {
        ChartSeries candle = new ChartSeries("OHLC", new float[][] {{30, 40, 20, 50}});
        ChartAnimation motion = new ChartAnimation();
        motion.advance(Array.with(candle), ChartType.CANDLESTICK, .1f, .4f, true);
        ChartSeries display = motion.series().first();
        assertTrue(display.value(0, 2) <= display.value(0, 0));
        assertTrue(display.value(0, 0) <= display.value(0, 1));
        assertTrue(display.value(0, 1) <= display.value(0, 3));
        ChartSeries box = new ChartSeries("box", new float[][] {{10, 20, 30, 40, 50}});
        motion.advance(Array.with(box), ChartType.BOXPLOT, .1f, .4f, true);
        display = motion.series().first();
        for (int i = 1; i < 5; i++) assertTrue(display.value(0, i) >= display.value(0, i - 1));
    }

    @Test void topologyChangesSettleToTheExactRowsAndKeepInvalidGaps() {
        ChartSeries source = new ChartSeries("A", 10, Float.NaN, 30);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.LINE, .1f, .4f, true);
        assertTrue(Float.isNaN(motion.series().first().value(1)));
        finish(motion, data, ChartType.LINE);
        source.setRows(new float[][] {{25, 50}});
        motion.advance(data, ChartType.LINE, .1f, .4f, true);
        finish(motion, data, ChartType.LINE);
        assertEquals(1, motion.series().first().size());
        assertEquals(2, motion.series().first().dimensions(0));
        assertEquals(25, motion.series().first().value(0, 0));
        assertEquals(50, motion.series().first().value(0, 1));
    }

    @Test void eachGeometryHasEntryAndUpdateTransitions() {
        for (ChartType type : ChartType.values()) {
            ChartSeries source = new ChartSeries("A", new float[][] {{10, 20, 5, 30, 40}});
            Array<ChartSeries> data = Array.with(source);
            ChartAnimation motion = new ChartAnimation();
            motion.advance(data, type, .1f, .4f, true);
            assertTrue(motion.isActive(), type.name());
            assertTrue(motion.opacity(motion.series().first()) > 0, type.name());
            finish(motion, data, type);
            source.setValue(0, 0, 12);
            motion.advance(data, type, 0, .4f, true);
            assertTrue(motion.isActive(), type.name());
            finish(motion, data, type);
            assertEquals(12, motion.series().first().value(0), type.name());
        }
    }

    @Test void extremeFiniteEndpointsDoNotOverflowAndReplayRebuildsEntry() {
        assertEquals(0, ChartAnimation.interpolate(-Float.MAX_VALUE, Float.MAX_VALUE, .5f));
        ChartSeries source = new ChartSeries("A", 30);
        Array<ChartSeries> data = Array.with(source);
        ChartAnimation motion = new ChartAnimation();
        motion.advance(data, ChartType.BAR, 0, .4f, false);
        motion.replay();
        motion.advance(data, ChartType.BAR, 0, .4f, true);
        assertEquals(0, motion.series().first().value(0));
        assertTrue(motion.isActive());
    }

    private static void finish(ChartAnimation motion, Array<ChartSeries> data, ChartType type) {
        for (int i = 0; i < 5; i++) motion.advance(data, type, .2f, .4f, true);
    }
}
