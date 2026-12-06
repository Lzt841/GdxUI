package com.lzt841.gdxui.layout;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Keyed, retained pages with only the active page participating in layout and input.
 * Inactive pages are wrapped rather than changing caller-owned visibility or touchability.
 * show() emits a cancellable ChangeEvent and respects outgoing focus-loss vetoes.
 */
public class UiDeckLayout extends UiRetainedLayout {
    private final Array<Page> pages = new Array<Page>();
    private final ObjectMap<String, Page> byKey = new ObjectMap<String, Page>();
    private List<String> keys = Collections.emptyList();
    private String activeKey;
    private Consumer<String> change;
    private boolean adding, changing, structural, retiringHidden;

    public UiDeckLayout(UiContext ui) { super(ui); }
    public UiDeckLayout add(String key, Actor actor) {
        requireMutable(); validKey(key);
        if (byKey.containsKey(key)) throw new IllegalArgumentException("Duplicate page key: " + key);
        if (actor == null || actor == this || isDescendantOf(actor)) throw new IllegalArgumentException("A valid page is required");
        for (int i = 0; i < pages.size; i++) if (pages.get(i).content == actor) throw new IllegalArgumentException("Actor already belongs to this deck");
        Page page = new Page(key, actor);
        pages.add(page); byKey.put(key, page);
        if (pages.size == 1 && activeKey == null) activeKey = key;
        adding = true;
        try { super.addActor(page); } finally { adding = false; }
        rebuildKeys(); updatePages(); changed(); return this;
    }
    public Actor getPage(String key) { synchronizePages(); Page page = key == null ? null : byKey.get(key); return page == null ? null : page.content; }
    public String getActiveKey() { synchronizePages(); return activeKey; }
    public Actor getActivePage() { return getPage(getActiveKey()); }
    /** Immutable insertion-ordered snapshot. */
    public List<String> getKeys() { synchronizePages(); return keys; }
    public UiDeckLayout onChange(Consumer<String> listener) { change = listener; return this; }
    public UiDeckLayout pad(float value) { return pad(value, value, value, value); }
    /** Padding order is top, right, bottom, left. */
    public UiDeckLayout pad(float top, float right, float bottom, float left) { padding(top, right, bottom, left); return this; }

    /** Null deselects all pages; unknown non-null keys are rejected. No-op returns false. */
    public boolean show(String key) {
        requireMutable(); synchronizePages();
        if (key != null && !byKey.containsKey(key)) throw new IllegalArgumentException("Unknown page key: " + key);
        if (same(activeKey, key)) return false;
        final String previous = activeKey;
        final Page outgoing = previous == null ? null : byKey.get(previous);
        Stage stage = getStage();
        Actor keyboard = stage == null ? null : stage.getKeyboardFocus();
        Actor scroll = stage == null ? null : stage.getScrollFocus();
        boolean accepted = false;
        changing = true;
        try {
            activeKey = key; updatePages();
            accepted = !fire(new ChangeListener.ChangeEvent());
            if (accepted && stage != null && outgoing != null) {
                Actor current = stage.getKeyboardFocus();
                if (inside(current, outgoing)) {
                    accepted = false;
                    accepted = stage.setKeyboardFocus(null);
                }
                current = stage.getScrollFocus();
                if (accepted && inside(current, outgoing)) {
                    accepted = false;
                    accepted = stage.setScrollFocus(null);
                }
            }
        } finally {
            try {
            if (!accepted) {
                activeKey = previous; updatePages();
                if (stage != null) {
                    // A listener may have focused the prospective page before
                    // cancelling or throwing. Restore the whole focus snapshot.
                    Actor restoreKeyboard = eligible(keyboard, stage) ? keyboard : null;
                    Actor restoreScroll = eligible(scroll, stage) ? scroll : null;
                    if (stage.getKeyboardFocus() != restoreKeyboard) stage.setKeyboardFocus(restoreKeyboard);
                    if (stage.getScrollFocus() != restoreScroll) stage.setScrollFocus(restoreScroll);
                }
            }
            } finally { changing = false; changed(); }
        }
        if (accepted) {
            if (stage != null && outgoing != null) cancelTouches(stage, outgoing);
            if (outgoing != null) closeNativeInput(outgoing);
            if (change != null) change.accept(activeKey);
        }
        return accepted;
    }
    /** Removing the active page selects the first remaining page through the same cancellable switch. */
    public boolean removePage(String key) {
        requireMutable(); synchronizePages(); Page page = key == null ? null : byKey.get(key);
        if (page == null) return false;
        if (same(activeKey, key)) {
            String next = null;
            for (int i = 0; i < pages.size; i++) if (pages.get(i) != page) { next = pages.get(i).key; break; }
            if (!show(next)) return false;
        }
        structural = true;
        try { page.remove(); pages.removeValue(page, true); byKey.remove(key); }
        finally { structural = false; }
        rebuildKeys(); changed(); return true;
    }
    public boolean clearPages() {
        requireMutable(); synchronizePages(); if (pages.size == 0) return false;
        if (activeKey != null && !show(null)) return false;
        structural = true;
        try { super.clearChildren(); pages.clear(); byKey.clear(); }
        finally { structural = false; }
        activeKey = null; rebuildKeys(); changed(); return true;
    }
    private void requireMutable() { if (changing) throw new IllegalStateException("Do not mutate a deck inside ChangeEvent; use onChange after acceptance"); }
    private static void validKey(String key) { if (key == null || key.trim().isEmpty()) throw new IllegalArgumentException("A nonblank page key is required"); }
    private static boolean same(String a, String b) { return a == b || a != null && a.equals(b); }
    private static boolean inside(Actor actor, Actor parent) { return actor != null && (actor == parent || actor.isDescendantOf(parent)); }
    private static boolean eligible(Actor actor, Stage stage) {
        if (actor == null || actor.getStage() != stage) return false;
        return allVisible(actor);
    }
    private static boolean allVisible(Actor actor) {
        if (actor == null) return false;
        for (Actor current = actor; current != null; current = current.getParent()) if (!current.isVisible()) return false;
        return true;
    }
    private boolean closeNativeInput(Actor actor) {
        UiTextInputAdapter adapter = ui.textInputAdapter();
        if (adapter == null) return false;
        if (adapter.isOpenFor(actor)) { adapter.close(false); return true; }
        if (actor instanceof Group) {
            Group group = (Group)actor;
            for (int i = 0; i < group.getChildren().size; i++) if (closeNativeInput(group.getChildren().get(i))) return true;
        }
        return false;
    }
    private void retireHidden(Actor actor) {
        if (retiringHidden) return;
        retiringHidden = true;
        try {
        Stage stage = getStage();
        if (stage != null) {
            if (inside(stage.getKeyboardFocus(), actor)) stage.setKeyboardFocus(null);
            if (inside(stage.getScrollFocus(), actor)) stage.setScrollFocus(null);
            cancelTouches(stage, actor);
        }
        closeNativeInput(actor);
        } finally { retiringHidden = false; }
    }
    private void checkHiddenFocus(Page page) {
        if (changing || getStage() == null) return;
        Actor keyboard = getStage().getKeyboardFocus(), scroll = getStage().getScrollFocus();
        if (inside(keyboard, page) && !eligible(keyboard, getStage())) retireHidden(hiddenAncestor(keyboard, page));
        if (inside(scroll, page) && !eligible(scroll, getStage())) retireHidden(hiddenAncestor(scroll, page));
    }
    private static Actor hiddenAncestor(Actor actor, Actor limit) {
        for (Actor current = actor; current != null; current = current.getParent()) {
            if (!current.isVisible()) return current;
            if (current == limit) break;
        }
        return actor;
    }
    private static void cancelTouches(Stage stage, Actor actor) {
        Array<Actor> retired = new Array<Actor>(); collect(actor, retired);
        for (int i = 0; i < retired.size; i++) stage.cancelTouchFocus(retired.get(i));
    }
    private static void collect(Actor actor, Array<Actor> retired) {
        retired.add(actor);
        if (actor instanceof Group) {
            Group group = (Group)actor;
            for (int i = 0; i < group.getChildren().size; i++) collect(group.getChildren().get(i), retired);
        }
    }
    private void rebuildKeys() {
        List<String> snapshot = new ArrayList<String>(pages.size);
        for (int i = 0; i < pages.size; i++) snapshot.add(pages.get(i).key);
        keys = Collections.unmodifiableList(snapshot);
    }
    private void updatePages() {
        for (int i = 0; i < pages.size; i++) {
            Page page = pages.get(i); page.active = same(page.key, activeKey);
            page.setVisible(page.active);
            page.setTouchable(page.active ? Touchable.childrenOnly : Touchable.disabled);
        }
    }
    private void synchronizePages() {
        if (structural || pages == null) return;
        boolean removed = false;
        for (int i = pages.size - 1; i >= 0; i--) {
            Page page = pages.get(i);
            if (page.getParent() != this || page.content.getParent() != page) {
                pages.removeIndex(i); byKey.remove(page.key);
                if (same(activeKey, page.key)) activeKey = null;
                structural = true;
                try { if (page.getParent() == this) page.remove(); }
                finally { structural = false; }
                removed = true;
            } else if (page.active) page.syncAuthoredSize();
        }
        if (removed) { rebuildKeys(); updatePages(); changed(); }
    }
    @Override public void addActor(Actor actor) { if (!adding) throw new UnsupportedOperationException("Use add(key, actor)"); super.addActor(actor); }
    @Override public void addActorAt(int index, Actor actor) { if (!adding) throw new UnsupportedOperationException("Use add(key, actor)"); super.addActorAt(index, actor); }
    @Override public void addActorBefore(Actor before, Actor actor) { if (!adding) throw new UnsupportedOperationException("Use add(key, actor)"); super.addActorBefore(before, actor); }
    @Override public void addActorAfter(Actor after, Actor actor) { if (!adding) throw new UnsupportedOperationException("Use add(key, actor)"); super.addActorAfter(after, actor); }
    @Override protected void childrenChanged() { super.childrenChanged(); synchronizePages(); }
    @Override public void act(float delta) { synchronizePages(); super.act(delta); }
    @Override public Actor hit(float x, float y, boolean touchable) {
        synchronizePages(); validate();
        if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return null;
        return super.hit(x, y, touchable);
    }
    @Override protected void measure() {
        synchronizePages(); syncState(); if (!measureDirty) return;
        float px = leftPadding() + rightPadding(), py = topPadding() + bottomPadding();
        prefWidth = minWidth = px; prefHeight = minHeight = py;
        Page page = activeKey == null ? null : byKey.get(activeKey);
        if (page != null && page.content.isVisible()) {
            Item item = item(page); readWidth(item);
            prefWidth += item.preferredWidth; minWidth += item.minimumWidth;
            float width = getWidth() > 0 ? Math.max(0, getWidth() - px) : item.preferredWidth;
            setWidth(item, width); readHeight(item);
            prefHeight += item.preferredHeight; minHeight += item.minimumHeight;
        }
        measured();
    }
    @Override public void layout() {
        beginLayout(); measure(); Page page = activeKey == null ? null : byKey.get(activeKey);
        if (page != null && page.content.isVisible()) {
            Item item = item(page);
            bounds(item, leftPadding(), bottomPadding(), Math.max(0, getWidth() - leftPadding() - rightPadding()),
                Math.max(0, getHeight() - topPadding() - bottomPadding()));
        }
    }

    private final class Page extends WidgetGroup {
        final String key;
        final Actor content;
        boolean active, callerVisible;
        float authoredWidth, authoredHeight, assignedWidth, assignedHeight;
        Page(String key, Actor actor) {
            this.key = key; content = actor; callerVisible = actor.isVisible();
            authoredWidth = assignedWidth = actor.getWidth(); authoredHeight = assignedHeight = actor.getHeight();
            setTransform(false); setTouchable(Touchable.childrenOnly); addActor(actor);
            addCaptureListener(new EventListener() {
                @Override public boolean handle(Event event) {
                    if (event instanceof InputEvent && (!active || !allVisible(event.getTarget()))) { event.stop(); return true; }
                    return false;
                }
            });
            addCaptureListener(new FocusListener() {
                @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (focused && (!active || !allVisible(actor))) event.cancel(); }
                @Override public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (focused && (!active || !allVisible(actor))) event.cancel(); }
            });
        }
        void syncAuthoredSize() {
            boolean dirty = callerVisible != content.isVisible();
            callerVisible = content.isVisible();
            if (dirty && !callerVisible && !changing) retireHidden(content);
            checkHiddenFocus(this);
            if (!(content instanceof Layout)) {
                if (content.getWidth() != assignedWidth) { authoredWidth = assignedWidth = content.getWidth(); dirty = true; }
                if (content.getHeight() != assignedHeight) { authoredHeight = assignedHeight = content.getHeight(); dirty = true; }
            }
            if (dirty) invalidateHierarchy();
        }
        private float width(float available) {
            return content instanceof Layout ? clampSize(available, Math.max(0, ((Layout)content).getMinWidth()), ((Layout)content).getMaxWidth()) : available;
        }
        private void assignWidth() {
            content.setWidth(width(getWidth())); assignedWidth = content.getWidth();
            // A Table does not update widths of its wrapping children until validation.
            // Settle them before reading the page's width-dependent minimum/preferred height.
            if (content instanceof Layout) ((Layout)content).validate();
        }
        @Override public float getPrefWidth() { return !content.isVisible() ? 0 : content instanceof Layout ? clampSize(((Layout)content).getPrefWidth(), getMinWidth(), ((Layout)content).getMaxWidth()) : authoredWidth; }
        @Override public float getMinWidth() { return !content.isVisible() || !(content instanceof Layout) ? 0 : Math.max(0, ((Layout)content).getMinWidth()); }
        @Override public float getPrefHeight() { if (!content.isVisible()) return 0; assignWidth(); return content instanceof Layout ? clampSize(((Layout)content).getPrefHeight(), getMinHeight(), ((Layout)content).getMaxHeight()) : authoredHeight; }
        @Override public float getMinHeight() { if (!content.isVisible() || !(content instanceof Layout)) return 0; assignWidth(); return Math.max(0, ((Layout)content).getMinHeight()); }
        @Override public void layout() {
            if (!active || !content.isVisible()) return;
            float width = width(getWidth()), height = content instanceof Layout
                ? clampSize(getHeight(), ((Layout)content).getMinHeight(), ((Layout)content).getMaxHeight()) : getHeight();
            content.setBounds(Math.max(0, getWidth() - width) * .5f, Math.max(0, getHeight() - height) * .5f, width, height);
            assignedWidth = content.getWidth(); assignedHeight = content.getHeight();
            if (content instanceof Layout) ((Layout)content).validate();
        }
        @Override public void act(float delta) { if (active && content.isVisible()) super.act(delta); }
        @Override public void draw(Batch batch, float parentAlpha) { if (active && content.isVisible()) super.draw(batch, parentAlpha); }
        @Override protected void childrenChanged() { super.childrenChanged(); if (content != null && content.getParent() != this) synchronizePages(); }
    }
}
