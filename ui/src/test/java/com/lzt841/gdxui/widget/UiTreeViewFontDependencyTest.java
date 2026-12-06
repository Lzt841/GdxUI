package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFontProvider;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiStage;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class UiTreeViewFontDependencyTest {
    @Test void unrelatedGlyphDeliveryDoesNotRescanAnExpandedTree() throws Exception {
        UiFonts fonts = new UiFonts(new GrowingWidthProvider()); GL20 previous = Gdx.gl; Gdx.gl = mockGl();
        try {
            TrackingGroup root = new TrackingGroup(); UiContext ui = context(fonts, root);
            UiTreeView tree = new UiTreeView(ui); root.addActor(tree);
            tree.update(() -> {
                for (int i = 0; i < 1000; i++) tree.add(new UiTreeView.Node("An ordinary file name " + i));
            });
            float width = tree.getPrefWidth(); long builds = tree.preferredWidthBuildCount();
            root.invalidations = 0;
            fonts.requestGlyph('中'); assertEquals(1, ui.updateFonts());
            for (int frame = 0; frame < 120; frame++) assertEquals(width, tree.getPrefWidth());
            assertEquals(builds, tree.preferredWidthBuildCount());
            assertEquals(0, root.invalidations);
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void aNodeGlyphInvalidatesItsTreeBranchAndRefreshesPreferredWidth() throws Exception {
        UiFonts fonts = new UiFonts(new GrowingWidthProvider()); GL20 previous = Gdx.gl; Gdx.gl = mockGl();
        try {
            TrackingGroup root = new TrackingGroup(), branch = new TrackingGroup(), unrelated = new TrackingGroup();
            root.addActor(branch); root.addActor(unrelated);
            UiContext ui = context(fonts, root); UiTreeView tree = new UiTreeView(ui); branch.addActor(tree);
            tree.add(new UiTreeView.Node("中中中中中中中中中中"));
            float fallbackWidth = tree.getPrefWidth(); long builds = tree.preferredWidthBuildCount();
            root.invalidations = branch.invalidations = unrelated.invalidations = 0;
            assertEquals(1, ui.updateFonts());
            assertEquals(1, root.invalidations); assertEquals(1, branch.invalidations); assertEquals(0, unrelated.invalidations);
            assertTrue(tree.getPrefWidth() > fallbackWidth);
            assertEquals(builds + 1, tree.preferredWidthBuildCount());
            fonts.requestGlyph('文'); assertEquals(1, ui.updateFonts());
            tree.getPrefWidth(); assertEquals(builds + 1, tree.preferredWidthBuildCount());
        } finally { Gdx.gl = previous; fonts.dispose(); }
    }

    @Test void scaleAndStructureChangesRefreshWidthOnceOnDemand() {
        UiContext ui = NoGlUiContext.create(); UiTreeView tree = new UiTreeView(ui);
        tree.add(new UiTreeView.Node("A long node caption establishing a natural sidebar width"));
        float initial = tree.getPrefWidth(); long builds = tree.preferredWidthBuildCount();
        ui.fonts().setScaleMultiplier(1.5f);
        assertTrue(tree.getPrefWidth() > initial); assertEquals(builds + 1, tree.preferredWidthBuildCount());
        tree.add(new UiTreeView.Node("A considerably longer node caption makes this the widest tree item in this example"));
        assertEquals(builds + 1, tree.preferredWidthBuildCount(), "Changing structure should defer text measuring until needed");
        tree.getPrefWidth(); assertEquals(builds + 2, tree.preferredWidthBuildCount());
        for (int frame = 0; frame < 120; frame++) tree.getPrefWidth();
        assertEquals(builds + 2, tree.preferredWidthBuildCount());
    }

    private static UiContext context(UiFonts fonts, Group root) throws Exception {
        UiContext ui = NoGlUiContext.create(); set(UiContext.class, ui, "fonts", fonts);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        RootOnlyStage stage = (RootOnlyStage)unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), RootOnlyStage.class);
        stage.testRoot = root; set(UiContext.class, ui, "stage", stage); return ui;
    }
    private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private static GL20 mockGl() {
        return (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[] {GL20.class}, (proxy, method, args) -> null);
    }
    private static final class RootOnlyStage extends UiStage {
        Group testRoot;
        private RootOnlyStage() { super(null); }
        @Override public Group getRoot() { return testRoot; }
    }
    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
    private static final class GrowingWidthProvider implements UiFontProvider {
        @Override public BitmapFont create(Face face, int rasterSize) {
            BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
            data.lineHeight = rasterSize; data.capHeight = 24; data.spaceXadvance = 16; data.descent = -6;
            if (face == Face.CJK) glyph(data, '?', 32);
            else for (int c = 32; c < 127; c++) glyph(data, c, 16);
            return new BitmapFont(data, Array.with(new TextureRegion()), false) { @Override protected void load(BitmapFontData ignored) { } };
        }
        @Override public boolean supports(Face face, int point) { return face == Face.CJK ? point >= 0x4E00 && point < 0xA000 : point >= 32 && point < 127; }
        @Override public boolean generateGlyph(BitmapFont font, int point) { glyph(font.getData(), point, 48); return true; }
        @Override public void flush(BitmapFont font) { }
        @Override public void dispose(BitmapFont font) { font.dispose(); }
        private static void glyph(BitmapFont.BitmapFontData data, int point, int width) {
            BitmapFont.Glyph glyph = new BitmapFont.Glyph(); glyph.id = point; glyph.xadvance = glyph.width = width;
            glyph.height = 24; data.setGlyph(point, glyph);
        }
    }
}
