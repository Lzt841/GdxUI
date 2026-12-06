package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.layout.UiDeckLayout;
import com.lzt841.gdxui.layout.UiFlexLayout;
import com.lzt841.gdxui.layout.UiStackLayout;
import java.util.function.Consumer;
import java.util.Locale;

/** Four retained loading/content/empty/error pages; application code owns asynchronous work. */
public final class UiStateView extends WidgetGroup {
    public enum State { LOADING, CONTENT, EMPTY, ERROR }
    private final UiContext ui;
    private final UiDeckLayout deck;
    private final UiStackLayout contentPage;
    private final UiLabel loadingLabel;
    private final UiEmpty empty;
    private final UiResult failure;
    private final UiButton retry;
    private Actor content;
    private Runnable retryCallback;
    private Consumer<State> change;
    private Locale locale;

    public UiStateView(UiContext ui) { this(ui, null); }
    public UiStateView(UiContext ui, Actor content) {
        if (ui == null) throw new IllegalArgumentException("UiContext is required");
        this.ui = ui; locale = ui.localization().getLocale();
        setTransform(false); setTouchable(Touchable.childrenOnly);
        contentPage = new UiStackLayout(ui);
        loadingLabel = new UiLabel(ui, "", 13) { @Override public float getMinWidth() { return 0; } }
            .wrap(true).localize("state.loading");
        Table skeleton = new Table(); skeleton.add(new UiSkeleton(ui, UiSkeleton.Shape.TEXT)).growX().minWidth(0).height(44);
        UiFlexLayout loading = new UiFlexLayout(ui).vertical().gap(12).add(loadingLabel).add(skeleton);
        empty = new UiEmpty(ui, "", "").localize("state.empty.title", "state.empty.description");
        failure = new UiResult(ui, UiResult.Status.ERROR, "", "").localize("state.error.title", "state.error.description");
        retry = new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("state.retry");
        retry.onClick(() -> { if (retryCallback != null && getState() == State.ERROR) retryCallback.run(); });
        retry.setVisible(false); failure.addActionItem(retry);
        deck = new ManagedDeck(ui).add(State.CONTENT.name(), contentPage).add(State.LOADING.name(), loading)
            .add(State.EMPTY.name(), empty).add(State.ERROR.name(), failure);
        deck.onChange(key -> { if (change != null) change.accept(getState()); });
        addActor(deck);
        if (content != null) setContent(content);
    }
    public State getState() { return State.valueOf(deck.getActiveKey()); }
    public UiStateView state(State state) { setState(state); return this; }
    /** Returns false for a no-op, cancelled ChangeEvent, or outgoing focus-loss veto. */
    public boolean setState(State state) {
        if (state == null) throw new IllegalArgumentException("State is required");
        return deck.show(state.name());
    }
    public UiStateView onChange(Consumer<State> listener) { change = listener; return this; }
    public Actor getContent() { return content != null && content.getParent() == contentPage ? content : null; }
    public UiStateView setContent(Actor actor) {
        if (actor == this || actor != null && isDescendantOf(actor)) throw new IllegalArgumentException("A valid content actor is required");
        Actor previous = getContent();
        if (previous == actor) return this;
        Stage stage = getStage();
        Actor keyboard = stage == null ? null : stage.getKeyboardFocus();
        boolean clearKeyboard = previous != null && keyboard != null && (keyboard == previous || keyboard.isDescendantOf(previous));
        if (clearKeyboard && !stage.setKeyboardFocus(null)) return this;
        Actor scroll = stage == null ? null : stage.getScrollFocus();
        if (previous != null && scroll != null && (scroll == previous || scroll.isDescendantOf(previous)) && !stage.setScrollFocus(null)) {
            if (clearKeyboard) stage.setKeyboardFocus(keyboard);
            return this;
        }
        contentPage.clearChildren(); content = actor;
        if (actor != null) contentPage.add(actor);
        invalidateHierarchy(); return this;
    }
    public UiStateView loadingText(String text) { loadingLabel.localize(null).setText(text); return this; }
    public UiStateView emptyText(String title, String description) { empty.localize(null, null).setHeading(title).setDescription(description); return this; }
    public UiStateView errorText(String title, String description) { failure.localize(null, null).title(title).description(description); return this; }
    public UiStateView retryText(String text) { retry.localize(null).setText(text); return this; }
    public UiStateView onRetry(Runnable callback) {
        retryCallback = callback; retry.setVisible(callback != null); failure.invalidateHierarchy(); return this;
    }
    public UiButton getRetryButton() { return retry; }
    private void syncLocale() {
        Locale current = ui.localization().getLocale();
        if (!current.equals(locale)) {
            locale = current;
            loadingLabel.getText(); empty.getHeading(); empty.getDescription(); failure.getTitle(); failure.getDescription(); retry.getText();
            // UiButton refreshes its localization during preferred-size measurement.
            retry.getPrefWidth(); invalidateHierarchy();
        }
    }
    @Override public void act(float delta) { syncLocale(); super.act(delta); }
    @Override public float getPrefWidth() { syncLocale(); return deck.getPrefWidth(); }
    @Override public float getPrefHeight() { syncLocale(); deck.setWidth(getWidth()); return deck.getPrefHeight(); }
    @Override public float getMinWidth() { return deck.getMinWidth(); }
    @Override public float getMinHeight() { return getState() == State.CONTENT ? deck.getMinHeight() : getPrefHeight(); }
    @Override protected void sizeChanged() { super.sizeChanged(); invalidateHierarchy(); }
    @Override public void layout() { syncLocale(); deck.setBounds(0, 0, getWidth(), getHeight()); deck.validate(); }
    private final class ManagedDeck extends UiDeckLayout {
        ManagedDeck(UiContext context) { super(context); }
        @Override public boolean fire(Event event) {
            // Delegate before Scene2D builds an ancestor capture chain, so parents
            // observe exactly one state event with StateView as its actual target.
            if (event instanceof ChangeListener.ChangeEvent) return UiStateView.this.fire(event);
            return super.fire(event);
        }
    }
}
