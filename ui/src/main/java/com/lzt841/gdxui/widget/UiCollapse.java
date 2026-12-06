package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.layout.UiFlexLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** A keyed accordion collection supporting one or several expanded panes. */
public final class UiCollapse extends WidgetGroup {
    private final UiContext ui;
    private final UiFlexLayout column;
    private final LinkedHashMap<String, UiAccordion> panes = new LinkedHashMap<String, UiAccordion>();
    private Set<String> expanded = new LinkedHashSet<String>();
    private boolean multiple, syncing, updating;
    private Consumer<List<String>> listener;

    public UiCollapse(UiContext ui) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; setTransform(false); setTouchable(Touchable.childrenOnly);
        column = new UiFlexLayout(ui).vertical().gap(8); addActor(column);
    }
    public UiCollapse multiple(boolean value) {
        if (multiple == value) return this;
        requireMutable();
        boolean previousMode = multiple;
        multiple = value;
        if (!value && expanded.size() > 1) {
            LinkedHashSet<String> next = new LinkedHashSet<String>();
            for (String key : panes.keySet()) if (expanded.contains(key)) { next.add(key); break; }
            try { if (!apply(next)) multiple = previousMode; }
            catch (RuntimeException error) { multiple = previousMode; throw error; }
        }
        return this;
    }
    public boolean isMultiple() { return multiple; }
    public UiCollapse gap(float value) { requireMutable(); column.gap(value); return this; }
    public UiCollapse addPane(String key, String title, Actor content) { return addPane(key, title, content, false); }
    /** Adding initial pane data does not emit a selection event. */
    public UiCollapse addPane(String key, String title, Actor content, boolean open) {
        requireMutable();
        if (key == null || key.isEmpty() || panes.containsKey(key)) throw new IllegalArgumentException("A unique nonempty pane key is required");
        if (content == this || content == column || content != null && isDescendantOf(content)) throw new IllegalArgumentException("Pane content cannot contain this collapse");
        if (content != null) for (UiAccordion existing : panes.values())
            if (existing.getContent() == content || existing == content) throw new IllegalArgumentException("Each pane requires distinct content");
        UiAccordion pane = createPane(key, title, content, open); panes.put(key, pane); column.add(pane);
        if (open) { if (!multiple) expanded.clear(); expanded.add(key); syncPanes(); }
        changed(); return this;
    }
    private UiAccordion createPane(String key, String title, Actor content, boolean open) {
        UiAccordion pane = new UiAccordion(ui, title, content, open);
        pane.managedExpandedListener(value -> {
            if (syncing || panes.get(key) != pane) return;
            LinkedHashSet<String> next = new LinkedHashSet<String>(expanded);
            if (value) { if (!multiple) next.clear(); next.add(key); } else next.remove(key);
            apply(next, pane.expansionKeyboardFocus(), pane.expansionScrollFocus());
        });
        return pane;
    }
    public UiAccordion getPane(String key) {
        UiAccordion pane = panes.get(key);
        if (pane == null) throw new IllegalArgumentException("Unknown pane: " + key); return pane;
    }
    public int getPaneCount() { return panes.size(); }
    public List<String> getPaneKeys() { return Collections.unmodifiableList(new ArrayList<String>(panes.keySet())); }
    public UiCollapse paneTitle(String key, String title) {
        UiAccordion old = getPane(key); Actor content = old.getContent();
        if (old.getTitle().equals(title == null ? "" : title)) return this;
        requireMutable();
        Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
        old.managedExpandedListener(null);
        old.setContent(null); old.remove();
        UiAccordion replacement = createPane(key, title, content, expanded.contains(key));
        old.copyExpandedListenerTo(replacement); panes.put(key, replacement);
        column.clearChildren(); for (UiAccordion pane : panes.values()) column.add(pane);
        if (focus != null && getStage() != null && focus.getStage() == getStage()) getStage().setKeyboardFocus(focus);
        changed(); return this;
    }
    public UiCollapse removePane(String key) {
        requireMutable();
        UiAccordion old = panes.remove(key);
        if (old != null) { old.managedExpandedListener(null); old.remove(); expanded.remove(key); changed(); } return this;
    }
    public UiCollapse clearPanes() {
        requireMutable();
        for (UiAccordion pane : panes.values()) pane.managedExpandedListener(null);
        column.clearChildren(); panes.clear(); expanded.clear(); changed(); return this;
    }
    public UiCollapse setExpanded(String key, boolean value) {
        getPane(key);
        LinkedHashSet<String> next = new LinkedHashSet<String>(expanded);
        if (value) { if (!multiple) next.clear(); next.add(key); } else next.remove(key);
        apply(next); return this;
    }
    public boolean isExpanded(String key) { getPane(key); return expanded.contains(key); }
    public List<String> getExpandedKeys() {
        List<String> result = new ArrayList<String>();
        for (String key : panes.keySet()) if (expanded.contains(key)) result.add(key);
        return Collections.unmodifiableList(result);
    }
    public UiCollapse onChange(Consumer<List<String>> callback) { listener = callback; return this; }
    private boolean apply(Set<String> next) {
        return apply(next, getStage() == null ? null : getStage().getKeyboardFocus(), getStage() == null ? null : getStage().getScrollFocus());
    }
    private boolean apply(Set<String> next, Actor keyboardFocus, Actor scrollFocus) {
        if (expanded.equals(next)) { syncPanes(); return true; }
        if (updating) throw new IllegalStateException("Do not mutate panes during their ChangeEvent");
        Set<String> previous = expanded; expanded = next; updating = true;
        try {
            syncPanes();
            if (!WidgetSupport.changed(this)) { expanded = previous; syncPanes(); restoreFocus(keyboardFocus, scrollFocus); return false; }
        } catch (RuntimeException error) { expanded = previous; syncPanes(); restoreFocus(keyboardFocus, scrollFocus); throw error; }
        finally { updating = false; }
        changed();
        List<String> accepted = getExpandedKeys(); List<UiAccordion> changedPanes = new ArrayList<UiAccordion>();
        List<Boolean> acceptedStates = new ArrayList<Boolean>();
        for (String key : panes.keySet()) if (previous.contains(key) != expanded.contains(key)) {
            changedPanes.add(panes.get(key)); acceptedStates.add(expanded.contains(key));
        }
        for (int i = 0; i < changedPanes.size(); i++) changedPanes.get(i).notifyExpandedChanged(acceptedStates.get(i));
        if (listener != null) listener.accept(accepted); return true;
    }
    private void restoreFocus(Actor keyboard, Actor scroll) {
        if (getStage() == null) return;
        if (focusStillAvailable(keyboard)) getStage().setKeyboardFocus(keyboard);
        if (focusStillAvailable(scroll)) getStage().setScrollFocus(scroll);
    }
    private boolean focusStillAvailable(Actor actor) {
        if (actor == null || actor.getStage() != getStage()) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false;
        return true;
    }
    private void syncPanes() {
        syncing = true;
        try { for (String key : panes.keySet()) panes.get(key).setExpanded(expanded.contains(key)); }
        finally { syncing = false; }
    }
    private void changed() { invalidateHierarchy(); ui.requestRendering(); }
    private void requireMutable() { if (updating) throw new IllegalStateException("Do not mutate panes during their ChangeEvent"); }
    @Override public float getMinWidth() { return column.getMinWidth(); }
    @Override public float getMinHeight() { return column.getMinHeight(); }
    @Override public float getPrefWidth() { return column.getPrefWidth(); }
    @Override public float getPrefHeight() { column.setWidth(Math.max(0, getWidth())); return column.getPrefHeight(); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() { column.setBounds(0, 0, getWidth(), getHeight()); column.validate(); }
}
