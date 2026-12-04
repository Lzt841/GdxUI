package com.lzt841.gdxui.layout;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiResponsiveLayoutsTest {
    @Test void responsiveGridMeasuresWrappedRowsAndReflowsWithoutOverflow() {
        UiResponsiveGrid grid = new UiResponsiveGrid(NoGlUiContext.create()).minColumnWidth(140).gap(10).maxColumns(3);
        for (int i = 0; i < 4; i++) grid.add(new WrappedItem(280, 20));
        grid.setWidth(450); grid.setHeight(grid.getPrefHeight()); grid.validate();
        assertEquals(3, grid.getColumnCount()); assertEquals(2, grid.getRowCount()); assertEquals(90, grid.getPrefHeight(), .01f);
        grid.setWidth(220); grid.setHeight(grid.getPrefHeight()); grid.validate();
        assertEquals(1, grid.getColumnCount()); assertEquals(190, grid.getPrefHeight(), .01f);
        for (Actor item : grid.getChildren()) { assertEquals(220, item.getWidth(), .01f); assertTrue(item.getX() >= 0 && item.getRight() <= 220); }
        assertEquals(grid.getHeight(), grid.getChildren().first().getTop(), .01f);
    }
    @Test void hidingAnItemCollapsesItsSlotAndSpacingUsesSharedMetrics() {
        UiContext ui = NoGlUiContext.create(); UiResponsiveGrid grid = new UiResponsiveGrid(ui).minColumnWidth(100).maxColumns(2).gap(10).pad(5);
        grid.add(new WrappedItem(80, 20)).add(new WrappedItem(80, 30)).add(new WrappedItem(80, 40));
        grid.setWidth(240); assertEquals(90, grid.getPrefHeight(), .01f);
        grid.getChildren().get(2).setVisible(false); assertEquals(40, grid.getPrefHeight(), .01f);
        ui.metrics().setSpacingScale(2); assertEquals(50, grid.getPrefHeight(), .01f);
    }
    @Test void wrapAlignsRowsAndOversizeActorRecoversAfterWidthGrows() {
        UiWrapLayout wrap = new UiWrapLayout(NoGlUiContext.create()).gap(10).align(UiWrapLayout.Align.SPACE_BETWEEN);
        Actor wide = new Actor(); wide.setSize(250, 30); Actor small = new Actor(); small.setSize(80, 20);
        wrap.add(wide).add(small); wrap.setSize(200, 80); wrap.validate();
        assertEquals(2, wrap.getRowCount()); assertEquals(200, wide.getWidth(), .01f);
        wrap.setSize(400, 40); wrap.validate();
        assertEquals(1, wrap.getRowCount()); assertEquals(250, wide.getWidth(), .01f); assertEquals(400, small.getRight(), .01f);
        assertEquals(wide.getY() + wide.getHeight() * .5f, small.getY() + small.getHeight() * .5f, .01f);
    }
    @Test void wrapRecalculatesItsHeightFromChangedNaturalWidths() {
        UiWrapLayout wrap = new UiWrapLayout(NoGlUiContext.create()).gap(8).pad(4);
        WrappedItem one = new WrappedItem(100, 44), two = new WrappedItem(100, 44);
        wrap.add(one).add(two); wrap.setWidth(230); assertEquals(52, wrap.getPrefHeight(), .01f);
        two.width = 140; assertEquals(104, wrap.getPrefHeight(), .01f); assertEquals(2, wrap.getRowCount());
        wrap.align(UiWrapLayout.Align.END); wrap.setHeight(wrap.getPrefHeight()); wrap.validate();
        assertEquals(226, two.getRight(), .01f);
    }
    private static final class WrappedItem extends Widget {
        float width, lineHeight;
        WrappedItem(float width, float lineHeight) { this.width = width; this.lineHeight = lineHeight; }
        @Override public float getPrefWidth() { return width; }
        @Override public float getPrefHeight() { return Math.max(1, (float)Math.ceil(width / Math.max(1, getWidth()))) * lineHeight; }
    }
}
