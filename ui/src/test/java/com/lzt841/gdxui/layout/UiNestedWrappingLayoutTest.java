package com.lzt841.gdxui.layout;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.widget.UiLabel;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiNestedWrappingLayoutTest {
    private Files previousFiles;

    @BeforeEach void files() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException("No file access expected"); });
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void verticalFlexMeasuresNestedWrappedHeightOnFirstQueryAndAfterResizing() {
        UiContext ui = NoGlUiContext.create(); Nested content = new Nested(ui);
        UiFlexLayout flex = new UiFlexLayout(ui).vertical().gap(0).add(content.outer);
        flex.setWidth(140);
        float narrow = flex.getPrefHeight();
        assertEquals(140, content.label.getWidth(), .001f);
        assertEquals(content.height(), narrow, .001f);
        assertTrue(narrow > 13 * 1.45f);
        assertEquals(0, flex.getLayoutCount(), "preferred-size measurement must not place the flex itself");
        flex.setHeight(narrow); flex.validate();
        assertEquals(narrow, content.outer.getHeight(), .001f);
        assertEquals(narrow, flex.getPrefHeight(), .001f); stable(flex, content);

        flex.setWidth(400);
        float wide = flex.getPrefHeight();
        assertEquals(400, content.label.getWidth(), .001f);
        assertEquals(content.height(), wide, .001f); assertTrue(wide < narrow);
        flex.setHeight(wide); flex.validate(); stable(flex, content);

        flex.setWidth(100);
        float narrower = flex.getPrefHeight();
        assertEquals(100, content.label.getWidth(), .001f);
        assertEquals(content.height(), narrower, .001f); assertTrue(narrower >= narrow);
        flex.setHeight(narrower); flex.validate(); stable(flex, content);
    }

    @Test void horizontalFlexMeasuresNestedWrappedHeightAfterMainAxisAllocation() {
        UiContext ui = NoGlUiContext.create(); Nested content = new Nested(ui);
        // A raw Actor can shrink to zero, so retain a fixed-width widget beside
        // the wrapping content to exercise allocation after minimum sizes.
        Table fixed = new Table(); fixed.add().width(40).height(10);
        UiFlexLayout flex = new UiFlexLayout(ui).horizontal().gap(0).add(fixed).add(content.outer, 1);
        flex.setWidth(180);
        float narrow = flex.getPrefHeight();
        assertEquals(40, fixed.getWidth(), .001f);
        assertEquals(140, content.label.getWidth(), .001f);
        assertEquals(content.height(), narrow, .001f);
        assertTrue(narrow > 13 * 1.45f);
        assertEquals(0, flex.getLayoutCount());
        flex.setHeight(narrow); flex.validate();
        assertEquals(narrow, content.outer.getHeight(), .001f); stable(flex, content);

        flex.setWidth(440);
        float wide = flex.getPrefHeight();
        assertEquals(400, content.label.getWidth(), .001f);
        assertEquals(content.height(), wide, .001f); assertTrue(wide < narrow);
        flex.setHeight(wide); flex.validate(); stable(flex, content);

        flex.setWidth(140);
        float narrower = flex.getPrefHeight();
        assertEquals(100, content.label.getWidth(), .001f);
        assertEquals(content.height(), narrower, .001f); assertTrue(narrower >= narrow);
        flex.setHeight(narrower); flex.validate(); stable(flex, content);
    }

    @Test void responsiveGridMeasuresNestedWrappedRowsOnFirstQueryAndColumnChanges() {
        UiContext ui = NoGlUiContext.create(); Nested first = new Nested(ui), second = new Nested(ui), third = new Nested(ui);
        UiResponsiveGrid grid = new UiResponsiveGrid(ui).minColumnWidth(140).maxColumns(2).gap(10)
            .add(first.outer).add(second.outer).add(third.outer);
        grid.setWidth(290);
        float twoRows = grid.getPrefHeight();
        assertEquals(2, grid.getColumnCount()); assertEquals(2, grid.getRowCount());
        for (Nested content : new Nested[]{first, second, third}) assertEquals(140, content.label.getWidth(), .001f);
        assertEquals(first.height() * 2 + 10, twoRows, .001f);
        // Reading preferred height assigns width but leaves row placement for layout().
        assertEquals(0, second.outer.getX(), .001f); assertEquals(0, third.outer.getY(), .001f);
        grid.setHeight(twoRows); grid.validate();
        assertEquals(twoRows, grid.getPrefHeight(), .001f);
        assertEquals(150, second.outer.getX(), .001f);
        assertEquals(0, third.outer.getY(), .001f); stable(grid, first, second, third);

        grid.setWidth(400);
        float wide = grid.getPrefHeight();
        assertEquals(195, first.label.getWidth(), .001f);
        assertEquals(first.height() * 2 + 10, wide, .001f); assertTrue(wide < twoRows);
        grid.setHeight(wide); grid.validate(); stable(grid, first, second, third);

        grid.setWidth(140);
        float threeRows = grid.getPrefHeight();
        assertEquals(1, grid.getColumnCount()); assertEquals(3, grid.getRowCount());
        assertEquals(140, first.label.getWidth(), .001f);
        assertEquals(first.height() * 3 + 20, threeRows, .001f); assertTrue(threeRows > twoRows);
        grid.setHeight(threeRows); grid.validate(); stable(grid, first, second, third);
    }

    @Test void verticalFlexRespectsNaturalWidthWhenCrossAxisDoesNotStretch() {
        UiContext ui = NoGlUiContext.create(); Nested content = new Nested(ui);
        UiFlexLayout flex = new UiFlexLayout(ui).vertical().gap(0).align(UiFlexLayout.Align.CENTER).add(content.outer);
        flex.setWidth(400);
        float height = flex.getPrefHeight();
        assertEquals(280, content.label.getWidth(), .001f);
        assertEquals(content.height(), height, .001f);
        flex.setHeight(height); flex.validate(); assertEquals(60, content.outer.getX(), .001f); stable(flex, content);
    }

    private static void stable(UiFlexLayout flex, Nested content) {
        flex.validate(); long measures = flex.getMeasurementCount(), placements = flex.getLayoutCount();
        int outer = content.outer.layouts, inner = content.inner.layouts;
        for (int i = 0; i < 120; i++) { flex.act(1f / 60); flex.getPrefWidth(); flex.getPrefHeight(); flex.validate(); }
        assertEquals(measures, flex.getMeasurementCount()); assertEquals(placements, flex.getLayoutCount());
        assertEquals(outer, content.outer.layouts); assertEquals(inner, content.inner.layouts);
    }

    private static void stable(UiResponsiveGrid grid, Nested... contents) {
        grid.validate(); int[] placements = new int[contents.length * 2];
        for (int i = 0; i < contents.length; i++) { placements[i * 2] = contents[i].outer.layouts; placements[i * 2 + 1] = contents[i].inner.layouts; }
        for (int i = 0; i < 120; i++) { grid.act(1f / 60); grid.getPrefHeight(); grid.getColumnCount(); grid.validate(); }
        for (int i = 0; i < contents.length; i++) {
            assertEquals(placements[i * 2], contents[i].outer.layouts);
            assertEquals(placements[i * 2 + 1], contents[i].inner.layouts);
        }
    }

    private static final class Nested {
        final UiLabel label;
        final CountingTable inner = new CountingTable(), outer = new CountingTable();
        Nested(UiContext ui) {
            label = new UiLabel(ui, "A wrapping toolbar description with enough words to fill several lines.", 13).wrap(true);
            inner.add(label).growX().minWidth(0);
            outer.add(inner).growX().minWidth(0);
        }
        float height() { return (float)Math.ceil(label.getPrefHeight()); }
    }
    private static final class CountingTable extends Table {
        int layouts;
        @Override public void layout() { layouts++; super.layout(); }
    }
}
