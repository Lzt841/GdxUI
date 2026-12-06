package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiCardCollapseTest {
    private Files previousFiles;
    @BeforeEach void initializeTableIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(),
            new Class<?>[]{Files.class}, (proxy, method, args) -> {
                throw new UnsupportedOperationException("Layout must not access the filesystem");
            });
    }
    @AfterEach void restoreTableIdentity() { Gdx.files = previousFiles; }

    @Test void cardPreservesIndependentSlotsAndReleasesReplacedActors() {
        UiContext ui = NoGlUiContext.create(); Actor body = box(120, 50), footer = box(100, 30), extra = box(80, 32);
        UiCard card = new UiCard(ui, "Title").description("Description").body(body).footer(footer).extra(extra);
        assertSame(body, card.getBody()); assertSame(footer, card.getFooter()); assertSame(extra, card.getExtra());
        Actor next = box(120, 80); card.body(next); assertNull(body.getParent()); assertSame(next, card.getBody());
        assertSame(card, card.body(next)); assertSame(card, card.extra(extra));
        card.footer(null); assertNull(footer.getParent()); assertNull(card.getFooter());
        assertThrows(IllegalArgumentException.class, () -> card.extra(next));
        assertThrows(IllegalArgumentException.class, () -> card.body(card));
        next.remove(); card.title("Changed heading"); assertNull(card.getBody()); assertNull(next.getParent());
    }

    @Test void narrowCardStacksExtraBelowCopyAndKeepsEverySlotContained() {
        UiContext ui = NoGlUiContext.create(); UiButton extra = new UiButton(ui, "Settings");
        UiCard card = new UiCard(ui, "A long project title that must wrap").description("Helpful description of the current project")
            .body(new UiLabel(ui, "Body copy wraps inside its card.").wrap(true)).footer(new UiButton(ui, "Continue")).extra(extra).pad(12);
        card.setWidth(240); card.setHeight(card.getPrefHeight()); card.validate();
        assertTrue(extra.getTop() <= card.getTitleLabel().getParent().getY() + .01f);
        assertTrue(card.getBody().getY() >= card.getFooter().getTop());
        assertTrue(card.getBody().getRight() <= card.getWidth() + .01f);
        assertTrue(card.getFooter().getRight() <= card.getWidth() + .01f);
        assertTrue(card.getBody().getY() >= 0);
        float narrow = card.getPrefHeight(); card.setWidth(600); card.setHeight(card.getPrefHeight()); card.validate();
        assertTrue(card.getPrefHeight() < narrow);
    }

    @Test void emptyHeaderAndAbsentSlotsDoNotReserveExtraHeight() {
        UiCard card = new UiCard(NoGlUiContext.create()).pad(10).body(box(100, 40)); card.setWidth(200);
        assertEquals(60, card.getPrefHeight(), .001f);
        card.title("Heading"); assertTrue(card.getPrefHeight() > 60);
        card.title(""); assertEquals(60, card.getPrefHeight(), .001f);
        card.body(null); assertEquals(20, card.getPrefHeight(), .001f);
    }

    @Test void stableCardSettersAndFramesDoNotInvalidateAncestors() {
        UiContext ui = NoGlUiContext.create(); UiCard card = new UiCard(ui, "Title").description("Description").body(box(100, 40));
        TrackingGroup root = new TrackingGroup(); root.addActor(card); card.setWidth(320); card.setHeight(card.getPrefHeight());
        for (int i = 0; i < 5; i++) { card.act(0); card.getPrefHeight(); card.validate(); }
        root.invalidations = 0;
        for (int i = 0; i < 120; i++) { card.title("Title").description("Description"); card.act(1f / 60); card.getPrefHeight(); card.validate(); }
        assertEquals(0, root.invalidations);
    }

    @Test void collapseSingleAndMultipleModesMaintainKeyedExpandedState() {
        UiCollapse collapse = panes(); assertEquals(Collections.singletonList("a"), collapse.getExpandedKeys());
        collapse.setExpanded("b", true); assertFalse(collapse.getPane("a").isExpanded()); assertTrue(collapse.isExpanded("b"));
        collapse.multiple(true).setExpanded("a", true); assertEquals(Arrays.asList("a", "b"), collapse.getExpandedKeys());
        collapse.multiple(false); assertEquals(Collections.singletonList("a"), collapse.getExpandedKeys());
        assertFalse(collapse.getPane("b").isExpanded());
    }

    @Test void directAccordionMutationUsesCancellableGroupStateAndOneCallback() {
        UiCollapse collapse = panes(); AtomicInteger callbacks = new AtomicInteger(), events = new AtomicInteger();
        collapse.onChange(keys -> callbacks.incrementAndGet());
        ChangeListener veto = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                events.incrementAndGet(); assertEquals(Collections.singletonList("b"), collapse.getExpandedKeys());
                assertFalse(collapse.getPane("a").isExpanded()); assertTrue(collapse.getPane("b").isExpanded()); event.cancel();
            }
        };
        collapse.addListener(veto); collapse.getPane("b").setExpanded(true);
        assertEquals(Collections.singletonList("a"), collapse.getExpandedKeys()); assertTrue(collapse.getPane("a").isExpanded());
        assertFalse(collapse.getPane("b").isExpanded()); assertEquals(1, events.get()); assertEquals(0, callbacks.get());
        collapse.removeListener(veto); collapse.getPane("b").setExpanded(true); assertEquals(1, callbacks.get());
    }

    @Test void changingPaneTitlePreservesContentExpandedStateAndKeyOrder() {
        UiCollapse collapse = panes(); Actor content = collapse.getPane("a").getContent(); UiAccordion previous = collapse.getPane("a");
        collapse.paneTitle("a", "Renamed"); assertSame(content, collapse.getPane("a").getContent());
        assertTrue(collapse.getPane("a").isExpanded()); assertNull(previous.getParent());
        assertEquals(Arrays.asList("a", "b"), collapse.getPaneKeys());
        UiAccordion current = collapse.getPane("a"); collapse.paneTitle("a", "Renamed"); assertSame(current, collapse.getPane("a"));
        collapse.removePane("a"); previous.setExpanded(false); assertTrue(collapse.getExpandedKeys().isEmpty());
        collapse.clearPanes(); assertEquals(0, collapse.getPaneCount());
    }

    @Test void collapseMeasuresExpandedHeightAndRejectsInvalidStructure() {
        UiCollapse collapse = panes(); collapse.setWidth(280); float open = collapse.getPrefHeight();
        collapse.setExpanded("a", false); for (int frame = 0; frame < 120; frame++) collapse.act(1f / 60);
        float closed = collapse.getPrefHeight(); assertTrue(closed < open);
        assertEquals(closed, collapse.getMinHeight(), .001f);
        collapse.setHeight(closed); collapse.validate();
        assertTrue(collapse.getPane("a").getY() >= collapse.getPane("b").getTop());
        assertThrows(IllegalArgumentException.class, () -> collapse.addPane("a", "Duplicate", box(20, 20)));
        assertThrows(IllegalArgumentException.class, () -> collapse.addPane("", "Empty", box(20, 20)));
        assertThrows(IllegalArgumentException.class, () -> collapse.addPane("self", "Self", collapse));
        assertThrows(IllegalArgumentException.class, () -> collapse.setExpanded("missing", true));
        assertThrows(UnsupportedOperationException.class, () -> collapse.getExpandedKeys().clear());
    }

    @Test void externalPaneCallbacksDoNotReplaceManagedObserverAndOnlyAcceptedChangesNotify() {
        UiCollapse collapse = panes(); AtomicInteger calls = new AtomicInteger();
        collapse.getPane("b").onExpandedChanged(open -> calls.incrementAndGet());
        collapse.getPane("b").setExpanded(true);
        assertEquals(Collections.singletonList("b"), collapse.getExpandedKeys());
        assertFalse(collapse.getPane("a").isExpanded()); assertEquals(1, calls.get());
        collapse.paneTitle("b", "Renamed").setExpanded("b", false); assertEquals(2, calls.get());
        collapse.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } });
        collapse.getPane("b").setExpanded(true); assertFalse(collapse.isExpanded("b")); assertEquals(2, calls.get());
    }

    private static UiCollapse panes() {
        UiContext ui = NoGlUiContext.create(); return new UiCollapse(ui).addPane("a", "First", box(180, 70), true).addPane("b", "Second", box(180, 90));
    }
    private static Actor box(float width, float height) {
        Widget actor = new Widget() {
            @Override public float getPrefWidth() { return width; }
            @Override public float getPrefHeight() { return height; }
        }; actor.setSize(width, height); return actor;
    }
    private static final class TrackingGroup extends com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
}
